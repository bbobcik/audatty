package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.shell.KeyboardShortcuts;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.swing.JComponent;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.TreePath;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.nio.file.Path;
import java.util.Arrays;

import static cz.auderis.audatty.app.GuiWorkspaceFixture.*;
import static org.assertj.core.api.Assertions.assertThat;

class MenuGuidanceAcceptanceTest {
    @TempDir Path home;

    @Test
    void listsEveryShortcutBoundToTheMainWindow() throws Exception {
        try (var app = new GuiWorkspaceFixture(home, (_, _, _) -> {
            throw new AssertionError("No connection is needed");
        })) {
            edt(() -> {
                var listed = KeyboardShortcuts.shortcuts(app.frame.getJMenuBar()).values().stream()
                        .flatMap(java.util.List::stream).map(KeyboardShortcuts.Shortcut::keys).toList();
                int mask = InputEvent.CTRL_DOWN_MASK | InputEvent.SHIFT_DOWN_MASK;
                var bound = Arrays.stream(app.frame.getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).allKeys())
                        .filter(stroke -> (stroke.getModifiers() & mask) == mask)
                        .map(stroke -> InputEvent.getModifiersExText(mask) + "+" + KeyEvent.getKeyText(stroke.getKeyCode())).toList();
                assertThat(bound).hasSizeGreaterThan(14);
                assertThat(listed).containsAll(bound).contains(InputEvent.getModifiersExText(InputEvent.CTRL_DOWN_MASK) + "+,");
            });
        }
    }

    @Test
    void disablesProfileAndGroupCommandsThatNeedAnotherSelection() throws Exception {
        try (var app = new GuiWorkspaceFixture(home, (_, _, _) -> {
            throw new AssertionError("No connection is needed");
        })) {
            app.select(app.profile("gateway"));
            edt(() -> {
                assertThat(menuItem(app.frame, "Set Profile Environment…").isEnabled()).isTrue();
                assertThat(menuItem(app.frame, "Move to Group…").isEnabled()).isTrue();
                assertThat(menuItem(app.frame, "Connection Probes…").isEnabled()).isTrue();
                assertThat(menuItem(app.frame, "Rename Group…").isEnabled()).isFalse();
                assertThat(menuItem(app.frame, "Rename Group…").getToolTipText()).isEqualTo("Select a local group below Connections.");
            });
            edt(() -> app.factory.connectionTree.setSelectionPath(
                    new TreePath(((DefaultMutableTreeNode) app.factory.connectionTree.getModel().getRoot()).getPath())));
            edt(() -> {
                assertThat(menuItem(app.frame, "Set Profile Environment…").isEnabled()).isFalse();
                assertThat(menuItem(app.frame, "Move to Group…").isEnabled()).isFalse();
                assertThat(menuItem(app.frame, "Connection Probes…").isEnabled()).isFalse();
                assertThat(menuItem(app.frame, "Named Tunnels…").isEnabled()).isTrue();
                assertThat(app.factory.connectionTree.getAccessibleContext().getAccessibleName()).isEqualTo("Connections");
            });
        }
    }
}
