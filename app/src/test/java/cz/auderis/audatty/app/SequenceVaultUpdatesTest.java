package cz.auderis.audatty.app;

import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class SequenceVaultUpdatesTest {
    @TempDir Path home;

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void preservesThePreviousValueUntilPublicationAndLastReferenceRemoval(boolean publish) throws Exception {
        var vault = new SensitiveTextVault(home.resolve("vault"));
        vault.open("90314183".toCharArray(), true);
        try {
            vault.save("old", "first value".toCharArray());
            var refs = new HashSet<>(Set.of("old"));
            assertThat(SequenceVaultUpdates.publish(vault, "new", "second value".toCharArray(), () -> {
                assertThat(vault.contains("new")).isTrue();
                assertThat(vault.contains("old")).isTrue();
                if (publish) refs.add("new");
                return publish;
            }, refs::contains)).isEqualTo(publish);
            assertThat(vault.contains("new")).isEqualTo(publish);
            SequenceVaultUpdates.forgetUnused(vault, "old", refs::contains);
            assertThat(vault.contains("old")).isTrue();
            if (publish) refs.remove("old");
            SequenceVaultUpdates.forgetUnused(vault, "old", refs::contains);
            assertThat(vault.contains("old")).isEqualTo(!publish);
        } finally {
            vault.lock();
        }
    }

    @org.junit.jupiter.api.Test
    void retainsTheNewValueWhenAFailedPublicationCannotRuleOutAPersistedReference() throws Exception {
        var vault = new SensitiveTextVault(home.resolve("vault"));
        vault.open("90314183".toCharArray(), true);
        try {
            assertThat(SequenceVaultUpdates.publish(vault, "new", "fixture value".toCharArray(), () -> false, id -> true))
                    .isFalse();
            assertThat(vault.contains("new")).isTrue();
        } finally {
            vault.lock();
        }
    }
}
