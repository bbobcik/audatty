package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.sftp.DesktopTransfers;
import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import cz.auderis.audatty.app.gui.forwarding.NamedForwarding;
import cz.auderis.audatty.app.gui.mcp.McpDesktopControls;
import cz.auderis.audatty.app.gui.session.ActiveSessionNode;
import cz.auderis.audatty.app.gui.session.SessionWorkspace;
import cz.auderis.audatty.app.gui.session.TimeoutWarningSound;
import cz.auderis.audatty.app.gui.shell.StatusBarPanel;
import cz.auderis.audatty.app.gui.workspace.DesktopWorkspaceLayouts;
import cz.auderis.audatty.app.mcp.AppMcpSessionLifecycleService;
import cz.auderis.audatty.app.session.SystemSleepCoordinator;
import cz.auderis.audatty.mcp.api.McpRuntime;
import cz.auderis.audatty.settings.ApplicationSettings;
import cz.auderis.audatty.ssh.SftpTransferService;
import java.awt.Window;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import javax.swing.JFrame;
import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import org.slf4j.Logger;

/** Runs the frame lifetime and joins the resources which outlive its EDT. */
final class DesktopWindowLifecycle {
    interface Desktop {
        SessionWorkspace sessions();
        StatusBarPanel statusBar();
        DesktopWorkspaceLayouts layouts();
        ConnectionSettingsWriter connectionWriter();
        DesktopTransfers transfers();
        McpDesktopControls mcpControls();
        DesktopSessionInteraction interaction();
        DesktopSessionControls controls();
        ApplicationSettings settings();
        boolean canLeaveEditor();
        InputSequenceDesktop inputSequences();
        void retireSession(ActiveSessionNode session);
        void persistMainWindowLayout(ApplicationSettings settings);
        void refreshActionState();
        /** True while a lockout safety net may still restore a server. */
        default boolean safetyNetRunning() { return false; }
    }

    private final JFrame frame;
    private final Desktop desktop;
    private final SensitiveTextVault vault;
    private final SftpTransferService sftpTransferService;
    private final AppMcpSessionLifecycleService mcpSessionLifecycleService;
    private final NamedForwarding namedForwarding;
    private final McpRuntime mcpRuntime;
    private final Logger log;
    private final ApplicationShutdown shutdown;

    DesktopWindowLifecycle(JFrame frame, Desktop desktop, SensitiveTextVault vault, SftpTransferService sftpTransferService,
                           AppMcpSessionLifecycleService mcpSessionLifecycleService, NamedForwarding namedForwarding,
                           McpRuntime mcpRuntime, Logger log) {
        this.frame = frame;
        this.desktop = desktop;
        this.vault = vault;
        this.sftpTransferService = sftpTransferService;
        this.mcpSessionLifecycleService = mcpSessionLifecycleService;
        this.namedForwarding = namedForwarding;
        this.mcpRuntime = mcpRuntime;
        this.log = log;
        shutdown = new ApplicationShutdown(
                () -> desktop.sessions().sessions().stream().anyMatch(session -> session.coordinator().hasPendingCleanup() || session.pendingConnection())
                        || desktop.sessions().hasPendingRetirements()
                        || namedForwarding.hasActiveTunnels()
                        || desktop.transfers().hasPendingWork()
                        || desktop.safetyNetRunning()
                        || sftpTransferService.hasActiveOperations(),
                () -> confirmApplicationExit(frame),
                () -> beginShutdown(frame),
                SwingUtilities::invokeLater,
                this::startShutdownTimer,
                frame::dispose,
                () -> desktop.statusBar().setShutdownStatus("Closing Audatty…", null),
                message -> desktop.statusBar().setShutdownStatus(message, this::requestShutdown),
                message -> desktop.statusBar().setShutdownStatus(message, null));
    }

    void showReady() {
        var timeoutWarningSound = new TimeoutWarningSound(ApplicationPaths.audattyHome());
        var shellTimeoutTimer = new Timer(250, event -> desktop.controls().refreshShellTimeouts(timeoutWarningSound));
        shellTimeoutTimer.start();
        frame.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent event) {
                requestExit();
            }
            @Override public void windowClosed(WindowEvent event) {
                shellTimeoutTimer.stop();
                desktop.layouts().stopMonitoring();
                vault.lock();
            }
        });
        VaultScreenLock.install(frame, vault);
        DisplaySleepMonitor.install(frame, desktop.controls()::displayAsleep);
        SystemSleepCoordinator.install(frame, () -> desktop.settings().systemPreferences().wakePolicy(),
                () -> desktop.sessions().sessions().stream().map(session -> session.coordinator()).toList(),
                shutdown::acceptsSessions, vault::lock);
        frame.setLocationByPlatform(true);
        frame.pack();
        desktop.layouts().start(desktop.settings().uiLayoutSettings());
    }

    private void requestShutdown() { shutdown.request(); }

    boolean acceptsSessions() { return shutdown.acceptsSessions(); }

    void requestExit() {
        if (desktop.canLeaveEditor() && desktop.inputSequences().canClose()) shutdown.request();
    }

    private boolean confirmApplicationExit(JFrame frame) {
        Object[] choices = { "Exit Audatty", "Keep Open" };
        return ResizableOptionPane.showOptionDialog(frame,
                "Audatty has open or closing sessions, tunnels, or SFTP operations. Close them and exit?"
                        + (desktop.safetyNetRunning()
                        ? "\nA lockout safety net is still counting down on a server. Exiting does not stop it." : ""),
                "Exit Audatty", JOptionPane.DEFAULT_OPTION, JOptionPane.WARNING_MESSAGE,
                null, choices, choices[1]) == 0;
    }

    private Runnable startShutdownTimer(Runnable onTimeout) {
        Timer timer = new Timer(15_000, _ -> onTimeout.run());
        timer.setRepeats(false);
        timer.start();
        return timer::stop;
    }

    private CompletionStage<Void> beginShutdown(JFrame frame) {
        desktop.interaction().fullScreen().exit(false);
        vault.lock();
        if (desktop.connectionWriter().pending() != null) {
            return desktop.connectionWriter().pending().thenComposeAsync(ignored -> beginShutdown(frame), SwingUtilities::invokeLater);
        }
        mcpSessionLifecycleService.install(null);
        desktop.layouts().captureAndStop();
        var dialogCleanup = desktop.transfers().closeDialogs();
        CompletionStage<Void> sftpClosed = sftpTransferService.closeAsync();
        ApplicationSettings finalSettings = desktop.connectionWriter().recoveryFailed() ? null
                : desktop.settings().withUiLayoutSettings(desktop.layouts().uiLayoutSettingsForPersistence(frame));
        for (ActiveSessionNode session : List.copyOf(desktop.sessions().sessions())) {
            desktop.retireSession(session);
        }
        for (Window dialog : frame.getOwnedWindows()) {
            dialog.dispose();
        }
        CompletableFuture<Void> cleanup = desktop.sessions().retirementCompletion();
        CompletableFuture<Void> shutdownComplete = new CompletableFuture<>();
        CompletableFuture<Void> layoutSaved = new CompletableFuture<>();
        Thread.ofVirtual().name("audatty-save-layout").start(() -> {
            try {
                if (finalSettings != null) {
                    desktop.persistMainWindowLayout(finalSettings);
                }
                layoutSaved.complete(null);
            } catch (RuntimeException failure) {
                layoutSaved.completeExceptionally(failure);
            }
        });
        CompletableFuture.allOf(cleanup, layoutSaved, desktop.layouts().writes(), dialogCleanup,
                sftpClosed.toCompletableFuture(), desktop.mcpControls().pendingTokenOperation(),
                namedForwarding.shutdown().toCompletableFuture()).whenComplete((_, failure) ->
                Thread.ofVirtual().name("audatty-shutdown").start(() -> stopRuntime(failure, shutdownComplete)));
        desktop.refreshActionState();
        return shutdownComplete;
    }

    private void stopRuntime(Throwable failure, CompletableFuture<Void> shutdownComplete) {
        try {
            mcpRuntime.stop();
            if (failure == null) {
                shutdownComplete.complete(null);
            } else {
                shutdownComplete.completeExceptionally(failure);
            }
        } catch (RuntimeException error) {
            log.warn("MCP runtime stop failed type={}", error.getClass().getSimpleName());
            shutdownComplete.completeExceptionally(error);
        }
    }
}
