package cz.auderis.audatty.mcp.server;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.inject.Inject;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import cz.auderis.audatty.mcp.api.McpProtocolService;
import cz.auderis.audatty.mcp.api.McpRuntime;
import cz.auderis.audatty.mcp.api.McpRuntimeState;
import cz.auderis.audatty.mcp.api.McpRuntimeStatus;
import cz.auderis.audatty.mcp.api.McpRequestContext;
import cz.auderis.audatty.settings.McpSettings;
import cz.auderis.audatty.settings.McpAuthorizationMode;
import lombok.extern.slf4j.Slf4j;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.Map;
import java.util.Arrays;
import java.util.Base64;
import java.security.SecureRandom;
import cz.auderis.audatty.settings.McpTokenVerifierStore;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * Provides default mcp runtime behavior for MCP server code.
 */

@Slf4j
public final class DefaultMcpRuntime implements McpRuntime {

    private static final TypeReference<Map<String, Object>> REQUEST_TYPE = new TypeReference<>() {
    };

    private final McpListenerSettingsSource settingsSource;
    private final McpProtocolService protocolService;
    private final McpHttpAuthorizationService authorizationService;
    private final ObjectMapper objectMapper;
    private final McpTokenVerifierStore permanentTokens;

    private McpRuntimeStatus status = new McpRuntimeStatus(McpRuntimeState.STOPPED, "", 0, "");
    private HttpServer server;
    private ExecutorService executorService;
    private McpTokenVerifier tokenVerifier;
    private ScheduledExecutorService deadlines;

    @Inject
    public DefaultMcpRuntime(
            McpListenerSettingsSource settingsSource,
            McpTokenVerifierStore permanentTokens,
            McpProtocolService protocolService,
            McpHttpAuthorizationService authorizationService,
            ObjectMapper objectMapper
    ) {
        this.settingsSource = settingsSource;
        this.permanentTokens = permanentTokens;
        this.protocolService = protocolService;
        this.authorizationService = authorizationService;
        this.objectMapper = objectMapper;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void start() {
        startWithToken(null);
    }

    @Override
    public synchronized void startWithToken(char[] token) {
        if (server != null) {
            return;
        }
        McpSettings mcpSettings;
        try {
            mcpSettings = settingsSource.load();
        } catch (IOException exception) {
            status = new McpRuntimeStatus(McpRuntimeState.FAILED, "", 0, exception.getMessage());
            log.warn("MCP server startup failed because settings could not be loaded", exception);
            return;
        }
        if (!mcpSettings.enabled()) {
            status = new McpRuntimeStatus(McpRuntimeState.DISABLED, mcpSettings.bindAddress(), mcpSettings.port(), "");
            log.info("MCP server disabled");
            return;
        }
        if (mcpSettings.authorizationMode() == McpAuthorizationMode.TOKEN && !loadToken(mcpSettings, token)) return;
        McpTokenVerifier runningToken = tokenVerifier;
        status = new McpRuntimeStatus(McpRuntimeState.STARTING, mcpSettings.bindAddress(), mcpSettings.port(), "");
        try {
            authorizationService.resetApprovals();
            server = HttpServer.create(new InetSocketAddress(mcpSettings.bindAddress(), mcpSettings.port()), 16);
            var deadlineExecutor = new ScheduledThreadPoolExecutor(1,
                    Thread.ofPlatform().daemon().name("mcp-deadlines").factory());
            deadlineExecutor.setRemoveOnCancelPolicy(true);
            deadlines = deadlineExecutor;
            var runningDeadlines = deadlines;
            server.createContext("/mcp", exchange -> handle(exchange, mcpSettings, runningToken, runningDeadlines));
            executorService = McpHttpIntake.executor();
            server.setExecutor(executorService);
            server.start();
            status = new McpRuntimeStatus(McpRuntimeState.RUNNING, mcpSettings.bindAddress(), mcpSettings.port(), "");
            log.info("MCP server listening on {}:{}", mcpSettings.bindAddress(), mcpSettings.port());
        } catch (IOException exception) {
            server = null;
            clearToken();
            status = new McpRuntimeStatus(
                    McpRuntimeState.FAILED,
                    mcpSettings.bindAddress(),
                    mcpSettings.port(),
                    exception.getMessage());
            log.warn("MCP server startup failed on {}:{}", mcpSettings.bindAddress(), mcpSettings.port(), exception);
        }
    }

    private boolean loadToken(McpSettings settings, char[] temporary) {
        try {
            byte[] data = permanentTokens.load();
            if (data != null) {
                try {
                    tokenVerifier = McpTokenVerifier.restore(data);
                } finally {
                    Arrays.fill(data, (byte) 0);
                }
            } else if (temporary != null) {
                tokenVerifier = new McpTokenVerifier(temporary);
            } else {
                status = new McpRuntimeStatus(McpRuntimeState.STOPPED, settings.bindAddress(), settings.port(),
                        "Generate a permanent token or enter a temporary token in Tools > AI Access > MCP Status.");
                return false;
            }
            return true;
        } catch (IOException failure) {
            String recovery = "The permanent token verifier cannot be read. Rotate or revoke it from MCP Status.";
            status = new McpRuntimeStatus(McpRuntimeState.FAILED, settings.bindAddress(), settings.port(), recovery);
            log.warn("MCP token startup failed reason=MCP_TOKEN_STORE_UNREADABLE. {}", recovery);
            return false;
        } catch (IllegalArgumentException failure) {
            status = new McpRuntimeStatus(McpRuntimeState.FAILED, settings.bindAddress(), settings.port(),
                    failure.getMessage());
            return false;
        }
    }

    @Override
    public synchronized PermanentTokenState permanentTokenState() {
        try {
            byte[] data = permanentTokens.load();
            if (data == null) return PermanentTokenState.ABSENT;
            Arrays.fill(data, (byte) 0);
            return PermanentTokenState.CONFIGURED;
        } catch (IOException failure) {
            return PermanentTokenState.UNREADABLE;
        }
    }

    @Override
    public synchronized char[] generatePermanentToken() throws IOException {
        requireTokenMode();
        byte[] random = new byte[32];
        new SecureRandom().nextBytes(random);
        byte[] encoded = Base64.getUrlEncoder().withoutPadding().encode(random);
        Arrays.fill(random, (byte) 0);
        char[] token = new char[encoded.length];
        for (int index = 0; index < token.length; index++) token[index] = (char) encoded[index];
        Arrays.fill(encoded, (byte) 0);
        boolean returned = false;
        try (var verifier = new McpTokenVerifier(token)) {
            byte[] data = verifier.encode();
            try {
                permanentTokens.save(data);
            } finally {
                Arrays.fill(data, (byte) 0);
            }
            stop();
            start();
            returned = true;
            return token;
        } finally {
            if (!returned) Arrays.fill(token, '\0');
        }
    }

    @Override
    public synchronized void revokePermanentToken() throws IOException {
        permanentTokens.revoke();
        stop();
        start();
    }

    private void requireTokenMode() throws IOException {
        var settings = settingsSource.load();
        if (!settings.enabled() || settings.authorizationMode() != McpAuthorizationMode.TOKEN) {
            throw new IOException("Enable token authorization in Preferences before generating a permanent token.");
        }
    }

    private void handle(HttpExchange exchange, McpSettings settings, McpTokenVerifier token,
                        ScheduledExecutorService timer) throws IOException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(McpHttpIntake.RESPONSE_DEADLINE_SECONDS);
        var timeout = timer.schedule(exchange::close, McpHttpIntake.RESPONSE_DEADLINE_SECONDS, TimeUnit.SECONDS);
        try (exchange) {
            if (!"POST".equals(exchange.getRequestMethod())) {
                exchange.getResponseHeaders().set("Allow", "POST");
                send(exchange, 405, Map.of("error", "MCP endpoint accepts POST only"));
                return;
            }
            if (!McpHttpRequestPolicy.accepts(exchange)) {
                log.info("MCP HTTP request rejected reason=ENDPOINT_POLICY status=403");
                send(exchange, 403, Map.of("error", "MCP endpoint policy rejected the request"));
                return;
            }
            byte[] body = exchange.getRequestBody().readNBytes(McpHttpRequestPolicy.MAX_BODY_BYTES + 1);
            if (body.length > McpHttpRequestPolicy.MAX_BODY_BYTES) {
                send(exchange, 413, Map.of("error", "MCP request is too large"));
                return;
            }
            Map<String, Object> request;
            try {
                request = objectMapper.readerFor(REQUEST_TYPE)
                        .with(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
                        .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                        .readValue(body);
            } catch (IOException exception) {
                log.debug("MCP HTTP request rejected reason=INVALID_JSON status=400");
                send(exchange, 400, Map.of("error", "Invalid MCP request"));
                return;
            }
            if (request == null) {
                send(exchange, 400, Map.of("error", "Invalid MCP request"));
                return;
            }
            var rejection = McpWireProtocol.validate(exchange.getRequestHeaders(), request, settings.authorizationMode());
            if (rejection != null) {
                log.debug("MCP HTTP request rejected reason={} status=400", rejection.reason());
                send(exchange, 400, rejection.response());
                return;
            }
            boolean initialize = "initialize".equals(request.get("method")) && request.containsKey("id");
            var identity = authorizationService.authorize(exchange, settings, token, initialize);
            // Only signal reinitialization before dispatch. A completed tool must never be replayed.
            if ((identity == null || !identity.isCurrent()) && settings.authorizationMode() == McpAuthorizationMode.APPROVAL_DIALOG
                    && DefaultMcpHttpAuthorizationService.hasContinuation(exchange)) {
                String recovery = "Session unavailable. Send initialize without Mcp-Session-Id.";
                log.info("MCP HTTP request rejected reason=SESSION_NOT_FOUND status=404 {}", recovery);
                send(exchange, 404, Map.of("error", recovery));
                return;
            }
            if (identity == null || !identity.isCurrent() || System.nanoTime() >= deadline) {
                log.info("MCP HTTP request rejected reason=AUTHORIZATION_REQUIRED status=403");
                send(exchange, 403, Map.of("error", "MCP request is not authorized"));
                return;
            }
            Object response = McpRequestContext.call(identity, () -> protocolService.handle(request));
            if (!identity.isCurrent() || System.nanoTime() >= deadline) {
                log.warn("MCP HTTP response withheld reason=AUTHORITY_OR_DEADLINE_AFTER_DISPATCH status=403");
                send(exchange, 403, Map.of("error", "Authority or deadline expired. Verify the operation before retrying."));
                return;
            }
            if (response == null) {
                log.debug("MCP HTTP request accepted notification status=202");
                exchange.sendResponseHeaders(202, -1);
                return;
            }
            int status = McpWireProtocol.responseStatus(request, response);
            log.debug("MCP HTTP request completed status={}", status);
            send(exchange, status, response);
        } catch (IOException | RuntimeException exception) {
            log.warn("MCP HTTP request failed reason={}", exception.getClass().getSimpleName());
            throw exception;
        } finally {
            timeout.cancel(false);
        }
    }

    /**
     * Coordinates the send helper behavior for the surrounding workflow.
     */
    private void send(HttpExchange exchange, int statusCode, Object response) throws IOException {
        byte[] bytes = objectMapper.writeValueAsBytes(response);
        exchange.getResponseHeaders()
                .set("Content-Type", "application/json; charset=utf-8");
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.sendResponseHeaders(statusCode, bytes.length);
        exchange.getResponseBody()
                .write(bytes);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public synchronized void stop() {
        authorizationService.resetApprovals();
        clearToken();
        if (server != null) {
            server.stop(0);
            server = null;
        }
        if (executorService != null) {
            executorService.shutdownNow();
            executorService = null;
        }
        if (deadlines != null) {
            deadlines.shutdownNow();
            deadlines = null;
        }
        if (status.state() != McpRuntimeState.DISABLED) {
            status = new McpRuntimeStatus(McpRuntimeState.STOPPED, status.bindAddress(), status.port(), "");
        }
        log.info("MCP server stopped");
    }

    private void clearToken() {
        if (tokenVerifier != null) {
            tokenVerifier.close();
            tokenVerifier = null;
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public synchronized McpRuntimeStatus status() {
        return status;
    }
}
