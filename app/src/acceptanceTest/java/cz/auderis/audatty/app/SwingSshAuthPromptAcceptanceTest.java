package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.connection.SwingSshAuthPrompt;

import cz.auderis.audatty.ssh.SshAuthPrompt;
import cz.auderis.audatty.ssh.SshConnectionPurpose;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import javax.imageio.ImageIO;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPasswordField;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import java.awt.Component;
import java.awt.Container;
import java.awt.Window;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;

import static java.util.concurrent.TimeUnit.SECONDS;
import static org.assertj.core.api.Assertions.assertThat;

class SwingSshAuthPromptAcceptanceTest {
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void rendersDestinationAndRechecksPermissionBeforeRelease(boolean revoke) throws Exception {
        var ownerRef = new AtomicReference<JFrame>();
        SwingUtilities.invokeAndWait(() -> {
            var owner = new JFrame("Synthetic SSH login");
            owner.setSize(revoke ? 430 : 840, 400);
            owner.setVisible(true);
            ownerRef.set(owner);
        });
        var owner = ownerRef.get();
        var permitted = new AtomicBoolean(true);
        var rendered = new CompletableFuture<Void>();
        var response = new CompletableFuture<List<char[]>>();
        var destination = new SshAuthPrompt.Destination("2001:db8::42", 2244, "fixture-user",
                SshConnectionPurpose.SHELL);
        var challenge = new SshAuthPrompt.Round(2, "Verification", "Use the disposable fixture code.",
                List.of(new SshAuthPrompt.Question("Code", false)));
        var timerRef = new AtomicReference<Timer>();
        SwingUtilities.invokeAndWait(() -> {
            var timer = new Timer(25, null);
            timer.addActionListener(_ -> Arrays.stream(Window.getWindows()).filter(JDialog.class::isInstance)
                    .map(JDialog.class::cast)
                    .filter(dialog -> dialog.getOwner() == owner && dialog.isShowing())
                    .findFirst().ifPresent(dialog -> {
                        timer.stop();
                        try {
                            assertThat(components(dialog).filter(JLabel.class::isInstance).map(JLabel.class::cast)
                                    .map(JLabel::getText)).anyMatch(text -> text.contains("fixture-user@[2001:db8::42]:2244"))
                                    .contains("Round 2", "Code");
                            var field = components(dialog).filter(JPasswordField.class::isInstance)
                                    .map(JPasswordField.class::cast).findFirst().orElseThrow();
                            assertThat(field.getEchoChar()).isNotEqualTo((char) 0);
                            capture(dialog, revoke);
                            field.setText("synthetic-code");
                            permitted.set(!revoke);
                            components(dialog).filter(JOptionPane.class::isInstance).map(JOptionPane.class::cast)
                                    .findFirst().orElseThrow().setValue(JOptionPane.OK_OPTION);
                            rendered.complete(null);
                        } catch (Throwable failure) {
                            rendered.completeExceptionally(failure);
                            dialog.dispose();
                        }
                    }));
            timer.start();
            timerRef.set(timer);
        });
        Thread worker = Thread.ofVirtual().start(() -> {
            try {
                response.complete(SwingSshAuthPrompt.challenge(owner, permitted::get).respond(destination, challenge));
            } catch (IOException failure) {
                response.completeExceptionally(failure);
            }
        });
        try {
            rendered.get(8, SECONDS);
            List<char[]> answers = response.get(5, SECONDS);
            if (revoke) {
                assertThat(answers).isNull();
            } else {
                assertThat(answers).singleElement().satisfies(answer -> {
                    assertThat(answer).containsExactly("synthetic-code".toCharArray());
                    Arrays.fill(answer, '\0');
                });
            }
        } finally {
            worker.interrupt();
            SwingUtilities.invokeAndWait(() -> {
                timerRef.get().stop();
                owner.dispose();
            });
        }
    }

    private static void capture(JDialog dialog, boolean revoke) throws IOException {
        var image = new BufferedImage(dialog.getWidth(), dialog.getHeight(), BufferedImage.TYPE_INT_RGB);
        var graphics = image.createGraphics();
        try {
            dialog.printAll(graphics);
        } finally {
            graphics.dispose();
        }
        Path report = Path.of("build", "reports", "ssh-authentication");
        Files.createDirectories(report);
        ImageIO.write(image, "png", report.resolve(revoke ? "challenge-narrow.png" : "challenge.png").toFile());
    }

    private static Stream<Component> components(Component component) {
        return component instanceof Container children
                ? Stream.concat(Stream.of(component), Arrays.stream(children.getComponents()).flatMap(SwingSshAuthPromptAcceptanceTest::components))
                : Stream.of(component);
    }
}
