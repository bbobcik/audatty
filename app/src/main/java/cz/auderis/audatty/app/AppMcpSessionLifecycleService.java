package cz.auderis.audatty.app;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import cz.auderis.audatty.mcp.api.McpClientIdentity;
import cz.auderis.audatty.mcp.api.McpSessionOperationResult;
import lombok.extern.slf4j.Slf4j;

import javax.swing.SwingUtilities;
import java.util.ArrayDeque;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Accepts desktop lifecycle requests and revalidates their authority before executing them. */
@Singleton
@Slf4j
final class AppMcpSessionLifecycleService {

    private static final int MAX_PENDING_LIFECYCLE_REQUESTS = 32;
    private final AppMcpSessionRegistry registry;
    private final Consumer<Runnable> queue;
    private final AtomicLong operationIds = new AtomicLong();
    private final ArrayDeque<Runnable> pending = new ArrayDeque<>();
    private boolean running;
    private volatile Delegate delegate;

    @Inject
    AppMcpSessionLifecycleService(AppMcpSessionRegistry registry) {
        this(registry, SwingUtilities::invokeLater);
    }

    AppMcpSessionLifecycleService(AppMcpSessionRegistry registry, Consumer<Runnable> queue) {
        this.registry = registry;
        this.queue = queue;
    }

    void install(Delegate delegate) {
        this.delegate = delegate;
    }

    McpSessionOperationResult open(String profileId, McpClientIdentity client) {
        var permit = registry.permitProfile(profileId, client);
        if (permit == null) {
            String reason = registry.visibleProfile(profileId) == null ? "PROFILE_NOT_FOUND" : "CAPABILITY_DENIED";
            return rejected(reason, "", "");
        }
        return submit(Action.OPEN, "", permit, client, () -> true);
    }

    McpSessionOperationResult close(String sessionId, McpClientIdentity client) {
        return sessionAction(Action.CLOSE, sessionId, client);
    }

    McpSessionOperationResult reconnect(String sessionId, McpClientIdentity client) {
        return sessionAction(Action.RECONNECT, sessionId, client);
    }

    McpSessionOperationResult select(String sessionId, McpClientIdentity client) {
        return sessionAction(Action.SELECT, sessionId, client);
    }

    private McpSessionOperationResult sessionAction(Action action, String sessionId, McpClientIdentity client) {
        var permit = registry.permitSession(sessionId, client);
        if (permit == null) {
            return rejected(registry.canSeeSession(sessionId) ? "CAPABILITY_DENIED" : "SESSION_NOT_FOUND", sessionId, "");
        }
        BooleanSupplier grant = action == Action.SELECT ? () -> true : registry.controlGuard(sessionId, client);
        if (!grant.getAsBoolean()) {
            return rejected("CONTROL_GRANT_REQUIRED", sessionId, permit.profile().id());
        }
        return submit(action, sessionId, permit, client, grant);
    }

    private McpSessionOperationResult submit(Action action, String sessionId, AppMcpProfileAuthority.Permit permit,
                                            McpClientIdentity client, BooleanSupplier grant) {
        var target = delegate;
        String profileId = permit.profile().id();
        if (target == null) {
            return rejected("LIFECYCLE_UNAVAILABLE", sessionId, profileId);
        }
        String operationId = "lifecycle-" + operationIds.incrementAndGet();
        BooleanSupplier permitted = () -> target == delegate && permit.isCurrent() && grant.getAsBoolean()
                && (sessionId.isEmpty() || registry.canSeeSession(sessionId));
        boolean enqueued = enqueue(() -> {
            if (permitted.getAsBoolean()) {
                target.run(action, profileId, sessionId, permitted);
            } else {
                log.info("MCP lifecycle cancelled operationId={} action={} clientId={} profileId={} sessionId={} reason=REVOKED",
                        operationId, action, client, profileId, sessionId);
            }
        });
        if (!enqueued) {
            return rejected("LIFECYCLE_BUSY", sessionId, profileId);
        }
        return new McpSessionOperationResult(true, action.name() + "_REQUESTED", operationId, sessionId, profileId, "");
    }

    private synchronized boolean enqueue(Runnable operation) {
        if (pending.size() + (running ? 1 : 0) >= MAX_PENDING_LIFECYCLE_REQUESTS) {
            return false;
        }
        pending.addLast(operation);
        scheduleNext();
        return true;
    }

    /** Keeps a modal dialog's nested event loop from starting a second MCP action. */
    private synchronized void scheduleNext() {
        if (running || pending.isEmpty()) {
            return;
        }
        Runnable operation = pending.removeFirst();
        running = true;
        queue.accept(() -> {
            try {
                operation.run();
            } finally {
                synchronized (this) {
                    running = false;
                    scheduleNext();
                }
            }
        });
    }

    private McpSessionOperationResult rejected(String reason, String sessionId, String profileId) {
        return new McpSessionOperationResult(false, reason, "", Objects.requireNonNullElse(sessionId, ""), profileId, "");
    }

    enum Action { OPEN, CLOSE, RECONNECT, SELECT }

    @FunctionalInterface
    interface Delegate {
        void run(Action action, String profileId, String sessionId, BooleanSupplier permitted);
    }
}
