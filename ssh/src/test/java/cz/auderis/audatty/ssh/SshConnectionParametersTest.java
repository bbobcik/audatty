package cz.auderis.audatty.ssh;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Provides ssh connection parameters test behavior for SSH transport code.
 */

class SshConnectionParametersTest {

    @ParameterizedTest
    @CsvSource(textBlock = """
            '', 22, user
            host, 0, user
            host, 65536, user
            host, 22, ''
            """)
    void shouldRejectInvalidConnectionParameters(String host, int port, String username) {
        assertThatThrownBy(() -> new SshConnectionParameters(host, port, username, new SshAuthentication.Password(new char[0])))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
