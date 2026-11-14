package cz.auderis.audatty.app;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

class ProfileDesktopAcceptanceTest {
    private final java.util.Map<Process, Path> outputFiles = new java.util.IdentityHashMap<>();
    @TempDir Path temp;

    @Test
    void rejectsConflictingLaunchIntentsBeforeAcquiringTheProfile() throws Exception {
        Path home = temp.resolve("invalid-workspace");
        Process desktop = start(home, AudattyApplication.class.getName(), "--workspace", "Fixture",
                "--open", "server:internal:fixture");
        try {
            assertThat(desktop.waitFor(20, TimeUnit.SECONDS)).isTrue();
            assertThat(desktop.exitValue()).isEqualTo(2);
            assertThat(Files.readString(outputFiles.get(desktop))).contains("Invalid Audatty launch request");
            assertThat(home.resolve(".audatty/profile.lock")).doesNotExist();
            assertThat(home.resolve(".audatty/settings.json")).doesNotExist();
        } finally {
            stop(desktop);
        }
    }

    @Test
    void realDesktopOwnsLockUntilGracefulShutdown() throws Exception {
        Path home = temp.resolve("desktop");
        Path profile = home.resolve(".audatty");
        Files.createDirectories(profile);
        Path settings = profile.resolve("settings.json");
        Process desktop = start(home, DesktopProcessOwner.class.getName());
        try {
            assertThat(ready(desktop)).isEqualTo("READY");
            assertThat(settings).doesNotExist();
            for (List<String> arguments : List.of(List.<String>of(), List.of("--smoke-test"))) {
                Process contender = start(home, AudattyApplication.class.getName(), arguments.toArray(String[]::new));
                try {
                    assertThat(contender.waitFor(20, TimeUnit.SECONDS)).isTrue();
                    assertThat(contender.exitValue()).isNotZero();
                    assertThat(Files.readString(outputFiles.get(contender))).containsIgnoringCase("already");
                    assertThat(settings).doesNotExist();
                } finally { stop(contender); }
            }
            Process independent = start(temp.resolve("independent"), AudattyApplication.class.getName(), "--smoke-test");
            try {
                assertThat(independent.waitFor(30, TimeUnit.SECONDS)).isTrue();
                assertThat(independent.exitValue()).isZero();
            } finally { stop(independent); }
            desktop.getOutputStream().write(1);
            desktop.getOutputStream().flush();
            assertThat(desktop.waitFor(40, TimeUnit.SECONDS)).as("graceful desktop shutdown").isTrue();
            assertThat(desktop.exitValue()).isZero();
        } finally { stop(desktop); }
        assertThat(settings).exists();
        Process replacement = start(home, AudattyApplication.class.getName(), "--smoke-test");
        try {
            assertThat(replacement.waitFor(30, TimeUnit.SECONDS)).isTrue();
            assertThat(replacement.exitValue()).isZero();
        } finally { stop(replacement); }
    }

    private String ready(Process process) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(35);
        Path output = outputFiles.get(process);
        while (System.nanoTime() < deadline && process.isAlive()) {
            if (Files.exists(output) && Files.readAllLines(output).contains("READY")) return "READY";
            Thread.sleep(50);
        }
        throw new AssertionError("Child did not signal readiness; output: " + Files.readString(output));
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
        Path output = Files.createTempFile(temp, "child-", ".log");
        Process process = new ProcessBuilder(command).redirectErrorStream(true).redirectOutput(output.toFile()).start();
        outputFiles.put(process, output);
        return process;
    }
}
