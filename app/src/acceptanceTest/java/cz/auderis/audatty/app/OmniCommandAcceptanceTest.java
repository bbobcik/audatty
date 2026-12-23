package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.session.ActiveSessionNode;

import cz.auderis.audatty.app.session.ExecutionContext;
import cz.auderis.audatty.ssh.SshConnectionState;
import cz.auderis.audatty.ssh.SshShellSession;
import cz.auderis.audatty.terminal.core.TerminalSize;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import javax.swing.*;
import java.awt.KeyboardFocusManager;
import java.awt.Window;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static cz.auderis.audatty.app.GuiWorkspaceFixture.*;
import static org.assertj.core.api.Assertions.assertThat;

@Timeout(20)
class OmniCommandAcceptanceTest {
    @TempDir Path home;
    private final ConcurrentLinkedQueue<String> writes = new ConcurrentLinkedQueue<>();
    private final AtomicInteger attempts = new AtomicInteger();
    private final CountDownLatch writerBlocked = new CountDownLatch(1);
    private final CountDownLatch releaseWriter = new CountDownLatch(1);

    @Test
    void focusesTheVisibleTerminalAndSwitchesExactSessionsAcrossWindows() throws Exception {
        assumeWindowManager();
        try (var app = fixture()) {
            app.open("gateway");
            await(() -> ready(app).size() == 1);
            var first = edt(() -> ready(app).getFirst());
            edt(() -> app.factory.connectionTree.requestFocusInWindow());
            await(app.factory.connectionTree::isFocusOwner);
            doubleTap(KeyEvent.VK_ESCAPE);
            await(first.terminalPanel()::isFocusOwner);
            edt(() -> first.terminalPanel().setSpecialKeysSentToServer(true));
            doubleTap(KeyEvent.VK_ESCAPE);
            assertThat(writes).containsExactly("\u001b", "\u001b");
            writes.clear();

            edt(() -> {
                first.terminalPanel().acceptOutput("selected".getBytes(StandardCharsets.UTF_8));
                long line = first.terminalPanel().screen().scrolledLineCount();
                assertThat(first.terminalPanel().revealTextMatch(
                        new cz.auderis.audatty.terminal.core.TerminalTextMatch(line, 0, 7))).isTrue();
                assertThat(first.terminalPanel().selectedText()).isEqualTo("selected");
            });
            tap(KeyEvent.VK_ESCAPE, 0);
            await(() -> writes.size() == 1);
            assertThat(writes).containsExactly("\u001b");
            writes.clear();
            doubleTap(KeyEvent.VK_ESCAPE);
            await(() -> !first.terminalPanel().hasSelection());
            assertThat(writes).isEmpty();

            edt(() -> menuItem(app.frame, "Move Session to Separate Window").doClick(0));
            var detached = edt(() -> app.factory.windowFor(first));
            assertThat(detached).isNotSameAs(app.frame);
            var local = edt(() -> buttons(detached).filter(button -> button.isShowing() && button.isFocusable())
                    .findFirst().orElseThrow());
            edt(() -> local.requestFocusInWindow());
            await(local::isFocusOwner);
            doubleTap(KeyEvent.VK_ESCAPE);
            await(first.terminalPanel()::isFocusOwner);
            doubleTap(KeyEvent.VK_SHIFT);
            var palette = awaitDialog(detached, "Omni-command");
            await(() -> field(palette).isFocusOwner());
            tap(KeyEvent.VK_ESCAPE, 0);
            await(() -> !palette.isShowing() && first.terminalPanel().isFocusOwner());
            assertThat(writes).isEmpty();

            app.open("gateway");
            await(() -> ready(app).size() == 2);
            var second = edt(() -> ready(app).getLast());
            await(second.terminalPanel()::isFocusOwner);
            doubleTap(KeyEvent.VK_SHIFT);
            var search = app.dialog("Omni-command");
            await(() -> field(search).isFocusOwner());
            tap(KeyEvent.VK_ENTER, 0);
            await(() -> field(search).getText().equals("."));
            edt(() -> field(search).setText(".gate"));
            assertThat(edt(() -> suggestions(search).getModel().getSize())).isEqualTo(2);
            tap(KeyEvent.VK_DOWN, 0);
            assertThat(edt(() -> suggestions(search).getSelectedIndex())).isEqualTo(1);
            tap(KeyEvent.VK_UP, 0);
            tap(KeyEvent.VK_ENTER, 0);
            await(() -> !search.isShowing() && first.terminalPanel().isFocusOwner());
            assertThat(writes).isEmpty();
        }
    }

    @Test
    void leavesMenusDialogsAndDirtyEditorNavigationInControl() throws Exception {
        try (var app = fixture()) {
            app.open("gateway");
            await(() -> ready(app).size() == 1);
            var session = edt(() -> ready(app).getFirst());
            await(session.terminalPanel()::isFocusOwner);
            edt(() -> {
                var menu = app.frame.getJMenuBar().getMenu(0);
                MenuSelectionManager.defaultManager().setSelectedPath(
                        new MenuElement[]{app.frame.getJMenuBar(), menu, menu.getPopupMenu()});
            });
            try {
                doubleTap(KeyEvent.VK_SHIFT);
                assertThat(edt(() -> showingDialog(app.frame, "Omni-command"))).isNull();
            } finally {
                edt(() -> MenuSelectionManager.defaultManager().clearSelectedPath());
            }

            SwingUtilities.invokeLater(() -> menuItem(app.frame, "Settings…").doClick(0));
            var settings = app.dialog("Settings");
            await(settings::isFocused);
            doubleTap(KeyEvent.VK_SHIFT);
            assertThat(edt(() -> showingDialog(app.frame, "Omni-command"))).isNull();
            app.answer(settings, "Cancel");
            await(() -> !settings.isShowing());

            app.select(edt(() -> app.profile("gateway")));
            edt(() -> menuItem(app.frame, "Edit Profile…").doClick(0));
            var draft = edt(() -> {
                var tabs = children(app.frame).filter(JTabbedPane.class::isInstance).map(JTabbedPane.class::cast)
                        .filter(pane -> pane.indexOfTab("Connection") >= 0).findFirst().orElseThrow();
                tabs.setSelectedIndex(tabs.indexOfTab("Connection"));
                var host = children(tabs.getSelectedComponent()).filter(JTextField.class::isInstance).map(JTextField.class::cast)
                        .filter(field -> field.getText().equals("gateway.example.test")).findFirst().orElseThrow();
                host.setText("draft.example.test");
                return host;
            });
            SwingUtilities.invokeLater(() -> menuItem(app.frame, "Omni-command…").doClick(0));
            var palette = app.dialog("Omni-command");
            edt(() -> field(palette).setText(".gateway"));
            await(() -> field(palette).isFocusOwner());
            tap(KeyEvent.VK_ENTER, 0);
            var unsaved = app.dialog("Unsaved Changes");
            app.answer(unsaved, "Stay");
            await(() -> !unsaved.isShowing() && draft.isShowing());
            assertThat(edt(() -> draft.getText())).isEqualTo("draft.example.test");
        }
    }

    enum Send { TEXT, TEXT_AND_ENTER, CANCEL_UNLOCK, REPLACED_ATTEMPT, INVALIDATED_WHILE_QUEUED }

    @ParameterizedTest
    @EnumSource(Send.class)
    void sendsOnlyTheExplicitlySelectedValueToTheBoundAttempt(Send send) throws Exception {
        seedSettingsAndVault();
        try (var app = fixture()) {
            app.useFixturePublicKey("gateway");
            app.open("gateway");
            await(() -> ready(app).size() == 1);
            var session = edt(() -> ready(app).getFirst());
            await(session.terminalPanel()::isFocusOwner);
            doubleTap(KeyEvent.VK_SHIFT);
            var palette = app.dialog("Omni-command");
            edt(() -> field(palette).setText("+fixt"));
            await(() -> field(palette).isFocusOwner());
            assertThat(edt(() -> suggestions(palette).getModel().getSize())).isEqualTo(1);
            assertThat(edt(() -> children(palette).filter(JLabel.class::isInstance).map(JLabel.class::cast)
                    .anyMatch(label -> label.getText().contains("operator@gateway.example.test:22")))).isTrue();
            tap(KeyEvent.VK_ENTER, send == Send.TEXT_AND_ENTER ? InputEvent.SHIFT_DOWN_MASK : 0);
            var unlock = awaitDialog(palette, "Unlock Sensitive Text Vault");
            if (send == Send.CANCEL_UNLOCK) {
                app.answer(unlock, "Cancel");
                await(() -> !unlock.isShowing() && guidanceShown(palette, "Unlock the sensitive text vault"));
                assertThat(writes).isEmpty();
                return;
            }
            if (send == Send.REPLACED_ATTEMPT) {
                edt(() -> app.factory.reconnectSession(session, () -> true));
                await(() -> attempts.get() == 2 && ready(app).contains(session));
            }
            if (send == Send.INVALIDATED_WHILE_QUEUED) {
                assertThat(edt(() -> session.coordinator().submitEditorText("block fixture", false))).isTrue();
                assertThat(writerBlocked.await(5, TimeUnit.SECONDS)).isTrue();
            }
            edt(() -> children(unlock).filter(JPasswordField.class::isInstance).map(JPasswordField.class::cast)
                    .findFirst().orElseThrow().setText("421764"));
            app.answer(unlock, "Unlock Vault");
            if (send == Send.REPLACED_ATTEMPT) {
                await(() -> !unlock.isShowing() && guidanceShown(palette, "Sensitive text was not sent"));
                assertThat(writes).isEmpty();
            } else if (send == Send.INVALIDATED_WHILE_QUEUED) {
                await(() -> !unlock.isShowing() && guidanceShown(palette, "Sending sensitive snippet"));
                edt(() -> session.coordinator().setEnvironment(ExecutionContext.Environment.TEST));
                releaseWriter.countDown();
                await(() -> guidanceShown(palette, "The send did not complete"));
                assertThat(writes).containsExactly("block fixture");
            } else {
                await(() -> !palette.isShowing() && session.terminalPanel().isFocusOwner());
                assertThat(writes).containsExactly(send == Send.TEXT ? "example value" : "example value\r");
            }
        } finally {
            releaseWriter.countDown();
        }
    }

    private void seedSettingsAndVault() throws Exception {
        var profile = Files.createDirectories(home.resolve(".audatty"));
        Files.writeString(profile.resolve("settings.json"), """
                {"applicationName":"Audatty fixture","lastPort":22,
                 "sensitiveTextEntries":[{"id":"fixture", "name":"Fixture Snippet"}],
                 "configurationTree":{"version":2,"sources":[
                   {"id":"internal","name":"Audatty","type":"INTERNAL","enabled":true,
                     "rootGroup":{"id":"root","name":"Connections","servers":[
                       {"id":"gateway","name":"Gateway","host":"gateway.example.test","port":22,
                         "username":"operator","authentication":"KEYBOARD_INTERACTIVE"}]}}]}}
                """);
        var vault = new SensitiveTextVault(profile.resolve("sensitive-text.vault"));
        char[] pin = "421764".toCharArray();
        char[] value = "example value".toCharArray();
        try {
            vault.open(pin, true);
            vault.save("fixture", value);
        } finally {
            Arrays.fill(pin, '\0');
            Arrays.fill(value, '\0');
            vault.lock();
        }
    }

    private GuiWorkspaceFixture fixture() throws Exception {
        return new GuiWorkspaceFixture(home, (_, _, _) -> {
            attempts.incrementAndGet();
            return new SshShellSession() {
                @Override public SshConnectionState state() { return SshConnectionState.CONNECTED; }
                @Override public void write(byte[] bytes) throws java.io.IOException {
                    String text = new String(bytes, StandardCharsets.UTF_8);
                    if (text.equals("block fixture")) {
                        writerBlocked.countDown();
                        try {
                            if (!releaseWriter.await(8, TimeUnit.SECONDS)) throw new java.io.IOException("Fixture writer timed out");
                        } catch (InterruptedException interrupted) {
                            Thread.currentThread().interrupt();
                            throw new java.io.IOException("Fixture writer interrupted", interrupted);
                        }
                    }
                    writes.add(text);
                }
                @Override public void resize(TerminalSize size) {}
                @Override public void close() {}
            };
        });
    }

    private static List<ActiveSessionNode> ready(GuiWorkspaceFixture app) {
        return app.sessions().filter(session -> session.status().connectionState() == SshConnectionState.CONNECTED)
                .sorted(Comparator.comparingLong(ActiveSessionNode::ordinal)).toList();
    }

    private static JTextField field(JDialog dialog) {
        return children(dialog).filter(JTextField.class::isInstance).map(JTextField.class::cast).findFirst().orElseThrow();
    }

    private static JList<?> suggestions(JDialog dialog) {
        return children(dialog).filter(JList.class::isInstance).map(JList.class::cast).findFirst().orElseThrow();
    }

    private static boolean guidanceShown(JDialog dialog, String text) {
        return children(dialog).filter(JLabel.class::isInstance).map(JLabel.class::cast)
                .anyMatch(label -> label.getText().startsWith(text));
    }

    private static JDialog awaitDialog(Window owner, String title) throws Exception {
        await(() -> showingDialog(owner, title) != null);
        return edt(() -> showingDialog(owner, title));
    }

    private static JDialog showingDialog(Window owner, String title) {
        return Arrays.stream(owner.getOwnedWindows()).filter(JDialog.class::isInstance).map(JDialog.class::cast)
                .filter(dialog -> dialog.isShowing() && title.equals(dialog.getTitle())).findFirst().orElse(null);
    }

    private static void doubleTap(int key) {
        tap(key, 0);
        tap(key, 0);
    }

    private static void tap(int key, int modifiers) {
        edt(() -> {
            var focus = KeyboardFocusManager.getCurrentKeyboardFocusManager();
            var owner = focus.getFocusOwner();
            assertThat(owner).isNotNull();
            focus.dispatchEvent(new KeyEvent(owner, KeyEvent.KEY_PRESSED, System.currentTimeMillis(), modifiers,
                    key, KeyEvent.CHAR_UNDEFINED, KeyEvent.KEY_LOCATION_STANDARD));
            focus.dispatchEvent(new KeyEvent(owner, KeyEvent.KEY_RELEASED, System.currentTimeMillis(), modifiers,
                    key, KeyEvent.CHAR_UNDEFINED, KeyEvent.KEY_LOCATION_STANDARD));
        });
    }
}
