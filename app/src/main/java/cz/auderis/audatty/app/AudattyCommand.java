package cz.auderis.audatty.app;

import lombok.extern.slf4j.Slf4j;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;

import javax.swing.JFrame;
import javax.swing.SwingUtilities;
import java.lang.reflect.InvocationTargetException;
import java.util.concurrent.Callable;

/**
 * Provides audatty command behavior for desktop application code.
 */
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

    /**
     * {@inheritDoc}
     */
    @Override
    public Integer call() {
        log.info("Audatty command started smokeTest={}", smokeTest);
        if (smokeTest) {
            runSmokeTest();
        } else {
            launchGui();
        }
        return 0;
    }

    /**
     * Coordinates the run smoke test helper behavior for the surrounding workflow.
     */
    private void runSmokeTest() {
        log.info("Audatty launch smoke test started");
        try {
            SwingUtilities.invokeAndWait(() -> {
                var injector = AudattyApplication.createInjector();
                log.info("Audatty smoke-test injector created");
                AudattyLauncher launcher = injector.getInstance(AudattyLauncher.class);
                log.info("Audatty smoke-test launcher resolved");
                JFrame frame = launcher.createMainWindow();
                frame.dispose();
            });
            log.info("Audatty launch smoke test completed");
        } catch (InterruptedException exception) {
            Thread.currentThread()
                  .interrupt();
            throw new IllegalStateException("Interrupted while running Audatty launch smoke test", exception);
        } catch (InvocationTargetException exception) {
            throw new IllegalStateException("Audatty launch smoke test failed", exception.getCause());
        }
    }

    private void launchGui() {
        log.info("Scheduling Audatty GUI launch on EDT");
        SwingUtilities.invokeLater(() -> {
            try {
                log.info("Audatty GUI launch started on EDT");
                var injector = AudattyApplication.createInjector();
                AudattyLauncher launcher = injector.getInstance(AudattyLauncher.class);
                log.info("Audatty launcher resolved from injector");
                launcher.launch();
            } catch (RuntimeException exception) {
                log.error("Audatty GUI launch failed", exception);
                throw exception;
            }
        });
    }
}
