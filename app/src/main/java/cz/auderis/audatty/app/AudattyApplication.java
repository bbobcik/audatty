package cz.auderis.audatty.app;

import com.google.inject.Guice;
import com.google.inject.Injector;
import com.google.inject.CreationException;
import com.google.inject.ProvisionException;
import cz.auderis.audatty.app.logging.AudattyLogging;
import lombok.extern.slf4j.Slf4j;
import picocli.CommandLine;

import java.nio.file.Path;

/**
 * Provides audatty application behavior for desktop application code.
 */

@Slf4j
public final class AudattyApplication {

    static {
        AudattyLogging.bootstrap(ApplicationPaths.audattyHome().resolve("logs"));
    }

    private AudattyApplication() {
    }

    /**
     * Starts the Audatty command-line entry point.
     */
    static void main(String[] args) {
        log.info("Audatty main started argumentCount={}", args.length);
        int exitCode = execute(args);
        log.info("Audatty command execution finished exitCode={}", exitCode);
        if (exitCode != CommandLine.ExitCode.OK) {
            System.exit(exitCode);
        }
    }

    static int execute(String... args) {
        return new CommandLine(new AudattyCommand()).execute(args);
    }

    /**
     * Creates the create injector result.
     */
    public static Injector createInjector() {
        return createInjector(ApplicationPaths.audattyHome());
    }

    static Injector createInjector(Path profile) {
        log.info("Creating Audatty application injector");
        try {
            Injector injector = Guice.createInjector(new AudattyModule(profile));
            log.info("Audatty application injector created");
            return injector;
        } catch (CreationException | ProvisionException exception) {
            log.error("Audatty application injector creation failed", exception);
            throw exception;
        } catch (RuntimeException exception) {
            log.error("Audatty application injector creation failed unexpectedly", exception);
            throw exception;
        }
    }
}
