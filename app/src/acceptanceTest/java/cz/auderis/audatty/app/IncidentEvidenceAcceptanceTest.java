package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.dialog.FixedWidthFonts;

import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import javax.imageio.ImageIO;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JList;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import java.awt.Component;
import java.awt.Container;
import java.awt.Window;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.fail;

class IncidentEvidenceAcceptanceTest {
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void rendersRedactedReviewAndWritesOnlyAfterSave(boolean save, @TempDir Path temporary) throws Exception {
        Path export = temporary.resolve("fixture-evidence.txt");
        var done = new CountDownLatch(1);
        var failure = new AtomicReference<Throwable>();
        var reviewed = new AtomicReference<String>();
        var observed = Instant.parse("2026-04-05T06:07:08Z");
        SwingUtilities.invokeLater(() -> {
            var owner = new JFrame();
            var timer = new Timer(30, null);
            int[] phase = {0};
            int[] ticks = {0};
            timer.addActionListener(event -> {
                try {
                    if (++ticks[0] > 180) {
                        fail("Dialog workflow stalled at phase " + phase[0]);
                    }
                    if (phase[0] == 0) {
                        currentDialog(IncidentEvidenceDialog.TITLE).ifPresent(dialog -> {
                            var choices = first(dialog, JList.class);
                            assertThat(choices.isSelectionEmpty()).isTrue();
                            choices.setSelectedIndex(0);
                            first(dialog, JTextArea.class).setText("Operator noted a delay");
                            phase[0]++;
                            button(dialog, "Preview").doClick();
                        });
                    } else if (phase[0] == 1) {
                        var dialog = currentDialog("Review Incident Evidence").orElse(null);
                        if (dialog == null) return;
                        var preview = first(dialog, JTextArea.class);
                        assertThat(preview.getText()).contains("Ready", "[redacted]", "Operator noted a delay")
                                .doesNotContain("plain-fixture-secret", "unselected fixture");
                        int label = preview.getText().indexOf("internal identifier");
                        preview.select(label, label + "internal identifier".length());
                        button(dialog, "Redact Selection").doClick();
                        reviewed.set(preview.getText());
                        assertThat(reviewed.get()).doesNotContain("internal identifier");
                        assertThat(export).doesNotExist();
                        render(dialog, save);
                        phase[0]++;
                        button(dialog, save ? "Save As…" : "Cancel").doClick();
                    } else if (phase[0] == 2 && save) {
                        var chooser = Arrays.stream(Window.getWindows()).filter(Window::isShowing)
                                .flatMap(IncidentEvidenceAcceptanceTest::components)
                                .filter(JFileChooser.class::isInstance).map(JFileChooser.class::cast)
                                .findFirst().orElse(null);
                        if (chooser == null) return;
                        assertThat(javax.swing.SwingUtilities.getWindowAncestor(chooser)).isInstanceOfSatisfying(
                                JDialog.class, window -> assertThat(window.isResizable()).isTrue());
                        chooser.setSelectedFile(export.toFile());
                        phase[0]++;
                        chooser.approveSelection();
                    }
                } catch (Throwable error) {
                    failure.set(error);
                    timer.stop();
                    Arrays.stream(owner.getOwnedWindows()).forEach(Window::dispose);
                }
            });
            try {
                owner.setSize(700, 480);
                owner.setVisible(true);
                timer.start();
                IncidentEvidenceDialog.show(owner, "operator@fixture.example:22", List.of(
                        new IncidentEvidenceDialog.Choice("Command 1 • Exit 0", () -> Optional.of(
                                new IncidentEvidence.Item("Command 1 • OSC 133 • Exit 0", observed,
                                        "Ready\npassword=plain-fixture-secret\ninternal identifier"))),
                        new IncidentEvidenceDialog.Choice("Other item", () -> Optional.of(
                                new IncidentEvidence.Item("Other item", observed, "unselected fixture")))),
                        true, () -> true, Clock.fixed(observed, ZoneOffset.UTC), FixedWidthFonts.defaultFont(14));
                assertThat(phase[0]).isEqualTo(save ? 3 : 2);
            } catch (Throwable error) {
                failure.compareAndSet(null, error);
            } finally {
                timer.stop();
                if (!save) owner.dispose();
                done.countDown();
            }
        });
        try {
            assertThat(done.await(15, TimeUnit.SECONDS)).isTrue();
            assertThat(failure.get()).isNull();
            if (save) {
                awaitWrite(export, reviewed.get());
            } else {
                assertThat(export).doesNotExist();
            }
        } finally {
            SwingUtilities.invokeAndWait(() -> Arrays.stream(Window.getWindows()).forEach(Window::dispose));
        }
    }

    private static void awaitWrite(Path export, String reviewed) throws Exception {
        var deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        do {
            if (Files.exists(export) && Files.readString(export).equals(reviewed)) return;
            Thread.sleep(20);
        } while (System.nanoTime() < deadline);
        assertThat(export).hasContent(reviewed);
    }

    private static Optional<JDialog> currentDialog(String title) {
        return Arrays.stream(Window.getWindows()).filter(Window::isShowing).filter(JDialog.class::isInstance)
                .map(JDialog.class::cast).filter(dialog -> dialog.getTitle().equals(title)).findFirst();
    }

    private static <T extends Component> T first(Component root, Class<T> type) {
        return components(root).filter(type::isInstance).map(type::cast).findFirst().orElseThrow();
    }

    private static JButton button(Component root, String text) {
        return components(root).filter(JButton.class::isInstance).map(JButton.class::cast)
                .filter(value -> value.getText().equals(text)).findFirst().orElseThrow();
    }

    private static Stream<Component> components(Component component) {
        return component instanceof Container container ? Stream.concat(Stream.of(component),
                Arrays.stream(container.getComponents()).flatMap(IncidentEvidenceAcceptanceTest::components))
                : Stream.of(component);
    }

    private static void render(JDialog dialog, boolean save) throws Exception {
        var image = new BufferedImage(dialog.getWidth(), dialog.getHeight(), BufferedImage.TYPE_INT_RGB);
        var graphics = image.createGraphics();
        try {
            dialog.printAll(graphics);
        } finally {
            graphics.dispose();
        }
        Path report = Path.of("build", "reports", "incident-evidence");
        Files.createDirectories(report);
        ImageIO.write(image, "png", report.resolve(save ? "review-save.png" : "review-cancel.png").toFile());
    }
}
