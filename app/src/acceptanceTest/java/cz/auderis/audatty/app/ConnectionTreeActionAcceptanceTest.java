package cz.auderis.audatty.app;

import cz.auderis.audatty.ssh.SshConnectionState;
import cz.auderis.audatty.ssh.SshShellSession;
import cz.auderis.audatty.terminal.core.TerminalSize;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import javax.swing.JMenuItem;
import javax.swing.JPopupMenu;
import javax.swing.JTextField;
import javax.swing.MenuSelectionManager;
import javax.swing.SwingUtilities;
import javax.swing.tree.TreePath;
import java.awt.event.ActionEvent;
import java.awt.event.MouseEvent;
import java.nio.file.Path;
import java.util.concurrent.ConcurrentLinkedQueue;

import static cz.auderis.audatty.app.GuiWorkspaceFixture.*;
import static org.assertj.core.api.Assertions.assertThat;

class ConnectionTreeActionAcceptanceTest {
    @TempDir Path home;

    @ParameterizedTest
    @ValueSource(strings = {"Enter", "Profile button", "Row popup", "Stale row"})
    void shouldReviewTheExactProfileFromEveryLaunchSurface(String surface) throws Exception {
        var connected = new ConcurrentLinkedQueue<String>();
        try (var app = new GuiWorkspaceFixture(home, (parameters, size, listener) -> {
            connected.add(parameters.host());
            return new SshShellSession() {
                @Override public SshConnectionState state() { return SshConnectionState.CONNECTED; }
                @Override public void write(byte[] bytes) {}
                @Override public void resize(TerminalSize size) {}
                @Override public void close() {}
            };
        })) {
            app.select(edt(() -> app.profile(surface.equals("Row popup") ? "gateway" : "staging")));
            SwingUtilities.invokeLater(() -> {
                var tree = app.factory.connectionTree;
                switch (surface) {
                    case "Enter", "Stale row" -> tree.getActionMap().get("activate-row")
                            .actionPerformed(new ActionEvent(tree, 0, "activate-row"));
                    case "Profile button" -> buttons(app.frame).filter(button -> "Open Session…".equals(button.getText()))
                            .findFirst().orElseThrow().doClick(0);
                    default -> {
                        var target = new TreePath(app.factory.findNode(app.profile("staging")).getPath());
                        var bounds = tree.getPathBounds(target);
                        var click = new MouseEvent(tree, MouseEvent.MOUSE_RELEASED, System.currentTimeMillis(), 0,
                                bounds.x + 4, bounds.y + 4, 1, true, MouseEvent.BUTTON3);
                        tree.dispatchEvent(click);
                        var popup = (JPopupMenu) MenuSelectionManager.defaultManager().getSelectedPath()[0];
                        children(popup).filter(JMenuItem.class::isInstance).map(JMenuItem.class::cast)
                                .filter(item -> "Open Session…".equals(item.getText())).findFirst().orElseThrow().doClick(0);
                        popup.setVisible(false);
                    }
                }
            });
            var review = app.dialog("Open Saved Connection");
            assertThat(edt(() -> children(review).filter(JTextField.class::isInstance).map(JTextField.class::cast)
                    .findFirst().orElseThrow().getText())).isEqualTo("operator@staging.example.test:22");
            assertThat(connected).isEmpty();
            if (surface.equals("Stale row")) {
                app.replaceFixtureHost("staging");
                app.answer(review, "Connect");
                app.answer(app.dialog("Open saved connection"), "OK");
                assertThat(connected).isEmpty();
                return;
            }
            app.answer(review, "Connect");
            await(() -> connected.contains("staging.example.test"));
            assertThat(connected).containsExactly("staging.example.test");
        }
    }
}
