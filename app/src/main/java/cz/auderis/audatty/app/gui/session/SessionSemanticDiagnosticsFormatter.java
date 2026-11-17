package cz.auderis.audatty.app.gui.session;

import cz.auderis.audatty.app.semantic.SessionCurrentDirectory;
import cz.auderis.audatty.app.semantic.SessionSemanticSnapshot;
import cz.auderis.audatty.app.semantic.SessionTerminalFeatures;
import cz.auderis.audatty.terminal.core.TerminalSemanticEvent;

import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Optional;

/**
 * Provides session semantic diagnostics formatter behavior for desktop application code.
 */

final class SessionSemanticDiagnosticsFormatter {

    private static final DateTimeFormatter TIMESTAMP_FORMAT = DateTimeFormatter.ISO_OFFSET_DATE_TIME.withZone(ZoneOffset.UTC);

    /**
     * Coordinates the format helper behavior for the surrounding workflow.
     */
    String format(SessionSemanticSnapshot snapshot) {
        StringBuilder text = new StringBuilder();
        appendIdentity(text, snapshot);
        appendRuntime(text, snapshot);
        text.append("Connection state: ")
            .append(snapshot.connectionState()
                            .orElse("unknown"))
            .append(System.lineSeparator());
        text.append("Connection state source: ")
            .append(snapshot.connectionStateProvenance()
                            .map(provenance -> provenance.source() + " " + provenance.confidence())
                            .orElse("unknown"))
            .append(System.lineSeparator());
        appendConnectionHealth(text, snapshot);
        text.append("Shell state: ")
            .append(snapshot.shellState())
            .append(System.lineSeparator());
        text.append("Shell state source: ")
            .append(snapshot.shellStateProvenance()
                            .map(provenance -> provenance.source() + " " + provenance.confidence())
                            .orElse("unknown"))
            .append(System.lineSeparator());
        text.append("Last exit status: ")
            .append(snapshot.lastExitStatus()
                            .map(Object::toString)
                            .orElse("unknown"))
            .append(System.lineSeparator());
        text.append("Last exit status source: ")
            .append(snapshot.lastExitStatusProvenance()
                            .map(provenance -> provenance.source() + " " + provenance.confidence())
                            .orElse("unknown"))
            .append(System.lineSeparator());
        text.append("Updated: ")
            .append(TIMESTAMP_FORMAT.format(snapshot.updatedAt()))
            .append(System.lineSeparator());
        text.append(System.lineSeparator());
        appendCurrentDirectory(text, snapshot.currentDirectory());
        text.append(System.lineSeparator());
        appendTerminalFeatures(text, snapshot.terminalFeatures());
        appendTerminalSize(text, snapshot);
        appendParserPolicy(text, snapshot);
        appendTerminalIdentity(text, snapshot);
        appendFeaturePolicy(text, snapshot);
        text.append(System.lineSeparator());
        appendDiscrepancies(text, snapshot);
        text.append(System.lineSeparator());
        appendConnectionSteps(text, snapshot);
        text.append(System.lineSeparator());
        appendRecentEvents(text, snapshot);
        text.append(System.lineSeparator());
        appendHyperlinkRanges(text, snapshot);
        text.append(System.lineSeparator());
        appendCommandTranscript(text, snapshot);
        text.append(System.lineSeparator());
        appendHeuristicObservations(text, snapshot);
        text.append(System.lineSeparator());
        appendLocalActivities(text, snapshot);
        return text.toString();
    }

    /**
     * Appends the append identity data to the current result.
     */
    private void appendIdentity(StringBuilder text, SessionSemanticSnapshot snapshot) {
        text.append("Session identity")
            .append(System.lineSeparator());
        if (snapshot.identity()
                    .isEmpty()) {
            text.append("  Session ID: unknown")
                .append(System.lineSeparator());
            return;
        }
        var identity = snapshot.identity()
                               .get();
        text.append("  Session ID: ")
            .append(blankToUnknown(identity.sessionId()))
            .append(System.lineSeparator());
        text.append("  Saved server ID: ")
            .append(blankToUnknown(identity.savedServerId()))
            .append(System.lineSeparator());
        text.append("  Title: ")
            .append(blankToUnknown(identity.title()))
            .append(System.lineSeparator());
        text.append("  Remote host: ")
            .append(blankToUnknown(identity.remoteHost()))
            .append(System.lineSeparator());
        text.append("  Remote port: ")
            .append(identity.remotePort())
            .append(System.lineSeparator());
        text.append("  Username: ")
            .append(blankToUnknown(identity.username()))
            .append(System.lineSeparator());
        text.append("  Source: ")
            .append(snapshot.identityProvenance()
                            .map(provenance -> provenance.source() + " " + provenance.confidence())
                            .orElse("unknown"))
            .append(System.lineSeparator());
    }

    /**
     * Appends the append runtime data to the current result.
     */
    private void appendRuntime(StringBuilder text, SessionSemanticSnapshot snapshot) {
        text.append("Runtime")
            .append(System.lineSeparator());
        text.append("  Started: ")
            .append(snapshot.sessionStartedAt()
                            .map(TIMESTAMP_FORMAT::format)
                            .orElse("unknown"))
            .append(System.lineSeparator());
        text.append("  Selected: ")
            .append(snapshot.selected()
                            .map(Object::toString)
                            .orElse("unknown"))
            .append(System.lineSeparator());
        text.append("  Last activity: ")
            .append(snapshot.lastActivityAt()
                            .map(TIMESTAMP_FORMAT::format)
                            .orElse("unknown"))
            .append(System.lineSeparator());
        text.append("  Source: ")
            .append(snapshot.runtimeProvenance()
                            .map(provenance -> provenance.source() + " " + provenance.confidence())
                            .orElse("unknown"))
            .append(System.lineSeparator());
    }

    /**
     * Appends the append connection health data to the current result.
     */
    private void appendConnectionHealth(StringBuilder text, SessionSemanticSnapshot snapshot) {
        text.append("Connection health")
            .append(System.lineSeparator());
        text.append("  Bytes received: ")
            .append(snapshot.connectionHealth()
                            .bytesReceived())
            .append(System.lineSeparator());
        text.append("  Bytes sent: ")
            .append(snapshot.connectionHealth()
                            .bytesSent())
            .append(System.lineSeparator());
        text.append("  Last receive: ")
            .append(snapshot.connectionHealth()
                            .lastReceivedAt()
                            .map(TIMESTAMP_FORMAT::format)
                            .orElse("unknown"))
            .append(System.lineSeparator());
        text.append("  Last send: ")
            .append(snapshot.connectionHealth()
                            .lastSentAt()
                            .map(TIMESTAMP_FORMAT::format)
                            .orElse("unknown"))
            .append(System.lineSeparator());
        text.append("  Reconnect count: ")
            .append(snapshot.connectionHealth()
                            .reconnectCount())
            .append(System.lineSeparator());
    }

    /**
     * Appends the append current directory data to the current result.
     */
    private void appendCurrentDirectory(StringBuilder text, Optional<SessionCurrentDirectory> currentDirectory) {
        text.append("Current directory")
            .append(System.lineSeparator());
        if (currentDirectory.isEmpty()) {
            text.append("  Path: unknown")
                .append(System.lineSeparator());
            return;
        }
        SessionCurrentDirectory directory = currentDirectory.get();
        text.append("  Path: ")
            .append(blankToUnknown(directory.path()))
            .append(System.lineSeparator());
        text.append("  Announced host: ")
            .append(blankToUnknown(directory.host()))
            .append(System.lineSeparator());
        text.append("  SSH destination: ")
            .append(blankToUnknown(directory.expectedHost()))
            .append(System.lineSeparator());
        text.append("  Announced host differs from SSH destination: ")
            .append(directory.hostMismatch())
            .append(System.lineSeparator());
        text.append("  Source: ")
            .append(directory.provenance()
                             .source())
            .append(System.lineSeparator());
        text.append("  Confidence: ")
            .append(directory.provenance()
                             .confidence())
            .append(System.lineSeparator());
        text.append("  Observed: ")
            .append(TIMESTAMP_FORMAT.format(directory.observedAt()))
            .append(System.lineSeparator());
    }

    /**
     * Appends the append terminal features data to the current result.
     */
    private void appendTerminalFeatures(StringBuilder text, SessionTerminalFeatures terminalFeatures) {
        text.append("Terminal features")
            .append(System.lineSeparator());
        text.append("  Focus reporting: ")
            .append(terminalFeatures.focusReporting())
            .append(System.lineSeparator());
        text.append("  Cursor shape: ")
            .append(terminalFeatures.cursorShape())
            .append(System.lineSeparator());
        text.append("  Bracketed paste: ")
            .append(terminalFeatures.bracketedPaste())
            .append(System.lineSeparator());
        text.append("  Synchronized output: ")
            .append(terminalFeatures.synchronizedOutput())
            .append(System.lineSeparator());
        text.append("  Mouse mode: ")
            .append(terminalFeatures.mouseMode())
            .append(System.lineSeparator());
    }

    /**
     * Appends the append terminal size data to the current result.
     */
    private void appendTerminalSize(StringBuilder text, SessionSemanticSnapshot snapshot) {
        text.append("  Size: ")
            .append(snapshot.terminalSize()
                            .map(size -> size.columns() + "x" + size.rows())
                            .orElse("unknown"))
            .append(System.lineSeparator());
        text.append("  Size source: ")
            .append(snapshot.terminalSizeProvenance()
                            .map(provenance -> provenance.source() + " " + provenance.confidence())
                            .orElse("unknown"))
            .append(System.lineSeparator());
        text.append("  Focused: ")
            .append(snapshot.terminalFocused()
                            .map(Object::toString)
                            .orElse("unknown"))
            .append(System.lineSeparator());
        text.append("  Focus source: ")
            .append(snapshot.terminalFocusProvenance()
                            .map(provenance -> provenance.source() + " " + provenance.confidence())
                            .orElse("unknown"))
            .append(System.lineSeparator());
        text.append("  Alternate screen: ")
            .append(snapshot.alternateScreen()
                            .map(Object::toString)
                            .orElse("unknown"))
            .append(System.lineSeparator());
        text.append("  Alternate screen source: ")
            .append(snapshot.alternateScreenProvenance()
                            .map(provenance -> provenance.source() + " " + provenance.confidence())
                            .orElse("unknown"))
            .append(System.lineSeparator());
        text.append("  Special keys sent to server: ")
            .append(snapshot.specialKeysSentToServer()
                            .map(Object::toString)
                            .orElse("unknown"))
            .append(System.lineSeparator());
        text.append("  Special key mode source: ")
            .append(snapshot.specialKeyModeProvenance()
                            .map(provenance -> provenance.source() + " " + provenance.confidence())
                            .orElse("unknown"))
            .append(System.lineSeparator());
    }

    /**
     * Appends the append parser policy data to the current result.
     */
    private void appendParserPolicy(StringBuilder text, SessionSemanticSnapshot snapshot) {
        text.append("  Parser plug-in: ")
            .append(snapshot.parserPluginId()
                            .orElse("unknown"))
            .append(System.lineSeparator());
        text.append("  Parser plug-in source: ")
            .append(snapshot.parserPluginProvenance()
                            .map(provenance -> provenance.source() + " " + provenance.confidence())
                            .orElse("unknown"))
            .append(System.lineSeparator());
    }

    /**
     * Appends the append terminal identity data to the current result.
     */
    private void appendTerminalIdentity(StringBuilder text, SessionSemanticSnapshot snapshot) {
        text.append("  Advertised TERM: ")
            .append(snapshot.terminalIdentity()
                            .map(identity -> identity.term())
                            .orElse("unknown"))
            .append(System.lineSeparator());
        text.append("  Advertised environment names: ")
            .append(snapshot.terminalIdentity()
                            .map(identity -> identity.environmentVariableNames()
                                                     .isEmpty()
                                    ? "none"
                                    : String.join(",", identity.environmentVariableNames()))
                            .orElse("unknown"))
            .append(System.lineSeparator());
        text.append("  Terminal identity source: ")
            .append(snapshot.terminalIdentity()
                            .map(identity -> identity.provenance()
                                                     .source() + " " + identity.provenance()
                                                                               .confidence())
                            .orElse("unknown"))
            .append(System.lineSeparator());
    }

    /**
     * Appends the append feature policy data to the current result.
     */
    private void appendFeaturePolicy(StringBuilder text, SessionSemanticSnapshot snapshot) {
        text.append("  Paste policy: ")
            .append(snapshot.featurePolicy()
                            .map(policy -> policy.pastePolicy())
                            .orElse("unknown"))
            .append(System.lineSeparator());
        text.append("  Remote clipboard policy: ")
            .append(snapshot.featurePolicy()
                            .map(policy -> policy.remoteClipboardPolicy())
                            .orElse("unknown"))
            .append(System.lineSeparator());
        text.append("  Hyperlink policy: ")
            .append(snapshot.featurePolicy()
                            .map(policy -> policy.hyperlinkPolicy())
                            .orElse("unknown"))
            .append(System.lineSeparator());
        text.append("  Inline graphics policy: ")
            .append(snapshot.featurePolicy()
                            .map(policy -> policy.inlineGraphicsPolicy())
                            .orElse("unknown"))
            .append(System.lineSeparator());
        text.append("  Feature policy source: ")
            .append(snapshot.featurePolicyProvenance()
                            .map(provenance -> provenance.source() + " " + provenance.confidence())
                            .orElse("unknown"))
            .append(System.lineSeparator());
    }

    /**
     * Appends the append discrepancies data to the current result.
     */
    private void appendDiscrepancies(StringBuilder text, SessionSemanticSnapshot snapshot) {
        text.append("Semantic discrepancies: ")
            .append(snapshot.discrepancies()
                            .size())
            .append(System.lineSeparator());
        snapshot.discrepancies()
                .forEach(discrepancy -> text.append("  ")
                                            .append(discrepancy.type())
                                            .append(" severity=")
                                            .append(discrepancy.severity())
                                            .append(" source=")
                                            .append(blankToUnknown(discrepancy.source()))
                                            .append(" observed=")
                                            .append(TIMESTAMP_FORMAT.format(discrepancy.observedAt()))
                                            .append(System.lineSeparator()));
    }

    /**
     * Appends the append connection steps data to the current result.
     */
    private void appendConnectionSteps(StringBuilder text, SessionSemanticSnapshot snapshot) {
        text.append("Recent connection steps: ")
            .append(snapshot.recentConnectionSteps()
                            .size())
            .append(System.lineSeparator());
        snapshot.recentConnectionSteps()
                .forEach(step -> text.append("  ")
                                     .append(step.step())
                                     .append(" status=")
                                     .append(step.status())
                                     .append(" source=")
                                     .append(blankToUnknown(step.source()))
                                     .append(step.detail()
                                                 .isBlank() ? "" : " detail=" + singleLine(step.detail()))
                                     .append(" observed=")
                                     .append(TIMESTAMP_FORMAT.format(step.observedAt()))
                                     .append(System.lineSeparator()));
    }

    /**
     * Appends the append recent events data to the current result.
     */
    private void appendRecentEvents(StringBuilder text, SessionSemanticSnapshot snapshot) {
        text.append("Recent terminal semantic events: ")
            .append(snapshot.recentTerminalEvents()
                            .size())
            .append(System.lineSeparator());
        for (TerminalSemanticEvent event : snapshot.recentTerminalEvents()) {
            text.append("  ")
                .append(event.type())
                .append(" kind=")
                .append(event.stringControlKind())
                .append(" bytes=")
                .append(event.payloadBytes())
                .append(System.lineSeparator());
        }
    }

    /**
     * Appends the append hyperlink ranges data to the current result.
     */
    private void appendHyperlinkRanges(StringBuilder text, SessionSemanticSnapshot snapshot) {
        text.append("Recent hyperlink ranges: ")
            .append(snapshot.recentHyperlinkRanges()
                            .size())
            .append(System.lineSeparator());
        snapshot.recentHyperlinkRanges()
                .forEach(range -> text.append("  ")
                                      .append(blankToUnknown(range.uriScheme()))
                                      .append(" start=")
                                      .append(range.startColumn())
                                      .append(",")
                                      .append(range.startRow())
                                      .append(" end=")
                                      .append(range.endColumn())
                                      .append(",")
                                      .append(range.endRow())
                                      .append(" source=")
                                      .append(range.provenance()
                                                   .source())
                                      .append(" ")
                                      .append(range.provenance()
                                                   .confidence())
                                      .append(System.lineSeparator()));
    }

    /**
     * Appends the append command transcript data to the current result.
     */
    private void appendCommandTranscript(StringBuilder text, SessionSemanticSnapshot snapshot) {
        text.append("Recent command transcript entries: ")
            .append(snapshot.recentCommandTranscript()
                            .size())
            .append(System.lineSeparator());
        snapshot.recentCommandTranscript()
                .forEach(entry -> text.append("  #")
                                      .append(entry.sequence())
                                      .append(" complete=")
                                      .append(entry.complete())
                                      .append(" exit=")
                                      .append(entry.optionalExitStatus()
                                                   .map(Object::toString)
                                                   .orElse("unknown"))
                                      .append(" failed=")
                                      .append(entry.failed())
                                      .append(" cwd=")
                                      .append(blankToUnknown(entry.currentDirectory()))
                                      .append(" outputBytes=")
                                      .append(entry.outputBytes())
                                      .append(" started=")
                                      .append(TIMESTAMP_FORMAT.format(entry.startedAt()))
                                      .append(" finished=")
                                      .append(entry.optionalFinishedAt()
                                                   .map(TIMESTAMP_FORMAT::format)
                                                   .orElse("unknown"))
                                      .append(" source=")
                                      .append(entry.provenance()
                                                   .source())
                                      .append(" ")
                                      .append(entry.provenance()
                                                   .confidence())
                                      .append(System.lineSeparator()));
    }

    /**
     * Appends the append heuristic observations data to the current result.
     */
    private void appendHeuristicObservations(StringBuilder text, SessionSemanticSnapshot snapshot) {
        text.append("Recent heuristic observations: ")
            .append(snapshot.recentHeuristicObservations()
                            .size())
            .append(System.lineSeparator());
        snapshot.recentHeuristicObservations()
                .forEach(observation -> text.append("  ")
                                            .append(observation.kind())
                                            .append(" source=")
                                            .append(observation.source())
                                            .append(" confidence=")
                                            .append(observation.confidence())
                                            .append(" observed=")
                                            .append(TIMESTAMP_FORMAT.format(observation.observedAt()))
                                            .append(System.lineSeparator()));
    }

    /**
     * Appends the append local activities data to the current result.
     */
    private void appendLocalActivities(StringBuilder text, SessionSemanticSnapshot snapshot) {
        text.append("Recent local activities: ")
            .append(snapshot.recentLocalActivities()
                            .size())
            .append(System.lineSeparator());
        snapshot.recentLocalActivities()
                .forEach(activity -> text.append("  ")
                                         .append(activity.type())
                                         .append(" source=")
                                         .append(activity.source())
                                         .append(" observed=")
                                         .append(TIMESTAMP_FORMAT.format(activity.observedAt()))
                                         .append(System.lineSeparator()));
    }

    private String blankToUnknown(String value) {
        return value == null || value.isBlank() ? "unknown" : singleLine(value);
    }

    private String singleLine(String value) {
        return value.replace("\\", "\\\\")
                    .replace("\r", "\\r")
                    .replace("\n", "\\n")
                    .replace("\u000B", "\\u000b")
                    .replace("\f", "\\f")
                    .replace("\u0085", "\\u0085")
                    .replace("\u2028", "\\u2028")
                    .replace("\u2029", "\\u2029");
    }

}
