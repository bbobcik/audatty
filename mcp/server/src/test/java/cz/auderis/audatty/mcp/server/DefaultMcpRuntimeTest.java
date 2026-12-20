package cz.auderis.audatty.mcp.server;

import com.fasterxml.jackson.databind.ObjectMapper;
import cz.auderis.audatty.mcp.api.McpRuntimeState;
import cz.auderis.audatty.settings.ApplicationSettingsStore;
import cz.auderis.audatty.settings.SettingsJsonMapper;
import cz.auderis.audatty.settings.McpSettings;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.nio.file.Files;
import java.net.ServerSocket;
import java.net.InetAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import cz.auderis.audatty.mcp.api.McpClientIdentity;
import cz.auderis.audatty.mcp.api.McpRequestContext;

import static cz.auderis.audatty.mcp.api.McpApprovalHandler.Decision.ALLOW_FOR_LISTENER_RUN;
import static cz.auderis.audatty.mcp.api.McpApprovalHandler.Decision.ALLOW_ONCE;
import static cz.auderis.audatty.mcp.api.McpApprovalHandler.Decision.DENY;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Provides default mcp runtime test behavior for MCP server code.
 */

class DefaultMcpRuntimeTest {

    @TempDir
    Path tempDir;

    @Test
    void reloadsListenerSettingsAfterStopWithoutReloadingLiveRequests() throws Exception {
        int port;
        try (var reserved = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
            port = reserved.getLocalPort();
        }
        Path file = tempDir.resolve("reload-settings.json");
        Files.writeString(file, """
                {"applicationName":"Fixture","lastPort":22,
                 "mcpSettings":{"enabled":true,"port":%d,"authorizationMode":"NONE"}}
                """.formatted(port));
        var store = new ApplicationSettingsStore(file, new SettingsJsonMapper());
        var loads = new AtomicInteger();
        McpListenerSettingsSource source = () -> {
            loads.incrementAndGet();
            return store.load().mcpSettings();
        };
        var runtime = new DefaultMcpRuntime(source, store.mcpTokenVerifierStore(),
                _ -> Map.of("status", "accepted"), new DefaultMcpHttpAuthorizationService(_ -> DENY), new ObjectMapper());
        try (var client = HttpClient.newHttpClient()) {
            runtime.start();
            assertThat(runtime.status().state()).isEqualTo(McpRuntimeState.RUNNING);
            assertThat(loads).hasValue(1);
            assertThat(status(client, port)).isEqualTo(200);
            assertThat(loads).hasValue(1);
            runtime.stop();
            Files.writeString(file, """
                    {"applicationName":"Fixture","lastPort":22,
                     "mcpSettings":{"enabled":false,"port":%d,"authorizationMode":"NONE"}}
                    """.formatted(port));
            runtime.start();
            assertThat(runtime.status().state()).isEqualTo(McpRuntimeState.DISABLED);
            assertThat(loads).hasValue(2);
        } finally {
            runtime.stop();
        }
    }

    @Test
    void shouldRemainDisabledWhenMcpSettingsAreDisabledByDefault() {
        // Given
        DefaultMcpRuntime runtime = runtime(
                tempDir.resolve("settings.json"),
                request -> null,
                (exchange, settings, token, initialize) -> new cz.auderis.audatty.mcp.api.McpClientIdentity("fixture", true, () -> true),
                new ObjectMapper());

        // When
        runtime.start();

        // Then
        assertThat(runtime.status()
                          .state()).isEqualTo(McpRuntimeState.DISABLED);
        assertThat(runtime.status()
                          .bindAddress()).isEqualTo("127.0.0.1");
        assertThat(runtime.status()
                          .port()).isEqualTo(37_701);
    }

    @Test
    void requiresFreshTransientTokenForEachListener() throws Exception {
        int port;
        try (var reserved = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
            port = reserved.getLocalPort();
        }
        Path file = tempDir.resolve("settings.json");
        Files.writeString(file, """
                {"applicationName":"Fixture","lastPort":22,
                 "mcpSettings":{"enabled":true,"port":%d,"authorizationMode":"TOKEN"}}
                """.formatted(port));
        var runtime = runtime(
                file,
                _ -> Map.of("status", "accepted"),
                new DefaultMcpHttpAuthorizationService(_ -> DENY),
                new ObjectMapper());
        String first = "synthetic-ephemeral-token-one";
        String second = "synthetic-ephemeral-token-two";
        try (var client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build()) {
            runtime.start();
            assertThat(runtime.status().state()).isEqualTo(McpRuntimeState.STOPPED);
            start(runtime, first);
            assertThat(status(client, port, first)).isEqualTo(200);
            assertThat(status(client, port, second)).isEqualTo(403);
            assertThat(status(client, port)).isEqualTo(403);
            assertThat(status(client, port, first, first)).isEqualTo(403);
            runtime.stop();

            runtime.start();
            assertThat(runtime.status().state()).isEqualTo(McpRuntimeState.STOPPED);
            start(runtime, second);
            assertThat(status(client, port, first)).isEqualTo(403);
            assertThat(status(client, port, second)).isEqualTo(200);
            assertThat(Files.readString(file)).doesNotContain(first, second, "accessToken");
        } finally {
            runtime.stop();
        }
    }

    @Test
    void permanentTokenSurvivesNewRuntimeAndCanBeReplacedAndRevoked() throws Exception {
        final int port;
        try (var socket = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            port = socket.getLocalPort();
        }
        Path file = tempDir.resolve("settings.json");
        Files.writeString(file, """
                {"applicationName":"Fixture","lastPort":22,
                 "mcpSettings":{"enabled":true,"port":%d,"authorizationMode":"TOKEN"}}
                """.formatted(port));
        var first = tokenRuntime(file);
        var next = tokenRuntime(file);
        try (var client = HttpClient.newHttpClient()) {
            String original = new String(first.generatePermanentToken());
            assertThat(original).matches("[A-Za-z0-9_-]{43}");
            assertThat(status(client, port, original)).isEqualTo(200);
            first.stop();
            next.start();
            assertThat(status(client, port, original)).isEqualTo(200);
            String replacement = new String(next.generatePermanentToken());
            assertThat(status(client, port, original)).isEqualTo(403);
            assertThat(status(client, port, replacement)).isEqualTo(200);
            assertThat(Files.readString(file)).doesNotContain(original, replacement);
            Path verifier = tempDir.resolve("mcp-token-verifier.dat");
            assertThat(new String(Files.readAllBytes(verifier), java.nio.charset.StandardCharsets.US_ASCII))
                    .doesNotContain(original, replacement);
            next.revokePermanentToken();
            assertThat(next.status().state()).isEqualTo(McpRuntimeState.STOPPED);
            assertThat(verifier).doesNotExist();
            Files.write(verifier, new byte[]{0});
            next.start();
            assertThat(next.status().state()).isEqualTo(McpRuntimeState.FAILED);
        } finally {
            first.stop();
            next.stop();
        }
    }

    private static DefaultMcpRuntime tokenRuntime(Path file) {
        return runtime(file,
                _ -> Map.of("status", "accepted"), new DefaultMcpHttpAuthorizationService(_ -> DENY), new ObjectMapper());
    }

    private static DefaultMcpRuntime runtime(Path file, cz.auderis.audatty.mcp.api.McpProtocolService protocol,
                                             McpHttpAuthorizationService authorization, ObjectMapper mapper) {
        var store = new ApplicationSettingsStore(file, new SettingsJsonMapper());
        return new DefaultMcpRuntime(() -> store.load().mcpSettings(), store.mcpTokenVerifierStore(),
                protocol, authorization, mapper);
    }

    private static void start(DefaultMcpRuntime runtime, String token) {
        char[] input = token.toCharArray();
        try {
            runtime.startWithToken(input);
        } finally {
            Arrays.fill(input, '\0');
        }
        assertThat(runtime.status().state()).isEqualTo(McpRuntimeState.RUNNING);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void approvalContinuationSupportsInitializationNotificationsAndRevocation(boolean allowForRun) throws Exception {
        int port;
        try (var reserved = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
            port = reserved.getLocalPort();
        }
        Path file = tempDir.resolve("approval-settings.json");
        Files.writeString(file, """
                {"applicationName":"Fixture","lastPort":22,
                 "mcpSettings":{"enabled":true,"port":%d,"authorizationMode":"APPROVAL_DIALOG"}}
                """.formatted(port));
        var approvals = new AtomicInteger();
        var authority = new DefaultMcpHttpAuthorizationService(_ -> {
            approvals.incrementAndGet();
            return allowForRun ? ALLOW_FOR_LISTENER_RUN : ALLOW_ONCE;
        });
        var identities = new CopyOnWriteArrayList<McpClientIdentity>();
        var runtime = runtime(file, request -> {
            identities.add(McpRequestContext.identity());
            return request.containsKey("id") ? Map.of("result", "fixture") : null;
        }, authority, new ObjectMapper());
        try (var client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build()) {
            runtime.start();
            assertThat(runtime.status().state()).as("fixture listener startup: %s", runtime.status()).isEqualTo(McpRuntimeState.RUNNING);
            URI uri = URI.create("http://127.0.0.1:" + port + "/mcp");
            String initialize = "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\"}";
            String notification = "{\"jsonrpc\":\"2.0\",\"method\":\"notifications/initialized\"}";
            for (String method : java.util.List.of("GET", "DELETE")) {
                var response = client.send(HttpRequest.newBuilder(uri)
                        .method(method, HttpRequest.BodyPublishers.noBody()).build(), HttpResponse.BodyHandlers.discarding());
                assertThat(response.statusCode()).isEqualTo(405);
                assertThat(response.headers().firstValue("Allow")).contains("POST");
            }
            assertThat(post(client, uri, initialize, "Mcp-Session-Id", "bad").statusCode()).isEqualTo(403);
            assertThat(post(client, uri, initialize, "Mcp-Session-Id", "a".repeat(43)).statusCode()).isEqualTo(404);
            assertThat(approvals).hasValue(0);
            var first = post(client, uri, initialize);
            assertThat(first.statusCode()).isEqualTo(200);
            String credential = first.headers().firstValue(DefaultMcpHttpAuthorizationService.SESSION_HEADER).orElseThrow();
            assertThat(post(client, uri, notification).statusCode()).isEqualTo(403);
            assertThat(post(client, uri, notification, DefaultMcpHttpAuthorizationService.SESSION_HEADER, credential).statusCode()).isEqualTo(202);
            assertThat(post(client, uri, notification, "Mcp-Session-Id", credential, "Mcp-Session-Id", credential)
                    .statusCode()).isEqualTo(403);
            assertThat(identities).hasSize(2);
            assertThat(identities.getFirst()).isSameAs(identities.getLast());
            var second = post(client, uri, initialize);
            assertThat(second.statusCode()).isEqualTo(200);
            assertThat(second.headers().firstValue(DefaultMcpHttpAuthorizationService.SESSION_HEADER))
                    .hasValueSatisfying(value -> assertThat(value).isNotEqualTo(credential));
            assertThat(identities.getLast().id()).isNotEqualTo(identities.getFirst().id());
            assertThat(post(client, uri, initialize, "Origin", "http://localhost:" + port).statusCode()).isEqualTo(403);
            assertThat(post(client, URI.create(uri + "/extra"), initialize).statusCode()).isEqualTo(403);
            assertThat(post(client, uri, " ".repeat(McpHttpRequestPolicy.MAX_BODY_BYTES + 1)).statusCode()).isEqualTo(413);
            assertThat(post(client, uri, "not-json").statusCode()).isEqualTo(400);
            int initialPromptCount = allowForRun ? 1 : 2;
            assertThat(approvals).hasValue(initialPromptCount);
            authority.resetApprovals();
            assertThat(identities.getFirst().isCurrent()).isFalse();
            var stale = post(client, uri, notification, DefaultMcpHttpAuthorizationService.SESSION_HEADER, credential);
            assertThat(stale.statusCode()).isEqualTo(404);
            assertThat(stale.body()).contains("initialize").doesNotContain(credential);
            assertThat(post(client, uri, initialize, DefaultMcpHttpAuthorizationService.SESSION_HEADER, credential).statusCode()).isEqualTo(404);
            assertThat(approvals).hasValue(initialPromptCount);
            assertThat(post(client, uri, initialize).statusCode()).isEqualTo(200);
            assertThat(approvals).hasValue(initialPromptCount + 1);
            assertThat(Files.readString(file)).doesNotContain(credential);
            runtime.stop();
            assertThat(identities.getLast().isCurrent()).isFalse();
            runtime.start();
            assertThat(post(client, uri, initialize).statusCode()).isEqualTo(200);
            assertThat(approvals).hasValue(initialPromptCount + 2);
        } finally {
            runtime.stop();
        }
    }

    private static HttpResponse<String> post(HttpClient client, URI uri, String body, String... headers) throws Exception {
        var builder = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(5)).POST(HttpRequest.BodyPublishers.ofString(body));
        if (headers.length > 0) { builder.headers(headers); }
        return client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static int status(HttpClient client, int port, String... tokens) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/mcp"))
                .timeout(Duration.ofSeconds(5))
                .POST(HttpRequest.BodyPublishers.ofString("{}"));
        for (String token : tokens) {
            request.header(McpSettings.DEFAULT_ACCESS_TOKEN_HTTP_HEADER, token);
        }
        return client.send(request.build(), HttpResponse.BodyHandlers.discarding()).statusCode();
    }
}
