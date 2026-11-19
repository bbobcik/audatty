package cz.auderis.audatty.app;

import cz.auderis.audatty.app.snippets.*;
import cz.auderis.audatty.ssh.*;
import cz.auderis.audatty.terminal.core.TerminalSize;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.io.TempDir;
import javax.swing.*;
import java.awt.event.MouseEvent;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.concurrent.CopyOnWriteArrayList;
import static cz.auderis.audatty.app.GuiWorkspaceFixture.*;
import static org.assertj.core.api.Assertions.*;

class SnippetInstallWizardAcceptanceTest {
    @TempDir Path home;

    @ParameterizedTest @ValueSource(booleans = {false, true})
    void normalMenuLocksOnlyTargetAndAutomaticInspectSurvivesTabSwitch(boolean disconnect) throws Exception {
        var sent = new CopyOnWriteArrayList<String>();
        try (var app = new GuiWorkspaceFixture(home, (parameters, size, listener) -> new SshShellSession() {
            public SshConnectionState state() { return SshConnectionState.CONNECTED; }
            public void write(byte[] bytes) { sent.add(parameters.host() + ":" + new String(bytes, StandardCharsets.UTF_8)); }
            public void resize(TerminalSize size) {}
            public void close() {}
        })) {
            app.open("gateway");
            await(() -> app.sessions().anyMatch(s -> s.status().connectionState() == SshConnectionState.CONNECTED));
            var target = edt(() -> app.sessions().findFirst().orElseThrow());
            edt(() -> target.terminalPanel().acceptOutput("\033]133;A\007$ \033]133;B\007".getBytes(StandardCharsets.UTF_8)));
            SwingUtilities.invokeLater(() -> menuItem(app.frame, "Target Server Snippets…").doClick());
            var picker = app.dialog("Target Server Snippets");
            await(() -> buttons(picker).anyMatch(b -> "Install…".equals(b.getText()) && b.isEnabled()));
            app.answer(picker, "Install…");
            var wizard = app.dialog("Install server snippets");
            await(() -> buttons(wizard).anyMatch(b -> "Prepare selection".equals(b.getText()) && b.isEnabled()));
            assertThat(edt(() -> target.coordinator().snippetInstallationActive())).isTrue();
            assertThat(edt(() -> children(target.view()).filter(JButton.class::isInstance).map(JButton.class::cast)
                    .anyMatch(b -> "Input blocked by the snippet wizard".equals(b.getToolTipText())))).isTrue();
            edt(() -> {
                assertThat(target.terminalPanel().sendEditorText("blocked-fixture", true)).isFalse();
                target.terminalPanel().acceptOutput("\033[?1000houtput continues".getBytes(StandardCharsets.UTF_8));
                target.terminalPanel().dispatchEvent(new MouseEvent(target.terminalPanel(), MouseEvent.MOUSE_PRESSED, 1, 0, 2, 2, 1, false, MouseEvent.BUTTON1));
            });
            assertThat(sent).isEmpty();
            app.open("staging");
            await(() -> app.sessions().filter(s -> s.status().connectionState() == SshConnectionState.CONNECTED).count() == 2);
            var other = edt(() -> app.sessions().filter(s -> s != target).findFirst().orElseThrow());
            edt(() -> assertThat(other.terminalPanel().sendEditorText("other-fixture", true)).isTrue());
            await(() -> sent.size() == 1);
            app.answer(wizard, "Prepare selection");
            await(() -> children(wizard).filter(JTextArea.class::isInstance).map(JTextArea.class::cast)
                    .anyMatch(a -> "Prepared snippet source".equals(a.getAccessibleContext().getAccessibleName()) && a.getText().contains("__audatty_report_directory")));
            app.answer(wizard, "Inspect");
            await(() -> sent.stream().anyMatch(s -> s.startsWith("gateway.example.test:") && s.contains("phase=inspect")));
            assertThat(sent).noneMatch(s -> s.contains("blocked-fixture"));
            if (disconnect) {
                edt(() -> target.coordinator().disconnect());
                await(() -> !target.coordinator().snippetInstallationActive());
            } else {
                app.answer(wizard, "Close");
                await(() -> !wizard.isShowing());
                assertThat(edt(() -> target.coordinator().snippetInstallationActive())).isFalse();
                edt(() -> assertThat(target.terminalPanel().sendEditorText("restored-fixture", true)).isTrue());
                await(() -> sent.stream().anyMatch(s -> s.contains("restored-fixture")));
            }
        }
    }
}
