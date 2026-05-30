package cz.auderis.audatty.app;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Provides sftp transfer dialog test behavior for desktop application code.
 */

class SftpTransferDialogTest {

    @ParameterizedTest
    @CsvSource(textBlock = """
            ., xyz, xyz
            /tmp, xyz, /tmp/xyz
            /tmp/, xyz, /tmp/xyz
            '', xyz, xyz
            """)
    void shouldResolveRemoteChildPath(String directory, String name, String expectedPath) {
        assertThat(SftpTransferDialog.child(directory, name)).isEqualTo(expectedPath);
    }

}
