package cz.auderis.audatty.mcp.api;

import java.util.Objects;
import java.util.function.BooleanSupplier;

/** Transport-authenticated principal and its live authority; never a caller-provided label or credential. */
public final class McpClientIdentity {
    private final String id;
    private final boolean authenticated;
    private final BooleanSupplier current;

    public McpClientIdentity(String id, boolean authenticated, BooleanSupplier current) {
        this.id = Objects.requireNonNull(id);
        this.authenticated = authenticated;
        this.current = Objects.requireNonNull(current);
    }

    public String id() { return id; }
    public boolean isCurrent() { return current.getAsBoolean(); }
    public boolean allowsControl() { return authenticated && isCurrent(); }

    @Override
    public String toString() { return id; }
}
