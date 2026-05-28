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
    private volatile SshShellSession activeSession;
    private volatile Consumer<String> statusConsumer = ignored -> {
    };

    @Inject
    public TerminalSessionCoordinator(TerminalPanel terminalPanel, SshShellSessionConnector connector) {
        this.terminalPanel = terminalPanel;
        this.connector = connector;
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

    public void setStatusConsumer(Consumer<String> statusConsumer) {
        this.statusConsumer = statusConsumer == null ? ignored -> {
        } : statusConsumer;
    }

    public void connect(SshConnectionParameters parameters) {
        reportStatus("CONNECTING");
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

    public void disconnect() {
        SshShellSession session = activeSession;
        if (session == null) {
            log.debug("SSH session disconnect requested with no active session");
            return;
        }
        log.info("SSH session disconnect requested");
        connectionExecutor.submit(() -> {
            try {
                session.close();
                activeSession = null;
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
            SwingUtilities.invokeLater(() -> terminalPanel.acceptOutput(event.bytes()));
        } else if (event.type() == SshShellSessionEventType.STATE) {
            log.info("SSH session state changed to {}", event.message());
            reportStatus(event.message());
            if (SshConnectionState.CONNECTED.name().equals(event.message())) {
                SwingUtilities.invokeLater(terminalPanel::requestFocusInWindow);
            }
        } else if (event.type() == SshShellSessionEventType.FAILURE) {
            log.warn("SSH session failure reported: {}", event.message());
            reportStatus("FAILED: " + event.message());
        } else if (event.type() == SshShellSessionEventType.CLOSED) {
            log.info("SSH session channel closed");
            activeSession = null;
            reportStatus("CLOSED");
        }
    }

    private void reportFailure(Exception exception) {
        String message = exception.getMessage();
        if (message == null || message.isBlank()) {
            message = exception.getClass().getSimpleName();
        } else {
            message = exception.getClass().getSimpleName() + ": " + message;
        }
        reportStatus("FAILED: " + message);
    }

    private void reportStatus(String status) {
        SwingUtilities.invokeLater(() -> statusConsumer.accept(status));
    }

    private String authenticationKind(SshConnectionParameters parameters) {
        return switch (parameters.authentication()) {
            case SshAuthentication.Password ignored -> "password";
            case SshAuthentication.PublicKeyFile ignored -> "public-key";
        };
    }
}
