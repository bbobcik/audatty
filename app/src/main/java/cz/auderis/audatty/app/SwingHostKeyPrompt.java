package cz.auderis.audatty.app;

import cz.auderis.audatty.ssh.hostkey.HostKeyDecision;
import cz.auderis.audatty.ssh.hostkey.HostKeyIdentity;
import cz.auderis.audatty.ssh.hostkey.HostKeyPrompt;
import lombok.extern.slf4j.Slf4j;

import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Provides swing host key prompt behavior for desktop application code.
 */

@Slf4j
public final class SwingHostKeyPrompt implements HostKeyPrompt {

    /**
     * {@inheritDoc}
     */
    @Override
    public HostKeyDecision decide(HostKeyIdentity identity) {
        log.info("SSH unknown host-key prompt requested host={} algorithm={}", identity.hostAndPort(), identity.algorithm());
        AtomicReference<HostKeyDecision> decision = new AtomicReference<>(HostKeyDecision.REJECT);
        Runnable prompt = () -> {
            String message = /* language=text */ """
                    Trust SSH host key for %s?
                    Algorithm: %s""".formatted(identity.hostAndPort(), identity.algorithm());
            int result = JOptionPane.showConfirmDialog(null, message, "Unknown SSH Host Key", JOptionPane.YES_NO_OPTION);
            decision.set(result == JOptionPane.YES_OPTION ? HostKeyDecision.TRUST_AND_STORE : HostKeyDecision.REJECT);
        };
        if (SwingUtilities.isEventDispatchThread()) {
            prompt.run();
        } else {
            try {
                SwingUtilities.invokeAndWait(prompt);
            } catch (Exception exception) {
                log.warn("SSH unknown host-key prompt failed; rejecting host key", exception);
                return HostKeyDecision.REJECT;
            }
        }
        log.info("SSH unknown host-key prompt decision host={} decision={}", identity.hostAndPort(), decision.get());
        return decision.get();
    }
}
