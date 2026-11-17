package cz.auderis.audatty.app;

import cz.auderis.audatty.app.workspace.WorkspaceProfile;
import cz.auderis.audatty.app.workspace.WorkspaceProfiles;

import cz.auderis.audatty.settings.SettingsJsonMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static cz.auderis.audatty.app.GuiWorkspaceFixture.*;
import static org.assertj.core.api.Assertions.assertThat;

class WorkspaceProfileManagerAcceptanceTest {
    @TempDir Path home;

    @Test
    void renamesAndDeletesProfilesWhilePreservingTheConnectionDefinition() throws Exception {
        try (var app = new GuiWorkspaceFixture(home, (_, _, _) -> {
            throw new AssertionError("Workspace management must not open a connection");
        })) {
            var store = new WorkspaceProfiles(app.settingsFile.getParent(), new SettingsJsonMapper());
            var profile = new WorkspaceProfile(UUID.randomUUID(), "Operations", List.of(
                    new WorkspaceProfile.Slot(UUID.randomUUID(), "Gateway", "server:internal:gateway")), List.of(), null);
            store.replace(null, profile);
            store.markOpened(profile.id());

            SwingUtilities.invokeLater(() -> menuItem(app.frame, "Manage Workspace Profiles…").doClick(0));
            app.answer(app.dialog("Workspace Profiles"), "Rename…");
            var editor = app.dialog("Rename Workspace");
            edt(() -> children(editor).filter(JTextField.class::isInstance).map(JTextField.class::cast)
                    .findFirst().orElseThrow().setText("Production"));
            app.answer(editor, "OK");
            await(() -> java.util.Arrays.stream(app.frame.getOwnedWindows()).noneMatch(java.awt.Window::isShowing));
            assertThat(store.read().profiles()).containsExactly(profile.renamed("Production"));
            assertThat(store.read().recent()).containsExactly(profile.id());

            SwingUtilities.invokeLater(() -> menuItem(app.frame, "Manage Workspace Profiles…").doClick(0));
            app.answer(app.dialog("Workspace Profiles"), "Delete…");
            app.answer(app.dialog("Delete Workspace"), "Delete Workspace");
            await(() -> java.util.Arrays.stream(app.frame.getOwnedWindows()).noneMatch(java.awt.Window::isShowing));
            assertThat(store.read().profiles()).isEmpty();
            assertThat(store.read().recent()).isEmpty();
            assertThat(edt(() -> app.profile("gateway").profile().id())).isEqualTo("gateway");
        }
    }
}
