package cz.auderis.audatty.mcp.api;

import java.util.function.Supplier;

/** Lexical request authority, installed only by the transport and captured explicitly by queued actions. */
public final class McpRequestContext {
    private static final ScopedValue<McpClientIdentity> IDENTITY = ScopedValue.newInstance();

    private McpRequestContext() { }

    public static <T> T call(McpClientIdentity identity, Supplier<T> operation) {
        return ScopedValue.where(IDENTITY, identity).call(operation::get);
    }

    public static McpClientIdentity identity() {
        if (!IDENTITY.isBound()) {
            throw new IllegalStateException("MCP request identity is unavailable");
        }
        return IDENTITY.get();
    }

    /** Internal desktop reads have no transport context; bound requests must remain authorized. */
    public static boolean permitsRead() {
        return !IDENTITY.isBound() || IDENTITY.get().isCurrent();
    }

    public static boolean permitsControl() {
        return IDENTITY.isBound() && IDENTITY.get().allowsControl();
    }
}
