package cz.auderis.audatty.mcp.api;

/**
 * Result of an MCP request to acquire or release exclusive terminal control.
 *
 * @param granted             whether the requested client now controls the session
 * @param reasonCode          stable machine-readable outcome code
 * @param sessionId           target session identifier
 * @param clientId            requested client identity label
 * @param controllingClientId current controlling client identity label, when any
 */
public record McpControlGrantResult(
        boolean granted,
        String reasonCode,
        String sessionId,
        String clientId,
        String controllingClientId
) {
}
