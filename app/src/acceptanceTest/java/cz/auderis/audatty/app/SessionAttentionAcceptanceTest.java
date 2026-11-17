package cz.auderis.audatty.app;

import cz.auderis.audatty.app.session.SessionAttentionWatch.Marker;
import cz.auderis.audatty.ssh.SshConnectionState;
import cz.auderis.audatty.ssh.SshShellSession;
import cz.auderis.audatty.ssh.SshShellSessionEvent;
import cz.auderis.audatty.ssh.SshShellSessionListener;
import cz.auderis.audatty.terminal.core.TerminalSize;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicReference;

import static cz.auderis.audatty.app.GuiWorkspaceFixture.*;
import static org.assertj.core.api.Assertions.assertThat;

class SessionAttentionAcceptanceTest {
    @TempDir Path home;

    @Test
    void menuArmsTheSessionAndRearmingClearsItsAttentionMarker() throws Exception {
        var listener = new AtomicReference<SshShellSessionListener>();
        try (var app = new GuiWorkspaceFixture(home, (parameters, size, events) -> {
            listener.set(events);
            return new SshShellSession() {
                @Override public SshConnectionState state() { return SshConnectionState.CONNECTED; }
                @Override public void write(byte[] bytes) {}
                @Override public void resize(TerminalSize size) {}
                @Override public void close() {}
            };
        })) {
            app.useFixturePublicKey("gateway");
            app.open("gateway");
            await(() -> app.sessions().anyMatch(node -> node.status().connectionState() == SshConnectionState.CONNECTED));
            var session = edt(() -> app.sessions().findFirst().orElseThrow());
            edt(() -> menuItem(app.frame, "Notify me").doClick(0));
            assertThat(edt(() -> session.coordinator().attentionWatch().armed())).isTrue();
            edt(() -> children(app.frame).filter(javax.swing.JTree.class::isInstance)
                    .findFirst().orElseThrow().requestFocusInWindow());
            listener.get().onEvent(SshShellSessionEvent.output("\u001B]99;;Done\u0007".getBytes(StandardCharsets.UTF_8)));
            await(() -> session.coordinator().attentionWatch().marker() == Marker.PROMINENT);
            edt(() -> menuItem(app.frame, "Notify me").doClick(0));
            assertThat(edt(() -> session.coordinator().attentionWatch().marker())).isEqualTo(Marker.NONE);
            assertThat(edt(() -> session.coordinator().attentionWatch().armed())).isTrue();
        }
    }
}
