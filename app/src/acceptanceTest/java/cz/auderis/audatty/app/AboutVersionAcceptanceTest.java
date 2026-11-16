package cz.auderis.audatty.app;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import java.nio.file.Path;

import static cz.auderis.audatty.app.GuiWorkspaceFixture.children;
import static cz.auderis.audatty.app.GuiWorkspaceFixture.edt;
import static cz.auderis.audatty.app.GuiWorkspaceFixture.menuItem;
import static org.assertj.core.api.Assertions.assertThat;

class AboutVersionAcceptanceTest {
    @TempDir Path home;

    @Test
    void aboutShowsTheBuildVersion() throws Exception {
        String expectedVersion = System.getProperty("audatty.expectedVersion");
        assertThat(expectedVersion).isNotBlank();
        try (var app = new GuiWorkspaceFixture(home, (parameters, size, listener) -> {
            throw new AssertionError("Opening About must not open an SSH connection");
        })) {
            SwingUtilities.invokeLater(() -> menuItem(app.frame, "About Audatty").doClick(0));
            var dialog = app.dialog("About");
            var message = edt(() -> children(dialog).filter(JOptionPane.class::isInstance)
                    .map(JOptionPane.class::cast).findFirst().orElseThrow().getMessage());
            assertThat(message).isEqualTo("Audatty " + expectedVersion);
        }
    }
}
