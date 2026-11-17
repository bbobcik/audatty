package cz.auderis.audatty.app;

import cz.auderis.audatty.settings.ApplicationSettingsStore;
import cz.auderis.audatty.settings.SettingsJsonMapper;
import cz.auderis.audatty.ssh.SshConnectionState;
import cz.auderis.audatty.ssh.SshShellSession;
import cz.auderis.audatty.terminal.core.TerminalSize;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JSpinner;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import java.awt.Font;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Locale;

import static cz.auderis.audatty.app.GuiWorkspaceFixture.*;
import static org.assertj.core.api.Assertions.assertThat;

class ApplicationFontAcceptanceTest {
    @TempDir Path home;

    @Test
    void appliesAChosenFaceToTheOpenTerminalAndReopenedEditor() throws Exception {
        try (var app = new GuiWorkspaceFixture(home, (_, _, _) -> new SshShellSession() {
            @Override public SshConnectionState state() { return SshConnectionState.CONNECTED; }
            @Override public void write(byte[] bytes) { }
            @Override public void resize(TerminalSize size) { }
            @Override public void close() { }
        })) {
            app.open("gateway");
            await(() -> app.sessions().anyMatch(session -> session.status().connectionState() == SshConnectionState.CONNECTED));
            var terminal = edt(() -> app.sessions().findFirst().orElseThrow().terminalPanel());
            assertThat(edt(() -> terminal.getFont().getFamily(Locale.ROOT))).isEqualTo("DejaVu Sans Mono");
            SwingUtilities.invokeLater(() -> menuItem(app.frame, "Command Editor").doClick(0));
            var editor = app.dialog("Command Editor");
            var text = edt(() -> children(editor).filter(JTextArea.class::isInstance).map(JTextArea.class::cast)
                    .findFirst().orElseThrow());
            float editorSize = edt(() -> {
                assertThat(text.getFont().getFamily(Locale.ROOT)).isEqualTo("DejaVu Sans Mono");
                text.setText("printf '%s\\n' 'příkaz'");
                text.select(0, 6);
                editor.setVisible(false);
                return text.getFont().getSize2D();
            });

            SwingUtilities.invokeLater(() -> menuItem(app.frame, "Settings…").doClick(0));
            var settings = app.dialog("Settings");
            app.answer(settings, "Choose");
            await(() -> chooser(settings) != null);
            var chooser = edt(() -> chooser(settings));
            String face = new Font(Font.MONOSPACED, Font.BOLD, 19).getFontName(Locale.ROOT);
            edt(() -> {
                var options = children(chooser).filter(JComboBox.class::isInstance).map(JComboBox.class::cast).toList();
                var families = options.getFirst();
                assertThat(families.getSelectedItem()).isEqualTo("DejaVu Sans Mono");
                assertThat(java.util.stream.IntStream.range(0, families.getItemCount())
                        .mapToObj(index -> families.getItemAt(index).toString()).toList()).doesNotContain(Font.SANS_SERIF);
                families.setSelectedItem(Font.MONOSPACED);
                options.get(1).setSelectedItem(face);
                assertThat(options.get(1).getSelectedItem()).isEqualTo(face);
                children(chooser).filter(JSpinner.class::isInstance).map(JSpinner.class::cast)
                        .findFirst().orElseThrow().setValue(19);
            });
            app.answer(chooser, "Choose Font");
            await(() -> !chooser.isShowing());
            app.answer(settings, "Save");
            await(() -> !settings.isShowing());

            var saved = new ApplicationSettingsStore(app.settingsFile, new SettingsJsonMapper()).load().terminalPreferences();
            assertThat(saved.fontFamily()).isEqualTo(Font.MONOSPACED);
            assertThat(saved.fontFace()).isEqualTo(face);
            assertThat(edt(() -> terminal.getFont().getFontName(Locale.ROOT))).isEqualTo(face);
            assertThat(edt(() -> terminal.getFont().getSize())).isEqualTo(19);
            SwingUtilities.invokeLater(() -> menuItem(app.frame, "Command Editor").doClick(0));
            assertThat(app.dialog("Command Editor")).isSameAs(editor);
            edt(() -> {
                assertThat(text.getFont().getFontName(Locale.ROOT)).isEqualTo(face);
                assertThat(text.getFont().getSize2D()).isEqualTo(editorSize);
                assertThat(text.getText()).isEqualTo("printf '%s\\n' 'příkaz'");
                assertThat(text.getSelectedText()).isEqualTo("printf");
            });
        }
    }

    private static JDialog chooser(JDialog settings) {
        return Arrays.stream(settings.getOwnedWindows()).filter(JDialog.class::isInstance).map(JDialog.class::cast)
                .filter(dialog -> "Choose Font".equals(dialog.getTitle()) && dialog.isShowing()).findFirst().orElse(null);
    }
}
