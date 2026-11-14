package cz.auderis.audatty.mcp.server;

import com.sun.net.httpserver.HttpExchange;
import com.google.inject.Inject;
import com.google.inject.Singleton;
import cz.auderis.audatty.mcp.api.McpAccessControl;
import cz.auderis.audatty.mcp.api.McpApprovalHandler;
import cz.auderis.audatty.settings.McpAuthorizationMode;
import cz.auderis.audatty.settings.McpSettings;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Provides default mcp http authorization service behavior for MCP server code.
 */

@Slf4j
@Singleton
@RequiredArgsConstructor(access = AccessLevel.PACKAGE, onConstructor_ = @Inject)
final class DefaultMcpHttpAuthorizationService implements McpHttpAuthorizationService, McpAccessControl {

    private final McpApprovalHandler approvalHandler;
    private final Set<String> approvedRemoteAddresses = ConcurrentHashMap.newKeySet();

    /**
     * {@inheritDoc}
     */
    @Override
    public void resetApprovals() {
        int count = approvedRemoteAddresses.size();
        approvedRemoteAddresses.clear();
        log.info("MCP access approvals reset revokedRemoteAddressCount={}", count);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean isAuthorized(HttpExchange exchange, McpSettings settings, McpTokenVerifier token) {
        log.trace("Authorizing MCP HTTP request remote={} mode={}", exchange.getRemoteAddress(), settings.authorizationMode());
        return switch (settings.authorizationMode()) {
            case NONE -> true;
            case TOKEN -> token != null && token.matches(exchange.getRequestHeaders().get(settings.accessTokenHttpHeader()));
            case APPROVAL_DIALOG -> isApproved(exchange);
        };
    }

    /**
     * Returns whether is approved is true for the current state.
     */
    private boolean isApproved(HttpExchange exchange) {
        String remoteAddress = exchange.getRemoteAddress()
                                       .getAddress()
                                       .getHostAddress();
        if (approvedRemoteAddresses.contains(remoteAddress)) {
            log.debug("MCP approval authorization reused remoteAddress={}", remoteAddress);
            return true;
        }
        if (approvalHandler.approve(remoteAddress)) {
            approvedRemoteAddresses.add(remoteAddress);
            log.info("MCP approval authorization accepted remoteAddress={}", remoteAddress);
            return true;
        }
        log.warn("MCP approval authorization rejected remoteAddress={}", remoteAddress);
        return false;
    }
}
