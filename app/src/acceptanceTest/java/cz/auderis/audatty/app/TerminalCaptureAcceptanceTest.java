package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.dialog.FixedWidthFonts;
import cz.auderis.audatty.ssh.SshConnectionState;
import cz.auderis.audatty.ssh.SshShellSession;

import cz.auderis.audatty.terminal.core.TerminalScreen;
import cz.auderis.audatty.terminal.core.TerminalSize;
import cz.auderis.audatty.terminal.swing.TerminalPanel;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.MenuSelectionManager;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import java.awt.Component;
import java.awt.Container;
import java.awt.Font;
import java.awt.Window;
import java.awt.event.InputEvent;
import java.awt.event.MouseEvent;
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
import static cz.auderis.audatty.app.GuiWorkspaceFixture.*;

class TerminalCaptureAcceptanceTest {
    @TempDir Path home;

    @Test
    @Timeout(20)
    void showsTheBulkCaptureAndItsPreviewLimit() throws Exception {
        var owner = edt(() -> {
            var frame = new JFrame();
            frame.setSize(520, 380);
            frame.setVisible(true);
            return frame;
        });
        try {
            SwingUtilities.invokeLater(() -> {
                var terminal = new TerminalPanel(new TerminalScreen(new TerminalSize(120, 2), 10_000));
                String history = "oldest retained row\r\n" + "a retained terminal history row\r\n".repeat(9_999);
                terminal.acceptOutput((history + "current screen\r\nnewest row").getBytes(StandardCharsets.UTF_8));
                TerminalCaptureDialog.show(owner, terminal, "Bulk capture fixture", FixedWidthFonts.defaultFont(16));
            });
            await(() -> showingCapture(owner) != null);
            var dialog = edt(() -> showingCapture(owner));
            edt(() -> {
                var source = components(dialog).filter(JComboBox.class::isInstance).map(JComboBox.class::cast)
                        .findFirst().orElseThrow();
                assertThat(source.getItemCount()).isEqualTo(2);
                source.setSelectedItem(TerminalPanel.CaptureArea.SCROLLBACK);
                var preview = components(dialog).filter(JTextArea.class::isInstance).map(JTextArea.class::cast)
                        .findFirst().orElseThrow();
                assertThat(preview.getText()).startsWith("oldest retained row").doesNotContain("newest row");
                assertThat(components(dialog).filter(JLabel.class::isInstance).map(JLabel.class::cast)
                        .anyMatch(label -> label.isShowing() && label.getText().contains("Preview is shortened"))).isTrue();
                assertThat(components(dialog).filter(JButton.class::isInstance).map(JButton.class::cast)
                        .anyMatch(button -> "Export…".equals(button.getText()) && button.isEnabled())).isTrue();
                dialog.dispose();
            });
        } finally {
            edt(owner::dispose);
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    @Timeout(20)
    void opensCurrentScreenCaptureEvenWithAnActiveSelection(boolean detached) throws Exception {
        try (var app = new GuiWorkspaceFixture(home, (_, _, _) -> new SshShellSession() {
            @Override public SshConnectionState state() { return SshConnectionState.CONNECTED; }
            @Override public void write(byte[] bytes) {}
            @Override public void resize(TerminalSize size) {}
            @Override public void close() {}
        })) {
            app.open("gateway");
            await(() -> app.sessions().anyMatch(session -> session.status().connectionState() == SshConnectionState.CONNECTED));
            var session = edt(() -> app.sessions().findFirst().orElseThrow());
            if (detached) edt(() -> menuItem(app.frame, "Move Session to Separate Window").doClick(0));
            var owner = edt(() -> app.factory.windowFor(session));
            var terminal = session.terminalPanel();
            edt(() -> {
                terminal.acceptOutput("abcdef\r\n123456".getBytes(StandardCharsets.UTF_8));
                mouse(terminal, MouseEvent.MOUSE_PRESSED, 2, 0, MouseEvent.BUTTON1);
                mouse(terminal, MouseEvent.MOUSE_RELEASED, 4, 1, MouseEvent.BUTTON1);
                assertThat(terminal.selectedText()).isEqualTo("cde" + System.lineSeparator() + "345");
                if (!detached) {
                    menuItem(app.frame, "Clear").doClick(0);
                    assertThat(terminal.hasSelection()).isFalse();
                    menuItem(app.frame, "Select previous").doClick(0);
                    assertThat(terminal.hasSelection()).isTrue();
                }
                mouse(terminal, MouseEvent.MOUSE_RELEASED, 3, 0, MouseEvent.BUTTON3);
            });
            await(() -> contextCapture() != null);
            SwingUtilities.invokeLater(() -> {
                var item = contextCapture();
                MenuSelectionManager.defaultManager().clearSelectedPath();
                item.doClick(0);
            });
            await(() -> showingCapture(owner) != null);
            var dialog = edt(() -> showingCapture(owner));
            try {
                edt(() -> {
                    var combos = components(dialog).filter(JComboBox.class::isInstance).map(JComboBox.class::cast).toList();
                    var preview = components(dialog).filter(JTextArea.class::isInstance).map(JTextArea.class::cast)
                            .findFirst().orElseThrow();
                    assertThat(combos).singleElement().satisfies(source -> {
                        assertThat(source.getSelectedItem()).isEqualTo(TerminalPanel.CaptureArea.VIEWPORT);
                        assertThat(source.getItemCount()).isEqualTo(1);
                    });
                    assertThat(preview.getText()).contains("abcdef", "123456");
                    terminal.acceptOutput("\u001b[1;3HX".getBytes(StandardCharsets.UTF_8));
                    assertThat(preview.getText()).contains("abcdef", "123456").doesNotContain("abXdef");
                });
            } finally {
                app.answer(dialog, "Cancel");
                await(() -> !dialog.isShowing());
            }
        }
    }

    private static JDialog showingCapture(Window owner) {
        return Arrays.stream(owner.getOwnedWindows()).filter(JDialog.class::isInstance).map(JDialog.class::cast)
                .filter(dialog -> dialog.isShowing() && dialog.getTitle().equals("Capture Terminal")).findFirst().orElse(null);
    }

    private static JMenuItem contextCapture() {
        return Arrays.stream(MenuSelectionManager.defaultManager().getSelectedPath())
                .flatMap(element -> components(element.getComponent())).filter(JMenuItem.class::isInstance)
                .map(JMenuItem.class::cast).filter(item -> "Use capture".equals(item.getText())).findFirst().orElse(null);
    }

    private static void mouse(TerminalPanel terminal, int event, int column, int row, int button) {
        var metrics = terminal.getFontMetrics(terminal.getFont());
        int inset = terminal.preferences().padding();
        boolean context = button == MouseEvent.BUTTON3;
        terminal.dispatchEvent(new MouseEvent(terminal, event, System.currentTimeMillis(), context ? 0 : InputEvent.ALT_DOWN_MASK,
                inset + column * metrics.charWidth('W') + 1, inset + row * metrics.getHeight() + 1,
                1, context, button));
    }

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
                    var scroll = (JScrollPane) SwingUtilities.getAncestorOfClass(JScrollPane.class, preview);
                    int controlsHeight = join.getHeight();
                    int previewHeight = scroll.getHeight();
                    dialog.setSize(dialog.getWidth(), dialog.getHeight() + 180);
                    dialog.validate();
                    assertThat(join.getHeight()).isEqualTo(controlsHeight);
                    assertThat(scroll.getHeight() - previewHeight).isGreaterThanOrEqualTo(176);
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
