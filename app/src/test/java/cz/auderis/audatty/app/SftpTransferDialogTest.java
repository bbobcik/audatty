package cz.auderis.audatty.app;

import cz.auderis.audatty.ssh.SftpFileEntry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.SwingUtilities;
import javax.swing.TransferHandler;
import java.awt.datatransfer.Clipboard;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.StringSelection;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Optional;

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

    @ParameterizedTest
    @CsvSource(textBlock = """
            /, /
            /tmp, /
            /tmp/, /
            /srv/app, /srv
            /srv/app/, /srv
            relative, .
            relative/nested, relative
            """)
    void shouldPreserveTheRootWhenTakingRemoteParent(String directory, String expected) {
        assertThat(SftpTransferDialog.parent(directory)).isEqualTo(expected);
    }

    @Test
    void dragOffersCopyAndRejectsClipboardTransfers() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            var entry = new SftpFileEntry("file.txt", "/srv/file.txt", false, 4, Instant.EPOCH);
            var remote = new JList<>(new SftpFileEntry[] {entry});
            remote.setSelectedIndex(0);
            var drop = new JLabel();
            new SftpDownloadDrag(remote, drop, () -> Optional.of(Path.of(".")), (file, directory) -> {
                throw new AssertionError("Clipboard transfer triggered an SFTP download");
            });
            var clipboard = new Clipboard("fixture");
            var unrelated = new StringSelection("unrelated");
            clipboard.setContents(unrelated, null);

            var source = remote.getTransferHandler();
            assertThat(source.getSourceActions(remote)).isEqualTo(TransferHandler.COPY);
            source.exportToClipboard(remote, clipboard, TransferHandler.COPY);
            assertThat(clipboard.getContents(null)).isSameAs(unrelated);
            var importRequest = new TransferHandler.TransferSupport(drop, unrelated);
            var destination = drop.getTransferHandler();
            assertThat(destination.importData(importRequest)).isFalse();
            assertThat(destination.canImport(drop, new DataFlavor[] {DataFlavor.javaFileListFlavor})).isFalse();
        });
    }

}
