package cz.auderis.audatty.app;

import lombok.extern.slf4j.Slf4j;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;

import javax.swing.JFrame;
import javax.swing.SwingUtilities;
import java.lang.reflect.InvocationTargetException;
import java.util.concurrent.Callable;

@Slf4j
@Command(
        name = "audatty",
        mixinStandardHelpOptions = true,
        version = "Audatty 0.1.0-SNAPSHOT",
        description = "Launches the Audatty desktop SSH terminal client."
)
final class AudattyCommand implements Callable<Integer> {

    @Option(
            names = "--smoke-test",
            description = "Create and dispose the main window, then exit."
    )
    private boolean smokeTest;

    @Override
    public Integer call() {
        if (smokeTest) {
            runSmokeTest();
        } else {
            launchGui();
        }
        return 0;
    }

    private void launchGui() {
        SwingUtilities.invokeLater(() -> {
            var injector = AudattyApplication.createInjector();
            injector.getInstance(AudattyLauncher.class).launch();
        });
    }

    private void runSmokeTest() {
        try {
            SwingUtilities.invokeAndWait(() -> {
                JFrame frame = AudattyApplication.createInjector()
                        .getInstance(AudattyLauncher.class)
                        .createMainWindow();
                frame.dispose();
            });
            log.info("Audatty launch smoke test completed");
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while running Audatty launch smoke test", exception);
        } catch (InvocationTargetException exception) {
            throw new IllegalStateException("Audatty launch smoke test failed", exception.getCause());
        }
    }
}
