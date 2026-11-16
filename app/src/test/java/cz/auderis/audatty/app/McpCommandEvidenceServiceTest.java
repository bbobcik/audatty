package cz.auderis.audatty.app;

import cz.auderis.audatty.mcp.api.McpClientIdentity;
import cz.auderis.audatty.mcp.api.McpCommandEvidence;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.util.concurrent.atomic.AtomicBoolean;

import static cz.auderis.audatty.mcp.api.McpCommandEvidence.Status.AVAILABLE;
import static cz.auderis.audatty.mcp.api.McpCommandEvidence.Status.PENDING_REVIEW;
import static cz.auderis.audatty.mcp.api.McpCommandEvidence.Status.UNAVAILABLE;
import static org.assertj.core.api.Assertions.assertThat;

class McpCommandEvidenceServiceTest {
    @Test
    void onlyTheApprovedCurrentClientCanReadTheExactExcerpt() {
        var service = new McpCommandEvidenceService(Clock.systemUTC());
        var client = new McpClientIdentity("same-label", true, () -> true);
        var other = new McpClientIdentity("same-label", true, () -> true);
        var permitted = new AtomicBoolean(true);
        var operation = new McpCommandEvidence.Ref("session", "operation", "");

        service.register(operation, client, permitted::get);
        assertThat(service.read(operation, client).status()).isEqualTo(PENDING_REVIEW);
        assertThat(service.read(operation, other).status()).isEqualTo(UNAVAILABLE);
        var reference = service.approve(operation, "selected output", client, 7, false).orElseThrow();
        assertThat(service.read(reference, client).status()).isEqualTo(AVAILABLE);
        assertThat(service.read(reference, client).text()).isEqualTo("selected output");
        assertThat(service.read(reference, other).text()).isEmpty();
        permitted.set(false);
        assertThat(service.read(reference, client).status()).isEqualTo(UNAVAILABLE);
        assertThat(service.list("session", client)).isEmpty();
    }

    @Test
    void byteLimitPreservesWholeUnicodeCharacters() {
        String prefix = "x".repeat(8191);
        assertThat(McpCommandEvidenceService.bound(prefix + "💡")).isEqualTo(prefix);
    }
}
