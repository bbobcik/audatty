package cz.auderis.audatty.mcp.server;

import com.sun.net.httpserver.HttpExchange;
import com.google.inject.Inject;
import cz.auderis.audatty.mcp.api.McpApprovalHandler;
import cz.auderis.audatty.settings.McpAuthorizationMode;
import cz.auderis.audatty.settings.McpSettings;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

final class DefaultMcpHttpAuthorizationService implements McpHttpAuthorizationService {

    private final McpApprovalHandler approvalHandler;
    private final Set<String> approvedRemoteAddresses = ConcurrentHashMap.newKeySet();

    @Inject
    DefaultMcpHttpAuthorizationService(McpApprovalHandler approvalHandler) {
        this.approvalHandler = approvalHandler;
    }

    @Override
    public boolean isAuthorized(HttpExchange exchange, McpSettings settings) {
        return switch (settings.authorizationMode()) {
            case NONE -> true;
            case TOKEN -> isTokenAuthorized(exchange, settings);
            case APPROVAL_DIALOG -> isApproved(exchange);
        };
    }

    private boolean isTokenAuthorized(HttpExchange exchange, McpSettings settings) {
        String expectedToken = settings.accessToken();
        if (expectedToken == null || expectedToken.isBlank()) {
            return false;
        }
        String actualToken = exchange.getRequestHeaders().getFirst(settings.accessTokenHttpHeader());
        return expectedToken.equals(actualToken);
    }

    private boolean isApproved(HttpExchange exchange) {
        String remoteAddress = exchange.getRemoteAddress().getAddress().getHostAddress();
        if (approvedRemoteAddresses.contains(remoteAddress)) {
            return true;
        }
        if (approvalHandler.approve(remoteAddress)) {
            approvedRemoteAddresses.add(remoteAddress);
            return true;
        }
        return false;
    }
}
