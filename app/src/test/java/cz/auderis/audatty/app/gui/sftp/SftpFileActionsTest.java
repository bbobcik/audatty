package cz.auderis.audatty.app.gui.sftp;

import cz.auderis.audatty.ssh.SftpFileOperation;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class SftpFileActionsTest {
    @ParameterizedTest
    @CsvSource({"false,0,CREATE_DIRECTORY,false", "true,0,CREATE_DIRECTORY,true", "true,1,RENAME,true",
            "true,2,RENAME,false", "true,2,MOVE,true", "true,0,DELETE,false"})
    void shouldApplyReviewedActionsThroughRemotePane(boolean remote, int count, SftpFileOperation.Kind kind, boolean expected) {
        assertThat(SftpFileActions.available(remote, count, kind)).isEqualTo(expected);
    }
}
