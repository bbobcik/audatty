package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.sftp.SftpAppearances;
import cz.auderis.audatty.app.session.ExecutionContext;
import cz.auderis.audatty.app.gui.sftp.SftpSessionTarget;
import cz.auderis.audatty.app.gui.sftp.SftpTransferDialog;
import cz.auderis.audatty.ssh.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.swing.JDialog;
import javax.swing.JComboBox;
import javax.swing.JFrame;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.JViewport;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static cz.auderis.audatty.app.GuiWorkspaceFixture.*;
import static org.assertj.core.api.Assertions.assertThat;

class SftpPaneAcceptanceTest {
    @TempDir Path home;

    @Test
    void sortsTypedMetadataAndCopiesTheVisibleSelection() throws InterruptedException {
        var owner = edt(() -> { return new JFrame(); });
        var service = new RecordingSftp() {
            @Override public SftpCopyPlan prepareCopy(SftpLocation from, List<SftpFileEntry> selected, SftpLocation to) {
                var file = selected.getFirst();
                var item = new SftpCopyPlan.Item(1, file.name(), file.path(),
                        Path.of(to.path()).resolve(file.name()).toString(), file.kind(), null, null,
                        SftpCopyPlan.Disposition.CONFLICT, null);
                return new SftpCopyPlan(from, to, List.of(item), SftpCopyPlan.AccessPolicy.ACL, null, null);
            }

            @Override public List<SftpFileEntry> list(SshConnectionParameters parameters, String directory) {
                return List.of(new SftpFileEntry("large", "/large", false, 10, Instant.EPOCH),
                        new SftpFileEntry("small", "/small", false, 2, Instant.EPOCH));
            }
        };
        try {
            edt(() -> new SftpTransferDialog(service, ignored -> { }, SftpAppearances.profile(null, null, ExecutionContext.Environment.UNSPECIFIED)).show(owner,
                    new SshConnectionParameters("files.example.test", 22, "operator", new SshAuthentication.Password(new char[0])),
                    Optional.empty(), Optional::empty, null, List::of));
            var dialog = edt(() -> (JDialog) owner.getOwnedWindows()[0]);
            var files = edt(() -> children(dialog).filter(JTable.class::isInstance).map(JTable.class::cast).toList());
            assertThat(files).hasSize(2);
            var remote = files.getFirst();
            await(() -> remote.getRowCount() == 2);
            edt(() -> {
                remote.getRowSorter().toggleSortOrder(2);
                assertThat(remote.getValueAt(0, 1)).isEqualTo("small");
                assertThat(remote.getValueAt(1, 1)).isEqualTo("large");
            });
            var copy = edt(() -> buttons(dialog).filter(b -> "Copy →".equals(b.getText())).findFirst().orElseThrow());
            edt(() -> remote.setRowSelectionInterval(0, 0));
            await(copy::isEnabled);
            edt(() -> copy.doClick(0));
            await(() -> reviewOf(dialog).isPresent());
            var review = edt(() -> reviewOf(dialog).orElseThrow());
            edt(() -> {
                assertThat(children(review).filter(javax.swing.JLabel.class::isInstance)
                        .map(javax.swing.JLabel.class::cast).map(javax.swing.JLabel::getText).toList())
                        .anyMatch(text -> text != null && text.contains("operator@files.example.test"))
                        .anyMatch(text -> text != null && text.startsWith("To") && text.contains("Local"));
                var filesToCopy = children(review).filter(JTable.class::isInstance).map(JTable.class::cast).findFirst().orElseThrow();
                assertThat(filesToCopy.getValueAt(0, 0)).isEqualTo("small");
                assertThat(filesToCopy.getValueAt(0, 1)).isEqualTo(SftpCopyJob.Decision.SKIP);
                review.dispose();
            });
        } finally {
            edt(owner::dispose);
        }
    }

    @Test
    void showsEveryPaneControlAtTheDefaultSize() {
        var owner = edt(() -> { return new JFrame(); });
        try {
            edt(() -> new SftpTransferDialog(new RecordingSftp(), ignored -> { }, SftpAppearances.profile(null, null, ExecutionContext.Environment.UNSPECIFIED)).show(owner,
                    new SshConnectionParameters("files.example.test", 22, "operator", new SshAuthentication.Password(new char[0])),
                    Optional.empty(), Optional::empty, null, List::of));
            edt(() -> {
                var content = ((JDialog) owner.getOwnedWindows()[0]).getContentPane();
                assertThat(buttons(content).filter(java.awt.Component::isShowing)).isNotEmpty().allSatisfy(button -> {
                    var bounds = javax.swing.SwingUtilities.convertRectangle(button.getParent(), button.getBounds(), content);
                    assertThat(bounds.x + bounds.width).as(button.getText() + button.getToolTipText()).isLessThanOrEqualTo(content.getWidth());
                });
            });
        } finally {
            edt(owner::dispose);
        }
    }

    @Test
    void keepsTheLatestListingWhenEndpointsSwitch() throws Exception {
        var owner = edt(() -> { return new JFrame(); });
        var started = new CountDownLatch(1);
        var releaseOld = new CountDownLatch(1);
        var first = session("first", 1);
        var second = session("second", 2);
        var third = session("third", 3);
        var service = new RecordingSftp() {
            @Override public List<SftpFileEntry> list(SshConnectionParameters parameters, String directory) {
                if (parameters.host().equals("second")) {
                    started.countDown();
                    release(releaseOld);
                }
                return List.of(new SftpFileEntry(parameters.host(), "/" + parameters.host(), false, 1, Instant.EPOCH));
            }
        };
        try {
            edt(() -> new SftpTransferDialog(service, ignored -> { }, SftpAppearances.profile(null, null, ExecutionContext.Environment.UNSPECIFIED)).show(owner,
                    first.resolve().apply(owner).orElseThrow().parameters(), Optional.empty(), Optional::empty,
                    first, () -> List.of(first, second, third)));
            var dialog = edt(() -> (JDialog) owner.getOwnedWindows()[0]);
            var picker = edt(() -> children(dialog).filter(JComboBox.class::isInstance).map(JComboBox.class::cast)
                    .filter(box -> "Right endpoint".equals(box.getAccessibleContext().getAccessibleName()))
                    .findFirst().orElseThrow());
            var right = edt(() -> children(dialog).filter(JTable.class::isInstance).map(JTable.class::cast).toList().getLast());
            var rightPane = edt(() -> children(dialog).filter(javax.swing.JPanel.class::isInstance)
                    .map(javax.swing.JPanel.class::cast).filter(panel -> "Right SFTP pane"
                            .equals(panel.getAccessibleContext().getAccessibleName())).findFirst().orElseThrow());
            edt(() -> {
                assertThat(picker.getItemCount()).isEqualTo(3);
                assertThat(picker.getItemAt(1).toString()).contains("profile #2");
                picker.setSelectedIndex(1);
                var border = (javax.swing.border.LineBorder) rightPane.getBorder();
                assertThat(border.getLineColor()).isEqualTo(java.awt.Color.decode("#225588"));
                assertThat(border.getThickness()).isEqualTo(2);
                assertThat(second.appearance().icon()).isNotNull();
            });
            assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();
            edt(() -> picker.setSelectedIndex(2));
            await(() -> right.getRowCount() == 1 && right.getValueAt(0, 1).equals("third"));
            releaseOld.countDown();
            edt(() -> assertThat(right.getValueAt(0, 1)).isEqualTo("third"));
        } finally {
            releaseOld.countDown();
            edt(owner::dispose);
        }
    }

    private static SftpSessionTarget session(String host, int ordinal) {
        return new SftpSessionTarget(host, "profile #" + ordinal + " · operator@" + host,
                () -> true, ignored -> Optional.of(new SftpEndpoint.Remote(
                        new SshConnectionParameters(host, 22, "operator", new SshAuthentication.Password(new char[0])))),
                ignored -> Optional.empty(), ignored -> {},
                SftpAppearances.profile(ordinal == 2 ? "#225588" : null, 5, ExecutionContext.Environment.TEST), null, () -> ignored -> {});
    }

    @Test
    void changesFileListHeightWhenTheWindowResizes() {
        var owner = edt(() -> { return new JFrame(); });
        try {
            edt(() -> new SftpTransferDialog(new RecordingSftp(), ignored -> { }, SftpAppearances.profile(null, null, ExecutionContext.Environment.UNSPECIFIED)).show(owner,
                    new SshConnectionParameters("files.example.test", 22, "operator", new SshAuthentication.Password(new char[0])),
                    Optional.empty(), Optional::empty, null, List::of));
            var dialog = edt(() -> (JDialog) owner.getOwnedWindows()[0]);
            edt(() -> {
                var viewports = children(dialog).filter(JViewport.class::isInstance).map(JViewport.class::cast)
                        .filter(viewport -> viewport.getView() instanceof JTable).toList();
                assertThat(viewports).hasSize(2);
                var tall = viewports.stream().map(JViewport::getExtentSize).mapToInt(size -> size.height).toArray();
                dialog.setSize(dialog.getWidth(), dialog.getHeight() - 160);
                dialog.validate();
                for (int index = 0; index < tall.length; index++) {
                    assertThat(tall[index] - viewports.get(index).getExtentSize().height).isEqualTo(160);
                }
                dialog.setSize(dialog.getMinimumSize());
                dialog.validate();
                assertThat(viewports).allMatch(viewport -> viewport.getExtentSize().height > 0);
                for (var button : buttons(dialog).filter(button -> button.isShowing() && button.getText() != null && !button.getText().isBlank()).toList()) {
                    var bounds = javax.swing.SwingUtilities.convertRectangle(button.getParent(), button.getBounds(), dialog.getRootPane());
                    assertThat(dialog.getRootPane().getVisibleRect().contains(bounds))
                            .as("%s at %s within %s", button.getText(), bounds, dialog.getRootPane().getVisibleRect()).isTrue();
                }
            });
        } finally {
            edt(owner::dispose);
        }
    }

    @Test
    void shouldSubmitOnlyFilesFromTheListedDirectories() throws Exception {
        Path first = Files.createDirectory(home.resolve("local-first"));
        Path second = Files.createDirectory(home.resolve("local-second"));
        Files.writeString(first.resolve("audit-local.txt"), "first");
        Files.writeString(second.resolve("audit-local.txt"), "second");
        var service = new RecordingSftp();
        var owner = edt(() -> new JFrame());
        try {
            edt(() -> new SftpTransferDialog(service, ignored -> { }, SftpAppearances.profile(null, null, ExecutionContext.Environment.UNSPECIFIED)).show(owner,
                    new SshConnectionParameters("files.example.test", 22, "operator", new SshAuthentication.Password(new char[0])),
                    Optional.empty(), Optional::empty, null, List::of));
            var dialog = edt(() -> (JDialog) owner.getOwnedWindows()[0]);
            var fields = edt(() -> children(dialog).filter(JTextField.class::isInstance).map(JTextField.class::cast)
                    .filter(field -> field.getAccessibleContext().getAccessibleName().endsWith(" directory")).toList());
            var remote = fields.get(0);
            var local = fields.get(1);
            var localList = edt(() -> children(dialog).filter(JTable.class::isInstance).map(JTable.class::cast).toList().get(1));
            var upload = edt(() -> buttons(dialog).filter(b -> "← Copy".equals(b.getText())).findFirst().orElseThrow());
            edt(() -> {
                remote.setText("/incoming");
                remote.postActionEvent();
                local.setText(first.toString());
                local.postActionEvent();
            });
            await(() -> service.requests.contains("ls /incoming") && localList.getRowCount() == 1);
            edt(() -> {
                localList.setRowSelectionInterval(0, 0);
                local.setText(second.toString());
                upload.doClick(0);
            });
            assertThat(service.uploaded).isEmpty();
            assertThat(edt(() -> upload.isEnabled())).isFalse();
            edt(() -> local.postActionEvent());
            await(() -> localList.getRowCount() == 1);
            edt(() -> {
                localList.setRowSelectionInterval(0, 0);
                upload.doClick(0);
            });
            await(() -> reviewOf(dialog).isPresent());
            var review = edt(() -> reviewOf(dialog).orElseThrow());
            edt(() -> buttons(review).filter(b -> "Queue Copy".equals(b.getText())).findFirst().orElseThrow().doClick(0));
            await(() -> !service.uploaded.isEmpty());
            assertThat(service.uploaded).containsExactly(second.resolve("audit-local.txt") + " -> /incoming/audit-local.txt");
        } finally {
            edt(() -> {
                for (var window : owner.getOwnedWindows()) window.dispose();
                owner.dispose();
            });
        }
    }

    @Test
    void shouldKeepObsoleteResultsOutOfTheVisibleRemotePane() throws Exception {
        var oldStarted = new CountDownLatch(1);
        var allowOld = new CountDownLatch(1);
        var newStarted = new CountDownLatch(1);
        var allowNew = new CountDownLatch(1);
        var fresh = new SftpFileEntry("new.txt", "/new/new.txt", false, 4, Instant.EPOCH);
        var service = new RecordingSftp() {
            @Override public List<SftpFileEntry> list(SshConnectionParameters parameters, String directory) {
                return switch (directory) {
                    case "/old" -> {
                        oldStarted.countDown();
                        release(allowOld);
                        yield List.of(new SftpFileEntry("old.txt", "/old/old.txt", false, 4, Instant.EPOCH));
                    }
                    case "/new" -> {
                        newStarted.countDown();
                        release(allowNew);
                        yield List.of(fresh);
                    }
                    default -> List.of();
                };
            }
        };
        var owner = edt(() -> new JFrame());
        try {
            edt(() -> new SftpTransferDialog(service, ignored -> { }, SftpAppearances.profile(null, null, ExecutionContext.Environment.UNSPECIFIED)).show(owner,
                    new SshConnectionParameters("files.example.test", 22, "operator", new SshAuthentication.Password(new char[0])),
                    Optional.empty(), Optional::empty, null, List::of));
            var dialog = edt(() -> (JDialog) owner.getOwnedWindows()[0]);
            var remote = edt(() -> children(dialog).filter(JTextField.class::isInstance).map(JTextField.class::cast)
                    .filter(field -> field.getAccessibleContext().getAccessibleName().endsWith(" directory"))
                    .findFirst().orElseThrow());
            var files = edt(() -> children(dialog).filter(JTable.class::isInstance).map(JTable.class::cast)
                    .findFirst().orElseThrow());
            var download = edt(() -> buttons(dialog).filter(b -> "Copy →".equals(b.getText())).findFirst().orElseThrow());
            edt(() -> navigate(remote, "/old"));
            assertThat(oldStarted.await(5, TimeUnit.SECONDS)).isTrue();
            edt(() -> navigate(remote, "/new"));
            allowOld.countDown();
            assertThat(newStarted.await(5, TimeUnit.SECONDS)).isTrue();
            assertThat(edt(() -> files.getRowCount())).isZero();
            assertThat(edt(download::isEnabled)).isFalse();
            allowNew.countDown();
            await(() -> files.getRowCount() == 1);
            assertThat(edt(() -> files.getValueAt(0, 1))).isEqualTo(fresh.name());
            assertThat(service.uploaded).isEmpty();
        } finally {
            allowOld.countDown();
            allowNew.countDown();
            edt(() -> {
                for (var window : owner.getOwnedWindows()) window.dispose();
                owner.dispose();
            });
        }
    }

    private static Optional<JDialog> reviewOf(JDialog dialog) {
        return java.util.Arrays.stream(dialog.getOwnedWindows()).filter(JDialog.class::isInstance)
                .map(JDialog.class::cast).filter(window -> window.isVisible() && "Review SFTP Copy".equals(window.getTitle()))
                .findFirst();
    }

    private static void navigate(JTextField field, String directory) {
        field.setText(directory);
        field.postActionEvent();
    }

    private static void release(CountDownLatch latch) {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (System.nanoTime() < deadline) {
            try {
                if (latch.await(deadline - System.nanoTime(), TimeUnit.NANOSECONDS)) return;
            } catch (InterruptedException ignored) {
                // Model an old directory request that still returns after cancellation.
            }
        }
        throw new AssertionError("Directory request did not receive a result");
    }

    static class RecordingSftp implements SftpTransferService {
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
        @Override public SftpCopyPlan prepareCopy(SftpLocation from, List<SftpFileEntry> selected, SftpLocation to) {
            var items = selected.stream().map(file -> new SftpCopyPlan.Item(1, file.name(), file.path(),
                    ".".equals(to.path()) ? file.name() : to.path() + (to.path().endsWith("/") ? "" : "/") + file.name(), file.kind(), null, null,
                    SftpCopyPlan.Disposition.CREATE, null)).toList();
            return new SftpCopyPlan(from, to, items, SftpCopyPlan.AccessPolicy.POSIX, null, null);
        }
        @Override public SftpCopyJob startCopy(SftpCopyPlan plan, java.util.Map<Integer, SftpCopyJob.Approval> approvals,
                                               java.util.function.BooleanSupplier current,
                                               java.util.function.Consumer<SftpCopyJob.Progress> progress) {
            plan.items().forEach(item -> uploaded.add(item.source() + " -> " + item.destination()));
            return new SftpCopyJob(new SftpTransferHandle() {
                @Override public void cancel() {}
                @Override public boolean cancelled() { return false; }
            }, CompletableFuture.completedFuture(new SftpCopyJob.Result(plan.items().stream()
                    .map(item -> new SftpCopyJob.ItemResult(item.id(), SftpCopyJob.Status.COPIED, null)).toList())));
        }
        @Override public boolean hasActiveOperations() { return false; }
        @Override public CompletableFuture<Void> closeAsync() { return CompletableFuture.completedFuture(null); }
    }
}
