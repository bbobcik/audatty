package cz.auderis.audatty.app;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import javax.swing.JEditorPane;
import javax.swing.JFrame;
import javax.swing.JList;
import javax.swing.JTextField;
import javax.swing.JTree;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dialog;
import java.awt.Window;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

import static cz.auderis.audatty.app.GuiWorkspaceFixture.*;
import static org.assertj.core.api.Assertions.assertThat;

class HelpWindowAcceptanceTest {
    @TempDir Path home;

    @Test
    void opensOneWindowThatSearchesAndClosesWithTheApplication() throws Exception {
        JFrame[] help = new JFrame[1];
        try (var app = new GuiWorkspaceFixture(home, (_, _, _) -> {
            throw new AssertionError("No connection is needed");
        })) {
            edt(() -> menuItem(app.frame, "Audatty Help").doClick());
            edt(() -> {
                help[0] = helpWindows().getFirst();
                assertThat(help[0].getModalExclusionType()).isEqualTo(Dialog.ModalExclusionType.APPLICATION_EXCLUDE);
                assertThat(page(help[0]).getAccessibleContext().getAccessibleName()).isEqualTo("Contents");
                var search = components(help[0]).filter(JTextField.class::isInstance).map(JTextField.class::cast)
                        .filter(field -> "Search help".equals(field.getAccessibleContext().getAccessibleName())).findFirst().orElseThrow();
                search.setText("host key");
                search.postActionEvent();
                assertThat(help[0].getTitle()).endsWith(" – Audatty Help").isNotEqualTo("Audatty Help");
            });
            edt(() -> menuItem(app.frame, "Audatty Help").doClick());
            edt(() -> {
                assertThat(helpWindows()).hasSize(1);
                assertThat(page(help[0]).getAccessibleContext().getAccessibleName()).isEqualTo("Contents");
            });
        }
        edt(() -> assertThat(help[0].isDisplayable()).isFalse());
    }

    @ParameterizedTest
    @ValueSource(strings = {"page", "contents", "button"})
    void readsTopicsInTheOrderOfTheContents(String source) throws Exception {
        var topics = cz.auderis.audatty.app.help.HelpLibrary.load().sections().stream()
                .flatMap(section -> section.topics().stream()).toList();
        try (var app = new GuiWorkspaceFixture(home, (_, _, _) -> {
            throw new AssertionError("No connection is needed");
        })) {
            edt(() -> menuItem(app.frame, "Audatty Help").doClick());
            edt(() -> {
                var help = helpWindows().getFirst();
                var page = page(help);
                Component tree = components(help).filter(JTree.class::isInstance).findFirst().orElseThrow();
                Component focused = source.equals("contents") ? tree : page;
                var previous = buttons(help).filter(button -> "Previous Topic".equals(button.getText())).findFirst().orElseThrow();
                var next = buttons(help).filter(button -> "Next Topic".equals(button.getText())).findFirst().orElseThrow();
                Runnable forth = source.equals("button") ? () -> next.doClick(0)
                        : () -> press(focused, KeyEvent.VK_RIGHT, InputEvent.CTRL_DOWN_MASK);
                Runnable back = source.equals("button") ? () -> previous.doClick(0)
                        : () -> press(focused, KeyEvent.VK_LEFT, InputEvent.CTRL_DOWN_MASK);
                assertThat(previous.isEnabled()).isFalse();
                forth.run();
                forth.run();
                assertThat(page.getAccessibleContext().getAccessibleName()).isEqualTo(topics.get(1).title());
                back.run();
                assertThat(page.getAccessibleContext().getAccessibleName()).isEqualTo(topics.getFirst().title());
                back.run();
                assertThat(page.getAccessibleContext().getAccessibleName()).isEqualTo("Contents");
                for (int step = 0; step < topics.size(); step++) forth.run();
                assertThat(page.getAccessibleContext().getAccessibleName()).isEqualTo(topics.getLast().title());
                assertThat(next.isEnabled()).isFalse();
                help.dispose();
            });
        }
    }

    @ParameterizedTest
    @CsvSource(textBlock = """
            EDIT_WRITE_FAILED, A change is not saved
            NO_TAGS, Tags and tag relationships
            SESSION_MOVE_FAILED,
            """)
    void offersHelpOnAnErrorWhoseRecoveryIsDocumented(String reason, String topic) throws Exception {
        try (var app = new GuiWorkspaceFixture(home, (_, _, _) -> {
            throw new AssertionError("No connection is needed");
        })) {
            javax.swing.SwingUtilities.invokeLater(() -> DesktopConnectionBindings.showProblem(
                    org.slf4j.LoggerFactory.getLogger(getClass()), app.frame, "Test operation", reason, "Do this next."));
            var message = app.dialog("Test operation");
            var help = edt(() -> buttons(message).filter(button -> "Help".equals(button.getText())).findFirst());

            assertThat(help.isPresent()).isEqualTo(topic != null);
            if (topic != null) {
                edt(() -> help.orElseThrow().doClick(0));
                await(() -> shows(topic));
                edt(() -> helpWindows().getFirst().dispose());
            }
            edt(message::dispose);
        }
    }

    @Test
    void searchesAndOpensATopicFromOmniCommand() throws Exception {
        try (var app = new GuiWorkspaceFixture(home, (_, _, _) -> {
            throw new AssertionError("No connection is needed");
        })) {
            javax.swing.SwingUtilities.invokeLater(() -> menuItem(app.frame, "Omni-command…").doClick(0));
            var palette = app.dialog("Omni-command");
            var query = edt(() -> components(palette).filter(JTextField.class::isInstance).map(JTextField.class::cast).findFirst().orElseThrow());
            await(query::isFocusOwner);
            edt(() -> query.setText("?changed host key"));
            assertThat(edt(() -> suggestions(palette).getModel().getSize())).isPositive();
            String first = edt(() -> ((OmniCommandDialog.Item) suggestions(palette).getSelectedValue()).name());
            assertThat(first).containsIgnoringCase("host key");
            edt(() -> {
                press(query, KeyEvent.VK_ENTER, 0);
                query.dispatchEvent(new KeyEvent(query, KeyEvent.KEY_RELEASED, System.currentTimeMillis(), 0, KeyEvent.VK_ENTER, KeyEvent.CHAR_UNDEFINED));
            });
            await(() -> !palette.isShowing() && shows(first));
        }
    }

    private static JList<?> suggestions(Container dialog) {
        return components(dialog).filter(JList.class::isInstance).map(component -> (JList<?>) component).findFirst().orElseThrow();
    }

    @Test
    void namesEveryCommandThatAPageRefersTo() throws Exception {
        var library = cz.auderis.audatty.app.help.HelpLibrary.load();
        try (var app = new GuiWorkspaceFixture(home, (_, _, _) -> {
            throw new AssertionError("No connection is needed");
        })) {
            var unknown = new java.util.ArrayList<String>();
            for (var section : library.sections()) {
                for (var topic : section.topics()) {
                    String html = library.html(topic.id());
                    edt(() -> {
                        new cz.auderis.audatty.app.gui.help.MenuHelpReferences(app.frame.getJMenuBar())
                                .resolve(html, command -> unknown.add(topic.id() + " " + command));
                    });
                }
            }
            assertThat(unknown).isEmpty();
        }
    }

    @Test
    void opensTheTopicOfAModalDialogAndOfTheTerminal() throws Exception {
        try (var app = new GuiWorkspaceFixture(home, (_, _, _) -> new cz.auderis.audatty.ssh.SshShellSession() {
            @Override public cz.auderis.audatty.ssh.SshConnectionState state() { return cz.auderis.audatty.ssh.SshConnectionState.CONNECTED; }
            @Override public void write(byte[] bytes) { }
            @Override public void resize(cz.auderis.audatty.terminal.core.TerminalSize size) { }
            @Override public void close() { }
        })) {
            javax.swing.SwingUtilities.invokeLater(() -> menuItem(app.frame, "New Connection…").doClick(0));
            var connect = app.dialog("Connect");
            await(() -> connect.getMostRecentFocusOwner() != null && connect.getMostRecentFocusOwner().isFocusOwner());
            edt(() -> press(connect.getMostRecentFocusOwner(), KeyEvent.VK_F1, 0));
            await(() -> shows("Make your first connection"));
            edt(() -> helpWindows().getFirst().dispose());
            edt(() -> buttons(connect).filter(button -> "Help".equals(button.getText())).findFirst().orElseThrow().doClick(0));
            await(() -> shows("Make your first connection"));
            edt(() -> {
                helpWindows().getFirst().dispose();
                connect.dispose();
            });

            app.open("gateway");
            await(() -> app.sessions().anyMatch(
                    session -> session.status().connectionState() == cz.auderis.audatty.ssh.SshConnectionState.CONNECTED));
            var terminal = edt(() -> app.sessions().findFirst().orElseThrow().terminalPanel());
            edt(() -> {
                app.frame.toFront();
                terminal.requestFocusInWindow();
            });
            await(terminal::isFocusOwner);
            edt(() -> {
                press(terminal, KeyEvent.VK_F1, 0);
                assertThat(helpWindows()).isEmpty();
                press(terminal, KeyEvent.VK_H, InputEvent.CTRL_DOWN_MASK | InputEvent.SHIFT_DOWN_MASK);
            });
            await(() -> shows("Special keys and Hold Shell"));
        }
    }

    private static void press(Component target, int key, int modifiers) {
        target.dispatchEvent(new KeyEvent(target, KeyEvent.KEY_PRESSED, System.currentTimeMillis(), modifiers, key,
                KeyEvent.CHAR_UNDEFINED));
    }

    private static boolean shows(String title) {
        return helpWindows().stream().anyMatch(window -> title.equals(page(window).getAccessibleContext().getAccessibleName()));
    }

    private static List<JFrame> helpWindows() {
        return Arrays.stream(Window.getWindows()).filter(JFrame.class::isInstance).map(JFrame.class::cast)
                .filter(frame -> frame.isShowing() && frame.getTitle().endsWith("Audatty Help")).toList();
    }

    private static JEditorPane page(JFrame window) {
        return components(window).filter(JEditorPane.class::isInstance).map(JEditorPane.class::cast).findFirst().orElseThrow();
    }

    private static Stream<Component> components(Container container) {
        return Arrays.stream(container.getComponents()).flatMap(child ->
                child instanceof Container nested ? Stream.concat(Stream.of(child), components(nested)) : Stream.of(child));
    }
}
