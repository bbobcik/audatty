package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.connection.FileInventorySources;
import cz.auderis.audatty.app.gui.connection.SavedConnectionAdmission;
import cz.auderis.audatty.app.gui.connection.ServerNode;
import cz.auderis.audatty.app.session.ExecutionContext;
import cz.auderis.audatty.app.gui.connection.ConnectionNodeKey;
import cz.auderis.audatty.settings.ApplicationSettings;
import cz.auderis.audatty.settings.ConnectionGroup;
import cz.auderis.audatty.settings.EffectiveConnectionSettings;
import cz.auderis.audatty.settings.InheritableTerminalPreferences;
import cz.auderis.audatty.settings.SavedServerProfile;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import javax.swing.tree.DefaultMutableTreeNode;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class SavedConnectionAdmissionTest {
    @ParameterizedTest
    @EnumSource(value = SavedConnectionAdmission.Status.class, names = {"CHANGED", "STALE", "DENIED"})
    void rejectsStaleOrRevokedTargets(SavedConnectionAdmission.Status expected) {
        var profile = new SavedServerProfile("id", "Name", "example.test", 22, "user", null, "", "", null);
        var server = new ServerNode(profile, "inventory", new ServerNode.FileInventoryTarget(Path.of("inventory.json"), 7, null, FileInventorySources.State.FRESH));
        var root = new DefaultMutableTreeNode();
        root.add(new DefaultMutableTreeNode(server));
        var settings = ApplicationSettings.defaults();
        var group = new AtomicReference<>(new ConnectionGroup("group", "Group", null, List.of(), List.of()));
        var generation = new AtomicLong(7);
        var permitted = new AtomicBoolean(true);
        var admission = new SavedConnectionAdmission(() -> root, (id, path, captured) ->
                id.equals("inventory") && path.equals(Path.of("inventory.json")) && captured == generation.get(),
                s -> EffectiveConnectionSettings.resolve(settings, List.of(group.get()), s.profile()),
                s -> ExecutionContext.Environment.values()[0]);
        var target = admission.resolve(ConnectionNodeKey.server("inventory", "id"), permitted::get).target().orElseThrow();
        switch (expected) {
            case CHANGED -> group.set(new ConnectionGroup("group", "Group", new InheritableTerminalPreferences(null, null, null, null, 1234, null, null, null, null, null), List.of(), List.of()));
            case STALE -> generation.incrementAndGet();
            case DENIED -> permitted.set(false);
            default -> throw new AssertionError(expected);
        }
        assertThat(admission.revalidate(target)).isEqualTo(expected);
    }
}
