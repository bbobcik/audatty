package cz.auderis.audatty.app;

import cz.auderis.audatty.ssh.hostkey.HostKeyDecision;
import cz.auderis.audatty.ssh.hostkey.HostKeyIdentity;
import cz.auderis.audatty.ssh.hostkey.HostKeyPrompt;
import lombok.extern.slf4j.Slf4j;

import javax.swing.JOptionPane;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import java.awt.KeyboardFocusManager;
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
            int choice = show("Trust SSH host key", message, "Cancel", "Trust and Save");
            return choice == 1 ? HostKeyDecision.TRUST_AND_STORE : HostKeyDecision.REJECT;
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

    private static int show(String title, String message, String... options) {
        var body = new JTextArea(message.stripTrailing());
        body.setFont(UIManager.getFont("Label.font"));
        body.setColumns(32);
        body.setLineWrap(true);
        body.setWrapStyleWord(true);
        body.setEditable(false);
        body.setOpaque(false);
        var owner = KeyboardFocusManager.getCurrentKeyboardFocusManager().getActiveWindow();
        return JOptionPane.showOptionDialog(owner, body, title, JOptionPane.DEFAULT_OPTION,
                JOptionPane.WARNING_MESSAGE, null, options, options[0]);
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
