package cz.auderis.audatty.app;

import com.google.inject.Singleton;
import cz.auderis.audatty.mcp.api.McpSessionOperationResult;
import lombok.extern.slf4j.Slf4j;

import java.util.Objects;

/**
 * Provides app mcp session lifecycle service behavior for desktop application code.
 */

@Singleton
@Slf4j
final class AppMcpSessionLifecycleService {

    private volatile Delegate delegate = Delegate.UNAVAILABLE;

    void install(Delegate delegate) {
        this.delegate = Objects.requireNonNullElse(delegate, Delegate.UNAVAILABLE);
        log.info("MCP session lifecycle delegate installed delegate={}", this.delegate.getClass()
                                                                                      .getName());
    }

    McpSessionOperationResult open(String profileId, String clientId) {
        return delegate.open(profileId, clientId);
    }

    McpSessionOperationResult close(String sessionId, String clientId) {
        return delegate.close(sessionId, clientId);
    }

    McpSessionOperationResult reconnect(String sessionId, String clientId) {
        return delegate.reconnect(sessionId, clientId);
    }

    McpSessionOperationResult select(String sessionId, String clientId) {
        return delegate.select(sessionId, clientId);
    }

    /**
     * Defines the contract for delegate integrations in desktop application code.
     */
    interface Delegate {

        Delegate UNAVAILABLE = new Delegate() {

            /**
             * {@inheritDoc}
             */
            @Override
            public McpSessionOperationResult open(String profileId, String clientId) {
                return unavailable(profileId, "");
            }

            private McpSessionOperationResult unavailable(String profileId, String sessionId) {
                return new McpSessionOperationResult(false, "LIFECYCLE_UNAVAILABLE", "", sessionId, profileId, "");
            }

            /**
             * {@inheritDoc}
             */
            @Override
            public McpSessionOperationResult close(String sessionId, String clientId) {
                return unavailable("", sessionId);
            }

            /**
             * {@inheritDoc}
             */
            @Override
            public McpSessionOperationResult reconnect(String sessionId, String clientId) {
                return unavailable("", sessionId);
            }

            @Override
            public McpSessionOperationResult select(String sessionId, String clientId) {
                return unavailable("", sessionId);
            }
        };

        McpSessionOperationResult open(String profileId, String clientId);

        McpSessionOperationResult close(String sessionId, String clientId);

        McpSessionOperationResult reconnect(String sessionId, String clientId);

        McpSessionOperationResult select(String sessionId, String clientId);
    }
}
