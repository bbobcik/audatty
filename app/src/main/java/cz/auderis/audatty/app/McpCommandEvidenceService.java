package cz.auderis.audatty.app;

import cz.auderis.audatty.mcp.api.McpClientIdentity;
import cz.auderis.audatty.mcp.api.McpCommandEvidence.Ref;
import cz.auderis.audatty.mcp.api.McpCommandEvidence.Result;
import cz.auderis.audatty.mcp.api.McpCommandEvidence.Status;
import lombok.extern.slf4j.Slf4j;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BooleanSupplier;

@Slf4j
final class McpCommandEvidenceService {
    private static final Duration RETENTION = Duration.ofMinutes(10);
    private static final int MAX_ENTRIES = 32;
    private static final int MAX_BYTES = 8192;
    private static final Result UNAVAILABLE = new Result(Status.UNAVAILABLE, null, "", null, "", "", false);

    private final Clock clock;
    private final LinkedHashMap<Key, Entry> operations = new LinkedHashMap<>();

    McpCommandEvidenceService(Clock clock) {
        this.clock = clock;
    }

    synchronized void register(Ref operation, McpClientIdentity recipient, BooleanSupplier permitted) {
        register(operation, recipient, permitted, () -> true);
    }

    synchronized void register(Ref operation, McpClientIdentity recipient, BooleanSupplier permitted,
                               BooleanSupplier currentCapture) {
        expire();
        if (recipient == null || !recipient.allowsControl() || !permitted.getAsBoolean() || !currentCapture.getAsBoolean()) {
            return;
        }
        operations.putIfAbsent(Key.of(operation), new Entry(recipient, permitted, currentCapture, clock.instant().plus(RETENTION), null));
        while (operations.size() > MAX_ENTRIES) {
            operations.pollFirstEntry();
        }
    }

    synchronized Optional<Ref> approve(Ref operation, String reviewedExcerpt, McpClientIdentity recipient,
                                       Integer exitStatus, boolean truncated) {
        return approve(operation, reviewedExcerpt, recipient, exitStatus, truncated, "OSC133_RENDERED_RANGE", "MEDIUM");
    }

    synchronized Optional<Ref> approve(Ref operation, String reviewedExcerpt, McpClientIdentity recipient,
                                       Integer exitStatus, boolean truncated, String source, String confidence) {
        return approve(operation, reviewedExcerpt, recipient, exitStatus, truncated, source, confidence, clock.instant());
    }

    synchronized Optional<Ref> approve(Ref operation, String reviewedExcerpt, McpClientIdentity recipient,
                                       Integer exitStatus, boolean truncated, String source, String confidence, Instant observedAt) {
        expire();
        var key = Key.of(operation);
        var entry = operations.get(key);
        if (!visible(entry, recipient) || !entry.currentCapture().getAsBoolean() || entry.result() != null
                || reviewedExcerpt.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) {
            return Optional.empty();
        }
        var reference = new Ref(operation.sessionId(), operation.operationId(), UUID.randomUUID().toString());
        var result = new Result(Status.AVAILABLE, reference, reviewedExcerpt, exitStatus,
                source, confidence, truncated, observedAt, "AVAILABLE");
        operations.put(key, new Entry(recipient, entry.permitted(), entry.currentCapture(), entry.expiresAt(), result));
        log.info("MCP command evidence approved sessionId={} operationId={} chars={}",
                reference.sessionId(), reference.operationId(), reviewedExcerpt.length());
        return Optional.of(reference);
    }

    synchronized Result read(Ref reference, McpClientIdentity client) {
        expire();
        var entry = operations.get(Key.of(reference));
        if (!visible(entry, client)) {
            return UNAVAILABLE;
        }
        boolean byOperation = reference.evidenceId() == null || reference.evidenceId().isEmpty();
        var result = entry.result();
        if (!byOperation && (result == null || !Objects.equals(result.ref().evidenceId(), reference.evidenceId()))) {
            return UNAVAILABLE;
        }
        if (!entry.currentCapture().getAsBoolean()) {
            return new Result(Status.UNAVAILABLE, null, "", null, "", "", false, null, "CAPTURE_INVALIDATED");
        }
        if (result == null) {
            return new Result(Status.PENDING_REVIEW, reference, "", null, "", "", false, null, "REVIEW_REQUIRED");
        }
        log.info("MCP command evidence read sessionId={} operationId={} chars={}",
                result.ref().sessionId(), result.ref().operationId(), result.text().length());
        return result;
    }

    synchronized List<Ref> list(String sessionId, McpClientIdentity client) {
        expire();
        return operations.entrySet().stream()
                .filter(item -> Objects.equals(item.getKey().sessionId(), sessionId))
                .map(java.util.Map.Entry::getValue)
                .filter(entry -> entry.result() != null && visible(entry, client) && entry.currentCapture().getAsBoolean())
                .map(entry -> entry.result().ref()).toList();
    }

    static String bound(String text) {
        int length = Math.min(text.length(), MAX_BYTES);
        int bytes = 0;
        int end = 0;
        while (end < length) {
            int point = text.codePointAt(end);
            bytes += point <= 0x7f ? 1 : point <= 0x7ff ? 2 : point <= 0xffff ? 3 : 4;
            if (bytes > MAX_BYTES) {
                break;
            }
            end += Character.charCount(point);
        }
        return text.substring(0, end);
    }

    private static boolean visible(Entry entry, McpClientIdentity client) {
        return entry != null && entry.recipient() == client && client.allowsControl() && entry.permitted().getAsBoolean();
    }

    private void expire() {
        Instant now = clock.instant();
        operations.values().removeIf(entry -> !now.isBefore(entry.expiresAt()));
    }

    private record Entry(McpClientIdentity recipient, BooleanSupplier permitted, BooleanSupplier currentCapture, Instant expiresAt, Result result) {}

    private record Key(String sessionId, String operationId) {
        static Key of(Ref ref) {
            return new Key(ref.sessionId(), ref.operationId());
        }
    }
}
