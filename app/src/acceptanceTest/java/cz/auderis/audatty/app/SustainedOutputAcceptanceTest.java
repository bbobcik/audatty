package cz.auderis.audatty.app;

import cz.auderis.audatty.app.session.SessionAcceptanceFixture;
import cz.auderis.audatty.app.session.TerminalSessionCoordinator;
import cz.auderis.audatty.app.gui.dialog.FixedWidthFonts;
import cz.auderis.audatty.app.gui.diagnostics.LiveCommunicationDialog;
import cz.auderis.audatty.app.gui.presentation.SessionOverviewWindow;
import cz.auderis.audatty.app.gui.shell.SessionAppearance;
import cz.auderis.audatty.app.diagnostics.RawCommunicationDumpFormatter;
import cz.auderis.audatty.app.diagnostics.RawCommunicationPacket;
import cz.auderis.audatty.ssh.SshAuthentication;
import cz.auderis.audatty.ssh.SshConnectionParameters;
import cz.auderis.audatty.ssh.SshConnectionState;
import cz.auderis.audatty.ssh.SshShellSession;
import cz.auderis.audatty.ssh.SshShellSessionConnector;
import cz.auderis.audatty.ssh.SshShellSessionEvent;
import cz.auderis.audatty.ssh.SshShellSessionEventType;
import cz.auderis.audatty.ssh.SshShellSessionListener;
import cz.auderis.audatty.terminal.core.TerminalScreen;
import cz.auderis.audatty.terminal.core.TerminalSize;
import cz.auderis.audatty.terminal.swing.TerminalPanel;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import javax.swing.JFrame;
import javax.swing.JTextPane;
import javax.swing.SwingUtilities;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.Component;
import java.awt.Container;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Arrays;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/** Repeatable local display measurement; no network or external session is used. */
class SustainedOutputAcceptanceTest {
    @ParameterizedTest
    @CsvSource({"false,false", "true,false", "false,true"})
    void deliversTenMebibytesWithResponsiveEdt(boolean viewerOpen, boolean overviewOpen) throws Exception {
        int total = 10 * 1_048_576;
        int chunkSize = 8_192;
        var listenerRef = new AtomicReference<SshShellSessionListener>();
        var connected = new CountDownLatch(1);
        SshShellSession session = new SshShellSession() {
            public SshConnectionState state() { return SshConnectionState.CONNECTED; }
            public void write(byte[] bytes) {}
            public void resize(TerminalSize size) {}
            public void close() {}
        };
        SshShellSessionConnector connector = (p, s, listener) -> { listenerRef.set(listener); return session; };
        var coordinatorRef = new AtomicReference<TerminalSessionCoordinator>();
        var frameRef = new AtomicReference<JFrame>();
        var viewerRef = new AtomicReference<LiveCommunicationDialog>();
        var overviewRef = new AtomicReference<SessionOverviewWindow>();
        var paneRef = new AtomicReference<JTextPane>();
        var renderedHigh = new AtomicInteger();
        var digest = MessageDigest.getInstance("SHA-256");
        var delivered = new CountDownLatch(1);
        int[] received = {0};
        SwingUtilities.invokeAndWait(() -> {
            var panel = new TerminalPanel(new TerminalScreen(new TerminalSize(80, 24), 100));
            var coordinator = new TerminalSessionCoordinator(panel, connector);
            coordinator.setStatusConsumer(status -> { if (status.connectionState() == SshConnectionState.CONNECTED) connected.countDown(); });
            var frame = new JFrame("Synthetic sustained output");
            frame.add(panel);
            frame.setSize(800, 480);
            frame.setVisible(true);
            if (viewerOpen) {
                var viewer = new LiveCommunicationDialog(frame, "synthetic", coordinator.rawCommunicationCapture(),
                        FixedWidthFonts.defaultFont(14));
                JTextPane pane = findPane(viewer);
                pane.getDocument().addDocumentListener(new DocumentListener() {
                    public void insertUpdate(DocumentEvent event) { renderedHigh.accumulateAndGet(event.getDocument().getLength(), Math::max); }
                    public void removeUpdate(DocumentEvent event) {}
                    public void changedUpdate(DocumentEvent event) {}
                });
                paneRef.set(pane);
                viewer.setVisible(true);
                viewerRef.set(viewer);
            }
            if (overviewOpen) {
                var entries = new ArrayList<SessionOverviewWindow.Entry>();
                for (int index = 0; index < 32; index++) {
                    var source = index == 0 ? panel : new TerminalPanel(new TerminalScreen(new TerminalSize(80, 24), 20));
                    if (index != 0) source.acceptOutput("\u001B[?1049hSynthetic dashboard".getBytes(java.nio.charset.StandardCharsets.UTF_8));
                    entries.add(new SessionOverviewWindow.Entry(Integer.toString(index), "Synthetic #" + (index + 1),
                            new SessionAppearance("TEST", false), "CONNECTED", source, index == 0));
                }
                var overview = new SessionOverviewWindow(frame, () -> entries, id -> false, () -> {});
                overview.open();
                overviewRef.set(overview);
            }
            coordinatorRef.set(coordinator);
            frameRef.set(frame);
            coordinator.connect(new SshConnectionParameters("synthetic", 22, "test", new SshAuthentication.Password(new char[0])));
        });
        var coordinator = coordinatorRef.get();
        var heartbeat = Executors.newSingleThreadScheduledExecutor();
        try {
            assertThat(connected.await(10, TimeUnit.SECONDS)).isTrue();
            if (viewerOpen) {
                SwingUtilities.invokeAndWait(() -> {
                    assertThat(coordinator.beginRawCapture()).isTrue();
                    coordinator.rawCommunicationCapture().addListener(packet -> {
                        byte[] bytes = packet.bytes();
                        digest.update(bytes);
                        received[0] += bytes.length;
                        if (received[0] == total) delivered.countDown();
                    });
                });
            }
            List<Long> delays = Collections.synchronizedList(new ArrayList<>());
            var outstanding = new AtomicBoolean();
            heartbeat.scheduleAtFixedRate(() -> {
                if (outstanding.compareAndSet(false, true)) {
                    long start = System.nanoTime();
                    SwingUtilities.invokeLater(() -> { delays.add(System.nanoTime() - start); outstanding.set(false); });
                }
            }, 0, 10, TimeUnit.MILLISECONDS);
            var expected = MessageDigest.getInstance("SHA-256");
            long start = System.nanoTime();
            Thread producer = Thread.ofVirtual().start(() -> {
                for (int i = 0; i < total / chunkSize; i++) {
                    byte[] bytes = payload(i, chunkSize);
                    expected.update(bytes);
                    listenerRef.get().onEvent(new SshShellSessionEvent(SshShellSessionEventType.OUTPUT, bytes, ""));
                }
            });
            if (viewerOpen) {
                assertThat(delivered.await(180, TimeUnit.SECONDS)).isTrue();
            } else {
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(180);
                while (coordinator.semanticStateSource().snapshot().connectionHealth().bytesReceived() < total
                        && System.nanoTime() < deadline) {
                    Thread.sleep(20);
                }
            }
            producer.join();
            long duration = System.nanoTime() - start;
            SwingUtilities.invokeAndWait(() -> {});
            heartbeat.shutdownNow();
            assertThat(coordinator.semanticStateSource().snapshot().connectionHealth().bytesReceived()).isEqualTo(total);
            if (viewerOpen) {
                assertThat(received[0]).isEqualTo(total);
                assertThat(digest.digest()).isEqualTo(expected.digest());
            }
            assertThat(SessionAcceptanceFixture.outputHighWaterBytes(coordinator)).isLessThanOrEqualTo(1_048_576);
            assertThat(coordinator.rawCommunicationCapture().highWaterBytes()).isLessThanOrEqualTo(1_048_576);
            List<Long> sorted = new ArrayList<>(delays);
            Collections.sort(sorted);
            assertThat(sorted).isNotEmpty();
            double p95 = sorted.get((int) Math.ceil(sorted.size() * .95) - 1) / 1e6;
            if (Boolean.getBoolean("audatty.sustained.strict")) {
                assertThat(p95).isLessThanOrEqualTo(100.0);
            }
            double catchupMs = 0;
            if (viewerOpen) {
                RawCommunicationPacket last = coordinator.rawCommunicationCapture().snapshot().getLast();
                byte[] bytes = last.bytes();
                var tail = new RawCommunicationPacket(last.timestamp(), last.kind(), Arrays.copyOfRange(bytes, bytes.length - 1024, bytes.length));
                String formatted = new RawCommunicationDumpFormatter().format(tail).replace("\r", "").stripTrailing();
                String expectedTail = formatted.substring(formatted.lastIndexOf('\n') + 1);
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
                var found = new AtomicBoolean();
                do {
                    SwingUtilities.invokeAndWait(() -> found.set(paneRef.get().getText().replace("\r", "").contains(expectedTail)));
                    if (!found.get()) Thread.sleep(20);
                } while (!found.get() && System.nanoTime() < deadline);
                assertThat(found).as("viewer tail, rendered high water %d", renderedHigh.get()).isTrue();
                assertThat(renderedHigh.get()).isLessThanOrEqualTo(256_000);
                catchupMs = (System.nanoTime() - start - duration) / 1e6;
            } else {
                assertThat(coordinator.rawCommunicationCapture().highWaterBytes()).isZero();
            }
            System.out.printf(Locale.ROOT, "sustained viewer=%s overview=%s durationMs=%.1f samples=%d p50Ms=%.2f p95Ms=%.2f inboundHigh=%d captureHigh=%d renderedHigh=%d catchupMs=%.1f%n",
                    viewerOpen, overviewOpen, duration / 1e6, sorted.size(), sorted.get(sorted.size() / 2) / 1e6,
                    p95, SessionAcceptanceFixture.outputHighWaterBytes(coordinator), coordinator.rawCommunicationCapture().highWaterBytes(), renderedHigh.get(), catchupMs);
        } finally {
            heartbeat.shutdownNow();
            SwingUtilities.invokeAndWait(() -> {
                if (viewerRef.get() != null) viewerRef.get().dispose();
                if (overviewRef.get() != null) overviewRef.get().dispose();
                coordinator.close();
                frameRef.get().dispose();
            });
        }
    }

    private static byte[] payload(int index, int size) {
        byte[] bytes = new byte[size];
        for (int i = 0; i < size; i++) bytes[i] = i % 80 == 79 ? (byte) '\n' : (byte) ('A' + (index + i) % 26);
        byte[] sequence = String.format(Locale.ROOT, "%08X", index).getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        System.arraycopy(sequence, 0, bytes, 0, sequence.length);
        System.arraycopy(sequence, 0, bytes, bytes.length - sequence.length, sequence.length);
        return bytes;
    }

    private static JTextPane findPane(Container container) {
        for (Component child : container.getComponents()) {
            if (child instanceof JTextPane pane) return pane;
            if (child instanceof Container nested) {
                JTextPane found = findPane(nested);
                if (found != null) return found;
            }
        }
        return null;
    }
}
