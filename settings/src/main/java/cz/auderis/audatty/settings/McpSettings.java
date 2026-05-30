package cz.auderis.audatty.settings;

/**
 * Application-level MCP server settings.
 *
 * <p>These settings control the local endpoint itself; saved-profile exposure
 * is controlled separately by {@link McpAccessPreset}.</p>
 */
public record McpSettings(
        boolean enabled,
        String bindAddress,
        int port,
        McpAuthorizationMode authorizationMode,
        String accessToken,
        String accessTokenHttpHeader
) {

    public static final String DEFAULT_BIND_ADDRESS = "127.0.0.1";
    public static final int DEFAULT_PORT = 37_701;
    public static final String DEFAULT_ACCESS_TOKEN_HTTP_HEADER = "X-Audatty-MCP-Token";

    public McpSettings {
        if (bindAddress == null || bindAddress.isBlank()) {
            bindAddress = DEFAULT_BIND_ADDRESS;
        }
        if (!DEFAULT_BIND_ADDRESS.equals(bindAddress)) {
            throw new IllegalArgumentException("MCP bind address must be 127.0.0.1");
        }
        if (port <= 0 || port > 65_535) {
            throw new IllegalArgumentException("MCP port must be between 1 and 65535");
        }
        if (authorizationMode == null) {
            authorizationMode = McpAuthorizationMode.APPROVAL_DIALOG;
        }
        if (accessToken == null) {
            accessToken = "";
        }
        if (accessTokenHttpHeader == null || accessTokenHttpHeader.isBlank()) {
            accessTokenHttpHeader = DEFAULT_ACCESS_TOKEN_HTTP_HEADER;
        }
    }

    /**
     * Handles the defaults operation.
     */
    public static McpSettings defaults() {
        return new McpSettings(
                false,
                DEFAULT_BIND_ADDRESS,
                DEFAULT_PORT,
                McpAuthorizationMode.APPROVAL_DIALOG,
                "",
                DEFAULT_ACCESS_TOKEN_HTTP_HEADER);
    }
}
