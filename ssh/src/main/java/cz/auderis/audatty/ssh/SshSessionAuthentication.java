package cz.auderis.audatty.ssh;

import lombok.extern.slf4j.Slf4j;
import org.apache.sshd.client.SshClient;
import org.apache.sshd.client.auth.keyboard.UserAuthKeyboardInteractiveFactory;
import org.apache.sshd.client.auth.keyboard.UserInteraction;
import org.apache.sshd.client.auth.password.UserAuthPasswordFactory;
import org.apache.sshd.client.auth.pubkey.UserAuthPublicKeyFactory;
import org.apache.sshd.client.auth.pubkey.PublicKeyAuthenticationReporter;
import org.apache.sshd.client.session.ClientSession;
import org.apache.sshd.common.SshConstants;
import org.apache.sshd.common.SshException;
import org.apache.sshd.common.config.keys.KeyUtils;
import org.apache.sshd.common.digest.BuiltinDigests;
import org.apache.sshd.common.keyprovider.KeyIdentityProvider;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.net.SocketTimeoutException;
import java.security.KeyPair;
import java.security.PublicKey;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;

/** Handles authentication for shell, SFTP and probe connections. */
@Slf4j
public final class SshSessionAuthentication {

    private SshSessionAuthentication() {
    }

    public enum Purpose { SHELL, SFTP, PROBE, KEY_VERIFICATION, FORWARDING }

    static PublicKey configure(SshClient client, SshAuthentication authentication, String expectedFingerprint,
                             SshAuthPrompt.Destination destination) throws IOException {
        client.setAgentFactory(null);
        if (authentication instanceof SshAuthentication.PublicKeyFile key) {
            KeyPair selected = new SshPrivateKeyValidator().loadSelectedKey(key, destination);
            if (expectedFingerprint != null && !expectedFingerprint.equals(fingerprint(selected.getPublic()))) {
                throw new SshAuthenticationException("The private key does not match the selected public-key fingerprint");
            }
            client.setKeyIdentityProvider(KeyIdentityProvider.wrapKeyPairs(selected));
            client.setUserAuthFactories(List.of(UserAuthPublicKeyFactory.INSTANCE));
            return selected.getPublic();
        } else if (authentication instanceof SshAuthentication.AgentIdentity agent) {
            approveAgent(agent, destination);
            client.setAgentFactory(new SelectedSshAgentFactory(agent));
            client.setKeyIdentityProvider(KeyIdentityProvider.EMPTY_KEYS_PROVIDER);
            client.setUserAuthFactories(List.of(UserAuthPublicKeyFactory.INSTANCE));
            return agent.publicKey();
        } else if (authentication instanceof SshAuthentication.KeyboardInteractive interactive) {
            client.setKeyIdentityProvider(KeyIdentityProvider.EMPTY_KEYS_PROVIDER);
            client.setUserAuthFactories(List.of(UserAuthKeyboardInteractiveFactory.INSTANCE));
            client.getProperties().put(UserInteraction.AUTO_DETECT_PASSWORD_PROMPT, false);
            client.setUserInteraction(new SshLoginChallenge(interactive.challengePrompt(), destination));
            return null;
        } else {
            client.setKeyIdentityProvider(KeyIdentityProvider.EMPTY_KEYS_PROVIDER);
            client.setUserAuthFactories(List.of(UserAuthPasswordFactory.INSTANCE, UserAuthKeyboardInteractiveFactory.INSTANCE));
            return null;
        }
    }

    private static void approveAgent(SshAuthentication.AgentIdentity agent, SshAuthPrompt.Destination destination) throws IOException {
        try {
            if (!agent.approval().approve(destination, fingerprint(agent.publicKey()))) {
                throw new InterruptedIOException("Agent approval was declined");
            }
            ApacheMinaSshConnectionSetup.checkInterrupted();
        } catch (InterruptedIOException cancelled) {
            throw new InterruptedIOException("SSH local-agent approval was cancelled");
        } catch (IOException | RuntimeException failure) {
            throw new SshAuthenticationException("The selected SSH local-agent identity could not be approved");
        }
    }

    static void authenticateSelectedKey(ClientSession session, PublicKey selected, Duration timeout, Purpose purpose)
            throws IOException {
        var signed = new AtomicBoolean();
        var accepted = new AtomicBoolean();
        session.setPublicKeyAuthenticationReporter(new PublicKeyAuthenticationReporter() {
            @Override
            public void signalSignatureAttempt(ClientSession ignored, String service, KeyPair identity, String algorithm, byte[] signature) {
                signed.set(matches(identity));
            }

            @Override
            public void signalAuthenticationSuccess(ClientSession ignored, String service, KeyPair identity) {
                accepted.set(signed.get() && matches(identity));
            }

            private boolean matches(KeyPair identity) {
                return identity != null && KeyUtils.compareKeys(identity.getPublic(), selected);
            }
        });
        try {
            authenticate(session, null, timeout, purpose);
            if (!accepted.get()) {
                throw new SshAuthenticationException("SSH authentication completed without proof of the selected key");
            }
        } finally {
            session.setPublicKeyAuthenticationReporter(null);
        }
    }

    static String fingerprint(PublicKey selected) {
        return KeyUtils.getFingerPrint(BuiltinDigests.sha256, selected);
    }

    /**
     * Never propagates raw authentication exception messages, causes, or suppressed failures.
     */
    public static void authenticate(ClientSession session, SshAuthentication authentication, Duration timeout, Purpose purpose)
            throws IOException {
        log.info("SSH authentication purpose={} status=STARTED", purpose);
        try {
            if (authentication instanceof SshAuthentication.KeyboardInteractive
                    && session.getUserInteraction() instanceof SshLoginChallenge challenge) {
                verifyChallenge(session, timeout, challenge);
            } else {
                verify(session, authentication, timeout);
            }
        } catch (IOException | RuntimeException failure) {
            Reason reason = classify(failure);
            log.warn("SSH authentication purpose={} status=FAILED reason={}", purpose, reason);
            if (reason == Reason.INTERRUPTED) {
                throw new InterruptedIOException(reason.message);
            }
            throw new SshAuthenticationException(reason.message);
        }
        log.info("SSH authentication purpose={} status=SUCCEEDED", purpose);
    }

    private static void verifyChallenge(ClientSession session, Duration timeout, SshLoginChallenge challenge)
            throws IOException {
        try {
            session.auth().verify(timeout);
            if (!challenge.responded()) {
                throw new SshAuthenticationException("SSH login completed without a keyboard-interactive response");
            }
        } finally {
            challenge.finish();
            if (challenge.cancelled()) {
                throw new InterruptedIOException("SSH login challenge was cancelled");
            }
        }
    }

    private static void verify(ClientSession session, SshAuthentication authentication, Duration timeout) throws IOException {
        if (!(authentication instanceof SshAuthentication.Password password)) {
            session.auth().verify(timeout);
            return;
        }

        char[] chars = password.password();
        String identity;
        try {
            identity = new String(chars);
        } finally {
            Arrays.fill(chars, '\0');
        }
        session.addPasswordIdentity(identity);
        try {
            session.auth().verify(timeout);
        } finally {
            session.removePasswordIdentity(identity);
        }
    }

    private static Reason classify(Exception failure) {
        if (failure instanceof SocketTimeoutException || failure.getCause() instanceof TimeoutException) {
            return Reason.TIMEOUT;
        }
        if (failure instanceof InterruptedIOException) {
            return Reason.INTERRUPTED;
        }
        if (failure instanceof SshException ssh
                && ssh.getDisconnectCode() == SshConstants.SSH2_DISCONNECT_NO_MORE_AUTH_METHODS_AVAILABLE) {
            return Reason.REJECTED;
        }
        return Reason.FAILED;
    }

    private enum Reason {
        REJECTED("SSH authentication was rejected"),
        TIMEOUT("SSH authentication timed out"),
        INTERRUPTED("SSH authentication was interrupted"),
        FAILED("SSH authentication failed");

        private final String message;

        Reason(String message) {
            this.message = message;
        }
    }
}
