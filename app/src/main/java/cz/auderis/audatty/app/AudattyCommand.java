package cz.auderis.audatty.app;

import lombok.extern.slf4j.Slf4j;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;

import javax.swing.JFrame;
import javax.swing.SwingUtilities;
import java.lang.reflect.InvocationTargetException;
import java.io.IOException;
import java.nio.file.Path;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;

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
    @SuppressWarnings("try")
    public Integer call() {
        log.info("Audatty command started smokeTest={}", smokeTest);
        Path profile = ApplicationPaths.audattyHome();
        try (ProfileLock ignored = ProfileLock.acquire(profile)) {
            if (smokeTest) {
                runSmokeTest(profile);
            } else {
                launchGui(profile);
            }
            return 0;
        } catch (IOException exception) {
            System.err.println("Cannot start Audatty: " + exception.getMessage());
            return 1;
        }
    }

    /**
     * Coordinates the run smoke test helper behavior for the surrounding workflow.
     */
    private void runSmokeTest(Path profile) {
        log.info("Audatty launch smoke test started");
        try {
            SwingUtilities.invokeAndWait(() -> {
                var injector = AudattyApplication.createInjector(profile);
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

    private void launchGui(Path profile) {
        CompletableFuture<Void> lifetime = new CompletableFuture<>();
        SwingUtilities.invokeLater(() -> {
            try {
                var injector = AudattyApplication.createInjector(profile);
                AudattyLauncher launcher = injector.getInstance(AudattyLauncher.class);
                launcher.launch().whenComplete((_, failure) -> {
                    if (failure == null) {
                        lifetime.complete(null);
                    } else {
                        lifetime.completeExceptionally(failure);
                    }
                });
            } catch (RuntimeException exception) {
                lifetime.completeExceptionally(exception);
            }
        });
        lifetime.join();
    }
}
