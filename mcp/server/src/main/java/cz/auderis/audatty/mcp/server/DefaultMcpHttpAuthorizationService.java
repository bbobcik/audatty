package cz.auderis.audatty.mcp.server;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import com.sun.net.httpserver.HttpExchange;
import cz.auderis.audatty.mcp.api.McpAccessControl;
import cz.auderis.audatty.mcp.api.McpApprovalHandler;
import cz.auderis.audatty.mcp.api.McpClientIdentity;
import cz.auderis.audatty.settings.McpSettings;
import lombok.extern.slf4j.Slf4j;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicLong;

/** Listener-scoped principals and local client admission. */
@Slf4j
@Singleton
final class DefaultMcpHttpAuthorizationService implements McpHttpAuthorizationService, McpAccessControl {
    static final String SESSION_HEADER = "Mcp-Session-Id";
    static final int MAX_APPROVED_CLIENTS = 64;
    static final Duration APPROVAL_LIFETIME = Duration.ofMinutes(15);
    private final McpApprovalHandler approvalHandler;
    private final Clock clock;
    private final Semaphore approvalSlot = new Semaphore(1);
    private final Map<String, Approval> approvals = new HashMap<>();
    private final AtomicLong generation = new AtomicLong();
    private final AtomicLong principalIds = new AtomicLong();
    private final SecureRandom random = new SecureRandom();
    private McpClientIdentity tokenPrincipal;
    private boolean autoApproveLocalClients;

    @Inject
    DefaultMcpHttpAuthorizationService(McpApprovalHandler approvalHandler) {
        this(approvalHandler, Clock.systemUTC());
    }

    DefaultMcpHttpAuthorizationService(McpApprovalHandler approvalHandler, Clock clock) {
        this.approvalHandler = approvalHandler;
        this.clock = clock;
    }

    @Override
    public synchronized void resetApprovals() {
        generation.incrementAndGet();
        approvals.clear();
        tokenPrincipal = null;
        autoApproveLocalClients = false;
        log.info("MCP request authority reset");
    }

    @Override
    public McpClientIdentity authorize(HttpExchange exchange, McpSettings settings, McpTokenVerifier token, boolean initialize) {
        long epoch = generation.get();
        return switch (settings.authorizationMode()) {
            case NONE -> new McpClientIdentity("anonymous", false, () -> generation.get() == epoch);
            case TOKEN -> token != null && token.matches(exchange.getRequestHeaders().get(settings.accessTokenHttpHeader()))
                    ? tokenIdentity(epoch) : null;
            case APPROVAL_DIALOG -> approvedIdentity(exchange, initialize, epoch);
        };
    }

    private synchronized McpClientIdentity tokenIdentity(long epoch) {
        if (generation.get() != epoch) {
            return null;
        }
        if (tokenPrincipal == null) {
            tokenPrincipal = new McpClientIdentity("token-" + principalIds.incrementAndGet(), true,
                    () -> generation.get() == epoch);
        }
        return tokenPrincipal;
    }

    static boolean hasContinuation(HttpExchange exchange) {
        var headers = exchange.getRequestHeaders().get(SESSION_HEADER);
        return headers != null && headers.size() == 1 && headers.getFirst().matches("[A-Za-z0-9_-]{43}");
    }

    private McpClientIdentity approvedIdentity(HttpExchange exchange, boolean initialize, long epoch) {
        var headers = exchange.getRequestHeaders().get(SESSION_HEADER);
        if (headers != null) {
            if (!hasContinuation(exchange)) {
                return null;
            }
            synchronized (this) {
                Approval approval = approvals.get(digest(headers.getFirst()));
                return approval != null && approval.identity().isCurrent() ? approval.identity() : null;
            }
        }
        if (!initialize || !exchange.getRemoteAddress().getAddress().isLoopbackAddress()) {
            return null;
        }
        synchronized (this) {
            approvals.values().removeIf(approval -> !clock.instant().isBefore(approval.expiresAt()));
            if (generation.get() != epoch || approvals.size() >= MAX_APPROVED_CLIENTS) {
                return null;
            }
            if (autoApproveLocalClients) {
                return issueApproval(exchange, epoch, nextClientId(), true);
            }
            if (!approvalSlot.tryAcquire()) {
                return null;
            }
        }
        try {
            String clientId = nextClientId();
            String description = clientId + " at " + exchange.getRemoteAddress().getAddress().getHostAddress();
            var decision = approvalHandler.approve(description);
            if (decision == null || decision == McpApprovalHandler.Decision.DENY) {
                return null;
            }
            synchronized (this) {
                if (generation.get() != epoch) {
                    return null;
                }
                if (decision == McpApprovalHandler.Decision.ALLOW_FOR_LISTENER_RUN) {
                    autoApproveLocalClients = true;
                    log.info("MCP automatic local approval enabled for this listener run clientId={}", clientId);
                }
                return issueApproval(exchange, epoch, clientId, false);
            }
        } finally {
            approvalSlot.release();
        }
    }

    private String nextClientId() {
        return "approved-" + principalIds.incrementAndGet();
    }

    private McpClientIdentity issueApproval(HttpExchange exchange, long epoch, String clientId, boolean automatic) {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String credential = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        Instant expires = clock.instant().plus(APPROVAL_LIFETIME);
        var identity = new McpClientIdentity(clientId, true,
                () -> generation.get() == epoch && clock.instant().isBefore(expires));
        approvals.put(digest(credential), new Approval(identity, expires));
        exchange.getResponseHeaders().set(SESSION_HEADER, credential);
        log.info("MCP client approved clientId={} automatic={}", clientId, automatic);
        return identity;
    }

    private static String digest(String credential) {
        try {
            return Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-256")
                    .digest(credential.getBytes(StandardCharsets.US_ASCII)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 unavailable", exception);
        }
    }

    private record Approval(McpClientIdentity identity, Instant expiresAt) { }
}
