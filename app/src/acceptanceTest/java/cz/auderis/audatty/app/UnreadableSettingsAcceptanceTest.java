package cz.auderis.audatty.app;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.swing.JDialog;
import javax.swing.text.JTextComponent;
import java.awt.Window;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Optional;

import static cz.auderis.audatty.app.GuiWorkspaceFixture.*;
import static org.assertj.core.api.Assertions.assertThat;

class UnreadableSettingsAcceptanceTest {
    private static final String UNREADABLE = """
            {"applicationName":"Audatty","lastPort":"not a number","configurationTree":{"version":2,"sources":[]}}
            """;

    @TempDir Path home;

    @Test
    void startsWithDefaultsAndLeavesTheFileUnchangedOnExit() throws Exception {
        Path file = Files.createDirectories(home.resolve(".audatty")).resolve("settings.json");
        Files.writeString(file, UNREADABLE);
        var shown = new String[1];
        var watcher = Thread.ofVirtual().start(() -> {
            try {
                await(() -> edt(() -> message().isPresent()));
                edt(() -> {
                    var dialog = message().orElseThrow();
                    shown[0] = children(dialog).map(UnreadableSettingsAcceptanceTest::text).reduce("", String::concat);
                    dialog.dispose();
                });
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
        });

        try (var app = new GuiWorkspaceFixture(home, (_, _, _) -> {
            throw new AssertionError("No connection is needed");
        })) {
            watcher.join();
            assertThat(shown[0]).contains("leaves settings.json unchanged");
            edt(() -> menuItem(app.frame, "Exit").doClick(0));
            await(() -> !app.frame.isDisplayable());
        }

        // Exiting saves the window layout, which must not replace the file.
        assertThat(file).hasContent(UNREADABLE);
    }

    private static Optional<JDialog> message() {
        return Arrays.stream(Window.getWindows()).filter(window -> window.isShowing() && window instanceof JDialog dialog
                && "Settings Error".equals(dialog.getTitle())).map(JDialog.class::cast).findFirst();
    }

    private static String text(java.awt.Component component) {
        return component instanceof JTextComponent area ? area.getText() : component instanceof javax.swing.JLabel label && label.getText() != null ? label.getText() : "";
    }
}
