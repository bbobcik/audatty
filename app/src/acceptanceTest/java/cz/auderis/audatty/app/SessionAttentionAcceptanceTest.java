package cz.auderis.audatty.app;

import cz.auderis.audatty.app.session.SessionAttentionWatch.Marker;
import cz.auderis.audatty.app.gui.session.SessionTreePresentation;
import cz.auderis.audatty.ssh.SshConnectionState;
import cz.auderis.audatty.ssh.SshShellSession;
import cz.auderis.audatty.ssh.SshShellSessionEvent;
import cz.auderis.audatty.ssh.SshShellSessionListener;
import cz.auderis.audatty.terminal.core.TerminalSize;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.awt.KeyboardFocusManager;
import java.awt.event.KeyEvent;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

import static cz.auderis.audatty.app.GuiWorkspaceFixture.*;
import static org.assertj.core.api.Assertions.assertThat;

class SessionAttentionAcceptanceTest {
    @TempDir Path home;

    @Test
    void theAlertFollowsItsSessionAcrossFocusKeyboardInputAndRearming() throws Exception {
        var listeners = new ConcurrentHashMap<String, SshShellSessionListener>();
        var writes = new ConcurrentLinkedQueue<String>();
        try (var app = new GuiWorkspaceFixture(home, (parameters, size, events) -> {
            listeners.put(parameters.host(), events);
            return new SshShellSession() {
                @Override public SshConnectionState state() { return SshConnectionState.CONNECTED; }
                @Override public void write(byte[] bytes) {
                    writes.add(parameters.host() + ":" + new String(bytes, StandardCharsets.UTF_8));
                }
                @Override public void resize(TerminalSize size) {}
                @Override public void close() {}
            };
        })) {
            app.useFixturePublicKey("gateway");
            app.open("gateway");
            await(() -> app.sessions().anyMatch(node -> node.status().connectionState() == SshConnectionState.CONNECTED));
            var session = edt(() -> app.sessions().findFirst().orElseThrow());
            edt(() -> {
                var controls = buttons(session.view()).toList();
                var notify = controls.stream().filter(button -> "Notify me".equals(button.getAccessibleContext().getAccessibleName()))
                        .findFirst().orElseThrow();
                var hold = controls.stream().filter(button -> "Hold Shell".equals(button.getAccessibleContext().getAccessibleName()))
                        .findFirst().orElseThrow();
                assertThat(notify.getIcon()).isNotSameAs(hold.getIcon());
            });
            edt(() -> menuItem(app.frame, "Notify me").doClick(0));
            assertThat(edt(() -> session.coordinator().attentionWatch().armed())).isTrue();
            app.useFixturePublicKey("staging");
            app.open("staging");
            await(() -> app.sessions().filter(node -> node.status().connectionState() == SshConnectionState.CONNECTED).count() == 2);
            var other = edt(() -> app.sessions().filter(node -> node != session).findFirst().orElseThrow());
            edt(() -> app.factory.activateSession(other, true));
            await(other.terminalPanel()::isFocusOwner);
            var completion = SshShellSessionEvent.output("\u001B]99;;Done\u0007".getBytes(StandardCharsets.UTF_8));
            listeners.get("gateway.example.test").onEvent(completion);
            await(() -> session.coordinator().attentionWatch().marker() == Marker.PROMINENT);
            sendKey('x');
            await(() -> writes.contains("staging.example.test:x"));
            assertThat(edt(() -> session.coordinator().attentionWatch().marker())).isEqualTo(Marker.PROMINENT);
            var prominent = edt(() -> SessionTreePresentation.row(session));

            edt(() -> app.factory.activateSession(session, true));
            await(() -> session.terminalPanel().isFocusOwner() && session.coordinator().attentionWatch().marker() == Marker.ACKNOWLEDGED);
            var acknowledged = edt(() -> SessionTreePresentation.row(session));
            assertThat(acknowledged.warning()).isNotEqualTo(prominent.warning());
            assertThat(acknowledged.accessibleName()).contains("Acknowledged");
            sendKey('y');
            await(() -> writes.contains("gateway.example.test:y"));
            await(() -> session.coordinator().attentionWatch().marker() == Marker.NONE);

            edt(() -> menuItem(app.frame, "Notify me").doClick(0));
            edt(() -> children(app.frame).filter(javax.swing.JTree.class::isInstance)
                    .findFirst().orElseThrow().requestFocusInWindow());
            await(app.factory.connectionTree::isFocusOwner);
            listeners.get("gateway.example.test").onEvent(completion);
            await(() -> session.coordinator().attentionWatch().marker() == Marker.PROMINENT);
            edt(() -> menuItem(app.frame, "Notify me").doClick(0));
            assertThat(edt(() -> session.coordinator().attentionWatch().marker())).isEqualTo(Marker.NONE);
            assertThat(edt(() -> session.coordinator().attentionWatch().armed())).isTrue();
        }
    }

    private static void sendKey(char value) {
        edt(() -> {
            var manager = KeyboardFocusManager.getCurrentKeyboardFocusManager();
            var owner = manager.getFocusOwner();
            manager.redispatchEvent(owner, new KeyEvent(owner, KeyEvent.KEY_TYPED, System.currentTimeMillis(),
                    0, KeyEvent.VK_UNDEFINED, value));
        });
    }
}
