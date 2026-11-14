package cz.auderis.audatty.app;

import cz.auderis.audatty.ssh.SshConnectionState;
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
            var bookmarks = new WorkspaceBookmarks(app.settingsFile.getParent());
            var original = List.of(ConnectionOpenIntent.parse("server:internal:staging"));
            var reviewed = List.of(ConnectionOpenIntent.parse("server:internal:gateway"));
            bookmarks.save("Operations", original);
            var file = app.settingsFile.resolveSibling("workspace-bookmarks-v1.txt");
            byte[] before = Files.readAllBytes(file);

            app.open("gateway");
            await(() -> app.sessions().anyMatch(session -> session.status.connectionState() == SshConnectionState.CONNECTED));
            SwingUtilities.invokeLater(() -> menuItem(app.frame, "Save Workspace Profiles…").doClick(0));
            enterName(app, "Operations");

            var review = app.dialog("Review Workspace Bookmark");
            var preview = edt(() -> children(review).filter(JTextArea.class::isInstance).map(JTextArea.class::cast)
                    .findFirst().orElseThrow().getText());
            assertThat(preview).contains("Included saved profiles:", "server:internal:gateway",
                    "Previously saved profiles:", "server:internal:staging");
            assertThat(edt(() -> review.getRootPane().getDefaultButton().getText())).isEqualTo("Cancel");
            app.answer(review, choice);
            if (choice.equals("Save With New Name…")) {
                enterName(app, "Gateways");
                app.answer(app.dialog("Review Workspace Bookmark"), "Save Bookmark");
            }
            await(() -> app.frame.getOwnedWindows().length == 0 || java.util.Arrays.stream(app.frame.getOwnedWindows())
                    .noneMatch(java.awt.Window::isShowing));

            assertThat(bookmarks.read().get("Operations")).isEqualTo(choice.equals("Replace") ? reviewed : original);
            if (choice.equals("Cancel")) assertThat(Files.readAllBytes(file)).isEqualTo(before);
            if (choice.equals("Save With New Name…")) assertThat(bookmarks.read().get("Gateways")).isEqualTo(reviewed);
        }
    }

    private static void enterName(GuiWorkspaceFixture app, String name) throws Exception {
        var dialog = app.dialog("Workspace Bookmark Name");
        edt(() -> children(dialog).filter(JTextField.class::isInstance).map(JTextField.class::cast)
                .findFirst().orElseThrow().setText(name));
        app.answer(dialog, "OK");
    }
}
