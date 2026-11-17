package cz.auderis.audatty.app;

import cz.auderis.audatty.app.mcp.McpFixtureAccess;
import cz.auderis.audatty.app.mcp.ProbeEvidenceSource;
import cz.auderis.audatty.mcp.api.McpClientIdentity;
import cz.auderis.audatty.mcp.api.McpCommandEvidence;
import cz.auderis.audatty.mcp.api.McpIncidentHandoff;
import cz.auderis.audatty.mcp.api.McpProbeComparison;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;

class IncidentHandoffServiceTest {
    @Test
    void handoffKeepsTheEvidenceObservationTime() {
        var sourceTime = Instant.parse("2026-01-01T00:00:00Z");
        var evidence = McpFixtureAccess.evidence(Clock.fixed(sourceTime, ZoneOffset.UTC));
        var owner = new McpClientIdentity("fixture", true, () -> true);
        var ref = new McpCommandEvidence.Ref("session", "operation", "");
        evidence.register(ref, owner, () -> true);
        evidence.approve(ref, "approved", owner, 0, false).orElseThrow();
        var reviewTime = Clock.fixed(sourceTime.plusSeconds(120), ZoneOffset.UTC);
        var service = new IncidentHandoffService(reviewTime, evidence::read, (operation, client) -> Optional.empty(),
                (session, client) -> () -> true);
        var draft = service.draft(new McpIncidentHandoff.Request("session", List.of(ref), List.of(), ""), owner);
        var item = service.review(draft.handoffId()).orElseThrow().choices().getFirst().sample().get().orElseThrow();
        assertThat(item.observedAt()).isEqualTo(sourceTime);
    }

    @Test
    void revokedCommandDisappearsAndTypedProbeRemainsAvailable() {
        var clock = Clock.fixed(Instant.EPOCH, ZoneOffset.UTC);
        var evidence = McpFixtureAccess.evidence(clock);
        var client = new McpClientIdentity("fixture", true, () -> true);
        var approved = new AtomicBoolean(true);
        var ref = new McpCommandEvidence.Ref("session", "command", "");
        evidence.register(ref, client, approved::get);
        evidence.approve(ref, "withheld command excerpt", client, 0, false).orElseThrow();

        var probe = new ProbeEvidenceSource.ProbeEvidence(new McpProbeComparison.Observation(
                "profile", "probe", Instant.EPOCH, "SSH_NO_PTY_PROBE", "SUCCEEDED", "COMPLETED"), Map.of("version", "6.6.1"));
        var service = new IncidentHandoffService(clock, evidence::read,
                (operation, identity) -> operation.equals("probe") && identity == client ? Optional.of(probe) : Optional.empty(),
                (session, identity) -> () -> identity == client && session.equals("session"));
        var draft = service.draft(new McpIncidentHandoff.Request("session", List.of(ref), List.of("probe"), "Check version"), client);
        assertThat(service.review(draft.handoffId()).orElseThrow().choices()).hasSize(2);
        approved.set(false);
        var review = service.review(draft.handoffId()).orElseThrow();
        assertThat(review.choices()).hasSize(1);
        var items = review.choices().stream().map(choice -> choice.sample().get().orElseThrow()).toList();
        assertThat(IncidentEvidence.preview(items, review.note(), Instant.EPOCH))
                .contains("SSH_NO_PTY_PROBE", "6.6.1", "Check version").doesNotContain("withheld command excerpt");
    }
}
