package cz.auderis.audatty.app;

import cz.auderis.audatty.mcp.api.McpClientIdentity;
import cz.auderis.audatty.mcp.api.McpWatch.Event;
import cz.auderis.audatty.mcp.api.McpWatch.Kind;
import org.junit.jupiter.api.Test;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;

class McpWatchServiceTest {
    @Test
    void cursorGapReturnsTerminalResultButRevokedAccessReturnsNothing() {
        var now = Instant.EPOCH;
        var watches = new McpWatchService(Clock.fixed(now, ZoneOffset.UTC));
        var owner = new McpClientIdentity("test agent", true, () -> true);
        var permitted = new AtomicBoolean(true);
        watches.register("session", "operation", client -> client == owner && permitted.get());
        String id = watches.start("session", "operation", owner);
        for (int index = 0; index < 70; index++) {
            watches.publish("session", new Event(0, "operation", Kind.OPERATOR_ATTENTION, now,
                    "ALTERNATE_SCREEN", "LOW", null));
        }
        watches.publish("session", new Event(0, "operation", Kind.COMPLETED, now, "OSC133", "MEDIUM", null));
        var page = watches.read(id, 0, owner);
        assertThat(page.gap()).isTrue();
        assertThat(page.events()).hasSize(32);
        assertThat(page.nextCursor()).isEqualTo(page.events().getLast().cursor());
        assertThat(page.terminalEvent().kind()).isEqualTo(Kind.COMPLETED);
        permitted.set(false);
        assertThat(watches.read(id, 0, owner).events()).isEmpty();
        assertThat(watches.read(id, 0, owner).terminalEvent()).isNull();
    }
}
