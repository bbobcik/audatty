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
    public void launch() {
        if (!SwingUtilities.isEventDispatchThread()) {
            throw new IllegalStateException("Audatty UI must be launched on the Swing event dispatch thread");
        }
        log.info("Audatty launcher starting runtime services");
        mcpRuntime.start();
        JFrame frame = createMainWindow();
        frame.addWindowListener(new WindowAdapter() {

            /**
             * {@inheritDoc}
             */
            @Override
            public void windowClosed(WindowEvent event) {
                log.info("Audatty main window closed; stopping runtime services");
                mcpRuntime.stop();
            }
        });
        frame.setVisible(true);
        log.info("Audatty main window launched");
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
