package cz.auderis.audatty.ssh;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class SftpFileEntryTest {
    @ParameterizedTest
    @CsvSource({
            "REGULAR, 0200, false, true",
            "REGULAR, 0004, false, false",
            "REGULAR, 0044, true, true",
            "REGULAR, 0400, true, false",
            "DIRECTORY, 0410, false, true",
            "DIRECTORY, 0050, false, false",
            "SYMLINK, 0000, true, false"
    })
    void assessesRemoteReadabilityFromKnownPermissionClasses(SftpFileEntry.Kind kind, String mode,
                                                             boolean ownerMatchesAccount, boolean denied) {
        assertThat(SftpFileEntry.modeDeniesRead(kind, Integer.parseInt(mode, 8), ownerMatchesAccount)).isEqualTo(denied);
    }
}
