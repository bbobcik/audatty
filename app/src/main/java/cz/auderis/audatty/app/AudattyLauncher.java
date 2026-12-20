package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.mcp.SwingMcpApprovalHandler;
import cz.auderis.audatty.app.gui.shell.DisplayObservation;

import cz.auderis.audatty.app.launch.LaunchIntent;
import cz.auderis.audatty.app.launch.ConnectionOpenIntent;

import com.google.inject.Inject;
import cz.auderis.audatty.app.gui.GuiDefaults;
import cz.auderis.audatty.mcp.api.McpRuntime;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import javax.swing.JFrame;
import javax.swing.SwingUtilities;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Provides audatty launcher behavior for desktop application code.
 */

@Slf4j
@RequiredArgsConstructor(onConstructor_ = @Inject)
public final class AudattyLauncher {

    private final LookAndFeelInstaller lookAndFeelInstaller;
    private final MainWindowFactory mainWindowFactory;
    private final McpRuntime mcpRuntime;
    private final SwingMcpApprovalHandler mcpApproval;

    /**
     * Handles the launch operation.
     */
    public CompletableFuture<Void> launch() {
        return launch(null);
    }

    CompletableFuture<Void> launch(LaunchIntent intent) {
        if (!SwingUtilities.isEventDispatchThread()) {
            throw new IllegalStateException("Audatty UI must be launched on the Swing event dispatch thread");
        }
        log.info("Audatty launcher starting runtime services");
        JFrame frame = createMainWindow();
        var startupDisplays = mainWindowFactory.startupDisplayInventory();
        CompletableFuture<Void> lifetime = new CompletableFuture<>();
        AtomicBoolean startupFailed = new AtomicBoolean();
        frame.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosed(WindowEvent event) {
                if (!startupFailed.get()) lifetime.complete(null);
            }
        });
        Thread.ofVirtual().name("audatty-startup").start(() -> startRuntime(frame, lifetime, startupFailed, intent, startupDisplays));
        return lifetime;
    }

    private void startRuntime(JFrame frame, CompletableFuture<Void> lifetime, AtomicBoolean startupFailed,
                              LaunchIntent intent, CompletableFuture<List<DisplayObservation>> startupDisplays) {
        try {
            mcpRuntime.start();
            var status = mcpRuntime.status();
            var displays = startupDisplays.join();
            SwingUtilities.invokeLater(() -> {
                try {
                    mainWindowFactory.updateMcpStatus(status);
                    mainWindowFactory.restoreStartupPosition(displays);
                    frame.setVisible(true);
                    switch (intent) {
                        case ConnectionOpenIntent connection -> mainWindowFactory.reviewExternalConnection(frame, connection);
                        case LaunchIntent.Workspace workspace -> mainWindowFactory.reviewSavedWorkspace(frame, workspace.name());
                        case null -> { }
                    }
                    log.info("Audatty main window launched");
                } catch (RuntimeException failure) {
                    startupFailed.set(true);
                    Thread.ofVirtual().name("audatty-startup-cleanup").start(() -> failStartup(frame, lifetime, failure));
                }
            });
        } catch (RuntimeException failure) {
            startupFailed.set(true);
            failStartup(frame, lifetime, failure);
        }
    }

    private void failStartup(JFrame frame, CompletableFuture<Void> lifetime, RuntimeException failure) {
        try {
            mcpRuntime.stop();
        } catch (RuntimeException cleanup) {
            failure.addSuppressed(cleanup);
        }
        SwingUtilities.invokeLater(() -> {
            try {
                frame.dispose();
            } catch (RuntimeException cleanup) {
                failure.addSuppressed(cleanup);
            } finally {
                lifetime.completeExceptionally(failure);
            }
        });
    }

    /**
     * Creates the create main window result.
     */
    public JFrame createMainWindow() {
        log.info("Creating Audatty main window");
        lookAndFeelInstaller.install();
        GuiDefaults.install();
        JFrame frame = mainWindowFactory.create();
        mcpApproval.setMainWindow(frame);
        log.info("Audatty main window created");
        return frame;
    }
}
