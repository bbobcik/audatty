package cz.auderis.audatty.mcp.server;

import com.sun.net.httpserver.Headers;
import cz.auderis.audatty.settings.McpAuthorizationMode;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Checks the HTTP binding before a request can prompt for approval or reach the registry. */
final class McpWireProtocol {
    static final String MODERN = "2026-07-28";
    static final String PREFERRED = "2025-11-25";
    static final List<String> HANDSHAKE = List.of(PREFERRED, "2025-06-18");
    static final List<String> SUPPORTED = List.of(MODERN, PREFERRED, "2025-06-18");
    private static final String VERSION = "io.modelcontextprotocol/protocolVersion";
    private static final String CAPABILITIES = "io.modelcontextprotocol/clientCapabilities";
    private static final String HEADER = "MCP-Protocol-Version";

    private McpWireProtocol() {}

    record Rejection(String reason, Map<String, Object> response) {}

    private static Map<?, ?> metadata(Map<String, Object> request) {
        return request.get("params") instanceof Map<?, ?> params && params.get("_meta") instanceof Map<?, ?> meta
                ? meta : Map.of();
    }

    static boolean modern(Map<String, Object> request) {
        return MODERN.equals(metadata(request).get(VERSION));
    }

    static Rejection validate(Headers headers, Map<String, Object> request, McpAuthorizationMode mode) {
        var meta = metadata(request);
        var version = headers.getFirst(HEADER);
        boolean handshake = !meta.containsKey(VERSION) && !headers.containsKey("Mcp-Method")
                && !headers.containsKey("Mcp-Name") && !"server/discover".equals(request.get("method"));
        if (handshake && !MODERN.equals(version)) {
            if (version == null || single(headers, HEADER) && HANDSHAKE.contains(version)) return null;
            return new Rejection("UNSUPPORTED_HANDSHAKE_VERSION", Map.of("error", "Unsupported MCP protocol version"));
        }
        // An approval belongs to a handshake session. Stateless requests cannot establish one.
        if (mode == McpAuthorizationMode.APPROVAL_DIALOG) {
            return new Rejection("HANDSHAKE_REQUIRED", Map.of("error", "Send initialize to request local approval."));
        }
        Object id = request.get("id");
        if (!single(headers, HEADER) || !version.equals(meta.get(VERSION))
                || !single(headers, "Mcp-Method") || !headers.getFirst("Mcp-Method").equals(request.get("method"))) {
            return mismatch(id);
        }
        if (!MODERN.equals(version)) {
            if (!HANDSHAKE.contains(version) && version.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")) {
                return error(id, "UNSUPPORTED_VERSION", -32022, "Unsupported protocol version",
                        Map.of("supported", SUPPORTED, "requested", version));
            }
            return mismatch(id);
        }
        if (!"2.0".equals(request.get("jsonrpc")) || !(meta.get(CAPABILITIES) instanceof Map<?, ?>)
                || request.containsKey("id") && !(id instanceof String || id instanceof Number)) {
            return error(id, "INVALID_REQUEST", -32600, "Invalid Request", Map.of());
        }
        String field = switch ((String) request.get("method")) {
            case "tools/call", "prompts/get" -> "name";
            case "resources/read" -> "uri";
            default -> null;
        };
        if (field == null) return headers.containsKey("Mcp-Name") ? mismatch(id) : null;
        var params = (Map<?, ?>) request.get("params");
        if (!(params.get(field) instanceof String name) || !single(headers, "Mcp-Name")
                || !matchesName(headers.getFirst("Mcp-Name"), name)) return mismatch(id);
        return null;
    }

    private static boolean single(Headers headers, String name) {
        var values = headers.get(name);
        return values != null && values.size() == 1;
    }

    private static boolean matchesName(String header, String value) {
        if (header.startsWith("=?base64?") && header.endsWith("?=")) {
            return header.equals("=?base64?" + Base64.getEncoder().encodeToString(value.getBytes(StandardCharsets.UTF_8)) + "?=");
        }
        return header.equals(value) && !value.isBlank() && value.equals(value.strip())
                && value.chars().allMatch(c -> c >= 32 && c <= 126);
    }

    private static Rejection mismatch(Object id) {
        return error(id, "HEADER_MISMATCH", -32020, "Missing or inconsistent MCP headers", Map.of());
    }

    private static Rejection error(Object id, String reason, int code, String message, Map<String, Object> data) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("jsonrpc", "2.0");
        if (id instanceof String || id instanceof Number) body.put("id", id);
        body.put("error", Map.of("code", code, "message", message, "data", data));
        return new Rejection(reason, body);
    }

    static int responseStatus(Map<String, Object> request, Object response) {
        if (modern(request) && response instanceof Map<?, ?> body && body.get("error") instanceof Map<?, ?> error
                && Integer.valueOf(-32601).equals(error.get("code"))) return 404;
        return 200;
    }
}
