package cz.auderis.audatty.app;

import cz.auderis.audatty.ssh.SshConnectionState;
import cz.auderis.audatty.ssh.SshShellSession;
import cz.auderis.audatty.terminal.core.TerminalSize;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;

import static cz.auderis.audatty.app.GuiWorkspaceFixture.*;
import static org.assertj.core.api.Assertions.assertThat;

class SessionToolActionAcceptanceTest {
    @TempDir Path home;

    @Test
    void shouldDisableEditorSendAfterAttemptReplacementUntilExplicitRetarget() throws Exception {
        var attempts = new AtomicInteger();
        try (var app = new GuiWorkspaceFixture(home, (parameters, size, listener) -> {
            attempts.incrementAndGet();
            return new SshShellSession() {
                @Override public SshConnectionState state() { return SshConnectionState.CONNECTED; }
                @Override public void write(byte[] bytes) { }
                @Override public void resize(TerminalSize size) { }
                @Override public void close() { }
            };
        })) {
            edt(() -> {
                var profile = app.profile("gateway").profile;
                app.profile("gateway").profile(new cz.auderis.audatty.settings.SavedServerProfile(profile.id(), profile.name(),
                        profile.host(), profile.port(), profile.username(),
                        cz.auderis.audatty.settings.SavedServerAuthentication.PUBLIC_KEY, "fixture-key", "",
                        profile.terminalPreferences()));
            });
            app.open("gateway");
            await(() -> app.sessions().anyMatch(node -> node.status.connectionState() == SshConnectionState.CONNECTED));
            var shell = edt(() -> app.sessions().findFirst().orElseThrow());
            SwingUtilities.invokeLater(() -> menuItem(app.frame, "Command Editor").doClick(0));
            var editor = app.dialog("Command Editor");
            edt(() -> children(editor).filter(JTextArea.class::isInstance).map(JTextArea.class::cast)
                    .findFirst().orElseThrow().setText("fixture line"));
            assertThat(edt(() -> buttons(editor).filter(button -> button.getText().startsWith("Send"))
                    .allMatch(button -> button.isEnabled()))).isTrue();
            edt(() -> app.factory.reconnectSession(shell, () -> true));
            await(() -> attempts.get() == 2 && shell.status.connectionState() == SshConnectionState.CONNECTED);
            assertThat(edt(() -> buttons(editor).filter(button -> button.getText().startsWith("Send"))
                    .noneMatch(button -> button.isEnabled()))).isTrue();
            app.answer(editor, "Use Selected Session");
            await(() -> buttons(editor).filter(button -> button.getText().startsWith("Send")).allMatch(button -> button.isEnabled()));
        }
    }
}
