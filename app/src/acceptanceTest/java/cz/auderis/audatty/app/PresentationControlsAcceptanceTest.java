package cz.auderis.audatty.app;

import cz.auderis.audatty.ssh.SshConnectionState;
import cz.auderis.audatty.ssh.SshShellSession;
import cz.auderis.audatty.terminal.core.TerminalSize;
import cz.auderis.audatty.terminal.swing.PresentationKeystrokeMode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.swing.JMenu;
import javax.swing.JToggleButton;
import java.nio.file.Path;

import static cz.auderis.audatty.app.GuiWorkspaceFixture.*;
import static org.assertj.core.api.Assertions.assertThat;

class PresentationControlsAcceptanceTest {
    @TempDir Path home;

    @Test
    void shouldOfferTheSamePresentationControlsWithTheSidebarHidden() throws Exception {
        try (var app = new GuiWorkspaceFixture(home, (parameters, size, listener) -> new SshShellSession() {
            @Override public SshConnectionState state() { return SshConnectionState.CONNECTED; }
            @Override public void write(byte[] bytes) {}
            @Override public void resize(TerminalSize size) {}
            @Override public void close() {}
        })) {
            app.open("gateway");
            await(() -> app.sessions().anyMatch(n -> n.status.connectionState() == SshConnectionState.CONNECTED));
            var session = edt(() -> app.sessions().findFirst().orElseThrow());
            edt(() -> menuItem(app.frame, "Presentation Mode").doClick(0));
            await(PresentationWindow::isPresenting);
            edt(() -> {
                var palette = children(app.frame).filter(JToggleButton.class::isInstance).map(JToggleButton.class::cast)
                        .filter(button -> button.isShowing() && button.getAccessibleContext().getAccessibleName() != null)
                        .toList();
                assertThat(palette).hasSizeGreaterThanOrEqualTo(3).allMatch(button -> button.isFocusable());
                edt(() -> menuItem(app.frame, "Compact Mode").doClick(0));
                assertThat(app.factory.connectionTree.isShowing()).isFalse();
                var modes = (JMenu) menuItem(app.frame, "Presentation Keystrokes");
                assertThat(modes.getItemCount()).isEqualTo(3);
                modes.getItem(2).doClick(0);
                assertThat(session.terminalPanel.presentationKeystrokeMode()).isEqualTo(PresentationKeystrokeMode.SPECIAL_AND_FOLLOWING);
                assertThat(modes.getItem(2).isSelected()).isTrue();
            });
        }
    }
}
