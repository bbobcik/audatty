package cz.auderis.audatty.mcp.server;

import com.sun.net.httpserver.HttpExchange;

/** The endpoint serves local native clients only; browser origins are deliberately unsupported. */
final class McpHttpRequestPolicy {
    static final int MAX_BODY_BYTES = 65_536;

    private McpHttpRequestPolicy() { }

    static boolean accepts(HttpExchange exchange) {
        if (!"/mcp".equals(exchange.getRequestURI().getRawPath()) || exchange.getRequestURI().getRawQuery() != null
                || exchange.getRequestURI().isAbsolute() || exchange.getRequestHeaders().containsKey("Origin")) {
            return false;
        }
        var hosts = exchange.getRequestHeaders().get("Host");
        if (hosts == null || hosts.size() != 1) {
            return false;
        }
        int port = exchange.getLocalAddress().getPort();
        String host = hosts.getFirst();
        return host.equals("127.0.0.1:" + port) || host.equalsIgnoreCase("localhost:" + port);
    }
}
