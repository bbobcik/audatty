package cz.auderis.audatty.app;

import com.google.inject.Inject;
import cz.auderis.audatty.app.gui.GuiDefaults;
import cz.auderis.audatty.mcp.api.McpRuntime;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import javax.swing.JFrame;
import javax.swing.SwingUtilities;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.concurrent.CompletableFuture;

/**
 * Provides audatty launcher behavior for desktop application code.
 */

@Slf4j
@RequiredArgsConstructor(onConstructor_ = @Inject)
public final class AudattyLauncher {

    private final LookAndFeelInstaller lookAndFeelInstaller;
    private final MainWindowFactory mainWindowFactory;
    private final McpRuntime mcpRuntime;

    /**
     * Handles the launch operation.
     */
    public CompletableFuture<Void> launch() {
        if (!SwingUtilities.isEventDispatchThread()) {
            throw new IllegalStateException("Audatty UI must be launched on the Swing event dispatch thread");
        }
        log.info("Audatty launcher starting runtime services");
        JFrame frame = createMainWindow();
        CompletableFuture<Void> lifetime = new CompletableFuture<>();
        frame.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosed(WindowEvent event) {
                lifetime.complete(null);
            }
        });
        Thread.ofVirtual().name("audatty-startup").start(() -> startRuntime(frame, lifetime));
        return lifetime;
    }

    private void startRuntime(JFrame frame, CompletableFuture<Void> lifetime) {
        try {
            mcpRuntime.start();
            var status = mcpRuntime.status();
            SwingUtilities.invokeLater(() -> {
                mainWindowFactory.updateMcpStatus(status);
                frame.setVisible(true);
                log.info("Audatty main window launched");
            });
        } catch (RuntimeException failure) {
            try {
                mcpRuntime.stop();
            } catch (RuntimeException cleanup) {
                failure.addSuppressed(cleanup);
            }
            SwingUtilities.invokeLater(() -> {
                lifetime.completeExceptionally(failure);
                frame.dispose();
            });
        }
    }

    /**
     * Creates the create main window result.
     */
    public JFrame createMainWindow() {
        log.info("Creating Audatty main window");
        lookAndFeelInstaller.install();
        GuiDefaults.install();
        JFrame frame = mainWindowFactory.create();
        log.info("Audatty main window created");
        return frame;
    }
}
