package cz.auderis.audatty.app.semantic;

import cz.auderis.audatty.terminal.core.TerminalSemanticEvent;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public record SessionSemanticSnapshot(
        Optional<SessionCurrentDirectory> currentDirectory,
        SessionShellState shellState,
        Optional<Integer> lastExitStatus,
        SessionTerminalFeatures terminalFeatures,
        Instant updatedAt,
        List<TerminalSemanticEvent> recentTerminalEvents,
        List<SessionLocalActivity> recentLocalActivities) {

    public SessionSemanticSnapshot {
        currentDirectory = currentDirectory == null ? Optional.empty() : currentDirectory;
        if (shellState == null) {
            throw new IllegalArgumentException("Shell state must be specified");
        }
        lastExitStatus = lastExitStatus == null ? Optional.empty() : lastExitStatus;
        terminalFeatures = terminalFeatures == null ? SessionTerminalFeatures.defaults() : terminalFeatures;
        if (updatedAt == null) {
            throw new IllegalArgumentException("Update time must be specified");
        }
        recentTerminalEvents = recentTerminalEvents == null ? List.of() : List.copyOf(recentTerminalEvents);
        recentLocalActivities = recentLocalActivities == null ? List.of() : List.copyOf(recentLocalActivities);
    }

    public static SessionSemanticSnapshot empty(Instant updatedAt) {
        return new SessionSemanticSnapshot(
                Optional.empty(),
                SessionShellState.UNKNOWN,
                Optional.empty(),
                SessionTerminalFeatures.defaults(),
                updatedAt,
                List.of(),
                List.of());
    }

}
