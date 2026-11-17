package cz.auderis.audatty.app.gui.sftp;

import cz.auderis.audatty.ssh.SftpFileEntry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.SwingUtilities;
import javax.swing.TransferHandler;
import java.awt.datatransfer.Clipboard;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.StringSelection;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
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
            new SftpDownloadDrag<>(remote, drop, () -> Optional.of(Path.of(".")), unused -> {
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

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldRejectAnOldDragAfterEitherListingRefreshes(boolean refreshLocal) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            var local = new SftpPaneState<Path, String>();
            var remote = new SftpPaneState<String, String>();
            Path destination = Path.of("download");
            long firstLocal = local.invalidate();
            long firstRemote = remote.invalidate();
            local.complete(firstLocal, destination, List.of());
            remote.complete(firstRemote, "/source", List.of("file.txt"));
            var downloads = new ArrayList<SftpTransferDialog.TransferRequest>();
            var drag = new SftpDownloadDrag<>(new JList<>(), new JLabel(), () ->
                    local.current().flatMap(directory -> remote.current().map(source ->
                            new SftpTransferDialog.TransferRequest(directory.path(), "file.txt", "/source/file.txt",
                                    false, directory.generation(), source.generation()))), downloads::add);
            var reviewedDrag = drag.beginDrag();
            if (refreshLocal) local.complete(local.invalidate(), destination, List.of());
            else remote.complete(remote.invalidate(), "/source", List.of("file.txt"));

            assertThat(drag.drop(reviewedDrag)).isFalse();
            assertThat(downloads).isEmpty();
            var freshDrag = drag.beginDrag();
            assertThat(drag.drop(reviewedDrag)).isFalse();
            assertThat(drag.drop(freshDrag)).isTrue();
            assertThat(drag.drop(freshDrag)).isFalse();
            assertThat(downloads).singleElement().satisfies(request -> {
                assertThat(request.localFile()).isEqualTo(destination.resolve("file.txt"));
                assertThat(request.remoteFile()).isEqualTo("/source/file.txt");
                assertThat(request.overwrite()).isFalse();
            });
        });
    }

    @Test
    void shouldIgnoreAnOlderListingThatCompletesAfterTheNewListing() {
        var state = new SftpPaneState<String, String>();
        long obsolete = state.invalidate();
        long current = state.invalidate();
        assertThat(state.complete(current, "/current", List.of("current.txt"))).isTrue();
        assertThat(state.complete(obsolete, "/old", List.of("old.txt"))).isFalse();
        assertThat(state.current()).contains(new SftpPaneState.Listing<>(current, "/current", List.of("current.txt")));
    }

}
