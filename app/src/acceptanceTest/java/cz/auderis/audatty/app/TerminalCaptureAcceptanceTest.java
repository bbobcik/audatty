package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.dialog.FixedWidthFonts;

import cz.auderis.audatty.terminal.core.TerminalScreen;
import cz.auderis.audatty.terminal.core.TerminalSize;
import cz.auderis.audatty.terminal.swing.TerminalPanel;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import javax.imageio.ImageIO;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import java.awt.Component;
import java.awt.Container;
import java.awt.Font;
import java.awt.Window;
import java.awt.image.BufferedImage;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class TerminalCaptureAcceptanceTest {
    @ParameterizedTest
    @ValueSource(ints = { 440, 850 })
    void previewsStableSelectedContentAndCancels(int width) throws Exception {
        var failure = new AtomicReference<Throwable>();
        var done = new CountDownLatch(1);
        SwingUtilities.invokeLater(() -> {
            var owner = new JFrame();
            owner.setSize(width, 380);
            owner.setVisible(true);
            var terminal = new TerminalPanel(new TerminalScreen(new TerminalSize(8, 3), 10));
            var font = width == 440 ? FixedWidthFonts.defaultFont(18) : new Font(Font.DIALOG_INPUT, Font.BOLD, 18);
            terminal.acceptOutput("abcdefghij\r\nnext".getBytes(StandardCharsets.UTF_8));
            Timer inspect = new Timer(30, null);
            int[] checks = { 0 };
            inspect.addActionListener(event -> {
                var dialog = Arrays.stream(Window.getWindows()).filter(JDialog.class::isInstance)
                        .map(JDialog.class::cast).filter(value -> value.isShowing()
                                && value.getTitle().equals("Capture Terminal")).findFirst().orElse(null);
                if (dialog == null && ++checks[0] < 100) {
                    return;
                }
                inspect.stop();
                try {
                    assertThat(dialog).isNotNull();
                    terminal.acceptOutput("\r\nnew output".getBytes(StandardCharsets.UTF_8));
                    var preview = components(dialog).filter(JTextArea.class::isInstance)
                            .map(JTextArea.class::cast).findFirst().orElseThrow();
                    assertThat(preview.getFont().getFontName()).isEqualTo(font.getFontName());
                    assertThat(preview.getFont().getSize2D()).isEqualTo(new JTextArea().getFont().getSize2D());
                    assertThat(preview.getText()).contains("abcdefghij", "next").doesNotContain("new output");
                    var join = components(dialog).filter(JCheckBox.class::isInstance).map(JCheckBox.class::cast)
                            .filter(value -> value.getText().equals("Join soft wraps")).findFirst().orElseThrow();
                    join.doClick();
                    assertThat(preview.getText()).contains("abcdefgh" + System.lineSeparator() + "ij");
                    var image = new BufferedImage(dialog.getWidth(), dialog.getHeight(), BufferedImage.TYPE_INT_RGB);
                    var graphics = image.createGraphics();
                    try {
                        dialog.printAll(graphics);
                    } finally {
                        graphics.dispose();
                    }
                    Path report = Path.of("build", "reports", "terminal-capture");
                    Files.createDirectories(report);
                    ImageIO.write(image, "png", report.resolve("preview-" + width + ".png").toFile());
                    var cancel = components(dialog).filter(JButton.class::isInstance).map(JButton.class::cast)
                            .filter(value -> value.getText().equals("Cancel")).findFirst().orElseThrow();
                    cancel.doClick();
                } catch (Throwable error) {
                    failure.set(error);
                } finally {
                    if (dialog != null && dialog.isShowing()) dialog.dispose();
                }
            });
            try {
                inspect.start();
                TerminalCaptureDialog.show(owner, terminal, "fixture — ops@example.test", font);
            } catch (Throwable error) {
                failure.set(error);
            } finally {
                inspect.stop();
                owner.dispose();
                done.countDown();
            }
        });
        assertThat(done.await(12, TimeUnit.SECONDS)).isTrue();
        assertThat(failure.get()).isNull();
    }

    private static Stream<Component> components(Component component) {
        return component instanceof Container container
                ? Stream.concat(Stream.of(component), Arrays.stream(container.getComponents()).flatMap(TerminalCaptureAcceptanceTest::components))
                : Stream.of(component);
    }
}
