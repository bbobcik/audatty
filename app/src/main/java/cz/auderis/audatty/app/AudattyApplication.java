package cz.auderis.audatty.app;

import com.google.inject.Guice;
import com.google.inject.Injector;
import com.google.inject.CreationException;
import com.google.inject.ProvisionException;
import cz.auderis.audatty.app.logging.AudattyLogging;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import picocli.CommandLine;

import java.util.Arrays;

public final class AudattyApplication {

    static {
        AudattyLogging.bootstrap();
    }

    private static final Logger log = LoggerFactory.getLogger(AudattyApplication.class);

    private AudattyApplication() {
    }

    public static void main(String[] args) {
        log.info("Audatty main started args={}", Arrays.toString(args));
        int exitCode = execute(args);
        log.info("Audatty command execution finished exitCode={}", exitCode);
        if (exitCode != CommandLine.ExitCode.OK) {
            System.exit(exitCode);
        }
    }

    static int execute(String... args) {
        return new CommandLine(new AudattyCommand()).execute(args);
    }

    public static Injector createInjector() {
        log.info("Creating Audatty application injector");
        try {
            Injector injector = Guice.createInjector(new AudattyModule());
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
