package cz.auderis.audatty.ssh;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Provides ssh authentication test behavior for SSH transport code.
 */

class SshAuthenticationTest {

    /**
     * Coordinates the should defensively copy password arrays helper behavior for the surrounding workflow.
     */
    @Test
    void shouldDefensivelyCopyPasswordArrays() {
        // Given
        char[] source = "secret".toCharArray();

        // When
        SshAuthentication.Password password = new SshAuthentication.Password(source);
        source[0] = 'X';
        char[] returned = password.password();
        returned[1] = 'Y';

        // Then
        assertThat(password.password()).containsExactly('s', 'e', 'c', 'r', 'e', 't');
    }

}
