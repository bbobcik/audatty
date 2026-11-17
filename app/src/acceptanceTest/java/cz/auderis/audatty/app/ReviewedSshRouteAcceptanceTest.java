package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.connection.ReviewedSshRouteDialog;

import cz.auderis.audatty.ssh.SshAuthentication;
import cz.auderis.audatty.ssh.SshConnectionParameters;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import javax.imageio.ImageIO;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JTextArea;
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
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class ReviewedSshRouteAcceptanceTest {
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void rendersThePinReviewAndRejectsAChangedProfile(boolean profileRemainsCurrent) throws Exception {
        var current = new AtomicBoolean(true);
        var accepted = new AtomicReference<Optional<SshConnectionParameters>>();
        var failure = new AtomicReference<Throwable>();
        var finished = new CountDownLatch(1);
        var pin = "SHA256:" + "Y".repeat(43);
        var parameters = new SshConnectionParameters("fixture.example", 2222, "operator",
                new SshAuthentication.PublicKeyFile(Path.of("synthetic-private-key-location")));
        SwingUtilities.invokeLater(() -> {
            var owner = new JFrame();
            var timer = new Timer(35, null);
            int[] phase = {0};
            int[] ticks = {0};
            timer.addActionListener(event -> {
                try {
                    if (++ticks[0] > 150) throw new AssertionError("Route review did not finish");
                    var dialog = Arrays.stream(owner.getOwnedWindows()).filter(Window::isShowing)
                            .filter(JDialog.class::isInstance).map(JDialog.class::cast)
                            .filter(window -> window.getTitle().equals(phase[0] == 0 ? "SSH route" : "Review SSH route"))
                            .findFirst().orElse(null);
                    if (dialog == null) return;
                    if (phase[0]++ == 0) {
                        var fields = components(dialog).filter(JTextField.class::isInstance).map(JTextField.class::cast).toList();
                        assertThat(fields.getFirst().getText()).isEqualTo("operator@fixture.example:2222");
                        fields.get(1).setText("Fixture route");
                        fields.get(2).setText(pin);
                        button(dialog, "Remove").doClick(0);
                        button(dialog, "Review Path").doClick(0);
                    } else {
                        var review = components(dialog).filter(JTextArea.class::isInstance).map(JTextArea.class::cast)
                                .findFirst().orElseThrow();
                        assertThat(review.getText()).contains("Fixture route", "operator@fixture.example:2222", pin)
                                .doesNotContain("synthetic-private-key-location");
                        if (profileRemainsCurrent) render(dialog);
                        current.set(profileRemainsCurrent);
                        button(dialog, "Open Route").doClick(0);
                    }
                } catch (Throwable problem) {
                    failure.set(problem);
                    timer.stop();
                    Arrays.stream(owner.getOwnedWindows()).forEach(Window::dispose);
                }
            });
            try {
                owner.setSize(650, 430);
                owner.setVisible(true);
                timer.start();
                accepted.set(ReviewedSshRouteDialog.show(owner, parameters, current::get));
                assertThat(phase[0]).isEqualTo(2);
            } catch (Throwable problem) {
                failure.compareAndSet(null, problem);
            } finally {
                timer.stop();
                owner.dispose();
                finished.countDown();
            }
        });
        assertThat(finished.await(12, TimeUnit.SECONDS)).isTrue();
        assertThat(failure.get()).isNull();
        if (profileRemainsCurrent) {
            assertThat(accepted.get()).hasValueSatisfying(ready -> {
                assertThat(ready.reviewedRoute().bastions()).isEmpty();
                assertThat(ready.reviewedRoute().destination().verifiedHostFingerprint()).isEqualTo(pin);
            });
        } else {
            assertThat(accepted.get()).isEmpty();
        }
    }

    private static JButton button(Component root, String label) {
        return components(root).filter(JButton.class::isInstance).map(JButton.class::cast)
                .filter(button -> label.equals(button.getText())).findFirst().orElseThrow();
    }

    private static Stream<Component> components(Component root) {
        return root instanceof Container container ? Stream.concat(Stream.of(root),
                Arrays.stream(container.getComponents()).flatMap(ReviewedSshRouteAcceptanceTest::components)) : Stream.of(root);
    }

    private static void render(JDialog dialog) throws Exception {
        var image = new BufferedImage(dialog.getWidth(), dialog.getHeight(), BufferedImage.TYPE_INT_RGB);
        var graphics = image.createGraphics();
        try {
            dialog.printAll(graphics);
        } finally {
            graphics.dispose();
        }
        Path output = Path.of("build", "reports", "ssh-route-review", "direct-route.png");
        Files.createDirectories(output.getParent());
        ImageIO.write(image, "png", output.toFile());
    }
}
