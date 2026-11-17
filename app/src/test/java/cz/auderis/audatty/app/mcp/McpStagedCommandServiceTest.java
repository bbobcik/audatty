package cz.auderis.audatty.app.mcp;

import cz.auderis.audatty.mcp.api.McpClientIdentity;
import cz.auderis.audatty.mcp.api.McpStagedCommand.Request;
import cz.auderis.audatty.mcp.api.McpStagedCommand.Status;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Clock;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class McpStagedCommandServiceTest {
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void onlyTheReviewedTextCanReachTheBoundWriter(boolean currentAtReview) {
        var service = new McpStagedCommandService(Clock.systemUTC());
        var client = new McpClientIdentity("reviewer", true, () -> true);
        var current = new AtomicBoolean(true);
        var written = new AtomicReference<String>();
        var stage = service.stage(new Request("s", "printf reviewed", null), client,
                current::get, (id, text) -> {
                    written.set(text);
                    return java.util.concurrent.CompletableFuture.completedFuture(true);
                });

        assertThat(stage.status()).isEqualTo(Status.STAGED);
        assertThat(written.get()).isNull();
        current.set(currentAtReview);
        var result = service.submit(stage.proposalId(), "printf final");
        if (currentAtReview) {
            assertThat(result.status()).isEqualTo(Status.SUBMITTED);
            assertThat(written.get()).isEqualTo("printf final");
        } else {
            assertThat(result.reasonCode()).isEqualTo("CONTEXT_DRIFT");
            assertThat(written.get()).isNull();
        }
    }
}
