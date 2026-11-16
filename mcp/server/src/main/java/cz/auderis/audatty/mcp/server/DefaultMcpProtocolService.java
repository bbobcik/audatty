package cz.auderis.audatty.mcp.server;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.inject.Inject;
import cz.auderis.audatty.mcp.api.McpMethodRegistry;
import cz.auderis.audatty.mcp.api.McpProtocolService;
import cz.auderis.audatty.mcp.api.McpResourceDescriptor;
import cz.auderis.audatty.mcp.api.McpToolAnnotations;
import cz.auderis.audatty.mcp.api.McpToolDescriptor;
import lombok.extern.slf4j.Slf4j;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.MissingResourceException;
import java.util.ResourceBundle;
import java.util.Set;

/**
 * Provides default mcp protocol service behavior for MCP server code.
 */
@Slf4j
public final class DefaultMcpProtocolService implements McpProtocolService {

    static final String PROTOCOL_VERSION = "2025-11-25";
    private static final Set<String> SUPPORTED_PROTOCOL_VERSIONS = Set.of(PROTOCOL_VERSION);
    private static final String SERVER_DESCRIPTION = """
            Audatty is a desktop SSH terminal and connection manager with a Model Context Protocol interface.
            The MCP server exposes bounded, policy-aware access to application status, saved connection profiles, active terminal sessions, diagnostics, terminal control workflows, and SSH probes.
            It is intended for inspection, automation support, and controlled terminal-session workflows while preserving Audatty's normal SSH authentication, host-key verification, input-safety, and redaction policies.
            """;
    private static final String CLIENT_INSTRUCTIONS = """
            Use read-only resources and tools first to inspect application status, connection profiles, active sessions, diagnostics, and available probes.
            Treat mutating terminal-control tools as privileged operations that require the configured MCP exposure policy and an active control grant.
            Request and hold a control grant before sending text, keys, paste payloads, command workflow requests, or cancellation requests to a terminal session.
            Pass the operationId from terminal.command.run to terminal.command.wait, and interpret an unknown result as no verified completion.
            Do not expect this interface to expose raw terminal transcripts, raw paste text, secrets, private key paths, clipboard payloads, or unbounded probe output.
            Read-only tools and resources are intended for inspection and automation planning.
            Mutating tools should be audited and may be rejected by policy, missing grants, session state, timeout, cancellation, or normal SSH verification and authentication failures.
            """;
    private static final Map<String, Object> SERVER_INFO = orderedMap(
            "name", "Audatty",
            "title", "Audatty - advanced SSH client",
            "version", loadBuildVersion(),
            "description", SERVER_DESCRIPTION
    );

    private final McpMethodRegistry registry;
    private final ObjectMapper objectMapper;

    /**
     * Creates a protocol service backed by the discovered MCP method registry.
     */
    @Inject
    public DefaultMcpProtocolService(McpMethodRegistry registry, ObjectMapper objectMapper) {
        this.registry = registry;
        this.objectMapper = objectMapper;
    }

    private static String loadBuildVersion() {
        try {
            return ResourceBundle.getBundle("cz.auderis.audatty.buildinfo.mcp.server.version", Locale.ROOT)
                                 .getString("version");
        } catch (MissingResourceException exception) {
            log.warn("MCP server build version is unavailable (BUILD_VERSION_MISSING). Rebuild Audatty with the Gradle wrapper.");
            return "unknown";
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public Object handle(Map<String, Object> request) {
        Object id = request.get("id");
        String method = String.valueOf(request.get("method"));
        if (!request.containsKey("id")) {
            log.info("MCP notification received method={}", method);
            return null;
        }
        log.info("MCP request received method={} id={}", method, id);
        try {
            Object result = resultFor(method, request);
            log.info("MCP request completed method={} id={}", method, id);
            return success(id, result);
        } catch (IllegalArgumentException exception) {
            log.info("MCP request rejected method={} id={} reason={}", method, id, exception.getMessage());
            return error(id, -32_602, exception.getMessage());
        } catch (RuntimeException exception) {
            log.warn("MCP request failed method={} id={}", method, id, exception);
            return error(id, -32_603, "Internal MCP error");
        }
    }

    private Object resultFor(String method, Map<String, Object> request) {
        return switch (method) {
            case "initialize" -> initializeResult(request);
            case "ping" -> Map.of();
            case "resources/list" -> resourcesListResult();
            case "resources/read" -> resourcesReadResult(request);
            case "tools/list" -> toolsListResult();
            case "tools/call" -> toolsCallResult(request);
            default -> throw new IllegalArgumentException("Unsupported MCP method: " + method);
        };
    }

    /**
     * Coordinates the success helper behavior for the surrounding workflow.
     */
    private Map<String, Object> success(Object id, Object result) {
        return orderedMap(
                "jsonrpc", "2.0",
                "id", id,
                "result", result);
    }

    /**
     * Coordinates the error helper behavior for the surrounding workflow.
     */
    private Map<String, Object> error(Object id, int code, String message) {
        return orderedMap(
                "jsonrpc", "2.0",
                "id", id,
                "error", orderedMap(
                        "code", code,
                        "message", message));
    }

    /**
     * Coordinates the initialize result helper behavior for the surrounding workflow.
     */
    @SuppressWarnings("unchecked")
    private Map<String, Object> initializeResult(Map<String, Object> request) {
        final Map<String, Object> params = (Map<String, Object>) request.getOrDefault("params", Map.of());
        final String requestedProtocolVersion = String.valueOf(params.getOrDefault("protocolVersion", ""));
        final String negotiatedVersion;
        if (SUPPORTED_PROTOCOL_VERSIONS.contains(requestedProtocolVersion)) {
            negotiatedVersion = requestedProtocolVersion;
        } else {
            log.warn("MCP client protocol version not supported: {}", requestedProtocolVersion);
            negotiatedVersion = PROTOCOL_VERSION;
        }
        return orderedMap(
                "protocolVersion", negotiatedVersion,
                "capabilities", orderedMap(
                        "resources", Map.of(),
                        "tools", Map.of()),
                "serverInfo", SERVER_INFO,
                "instructions", CLIENT_INSTRUCTIONS);
    }

    /**
     * Coordinates the resources list result helper behavior for the surrounding workflow.
     */
    private Map<String, Object> resourcesListResult() {
        List<Map<String, Object>> resources = registry.listResources()
                                                      .stream()
                                                      .map(this::resourceMetadata)
                                                      .toList();
        return Map.of("resources", resources);
    }

    /**
     * Converts the current state into the tools list result representation.
     */
    @SuppressWarnings("unchecked")
    private Map<String, Object> resourcesReadResult(Map<String, Object> request) {
        Map<String, Object> params = (Map<String, Object>) request.getOrDefault("params", Map.of());
        String uri = String.valueOf(params.get("uri"));
        Object value = registry.readResource(uri);
        return Map.of(
                "contents",
                List.of(orderedMap(
                        "uri", uri,
                        "mimeType", "application/json",
                        "text", toJson(value)))
        );
    }

    private Map<String, Object> toolsListResult() {
        List<Map<String, Object>> tools = registry.listTools()
                                                  .stream()
                                                  .map(this::toolMetadata)
                                                  .toList();
        return Map.of("tools", tools);
    }

    /**
     * Converts the current state into the to json representation.
     */
    @SuppressWarnings("unchecked")
    private Map<String, Object> toolsCallResult(Map<String, Object> request) {
        Map<String, Object> params = (Map<String, Object>) request.getOrDefault("params", Map.of());
        String name = String.valueOf(params.get("name"));
        Map<String, Object> arguments = (Map<String, Object>) params.getOrDefault("arguments", Map.of());
        Object value = registry.callTool(name, arguments);
        return Map.of(
            "content", List.of(
                orderedMap(
                    "type", "text",
                    "text", toJson(value)
                )
            ),
            "isError", false
        );
    }

    /**
     * Coordinates the ordered map helper behavior for the surrounding workflow.
     */
    private static Map<String, Object> orderedMap(Object... entries) {
        Map<String, Object> result = new LinkedHashMap<>();
        for (int index = 0; index < entries.length; index += 2) {
            result.put(String.valueOf(entries[index]), entries[index + 1]);
        }
        return result;
    }

    /**
     * Coordinates the resource metadata helper behavior for the surrounding workflow.
     */
    private Map<String, Object> resourceMetadata(McpResourceDescriptor resource) {
        Map<String, Object> metadata = orderedMap(
                "uri", resource.uri(),
                "name", resource.name(),
                "mimeType", resource.mimeType());
        if (!resource.description().isBlank()) {
            metadata.put("description", resource.description());
        }
        return metadata;
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Cannot serialize MCP response value", exception);
        }
    }

    /**
     * Converts the current state into the tool metadata representation.
     */
    private Map<String, Object> toolMetadata(McpToolDescriptor tool) {
        Map<String, Object> metadata = orderedMap(
                "name", tool.name(),
                "inputSchema", tool.inputSchema(),
                "annotations", annotations(tool.annotations()));
        if (!tool.description().isBlank()) {
            metadata.put("description", tool.description());
        }
        return metadata;
    }

    /**
     * Coordinates the annotations helper behavior for the surrounding workflow.
     */
    private Map<String, Object> annotations(McpToolAnnotations annotations) {
        Map<String, Object> metadata = orderedMap(
                "readOnlyHint", annotations.readOnlyHint(),
                "destructiveHint", annotations.destructiveHint(),
                "idempotentHint", annotations.idempotentHint(),
                "openWorldHint", annotations.openWorldHint());
        if (!annotations.title().isBlank()) {
            metadata.put("title", annotations.title());
        }
        return metadata;
    }
}
