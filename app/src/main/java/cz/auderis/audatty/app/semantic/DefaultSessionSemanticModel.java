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
    private final List<SessionLocalActivity> recentLocalActivities;
    private SessionCurrentDirectory currentDirectory;
    private SessionShellState shellState;
    private Integer lastExitStatus;
    private SessionTerminalFeatures terminalFeatures;
    private String remoteHost;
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
        this.recentLocalActivities = new ArrayList<>();
        this.shellState = SessionShellState.UNKNOWN;
        this.terminalFeatures = SessionTerminalFeatures.defaults();
        this.remoteHost = "";
        this.updatedAt = this.clock.instant();
    }

    public synchronized void setRemoteHost(String remoteHost) {
        this.remoteHost = remoteHost == null ? "" : remoteHost;
        updatedAt = clock.instant();
    }

    @Override
    public synchronized SessionSemanticSnapshot snapshot() {
        return new SessionSemanticSnapshot(
                Optional.ofNullable(currentDirectory),
                shellState,
                Optional.ofNullable(lastExitStatus),
                terminalFeatures,
                updatedAt,
                recentTerminalEvents,
                recentLocalActivities);
    }

    public synchronized void recordLocalActivity(SessionLocalActivityType type, String source, java.util.Map<String, String> attributes) {
        Instant now = clock.instant();
        recentLocalActivities.add(new SessionLocalActivity(type, source, now, attributes));
        while (recentLocalActivities.size() > recentEventLimit) {
            recentLocalActivities.removeFirst();
        }
        updatedAt = now;
    }

    @Override
    public synchronized void acceptTerminalEvent(TerminalSemanticEvent event) {
        if (event == null) {
            return;
        }
        Instant now = clock.instant();
        addRecentEvent(event);
        if (event.type() == TerminalSemanticEventType.CURRENT_DIRECTORY) {
            String announcedHost = event.attributes().getOrDefault("host", "");
            currentDirectory = new SessionCurrentDirectory(
                    event.attributes().getOrDefault("uri", ""),
                    announcedHost,
                    event.attributes().getOrDefault("path", ""),
                    remoteHost,
                    hostMismatch(announcedHost, remoteHost),
                    now);
        } else if (event.type() == TerminalSemanticEventType.SHELL_INTEGRATION_MARKER) {
            applyShellMarker(event);
        } else if (event.type() == TerminalSemanticEventType.TERMINAL_MODE_CHANGED) {
            terminalFeatures = terminalFeatures.withMode(
                    event.attributes().getOrDefault("mode", ""),
                    Boolean.parseBoolean(event.attributes().getOrDefault("enabled", "false")));
        } else if (event.type() == TerminalSemanticEventType.CURSOR_SHAPE_CHANGED) {
            terminalFeatures = terminalFeatures.withCursorShape(event.attributes().getOrDefault("shape", "DEFAULT"));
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

    private boolean hostMismatch(String announcedHost, String expectedHost) {
        return !announcedHost.isBlank()
                && !expectedHost.isBlank()
                && !announcedHost.equalsIgnoreCase(expectedHost);
    }

}
