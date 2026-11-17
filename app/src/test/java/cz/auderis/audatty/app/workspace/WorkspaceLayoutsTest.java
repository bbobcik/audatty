package cz.auderis.audatty.app.workspace;

import cz.auderis.audatty.app.launch.ConnectionOpenIntent;

import cz.auderis.audatty.settings.SettingsJsonMapper;
import cz.auderis.audatty.settings.UiLayoutSettings;
import cz.auderis.audatty.settings.WindowPlacement;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WorkspaceLayoutsTest {
    @TempDir Path home;
    private static final String GATEWAY = "server:internal:gateway";
    private static final WindowPlacement DETACHED = new WindowPlacement("left", 10, 20, 760, 550, false);

    @Test
    void shouldStoreDistinctRolesForOneProfileAndPreserveLegacyBookmarks() throws Exception {
        var bookmarks = new WorkspaceBookmarks(home);
        bookmarks.save("Legacy", List.of(ConnectionOpenIntent.parse(GATEWAY)));
        byte[] legacy = Files.readAllBytes(home.resolve("workspace-bookmarks-v1.txt"));
        var store = store();
        var layout = layout("logs");
        store.save("Ops", layout, Optional.empty());

        assertThat(store().read().get("Ops")).isEqualTo(layout);
        assertThat(layout.slots()).extracting(WorkspaceLayout.Slot::profileReference).containsExactly(GATEWAY, GATEWAY);
        assertThat(layout.slots()).extracting(WorkspaceLayout.Slot::role).containsExactly("logs", "control");
        assertThat(layout.mainRole()).isEqualTo("control");
        assertThat(Files.readAllBytes(home.resolve("workspace-bookmarks-v1.txt"))).isEqualTo(legacy);
        assertThat(Files.readString(file())).doesNotContain("terminal", "password", "transcript");
    }

    @Test
    void shouldRejectUnreviewedAndStaleReplacement() throws Exception {
        var store = store();
        var original = layout("logs");
        var newValue = layout("audit");
        store.save("Ops", original, Optional.empty());
        assertThatThrownBy(() -> store.save("Ops", newValue, Optional.empty())).isInstanceOf(WorkspaceLayouts.Conflict.class);
        store.save("Ops", newValue, Optional.of(original));
        byte[] newer = Files.readAllBytes(file());
        assertThatThrownBy(() -> store().save("Ops", original, Optional.of(original))).isInstanceOf(WorkspaceLayouts.Conflict.class);
        assertThat(Files.readAllBytes(file())).isEqualTo(newer);
        assertThat(store.read()).containsEntry("Ops", newValue);
    }

    @ParameterizedTest
    @ValueSource(strings = {"version", "profile", "role", "main", "oversized"})
    void shouldRejectAnInvalidDocumentBeforeReplacingIt(String fault) throws Exception {
        var store = store();
        var original = layout("logs");
        store.save("Ops", original, Optional.empty());
        String accepted = Files.readString(file());
        String broken = switch (fault) {
            case "version" -> accepted.replace("\"version\" : 1", "\"version\" : 2");
            case "profile" -> accepted.replace(GATEWAY, "session:runtime");
            case "role" -> accepted.replace("\"logs\"", "\"control\"");
            case "main" -> accepted.replace("\"mainRole\" : \"control\"", "\"mainRole\" : \"missing\"");
            default -> " ".repeat(ReviewedWorkspaceFile.MAX_BYTES + 1);
        };
        Files.writeString(file(), broken);
        assertThatThrownBy(store::read).isInstanceOf(IOException.class);
        assertThatThrownBy(() -> store.save("Ops", original, Optional.of(original))).isInstanceOf(IOException.class);
        assertThat(Files.readString(file())).isEqualTo(broken);
    }

    private WorkspaceLayouts store() {
        return new WorkspaceLayouts(home, new SettingsJsonMapper());
    }

    private Path file() {
        return home.resolve("workspace-layouts-v1.json");
    }

    private static WorkspaceLayout layout(String role) {
        return new WorkspaceLayout(List.of(new WorkspaceLayout.Slot(role, GATEWAY, DETACHED),
                new WorkspaceLayout.Slot("control", GATEWAY, null)), "control", null, null,
                UiLayoutSettings.ChromeVisibility.defaults(), null, 280);
    }
}
