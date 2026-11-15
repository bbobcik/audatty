package cz.auderis.audatty.app;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SensitiveTextVaultTest {
    @TempDir Path home;

    @ParameterizedTest
    @CsvSource({"0,false", "02,true", "12345678901234567890123456789012,true",
            "123456789012345678901234567890123,false", "0a,false"})
    void acceptsOnlyTwoToThirtyTwoDigits(String pin, boolean valid) {
        assertThat(SensitiveTextVault.validPin(pin.toCharArray())).isEqualTo(valid);
    }

    @Test
    void reopensEncryptedValuesRejectsAnIncorrectPinAndPersistsDeletion() throws Exception {
        var file = home.resolve("test.vault");
        var first = new SensitiveTextVault(file);
        char[] pin = "85176926".toCharArray();
        char[] secret = "sensitive fixturě".toCharArray();
        first.open(pin, true);
        first.save("fixture", secret);
        var encrypted = new String(Files.readAllBytes(file), StandardCharsets.ISO_8859_1);
        assertThat(encrypted).doesNotContain("fixture", new String("sensitive fixturě".getBytes(StandardCharsets.UTF_16BE),
                StandardCharsets.ISO_8859_1));
        first.lock();
        assertThat(first.recall("fixture")).isEmpty();

        var reopened = new SensitiveTextVault(file);
        assertThatThrownBy(() -> reopened.open("13570924".toCharArray(), false))
                .isInstanceOf(IOException.class).hasMessageContaining("PIN");
        assertThat(reopened.isUnlocked()).isFalse();
        reopened.open(pin, false);
        var recalled = reopened.recall("fixture").orElseThrow();
        assertThat(recalled).isEqualTo(secret);
        Arrays.fill(recalled, '\0');
        reopened.forget("fixture");
        reopened.lock();
        first.open(pin, false);
        assertThat(first.recall("fixture")).isEmpty();
        first.lock();
        Arrays.fill(secret, '\0');
        Arrays.fill(pin, '\0');
    }

    @Test
    void rejectsAStaleWriteAndAnAuthenticatedDataChange() throws Exception {
        var file = home.resolve("test.vault");
        var first = new SensitiveTextVault(file);
        var second = new SensitiveTextVault(file);
        char[] pin = "85176926".toCharArray();
        first.open(pin, true);
        second.open(pin, false);
        first.save("first", new char[]{'a'});
        assertThatThrownBy(() -> second.save("second", new char[]{'b'}))
                .isInstanceOf(IOException.class).hasMessageContaining("changed");
        first.lock();
        second.lock();
        byte[] bytes = Files.readAllBytes(file);
        bytes[bytes.length - 1] ^= 1;
        Files.write(file, bytes);
        assertThatThrownBy(() -> second.open(pin, false))
                .isInstanceOf(IOException.class).hasMessageContaining("damaged");
        assertThat(second.isUnlocked()).isFalse();
        Arrays.fill(pin, '\0');
    }
}
