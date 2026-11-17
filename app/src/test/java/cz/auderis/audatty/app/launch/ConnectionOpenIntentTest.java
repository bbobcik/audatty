package cz.auderis.audatty.app.launch;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class ConnectionOpenIntentTest {
    @ParameterizedTest
    @ValueSource(strings = { "server:ssh-config:ssh-config:local", "audatty://connection/v1/server:ssh-config:ssh-config:local" })
    void acceptsOnlyTheSourceQualifiedReference(String value) {
        var target = ConnectionOpenIntent.parse(value).profile();
        assertThat(target.sourceId()).isEqualTo("ssh-config");
        assertThat(target.nodeId()).isEqualTo("ssh-config:local");
    }

    @ParameterizedTest
    @ValueSource(strings = { "local", "server::local", "audatty://connection/v1/server:internal:host?command=ls",
            "audatty://other/v1/server:internal:host", "audatty://connection/v1/server:internal:%0Ahost" })
    void rejectsAmbiguousOrUnsupportedContent(String value) {
        assertThatIllegalArgumentException().isThrownBy(() -> ConnectionOpenIntent.parse(value));
    }
}
