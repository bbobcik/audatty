package cz.auderis.audatty.app;

import com.google.inject.Inject;
import cz.auderis.audatty.ssh.SshConnectionParameters;
import cz.auderis.audatty.ssh.SshConnectionState;
import cz.auderis.audatty.ssh.SshShellSession;
import cz.auderis.audatty.ssh.SshShellSessionConnector;
import cz.auderis.audatty.ssh.SshShellSessionEvent;
import cz.auderis.audatty.ssh.SshShellSessionEventType;
import cz.auderis.audatty.terminal.swing.TerminalPanel;

import javax.swing.SwingUtilities;
import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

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
        connectionExecutor.submit(() -> {
            try {
                activeSession = connector.connect(parameters, terminalPanel.estimateTerminalSize(), this::handleEvent);
            } catch (IOException exception) {
                reportFailure(exception);
            }
        });
    }

    public void disconnect() {
        SshShellSession session = activeSession;
        if (session == null) {
            return;
        }
        connectionExecutor.submit(() -> {
            try {
                session.close();
                activeSession = null;
            } catch (IOException exception) {
                reportFailure(exception);
            }
        });
    }

    private void writeInput(byte[] bytes) {
        SshShellSession session = activeSession;
        if (session == null || session.state() != SshConnectionState.CONNECTED) {
            return;
        }
        try {
            session.write(bytes);
        } catch (IOException exception) {
            reportFailure(exception);
        }
    }

    private void handleEvent(SshShellSessionEvent event) {
        if (event.type() == SshShellSessionEventType.OUTPUT) {
            SwingUtilities.invokeLater(() -> terminalPanel.acceptOutput(event.bytes()));
        } else if (event.type() == SshShellSessionEventType.STATE) {
            reportStatus(event.message());
        } else if (event.type() == SshShellSessionEventType.FAILURE) {
            reportStatus("FAILED: " + event.message());
        } else if (event.type() == SshShellSessionEventType.CLOSED) {
            reportStatus("CLOSED");
        }
    }

    private void reportFailure(Exception exception) {
        reportStatus("FAILED: " + exception.getMessage());
    }

    private void reportStatus(String status) {
        SwingUtilities.invokeLater(() -> statusConsumer.accept(status));
    }
}
