package cz.auderis.audatty.app.semantic;

import cz.auderis.audatty.terminal.core.TerminalSemanticEvent;
import org.slf4j.Logger;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/** Interprets shell markers and retains the bounded, provenance-bearing command history. */
final class ShellSemanticObservations {
    private final int recentEventLimit;
    private final Logger log;
    private final List<SessionCommandTranscriptEntry> recentCommandTranscript = new ArrayList<>();
    private PendingCommand pendingCommand;
    private long commandSequence;
    private SessionShellState shellState = SessionShellState.UNKNOWN;
    private SessionSemanticProvenance shellStateProvenance;
    private Integer lastExitStatus;
    private SessionSemanticProvenance lastExitStatusProvenance;

    ShellSemanticObservations(int recentEventLimit, Logger log) {
        this.recentEventLimit = recentEventLimit;
        this.log = log;
    }

    SessionShellState state() {
        return shellState;
    }

    SessionSemanticProvenance stateProvenance() {
        return shellStateProvenance;
    }

    Integer lastExitStatus() {
        return lastExitStatus;
    }

    SessionSemanticProvenance lastExitStatusProvenance() {
        return lastExitStatusProvenance;
    }

    List<SessionCommandTranscriptEntry> transcript() {
        return List.copyOf(recentCommandTranscript);
    }

    void recordInput(Instant now) {
        shellState = SessionShellState.COMMAND_EDITING;
        shellStateProvenance = new SessionSemanticProvenance(
                "terminal-input",
                SemanticObservationConfidence.MEDIUM,
                now);
    }

    void reset() {
        pendingCommand = null;
        shellState = SessionShellState.UNKNOWN;
        shellStateProvenance = null;
        lastExitStatus = null;
        lastExitStatusProvenance = null;
    }

    void observe(TerminalSemanticEvent event, Instant now, String remoteHost, String directory, long bytesReceived) {
        String marker = event.attributes()
                             .getOrDefault("marker", "");
        if ("A".equals(marker)) {
            SemanticObservationConfidence confidence = promptStartConfidence();
            shellState = SessionShellState.PROMPT_RENDERING;
            shellStateProvenance = osc133Provenance(now, confidence);
        } else if ("B".equals(marker)) {
            SemanticObservationConfidence confidence = promptEndConfidence();
            shellState = SessionShellState.PROMPT_IDLE;
            shellStateProvenance = osc133Provenance(now, confidence);
        } else if ("C".equals(marker)) {
            SemanticObservationConfidence confidence = commandStartConfidence();
            startCommand(now, confidence, remoteHost, directory, bytesReceived);
            shellState = SessionShellState.COMMAND_RUNNING;
            shellStateProvenance = osc133Provenance(now, confidence);
            lastExitStatus = null;
            lastExitStatusProvenance = null;
        } else if ("D".equals(marker)) {
            SemanticObservationConfidence confidence = commandFinishedConfidence();
            Integer parsedExitStatus = parseExitStatus(event.attributes()
                                                            .get("parameters"));
            finishCommand(now, parsedExitStatus, confidence, remoteHost, directory, bytesReceived);
            shellState = SessionShellState.COMMAND_FINISHED;
            shellStateProvenance = osc133Provenance(now, confidence);
            lastExitStatus = parsedExitStatus;
            lastExitStatusProvenance = lastExitStatus == null ? null : osc133Provenance(now, confidence);
        } else {
            shellState = SessionShellState.UNKNOWN;
            shellStateProvenance = osc133Provenance(now, SemanticObservationConfidence.LOW);
            lastExitStatus = null;
            lastExitStatusProvenance = null;
        }
    }

    private SemanticObservationConfidence promptStartConfidence() {
        return shellState == SessionShellState.COMMAND_RUNNING
                ? SemanticObservationConfidence.LOW
                : SemanticObservationConfidence.MEDIUM;
    }

    private SessionSemanticProvenance osc133Provenance(Instant now, SemanticObservationConfidence confidence) {
        return new SessionSemanticProvenance("OSC133", confidence, now);
    }

    private SemanticObservationConfidence promptEndConfidence() {
        return shellState == SessionShellState.PROMPT_RENDERING
                ? SemanticObservationConfidence.MEDIUM
                : SemanticObservationConfidence.LOW;
    }

    /**
     * Coordinates the command start confidence helper behavior for the surrounding workflow.
     */
    private SemanticObservationConfidence commandStartConfidence() {
        return shellState == SessionShellState.COMMAND_EDITING
                || shellState == SessionShellState.PROMPT_IDLE
                || shellState == SessionShellState.UNKNOWN
                ? SemanticObservationConfidence.MEDIUM
                : SemanticObservationConfidence.LOW;
    }

    /**
     * Coordinates the start command helper behavior for the surrounding workflow.
     */
    private void startCommand(Instant now, SemanticObservationConfidence confidence, String remoteHost, String directory, long bytesReceived) {
        if (pendingCommand != null) {
            addCommandTranscript(pendingCommand.toEntry(
                    now,
                    null,
                    bytesReceived,
                    false,
                    osc133Provenance(now, SemanticObservationConfidence.LOW)));
        }
        pendingCommand = new PendingCommand(
                ++commandSequence,
                remoteHost,
                directory,
                now,
                bytesReceived,
                osc133Provenance(now, confidence));
    }

    private SemanticObservationConfidence commandFinishedConfidence() {
        return shellState == SessionShellState.COMMAND_RUNNING
                ? SemanticObservationConfidence.MEDIUM
                : SemanticObservationConfidence.LOW;
    }

    /**
     * Parses the parse exit status value from user or protocol input.
     */
    private Integer parseExitStatus(String parameters) {
        if (parameters == null || parameters.isBlank()) {
            return null;
        }
        String firstParameter = parameters.split(";", 2)[0];
        try {
            return Integer.parseInt(firstParameter);
        } catch (NumberFormatException exception) {
            log.debug("Ignoring invalid command exit status");
            return null;
        }
    }

    /**
     * Coordinates the finish command helper behavior for the surrounding workflow.
     */
    private void finishCommand(Instant now, Integer exitStatus, SemanticObservationConfidence confidence,
                               String remoteHost, String directory, long bytesReceived) {
        if (pendingCommand == null) {
            addCommandTranscript(new SessionCommandTranscriptEntry(
                    ++commandSequence,
                    remoteHost,
                    directory,
                    now,
                    now,
                    exitStatus,
                    bytesReceived,
                    bytesReceived,
                    false,
                    osc133Provenance(now, SemanticObservationConfidence.LOW)));
            return;
        }
        addCommandTranscript(pendingCommand.toEntry(
                now,
                exitStatus,
                bytesReceived,
                true,
                osc133Provenance(now, confidence)));
        pendingCommand = null;
    }

    /**
     * Coordinates the add command transcript helper behavior for the surrounding workflow.
     */
    private void addCommandTranscript(SessionCommandTranscriptEntry entry) {
        recentCommandTranscript.add(entry);
        while (recentCommandTranscript.size() > recentEventLimit) {
            recentCommandTranscript.removeFirst();
        }
    }

    /**
     * Carries pending command data across semantic session boundaries.
     */
    private record PendingCommand(
            long sequence,
            String remoteHost,
            String currentDirectory,
            Instant startedAt,
            long outputStartBytes,
            SessionSemanticProvenance provenance) {

        private SessionCommandTranscriptEntry toEntry(
                Instant finishedAt,
                Integer exitStatus,
                long outputEndBytes,
                boolean complete,
                SessionSemanticProvenance finishProvenance
        ) {
            return new SessionCommandTranscriptEntry(
                    sequence,
                    remoteHost,
                    currentDirectory,
                    startedAt,
                    finishedAt,
                    exitStatus,
                    outputStartBytes,
                    outputEndBytes,
                    complete,
                    finishProvenance == null ? provenance : finishProvenance);
        }
    }
}
