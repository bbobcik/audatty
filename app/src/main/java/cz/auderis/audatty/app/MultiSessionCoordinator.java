package cz.auderis.audatty.app;

import cz.auderis.audatty.app.session.TerminalSessionCoordinator;
import cz.auderis.audatty.ssh.SshConnectionParameters;
import cz.auderis.audatty.terminal.swing.TerminalPanel;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiFunction;

/**
 * Provides multi session coordinator behavior for desktop application code.
 */

public final class MultiSessionCoordinator {

    private final Map<String, ManagedSession> sessions;
    private final BiFunction<String, TerminalPanel, TerminalSessionCoordinator> coordinatorFactory;
    private String selectedSessionId;

    public MultiSessionCoordinator(BiFunction<String, TerminalPanel, TerminalSessionCoordinator> coordinatorFactory) {
        this.coordinatorFactory = coordinatorFactory;
        this.sessions = new LinkedHashMap<>();
    }

    /**
     * Creates the create session result.
     */
    public ManagedSession createSession(String title, TerminalPanel terminalPanel, SshConnectionParameters parameters) {
        if (title == null || title.isBlank()) {
            throw new IllegalArgumentException("Session title must be specified");
        }
        if (terminalPanel == null) {
            throw new IllegalArgumentException("Terminal panel must be specified");
        }
        if (parameters == null) {
            throw new IllegalArgumentException("Connection parameters must be specified");
        }
        String id = UUID.randomUUID()
                        .toString();
        TerminalSessionCoordinator coordinator = coordinatorFactory.apply(id, terminalPanel);
        ManagedSession session = new ManagedSession(id, title, terminalPanel, coordinator);
        sessions.put(id, session);
        selectedSessionId = id;
        coordinator.connect(parameters);
        return session;
    }

    /**
     * Selects the select session target.
     */
    public Optional<ManagedSession> selectSession(String sessionId) {
        if (!sessions.containsKey(sessionId)) {
            return Optional.empty();
        }
        selectedSessionId = sessionId;
        return selectedSession();
    }

    /**
     * Selects the selected session target.
     */
    public Optional<ManagedSession> selectedSession() {
        return selectedSessionId == null ? Optional.empty() : Optional.ofNullable(sessions.get(selectedSessionId));
    }

    /**
     * Handles the sessions operation.
     */
    public List<ManagedSession> sessions() {
        return List.copyOf(sessions.values());
    }

    /**
     * Handles the disconnect selected session operation.
     */
    public void disconnectSelectedSession() {
        selectedSession().ifPresent(session -> session.coordinator()
                                                      .disconnect());
    }

    /**
     * Handles the reconnect selected session operation.
     */
    public void reconnectSelectedSession() {
        selectedSession().ifPresent(session -> session.coordinator()
                                                      .reconnect());
    }

    /**
     * Returns whether close session is true for the current state.
     */
    public boolean closeSession(String sessionId) {
        ManagedSession removed = sessions.remove(sessionId);
        if (removed == null) {
            return false;
        }
        removed.coordinator()
               .close();
        if (sessionId.equals(selectedSessionId)) {
            selectedSessionId = sessions.isEmpty() ? null : sessions.keySet()
                                                                    .iterator()
                                                                    .next();
        }
        return true;
    }

    /**
     * Carries managed session data across desktop application boundaries.
     */
    public record ManagedSession(
            String id,
            String title,
            TerminalPanel terminalPanel,
            TerminalSessionCoordinator coordinator
    ) {
    }
}
