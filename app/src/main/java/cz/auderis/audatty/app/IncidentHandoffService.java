package cz.auderis.audatty.app;

import cz.auderis.audatty.app.diagnostics.OperationDiagnostics;
import cz.auderis.audatty.app.mcp.AppMcpSessionRegistry;
import cz.auderis.audatty.app.mcp.IncidentHandoffAccess;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import cz.auderis.audatty.app.mcp.EvidenceText;
import cz.auderis.audatty.app.mcp.McpEvidenceReducer;
import cz.auderis.audatty.app.mcp.ProbeEvidenceSource;
import cz.auderis.audatty.mcp.api.McpClientIdentity;
import cz.auderis.audatty.mcp.api.McpCommandEvidence;
import cz.auderis.audatty.mcp.api.McpIncidentHandoff.Receipt;
import cz.auderis.audatty.mcp.api.McpIncidentHandoff.Request;
import lombok.extern.slf4j.Slf4j;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

@Singleton
@Slf4j
final class IncidentHandoffService implements IncidentHandoffAccess {
    private static final Duration TTL = Duration.ofMinutes(10);
    private final Clock clock;
    private final BiFunction<McpCommandEvidence.Ref, McpClientIdentity, McpCommandEvidence.Result> command;
    private final BiFunction<String, McpClientIdentity, Optional<ProbeEvidenceSource.ProbeEvidence>> probe;
    private final BiFunction<String, McpClientIdentity, BooleanSupplier> scope;
    private final LinkedHashMap<String, Draft> drafts = new LinkedHashMap<>();
    private volatile BiConsumer<String, String> present = (session, id) -> {};

    @Inject
    IncidentHandoffService(AppMcpSessionRegistry sessions, ProbeEvidenceSource probes) {
        this(Clock.systemUTC(), sessions::readApprovedEvidence, probes::readRetainedObservation,
                sessions::incidentHandoffGuard);
    }

    IncidentHandoffService(Clock clock,
                           BiFunction<McpCommandEvidence.Ref, McpClientIdentity, McpCommandEvidence.Result> command,
                           BiFunction<String, McpClientIdentity, Optional<ProbeEvidenceSource.ProbeEvidence>> probe,
                           BiFunction<String, McpClientIdentity, BooleanSupplier> scope) {
        this.clock = clock;
        this.command = command;
        this.probe = probe;
        this.scope = scope;
    }

    void setPresenter(BiConsumer<String, String> presenter) { present = presenter; }

    public synchronized Receipt draft(Request request, McpClientIdentity client) {
        expire();
        var permitted = scope.apply(request.sessionId(), client);
        if (!permitted.getAsBoolean()) return refused("CAPABILITY_DENIED", "Choose a currently accessible session.");
        var commandRefs = request.commandRefs() == null ? List.<McpCommandEvidence.Ref>of() : request.commandRefs();
        var probeIds = request.probeOperationIds() == null ? List.<String>of() : request.probeOperationIds();
        String note = request.note() == null ? "" : request.note();
        if ((long) commandRefs.size() + probeIds.size() > IncidentEvidence.MAX_ITEMS || note.length() > 2048
                || note.getBytes(StandardCharsets.UTF_8).length > 2048
                || commandRefs.stream().anyMatch(ref -> ref == null || !request.sessionId().equals(ref.sessionId()))) {
            return refused("DRAFT_LIMIT", "Use at most eight references and a 2 KiB note for this session.");
        }
        if (drafts.size() >= 32) return refused("DRAFT_LIMIT", "Close or review a pending handoff first.");
        String id = UUID.randomUUID().toString();
        var snapshot = new Request(request.sessionId(), List.copyOf(commandRefs), List.copyOf(probeIds), note);
        drafts.put(id, new Draft(snapshot, client, permitted, clock.instant().plus(TTL)));
        log.info("MCP incident handoff drafted handoffId={} sessionId={}", id, request.sessionId());
        javax.swing.SwingUtilities.invokeLater(() -> present.accept(request.sessionId(), id));
        return new Receipt(id, "DRAFTED", "DRAFTED", "Review the proposed evidence in AudaTTY.");
    }

    synchronized Optional<ReviewModel> review(String id) {
        expire();
        var draft = drafts.get(id);
        if (draft == null || !draft.permitted().getAsBoolean()) return Optional.empty();
        var choices = new ArrayList<IncidentEvidenceDialog.Choice>();
        for (var ref : draft.request().commandRefs()) {
            Supplier<Optional<IncidentEvidence.Item>> item = () -> {
                var result = command.apply(ref, draft.client());
                if (result.status() != McpCommandEvidence.Status.AVAILABLE) return Optional.empty();
                String details = "Session " + result.ref().sessionId() + " · Operation " + result.ref().operationId()
                        + " · Evidence " + result.ref().evidenceId() + "\n"
                        + (result.truncated() ? "Excerpt truncated\n" : "")
                        + McpEvidenceReducer.format(result.text());
                return Optional.of(new IncidentEvidence.Item(result.source() + " · " + result.confidence(), result.observedAt() == null ? clock.instant() : result.observedAt(), EvidenceText.bound(details)));
            };
            if (item.get().isPresent()) choices.add(new IncidentEvidenceDialog.Choice("Command " + ref.operationId(), item));
        }
        for (String idRef : draft.request().probeOperationIds()) {
            Supplier<Optional<IncidentEvidence.Item>> item = () -> probe.apply(idRef, draft.client()).map(evidence ->
                    new IncidentEvidence.Item(evidence.observation().source(), evidence.observation().observedAt(),
                            "Profile " + evidence.observation().profileId() + " · Operation "
                                    + evidence.observation().operationId() + " · " + evidence.observation().status()
                                    + "\n" + new java.util.TreeMap<>(evidence.fields())));
            if (item.get().isPresent()) choices.add(new IncidentEvidenceDialog.Choice("Probe " + idRef, item));
        }
        return Optional.of(new ReviewModel(draft.request().note(), List.copyOf(choices),
                () -> draft.permitted().getAsBoolean() && clock.instant().isBefore(draft.expires())));
    }

    synchronized void dismiss(String id) { drafts.remove(id); }

    private void expire() {
        drafts.values().removeIf(draft -> !clock.instant().isBefore(draft.expires()));
    }

    private static Receipt refused(String code, String message) {
        return new Receipt("", "UNAVAILABLE", code, OperationDiagnostics.report(log, "Incident handoff", code, message));
    }

    record ReviewModel(String note, List<IncidentEvidenceDialog.Choice> choices, BooleanSupplier current) {}
    private record Draft(Request request, McpClientIdentity client, BooleanSupplier permitted, Instant expires) {}
}
