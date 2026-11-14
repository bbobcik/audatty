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
import cz.auderis.audatty.settings.ApplicationSettings;
import cz.auderis.audatty.settings.ApplicationSettingsStore;
import cz.auderis.audatty.settings.McpSettings;
import cz.auderis.audatty.settings.McpAuthorizationMode;
import lombok.extern.slf4j.Slf4j;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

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
            server = HttpServer.create(new InetSocketAddress(mcpSettings.bindAddress(), mcpSettings.port()), 0);
            server.createContext("/mcp", exchange -> handle(exchange, mcpSettings, runningToken));
            executorService = Executors.newVirtualThreadPerTaskExecutor();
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

    private void handle(HttpExchange exchange, McpSettings settings, McpTokenVerifier token) throws IOException {
        try (exchange) {
            log.info("MCP HTTP request received method={} remote={}", exchange.getRequestMethod(), exchange.getRemoteAddress());
            if (!"POST".equals(exchange.getRequestMethod())) {
                log.info("MCP HTTP request rejected method={} status=405", exchange.getRequestMethod());
                send(exchange, 405, Map.of("error", "MCP endpoint accepts POST only"));
                return;
            }
            if (!authorizationService.isAuthorized(exchange, settings, token)) {
                log.info("MCP HTTP request rejected method={} status=403", exchange.getRequestMethod());
                send(exchange, 403, Map.of("error", "MCP request is not authorized"));
                return;
            }
            Map<String, Object> request = objectMapper.readValue(exchange.getRequestBody(), REQUEST_TYPE);
            Object response = protocolService.handle(request);
            if (response == null) {
                log.info("MCP HTTP request accepted notification status=202");
                exchange.sendResponseHeaders(202, -1);
                return;
            }
            log.info("MCP HTTP request completed status=200");
            send(exchange, 200, response);
        } catch (IOException | RuntimeException exception) {
            log.warn(
                    "MCP HTTP request failed method={} remote={}",
                    exchange.getRequestMethod(),
                    exchange.getRemoteAddress(),
                    exception);
            throw exception;
        }
    }

    /**
     * Coordinates the send helper behavior for the surrounding workflow.
     */
    private void send(HttpExchange exchange, int statusCode, Object response) throws IOException {
        byte[] bytes = objectMapper.writeValueAsBytes(response);
        exchange.getResponseHeaders()
                .set("Content-Type", "application/json; charset=utf-8");
        exchange.sendResponseHeaders(statusCode, bytes.length);
        exchange.getResponseBody()
                .write(bytes);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public synchronized void stop() {
        clearToken();
        if (server != null) {
            server.stop(0);
            server = null;
        }
        if (executorService != null) {
            executorService.shutdownNow();
            executorService = null;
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
