package cz.auderis.audatty.app;

import cz.auderis.audatty.mcp.api.McpClientIdentity;
import cz.auderis.audatty.mcp.api.McpStagedCommand.Request;
import cz.auderis.audatty.mcp.api.McpStagedCommand.Result;
import cz.auderis.audatty.mcp.api.McpStagedCommand.Status;
import lombok.extern.slf4j.Slf4j;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletionStage;
import java.util.function.BiFunction;
import java.util.function.BooleanSupplier;

@Slf4j
final class McpStagedCommandService {
    private static final Duration TTL = Duration.ofMinutes(5);
    private static final int MAX_PROPOSALS = 32;
    private final Clock clock;
    private final LinkedHashMap<String, Proposal> proposals = new LinkedHashMap<>();

    McpStagedCommandService(Clock clock) {
        this.clock = clock;
    }

    synchronized Result stage(Request request, McpClientIdentity client, BooleanSupplier current,
                              BiFunction<String, String, CompletionStage<Boolean>> dispatch) {
        expire();
        if (!printableCommand(request.command())) {
            return failure("", Status.UNAVAILABLE, "INVALID_COMMAND", "Provide one printable command of at most 4 KiB.");
        }
        if (!client.allowsControl() || !current.getAsBoolean()) {
            return stale("");
        }
        if (proposals.values().stream().anyMatch(p -> p.session.equals(request.sessionId())
                && (p.result.status() == Status.QUEUED
                || (p.result.status() == Status.STAGED && p.current.getAsBoolean())))) {
            return failure("", Status.UNAVAILABLE, "PROPOSAL_PENDING", "Review or decline the existing proposal.");
        }
        if (proposals.size() == MAX_PROPOSALS) {
            return failure("", Status.UNAVAILABLE, "PROPOSAL_LIMIT", "Wait for an existing proposal to expire.");
        }
        String id = UUID.randomUUID().toString();
        var result = new Result(id, "", Status.STAGED, "STAGED", "");
        proposals.put(id, new Proposal(request.sessionId(), client, current, dispatch, clock.instant().plus(TTL), result));
        log.info("MCP command staged proposalId={} sessionId={}", id, request.sessionId());
        return result;
    }

    synchronized Result read(String id, McpClientIdentity client) {
        expire();
        var proposal = proposals.get(id);
        if (proposal == null || proposal.client != client || !client.allowsControl()) {
            return unavailable();
        }
        if (proposal.result.status() == Status.STAGED && !proposal.current.getAsBoolean()) {
            proposal.result = stale(id);
        }
        return proposal.result;
    }

    Result submit(String id, String reviewedCommand) {
        Proposal proposal;
        String operationId;
        synchronized (this) {
            expire();
            proposal = proposals.get(id);
            if (proposal == null) {
                return unavailable();
            }
            if (proposal.result.status() != Status.STAGED) {
                return proposal.result;
            }
            if (!proposal.current.getAsBoolean()) {
                proposal.result = stale(id);
                return proposal.result;
            }
            if (!printableCommand(reviewedCommand)) {
                return failure(id, Status.UNAVAILABLE, "INVALID_COMMAND", "Provide one printable command of at most 4 KiB.");
            }
            operationId = UUID.randomUUID().toString();
            proposal.result = new Result(id, "", Status.QUEUED, "QUEUED", "");
        }
        proposal.dispatch.apply(operationId, reviewedCommand)
                .whenComplete((written, error) -> completed(proposal, id, operationId, Boolean.TRUE.equals(written)));
        synchronized (this) {
            return proposal.result;
        }
    }

    synchronized CompletionStage<Result> delivered(String id) {
        var proposal = proposals.get(id);
        return proposal == null ? java.util.concurrent.CompletableFuture.completedFuture(unavailable()) : proposal.delivered;
    }

    synchronized void decline(String id) {
        expire();
        var proposal = proposals.get(id);
        if (proposal != null && proposal.result.status() == Status.STAGED) {
            proposal.result = failure(id, Status.DECLINED, "DECLINED", "The operator declined the proposal.");
        }
    }

    private synchronized void completed(Proposal proposal, String id, String operationId, boolean written) {
        proposal.result = written ? new Result(id, operationId, Status.SUBMITTED, "SUBMITTED", "")
                : proposal.current.getAsBoolean()
                ? failure(id, Status.DECLINED, "NOT_WRITTEN", "Check the paste review and terminal status before staging again.")
                : stale(id);
        proposal.delivered.complete(proposal.result);
        if (written) {
            log.info("MCP staged command dispatched proposalId={} operationId={}", id, operationId);
        }
    }

    private void expire() {
        Instant now = clock.instant();
        proposals.values().removeIf(proposal -> !now.isBefore(proposal.expires));
    }

    private static Result unavailable() {
        return new Result("", "", Status.UNAVAILABLE, "PROPOSAL_UNAVAILABLE", "Stage a new command in the current session.");
    }

    private static Result stale(String id) {
        return failure(id, Status.STALE, "CONTEXT_DRIFT", "The target or prompt changed. Stage a new command after checking the session.");
    }

    private static Result failure(String id, Status status, String reason, String message) {
        return new Result(id, "", status, reason, OperationDiagnostics.report(log, "MCP staged command", reason, message));
    }

    private static boolean printableCommand(String command) {
        return command != null && !command.isBlank() && command.length() <= 4096
                && command.getBytes(StandardCharsets.UTF_8).length <= 4096
                && command.codePoints().noneMatch(Character::isISOControl);
    }

    private static final class Proposal {
        final String session;
        final McpClientIdentity client;
        final BooleanSupplier current;
        final BiFunction<String, String, CompletionStage<Boolean>> dispatch;
        final Instant expires;
        final java.util.concurrent.CompletableFuture<Result> delivered = new java.util.concurrent.CompletableFuture<>();
        Result result;

        Proposal(String session, McpClientIdentity client, BooleanSupplier current,
                 BiFunction<String, String, CompletionStage<Boolean>> dispatch, Instant expires, Result result) {
            this.session = Objects.requireNonNull(session);
            this.client = client;
            this.current = current;
            this.dispatch = dispatch;
            this.expires = expires;
            this.result = result;
        }
    }
}
