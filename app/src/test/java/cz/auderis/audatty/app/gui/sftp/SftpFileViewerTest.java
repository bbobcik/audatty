package cz.auderis.audatty.app.gui.sftp;

import cz.auderis.audatty.ssh.SftpTextPreview;
import org.junit.jupiter.api.Test;

import javax.swing.SwingUtilities;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

class SftpFileViewerTest {
    @Test
    void shouldDiscardStaleReadAndKeepBackgroundResultWithOpeningWorkspace() throws Exception {
        var pending = new SftpFileViewer.Pending();
        var otherWorkspace = new SftpFileViewer.Pending();
        var finishRead = new CompletableFuture<SftpTextPreview.Result>();
        var delivered = new CompletableFuture<Void>();
        SwingUtilities.invokeAndWait(() -> {
            long obsolete = pending.begin();
            long current = pending.begin();
            assertThat(pending.accept(obsolete, SftpTextPreview.Result.available("stale"))).isFalse();
            finishRead.thenAccept(result -> SwingUtilities.invokeLater(() -> {
                pending.accept(current, result);
                delivered.complete(null);
            }));
        });

        finishRead.completeAsync(() -> SftpTextPreview.Result.available("expected"));
        delivered.get(5, TimeUnit.SECONDS);

        SwingUtilities.invokeAndWait(() -> {
            assertThat(otherWorkspace.takeIfForeground(true)).isEmpty();
            assertThat(pending.takeIfForeground(false)).isEmpty();
            assertThat(pending.takeIfForeground(true)).get().extracting(SftpTextPreview.Result::text).isEqualTo("expected");
            var viewer = SftpFileViewer.text("expected");
            assertThat(viewer.isEditable()).isFalse();
            assertThat(viewer.getText()).isEqualTo("expected");
        });
    }
}
