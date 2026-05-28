package cz.auderis.audatty.app;

import com.google.inject.Guice;
import com.google.inject.Injector;
import lombok.extern.slf4j.Slf4j;
import picocli.CommandLine;

@Slf4j
public final class AudattyApplication {

    private AudattyApplication() {
    }

    public static void main(String[] args) {
        int exitCode = execute(args);
        if (exitCode != CommandLine.ExitCode.OK) {
            System.exit(exitCode);
        }
    }

    static int execute(String... args) {
        return new CommandLine(new AudattyCommand()).execute(args);
    }

    public static Injector createInjector() {
        log.debug("Creating Audatty application injector");
        return Guice.createInjector(new AudattyModule());
    }
}
