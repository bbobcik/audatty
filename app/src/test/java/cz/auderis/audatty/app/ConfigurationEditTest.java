package cz.auderis.audatty.app;

import cz.auderis.audatty.settings.ApplicationSettings;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIOException;

class ConfigurationEditTest {
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void publishesOnlyAfterSuccessfulWrite(boolean fail) throws IOException {
        var before = ApplicationSettings.defaults();
        var after = ApplicationSettings.defaults();
        var edit = new ConfigurationEdit(before, after);
        var writes = new AtomicInteger();
        var published = new AtomicInteger();
        ConfigurationEdit.Writer writer = candidate -> {
            assertThat(candidate).isSameAs(after);
            assertThat(published).hasValue(0);
            writes.incrementAndGet();
            if (fail) {
                throw new IOException("Fixture write failed");
            }
        };

        if (fail) {
            assertThatIOException().isThrownBy(() -> edit.commit(before, writer, published::incrementAndGet));
        } else {
            assertThat(edit.commit(before, writer, published::incrementAndGet)).isTrue();
        }
        assertThat(writes).hasValue(1);
        assertThat(published).hasValue(fail ? 0 : 1);
        assertThat(edit.commit(after, writer, published::incrementAndGet)).isFalse();
        assertThat(writes).hasValue(1);
    }
}
