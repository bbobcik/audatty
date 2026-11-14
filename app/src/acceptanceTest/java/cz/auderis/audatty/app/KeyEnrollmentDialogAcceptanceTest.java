package cz.auderis.audatty.app;

import cz.auderis.audatty.ssh.SshKeyEnrollmentService.Destination;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import javax.imageio.ImageIO;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.Container;
import java.awt.Window;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class KeyEnrollmentDialogAcceptanceTest {

    @ParameterizedTest
    @ValueSource(ints = {800, 480})
    void showsExplicitTargetAndNoWriteOrLoginByDefault(int width) throws Exception {
        var frame = onEdt(() -> {
            var owner = new JFrame("Synthetic saved server");
            owner.setSize(width, 500);
            owner.setLocationRelativeTo(null);
            owner.setVisible(true);
            var enrollment = new KeyEnrollmentDialog(owner, new Destination("fixture.example.test", 2222, "fixture-user"), null);
            SwingUtilities.invokeLater(enrollment::show);
            return owner;
        });
        try {
            onEdt(() -> {
                var dialog = enrollmentDialog();
                assertThat(dialog).isNotNull();
                var all = components(dialog.getContentPane()).toList();
                assertThat(all.stream().filter(JTextArea.class::isInstance).map(JTextArea.class::cast).map(JTextArea::getText))
                        .anySatisfy(text -> assertThat(text).contains("fixture-user", "fixture.example.test", "2222"));
                assertThat(all.stream().filter(JButton.class::isInstance).map(JButton.class::cast))
                        .anySatisfy(button -> {
                            assertThat(button.getText()).isEqualTo("Verify Login");
                            assertThat(button.isEnabled()).isFalse();
                        });
                assertThat(dialog.getRootPane().getDefaultButton().getText()).isEqualTo("Close");
                var body = dialog.getContentPane();
                var image = new BufferedImage(body.getWidth(), body.getHeight(), BufferedImage.TYPE_INT_RGB);
                var graphics = image.createGraphics();
                try {
                    body.printAll(graphics);
                } finally {
                    graphics.dispose();
                }
                var reports = Files.createDirectories(Path.of("build", "reports", "key-enrollment"));
                ImageIO.write(image, "png", reports.resolve("key-enrollment-" + width + ".png").toFile());
                dialog.getRootPane().getDefaultButton().doClick();
                return null;
            });
        } finally {
            onEdt(() -> {
                var dialog = enrollmentDialog();
                if (dialog != null) {
                    dialog.dispose();
                }
                frame.dispose();
                return null;
            });
        }
    }

    private static JDialog enrollmentDialog() {
        for (Window window : Window.getWindows()) {
            if (window instanceof JDialog dialog && dialog.isShowing() && "SSH key enrollment".equals(dialog.getTitle())) {
                return dialog;
            }
        }
        return null;
    }

    private static Stream<Component> components(Component component) {
        return component instanceof Container container
                ? Stream.concat(Stream.of(component), Stream.of(container.getComponents()).flatMap(KeyEnrollmentDialogAcceptanceTest::components))
                : Stream.of(component);
    }

    private static <T> T onEdt(Callable<T> action) throws Exception {
        var task = new FutureTask<>(action);
        SwingUtilities.invokeLater(task);
        return task.get(10, TimeUnit.SECONDS);
    }
}
