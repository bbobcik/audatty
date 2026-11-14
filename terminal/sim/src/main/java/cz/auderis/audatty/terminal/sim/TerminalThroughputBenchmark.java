package cz.auderis.audatty.terminal.sim;

import cz.auderis.audatty.terminal.core.TerminalParser;
import cz.auderis.audatty.terminal.core.TerminalScreen;
import cz.auderis.audatty.terminal.core.TerminalSize;

import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * Developer benchmark that measures terminal-core parser and screen throughput
 * for scrolling plain text and for colored, cursor-addressed full-screen
 * updates.
 * <p>
 * Run with {@code gradlew :terminal:sim:runThroughputBenchmark}.
 * Results depend on the machine and JIT warm-up; compare runs on the same
 * machine only.
 */
public final class TerminalThroughputBenchmark {

    private static final int WARMUP_ROUNDS = 3;
    private static final int MEASURED_ROUNDS = 5;

    private TerminalThroughputBenchmark() {
    }

    public static void main(String[] arguments) {
        final byte[] scrolling = scrollingText(200_000);
        final byte[] fullScreen = fullScreenUpdates(4_000);
        run("scrolling text", scrolling);
        run("full-screen SGR updates", fullScreen);
    }

    private static void run(String name, byte[] payload) {
        for (int round = 0; round < WARMUP_ROUNDS; round++) {
            feed(payload);
        }
        long best = Long.MAX_VALUE;
        for (int round = 0; round < MEASURED_ROUNDS; round++) {
            long started = System.nanoTime();
            feed(payload);
            best = Math.min(best, System.nanoTime() - started);
        }
        double seconds = best / 1_000_000_000.0;
        System.out.printf(Locale.ROOT, "%-26s %8.1f MB/s  (%d bytes in %.1f ms, best of %d)%n",
                name,
                payload.length / seconds / (1024 * 1024),
                payload.length,
                best / 1_000_000.0,
                MEASURED_ROUNDS);
    }

    private static void feed(byte[] payload) {
        TerminalScreen screen = new TerminalScreen(new TerminalSize(160, 50), 10_000);
        TerminalParser parser = new TerminalParser(screen);
        final int chunk = 8_192;
        for (int offset = 0; offset < payload.length; offset += chunk) {
            int length = Math.min(chunk, payload.length - offset);
            byte[] slice = new byte[length];
            System.arraycopy(payload, offset, slice, 0, length);
            parser.accept(slice);
        }
    }

    /**
     * Builds {@code lines} lines of 120 printable characters, as produced by
     * {@code cat} of a large log file.
     */
    static byte[] scrollingText(int lines) {
        StringBuilder text = new StringBuilder(lines * 122);
        for (int line = 0; line < lines; line++) {
            text.append(String.format(Locale.ROOT, "%08d ", line));
            for (int column = 9; column < 120; column++) {
                text.append((char) ('a' + (line + column) % 26));
            }
            text.append("\r\n");
        }
        return text.toString()
                   .getBytes(StandardCharsets.UTF_8);
    }

    /**
     * Builds {@code frames} full-screen redraws with cursor addressing and
     * per-word colors, similar to {@code htop} or a colored editor.
     */
    static byte[] fullScreenUpdates(int frames) {
        StringBuilder text = new StringBuilder();
        for (int frame = 0; frame < frames; frame++) {
            text.append("\u001B[H");
            for (int row = 1; row <= 50; row++) {
                text.append("\u001B[").append(row).append(";1H");
                for (int word = 0; word < 16; word++) {
                    text.append("\u001B[38;5;").append((frame + row + word) % 256).append('m')
                        .append("word").append(word % 10).append("\u001B[0m ");
                }
            }
        }
        return text.toString()
                   .getBytes(StandardCharsets.UTF_8);
    }
}
