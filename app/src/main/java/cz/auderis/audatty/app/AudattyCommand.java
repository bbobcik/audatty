package cz.auderis.audatty.app;

import cz.auderis.audatty.app.launch.LaunchIntent;
import cz.auderis.audatty.app.launch.ConnectionOpenIntent;

import cz.auderis.audatty.app.diagnostics.OperationDiagnostics;

import cz.auderis.audatty.app.gui.dialog.FixedWidthFonts;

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
        versionProvider = AudattyVersion.class,
        description = "Launches the Audatty desktop SSH terminal client."
)
final class AudattyCommand implements Callable<Integer> {

    @Option(
            names = "--smoke-test",
            description = "Create and dispose the main window, then exit."
    )
    private boolean smokeTest;

    @Option(names = "--open", description = "Review a source-qualified server reference or an Audatty connection link.")
    private String open;

    @Option(names = "--workspace", description = "Review the saved connections in a named workspace.")
    private String workspace;

    /**
     * {@inheritDoc}
     */
    @Override
    @SuppressWarnings("try")
    public Integer call() {
        log.info("Audatty command started smokeTest={}", smokeTest);
        LaunchIntent intent;
        try {
            if ((smokeTest && (open != null || workspace != null)) || (open != null && workspace != null)) {
                throw new IllegalArgumentException("Choose one launch operation.");
            }
            if (open != null) {
                intent = ConnectionOpenIntent.parse(open);
            } else {
                intent = workspace == null ? null : new LaunchIntent.Workspace(workspace);
            }
        } catch (IllegalArgumentException exception) {
            System.err.println(OperationDiagnostics.report(log, "Start Audatty", "INVALID_LAUNCH_REQUEST",
                    "Invalid Audatty launch request. Use one of --open, --workspace, or --smoke-test. Run audatty --help for accepted values."));
            return 2;
        }
        Path profile = ApplicationPaths.audattyHome();
        try (ProfileLock ignored = ProfileLock.acquire(profile)) {
            if (smokeTest) {
                runSmokeTest(profile);
            } else {
                launchGui(profile, intent);
            }
            return 0;
        } catch (ProfileLock.AlreadyInUse exception) {
            System.err.println(OperationDiagnostics.report(log, "Start Audatty", "PROFILE_IN_USE",
                    "The Audatty profile is already in use. Switch to the open Audatty window or close it before launching again."));
            return 1;
        } catch (IOException exception) {
            System.err.println(OperationDiagnostics.forFailure(log, "Start Audatty", exception,
                    "Cannot start Audatty. Check that the profile directory exists and is writable, then retry."));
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
                FixedWidthFonts.verifyBundle();
                log.info("Audatty launch smoke test loaded bundled DejaVu Sans Mono faces");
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

    private void launchGui(Path profile, LaunchIntent intent) {
        CompletableFuture<Void> lifetime = new CompletableFuture<>();
        SwingUtilities.invokeLater(() -> {
            try {
                var injector = AudattyApplication.createInjector(profile);
                AudattyLauncher launcher = injector.getInstance(AudattyLauncher.class);
                launcher.launch(intent).whenComplete((_, failure) -> {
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
