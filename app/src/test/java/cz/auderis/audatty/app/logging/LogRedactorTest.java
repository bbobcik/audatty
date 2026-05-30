package cz.auderis.audatty.app.logging;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Provides log redactor test behavior for application logging code.
 */

class LogRedactorTest {

    /**
     * Coordinates the should redact sensitive log message parts helper behavior for the surrounding workflow.
     */
    @ParameterizedTest
    @CsvSource(textBlock = """
            org.apache.sshd.common.config.keys.loader.openssh.OpenSSHKeyPairResourceParser | extractKeyPairs(Z:\\fixture_keys\\demo_operator_20250101.openssh_priv.txt) read public key #1: ecdsa-sha2-nistp521 SHA256:L5chKqZMGesOhI2ZSqNyeTKW0BtA6XnswkPlk2Hqrg0 | extractKeyPairs(<redacted-path>) read public key #1: ecdsa-sha2-nistp521 SHA256:L5chKqZMGesOhI2ZSqNyeTKW0BtA6XnswkPlk2Hqrg0
            org.apache.sshd.common.config.keys.loader.openssh.OpenSSHKeyPairResourceParser | extractKeyPairs(Z:\\fixture_keys\\demo_operator_20250101.openssh_priv.txt) add private key #1: ecdsa-sha2-nistp521 demo_operator_202501 | extractKeyPairs(<redacted-path>) add private key #1: ecdsa-sha2-nistp521 <redacted-comment>
            org.apache.sshd.client.auth.keyboard.UserAuthKeyboardInteractive | processAuthDataRequest(session)[ssh-connection] response #1: superSecretPassword | processAuthDataRequest(session)[ssh-connection] response #1: <redacted>
            org.apache.sshd.client.auth.pubkey.UserAuthPublicKey | appendSignature(session)[ssh-connection] name=publickey, key type=ecdsa-sha2-nistp521, fingerprint=SHA256:abc - verification data=00010203040506070809 | appendSignature(session)[ssh-connection] name=publickey, key type=ecdsa-sha2-nistp521, fingerprint=SHA256:abc - verification data=<redacted>
            org.apache.sshd.client.auth.pubkey.UserAuthPublicKey | appendSignature(session)[ssh-connection] name=publickey, key type=ecdsa-sha2-nistp521, fingerprint=SHA256:abc - generated signature=<redacted> 00 00 41 33 ad 3e | appendSignature(session)[ssh-connection] name=publickey, key type=ecdsa-sha2-nistp521, fingerprint=SHA256:abc - generated signature=<redacted>
            org.apache.sshd.server.kex.DHGServer | next(session)[id][K_S]:  00112233445566778899aabbccddeeff | next(session)[id][K_S]:  <redacted>
            org.apache.sshd.client.session.ClientSessionImpl | encode(session) packet #0 [chunk #1](64/1263) 14 d9 3b 27 74 32 42 66 e7 82 f8 f4 | encode(session) packet #0 [chunk #1](64/1263) <redacted>
            org.apache.sshd.client.session.ClientSessionImpl | sendKexInit(session) proposal={ALGORITHMS=curve25519-sha256} seed: 14:d9:3b:27:74:32:42:66 | sendKexInit(session) proposal={ALGORITHMS=curve25519-sha256} seed: <redacted>
            cz.auderis.audatty.ssh.ApacheMinaSshShellSessionConnector | Loaded 1 SSH private key identity/identities from Z:\\fixture_keys\\demo_operator_20250101.openssh_priv.txt | Loaded 1 SSH private key identity/identities from <redacted-path>
            """, delimiter = '|')
    void shouldRedactSensitiveLogMessageParts(String loggerName, String message, String expected) {
        // When
        String redacted = LogRedactor.redactMessage(loggerName.strip(), message.strip());

        // Then
        assertThat(redacted).isEqualTo(expected.strip());
    }

    /**
     * Coordinates the should preserve reviewable trace metadata helper behavior for the surrounding workflow.
     */
    @ParameterizedTest
    @CsvSource(textBlock = """
            org.apache.sshd.common.session.helpers.AbstractSession | encode(session) packet #4 command=SSH_MSG_CHANNEL_DATA[94] len=32, pad=8, mac=16 | encode(session) packet #4 command=SSH_MSG_CHANNEL_DATA[94] len=32, pad=8, mac=16
            cz.auderis.audatty.ssh.ApacheMinaSshShellSessionConnector | Writing 5 byte(s) to SSH shell channel | Writing 5 byte(s) to SSH shell channel
            """, delimiter = '|')
    void shouldPreserveReviewableTraceMetadata(String loggerName, String message, String expected) {
        // When
        String redacted = LogRedactor.redactMessage(loggerName.strip(), message.strip());

        // Then
        assertThat(redacted).isEqualTo(expected.strip());
    }

    /**
     * Coordinates the should redact sensitive throwable text helper behavior for the surrounding workflow.
     */
    @ParameterizedTest
    @CsvSource(textBlock = """
            java.lang.IllegalArgumentException: Not a directory: Z:\\fixture_keys\\demo_operator_20250101.openssh_priv.txt | java.lang.IllegalArgumentException: Not a directory: <redacted-path>
            java.io.IOException: password=letMeIn | java.io.IOException: password=<redacted>
            """, delimiter = '|')
    void shouldRedactSensitiveThrowableText(String throwableText, String expected) {
        // When
        String redacted = LogRedactor.redactThrowable(throwableText.strip());

        // Then
        assertThat(redacted).isEqualTo(expected.strip());
    }
}
