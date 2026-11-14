package cz.auderis.audatty.app;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;

class ProfileProcessTest {
    @TempDir Path temp;

    @Test
    void launcherAndSmokeRejectAnOccupiedProfileAndReleaseOnExit() throws Exception {
        Path home = temp.resolve("home");
        Path profile = home.resolve(".audatty");
        Files.createDirectories(profile);
        Path settings = profile.resolve("settings.json");
        Files.writeString(settings, "synthetic sentinel");
        Process holder = start(home, ProfileLockHolder.class.getName());
        try {
            assertThat(ready(holder)).isEqualTo("READY");
            for (List<String> arguments : List.of(List.<String>of(), List.of("--smoke-test"))) {
                Process contender = start(home, AudattyApplication.class.getName(), arguments.toArray(String[]::new));
                try {
                    assertThat(contender.waitFor(20, TimeUnit.SECONDS)).as("contender exits").isTrue();
                    String output = new String(contender.getInputStream().readAllBytes());
                    assertThat(contender.exitValue()).isNotZero();
                    assertThat(output).containsIgnoringCase("already").containsIgnoringCase("profile");
                    assertThat(Files.readString(settings)).isEqualTo("synthetic sentinel");
                } finally { stop(contender); }
            }
            for (String option : List.of("--help", "--version")) {
                Process info = start(home, AudattyApplication.class.getName(), option);
                try {
                    assertThat(info.waitFor(20, TimeUnit.SECONDS)).isTrue();
                    assertThat(info.exitValue()).isZero();
                } finally { stop(info); }
            }
            Process other = start(temp.resolve("other"), ProfileLockHolder.class.getName());
            try { assertThat(ready(other)).isEqualTo("READY"); }
            finally { stop(other); }
        } finally {
            stop(holder);
        }
        Process replacement = start(home, ProfileLockHolder.class.getName());
        try { assertThat(ready(replacement)).isEqualTo("READY"); }
        finally { stop(replacement); }
    }

    private String ready(Process process) throws Exception {
        return CompletableFuture.supplyAsync(() -> {
            try { return process.inputReader().readLine(); }
            catch (Exception exception) { throw new RuntimeException(exception); }
        }).get(35, TimeUnit.SECONDS);
    }

    private void stop(Process process) throws Exception {
        if (process.isAlive()) process.destroyForcibly();
        assertThat(process.waitFor(10, TimeUnit.SECONDS)).as("child termination").isTrue();
    }

    private Process start(Path home, String main, String... args) throws Exception {
        var command = new java.util.ArrayList<String>();
        command.add(Path.of(System.getProperty("java.home"), "bin", "java").toString());
        command.add("-Duser.home=" + home);
        command.add("-cp");
        command.add(System.getProperty("audatty.test.classpath"));
        command.add(main);
        command.addAll(List.of(args));
        return new ProcessBuilder(command).redirectErrorStream(true).start();
    }
}
