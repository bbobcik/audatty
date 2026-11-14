package cz.auderis.audatty.app;

import cz.auderis.audatty.ssh.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JList;
import javax.swing.JTextField;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;

import static cz.auderis.audatty.app.GuiWorkspaceFixture.*;
import static org.assertj.core.api.Assertions.assertThat;

class SftpPaneAcceptanceTest {
    @TempDir Path home;

    @Test
    void shouldSubmitOnlyFilesFromTheListedDirectories() throws Exception {
        Path first = Files.createDirectory(home.resolve("local-first"));
        Path second = Files.createDirectory(home.resolve("local-second"));
        Files.writeString(first.resolve("audit-local.txt"), "first");
        Files.writeString(second.resolve("audit-local.txt"), "second");
        var service = new RecordingSftp();
        var owner = edt(() -> new JFrame());
        try {
            edt(() -> new SftpTransferDialog(service, ignored -> { }).show(owner,
                    new SshConnectionParameters("files.example.test", 22, "operator", new SshAuthentication.Password(new char[0])),
                    Optional.empty(), Optional::empty));
            var dialog = edt(() -> (JDialog) owner.getOwnedWindows()[0]);
            var fields = edt(() -> children(dialog).filter(JTextField.class::isInstance).map(JTextField.class::cast).toList());
            var remote = fields.get(0);
            var local = fields.get(1);
            var localList = edt(() -> children(dialog).filter(JList.class::isInstance).map(JList.class::cast).toList().get(1));
            var upload = edt(() -> buttons(dialog).filter(b -> "Upload".equals(b.getText())).findFirst().orElseThrow());
            edt(() -> {
                remote.setText("/incoming");
                remote.postActionEvent();
                local.setText(first.toString());
                local.postActionEvent();
            });
            await(() -> service.requests.contains("ls /incoming"));
            edt(() -> {
                localList.setSelectedIndex(0);
                local.setText(second.toString());
                upload.doClick(0);
            });
            assertThat(service.uploaded).isEmpty();
            assertThat(edt(() -> upload.isEnabled())).isFalse();
            edt(() -> local.postActionEvent());
            await(() -> localList.getModel().getSize() == 1
                    && localList.getModel().getElementAt(0) instanceof File file && file.toPath().startsWith(second));
            edt(() -> {
                localList.setSelectedIndex(0);
                upload.doClick(0);
            });
            assertThat(service.uploaded).containsExactly(second.resolve("audit-local.txt") + " -> /incoming/audit-local.txt");
        } finally {
            edt(() -> {
                for (var window : owner.getOwnedWindows()) window.dispose();
                owner.dispose();
            });
        }
    }

    private static final class RecordingSftp implements SftpTransferService {
        final List<String> requests = new CopyOnWriteArrayList<>();
        final List<String> uploaded = new CopyOnWriteArrayList<>();

        @Override public List<SftpFileEntry> list(SshConnectionParameters p, String directory) {
            requests.add("ls " + directory);
            return List.of();
        }
        @Override public SftpTransferHandle download(SshConnectionParameters p, String remote, Path local, String name,
                                                     boolean overwrite, SftpTransferListener listener) {
            throw new AssertionError("Unexpected download");
        }
        @Override public SftpTransferHandle upload(SshConnectionParameters p, Path local, String remote, boolean overwrite,
                                                   SftpTransferListener listener) {
            uploaded.add(local + " -> " + remote);
            return new SftpTransferHandle() {
                @Override public void cancel() { }
                @Override public boolean cancelled() { return false; }
            };
        }
        @Override public boolean hasActiveOperations() { return false; }
        @Override public CompletableFuture<Void> closeAsync() { return CompletableFuture.completedFuture(null); }
    }
}
