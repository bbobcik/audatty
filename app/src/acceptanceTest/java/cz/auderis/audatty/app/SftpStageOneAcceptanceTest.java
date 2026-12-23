package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.session.ActiveSessionNode;
import cz.auderis.audatty.ssh.*;
import cz.auderis.audatty.ssh.hostkey.HostKeyIdentity;
import cz.auderis.audatty.ssh.hostkey.HostKeyVerificationResult;
import cz.auderis.audatty.ssh.hostkey.HostKeyVerificationStatus;
import cz.auderis.audatty.terminal.core.TerminalSize;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.swing.*;
import java.awt.Component;
import java.awt.KeyboardFocusManager;
import java.awt.Robot;
import java.awt.Toolkit;
import java.awt.Window;
import java.awt.datatransfer.StringSelection;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPairGenerator;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import static cz.auderis.audatty.app.GuiWorkspaceFixture.*;
import static org.assertj.core.api.Assertions.assertThat;

class SftpStageOneAcceptanceTest {
    @TempDir Path home;

    @Test
    void shouldKeepCopyAndFocusWhileSwitchingSftpPresentation() throws Exception {
        assumeWindowManager();
        var writes = new CopyOnWriteArrayList<byte[]>();
        var transfers = new Transfers();
        var local = Files.createDirectory(home.resolve("downloads"));
        try (var app = fixture(writes, transfers)) {
            var session = open(app, "gateway");
            edt(() -> menuItem(app.frame, "Open SFTP…").doClick(0));
            await(() -> dialog("SFTP Transfer") != null);
            var sftp = edt(() -> dialog("SFTP Transfer"));
            var table = edt(() -> component(sftp, JTable.class, "Left files"));
            var localPath = edt(() -> component(sftp, JTextField.class, "Right directory"));
            edt(() -> {
                localPath.setText(local.toString());
                localPath.postActionEvent();
            });
            await(() -> table.getRowCount() == 1 && button(sftp, "Copy →") != null);
            edt(() -> table.setRowSelectionInterval(0, 0));
            await(() -> button(sftp, "Copy →").isEnabled());
            SwingUtilities.invokeLater(() -> button(sftp, "Copy →").doClick(0));
            await(() -> dialog("Review SFTP Copy") != null);
            SwingUtilities.invokeLater(() -> button(dialog("Review SFTP Copy"), "Queue Copy").doClick(0));
            await(() -> transfers.started.size() == 1);

            edt(() -> shortcut(app.frame));
            await(() -> session.view().sftpOverlayMounted() && SwingUtilities.isDescendingFrom(table, session.view()));
            edt(() -> {
                assertThat(table.getSelectedRow()).isEqualTo(0);
                assertThat(localPath.getText()).isEqualTo(local.toString());
                assertThat(session.terminalPanel().isFocusable()).isFalse();
                assertThat(buttons(session.view()).filter(control -> control.getAccessibleContext().getAccessibleName() != null
                        && control.getAccessibleContext().getAccessibleName().startsWith("SFTP over the terminal")).toList())
                        .singleElement().satisfies(control -> assertThat(control.isSelected()).isTrue());
                app.frame.toFront();
                localPath.requestFocusInWindow();
                localPath.setCaretPosition(localPath.getText().length());
            });
            await(() -> KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner() == localPath);
            var robot = new Robot();
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection("sftp-clipboard-fixture"), null);
            robot.keyPress(KeyEvent.VK_CONTROL);
            robot.keyPress(KeyEvent.VK_V);
            robot.keyRelease(KeyEvent.VK_V);
            robot.keyRelease(KeyEvent.VK_CONTROL);
            robot.waitForIdle();
            await(() -> localPath.getText().endsWith("sftp-clipboard-fixture"));
            assertThat(writes).isEmpty();

            edt(() -> app.factory.detachSession(session, null, true));
            await(() -> SwingUtilities.getWindowAncestor(table) == app.factory.windowFor(session));
            edt(() -> {
                var detached = (JFrame) app.factory.windowFor(session);
                var paste = menuItem(detached, "Paste");
                var sessionMenu = (JMenu) ((JPopupMenu) paste.getParent()).getInvoker();
                for (var listener : sessionMenu.getMenuListeners()) listener.menuSelected(new javax.swing.event.MenuEvent(sessionMenu));
                assertThat(paste.isEnabled()).isFalse();
                paste.getAction().actionPerformed(new ActionEvent(paste, 0, "paste"));
            });
            edt(() -> app.factory.reattachSession(session, false));
            await(() -> SwingUtilities.getWindowAncestor(table) == app.frame);
            edt(() -> menuItem(app.frame, "Terminal Full Screen").doClick(0));
            await(() -> !session.view().sftpOverlayMounted()
                    && SwingUtilities.getWindowAncestor(session.terminalPanel()) != app.frame);
            await(() -> dialog("SFTP Transfer") != null && SwingUtilities.getWindowAncestor(table) == dialog("SFTP Transfer"));
            edt(() -> menuItem(app.frame, "Terminal Full Screen").doClick(0));
            await(() -> SwingUtilities.getWindowAncestor(session.terminalPanel()) == app.frame);
            assertThat(transfers.started).singleElement().satisfies(plan -> {
                assertThat(plan.destinationDirectory().path()).isEqualTo(local.toString());
                assertThat(plan.items().getFirst().source()).isEqualTo("/fixture.txt");
            });
            long untilNoticeThreshold = TimeUnit.MILLISECONDS.toNanos(10_200) - (System.nanoTime() - transfers.startedAt.get());
            if (untilNoticeThreshold > 0) TimeUnit.NANOSECONDS.sleep(untilNoticeThreshold);
            transfers.copyResult.complete(new SftpCopyJob.Result(List.of(new SftpCopyJob.ItemResult(1, SftpCopyJob.Status.COPIED, null))));
            await(() -> {
                var completion = button(dialog("SFTP Transfer"), "File transfer completed · 1 complete");
                return completion != null && completion.isShowing();
            });
            edt(() -> button(dialog("SFTP Transfer"), "File transfer completed · 1 complete").doClick(0));
            assertThat(transfers.started).hasSize(1);
            assertThat(writes).isEmpty();
        } finally {
            transfers.copyResult.complete(new SftpCopyJob.Result(List.of()));
        }
    }

    @Test
    void shouldApplyReviewedCommandsAndViewInOwningWorkspace() throws Exception {
        var transfers = new Transfers();
        try (var app = fixture(new CopyOnWriteArrayList<>(), transfers)) {
            open(app, "gateway");
            edt(() -> shortcut(app.frame));
            await(() -> dialog("SFTP Transfer") != null);
            var sftp = edt(() -> dialog("SFTP Transfer"));
            var table = edt(() -> component(sftp, JTable.class, "Left files"));
            await(() -> table.getRowCount() == 1);
            edt(() -> {
                table.setRowSelectionInterval(0, 0);
                sftp.toFront();
                table.requestFocusInWindow();
                table.getActionMap().get("view-remote-file").actionPerformed(new ActionEvent(table, 0, "view"));
            });
            await(() -> dialog("View Remote File") != null);
            edt(() -> {
                var viewer = dialog("View Remote File");
                var content = component(viewer, JTextArea.class, "Read-only remote file");
                assertThat(content.getText()).isEqualTo("<html>plain fixture");
                assertThat(content.isEditable()).isFalse();
                button(viewer, "Close").doClick(0);
            });
            var actions = edt(() -> button(sftp, "Actions"));
            edt(() -> actions.doClick(0));
            SwingUtilities.invokeLater(() -> {
                var popup = (JPopupMenu) MenuSelectionManager.defaultManager().getSelectedPath()[0];
                button(popup, "New folder…").doClick(0);
            });
            await(() -> dialog("New folder") != null);
            edt(() -> {
                var input = dialog("New folder");
                children(input).filter(JTextField.class::isInstance).map(JTextField.class::cast).findFirst().orElseThrow().setText("reviewed");
                button(input, "OK").doClick(0);
            });
            await(() -> dialog("Review SFTP New folder") != null);
            assertThat(transfers.applied).isEmpty();
            edt(() -> button(dialog("Review SFTP New folder"), "New folder").doClick(0));
            await(() -> transfers.applied.size() == 1);
            assertThat(transfers.applied.getFirst().items().getFirst().destination()).isEqualTo("/reviewed");
        }
    }

    private GuiWorkspaceFixture fixture(List<byte[]> writes, Transfers transfers) throws Exception {
        var publicKey = KeyPairGenerator.getInstance("Ed25519").generateKeyPair().getPublic();
        return new GuiWorkspaceFixture(home, (parameters, size, events) -> new SshShellSession() {
            @Override public SshConnectionState state() { return SshConnectionState.CONNECTED; }
            @Override public void write(byte[] bytes) { writes.add(bytes.clone()); }
            @Override public void resize(TerminalSize size) {}
            @Override public void close() {}
            @Override public Optional<SshConnectionBinding> connectionBinding() {
                var key = HostKeyIdentity.fromPublicKey(parameters.host(), parameters.port(), publicKey);
                return Optional.of(new SshConnectionBinding(UUID.randomUUID(), SshConnectionPurpose.SHELL, parameters.host(),
                        parameters.port(), parameters.username(), InetSocketAddress.createUnresolved(parameters.host(), parameters.port()),
                        HostKeyVerificationResult.accepted(key, HostKeyVerificationStatus.KNOWN_MATCH)));
            }
        }, null, null, transfers);
    }

    private static ActiveSessionNode open(GuiWorkspaceFixture app, String profile) throws InterruptedException {
        app.useFixturePublicKey(profile);
        app.open(profile);
        await(() -> app.sessions().anyMatch(session -> session.status().connectionState() == SshConnectionState.CONNECTED));
        return edt(() -> app.sessions().findFirst().orElseThrow());
    }

    private static void shortcut(RootPaneContainer owner) {
        var action = owner.getRootPane().getActionMap().get("session.sftp");
        action.actionPerformed(new ActionEvent(owner, 0, "SFTP"));
    }

    private static JDialog dialog(String title) {
        return Arrays.stream(Window.getWindows()).filter(JDialog.class::isInstance).map(JDialog.class::cast)
                .filter(dialog -> dialog.isShowing() && title.equals(dialog.getTitle())).findFirst().orElse(null);
    }

    private static AbstractButton button(Component root, String text) {
        return buttons(root).filter(button -> text.equals(button.getText())).findFirst().orElse(null);
    }

    private static <T extends JComponent> T component(Component root, Class<T> type, String name) {
        return children(root).filter(type::isInstance).map(type::cast)
                .filter(component -> name.equals(component.getAccessibleContext().getAccessibleName())).findFirst().orElseThrow();
    }

    private static final class Transfers extends SftpPaneAcceptanceTest.RecordingSftp {
        final List<SftpCopyPlan> started = new CopyOnWriteArrayList<>();
        final AtomicLong startedAt = new AtomicLong();
        final List<SftpFileOperation.Plan> applied = new CopyOnWriteArrayList<>();
        final CompletableFuture<SftpCopyJob.Result> copyResult = new CompletableFuture<>();

        @Override public DirectoryListing listDirectory(SftpLocation location) throws java.io.IOException {
            if (location.endpoint() instanceof SftpEndpoint.Local) return super.listDirectory(location);
            var root = new SftpLocation(location.endpoint(), "/");
            var file = new SftpFileEntry("fixture.txt", "/fixture.txt", false, 20, Instant.EPOCH);
            return new DirectoryListing(root, List.of(file), Optional.empty());
        }

        @Override public SftpCopyJob startCopy(SftpCopyPlan plan, Map<Integer, SftpCopyJob.Approval> approvals,
                                              BooleanSupplier current, Consumer<SftpCopyJob.Progress> progress) {
            startedAt.set(System.nanoTime());
            started.add(plan);
            return new SftpCopyJob(new SftpTransferHandle() {
                @Override public void cancel() { copyResult.complete(new SftpCopyJob.Result(List.of())); }
                @Override public boolean cancelled() { return false; }
            }, copyResult);
        }

        @Override public SftpTextPreview.Result previewText(SftpLocation file, SftpFileEntry expected, BooleanSupplier current) {
            assertThat(file.path()).isEqualTo("/fixture.txt");
            return SftpTextPreview.Result.available("<html>plain fixture");
        }

        @Override public SftpFileOperation.Plan prepareFileOperation(SftpFileOperation.Request request, BooleanSupplier current) {
            return SftpReviewedOperationFixture.newDirectory(request);
        }

        @Override public SftpFileOperation.Result performFileOperation(SftpFileOperation.Plan plan, BooleanSupplier current) {
            applied.add(plan);
            return new SftpFileOperation.Result(plan.items().stream()
                    .map(item -> new SftpFileOperation.ItemResult(item, SftpFileOperation.Status.COMPLETED, null)).toList());
        }
    }
}
