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
import java.util.Map;

/**
 * Provides default mcp protocol service behavior for MCP server code.
 */

@Slf4j
public final class DefaultMcpProtocolService implements McpProtocolService {

    static final String PROTOCOL_VERSION = "2025-11-25";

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
            case "initialize" -> initializeResult();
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
    private Map<String, Object> initializeResult() {
        return orderedMap(
                "protocolVersion", PROTOCOL_VERSION,
                "capabilities", orderedMap(
                        "resources", Map.of(),
                        "tools", Map.of()),
                "serverInfo", orderedMap(
                        "name", "Audatty",
                        "version", "0.1.0-SNAPSHOT"));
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
                        "text", toJson(value))));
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
                "content",
                List.of(orderedMap(
                        "type", "text",
                        "text", toJson(value))),
                "isError",
                false);
    }

    /**
     * Coordinates the ordered map helper behavior for the surrounding workflow.
     */
    private Map<String, Object> orderedMap(Object... entries) {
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
        if (!resource.description()
                     .isBlank()) {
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
        if (!tool.description()
                 .isBlank()) {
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
        if (!annotations.title()
                        .isBlank()) {
            metadata.put("title", annotations.title());
        }
        return metadata;
    }
}
