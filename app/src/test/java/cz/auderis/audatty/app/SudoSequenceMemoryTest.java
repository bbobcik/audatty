package cz.auderis.audatty.app;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

class SudoSequenceMemoryTest {
    @TempDir Path directory;

    @Test
    void remembersSeparateUserHostPairsAcrossRestarts() throws Exception {
        var store = new SudoSequenceMemory(directory);
        store.remember("a@b", "c", "first");
        store.remember("a", "b@c", "second");
        var restored = new SudoSequenceMemory(directory);
        assertThat(restored.find("a@b", "c")).contains("first");
        assertThat(restored.find("a", "b@c")).contains("second");
        assertThat(restored.find("other", "c")).isEmpty();
    }
}
