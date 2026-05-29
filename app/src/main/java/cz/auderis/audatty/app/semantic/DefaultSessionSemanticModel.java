package cz.auderis.audatty.app.semantic;

import cz.auderis.audatty.terminal.core.TerminalSemanticEvent;
import cz.auderis.audatty.terminal.core.TerminalSemanticEventType;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public final class DefaultSessionSemanticModel implements SessionSemanticStateSource, SessionSemanticEventSink {

    private static final int DEFAULT_RECENT_EVENT_LIMIT = 100;

    private final Clock clock;
    private final int recentEventLimit;
    private final List<TerminalSemanticEvent> recentTerminalEvents;
    private SessionCurrentDirectory currentDirectory;
    private SessionShellState shellState;
    private Integer lastExitStatus;
    private Instant updatedAt;

    public DefaultSessionSemanticModel() {
        this(Clock.systemUTC(), DEFAULT_RECENT_EVENT_LIMIT);
    }

    public DefaultSessionSemanticModel(Clock clock, int recentEventLimit) {
        if (recentEventLimit < 1) {
            throw new IllegalArgumentException("Recent semantic event limit must be positive");
        }
        this.clock = clock == null ? Clock.systemUTC() : clock;
        this.recentEventLimit = recentEventLimit;
        this.recentTerminalEvents = new ArrayList<>();
        this.shellState = SessionShellState.UNKNOWN;
        this.updatedAt = this.clock.instant();
    }

    @Override
    public synchronized SessionSemanticSnapshot snapshot() {
        return new SessionSemanticSnapshot(
                Optional.ofNullable(currentDirectory),
                shellState,
                Optional.ofNullable(lastExitStatus),
                updatedAt,
                recentTerminalEvents);
    }

    @Override
    public synchronized void acceptTerminalEvent(TerminalSemanticEvent event) {
        if (event == null) {
            return;
        }
        Instant now = clock.instant();
        addRecentEvent(event);
        if (event.type() == TerminalSemanticEventType.CURRENT_DIRECTORY) {
            currentDirectory = new SessionCurrentDirectory(
                    event.attributes().getOrDefault("uri", ""),
                    event.attributes().getOrDefault("host", ""),
                    event.attributes().getOrDefault("path", ""),
                    now);
        } else if (event.type() == TerminalSemanticEventType.SHELL_INTEGRATION_MARKER) {
            applyShellMarker(event);
        }
        updatedAt = now;
    }

    private void addRecentEvent(TerminalSemanticEvent event) {
        recentTerminalEvents.add(event);
        while (recentTerminalEvents.size() > recentEventLimit) {
            recentTerminalEvents.removeFirst();
        }
    }

    private void applyShellMarker(TerminalSemanticEvent event) {
        String marker = event.attributes().getOrDefault("marker", "");
        if ("A".equals(marker)) {
            shellState = SessionShellState.PROMPT_RENDERING;
        } else if ("B".equals(marker)) {
            shellState = SessionShellState.PROMPT_IDLE;
        } else if ("C".equals(marker)) {
            shellState = SessionShellState.COMMAND_RUNNING;
            lastExitStatus = null;
        } else if ("D".equals(marker)) {
            shellState = SessionShellState.COMMAND_FINISHED;
            lastExitStatus = parseExitStatus(event.attributes().get("parameters"));
        }
    }

    private Integer parseExitStatus(String parameters) {
        if (parameters == null || parameters.isBlank()) {
            return null;
        }
        String firstParameter = parameters.split(";", 2)[0];
        try {
            return Integer.parseInt(firstParameter);
        } catch (NumberFormatException exception) {
            return null;
        }
    }

}
