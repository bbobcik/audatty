package cz.auderis.audatty.app;

import cz.auderis.audatty.app.mcp.AppMcpProfileAuthority;
import cz.auderis.audatty.mcp.api.McpClientIdentity;
import cz.auderis.audatty.mcp.api.McpStagedCommand;
import cz.auderis.audatty.settings.McpAccessPreset;
import cz.auderis.audatty.ssh.hostkey.HostKeyIdentity;
import cz.auderis.audatty.ssh.hostkey.HostKeyVerificationResult;
import cz.auderis.audatty.ssh.hostkey.HostKeyVerificationStatus;
import cz.auderis.audatty.ssh.SshConnectionBinding;
import cz.auderis.audatty.ssh.SshConnectionState;
import cz.auderis.audatty.ssh.SshConnectionPurpose;
import cz.auderis.audatty.ssh.SshShellSession;
import cz.auderis.audatty.terminal.core.TerminalSize;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.swing.JTextArea;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.KeyPairGenerator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import static cz.auderis.audatty.app.GuiWorkspaceFixture.*;
import static org.assertj.core.api.Assertions.assertThat;

class McpStagedCommandAcceptanceTest {
    @TempDir Path home;

    @Test
    void stagesLocallyAndSendsTheReviewedCommandToTheOriginalTab() throws Exception {
        var sent = new CopyOnWriteArrayList<String>();
        var releaseWrite = new java.util.concurrent.CountDownLatch(1);
        var keyPair = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
        try (var app = new GuiWorkspaceFixture(home, (parameters, size, listener) -> new SshShellSession() {
            @Override public SshConnectionState state() { return SshConnectionState.CONNECTED; }
            @Override public void write(byte[] bytes) throws java.io.IOException {
                try {
                    if (!releaseWrite.await(3, java.util.concurrent.TimeUnit.SECONDS)) throw new java.io.IOException("Test writer blocked");
                } catch (InterruptedException failure) {
                    Thread.currentThread().interrupt();
                    throw new java.io.IOException(failure);
                }
                sent.add(parameters.host() + ":" + new String(bytes, StandardCharsets.UTF_8));
            }
            @Override public void resize(TerminalSize size) {}
            @Override public void close() {}
            @Override public Optional<SshConnectionBinding> connectionBinding() {
                var key = HostKeyIdentity.fromPublicKey(parameters.host(), parameters.port(), keyPair.getPublic());
                return Optional.of(new SshConnectionBinding(UUID.randomUUID(), SshConnectionPurpose.SHELL,
                        parameters.host(), parameters.port(), parameters.username(),
                        InetSocketAddress.createUnresolved(parameters.host(), parameters.port()),
                        HostKeyVerificationResult.accepted(key, HostKeyVerificationStatus.KNOWN_MATCH),
                        List.of(new SshConnectionBinding.Hop(parameters.host(), parameters.port(),
                                parameters.username(), key.keyDetails().fingerprint())), ""));
            }
        })) {
            app.open("gateway");
            await(() -> app.sessions().anyMatch(node -> node.status().connectionState() == SshConnectionState.CONNECTED));
            var session = edt(() -> app.sessions().findFirst().orElseThrow());
            var agent = new McpClientIdentity("test agent", true, () -> true);
            var registry = app.factory.mcpSessionRegistry;
            registry.replaceProfiles(Map.of("gateway", new AppMcpProfileAuthority.Target(
                    "internal", "gateway.example.test", 22, "operator", McpAccessPreset.CONTROL_AND_PROBES)));
            registry.register(session.id(), "gateway", session.title(), "gateway.example.test", 22, "operator");
            registry.updateTerminalInputTarget(session.id(), session.coordinator());
            assertThat(registry.requestControl(session.id(), agent).granted()).isTrue();
            edt(() -> session.terminalPanel().acceptOutput("\u001B]133;A\u0007$ \u001B]133;B\u0007"
                    .getBytes(StandardCharsets.UTF_8)));

            var result = cz.auderis.audatty.app.mcp.McpFixtureAccess.stage(registry, new McpStagedCommand.Request(session.id(), "printf planned", null), agent);
            assertThat(result.status()).isEqualTo(McpStagedCommand.Status.STAGED);
            assertThat(sent).isEmpty();
            var editor = app.dialog("Review Agent Command");
            app.open("staging");
            edt(() -> children(editor).filter(JTextArea.class::isInstance).map(JTextArea.class::cast)
                    .findFirst().orElseThrow().setText("printf reviewed"));
            app.answer(editor, "Run Reviewed Command");
            try {
                await(() -> cz.auderis.audatty.app.mcp.McpFixtureAccess.staged(registry).read(result.proposalId(), agent).status()
                        == McpStagedCommand.Status.QUEUED);
            } finally {
                releaseWrite.countDown();
            }
            await(() -> cz.auderis.audatty.app.mcp.McpFixtureAccess.staged(registry).read(result.proposalId(), agent).status()
                    == McpStagedCommand.Status.SUBMITTED);
            assertThat(sent).containsExactly("gateway.example.test:printf reviewed\r");
            await(() -> children(editor).filter(javax.swing.JLabel.class::isInstance).map(javax.swing.JLabel.class::cast)
                    .anyMatch(label -> "Command sent.".equals(label.getText())));
        }
    }
}
