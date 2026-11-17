package cz.auderis.audatty.mcp.api;

import java.time.Instant;
import java.util.List;

/** The allowlisted metadata of already-recorded desktop SFTP transfers. */
public final class McpSftpActivity {
    private McpSftpActivity() {}

    public record Event(Instant observedAt, String direction, String state, long transferredBytes, Long totalBytes) {}
    public record Result(String status, List<Event> events) {
        public Result {
            events = List.copyOf(events);
        }
    }
}
