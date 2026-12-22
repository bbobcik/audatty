package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.HelpSurfaces;
import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import cz.auderis.audatty.ssh.hostkey.HostKeyDecision;
import cz.auderis.audatty.ssh.hostkey.HostKeyIdentity;
import cz.auderis.audatty.ssh.hostkey.HostKeyPrompt;
import lombok.extern.slf4j.Slf4j;

import javax.swing.JOptionPane;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import java.awt.KeyboardFocusManager;
import java.awt.Dimension;
import java.awt.GraphicsEnvironment;
import java.awt.Toolkit;
import java.lang.reflect.InvocationTargetException;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

/** Presents first-use decisions and changed-key reviews on the Swing event thread. */
@Slf4j
public final class SwingHostKeyPrompt implements HostKeyPrompt {

    @Override
    public HostKeyDecision decide(HostKeyIdentity identity) {
        return onEventThread(() -> {
            String message = """
                    First connection to %s.

                    %s

                    Verify this fingerprint through a trusted source before saving the key.
                    """.formatted(identity.hostAndPort(), describe(identity));
            int choice = show("Trust SSH host key", message, "Trust and Save", "Cancel");
            return choice == 0 ? HostKeyDecision.TRUST_AND_STORE : HostKeyDecision.REJECT;
        });
    }

    @Override
    public void reviewChange(HostKeyIdentity saved, HostKeyIdentity presented) {
        onEventThread(() -> {
            String message = """
                    Connection to %s blocked because the SSH host key changed.

                    Saved key
                    %s

                    Presented key
                    %s

                    Contact your server administrator to verify the change.
                    Audatty kept the saved key.
                    """.formatted(saved.hostAndPort(), describe(saved), describe(presented));
            show("SSH host key changed", message, "Close");
            return HostKeyDecision.REJECT;
        });
    }

    private static String describe(HostKeyIdentity identity) {
        var details = identity.keyDetails();
        return details.keyType() + "\n" + details.fingerprint();
    }

    /** The last option is the safe default. */
    private static int show(String title, String message, String... options) {
        var owner = KeyboardFocusManager.getCurrentKeyboardFocusManager().getActiveWindow();
        var display = owner == null ? GraphicsEnvironment.getLocalGraphicsEnvironment().getDefaultScreenDevice()
                .getDefaultConfiguration() : owner.getGraphicsConfiguration();
        var bounds = display.getBounds();
        var insets = Toolkit.getDefaultToolkit().getScreenInsets(display);
        int width = Math.min(500, Math.max(160, bounds.width - insets.left - insets.right - 110));
        int height = Math.max(100, bounds.height - insets.top - insets.bottom - 180);
        var body = new JTextArea(message.stripTrailing());
        body.setFont(UIManager.getFont("Label.font"));
        body.setLineWrap(true);
        body.setWrapStyleWord(true);
        body.setEditable(false);
        body.setOpaque(false);
        body.setSize(width, Short.MAX_VALUE);
        int wrappedHeight = body.getPreferredSize().height;
        var scroll = new JScrollPane(body, JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED, JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setBorder(null);
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        scroll.setPreferredSize(new Dimension(width, Math.min(wrappedHeight, height)));
        body.setCaretPosition(0);
        return ResizableOptionPane.showOptionDialog(owner, HelpSurfaces.withHelp(scroll, "host-key.prompt"), title, JOptionPane.DEFAULT_OPTION,
                JOptionPane.WARNING_MESSAGE, null, options, options[options.length - 1]);
    }

    private static HostKeyDecision onEventThread(Supplier<HostKeyDecision> action) {
        try {
            if (SwingUtilities.isEventDispatchThread()) {
                return action.get();
            }
            var decision = new AtomicReference<>(HostKeyDecision.REJECT);
            SwingUtilities.invokeAndWait(() -> decision.set(action.get()));
            return decision.get();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (InvocationTargetException | RuntimeException failure) {
            log.warn("SSH host-key prompt failed; connection rejected", failure);
        }
        return HostKeyDecision.REJECT;
    }
}
