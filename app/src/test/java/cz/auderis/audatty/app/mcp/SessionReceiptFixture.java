package cz.auderis.audatty.app.mcp;

import cz.auderis.audatty.app.session.CommandReceipt;
import cz.auderis.audatty.mcp.api.McpClientIdentity;
import cz.auderis.audatty.mcp.api.McpCommandWaitResult;
import java.time.Clock;
import java.util.function.BooleanSupplier;

/** Test-only bridge to exercise session correlation against the production receipt store. */
public final class SessionReceiptFixture {
    private final McpCommandReceiptStore store = new McpCommandReceiptStore(Clock.systemUTC());

    public CommandReceipt issue(String id, String session, McpClientIdentity owner,
                                BooleanSupplier authority, BooleanSupplier attempt) {
        return store.issue(id, session, owner, authority, attempt);
    }
    public boolean completed(String id) { return store.completed(id); }
    public McpCommandWaitResult await(String session, String id, McpClientIdentity owner, int timeout) {
        return store.await(session, id, owner, timeout);
    }
}
