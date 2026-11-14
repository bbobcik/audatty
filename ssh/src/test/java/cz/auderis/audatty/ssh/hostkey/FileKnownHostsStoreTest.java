package cz.auderis.audatty.ssh.hostkey;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIOException;

class FileKnownHostsStoreTest {

    @TempDir
    Path tempDir;

    @Test
    void listsPinsByAddressAndPortWithoutWriting() throws Exception {
        Path file = tempDir.resolve("known_hosts");
        var store = new FileKnownHostsStore(file);
        assertThat(store.list()).isEmpty();
        assertThat(file).doesNotExist();
        var laterPort = new HostKeyIdentity("early.test", 2200, "EdDSA", ED25519_KEY);
        var laterHost = pin("later.test", OTHER_ED25519_KEY);
        var early = pin("early.test", ED25519_KEY);
        store.store(laterPort);
        store.store(laterHost);
        store.store(early);
        var contents = Files.readString(file);
        assertThat(store.list()).containsExactly(early, laterPort, laterHost);
        assertThat(Files.readString(file)).isEqualTo(contents);
    }

    @ParameterizedTest
    @CsvSource({
            "example.test:22, example.test",
            "192.0.2.1:22, 192.0.2.1",
            "2001:db8::1:22, 2001:db8:0:0:0:0:0:1",
            "[2001:db8::1]:22, 2001:0db8::1",
            "::ffff:192.0.2.1:22, ::ffff:c000:201",
            "[fe80::1%fixture]:22, fe80:0:0:0:0:0:0:1%fixture"
    })
    void readsLegacyPinsAndKeepsThemWhenAddingAnotherPin(String legacyAddress, String host) throws Exception {
        Path file = tempDir.resolve("known_hosts");
        Files.writeString(file, "\n# comment\n" + legacyAddress + " EdDSA " + ED25519_KEY + "\n");
        FileKnownHostsStore store = new FileKnownHostsStore(file);
        HostKeyIdentity expected = pin(host, ED25519_KEY);
        assertThat(store.find(host, 22)).hasValue(expected);
        assertThat(store.find(host, 2222)).isEmpty();

        store.store(pin("2001:db8::2", OTHER_ED25519_KEY));

        assertThat(Files.readString(file)).contains("[2001:db8:");
        FileKnownHostsStore reopened = new FileKnownHostsStore(file);
        assertThat(reopened.find(host, 22)).hasValue(expected);
        assertThat(reopened.find("2001:0db8:0:0:0:0:0:2", 22)).hasValue(pin("2001:db8::2", OTHER_ED25519_KEY));
    }

    @ParameterizedTest
    @ValueSource(strings = {"bad", "example.test:not-a-port EdDSA AQ==", "example.test:22 EdDSA %",
            "example.test:22 EdDSA AQ==", "[example.test]:22 EdDSA AQ==", "example.test:0 EdDSA AQ=="})
    void rejectsMalformedSavedDataWithoutRewritingTheFile(String invalidRow) throws Exception {
        Path file = tempDir.resolve("known_hosts");
        String original = "valid.test:22 EdDSA " + ED25519_KEY + "\n" + invalidRow + "\n";
        Files.writeString(file, original);
        FileKnownHostsStore store = new FileKnownHostsStore(file);

        assertThatIOException().isThrownBy(() -> store.find("valid.test", 22));
        assertThatIOException().isThrownBy(() -> store.store(pin("unrelated.test", OTHER_ED25519_KEY)));
        assertThat(Files.readString(file)).isEqualTo(original);
    }

    @Test
    void rejectsConflictingRowsForEquivalentAddresses() throws Exception {
        Path file = tempDir.resolve("known_hosts");
        Files.writeString(file, "2001:db8::1:22 EdDSA " + ED25519_KEY + "\n"
                + "[2001:db8:0:0:0:0:0:1]:22 EdDSA " + OTHER_ED25519_KEY + "\n");
        FileKnownHostsStore store = new FileKnownHostsStore(file);

        assertThatIOException().isThrownBy(() -> store.find("unrelated.test", 22));
    }

    @Test
    void rejectsAnUnreadableStoreAndKeepsItsPathIntact() throws Exception {
        Path file = Files.createDirectory(tempDir.resolve("known_hosts"));
        FileKnownHostsStore store = new FileKnownHostsStore(file);

        assertThatIOException().isThrownBy(() -> store.find("example.test", 22));
        assertThatIOException().isThrownBy(() -> store.store(pin("example.test", ED25519_KEY)));
        assertThat(file).isDirectory();
    }

    @ParameterizedTest
    @CsvSource({"same.test, same.test, true", "first.test, second.test, false"})
    void concurrentWritersKeepOnePinPerAddress(String firstHost, String secondHost, boolean conflict) throws Exception {
        Path file = tempDir.resolve("known_hosts");
        HostKeyIdentity first = pin(firstHost, ED25519_KEY);
        HostKeyIdentity second = pin(secondHost, OTHER_ED25519_KEY);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);

        try (var executor = Executors.newFixedThreadPool(2)) {
            Future<Boolean> firstWrite = executor.submit(() -> writeAfterStart(file, first, ready, start));
            Future<Boolean> secondWrite = executor.submit(() -> writeAfterStart(file, second, ready, start));
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            boolean firstStored = firstWrite.get(5, TimeUnit.SECONDS);
            boolean secondStored = secondWrite.get(5, TimeUnit.SECONDS);
            FileKnownHostsStore store = new FileKnownHostsStore(file);

            if (conflict) {
                assertThat(firstStored).isNotEqualTo(secondStored);
                assertThat(store.find(firstHost, 22)).hasValue(firstStored ? first : second);
            } else {
                assertThat(firstStored && secondStored).isTrue();
                assertThat(store.find(firstHost, 22)).hasValue(first);
                assertThat(store.find(secondHost, 22)).hasValue(second);
            }
        }
    }

    private static boolean writeAfterStart(Path file, HostKeyIdentity identity, CountDownLatch ready, CountDownLatch start)
            throws InterruptedException {
        ready.countDown();
        if (!start.await(5, TimeUnit.SECONDS)) {
            throw new AssertionError("Concurrent write did not start");
        }
        try {
            new FileKnownHostsStore(file).store(identity);
            return true;
        } catch (IOException failure) {
            return false;
        }
    }

    static final String ED25519_KEY = "MCowBQYDK2VwAyEA11qYAYKxCrfVS/7TyWQHOg7hcvPapiMlrwIaaPcHURo=";
    static final String OTHER_ED25519_KEY = "MCowBQYDK2VwAyEAPUAXw+hDiVqStwqnTRt+vJyYLM8uxJaMwM1V8Sr0Zgw=";

    private static HostKeyIdentity pin(String host, String encodedKey) {
        return new HostKeyIdentity(host, 22, "EdDSA", encodedKey);
    }
}
