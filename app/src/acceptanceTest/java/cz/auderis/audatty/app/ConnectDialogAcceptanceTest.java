package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.connection.ConnectDialog;

import cz.auderis.audatty.settings.ApplicationSettings;
import cz.auderis.audatty.ssh.SshAuthentication;
import cz.auderis.audatty.ssh.SshConnectionParameters;
import org.apache.sshd.certificate.OpenSshCertificateBuilder;
import org.apache.sshd.common.config.keys.PublicKeyEntry;
import org.apache.sshd.common.config.keys.writer.openssh.OpenSSHKeyPairResourceWriter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import javax.imageio.ImageIO;
import javax.swing.JButton;
import javax.swing.JRadioButton;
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

    @Test
    void shouldLabelTheFieldsAndCancelConnectWithEscape(@TempDir Path temporary) throws Exception {
        try (var app = new GuiWorkspaceFixture(temporary, (parameters, size, listener) -> {
            throw new AssertionError("Unexpected connection");
        })) {
            SwingUtilities.invokeLater(() -> GuiWorkspaceFixture.menuItem(app.frame, "New Connection…").doClick(0));
            var connect = app.dialog("Connect");
            GuiWorkspaceFixture.edt(() -> {
                var labels = components(connect).filter(JLabel.class::isInstance).map(JLabel.class::cast)
                        .filter(label -> label.getLabelFor() instanceof JTextField).map(JLabel::getText).toList();
                assertThat(labels).contains("Host", "Port", "Username", "Private key");
                assertThat(components(connect).filter(JRadioButton.class::isInstance).map(JRadioButton.class::cast)
                        .filter(JRadioButton::isSelected).map(JRadioButton::getText)).containsExactly("Password");
                var root = connect.getRootPane();
                var escape = javax.swing.KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_ESCAPE, 0);
                var cancel = root.getInputMap(javax.swing.JComponent.WHEN_IN_FOCUSED_WINDOW).get(escape);
                assertThat(cancel).isNotNull();
                root.getActionMap().get(cancel).actionPerformed(new java.awt.event.ActionEvent(root, 0, "Escape"));
            });
            GuiWorkspaceFixture.await(() -> !connect.isShowing());
            assertThat(GuiWorkspaceFixture.edt(() -> app.sessions().count())).isZero();
        }
    }

    @Test
    void acceptsAnExplicitUserCertificateForTheSelectedKey(@TempDir Path temporary) throws Exception {
        var generator = java.security.KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        var key = generator.generateKeyPair();
        Path keyFile = temporary.resolve("fixture_key");
        try (var output = Files.newOutputStream(keyFile)) {
            OpenSSHKeyPairResourceWriter.INSTANCE.writePrivateKey(key, "", null, output);
        }
        var certificate = OpenSshCertificateBuilder.userCertificate().publicKey(key.getPublic())
                .id("fixture").principals(List.of("operator")).sign(generator.generateKeyPair());
        Path certificateFile = Files.writeString(temporary.resolve("fixture-cert.pub"), PublicKeyEntry.toString(certificate));
        var accepted = new AtomicReference<SshConnectionParameters>();
        var failure = new AtomicReference<Throwable>();
        var done = new CountDownLatch(1);
        SwingUtilities.invokeLater(() -> {
            var owner = new JFrame();
            var next = new Timer(40, null);
            next.addActionListener(event -> Arrays.stream(owner.getOwnedWindows()).filter(Window::isShowing)
                    .filter(JDialog.class::isInstance).map(JDialog.class::cast)
                    .filter(dialog -> dialog.getTitle().equals("Connect")).findFirst().ifPresent(dialog -> {
                        next.stop();
                        try {
                            var values = components(dialog).filter(JTextField.class::isInstance).map(JTextField.class::cast).toList();
                            values.get(0).setText("certificate-fixture.example");
                            values.get(1).setText("2200");
                            values.get(2).setText("operator");
                            components(dialog).filter(JRadioButton.class::isInstance).map(JRadioButton.class::cast)
                                    .filter(method -> "Private key".equals(method.getText())).findFirst().orElseThrow().doClick(0);
                            values.get(3).setText(keyFile.toString());
                            values.get(4).setText(certificateFile.toString());
                            button(dialog, "Connect").doClick(0);
                        } catch (Throwable error) {
                            failure.set(error);
                            dialog.dispose();
                        }
                    }));
            var timeout = new Timer(6_000, event -> Arrays.stream(owner.getOwnedWindows()).forEach(Window::dispose));
            timeout.setRepeats(false);
            try {
                next.start();
                timeout.start();
                accepted.set(new ConnectDialog().show(owner, ApplicationSettings.defaults()).orElseThrow());
            } catch (Throwable error) {
                failure.compareAndSet(null, error);
            } finally {
                timeout.stop();
                next.stop();
                owner.dispose();
                done.countDown();
            }
        });
        assertThat(done.await(10, TimeUnit.SECONDS)).isTrue();
        assertThat(failure.get()).isNull();
        assertThat(accepted.get().username()).isEqualTo("operator");
        assertThat(accepted.get().authentication()).isEqualTo(new SshAuthentication.PublicKeyFile(keyFile, null, certificateFile));
    }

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
                            assertThat(values).hasSize(5);
                            assertThat(values.get(4).isEnabled()).isFalse();
                            assertThat(values.get(4).isShowing()).isFalse();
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
                            components(dialog).filter(JRadioButton.class::isInstance).map(JRadioButton.class::cast)
                                    .filter(method -> "Private key".equals(method.getText())).findFirst().orElseThrow().doClick(0);
                            assertThat(values.get(4).isEnabled()).isTrue();
                            assertThat(values.get(4).isShowing()).isTrue();
                            assertThat(values.get(3).getVisibleRect().width).isGreaterThanOrEqualTo(100);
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
