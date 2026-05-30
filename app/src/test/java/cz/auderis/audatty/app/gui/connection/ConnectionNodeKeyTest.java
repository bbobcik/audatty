package cz.auderis.audatty.app.gui.connection;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Verifies stable connection manager node keys.
 */
class ConnectionNodeKeyTest {

    @ParameterizedTest
    @CsvSource(textBlock = """
            application, APPLICATION, '', '', false
            group:internal:root, GROUP, internal, root, false
            server:ssh-config:prod, SERVER, ssh-config, prod, false
            session:runtime-1, SESSION, '', runtime-1, true
            """)
    void shouldParseAndFormatKeys(
            String externalForm,
            ConnectionNodeKind kind,
            String sourceId,
            String nodeId,
            boolean runtimeOnly
    ) {
        // Given / When
        ConnectionNodeKey key = ConnectionNodeKey.parse(externalForm);

        // Then
        assertThat(key.kind()).isEqualTo(kind);
        assertThat(key.sourceId()).isEqualTo(sourceId);
        assertThat(key.nodeId()).isEqualTo(nodeId);
        assertThat(key.runtimeOnly()).isEqualTo(runtimeOnly);
        assertThat(key.externalForm()).isEqualTo(externalForm);
    }

    @ParameterizedTest
    @CsvSource(textBlock = """
            group:root
            server:prod
            unknown:x:y
            """)
    void shouldRejectMalformedKeys(String externalForm) {
        assertThatThrownBy(() -> ConnectionNodeKey.parse(externalForm))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Invalid connection node key");
    }
}
