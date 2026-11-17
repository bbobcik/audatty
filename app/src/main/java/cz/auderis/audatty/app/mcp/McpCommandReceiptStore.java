package cz.auderis.audatty.app.mcp;

import cz.auderis.audatty.mcp.api.McpClientIdentity;
import cz.auderis.audatty.mcp.api.McpCommandWaitResult;
import cz.auderis.audatty.app.session.CommandReceipt;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

/** Bounded command metadata shared by the writer, shell correlation and MCP readers. */
final class McpCommandReceiptStore {
    private static final int CAPACITY = 32;
    private static final Duration LIFETIME = Duration.ofMinutes(10);
    private final Clock clock;
    private final LinkedHashMap<String, Receipt> receipts = new LinkedHashMap<>();

    private enum State { QUEUED, SENT, COMPLETED, NOT_SENT, OUTCOME_UNKNOWN }

    McpCommandReceiptStore(Clock clock) {
        this.clock = clock;
    }

    synchronized Receipt issue(String id, String session, McpClientIdentity owner,
                               BooleanSupplier authority, BooleanSupplier attempt) {
        prune();
        Receipt receipt = new Receipt(id, session, owner, authority, attempt, clock.instant().plus(LIFETIME));
        receipts.put(id, receipt);
        if (receipts.size() > CAPACITY) {
            receipts.pollFirstEntry();
            notifyAll();
        }
        return receipt;
    }

    synchronized boolean completed(String id) {
        var receipt = receipts.get(id);
        return receipt != null && clock.instant().isBefore(receipt.expires) && receipt.state == State.COMPLETED;
    }

    synchronized String evidenceAvailability(String id) {
        var receipt = receipts.get(id);
        if (receipt == null || !clock.instant().isBefore(receipt.expires)) return "UNAVAILABLE";
        if (receipt.entered && !receipt.started && System.nanoTime() - receipt.admittedAt >= TimeUnit.SECONDS.toNanos(10)) {
            return "MARKERS_MISSING";
        }
        return "PENDING";
    }

    synchronized McpCommandWaitResult await(String session, String id, McpClientIdentity client, int timeoutMillis) {
        var receipt = authorized(session, id, client);
        if (receipt == null) return unavailable();
        var waiter = new Waiter();
        receipt.waiters.add(waiter);
        try {
            if (timeoutMillis < 0) return receipt.result("RESOLVED", "INVALID_TIMEOUT");
            long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(Math.min(timeoutMillis, 5_000));
            while (authorized(session, id, client) == receipt) {
                if (waiter.cancelled) return receipt.result("CANCELLED", "WAIT_CANCELLED");
                if (receipt.resolved()) return receipt.result("RESOLVED", receipt.state.name());
                long remaining = deadline - System.nanoTime();
                if (remaining <= 0) return receipt.result("TIMED_OUT", "UNKNOWN");
                try {
                    TimeUnit.NANOSECONDS.timedWait(this, Math.min(remaining, TimeUnit.MILLISECONDS.toNanos(100)));
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    return authorized(session, id, client) == receipt
                            ? receipt.result("CANCELLED", "WAIT_CANCELLED") : unavailable();
                }
            }
            return unavailable();
        } finally {
            receipt.waiters.remove(waiter);
        }
    }

    synchronized String cancel(String session, String id, McpClientIdentity client, BooleanSupplier grant) {
        var receipt = authorized(session, id, client);
        if (receipt == null || !receipt.attempt.getAsBoolean() || !grant.getAsBoolean()) return "UNAVAILABLE";
        boolean cancelled = false;
        if (!receipt.resolved()) {
            for (var waiter : receipt.waiters) {
                if (!waiter.cancelled) {
                    waiter.cancelled = true;
                    cancelled = true;
                }
            }
        }
        if (cancelled) notifyAll();
        return cancelled ? "WAIT_CANCELLED" : "NO_ACTIVE_WAIT";
    }

    private Receipt authorized(String session, String id, McpClientIdentity client) {
        prune();
        var receipt = receipts.get(id);
        if (receipt == null || receipt.owner != client || !receipt.session.equals(session)
                || !receipt.authority.getAsBoolean()) return null;
        return receipt;
    }

    private void prune() {
        var now = clock.instant();
        if (receipts.values().removeIf(receipt -> !now.isBefore(receipt.expires))) notifyAll();
    }

    private static McpCommandWaitResult unavailable() {
        return new McpCommandWaitResult(false, "UNAVAILABLE", "", "LOW", null, null, "", null, "UNAVAILABLE");
    }

    private static final class Waiter {
        private boolean cancelled;
    }

    final class Receipt implements CommandReceipt {
        private final String id;
        private final String session;
        private final McpClientIdentity owner;
        private final BooleanSupplier authority;
        private final BooleanSupplier attempt;
        private final Instant expires;
        private final List<Waiter> waiters = new ArrayList<>();
        private State state = State.QUEUED;
        private boolean entered;
        private boolean started;
        private long admittedAt;
        private Integer exitStatus;
        private Instant completedAt;
        private Integer pendingExitStatus;
        private Instant pendingCompletionTime;
        private boolean settled;

        private Receipt(String id, String session, McpClientIdentity owner, BooleanSupplier authority,
                        BooleanSupplier attempt, Instant expires) {
            this.id = id;
            this.session = session;
            this.owner = owner;
            this.authority = authority;
            this.attempt = attempt;
            this.expires = expires;
        }

        public void enteringWrite() {
            synchronized (McpCommandReceiptStore.this) {
                admittedAt = System.nanoTime();
                entered = true;
            }
        }

        public void started() {
            synchronized (McpCommandReceiptStore.this) {
                started = true;
            }
        }

        public void written(WriteDisposition disposition) {
            synchronized (McpCommandReceiptStore.this) {
                settled = true;
                if (state == State.QUEUED) {
                    state = switch (disposition) {
                        case NOT_SENT -> State.NOT_SENT;
                        case SENT -> State.SENT;
                        case OUTCOME_UNKNOWN -> State.OUTCOME_UNKNOWN;
                    };
                    if (disposition != WriteDisposition.NOT_SENT && pendingExitStatus != null) {
                        publishCompletion(pendingExitStatus, pendingCompletionTime);
                    }
                    McpCommandReceiptStore.this.notifyAll();
                }
                pendingExitStatus = null;
                pendingCompletionTime = null;
            }
        }

        public void completed(int status, Instant at) {
            synchronized (McpCommandReceiptStore.this) {
                if (entered && (state == State.QUEUED || state == State.SENT || state == State.OUTCOME_UNKNOWN)
                        && attempt.getAsBoolean()) {
                    if (settled) {
                        publishCompletion(status, at);
                        McpCommandReceiptStore.this.notifyAll();
                    } else {
                        pendingExitStatus = status;
                        pendingCompletionTime = at;
                    }
                }
            }
        }

        private void publishCompletion(int status, Instant at) {
            state = State.COMPLETED;
            exitStatus = status;
            completedAt = at;
        }

        private boolean resolved() {
            if ((state == State.SENT || state == State.QUEUED && entered)
                    && pendingExitStatus == null && !attempt.getAsBoolean()) {
                state = State.OUTCOME_UNKNOWN;
            }
            return state != State.QUEUED && state != State.SENT;
        }

        private McpCommandWaitResult result(String disposition, String reason) {
            boolean completed = state == State.COMPLETED;
            String code = completed && "RESOLVED".equals(disposition) ? "COMMAND_COMPLETED" : reason;
            return new McpCommandWaitResult(completed, code, session, completed ? "MEDIUM" : "LOW",
                    exitStatus, completedAt, id, state.name(), disposition);
        }
    }
}
