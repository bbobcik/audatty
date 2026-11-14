package cz.auderis.audatty.app;

import cz.auderis.audatty.settings.ApplicationSettings;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import javax.imageio.ImageIO;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import java.awt.Component;
import java.awt.Container;
import java.awt.Window;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class ConnectDialogAcceptanceTest {

    @ParameterizedTest
    @ValueSource(ints = { 440, 850 })
    void rendersValidationAndCancelsKeyCheck(int ownerWidth) throws Exception {
        var done = new CountDownLatch(1);
        var failure = new AtomicReference<Throwable>();
        SwingUtilities.invokeLater(() -> {
            var owner = new JFrame();
            owner.setSize(ownerWidth, 360);
            owner.setVisible(true);
            var next = new Timer(40, null);
            next.addActionListener(event -> Arrays.stream(Window.getWindows()).filter(JDialog.class::isInstance)
                    .map(JDialog.class::cast).filter(dialog -> dialog.isShowing() && dialog.getTitle().equals("Connect"))
                    .findFirst().ifPresent(dialog -> {
                        next.stop();
                        try {
                            List<JTextField> values = components(dialog).filter(JTextField.class::isInstance)
                                    .map(JTextField.class::cast).toList();
                            assertThat(values).hasSize(4);
                            values.get(0).setText("app.example.test");
                            values.get(1).setText("70000");
                            values.get(2).setText("operator");
                            button(dialog, "Connect").doClick(0);
                            assertThat(components(dialog).filter(JLabel.class::isInstance).map(JLabel.class::cast)
                                    .map(JLabel::getText)).contains("Enter a port between 1 and 65535.");
                            var image = new BufferedImage(dialog.getWidth(), dialog.getHeight(), BufferedImage.TYPE_INT_RGB);
                            var graphics = image.createGraphics();
                            try {
                                dialog.printAll(graphics);
                            } finally {
                                graphics.dispose();
                            }
                            Path report = Path.of("build", "reports", "connect-dialog");
                            Files.createDirectories(report);
                            ImageIO.write(image, "png", report.resolve("validation-" + ownerWidth + ".png").toFile());
                            values.get(1).setText("22");
                            components(dialog).filter(JCheckBox.class::isInstance).map(JCheckBox.class::cast)
                                    .findFirst().orElseThrow().doClick(0);
                            values.get(3).setText(report.resolve("missing-key").toAbsolutePath().toString());
                            button(dialog, "Validate key").doClick(0);
                            assertThat(button(dialog, "Connect").isEnabled()).isFalse();
                            button(dialog, "Cancel").doClick(0);
                        } catch (Throwable error) {
                            failure.set(error);
                            dialog.dispose();
                        }
                    }));
            Timer timeout = new Timer(4_000, event -> {
                failure.set(new AssertionError("Connect did not complete"));
                Arrays.stream(Window.getWindows()).filter(window -> window.getOwner() == owner).forEach(Window::dispose);
            });
            timeout.setRepeats(false);
            try {
                next.start();
                timeout.start();
                assertThat(new ConnectDialog().show(owner, ApplicationSettings.defaults())).isEmpty();
            } catch (Throwable error) {
                failure.set(error);
            } finally {
                next.stop();
                timeout.stop();
                owner.dispose();
                done.countDown();
            }
        });
        assertThat(done.await(10, TimeUnit.SECONDS)).isTrue();
        assertThat(failure.get()).isNull();
    }

    private static JButton button(JDialog dialog, String label) {
        return components(dialog).filter(JButton.class::isInstance).map(JButton.class::cast)
                .filter(value -> value.getText().equals(label)).findFirst().orElseThrow();
    }

    private static Stream<Component> components(Component component) {
        return component instanceof Container children
                ? Stream.concat(Stream.of(component), Arrays.stream(children.getComponents()).flatMap(ConnectDialogAcceptanceTest::components))
                : Stream.of(component);
    }
}
