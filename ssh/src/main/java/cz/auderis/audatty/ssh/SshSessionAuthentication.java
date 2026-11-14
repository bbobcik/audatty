package cz.auderis.audatty.ssh;

import lombok.extern.slf4j.Slf4j;
import org.apache.sshd.client.SshClient;
import org.apache.sshd.client.auth.keyboard.UserAuthKeyboardInteractiveFactory;
import org.apache.sshd.client.auth.password.UserAuthPasswordFactory;
import org.apache.sshd.client.auth.pubkey.UserAuthPublicKeyFactory;
import org.apache.sshd.client.session.ClientSession;
import org.apache.sshd.common.SshConstants;
import org.apache.sshd.common.SshException;
import org.apache.sshd.common.keyprovider.KeyIdentityProvider;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.net.SocketTimeoutException;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeoutException;

/** Handles authentication for shell, SFTP and probe connections. */
@Slf4j
public final class SshSessionAuthentication {

    private SshSessionAuthentication() {
    }

    public enum Purpose { SHELL, SFTP, PROBE }

    public static void configure(SshClient client, SshAuthentication authentication) throws IOException {
        if (authentication instanceof SshAuthentication.PublicKeyFile(var path)) {
            var keys = new SshPrivateKeyValidator().loadKeyPairs(path);
            client.setKeyIdentityProvider(KeyIdentityProvider.wrapKeyPairs(keys));
            client.setUserAuthFactories(List.of(UserAuthPublicKeyFactory.INSTANCE));
        } else {
            client.setKeyIdentityProvider(KeyIdentityProvider.EMPTY_KEYS_PROVIDER);
            client.setUserAuthFactories(List.of(UserAuthPasswordFactory.INSTANCE, UserAuthKeyboardInteractiveFactory.INSTANCE));
        }
    }

    /**
     * Never propagates raw authentication exception messages, causes, or suppressed failures.
     */
    public static void authenticate(ClientSession session, SshAuthentication authentication, Duration timeout, Purpose purpose)
            throws IOException {
        log.info("SSH authentication purpose={} status=STARTED", purpose);
        try {
            verify(session, authentication, timeout);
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
