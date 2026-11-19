package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.session.SessionInspector;

import cz.auderis.audatty.app.gui.dialog.FixedWidthFonts;
import cz.auderis.audatty.app.mcp.AppMcpSessionLifecycleService;
import cz.auderis.audatty.app.semantic.DefaultSessionSemanticModel;
import cz.auderis.audatty.app.semantic.SessionCurrentDirectory;
import cz.auderis.audatty.app.semantic.SessionIdentity;
import cz.auderis.audatty.ssh.SshConnectionState;
import cz.auderis.audatty.ssh.SshProtocolDetails;
import cz.auderis.audatty.ssh.SshShellSession;
import cz.auderis.audatty.terminal.core.TerminalSize;
import cz.auderis.audatty.terminal.core.TerminalSemanticEvent;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.swing.JTextArea;
import java.awt.KeyboardFocusManager;
import java.net.UnknownHostException;
import java.nio.file.Path;
import java.util.Optional;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static cz.auderis.audatty.app.GuiWorkspaceFixture.*;
import static org.assertj.core.api.Assertions.assertThat;

class SessionDiagnosticsAcceptanceTest {
    @TempDir Path home;

    @Test
    void offersTheShellDirectoryWhenTheOscHostNameDiffersFromTheSshDestination() {
        edt(() -> {
            var source = new DefaultSessionSemanticModel();
            source.recordIdentity(new SessionIdentity("session", "profile", "Gateway", "192.0.2.1", 22, "operator"));
            source.setRemoteHost("192.0.2.1");
            source.recordConnectionState("CONNECTED");
            source.acceptTerminalEvent(TerminalSemanticEvent.currentDirectory(43,
                    "file://server.internal/home/operator", "server.internal", "/home/operator"));
            var chosen = new AtomicReference<SessionCurrentDirectory>();
            var ssh = new SshProtocolDetails("SSH-2.0-OpenSSH", Map.of("Key exchange", "curve25519-sha256"), List.of("ext-info-s"));
            var inspector = SessionInspector.create(null, "Gateway", source, () -> Optional.of(ssh), Optional::empty, () -> {}, chosen::set,
                    FixedWidthFonts.defaultFont(14));
            try {
                var text = children(inspector).filter(JTextArea.class::isInstance).map(JTextArea.class::cast)
                        .map(JTextArea::getText).toList();
                assertThat(text).anySatisfy(summary -> assertThat(summary).contains("Shell observations", "/home/operator")
                        .doesNotContain("host mismatch", "unavailable for SFTP"));
                assertThat(text).anySatisfy(diagnostic -> assertThat(diagnostic).contains("Announced host: server.internal",
                        "SSH destination: 192.0.2.1", "Announced host differs from SSH destination: true",
                        "SSH-2.0-OpenSSH", "curve25519-sha256", "ext-info-s"));
                var review = buttons(inspector).filter(button -> "Review SFTP Directory".equals(button.getText()))
                        .findFirst().orElseThrow();
                assertThat(review.isEnabled()).isTrue();
                review.doClick(0);
                assertThat(chosen.get().path()).isEqualTo("/home/operator");
            } finally {
                inspector.dispose();
            }
        });
    }

    @Test
    void shouldAttributeBackgroundFailureWithoutMovingKeyboardFocus() throws Exception {
        var calls = new AtomicInteger();
        try (var app = new GuiWorkspaceFixture(home, (parameters, size, listener) -> {
            if (calls.incrementAndGet() > 1) throw new UnknownHostException("private fixture detail");
            return new SshShellSession() {
                @Override public SshConnectionState state() { return SshConnectionState.CONNECTED; }
                @Override public void write(byte[] bytes) { }
                @Override public void resize(TerminalSize size) { }
                @Override public void close() { }
            };
        })) {
            app.open("gateway");
            await(() -> app.sessions().anyMatch(n -> n.status().connectionState() == SshConnectionState.CONNECTED));
            var first = edt(() -> app.sessions().findFirst().orElseThrow());
            edt(() -> {
                app.frame.toFront();
                first.terminalPanel().requestFocusInWindow();
            });
            await(() -> KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner() == first.terminalPanel());
            edt(() -> app.factory.sessionLifecycleDelegate(app.frame)
                    .run(AppMcpSessionLifecycleService.Action.OPEN, "gateway", "", () -> true));
            var notification = app.dialog("Gateway #2 · Network Failure");
            assertThat(edt(() -> children(notification).filter(JTextArea.class::isInstance).map(JTextArea.class::cast)
                    .findFirst().orElseThrow().getText())).contains("Gateway #2", "Check the profile's host name, DNS")
                    .doesNotContain("private fixture detail");
            assertThat(edt(() -> KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner()))
                    .isSameAs(first.terminalPanel());
        }
    }
}
