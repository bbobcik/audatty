package cz.auderis.audatty.app;

import cz.auderis.audatty.app.mcp.AppMcpAuthorityFixture;
import cz.auderis.audatty.app.mcp.AppMcpSessionRegistry;
import cz.auderis.audatty.app.session.SessionAcceptanceFixture;
import cz.auderis.audatty.app.session.McpTerminalInputTarget;
import cz.auderis.audatty.app.session.TerminalSessionCoordinator;
import cz.auderis.audatty.app.sftp.SftpTransferActivity;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.inject.Guice;
import cz.auderis.audatty.mcp.api.McpRuntime;
import cz.auderis.audatty.mcp.api.McpRuntimeState;
import cz.auderis.audatty.settings.McpAccessPreset;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.io.TempDir;

import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;

import static org.assertj.core.api.Assertions.assertThat;

class McpTriageProtocolAcceptanceTest {
    @TempDir Path directory;
    private final ObjectMapper json = new ObjectMapper();

    private boolean modern;

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void reviewedProfileBlocksEachDirectInputThroughTheHttpRegistry(boolean modern) throws Exception {
        this.modern = modern;
        int port;
        try (var socket = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            port = socket.getLocalPort();
        }
        Files.writeString(directory.resolve("settings.json"), """
                {"applicationName":"MCP fixture","lastPort":22,
                 "mcpSettings":{"enabled":true,"port":%d,"authorizationMode":"TOKEN"}}
                """.formatted(port));
        var injector = Guice.createInjector(new AudattyModule(directory));
        var registry = injector.getInstance(AppMcpSessionRegistry.class);
        AppMcpAuthorityFixture.setPreset(registry, McpAccessPreset.REVIEWED_CONTROL_AND_PROBES);
        registry.register("session-1", "profile-1", "fixture", "prod.example.test", 22, "ops");
        registry.updateTerminalInputTarget("session-1", new McpTerminalInputTarget() {
            @Override public boolean sendMcpText(String text, BooleanSupplier permitted) {
                throw new AssertionError("Unexpected text dispatch");
            }
            @Override public boolean sendMcpKeys(List<String> keys, BooleanSupplier permitted) {
                throw new AssertionError("Unexpected key dispatch");
            }
            @Override public boolean sendMcpPaste(String text, BooleanSupplier permitted) {
                throw new AssertionError("Unexpected paste dispatch");
            }
            @Override public boolean submitMcpCommand(String text, String id, BooleanSupplier permitted) {
                throw new AssertionError("Unexpected command dispatch");
            }
        });
        var runtime = injector.getInstance(McpRuntime.class);
        char[] token = "synthetic-localhost-fixture".toCharArray();
        try (var http = HttpClient.newHttpClient()) {
            runtime.startWithToken(token);
            assertThat(runtime.status().state()).isEqualTo(McpRuntimeState.RUNNING);
            if (modern) {
                assertThat(request(http, port, token, "server/discover", Map.of())
                        .path("result").path("supportedVersions").toString()).contains("2026-07-28");
            } else {
                assertThat(request(http, port, token, "initialize", Map.of("protocolVersion", "2025-11-25"))
                        .path("result").path("protocolVersion").asText()).isEqualTo("2025-11-25");
            }
            assertThat(request(http, port, token, "tools/list", Map.of()).toString()).contains("terminal.command.stage", "sftp.activity.list");
            assertThat(call(http, port, token, "sessions.control_grant.request", Map.of()).path("granted").asBoolean()).isTrue();
            assertThat(call(http, port, token, "sftp.activity.list", Map.of()).path("status").asText())
                    .isEqualTo("UNAVAILABLE");
            assertThat(call(http, port, token, "terminal.command.cancel", Map.of()).path("reasonCode").asText())
                    .isEqualTo("OPERATION_ID_REQUIRED");
            var inputs = Map.of(
                    "terminal.text.send", Map.<String, Object>of("text", "pwd"),
                    "terminal.keys.send", Map.<String, Object>of("keys", List.of("Enter")),
                    "terminal.paste.send", Map.<String, Object>of("text", "pwd"),
                    "terminal.command.run", Map.<String, Object>of("command", "pwd"));
            for (var input : inputs.entrySet()) {
                var result = call(http, port, token, input.getKey(), input.getValue());
                assertThat(result.path("reasonCode").asText()).isEqualTo("REVIEW_REQUIRED");
                assertThat(result.path("message").asText()).contains("terminal.command.stage");
            }
        } finally {
            Arrays.fill(token, '\0');
            runtime.stop();
        }
    }

    @Test
    void receiptCancellationAndCaptureAreScopedAcrossTwoPrincipalsAndReconnect() throws Exception {
        int port;
        try (var socket = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            port = socket.getLocalPort();
        }
        Files.writeString(directory.resolve("settings.json"), """
                {"applicationName":"MCP fixture","lastPort":22,
                 "mcpSettings":{"enabled":true,"port":%d,"authorizationMode":"APPROVAL_DIALOG"}}
                """.formatted(port));
        var injector = Guice.createInjector(new AudattyModule(directory));
        var registry = injector.getInstance(AppMcpSessionRegistry.class);
        AppMcpAuthorityFixture.setPreset(registry, McpAccessPreset.CONTROL_AND_PROBES);
        var owner = new cz.auderis.audatty.mcp.api.McpClientIdentity("shared-label", true, () -> true);
        var other = new cz.auderis.audatty.mcp.api.McpClientIdentity("shared-label", true, () -> true);
        var runtime = cz.auderis.audatty.mcp.server.SyntheticMcpRuntime.withPrincipals(
                injector.getInstance(cz.auderis.audatty.settings.ApplicationSettingsStore.class),
                injector.getInstance(cz.auderis.audatty.mcp.api.McpProtocolService.class),
                key -> "owner".equals(key) ? owner : "peer".equals(key) ? other : null);
        var listeners = new java.util.concurrent.LinkedBlockingQueue<cz.auderis.audatty.ssh.SshShellSessionListener>();
        var writes = new java.util.concurrent.CopyOnWriteArrayList<String>();
        var screen = new cz.auderis.audatty.terminal.core.TerminalScreen(new cz.auderis.audatty.terminal.core.TerminalSize(60, 10), 20);
        var panel = new cz.auderis.audatty.terminal.swing.TerminalPanel(screen);
        var publicKey = java.security.KeyPairGenerator.getInstance("Ed25519").generateKeyPair().getPublic();
        var parameters = new cz.auderis.audatty.ssh.SshConnectionParameters("prod.example.test", 22, "ops",
                new cz.auderis.audatty.ssh.SshAuthentication.PublicKeyFile(directory.resolve("unused-key")));
        char[] ownerToken = "owner".toCharArray();
        char[] peerToken = "peer".toCharArray();

        try (var http = HttpClient.newHttpClient();
             var coordinator = new TerminalSessionCoordinator(panel, (target, initialSize, output) -> {
                listeners.add(output);
                return fixtureSsh(target, publicKey, writes);
             })) {
            runtime.start();
            registry.register("session-1", "profile-1", "fixture", parameters.host(), parameters.port(), parameters.username());
            registry.updateTerminalInputTarget("session-1", coordinator);
            registry.setStagePresenter((request, result) -> {});
            coordinator.connect(parameters);
            var first = listeners.poll(5, java.util.concurrent.TimeUnit.SECONDS);
            assertThat(first).isNotNull();
            GuiWorkspaceFixture.await(coordinator::canDisconnect);
            emit(first, "\u001B]133;A\u0007$ \u001B]133;B\u0007");
            GuiWorkspaceFixture.await(() -> coordinator.captureStagedCommandGuard().getAsBoolean());

            assertThat(call(http, port, ownerToken, "sessions.control_grant.request", Map.of()).path("granted").asBoolean()).isTrue();
            var direct = call(http, port, ownerToken, "terminal.command.run", Map.of("command", "echo fixture"));
            assertThat(direct.path("accepted").asBoolean()).isTrue();
            String id = direct.path("operationId").asText();
            assertThat(id).isNotBlank();
            assertThat(SessionAcceptanceFixture.awaitInputWritten(coordinator, Duration.ofSeconds(3))).isTrue();
            assertThat(writes).containsExactly("echo fixture\r");
            var transfer = registry.captureSftpActivity("session-1", coordinator, coordinator.verifiedSftpAttempt());
            transfer.accept(SftpTransferActivity.started("DOWNLOAD", true).completed(9, 10));
            var activity = call(http, port, peerToken, "sftp.activity.list", Map.of());
            assertThat(activity.path("status").asText()).isEqualTo("OK");
            var event = activity.path("events").get(0);
            assertThat(event.path("direction").asText()).isEqualTo("DOWNLOAD");
            assertThat(event.path("transferredBytes").asLong()).isEqualTo(9);
            var fields = new java.util.ArrayList<String>();
            event.fieldNames().forEachRemaining(fields::add);
            assertThat(fields).containsExactlyInAnyOrder("direction", "state", "transferredBytes", "totalBytes", "observedAt");
            var args = Map.<String, Object>of("operationId", id, "timeoutMillis", 0);
            var foreign = call(http, port, peerToken, "terminal.command.wait", args);
            assertThat(foreign).isEqualTo(call(http, port, peerToken, "terminal.command.wait",
                    Map.of("operationId", "unknown", "timeoutMillis", 0)));
            assertThat(foreign.path("reasonCode").asText()).isEqualTo("UNAVAILABLE");
            assertThat(call(http, port, peerToken, "terminal.command.cancel", argsWithoutTimeout(id)).path("reasonCode").asText())
                    .isEqualTo("UNAVAILABLE");

            var pending = java.util.concurrent.CompletableFuture.supplyAsync(() -> {
                try {
                    return call(http, port, ownerToken, "terminal.command.wait", Map.of("operationId", id, "timeoutMillis", 5000));
                } catch (Exception failure) {
                    throw new java.util.concurrent.CompletionException(failure);
                }
            });
            String cancellation = "NO_ACTIVE_WAIT";
            long cancelDeadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(3);
            while ("NO_ACTIVE_WAIT".equals(cancellation) && System.nanoTime() < cancelDeadline) {
                cancellation = call(http, port, ownerToken, "terminal.command.cancel", argsWithoutTimeout(id)).path("reasonCode").asText();
                if ("NO_ACTIVE_WAIT".equals(cancellation)) Thread.sleep(10);
            }
            assertThat(cancellation).isEqualTo("WAIT_CANCELLED");
            assertThat(pending.get(3, java.util.concurrent.TimeUnit.SECONDS).path("waitDisposition").asText()).isEqualTo("CANCELLED");

            emit(first, "\u001B]133;C\u0007OLD_EVIDENCE\r\n\u001B]133;D;0\u0007\u001B]133;A\u0007$ \u001B]133;B\u0007");
            assertThat(call(http, port, ownerToken, "terminal.command.wait", Map.of("operationId", id, "timeoutMillis", 1000))
                    .path("executionState").asText()).isEqualTo("COMPLETED");
            GuiWorkspaceFixture.await(() -> coordinator.captureStagedCommandGuard().getAsBoolean());
            String stale = call(http, port, ownerToken, "terminal.command.stage", Map.of("command", "echo stale"))
                    .path("proposalId").asText();
            assertThat(stale).isNotBlank();

            var replaced = coordinator.captureInputTarget();
            coordinator.disconnect();
            GuiWorkspaceFixture.await(coordinator::canConnect);
            coordinator.connect(parameters);
            var second = listeners.poll(5, java.util.concurrent.TimeUnit.SECONDS);
            assertThat(second).isNotNull();
            GuiWorkspaceFixture.await(coordinator::canDisconnect);
            transfer.accept(SftpTransferActivity.started("DOWNLOAD", false).completed(20, 20));
            assertThat(call(http, port, ownerToken, "sftp.activity.list", Map.of()).path("events").isEmpty()).isTrue();
            assertThat(cz.auderis.audatty.app.mcp.McpFixtureAccess.staged(registry).submit(stale, "echo stale").status())
                    .isEqualTo(cz.auderis.audatty.mcp.api.McpStagedCommand.Status.STALE);
            assertThat(call(http, port, ownerToken, "terminal.command.wait", args).path("executionState").asText()).isEqualTo("COMPLETED");
            assertThat(call(http, port, ownerToken, "terminal.command.output.read", Map.of("operationId", id, "evidenceId", ""))
                    .path("reasonCode").asText()).isEqualTo("CAPTURE_INVALIDATED");
            assertThat(coordinator.startFreshEvidenceCapture(replaced)).isFalse();
            assertThat(coordinator.startFreshEvidenceCapture(coordinator.captureInputTarget())).isTrue();
            assertThat(writes).containsExactly("echo fixture\r");

            emit(second, "\u001B]133;A\u0007$ \u001B]133;B\u0007");
            GuiWorkspaceFixture.await(() -> coordinator.captureStagedCommandGuard().getAsBoolean());
            String fresh = call(http, port, ownerToken, "terminal.command.run", Map.of("command", "echo fresh"))
                    .path("operationId").asText();
            assertThat(fresh).isNotBlank();
            assertThat(SessionAcceptanceFixture.awaitInputWritten(coordinator, Duration.ofSeconds(3))).isTrue();
            emit(second, "\u001B]133;C\u0007FRESH_EVIDENCE\r\n\u001B]133;D;0\u0007");
            var completed = call(http, port, ownerToken, "terminal.command.wait",
                    Map.of("operationId", fresh, "timeoutMillis", 1000));
            var observedAt = java.time.Instant.parse(completed.path("observedAt").asText());
            var refArgs = Map.<String, Object>of("operationId", fresh, "evidenceId", "");
            assertThat(call(http, port, ownerToken, "terminal.command.output.read", refArgs).path("reasonCode").asText())
                    .isEqualTo("REVIEW_REQUIRED");
            var ref = new cz.auderis.audatty.mcp.api.McpCommandEvidence.Ref("session-1", fresh, "");
            assertThat(cz.auderis.audatty.app.mcp.McpFixtureAccess.evidence(registry).approve(ref, "FRESH_EVIDENCE", owner, 0, false,
                    "OSC133_RENDERED_RANGE", "MEDIUM", observedAt)).isPresent();
            var shared = call(http, port, ownerToken, "terminal.command.output.read", refArgs);
            assertThat(shared.path("text").asText()).isEqualTo("FRESH_EVIDENCE");
            assertThat(shared.path("observedAt").asText()).isEqualTo(observedAt.toString());
            assertThat(call(http, port, peerToken, "terminal.command.output.read", refArgs).path("text").asText()).isEmpty();
        } finally {
            runtime.stop();
        }
    }

    private static Map<String, Object> argsWithoutTimeout(String id) {
        return Map.of("operationId", id);
    }

    private static void emit(cz.auderis.audatty.ssh.SshShellSessionListener listener, String text) {
        listener.onEvent(cz.auderis.audatty.ssh.SshShellSessionEvent.output(text.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
    }

    private static cz.auderis.audatty.ssh.SshShellSession fixtureSsh(
            cz.auderis.audatty.ssh.SshConnectionParameters target, java.security.PublicKey publicKey, List<String> writes) {
        return new cz.auderis.audatty.ssh.SshShellSession() {
            @Override public cz.auderis.audatty.ssh.SshConnectionState state() {
                return cz.auderis.audatty.ssh.SshConnectionState.CONNECTED;
            }
            @Override public void write(byte[] bytes) { writes.add(new String(bytes, java.nio.charset.StandardCharsets.UTF_8)); }
            @Override public void resize(cz.auderis.audatty.terminal.core.TerminalSize size) {}
            @Override public void close() {}
            @Override public java.util.Optional<cz.auderis.audatty.ssh.SshConnectionBinding> connectionBinding() {
                var host = cz.auderis.audatty.ssh.hostkey.HostKeyIdentity.fromPublicKey(target.host(), target.port(), publicKey);
                var verified = cz.auderis.audatty.ssh.hostkey.HostKeyVerificationResult.accepted(host,
                        cz.auderis.audatty.ssh.hostkey.HostKeyVerificationStatus.KNOWN_MATCH);
                return java.util.Optional.of(new cz.auderis.audatty.ssh.SshConnectionBinding(java.util.UUID.randomUUID(),
                        cz.auderis.audatty.ssh.SshConnectionPurpose.SHELL, target.host(), target.port(), target.username(),
                        java.net.InetSocketAddress.createUnresolved(target.host(), target.port()), verified,
                        List.of(new cz.auderis.audatty.ssh.SshConnectionBinding.Hop(target.host(), target.port(),
                                target.username(), host.keyDetails().fingerprint())), ""));
            }
        };
    }

    private JsonNode call(HttpClient http, int port, char[] token, String tool, Map<String, Object> arguments)
            throws Exception {
        var scoped = new java.util.HashMap<>(arguments);
        scoped.put("sessionId", "session-1");
        var response = request(http, port, token, "tools/call", Map.of("name", tool, "arguments", scoped));
        return json.readTree(response.path("result").path("content").path(0).path("text").asText());
    }

    private JsonNode request(HttpClient http, int port, char[] token, String method, Map<String, ?> params)
            throws Exception {
        var builder = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/mcp"))
                .timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/json")
                .header("X-Audatty-MCP-Token", new String(token));
        if (modern) {
            builder.header("MCP-Protocol-Version", "2026-07-28").header("Mcp-Method", method);
            if (method.equals("tools/call")) builder.header("Mcp-Name", params.get("name").toString());
            var extended = new java.util.HashMap<String, Object>(params);
            extended.put("_meta", Map.of("io.modelcontextprotocol/protocolVersion", "2026-07-28",
                    "io.modelcontextprotocol/clientCapabilities", Map.of()));
            params = extended;
        }
        var request = builder.POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(
                        Map.of("jsonrpc", "2.0", "id", 1, "method", method, "params", params))))
                .build();
        var response = http.send(request, HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).isEqualTo(200);
        var body = json.readTree(response.body());
        if (modern) assertThat(body.path("result").path("resultType").asText()).isEqualTo("complete");
        return body;
    }
}
