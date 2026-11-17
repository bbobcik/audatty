package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.connection.ServerNode;
import cz.auderis.audatty.ssh.SshConnectionState;
import cz.auderis.audatty.ssh.SshShellSession;
import cz.auderis.audatty.terminal.core.TerminalSize;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import javax.swing.JRadioButton;
import javax.swing.JLabel;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.TreePath;
import java.awt.event.ActionEvent;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.concurrent.atomic.AtomicInteger;

import static cz.auderis.audatty.app.GuiWorkspaceFixture.*;
import static org.assertj.core.api.Assertions.assertThat;

class TemporaryConnectionAcceptanceTest {
    @TempDir Path home;

    @ParameterizedTest
    @ValueSource(strings = {"Cancel", "Save Profile"})
    void shouldSaveTheTemporaryEndpointWithoutReopeningItsSession(String choice) throws Exception {
        var openCount = new AtomicInteger();
        try (var app = new GuiWorkspaceFixture(home, (parameters, size, listener) -> {
            openCount.incrementAndGet();
            return new SshShellSession() {
                @Override public SshConnectionState state() { return SshConnectionState.CONNECTED; }
                @Override public void write(byte[] bytes) {}
                @Override public void resize(TerminalSize size) {}
                @Override public void close() {}
            };
        })) {
            SwingUtilities.invokeLater(() -> menuItem(app.frame, "New Connection…").doClick(0));
            var connect = app.dialog("Connect");
            edt(() -> {
                var fields = children(connect).filter(JTextField.class::isInstance).map(JTextField.class::cast).toList();
                fields.get(0).setText("temporary.example.test");
                fields.get(1).setText("22");
                fields.get(2).setText("operator");
                children(connect).filter(JRadioButton.class::isInstance).map(JRadioButton.class::cast)
                        .filter(method -> "Keyboard-interactive".equals(method.getText())).findFirst().orElseThrow().doClick(0);
            });
            app.answer(connect, "Connect");
            await(() -> app.sessions().anyMatch(session -> session.status().connectionState() == SshConnectionState.CONNECTED));
            var session = edt(() -> app.sessions().findFirst().orElseThrow());
            edt(() -> {
                var tree = app.factory.connectionTree;
                var row = (DefaultMutableTreeNode) app.factory.findNode(session).getParent();
                assertThat(((ServerNode) row.getUserObject()).isTemporary()).isTrue();
                tree.setSelectionPath(new TreePath(row.getPath()));
                tree.getActionMap().get("activate-row").actionPerformed(new ActionEvent(tree, 0, "activate-row"));
                assertThat(children(app.frame).filter(JLabel.class::isInstance).map(JLabel.class::cast)
                        .map(JLabel::getText)).contains("Temporary connection");
            });
            byte[] baseline = Files.readAllBytes(app.settingsFile);
            app.clickLater("Save as Profile…");
            var review = app.dialog("Save as Profile");
            edt(() -> children(review).filter(JTextField.class::isInstance).map(JTextField.class::cast)
                    .findFirst().orElseThrow().setText("Saved temporary"));
            app.answer(review, choice);
            await(() -> !review.isShowing());
            if (choice.equals("Save Profile")) {
                await(() -> Collections.list(((DefaultMutableTreeNode) app.factory.connectionTree.getModel().getRoot()).preorderEnumeration())
                        .stream().map(DefaultMutableTreeNode.class::cast).map(DefaultMutableTreeNode::getUserObject)
                        .anyMatch(value -> value instanceof ServerNode server && server.persisted()
                                && "Saved temporary".equals(server.profile().name()) && "temporary.example.test".equals(server.profile().host())));
                assertThat(Files.readString(app.settingsFile)).contains("Saved temporary");
            } else {
                assertThat(Files.readAllBytes(app.settingsFile)).isEqualTo(baseline);
            }
            assertThat(openCount.get()).isEqualTo(1);
            assertThat(edt(() -> app.sessions().findFirst().orElseThrow())).isSameAs(session);
        }
    }
}
