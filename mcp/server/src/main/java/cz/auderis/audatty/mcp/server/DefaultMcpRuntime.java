package cz.auderis.audatty.mcp.server;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.inject.Inject;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import cz.auderis.audatty.mcp.api.McpProtocolService;
import cz.auderis.audatty.mcp.api.McpRuntime;
import cz.auderis.audatty.mcp.api.McpRuntimeState;
import cz.auderis.audatty.mcp.api.McpRuntimeStatus;
import cz.auderis.audatty.mcp.api.McpRequestContext;
import cz.auderis.audatty.settings.ApplicationSettings;
import cz.auderis.audatty.settings.ApplicationSettingsStore;
import cz.auderis.audatty.settings.McpSettings;
import cz.auderis.audatty.settings.McpAuthorizationMode;
import lombok.extern.slf4j.Slf4j;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.Map;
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

    private final ApplicationSettingsStore settingsStore;
    private final McpProtocolService protocolService;
    private final McpHttpAuthorizationService authorizationService;
    private final ObjectMapper objectMapper;

    private McpRuntimeStatus status = new McpRuntimeStatus(McpRuntimeState.STOPPED, "", 0, "");
    private HttpServer server;
    private ExecutorService executorService;
    private McpTokenVerifier tokenVerifier;
    private ScheduledExecutorService deadlines;

    @Inject
    public DefaultMcpRuntime(
            ApplicationSettingsStore settingsStore,
            McpProtocolService protocolService,
            McpHttpAuthorizationService authorizationService,
            ObjectMapper objectMapper
    ) {
        this.settingsStore = settingsStore;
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
        ApplicationSettings applicationSettings;
        try {
            applicationSettings = settingsStore.load();
        } catch (IOException exception) {
            status = new McpRuntimeStatus(McpRuntimeState.FAILED, "", 0, exception.getMessage());
            log.warn("MCP server startup failed because settings could not be loaded", exception);
            return;
        }
        McpSettings mcpSettings = applicationSettings.mcpSettings();
        if (!mcpSettings.enabled()) {
            status = new McpRuntimeStatus(McpRuntimeState.DISABLED, mcpSettings.bindAddress(), mcpSettings.port(), "");
            log.info("MCP server disabled");
            return;
        }
        if (mcpSettings.authorizationMode() == McpAuthorizationMode.TOKEN) {
            if (token == null) {
                status = new McpRuntimeStatus(McpRuntimeState.STOPPED, mcpSettings.bindAddress(), mcpSettings.port(),
                        "Enter a token for this run from Help > MCP Status.");
                return;
            }
            try {
                tokenVerifier = new McpTokenVerifier(token);
            } catch (IllegalArgumentException exception) {
                status = new McpRuntimeStatus(McpRuntimeState.FAILED, mcpSettings.bindAddress(), mcpSettings.port(), exception.getMessage());
                return;
            }
        }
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

    private void handle(HttpExchange exchange, McpSettings settings, McpTokenVerifier token,
                        ScheduledExecutorService timer) throws IOException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(McpHttpIntake.RESPONSE_DEADLINE_SECONDS);
        var timeout = timer.schedule(exchange::close, McpHttpIntake.RESPONSE_DEADLINE_SECONDS, TimeUnit.SECONDS);
        try (exchange) {
            log.info("MCP HTTP request received method={} remote={}", exchange.getRequestMethod(), exchange.getRemoteAddress());
            if (!"POST".equals(exchange.getRequestMethod())) {
                log.info("MCP HTTP request rejected method={} status=405", exchange.getRequestMethod());
                send(exchange, 405, Map.of("error", "MCP endpoint accepts POST only"));
                return;
            }
            if (!McpHttpRequestPolicy.accepts(exchange)) {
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
                request = objectMapper.readValue(body, REQUEST_TYPE);
            } catch (IOException exception) {
                send(exchange, 400, Map.of("error", "Invalid MCP request"));
                return;
            }
            if (request == null) {
                send(exchange, 400, Map.of("error", "Invalid MCP request"));
                return;
            }
            boolean initialize = "initialize".equals(request.get("method")) && request.containsKey("id");
            var identity = authorizationService.authorize(exchange, settings, token, initialize);
            if (identity == null || !identity.isCurrent() || System.nanoTime() >= deadline) {
                log.info("MCP HTTP request rejected method={} status=403", exchange.getRequestMethod());
                send(exchange, 403, Map.of("error", "MCP request is not authorized"));
                return;
            }
            Object response = McpRequestContext.call(identity, () -> protocolService.handle(request));
            if (!identity.isCurrent() || System.nanoTime() >= deadline) {
                send(exchange, 403, Map.of("error", "MCP request authority expired or revoked"));
                return;
            }
            if (response == null) {
                log.info("MCP HTTP request accepted notification status=202");
                exchange.sendResponseHeaders(202, -1);
                return;
            }
            log.info("MCP HTTP request completed status=200");
            send(exchange, 200, response);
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
