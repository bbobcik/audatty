package cz.auderis.audatty.app;

import cz.auderis.audatty.ssh.hostkey.FileKnownHostsStore;
import cz.auderis.audatty.ssh.hostkey.HostKeyIdentity;
import cz.auderis.audatty.ssh.hostkey.HostKeyPolicy;
import cz.auderis.audatty.ssh.hostkey.HostKeyVerificationResult;
import cz.auderis.audatty.ssh.hostkey.HostKeyVerificationStatus;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import javax.imageio.ImageIO;
import javax.swing.JDialog;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JTextArea;
import javax.swing.LookAndFeel;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Window;
import java.awt.event.WindowEvent;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;

import static org.assertj.core.api.Assertions.assertThat;

/** Exercises the production prompt with disposable keys and no network or live profile. */
class SwingHostKeyPromptAcceptanceTest {

    private static final String KEY = "MCowBQYDK2VwAyEA11qYAYKxCrfVS/7TyWQHOg7hcvPapiMlrwIaaPcHURo=";
    private static final String OTHER_KEY = "MCowBQYDK2VwAyEAPUAXw+hDiVqStwqnTRt+vJyYLM8uxJaMwM1V8Sr0Zgw=";
    private static final String FINGERPRINT = "SHA256:bbXpuKG6zhzdmnxq256TlqzFBzRl2f6OOg722cYNbU8";
    private static final String HOST = "2001:db8::1";
    private static final int PORT = 2222;
    private static LookAndFeel originalLookAndFeel;
    private static Object originalUnifiedBackground;

    @TempDir
    Path tempDir;

    @BeforeAll
    static void installProductionLookAndFeel() throws Exception {
        onEdt(() -> {
            originalLookAndFeel = UIManager.getLookAndFeel();
            originalUnifiedBackground = UIManager.get("TitlePane.unifiedBackground");
            new LookAndFeelInstaller().install();
            return null;
        });
    }

    @AfterAll
    static void restoreLookAndFeel() throws Exception {
        onEdt(() -> {
            UIManager.setLookAndFeel(originalLookAndFeel);
            UIManager.put("TitlePane.unifiedBackground", originalUnifiedBackground);
            return null;
        });
    }

    @ParameterizedTest
    @CsvSource({"800, true", "440, false"})
    void rendersFirstUseAndRejectsByDefault(int ownerWidth, boolean pressDefault) throws Exception {
        var store = store();
        var policy = new HostKeyPolicy(store, new SwingHostKeyPrompt());
        var parent = createOwner(ownerWidth);
        try {
            var verification = startVerification(policy, publicKey(KEY));
            JDialog dialog = awaitDialog("Trust SSH host key");
            var originalSize = onEdt(() -> {
                assertThat(textArea(dialog).getText()).contains("[2001:db8:0:0:0:0:0:1]:2222", "ssh-ed25519", FINGERPRINT);
                assertThat(dialog.getRootPane().getDefaultButton().getText()).isEqualTo("Cancel");
                assertThat(dialog.isResizable()).isTrue();
                return dialog.getSize();
            });
            resize(dialog, new Dimension(originalSize.width + 100, originalSize.height + 45),
                    size -> size.width > originalSize.width);
            resize(dialog, new Dimension(originalSize.width - 30, originalSize.height + 45),
                    size -> size.width < originalSize.width);
            resize(dialog, originalSize, originalSize::equals);
            onEdt(() -> {
                var content = textArea(dialog);
                var lastLine = content.modelToView2D(content.getDocument().getLength());
                assertThat(content.getVisibleRect().contains(lastLine)).isTrue();
                saveEvidence(dialog, "first-use-" + ownerWidth);
                if (pressDefault) {
                    dialog.getRootPane().getDefaultButton().doClick();
                } else {
                    dialog.dispatchEvent(new WindowEvent(dialog, WindowEvent.WINDOW_CLOSING));
                }
                return null;
            });
            var result = verification.get(10, TimeUnit.SECONDS);
            assertThat(result.accepted()).isFalse();
            assertThat(result.status()).isEqualTo(HostKeyVerificationStatus.UNKNOWN_REJECTED);
            assertThat(store.find(HOST, PORT)).isEmpty();
        } finally {
            dispose(parent, "Trust SSH host key");
        }
    }

    @Test
    void rendersBothKeysAndLeavesTheExistingPinIntact() throws Exception {
        var store = store();
        var saved = HostKeyIdentity.fromPublicKey(HOST, PORT, publicKey(KEY));
        var presented = publicKey(OTHER_KEY);
        store.store(saved);
        var policy = new HostKeyPolicy(store, new SwingHostKeyPrompt());
        var parent = createOwner(800);
        try {
            var verification = startVerification(policy, presented);
            JDialog dialog = awaitDialog("SSH host key changed");
            onEdt(() -> {
                var content = textArea(dialog);
                assertThat(content.getText()).contains("Connection", "blocked", "Saved key", FINGERPRINT,
                        "Presented key", HostKeyIdentity.fromPublicKey(HOST, PORT, presented).keyDetails().fingerprint());
                assertThat(dialog.getRootPane().getDefaultButton().getText()).isEqualTo("Close");
                assertActionsFit(dialog, "Close");
                saveEvidence(dialog, "changed-key");
                dialog.getRootPane().getDefaultButton().doClick();
                return null;
            });
            var result = verification.get(10, TimeUnit.SECONDS);
            assertThat(result.accepted()).isFalse();
            assertThat(result.status()).isEqualTo(HostKeyVerificationStatus.CHANGED_KEY);
            assertThat(store.find(HOST, PORT)).hasValue(saved);
        } finally {
            dispose(parent, "SSH host key changed");
        }
    }

    /**
     * Resizes in a step of its own. A window manager reports each resize later, and the report of an earlier size
     * can overwrite a newer one for a moment, so the size is read only after the reports have had time to arrive.
     */
    private static void resize(JDialog dialog, Dimension size, Predicate<Dimension> reached) throws Exception {
        onEdt(() -> {
            dialog.setSize(size);
            return null;
        });
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        do {
            Thread.sleep(200);
        } while (!reached.test(onEdt(dialog::getSize)) && System.nanoTime() < deadline);
        onEdt(() -> {
            assertThat(dialog.getSize()).matches(reached, "resized to " + size);
            dialog.validate();
            assertActionsFit(dialog, "Trust and Save", "Cancel");
            return null;
        });
    }

    private static void assertActionsFit(JDialog dialog, String... labels) {
        var pane = dialog.getRootPane();
        for (String label : labels) {
            var button = findButton(pane, label);
            assertThat(button).as(label).isNotNull();
            var bounds = SwingUtilities.convertRectangle(button.getParent(), button.getBounds(), pane);
            assertThat(pane.getVisibleRect().contains(bounds)).as("fully visible %s button", label).isTrue();
        }
    }

    private static JButton findButton(Container parent, String label) {
        for (var component : parent.getComponents()) {
            if (component instanceof JButton button && label.equals(button.getText())) return button;
            if (component instanceof Container child) {
                var button = findButton(child, label);
                if (button != null) return button;
            }
        }
        return null;
    }

    private static void saveEvidence(JDialog dialog, String name) throws Exception {
        var image = new BufferedImage(dialog.getWidth(), dialog.getHeight(), BufferedImage.TYPE_INT_RGB);
        var graphics = image.createGraphics();
        try {
            dialog.printAll(graphics);
        } finally {
            graphics.dispose();
        }
        Path dir = Path.of("build", "reports", "host-key-prompt");
        Files.createDirectories(dir);
        ImageIO.write(image, "png", dir.resolve(name + ".png").toFile());
    }

    private static JTextArea textArea(Container container) {
        for (Component component : container.getComponents()) {
            if (component instanceof JTextArea text) {
                return text;
            }
            if (component instanceof Container nested) {
                JTextArea text = textArea(nested);
                if (text != null) {
                    return text;
                }
            }
        }
        return null;
    }

    private static JFrame createOwner(int width) throws Exception {
        return onEdt(() -> {
            JFrame frame = new JFrame("Synthetic SSH connection");
            frame.setSize(new Dimension(width, 500));
            frame.setLocationRelativeTo(null);
            frame.setVisible(true);
            return frame;
        });
    }

    private static FutureTask<HostKeyVerificationResult> startVerification(HostKeyPolicy policy, PublicKey key) {
        var task = new FutureTask<>(() -> policy.verify(HOST, PORT, key));
        Thread.ofVirtual().start(task);
        return task;
    }

    private static JDialog awaitDialog(String title) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        do {
            var dialog = onEdt(() -> findDialog(title));
            if (dialog != null) {
                return dialog;
            }
            Thread.sleep(25);
        } while (System.nanoTime() < deadline);
        throw new AssertionError("Host-key dialog did not appear: " + title);
    }

    private static JDialog findDialog(String title) {
        for (Window window : Window.getWindows()) {
            if (window instanceof JDialog dialog && dialog.isShowing() && title.equals(dialog.getTitle())) {
                return dialog;
            }
        }
        return null;
    }

    private static void dispose(JFrame parent, String title) throws Exception {
        onEdt(() -> {
            JDialog dialog = findDialog(title);
            if (dialog != null) {
                dialog.dispose();
            }
            parent.dispose();
            return null;
        });
    }

    private static <T> T onEdt(Callable<T> action) throws Exception {
        var task = new FutureTask<>(action);
        SwingUtilities.invokeLater(task);
        return task.get(10, TimeUnit.SECONDS);
    }

    private FileKnownHostsStore store() {
        return new FileKnownHostsStore(tempDir.resolve("known_hosts"));
    }

    private static PublicKey publicKey(String encoded) throws Exception {
        return KeyFactory.getInstance("Ed25519").generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(encoded)));
    }
}
