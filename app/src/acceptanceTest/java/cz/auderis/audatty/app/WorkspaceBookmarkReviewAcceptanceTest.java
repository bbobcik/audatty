package cz.auderis.audatty.app;

import cz.auderis.audatty.app.workspace.WorkspaceProfile;
import cz.auderis.audatty.app.workspace.WorkspaceProfiles;

import cz.auderis.audatty.ssh.SshConnectionState;
import cz.auderis.audatty.settings.SettingsJsonMapper;
import cz.auderis.audatty.ssh.SshShellSession;
import cz.auderis.audatty.terminal.core.TerminalSize;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static cz.auderis.audatty.app.GuiWorkspaceFixture.*;
import static org.assertj.core.api.Assertions.assertThat;

class WorkspaceBookmarkReviewAcceptanceTest {
    @TempDir Path home;

    @ParameterizedTest
    @ValueSource(strings = {"Cancel", "Replace", "Save With New Name…"})
    void shouldReviewTheReplacementAndPreserveThePreviousValueByDefault(String choice) throws Exception {
        try (var app = new GuiWorkspaceFixture(home, (parameters, size, listener) -> new SshShellSession() {
            @Override public SshConnectionState state() { return SshConnectionState.CONNECTED; }
            @Override public void write(byte[] bytes) { }
            @Override public void resize(TerminalSize size) { }
            @Override public void close() { }
        })) {
            var store = new WorkspaceProfiles(app.settingsFile.getParent(), new SettingsJsonMapper());
            var original = List.of("server:internal:staging");
            var reviewed = List.of("server:internal:gateway");
            var existing = new WorkspaceProfile(java.util.UUID.randomUUID(), "Operations", List.of(
                    new WorkspaceProfile.Slot(java.util.UUID.randomUUID(), "Staging", original.getFirst())), List.of(), null);
            store.replace(null, existing);
            var file = app.settingsFile.resolveSibling("workspace-profiles-v1.json");
            byte[] before = Files.readAllBytes(file);

            app.open("gateway");
            await(() -> app.sessions().anyMatch(session -> session.status().connectionState() == SshConnectionState.CONNECTED));
            SwingUtilities.invokeLater(() -> menuItem(app.frame, "Save Workspace…").doClick(0));
            enterName(app, "Operations");

            var review = app.dialog("Review Workspace Profile");
            var preview = edt(() -> children(review).filter(JTextArea.class::isInstance).map(JTextArea.class::cast)
                    .findFirst().orElseThrow().getText());
            assertThat(preview).contains("Included sessions", "server:internal:gateway",
                    "Previously saved sessions", "server:internal:staging");
            assertThat(edt(() -> review.getRootPane().getDefaultButton().getText())).isEqualTo("Cancel");
            app.answer(review, choice);
            if (choice.equals("Save With New Name…")) {
                enterName(app, "Gateways");
                app.answer(app.dialog("Review Workspace Profile"), "Save Workspace");
            }
            await(() -> app.frame.getOwnedWindows().length == 0 || java.util.Arrays.stream(app.frame.getOwnedWindows())
                    .noneMatch(java.awt.Window::isShowing));

            assertThat(references(store, "Operations")).isEqualTo(choice.equals("Replace") ? reviewed : original);
            if (choice.equals("Cancel")) assertThat(Files.readAllBytes(file)).isEqualTo(before);
            if (choice.equals("Save With New Name…")) assertThat(references(store, "Gateways")).isEqualTo(reviewed);
        }
    }

    @org.junit.jupiter.api.Test
    void savesUnderAnotherNameAndKeepsTheLoadedProfile() throws Exception {
        try (var app = new GuiWorkspaceFixture(home, (parameters, size, listener) -> new SshShellSession() {
            @Override public SshConnectionState state() { return SshConnectionState.CONNECTED; }
            @Override public void write(byte[] bytes) { }
            @Override public void resize(TerminalSize size) { }
            @Override public void close() { }
        })) {
            var store = new WorkspaceProfiles(app.settingsFile.getParent(), new SettingsJsonMapper());
            var loaded = new WorkspaceProfile(java.util.UUID.randomUUID(), "Operations", List.of(new WorkspaceProfile.Slot(
                    java.util.UUID.randomUUID(), "Gateway", "server:internal:gateway")), List.of(), null);
            store.replace(null, loaded);
            SwingUtilities.invokeLater(() -> app.factory.openWorkspace(app.frame, loaded, false));
            app.answer(app.dialog("Restore Workspace Profile"), "Review Connections");
            app.answer(app.dialog("Open Saved Connection"), "Connect");
            app.answer(app.dialog("Workspace Restore Result"), "OK");
            await(() -> app.sessions().anyMatch(session -> session.status().connectionState() == SshConnectionState.CONNECTED));

            SwingUtilities.invokeLater(() -> menuItem(app.frame, "Save Workspace As…").doClick(0));
            enterName(app, "Night shift");
            app.answer(app.dialog("Review Workspace Profile"), "Save Workspace");

            await(() -> {
                try {
                    return store.read().profiles().size() == 2;
                } catch (java.io.IOException unreadable) {
                    return false;
                }
            });
            assertThat(references(store, "Night shift")).containsExactly("server:internal:gateway");
            assertThat(store.read().profiles()).contains(loaded);
        }
    }

    private static void enterName(GuiWorkspaceFixture app, String name) throws Exception {
        var dialog = app.dialog("Save Workspace");
        edt(() -> children(dialog).filter(JTextField.class::isInstance).map(JTextField.class::cast)
                .findFirst().orElseThrow().setText(name));
        app.answer(dialog, "Review");
    }

    private static List<String> references(WorkspaceProfiles store, String name) throws Exception {
        return store.read().profiles().stream().filter(profile -> profile.name().equals(name)).findFirst().orElseThrow()
                .slots().stream().map(WorkspaceProfile.Slot::reference).toList();
    }
}
