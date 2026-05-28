package cz.auderis.audatty.app;

import cz.auderis.audatty.ssh.SshConnectionParameters;
import cz.auderis.audatty.terminal.swing.TerminalPanel;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiFunction;

public final class MultiSessionCoordinator {

    private final Map<String, ManagedSession> sessions;
    private final BiFunction<String, TerminalPanel, TerminalSessionCoordinator> coordinatorFactory;
    private String selectedSessionId;

    public MultiSessionCoordinator(BiFunction<String, TerminalPanel, TerminalSessionCoordinator> coordinatorFactory) {
        this.coordinatorFactory = coordinatorFactory;
        this.sessions = new LinkedHashMap<>();
    }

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
        String id = UUID.randomUUID().toString();
        TerminalSessionCoordinator coordinator = coordinatorFactory.apply(id, terminalPanel);
        ManagedSession session = new ManagedSession(id, title, terminalPanel, coordinator, parameters);
        sessions.put(id, session);
        selectedSessionId = id;
        coordinator.connect(parameters);
        return session;
    }

    public Optional<ManagedSession> selectedSession() {
        return selectedSessionId == null ? Optional.empty() : Optional.ofNullable(sessions.get(selectedSessionId));
    }

    public Optional<ManagedSession> selectSession(String sessionId) {
        if (!sessions.containsKey(sessionId)) {
            return Optional.empty();
        }
        selectedSessionId = sessionId;
        return selectedSession();
    }

    public List<ManagedSession> sessions() {
        return List.copyOf(sessions.values());
    }

    public void disconnectSelectedSession() {
        selectedSession().ifPresent(session -> session.coordinator().disconnect());
    }

    public void reconnectSelectedSession() {
        selectedSession().ifPresent(session -> session.coordinator().reconnect());
    }

    public boolean closeSession(String sessionId) {
        ManagedSession removed = sessions.remove(sessionId);
        if (removed == null) {
            return false;
        }
        removed.coordinator().disconnect();
        if (sessionId.equals(selectedSessionId)) {
            selectedSessionId = sessions.isEmpty() ? null : sessions.keySet().iterator().next();
        }
        return true;
    }

    public record ManagedSession(
            String id,
            String title,
            TerminalPanel terminalPanel,
            TerminalSessionCoordinator coordinator,
            SshConnectionParameters parameters
    ) {
    }
}
