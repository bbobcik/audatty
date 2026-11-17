package cz.auderis.audatty.app.mcp;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class McpEvidenceReducerTest {
    @Test
    void countsOnlyAdjacentIdenticalLines() {
        assertThat(McpEvidenceReducer.collapseAdjacentLines("ready\nretry\nretry\nready"))
                .containsExactly(new McpEvidenceReducer.CountedLine("ready", 1),
                        new McpEvidenceReducer.CountedLine("retry", 2),
                        new McpEvidenceReducer.CountedLine("ready", 1));
    }
}
