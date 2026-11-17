package cz.auderis.audatty.app.session;

import cz.auderis.audatty.terminal.core.TerminalSemanticEvent;
import java.time.Instant;
import java.util.List;

/** Test-only adapter for consumers of completed command ranges. */
public final class CommandRangesFixture {
    private final CommandRanges ranges = new CommandRanges();
    public void observe(TerminalSemanticEvent event, Instant at) { ranges.observe(event, at); }
    public List<CommandRanges.Block> snapshot() { return ranges.snapshot(); }
}
