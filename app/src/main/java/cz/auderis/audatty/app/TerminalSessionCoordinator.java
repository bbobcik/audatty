package cz.auderis.audatty.app;

import com.google.inject.Inject;
import cz.auderis.audatty.ssh.SshAuthentication;
import cz.auderis.audatty.ssh.SshConnectionParameters;
import cz.auderis.audatty.ssh.SshConnectionState;
import cz.auderis.audatty.ssh.SshShellSession;
import cz.auderis.audatty.ssh.SshShellSessionConnector;
import cz.auderis.audatty.ssh.SshShellSessionEvent;
import cz.auderis.audatty.ssh.SshShellSessionEventType;
import cz.auderis.audatty.terminal.swing.TerminalPanel;
import lombok.extern.slf4j.Slf4j;

import javax.swing.SwingUtilities;
import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

@Slf4j
public final class TerminalSessionCoordinator {

    private final TerminalPanel terminalPanel;
    private final SshShellSessionConnector connector;
    private final ExecutorService connectionExecutor;
    private final UserDiagnosticMapper diagnosticMapper;
    private volatile SshShellSession activeSession;
    private volatile SshConnectionParameters pendingParameters;
    private volatile SshConnectionParameters reconnectParameters;
    private volatile Consumer<TerminalSessionStatus> statusConsumer = ignored -> {
    };
    private volatile Consumer<UserDiagnostic> diagnosticConsumer = ignored -> {
    };
    private volatile SshConnectionState currentState = SshConnectionState.DISCONNECTED;

    @Inject
    public TerminalSessionCoordinator(TerminalPanel terminalPanel, SshShellSessionConnector connector) {
        this.terminalPanel = terminalPanel;
        this.connector = connector;
        this.diagnosticMapper = new UserDiagnosticMapper();
        this.connectionExecutor = Executors.newSingleThreadExecutor(Thread.ofVirtual().name("audatty-connector-", 0).factory());
        terminalPanel.addInputListener(this::writeInput);
        terminalPanel.addSizeListener(size -> {
            SshShellSession session = activeSession;
            if (session != null) {
                try {
                    session.resize(size);
                } catch (IOException exception) {
                    reportFailure(exception);
                }
            }
        });
    }

    public void setStatusConsumer(Consumer<TerminalSessionStatus> statusConsumer) {
        this.statusConsumer = statusConsumer == null ? ignored -> {
        } : statusConsumer;
    }

    public void setDiagnosticConsumer(Consumer<UserDiagnostic> diagnosticConsumer) {
        this.diagnosticConsumer = diagnosticConsumer == null ? ignored -> {
        } : diagnosticConsumer;
    }

    public void connect(SshConnectionParameters parameters) {
        if (currentState == SshConnectionState.CONNECTING || currentState == SshConnectionState.DISCONNECTING) {
            log.debug("Ignoring connect request while state is {}", currentState);
            return;
        }
        pendingParameters = parameters;
        reportStatus(SshConnectionState.CONNECTING, "CONNECTING");
        log.info(
                "SSH session connect requested host={} port={} username={} authentication={}",
                parameters.host(),
                parameters.port(),
                parameters.username(),
                authenticationKind(parameters));
        log.trace("Queueing SSH connection to {}:{} as {}", parameters.host(), parameters.port(), parameters.username());
        connectionExecutor.submit(() -> {
            try {
                activeSession = connector.connect(parameters, terminalPanel.currentTerminalSize(), this::handleEvent);
            } catch (Exception exception) {
                log.error("SSH connection failed", exception);
                reportFailure(exception);
            }
        });
    }

    public void reconnect() {
        SshConnectionParameters parameters = reconnectParameters;
        if (parameters == null || !canReconnect()) {
            log.debug("SSH reconnect requested without suitable previous connection");
            return;
        }
        SshShellSession session = activeSession;
        if (session == null) {
            connect(parameters);
            return;
        }
        reportStatus(SshConnectionState.DISCONNECTING, "DISCONNECTING");
        connectionExecutor.submit(() -> {
            try {
                session.close();
                activeSession = null;
                SwingUtilities.invokeLater(() -> connect(parameters));
            } catch (Exception exception) {
                log.error("SSH reconnect disconnect step failed", exception);
                reportFailure(exception);
            }
        });
    }

    public boolean canReconnect() {
        return reconnectParameters != null
                && currentState != SshConnectionState.CONNECTING
                && currentState != SshConnectionState.DISCONNECTING;
    }

    public boolean canConnect() {
        return currentState != SshConnectionState.CONNECTING
                && currentState != SshConnectionState.DISCONNECTING
                && currentState != SshConnectionState.CONNECTED;
    }

    public boolean canDisconnect() {
        return activeSession != null && currentState == SshConnectionState.CONNECTED;
    }

    public void disconnect() {
        SshShellSession session = activeSession;
        if (session == null) {
            log.debug("SSH session disconnect requested with no active session");
            return;
        }
        log.info("SSH session disconnect requested");
        reportStatus(SshConnectionState.DISCONNECTING, "DISCONNECTING");
        connectionExecutor.submit(() -> {
            try {
                session.close();
                activeSession = null;
                reportStatus(SshConnectionState.DISCONNECTED, "DISCONNECTED");
            } catch (Exception exception) {
                log.error("SSH disconnect failed", exception);
                reportFailure(exception);
            }
        });
    }

    private void writeInput(byte[] bytes) {
        SshShellSession session = activeSession;
        if (session == null || session.state() != SshConnectionState.CONNECTED) {
            log.trace(
                    "Dropping {} byte(s) of terminal input because session is {}",
                    bytes.length,
                    session == null ? "absent" : session.state());
            return;
        }
        try {
            session.write(bytes);
        } catch (IOException exception) {
            log.error("Writing terminal input to SSH failed", exception);
            reportFailure(exception);
        }
    }

    private void handleEvent(SshShellSessionEvent event) {
        if (event.type() == SshShellSessionEventType.OUTPUT) {
            SwingUtilities.invokeLater(() -> {
                terminalPanel.acceptOutput(event.bytes());
                statusConsumer.accept(new TerminalSessionStatus(currentState, currentState.name(), terminalPanel.alternateScreen()));
            });
        } else if (event.type() == SshShellSessionEventType.STATE) {
            log.info("SSH session state changed to {}", event.message());
            SshConnectionState state = parseState(event.message());
            reportStatus(state, state.name());
            if (SshConnectionState.CONNECTED.name().equals(event.message())) {
                reconnectParameters = reconnectableParameters(pendingParameters);
                SwingUtilities.invokeLater(terminalPanel::requestFocusInWindow);
            }
        } else if (event.type() == SshShellSessionEventType.FAILURE) {
            log.warn("SSH session failure reported: {}", event.message());
            UserDiagnostic diagnostic = diagnosticMapper.mapMessage(event.message());
            reportDiagnostic(diagnostic);
            reportStatus(SshConnectionState.FAILED, "FAILED: " + diagnostic.message());
        } else if (event.type() == SshShellSessionEventType.CLOSED) {
            log.info("SSH session channel closed");
            activeSession = null;
            reportStatus(SshConnectionState.DISCONNECTED, "REMOTE CLOSED");
        }
    }

    private void reportFailure(Exception exception) {
        UserDiagnostic diagnostic = diagnosticMapper.map(exception);
        reportDiagnostic(diagnostic);
        reportStatus(SshConnectionState.FAILED, "FAILED: " + diagnostic.message());
    }

    private void reportStatus(SshConnectionState state, String message) {
        currentState = state;
        TerminalSessionStatus status = new TerminalSessionStatus(state, message, terminalPanel.alternateScreen());
        SwingUtilities.invokeLater(() -> statusConsumer.accept(status));
    }

    private void reportDiagnostic(UserDiagnostic diagnostic) {
        SwingUtilities.invokeLater(() -> diagnosticConsumer.accept(diagnostic));
    }

    private String authenticationKind(SshConnectionParameters parameters) {
        return switch (parameters.authentication()) {
            case SshAuthentication.Password ignored -> "password";
            case SshAuthentication.PublicKeyFile ignored -> "public-key";
        };
    }

    private SshConnectionState parseState(String message) {
        try {
            return SshConnectionState.valueOf(message);
        } catch (IllegalArgumentException exception) {
            return SshConnectionState.FAILED;
        }
    }

    private SshConnectionParameters reconnectableParameters(SshConnectionParameters parameters) {
        if (parameters == null) {
            return null;
        }
        return switch (parameters.authentication()) {
            case SshAuthentication.Password ignored -> null;
            case SshAuthentication.PublicKeyFile publicKey -> new SshConnectionParameters(
                    parameters.host(),
                    parameters.port(),
                    parameters.username(),
                    new SshAuthentication.PublicKeyFile(publicKey.privateKeyFile()));
        };
    }
}
