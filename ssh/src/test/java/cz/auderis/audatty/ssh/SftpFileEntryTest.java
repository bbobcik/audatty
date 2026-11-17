
package cz.auderis.audatty.ssh;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class SftpFileEntryTest {
    @ParameterizedTest
    @CsvSource({
            "REGULAR, 0200, amy, amy, true",
            "REGULAR, 0044, amy, amy, true",
            "REGULAR, 0400, amy, amy, false",
            "REGULAR, 0600, amy, bob, true",
            "REGULAR, 0640, amy, bob, false",
            "REGULAR, 0604, amy, bob, false",
            "REGULAR, 0000, , bob, false",
            "REGULAR, 0000, OWNER@, bob, false",
            "REGULAR, 0000, amy, root, false",
            "DIRECTORY, 0741, amy, bob, true",
            "DIRECTORY, 0750, amy, bob, false",
            "SYMLINK, 0000, amy, amy, false"
    })
    void assessesReadabilityForTheConnectedAccount(SftpFileEntry.Kind kind, String mode,
                                                   String owner, String account, boolean denied) {
        assertThat(SftpFileEntry.modeDeniesReadForAccount(kind, Integer.parseInt(mode, 8), owner, account))
                .isEqualTo(denied);
    }
}
