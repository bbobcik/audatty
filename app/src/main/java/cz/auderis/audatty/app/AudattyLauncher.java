package cz.auderis.audatty.app;

import com.google.inject.Inject;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import javax.swing.JFrame;
import javax.swing.SwingUtilities;

@Slf4j
@RequiredArgsConstructor(onConstructor_ = @Inject)
public final class AudattyLauncher {

    private final LookAndFeelInstaller lookAndFeelInstaller;
    private final MainWindowFactory mainWindowFactory;

    public JFrame createMainWindow() {
        lookAndFeelInstaller.install();
        return mainWindowFactory.create();
    }

    public void launch() {
        if (!SwingUtilities.isEventDispatchThread()) {
            throw new IllegalStateException("Audatty UI must be launched on the Swing event dispatch thread");
        }
        JFrame frame = createMainWindow();
        frame.setVisible(true);
        log.info("Audatty placeholder window launched");
    }
}
