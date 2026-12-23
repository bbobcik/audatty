package cz.auderis.audatty.app;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import cz.auderis.audatty.app.gui.connection.GroupNode;
import cz.auderis.audatty.app.gui.connection.ServerNode;
import cz.auderis.audatty.app.gui.session.ActiveSessionNode;

import cz.auderis.audatty.app.gui.editor.SnippetEditor;
import cz.auderis.audatty.app.gui.editor.ServerSnippets;
import cz.auderis.audatty.app.snippets.SnippetLibrary;
import cz.auderis.audatty.app.snippets.SnippetShell;

import com.sun.jna.Native;
import com.sun.jna.NativeLibrary;
import com.sun.jna.Platform;
import cz.auderis.audatty.app.gui.shell.DetachedSessionWindow;
import cz.auderis.audatty.settings.ApplicationSettingsStore;
import cz.auderis.audatty.settings.EffectiveConnectionExplanation.ProfileIdentity;
import cz.auderis.audatty.settings.GroupIdentity;
import cz.auderis.audatty.settings.InheritableTerminalPreferences;
import cz.auderis.audatty.settings.ScopedInputSequences.Scope;
import cz.auderis.audatty.settings.SettingsJsonMapper;
import cz.auderis.audatty.ssh.SshConnectionBinding;
import cz.auderis.audatty.ssh.SshConnectionPurpose;
import cz.auderis.audatty.ssh.SshConnectionState;
import cz.auderis.audatty.ssh.SshShellSession;
import cz.auderis.audatty.ssh.hostkey.HostKeyIdentity;
import cz.auderis.audatty.ssh.hostkey.HostKeyVerificationResult;
import cz.auderis.audatty.ssh.hostkey.HostKeyVerificationStatus;
import cz.auderis.audatty.terminal.core.TerminalSize;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.LoggerFactory;

import javax.swing.*;
import javax.swing.tree.DefaultMutableTreeNode;
import java.awt.Component;
import java.awt.Robot;
import java.awt.Window;
import java.awt.event.ActionEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static cz.auderis.audatty.app.GuiWorkspaceFixture.*;
import static org.assertj.core.api.Assertions.assertThat;

class SessionWorkspaceToolsAcceptanceTest {
    private static final int GWL_EXSTYLE = -20;
    private static final int GA_ROOTOWNER = 3;
    private static final int WS_EX_TOOLWINDOW = 0x00000080;
    private static final int WS_EX_APPWINDOW = 0x00040000;

    @TempDir Path home;

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void fullScreenMovesOnlyTheLiveTerminalAndRestoresItsOwner(boolean detached) throws Exception {
        BlockingQueue<String> writes = new LinkedBlockingQueue<>();
        try (var app = fixture(writes)) {
            // Display changes reapply the profile's inherited appearance to the live panel.
            edt(() -> {
                var server = app.factory.findNode(app.profile("gateway"));
                var group = (GroupNode) ((DefaultMutableTreeNode) server.getParent()).getUserObject();
                group.terminalPreferences(new InheritableTerminalPreferences(
                        null, null, null, null, null, null, null, "#FF00FF", 4, null, null));
            });
            var session = connected(app);
            if (detached) edt(() -> menuItem(app.frame, "Move Session to Separate Window").doClick(0));
            var terminal = session.terminalPanel();
            var source = edt(() -> (JFrame) SwingUtilities.getWindowAncestor(terminal));
            var devices = java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().getScreenDevices();
            if (detached && devices.length > 1) {
                var other = Arrays.stream(devices).filter(device -> device != source.getGraphicsConfiguration().getDevice())
                        .findFirst().orElseThrow();
                var bounds = other.getDefaultConfiguration().getBounds();
                edt(() -> source.setBounds(bounds.x + 30, bounds.y + 30, 640, 440));
                await(() -> source.getGraphicsConfiguration().getDevice() == other);
            }
            var borderColor = java.awt.Color.MAGENTA;
            assertThat(edt(() -> terminal.preferences().borderColor())).isEqualTo(borderColor);
            var originBounds = edt(() -> { return source.getBounds(); });
            var monitor = edt(() -> source.getGraphicsConfiguration().getBounds());
            var robot = new Robot();
            robot.setAutoDelay(60);
            var terminalPosition = edt(terminal::getLocationOnScreen);
            click(robot, terminalPosition.x + 60, terminalPosition.y + 60);
            await(() -> source.isFocused() && terminal.isFocusOwner());
            edt(() -> menuItem(source, "Terminal Full Screen").doClick(0));
            await(() -> SwingUtilities.getWindowAncestor(terminal) != source);
            var host = edt(() -> (JDialog) SwingUtilities.getWindowAncestor(terminal));
            edt(() -> {
                assertThat(host.isUndecorated()).isTrue();
                assertThat(host.getOwner()).isSameAs(source);
                assertThat(host.getContentPane()).isSameAs(terminal);
                assertThat(host.getJMenuBar()).isNull();
                assertThat(host.getBounds()).isEqualTo(monitor);
                if (Platform.isWindows()) {
                    var user32 = NativeLibrary.getInstance("user32");
                    var getWindowLong = user32.getFunction("GetWindowLongW");
                    int style = getWindowLong.invokeInt(new Object[]{Native.getWindowPointer(host), GWL_EXSTYLE});
                    assertThat(style & (WS_EX_TOOLWINDOW | WS_EX_APPWINDOW))
                            .as("full-screen window style for Windows Alt+Tab").isEqualTo(WS_EX_TOOLWINDOW);
                    var rootOwner = user32.getFunction("GetAncestor")
                            .invokePointer(new Object[]{Native.getWindowPointer(host), GA_ROOTOWNER});
                    assertThat(rootOwner).as("Windows root owner (GA_ROOTOWNER)").isEqualTo(Native.getWindowPointer(source));
                }
                assertThat(session.view().isAncestorOf(terminal)).isFalse();
                var pixels = new java.awt.image.BufferedImage(4, 4, java.awt.image.BufferedImage.TYPE_INT_RGB);
                var graphics = pixels.createGraphics();
                try {
                    terminal.paint(graphics);
                } finally {
                    graphics.dispose();
                }
                assertThat(pixels.getRGB(0, 0)).isEqualTo(borderColor.getRGB());
                host.toFront();
                terminal.requestFocusInWindow();
                app.factory.refreshActionState();
            });
            await(() -> host.isFocused() && terminal.isFocusOwner());
            robot.waitForIdle();
            robot.keyPress(KeyEvent.VK_ENTER);
            robot.keyRelease(KeyEvent.VK_ENTER);
            assertThat(writes.poll(5, TimeUnit.SECONDS)).isEqualTo("\r");
            robot.keyPress(KeyEvent.VK_ESCAPE);
            robot.keyRelease(KeyEvent.VK_ESCAPE);
            assertThat(writes.poll(5, TimeUnit.SECONDS)).isEqualTo("\u001b");
            robot.keyPress(KeyEvent.VK_ALT);
            robot.keyPress(KeyEvent.VK_ENTER);
            robot.keyRelease(KeyEvent.VK_ENTER);
            robot.keyRelease(KeyEvent.VK_ALT);
            await(() -> SwingUtilities.getWindowAncestor(terminal) == source);
            assertThat(writes).isEmpty();
            edt(() -> {
                assertThat(source.getBounds()).isEqualTo(originBounds);
                assertThat(session.view().isAncestorOf(terminal)).isTrue();
                assertThat(host.isDisplayable()).isFalse();
                assertThat(menuItem(source, "Terminal Full Screen").isEnabled()).isTrue();
            });
            edt(() -> menuItem(source, "Terminal Full Screen").doClick(0));
            var closingHost = edt(() -> SwingUtilities.getWindowAncestor(terminal));
            assertThat(closingHost).isNotSameAs(source);
            edt(() -> { app.factory.closeSession(session); });
            await(() -> !closingHost.isDisplayable());
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void fullScreenSuspendsForAnotherApplicationAndRestoresOnReturn(boolean detached) throws Exception {
        assumeWindowManager();
        try (var app = fixture(new LinkedBlockingQueue<>())) {
            var session = connected(app);
            if (detached) edt(() -> menuItem(app.frame, "Move Session to Separate Window").doClick(0));
            var terminal = session.terminalPanel();
            var source = edt(() -> (JFrame) SwingUtilities.getWindowAncestor(terminal));
            var monitor = edt(() -> source.getGraphicsConfiguration().getBounds());
            edt(() -> source.setBounds(monitor.x + 240, monitor.y + 120, 530, 420));
            await(() -> terminal.isShowing() && source.getX() == monitor.x + 240);
            var robot = new Robot();
            robot.setAutoDelay(50);
            clickTerminal(robot, terminal);
            await(() -> source.isFocused() && terminal.isFocusOwner());
            edt(() -> menuItem(source, "Terminal Full Screen").doClick(0));
            await(() -> terminal.isFocusOwner() && SwingUtilities.getWindowAncestor(terminal) != source);

            Path ready = home.resolve("foreground-window-ready");
            var other = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                    "-cp", System.getProperty("audatty.test.classpath"), ForegroundWindow.class.getName(),
                    ready.toString(), Integer.toString(monitor.x), Integer.toString(monitor.y))
                    .redirectErrorStream(true).redirectOutput(home.resolve("foreground-window.log").toFile()).start();
            try {
                await(() -> Files.exists(ready));
                for (int i = 0; i < 2; i++) {
                    if (i == 1 && Platform.isWindows()) altTab(robot);
                    else {
                        raise(ready);
                        click(robot, monitor.x + 80, monitor.y + 100);
                    }
                    await(() -> SwingUtilities.getWindowAncestor(terminal) == source && !source.isFocused());
                    edt(() -> assertThat(menuItem(source, "Terminal Full Screen").isEnabled()).isTrue());
                    if (i == 1 && Platform.isWindows()) altTab(robot);
                    else clickTerminal(robot, terminal);
                    await(() -> terminal.isFocusOwner() && SwingUtilities.getWindowAncestor(terminal) != source);
                    edt(() -> assertThat(SwingUtilities.getWindowAncestor(terminal).getBounds()).isEqualTo(monitor));
                }
                raise(ready);
                click(robot, monitor.x + 80, monitor.y + 100);
                await(() -> SwingUtilities.getWindowAncestor(terminal) == source && !source.isFocused());
                edt(() -> app.factory.closeSession(session));
                click(robot, monitor.x + 450, monitor.y + 135);
                await(() -> !terminal.isShowing());
            } finally {
                other.destroyForcibly();
                assertThat(other.waitFor(5, TimeUnit.SECONDS)).isTrue();
            }
        }
    }

    private static void clickTerminal(Robot robot, Component terminal) {
        var position = edt(terminal::getLocationOnScreen);
        click(robot, position.x + 30, position.y + 30);
    }

    private static void click(Robot robot, int x, int y) {
        robot.mouseMove(x, y);
        robot.mousePress(InputEvent.BUTTON1_DOWN_MASK);
        robot.mouseRelease(InputEvent.BUTTON1_DOWN_MASK);
    }

    /**
     * Asks the other application to come forward before it is clicked. Only Windows keeps its always-on-top window above
     * a full-screen window that has been restored; elsewhere the click would land on the full-screen window.
     */
    private static void raise(Path ready) throws InterruptedException, java.io.IOException {
        if (Platform.isWindows()) return;
        Path request = Files.createFile(ForegroundWindow.raiseRequest(ready));
        await(() -> !Files.exists(request));
    }

    private static void altTab(Robot robot) {
        robot.keyPress(KeyEvent.VK_ALT);
        robot.keyPress(KeyEvent.VK_TAB);
        robot.keyRelease(KeyEvent.VK_TAB);
        robot.delay(250);
        robot.keyRelease(KeyEvent.VK_ALT);
    }

    public static class ForegroundWindow {
        static Path raiseRequest(Path ready) {
            return ready.resolveSibling(ready.getFileName() + ".raise");
        }

        public static void main(String[] arguments) throws Exception {
            var request = raiseRequest(Path.of(arguments[0]));
            SwingUtilities.invokeAndWait(() -> {
                var frame = new JFrame("Other application");
                frame.setAlwaysOnTop(true);
                frame.setBounds(Integer.parseInt(arguments[1]) + 20, Integer.parseInt(arguments[2]) + 40, 180, 140);
                frame.setVisible(true);
                new javax.swing.Timer(20, _ -> {
                    if (!Files.exists(request)) return;
                    frame.toFront();
                    frame.requestFocus();
                    if (!request.toFile().delete()) throw new IllegalStateException("Cannot acknowledge the raise request");
                }).start();
            });
            Files.createFile(Path.of(arguments[0]));
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void terminalContextMenuEntersAndExitsFullScreen(boolean detached) throws Exception {
        try (var app = fixture(new LinkedBlockingQueue<>())) {
            var session = connected(app);
            if (detached) edt(() -> menuItem(app.frame, "Move Session to Separate Window").doClick(0));
            var terminal = session.terminalPanel();
            var source = edt(() -> SwingUtilities.getWindowAncestor(terminal));
            edt(() -> chooseTerminalContextItem(terminal, "Enter Full Screen"));
            await(() -> SwingUtilities.getWindowAncestor(terminal) != source);
            edt(() -> chooseTerminalContextItem(terminal, "Exit Full Screen"));
            await(() -> SwingUtilities.getWindowAncestor(terminal) == source);
        }
    }

    private static void chooseTerminalContextItem(Component terminal, String label) {
        terminal.dispatchEvent(new MouseEvent(terminal, MouseEvent.MOUSE_RELEASED, System.currentTimeMillis(),
                0, 30, 30, 1, true, MouseEvent.BUTTON3));
        var selection = MenuSelectionManager.defaultManager();
        try {
            var item = Arrays.stream(selection.getSelectedPath()).filter(JPopupMenu.class::isInstance)
                    .map(JPopupMenu.class::cast).flatMap(popup -> Arrays.stream(popup.getComponents()))
                    .filter(JMenuItem.class::isInstance).map(JMenuItem.class::cast)
                    .filter(entry -> label.equals(entry.getText())).findFirst().orElse(null);
            assertThat(item).as("terminal context menu item %s", label).isNotNull();
            assertThat(item.isEnabled()).isTrue();
            selection.clearSelectedPath();
            item.doClick(0);
        } finally {
            selection.clearSelectedPath();
        }
    }

    @Test
    void headerToolsFollowWidthAndVisibilityAndStayBoundToTheirSession() throws Exception {
        try (var app = fixture(new LinkedBlockingQueue<>())) {
            edt(() -> app.frame.setSize(1200, 700));
            var session = connected(app);
            var toolbar = edt(() -> children(session.view()).filter(component -> component.getAccessibleContext() != null
                    && "Session toolbar".equals(component.getAccessibleContext().getAccessibleName())).findFirst().orElseThrow());
            await(toolbar::isShowing);
            var input = edt(() -> buttons(session.view()).filter(button -> "Session input mode".equals(
                    button.getAccessibleContext().getAccessibleName())).findFirst().orElseThrow());
            edt(() -> {
                var menu = input.getComponentPopupMenu();
                var choices = Arrays.stream(menu.getComponents()).filter(JRadioButtonMenuItem.class::isInstance)
                        .map(JRadioButtonMenuItem.class::cast).toList();
                assertThat(choices).extracting(JRadioButtonMenuItem::getText).containsExactly(
                        "Enable all input", "Disable keyboard", "Disable mouse input", "Disable all input");
                var icons = new java.util.HashSet<Icon>();
                for (var mode : cz.auderis.audatty.terminal.swing.TerminalInputMode.values()) {
                    var item = choices.get(mode.ordinal());
                    item.doClick(0);
                    assertThat(choices.stream().filter(JRadioButtonMenuItem::isSelected)).containsExactly(item);
                    assertThat(session.terminalPanel().inputMode()).isEqualTo(mode);
                    assertThat(input.getToolTipText()).contains(item.getText());
                    icons.add(input.getIcon());
                }
                assertThat(icons).hasSize(4);
                assertThat(session.coordinator().replayInputSequence("dedicated")).isTrue();
            });
            edt(() -> {
                var bounds = SwingUtilities.convertRectangle(toolbar.getParent(), toolbar.getBounds(), session.view());
                session.view().setInputState(true, "", true);
                app.frame.validate();
                assertThat(SwingUtilities.convertRectangle(toolbar.getParent(), toolbar.getBounds(), session.view()))
                        .isEqualTo(bounds);
                session.view().setInputState(false, "", true);
                app.frame.validate();
                assertThat(SwingUtilities.convertRectangle(toolbar.getParent(), toolbar.getBounds(), session.view()))
                        .isEqualTo(bounds);
            });
            var split = edt(() -> children(app.frame).filter(JSplitPane.class::isInstance).map(JSplitPane.class::cast)
                    .findFirst().orElseThrow());
            edt(() -> split.setDividerLocation(970));
            await(() -> !toolbar.isShowing());
            edt(() -> split.setDividerLocation(245));
            await(toolbar::isShowing);
            edt(() -> menuItem(app.frame, "Session Toolbar").doClick(0));
            await(() -> !toolbar.isShowing());
            edt(() -> menuItem(app.frame, "Session Toolbar").doClick(0));
            await(toolbar::isShowing);
            edt(() -> tool(toolbar, "Move Session Between Windows").doClick(0));
            await(() -> SwingUtilities.getWindowAncestor(session.view()) instanceof DetachedSessionWindow);
            edt(() -> {
                assertThat(session.terminalPanel().inputMode()).isEqualTo(cz.auderis.audatty.terminal.swing.TerminalInputMode.DISABLE_ALL);
                var window = (DetachedSessionWindow) SwingUtilities.getWindowAncestor(session.view());
                var root = window.getRootPane();
                var keys = root.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW);
                var move = keys.get(KeyStroke.getKeyStroke(KeyEvent.VK_B, InputEvent.CTRL_DOWN_MASK | InputEvent.SHIFT_DOWN_MASK));
                root.getActionMap().get(move).actionPerformed(new ActionEvent(root, ActionEvent.ACTION_PERFORMED, ""));
            });
            await(() -> SwingUtilities.getWindowAncestor(session.view()) == app.frame);
            edt(() -> assertThat(session.terminalPanel().inputMode()).isEqualTo(cz.auderis.audatty.terminal.swing.TerminalInputMode.DISABLE_ALL));
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void savesALabeledValueAndUnlocksItAfterRestart(boolean enter) throws Exception {
        BlockingQueue<String> writes = new LinkedBlockingQueue<>();
        try (var app = fixture(writes)) {
            SwingUtilities.invokeLater(() -> menuItem(app.frame, "Settings…").doClick(0));
            var preferences = dialog("Settings");
            var catalog = sequenceTab(preferences);
            click(catalog, "New");
            edt(() -> {
                children(catalog).filter(component -> component instanceof JTextField && !(component instanceof JPasswordField))
                        .map(JTextField.class::cast).findFirst().orElseThrow().setText("Fixture login");
                field(catalog, JComboBox.class).setSelectedItem("Sensitive");
                field(catalog, JPasswordField.class).setText("fixture-secret");
            });
            assertThat(edt(() -> findDialog("Manage Input Sequences"))).isNull();
            assertThat(edt(() -> findDialog("New Input Sequence"))).isNull();
            click(catalog, "Save Entry");
            var create = dialog("Create Sensitive Text Vault");
            edt(() -> children(create).filter(JPasswordField.class::isInstance).map(JPasswordField.class::cast)
                    .forEach(field -> field.setText("07")));
            click(create, "Create Vault");
            await(() -> field(catalog, JList.class).getModel().getSize() == 1);
            assertThat(writes).isEmpty();
            assertThat(Files.readString(app.settingsFile)).contains("Fixture login").doesNotContain("fixture-secret");
            click(catalog, "Set Value");
            await(() -> field(catalog, JPasswordField.class).isShowing());
            edt(() -> field(catalog, JPasswordField.class).setText("fixture-replacement"));
            click(catalog, "Save Entry");
            await(() -> !field(catalog, JPasswordField.class).isShowing());
            assertThat(edt(() -> findDialog("Set Sensitive Sequence Value"))).isNull();
            click(preferences, "Cancel");
            await(() -> !preferences.isShowing());
        }
        try (var app = fixture(writes)) {
            var session = connected(app);
            SwingUtilities.invokeLater(() -> menuItem(app.frame, "Input Sequences").doClick(0));
            var recalled = dialog("Input Sequences");
            assertThat(edt(() -> field(recalled, JList.class).getSelectedValue().toString()))
                    .contains("Fixture login", "Application", "Sensitive");
            assertThat(edt(() -> field(recalled, JTextArea.class).getText())).isEmpty();
            edt(() -> session.terminalPanel().setInputMode(cz.auderis.audatty.terminal.swing.TerminalInputMode.DISABLE_ALL));
            edt(() -> button(recalled, enter ? "Send + Enter" : "Send"));
            click(recalled, enter ? "Send + Enter" : "Send");
            var unlock = dialog("Unlock Sensitive Text Vault");
            await(() -> field(unlock, JPasswordField.class).isFocusOwner());
            edt(() -> field(unlock, JPasswordField.class).setText("07"));
            click(unlock, "Unlock Vault");
            assertThat(writes.poll(5, TimeUnit.SECONDS)).isEqualTo(enter ? "fixture-replacement\r" : "fixture-replacement");
            assertThat(session.coordinator().terminalEvidenceAvailable()).isFalse();
            await(() -> !recalled.isShowing());
            edt(() -> menuItem(app.frame, "Input Sequences").doClick(0));
            await(recalled::isShowing);
            click(recalled, "Send One-Off Sensitive Text…");
            var oneOff = dialog("Send One-Off Sensitive Text");
            edt(() -> field(oneOff, JPasswordField.class).setText("one-off-value"));
            click(oneOff, "OK");
            assertThat(writes.poll(5, TimeUnit.SECONDS)).isEqualTo("one-off-value");
            await(() -> !recalled.isShowing());
            assertThat(Files.readString(app.settingsFile)).doesNotContain("fixture-secret", "fixture-replacement", "one-off-value");
        }
    }

    @Test
    void opensReviewedSudoFunctionInTheBoundEditorWithoutSendingIt() throws Exception {
        BlockingQueue<String> writes = new LinkedBlockingQueue<>();
        try (var app = fixture(writes)) {
            var session = connected(app);
            SwingUtilities.invokeLater(() -> menuItem(app.frame, "Target Server Snippets…").doClick(0));
            var snippets = dialog("Target Server Snippets");
            selectSnippet(snippets, ServerSnippets.Task.SUDO_ASKPASS.id());
            click(snippets, "Review Snippet");
            var editor = dialog("Command Editor");
            assertThat(edt(() -> field(editor, JTextArea.class).getText())).contains("alias sudo=", "SUDO_ASKPASS");
            assertThat(edt(() -> children(editor).filter(JLabel.class::isInstance).map(JLabel.class::cast)
                    .anyMatch(label -> ("Target: " + session.targetLabel()).equals(label.getText())))).isTrue();
            assertThat(writes).isEmpty();
        }
    }

    @Test
    void savesPrivateSequencesInTheOpenSshOverlayAndFiltersAfterResolving() throws Exception {
        var sshFile = Files.createDirectories(home.resolve(".ssh")).resolve("config");
        String sshConfig = "Host Deploy\n  HostName overlay.example.test\n  User operator\n";
        Files.writeString(sshFile, sshConfig);
        var settingsFile = Files.createDirectories(home.resolve(".audatty")).resolve("settings.json");
        var store = new ApplicationSettingsStore(settingsFile, new SettingsJsonMapper());
        store.save(cz.auderis.audatty.settings.ApplicationSettings.defaults().withSensitiveTextEntries(java.util.List.of(
                new cz.auderis.audatty.settings.SensitiveTextEntry("shadowed-value", "Check"),
                new cz.auderis.audatty.settings.SensitiveTextEntry("missing-value", "Missing"))));
        try (var app = fixture(new LinkedBlockingQueue<>())) {
            var server = edt(() -> {
                var root = (DefaultMutableTreeNode) app.factory.connectionTree.getModel().getRoot();
                return java.util.Collections.list(root.depthFirstEnumeration()).stream()
                                            .map(DefaultMutableTreeNode.class::cast).map(DefaultMutableTreeNode::getUserObject)
                                            .filter(ServerNode.class::isInstance).map(ServerNode.class::cast)
                                            .filter(candidate -> candidate.importedHost() != null).findFirst().orElseThrow();
            });
            app.select(server);
            var editor = sequenceTab(app.frame);
            assertThat(edt(() -> field(editor, SnippetEditor.class).isShowing())).isTrue();
            click(editor, "New");
            edt(() -> {
                field(editor, JTextField.class).setText("check");
                field(editor, JTextArea.class).setText("printf overlay");
            });
            click(editor, "Save Entry");
            await(() -> field(editor, JList.class).getModel().getSize() == 1);
            assertThat(store.load().configurationTree().overlay("ssh-config", server.importedHost().pattern()).orElseThrow()
                    .sequenceEntries()).singleElement().extracting(entry -> entry.text()).isEqualTo("printf overlay");
            assertThat(Files.readString(sshFile)).isEqualTo(sshConfig);
            SwingUtilities.invokeLater(() -> app.factory.openSession(app.frame, server));
            var login = dialog("SSH Password");
            edt(() -> field(login, JPasswordField.class).setText("fixture-authentication"));
            click(login, "OK");
            await(() -> app.sessions().anyMatch(session -> session.coordinator().captureInputTarget().getAsBoolean()));
            SwingUtilities.invokeLater(() -> menuItem(app.frame, "Input Sequences").doClick(0));
            var picker = dialog("Input Sequences");
            assertThat(edt(() -> field(picker, JList.class).getModel().getElementAt(0).toString())).contains("check", "Connection");
            edt(() -> button(picker, "Sensitive only").doClick(0));
            var rows = field(picker, JList.class);
            assertThat(edt(() -> rows.getModel().getSize())).isEqualTo(1);
            assertThat(edt(() -> rows.getSelectedValue().toString())).contains("Missing");
            assertThat(edt(() -> button(picker, "Set Value…").isEnabled())).isTrue();
            assertThat(edt(() -> button(picker, "Send").isEnabled())).isFalse();
            assertThat(edt(() -> button(picker, "Send + Enter").isEnabled())).isFalse();
        }
    }

    @Test
    void opensTheShellIntegrationSnippetInTheBoundEditorByDefault() throws Exception {
        BlockingQueue<String> writes = new LinkedBlockingQueue<>();
        try (var app = fixture(writes)) {
            var session = connected(app);
            SwingUtilities.invokeLater(() -> menuItem(app.frame, "Target Server Snippets…").doClick(0));
            var picker = dialog("Target Server Snippets");
            await(() -> button(picker, "Review Snippet").isEnabled());
            click(picker, "Review Snippet");
            var editor = dialog("Command Editor");
            assertThat(edt(() -> field(editor, SnippetEditor.class).isShowing())).isTrue();
            assertThat(edt(() -> field(editor, JTextArea.class).getText())).contains("133;C", "133;D;", "7;file://");
            assertThat(edt(() -> children(editor).filter(JLabel.class::isInstance).map(JLabel.class::cast)
                    .anyMatch(label -> ("Target: " + session.targetLabel()).equals(label.getText())))).isTrue();
            assertThat(writes).isEmpty();
        }
    }

    @Test
    void localServerSnippetReviewKeepsItsOriginalAttempt() throws Exception {
        var directory = Files.createDirectories(home.resolve(".audatty/snippets/bash"));
        Files.writeString(directory.resolve("local-check.sh"), """
                #!/usr/bin/env bash
                #~# audatty-snippet: local-check
                #~# name: Local check
                #~# description: Reports the chosen connection.
                #~# template-type: variables
                printf '%s\\n' @@{audatty_connection_name}@@ @@{fixture_word}@@
                """);
        Files.writeString(directory.resolve(".env"), "fixture_word=two words\n");
        BlockingQueue<String> writes = new LinkedBlockingQueue<>();
        try (var app = fixture(writes)) {
            app.useFixturePublicKey("gateway");
            var session = connected(app);
            var attempt = edt(() -> session.coordinator().captureInputTarget());
            SwingUtilities.invokeLater(() -> menuItem(app.frame, "Target Server Snippets…").doClick(0));
            var picker = dialog("Target Server Snippets");
            selectSnippet(picker, "local-check");
            click(picker, "Review Snippet");
            var editor = dialog("Command Editor");
            assertThat(edt(() -> field(editor, JTextArea.class).getText()))
                    .contains("#!/usr/bin/env bash", "'Gateway' 'two words'").doesNotContain("#~#", "@@{");
            assertThat(edt(() -> buttons(editor).anyMatch(button -> "Use Selected Session".equals(button.getText())))).isFalse();
            click(editor, "Send");
            assertThat(writes.poll(5, TimeUnit.SECONDS)).contains("'Gateway' 'two words'");
            assertThat(edt(() -> findDialog("Review Paste"))).isNull();
            edt(() -> session.coordinator().reconnect());
            await(() -> !attempt.getAsBoolean() && session.coordinator().captureInputTarget().getAsBoolean());
            click(editor, "Send");
            edt(() -> assertThat(button(editor, "Send").isEnabled()).isFalse());
            assertThat(writes).isEmpty();
        }
    }

    @Test
    void preparesAnEditableFileSnippetAndObservesTerminalConfirmation() throws Exception {
        var directory = Files.createDirectories(home.resolve(".audatty/snippets/generic"));
        Files.writeString(directory.resolve("local-check.sh"), """
                #~# audatty-snippet: local-check
                #~# name: Local check
                #~# description: Report the selected shell.
                #~# install-type: file
                #~# install-path: ~/check
                printf 'fixture'
                """);
        var writes = new LinkedBlockingQueue<String>();
        try (var app = fixture(writes)) {
            var session = connected(app);
            SwingUtilities.invokeLater(() -> menuItem(app.frame, "Target Server Snippets…").doClick(0));
            var picker = dialog("Target Server Snippets");
            await(() -> button(picker, "Install…").isEnabled());
            edt(() -> field(picker, JComboBox.class).setSelectedItem(SnippetShell.GENERIC));
            selectSnippet(picker, "local-check");
            click(picker, "Install…");
            var wizard = dialog("Install server snippets");
            await(() -> button(wizard, "Prepare selection").isEnabled());
            var table = edt(() -> field(wizard, javax.swing.JTable.class));
            edt(() -> {
                for (int row = 0; row < table.getRowCount(); row++) {
                    if ("Local check".equals(table.getValueAt(row, 2))) {
                        assertThat(table.getValueAt(row, 0)).isEqualTo(true);
                        table.setValueAt("~/edited", row, 4);
                        return;
                    }
                }
                throw new AssertionError("Local file missing");
            });
            click(wizard, "Prepare selection");
            await(() -> button(wizard, "Save script file…").isEnabled());
            assertThat(edt(() -> field(wizard, JTextArea.class).getText())).contains("~/edited", "printf 'fixture'");
            click(wizard, "Edit selection");
            await(() -> button(wizard, "Prepare selection").isEnabled());
            click(wizard, "Prepare selection");
            await(() -> button(wizard, "Save script file…").isEnabled());
            SwingUtilities.invokeLater(() -> button(wizard, "Save script file…").doClick(0));
            var chooserWindow = dialog("Save installation script");
            var saved = home.resolve("prepared-install.sh");
            edt(() -> {
                var chooser = field(chooserWindow, javax.swing.JFileChooser.class);
                chooser.setSelectedFile(saved.toFile());
                chooser.approveSelection();
            });
            await(() -> Files.isRegularFile(saved) && button(wizard, "Save script file…").isEnabled());
            assertThat(edt(() -> session.coordinator().beginRawCapture())).isFalse();
            String body = Files.readString(saved);
            assertThat(body).contains("~/edited");
            var token = java.util.regex.Pattern.compile("(?m)^run=([a-f0-9]{32})$").matcher(body);
            assertThat(token.find()).isTrue();
            // Saving a script keeps the wizard passive; only its own reviewed inspection accepts terminal reports.
            assertThat(writes).isEmpty();
            edt(() -> buttons(wizard).filter(JCheckBox.class::isInstance)
                    .filter(box -> box.getText().contains("ready prompt")).findFirst().orElseThrow().doClick(0));
            click(wizard, "Inspect");
            assertThat(writes.poll(5, TimeUnit.SECONDS)).isNotBlank();
            // Each prepare, edit and inspect starts a revision, so this inspection is the fourth.
            String prefix = "\033]8248;audatty-install;2;" + token.group(1) + ";4;inspect;";
            edt(() -> session.terminalPanel().acceptOutput((prefix + "1;0;context;7376632d617070;626f78;2f737276;62617368;6670;2f737276;2f737276\007"
                    + prefix + "2;1;effect;file;create;2f7372762f636865636b;46696c65\007"
                    + prefix + "3;0;failure;conflict\007").getBytes(java.nio.charset.StandardCharsets.US_ASCII)));
            await(() -> snippetStatusContains(wizard, "/srv/check"));
            await(() -> children(wizard).filter(JLabel.class::isInstance).map(JLabel.class::cast)
                    .anyMatch(label -> label.getText().contains("Installation stopped (conflict)")));
            assertThat(writes).isEmpty();
        }
    }

    @Test
    void copiesTheWholeBuiltInLibraryFromACustomSnippet() throws Exception {
        var snippets = home.resolve(".audatty/snippets");
        var bash = Files.createDirectories(snippets.resolve("bash"));
        var zsh = Files.createDirectories(snippets.resolve("zsh"));
        var original = Files.writeString(zsh.resolve("color-prompt.zsh"), "# existing user file\n");
        Files.writeString(bash.resolve("local-check.sh"), """
                #~# audatty-snippet: local-check
                #~# name: Local check
                #~# description: User-defined snippet.
                printf 'local\n'
                """);
        BlockingQueue<String> writes = new LinkedBlockingQueue<>();
        try (var app = fixture(writes)) {
            connected(app);
            SwingUtilities.invokeLater(() -> menuItem(app.frame, "Target Server Snippets…").doClick(0));
            var picker = dialog("Target Server Snippets");
            var choices = selectSnippet(picker, "local-check");
            var copy = button(picker, "Copy Built-in to Local");
            assertThat(edt(copy::isEnabled)).isTrue();
            click(picker, "Copy Built-in to Local");
            click(dialog("Copy Built-in Snippets"), "Keep Existing");
            await(() -> snippetStatusContains(picker, "Copied 31 · Skipped 1 existing files"));
            assertThat(edt(choices::getSelectedItem)).hasToString("Local check");
            assertThat(Files.readString(original)).isEqualTo("# existing user file\n");
            assertThat(snippets.resolve("bash/timeout.sh")).isRegularFile();
            assertThat(snippets.resolve("zsh/shell-integration.d/integration-cwd.sh")).isRegularFile();
            assertThat(snippets.resolve("fish/public-key.d/public-key.sh")).isRegularFile();
            assertThat(snippets.resolve("generic/tmux-session-defaults.sh")).isRegularFile();
            click(picker, "Copy Built-in to Local");
            click(dialog("Copy Built-in Snippets"), "Replace Existing");
            await(() -> snippetStatusContains(picker, "Copied 0 · Replaced 32 · Skipped 0 existing files"));
            assertThat(original).content().contains("#~# audatty-snippet: color-prompt");
            assertThat(edt(choices::getSelectedItem)).hasToString("Local check");
            edt(() -> children(picker).filter(JComboBox.class::isInstance).map(JComboBox.class::cast)
                    .filter(box -> box.getSelectedItem() instanceof SnippetShell).findFirst().orElseThrow()
                    .setSelectedItem(SnippetShell.GENERIC));
            selectSnippet(picker, "tmux-session-defaults");
            click(picker, "Review Snippet");
            var editor = dialog("Command Editor");
            assertThat(edt(() -> field(editor, JTextArea.class).getText())).startsWith("command sh -c ")
                    .contains("bind-key -n C-Right select-pane -R").doesNotContain("#~#", "@@MANAGED_CONFIG@@");
            assertThat(writes).isEmpty();
        }
    }

    private static boolean snippetStatusContains(JDialog picker, String text) {
        return children(picker).filter(JTextArea.class::isInstance).map(JTextArea.class::cast)
                .anyMatch(area -> area.getText().contains(text));
    }

    @Test
    void showsAndLogsInvalidDotenvWithoutItsContent() throws Exception {
        var directory = Files.createDirectories(home.resolve(".audatty/snippets/bash"));
        Files.writeString(directory.resolve("local-check.sh"), """
                #~# audatty-snippet: local-check
                #~# name: Local check
                #~# description: Reports a configured value.
                #~# template-type: variables
                printf '%s' @@{value}@@
                """);
        Files.writeString(directory.resolve(".env"), "value=valid\nprivate invalid input\n");
        var logger = (Logger) LoggerFactory.getLogger(MainWindowFactory.class);
        var messages = new ListAppender<ILoggingEvent>();
        messages.start();
        logger.addAppender(messages);
        BlockingQueue<String> writes = new LinkedBlockingQueue<>();
        try (var app = fixture(writes)) {
            connected(app);
            SwingUtilities.invokeLater(() -> menuItem(app.frame, "Target Server Snippets…").doClick(0));
            var picker = dialog("Target Server Snippets");
            selectSnippet(picker, "local-check");
            click(picker, "Review Snippet");
            await(() -> children(picker).filter(JTextArea.class::isInstance).map(JTextArea.class::cast)
                    .anyMatch(area -> area.getText().contains(".env:2")));
            edt(() -> {
                var diagnostic = children(picker).filter(JTextArea.class::isInstance).map(JTextArea.class::cast)
                        .map(JTextArea::getText).filter(text -> text.contains(".env:2")).findFirst().orElseThrow();
                assertThat(diagnostic).doesNotContain("private invalid input");
                assertThat(messages.list).extracting(ILoggingEvent::getFormattedMessage)
                        .anyMatch(text -> text.contains("INVALID_SNIPPET_ENV") && text.contains(diagnostic));
                assertThat(findDialog("Command Editor")).isNull();
            });
            assertThat(writes).isEmpty();
            click(picker, "Cancel");
        } finally {
            logger.detachAppender(messages);
            messages.stop();
        }
    }

    @Test
    void savesConnectionVariablesAndShowsTheWinningScope() throws Exception {
        try (var app = fixture(new LinkedBlockingQueue<>())) {
            app.select(app.profile("gateway"));
            var variables = edt(() -> {
                var tabs = field(app.frame, JTabbedPane.class);
                int index = tabs.indexOfTab("Snippet Variables");
                assertThat(index).isNotNegative();
                tabs.setSelectedIndex(index);
                return tabs.getSelectedComponent();
            });
            click(variables, "Edit Local Variables…");
            var edit = dialog("Snippet Variables");
            edt(() -> {
                button(edit, "Add").doClick(0);
                var table = field(edit, JTable.class);
                table.getCellEditor().cancelCellEditing();
                table.setValueAt("region", 0, 0);
                table.setValueAt("east", 0, 1);
            });
            click(edit, "Save");
            await(() -> !edit.isShowing() && field(variables, JTable.class).getRowCount() == 1);
            edt(() -> {
                var table = field(variables, JTable.class);
                assertThat(table.getValueAt(0, 0)).isEqualTo("region");
                assertThat(table.getValueAt(0, 1)).isEqualTo("east");
                assertThat(table.getValueAt(0, 2)).isEqualTo("Connection · Gateway");
            });
            var store = new ApplicationSettingsStore(app.settingsFile, new SettingsJsonMapper());
            assertThat(store.load().configurationTree().snippetVariables()
                    .values(Scope.connection(new ProfileIdentity("internal", "gateway")))).containsEntry("region", "east");
        }
    }

    @Test
    void editsGroupAndProfileEntriesInlineAndKeepsTheDraftOnItsProfile() throws Exception {
        try (var app = fixture(new LinkedBlockingQueue<>())) {
            var gateway = app.profile("gateway");
            app.select(gateway);
            var profileEditor = sequenceTab(app.frame);
            startNormalEntry(profileEditor, "Health check", "printf profile");
            var tree = app.factory.connectionTree;
            var groupPath = edt(() -> tree.getSelectionPath().getParentPath());
            SwingUtilities.invokeLater(() -> tree.setSelectionPath(groupPath));
            var unsaved = dialog("Unsaved Input Sequence");
            click(unsaved, "Keep Editing");
            await(() -> !unsaved.isShowing() && edt(() -> app.factory.findNode(gateway) == tree.getLastSelectedPathComponent()));
            assertThat(edt(() -> field(profileEditor, JTextArea.class).getText())).isEqualTo("printf profile");
            click(profileEditor, "Save Entry");
            await(() -> field(profileEditor, JList.class).getModel().getSize() == 1);

            edt(() -> tree.setSelectionPath(groupPath));
            var groupEditor = sequenceTab(app.frame);
            saveNormalEntry(groupEditor, "Health check", "printf group");

            var catalog = new ApplicationSettingsStore(app.settingsFile, new SettingsJsonMapper())
                    .load().configurationTree().inputSequenceCatalog();
            assertThat(catalog.entries(Scope.connection(new ProfileIdentity("internal", "gateway"))))
                    .singleElement().extracting(entry -> entry.text()).isEqualTo("printf profile");
            assertThat(catalog.entries(Scope.group(new GroupIdentity("internal", "root"))))
                    .singleElement().extracting(entry -> entry.text()).isEqualTo("printf group");
        }
    }

    @Test
    void managesTagPropertiesAndParentFromTheHierarchy() throws Exception {
        try (var app = fixture(new LinkedBlockingQueue<>())) {
            SwingUtilities.invokeLater(() -> menuItem(app.frame, "Manage Connection Tags…").doClick(0));
            var manager = dialog("Manage Connection Tags");
            addTag(manager, "Operations");
            addTag(manager, "Database");
            click(manager, "Rename or Recolor…");
            var properties = dialog("Edit Tag");
            edt(() -> field(properties, JTextField.class).setText("Database Operations"));
            click(properties, "OK");
            await(() -> selectedTag(manager).toString().equals("Database Operations"));

            click(manager, "Nest Under…");
            var choose = dialog("Set Tag Parent");
            edt(() -> {
                var combo = field(choose, JComboBox.class);
                combo.setSelectedIndex(1);
            });
            click(choose, "OK");
            click(dialog("Review Tag Move"), "Move Tag");
            await(() -> selectedTag(manager).getParent() instanceof DefaultMutableTreeNode parent
                    && "Operations".equals(parent.toString()));
            var editor = sequenceTab(manager);
            saveNormalEntry(editor, "Tag check", "printf tag");
            startNormalEntry(editor, "Discarded", "printf draft");
            click(manager, "Close");
            var unsaved = dialog("Unsaved Input Sequence");
            click(unsaved, "Keep Editing");
            await(() -> !unsaved.isShowing() && field(editor, JTextArea.class).isShowing());
            assertThat(edt(() -> field(editor, JTextArea.class).getText())).isEqualTo("printf draft");
            click(manager, "Close");
            click(dialog("Unsaved Input Sequence"), "Discard");
            await(() -> !manager.isShowing());
            var configuration = new ApplicationSettingsStore(app.settingsFile, new SettingsJsonMapper()).load().configurationTree();
            var saved = configuration.organization();
            var ids = saved.tags().stream().collect(java.util.stream.Collectors.toMap(tag -> tag.label(), tag -> tag.id()));
            assertThat(saved.views().tagParents()).containsEntry(ids.get("Database Operations"), ids.get("Operations"));
            assertThat(configuration.inputSequenceCatalog().entries(Scope.tag(ids.get("Database Operations"))))
                    .singleElement().extracting(entry -> entry.text()).isEqualTo("printf tag");
        }
    }

    private GuiWorkspaceFixture fixture(BlockingQueue<String> writes) throws Exception {
        return new GuiWorkspaceFixture(home, (p, size, listener) -> new SshShellSession() {
            @Override public SshConnectionState state() { return SshConnectionState.CONNECTED; }
            @Override public void write(byte[] bytes) { writes.add(new String(bytes, StandardCharsets.UTF_8)); }
            @Override public void resize(TerminalSize size) {}
            @Override public void close() {}
        });
    }

    private static ActiveSessionNode connected(GuiWorkspaceFixture app) throws Exception {
        app.open("gateway");
        await(() -> app.sessions().anyMatch(session -> session.coordinator().captureInputTarget().getAsBoolean()));
        return edt(() -> app.sessions().findFirst().orElseThrow());
    }

    private static void addTag(JDialog manager, String name) throws Exception {
        click(manager, "New Tag…");
        var form = dialog("New Tag");
        edt(() -> field(form, JTextField.class).setText(name));
        click(form, "OK");
        await(() -> selectedTag(manager).toString().equals(name));
    }

    private static DefaultMutableTreeNode selectedTag(JDialog manager) {
        var path = field(manager, JTree.class).getSelectionPath();
        return path == null ? new DefaultMutableTreeNode() : (DefaultMutableTreeNode) path.getLastPathComponent();
    }

    private static JDialog dialog(String title) throws Exception {
        await(() -> findDialog(title) != null);
        return edt(() -> findDialog(title));
    }

    private static JDialog findDialog(String title) {
        return Arrays.stream(Window.getWindows()).filter(JDialog.class::isInstance).map(JDialog.class::cast)
                .filter(dialog -> dialog.isShowing() && title.equals(dialog.getTitle())).findFirst().orElse(null);
    }

    private static JComboBox<?> selectSnippet(JDialog picker, String id) throws InterruptedException {
        var combo = edt(() -> children(picker).filter(JComboBox.class::isInstance).map(JComboBox.class::cast)
                .filter(box -> box.getItemCount() == 0 || box.getItemAt(0) instanceof SnippetLibrary.Entry)
                .findFirst().orElseThrow());
        await(() -> combo.isEnabled() && combo.getItemCount() > 0);
        edt(() -> {
            for (int index = 0; index < combo.getItemCount(); index++) {
                if (combo.getItemAt(index) instanceof SnippetLibrary.Entry entry && entry.key() != null
                        && entry.key().id().equals(id)) {
                    combo.setSelectedIndex(index);
                    return;
                }
            }
            throw new AssertionError("Snippet is missing: " + id);
        });
        await(() -> button(picker, "Review Snippet").isEnabled());
        return combo;
    }

    private static <T> T field(Component root, Class<T> type) {
        return children(root).filter(type::isInstance).map(type::cast).findFirst().orElseThrow();
    }

    private static Component sequenceTab(Component root) {
        return edt(() -> {
            var tabs = field(root, JTabbedPane.class);
            int index = tabs.indexOfTab("Input Sequences");
            assertThat(index).isNotNegative();
            tabs.setSelectedIndex(index);
            return tabs.getSelectedComponent();
        });
    }

    private static void startNormalEntry(Component catalog, String name, String text) {
        edt(() -> {
            button(catalog, "New").doClick(0);
            field(catalog, JTextField.class).setText(name);
            field(catalog, JTextArea.class).setText(text);
        });
    }

    private static void saveNormalEntry(Component catalog, String name, String text) throws InterruptedException {
        startNormalEntry(catalog, name, text);
        click(catalog, "Save Entry");
        await(() -> field(catalog, JList.class).getModel().getSize() == 1);
    }

    private static AbstractButton button(Component root, String title) {
        return buttons(root).filter(b -> title.equals(b.getText())).findFirst().orElseThrow();
    }

    private static void click(Component root, String title) {
        SwingUtilities.invokeLater(() -> {
            var target = button(root, title);
            assertThat(target.isShowing()).as("%s is visible", title).isTrue();
            target.doClick(0);
        });
    }

    private static AbstractButton tool(Component strip, String title) {
        return buttons(strip).filter(b -> title.equals(b.getAccessibleContext().getAccessibleName())).findFirst().orElseThrow();
    }
}
