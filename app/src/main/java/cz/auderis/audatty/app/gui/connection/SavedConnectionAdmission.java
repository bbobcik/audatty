package cz.auderis.audatty.app.gui.connection;

import cz.auderis.audatty.app.session.ExecutionContext;
import cz.auderis.audatty.settings.EffectiveConnectionSettings;
import cz.auderis.audatty.settings.SavedServerProfile;

import javax.swing.tree.DefaultMutableTreeNode;
import java.nio.file.Path;
import java.util.Collections;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.Supplier;

/** Resolves and revalidates the exact saved connection selected by a caller. */
public final class SavedConnectionAdmission {
    public enum Status { CURRENT, UNAVAILABLE, STALE, CHANGED, DENIED }
    public record Decision(Status status, Optional<Target> target) { }
    public static final class Target {
        private final ConnectionNodeKey key;
        private final DefaultMutableTreeNode row;
        private final ServerNode server;
        private final SavedServerProfile profile;
        private final ServerNode.FileInventoryTarget inventory;
        private final EffectiveConnectionSettings settings;
        private final ExecutionContext.Environment environment;
        private final BooleanSupplier permitted;

        private Target(ConnectionNodeKey key, DefaultMutableTreeNode row, ServerNode server,
                       SavedServerProfile profile, ServerNode.FileInventoryTarget inventory,
                       EffectiveConnectionSettings settings, ExecutionContext.Environment environment,
                       BooleanSupplier permitted) {
            this.key = key;
            this.row = row;
            this.server = server;
            this.profile = profile;
            this.inventory = inventory;
            this.settings = settings;
            this.environment = environment;
            this.permitted = permitted;
        }
        public ServerNode server() { return server; }
        public SavedServerProfile profile() { return profile; }
        public EffectiveConnectionSettings settings() { return settings; }
        public ExecutionContext.Environment environment() { return environment; }
    }
    @FunctionalInterface public interface InventoryAdmission { boolean admits(String source, Path path, long generation); }

    private final Supplier<DefaultMutableTreeNode> root;
    private final InventoryAdmission inventory;
    private final Function<ServerNode, EffectiveConnectionSettings> settings;
    private final Function<ServerNode, ExecutionContext.Environment> environment;

    public SavedConnectionAdmission(Supplier<DefaultMutableTreeNode> root, InventoryAdmission inventory,
                                    Function<ServerNode, EffectiveConnectionSettings> settings,
                                    Function<ServerNode, ExecutionContext.Environment> environment) {
        this.root = root;
        this.inventory = inventory;
        this.settings = settings;
        this.environment = environment;
    }

    public Optional<DefaultMutableTreeNode> uniqueProfileRow(ConnectionNodeKey key) {
        var rows = Collections.list(root.get().depthFirstEnumeration()).stream()
                .map(DefaultMutableTreeNode.class::cast)
                .filter(row -> row.getUserObject() instanceof ServerNode server && !server.isTemporary()
                        && ConnectionNodeKey.server(server.sourceId(), server.profile().id()).equals(key))
                .limit(2).toList();
        return rows.size() == 1 ? Optional.of(rows.getFirst()) : Optional.empty();
    }

    public Decision resolve(ConnectionNodeKey key, BooleanSupplier permitted) {
        if (!permitted.getAsBoolean()) return new Decision(Status.DENIED, Optional.empty());
        var row = uniqueProfileRow(key).orElse(null);
        if (row == null) return new Decision(Status.UNAVAILABLE, Optional.empty());
        var server = (ServerNode) row.getUserObject();
        var source = server.inventoryTarget();
        if (!current(server.sourceId(), source)) return new Decision(Status.STALE, Optional.empty());
        return new Decision(Status.CURRENT, Optional.of(new Target(key, row, server, server.profile(), source,
                settings.apply(server), environment.apply(server), permitted)));
    }

    public Status revalidate(Target target) {
        if (!target.permitted.getAsBoolean()) return Status.DENIED;
        if (!current(target.key.sourceId(), target.inventory)) return Status.STALE;
        var row = uniqueProfileRow(target.key).orElse(null);
        if (row == null) return Status.UNAVAILABLE;
        if (row != target.row || row.getUserObject() != target.server() || target.server().profile() != target.profile()
                || !settings.apply(target.server()).equals(target.settings())
                || environment.apply(target.server()) != target.environment()) return Status.CHANGED;
        return Status.CURRENT;
    }

    private boolean current(String source, ServerNode.FileInventoryTarget target) {
        return target == null || inventory.admits(source, target.path(), target.generation());
    }
}
