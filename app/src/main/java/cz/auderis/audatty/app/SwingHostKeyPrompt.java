package cz.auderis.audatty.app;

import cz.auderis.audatty.ssh.hostkey.HostKeyDecision;
import cz.auderis.audatty.ssh.hostkey.HostKeyIdentity;
import cz.auderis.audatty.ssh.hostkey.HostKeyPrompt;

import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import java.util.concurrent.atomic.AtomicReference;

public final class SwingHostKeyPrompt implements HostKeyPrompt {

    @Override
    public HostKeyDecision decide(HostKeyIdentity identity) {
        AtomicReference<HostKeyDecision> decision = new AtomicReference<>(HostKeyDecision.REJECT);
        Runnable prompt = () -> {
            String message = "Trust SSH host key for " + identity.hostAndPort() + "?\n"
                    + "Algorithm: " + identity.algorithm();
            int result = JOptionPane.showConfirmDialog(null, message, "Unknown SSH Host Key", JOptionPane.YES_NO_OPTION);
            decision.set(result == JOptionPane.YES_OPTION ? HostKeyDecision.TRUST_AND_STORE : HostKeyDecision.REJECT);
        };
        if (SwingUtilities.isEventDispatchThread()) {
            prompt.run();
        } else {
            try {
                SwingUtilities.invokeAndWait(prompt);
            } catch (Exception exception) {
                return HostKeyDecision.REJECT;
            }
        }
        return decision.get();
    }
}
