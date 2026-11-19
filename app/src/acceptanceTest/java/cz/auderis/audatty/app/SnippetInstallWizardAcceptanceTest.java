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
import java.util.*;
import java.time.Instant;
import java.util.regex.Pattern;
import static cz.auderis.audatty.app.GuiWorkspaceFixture.*;
import static org.assertj.core.api.Assertions.*;

class SnippetInstallWizardAcceptanceTest {
    @TempDir Path home;

    @ParameterizedTest @org.junit.jupiter.params.provider.CsvSource({"false,false", "true,false", "false,true"})
    void normalMenuLocksOnlyTargetAndAutomaticInspectSurvivesTabSwitch(boolean disconnect, boolean unknown) throws Exception {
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
            if (!unknown) edt(() -> target.terminalPanel().acceptOutput("\033]133;A\007$ \033]133;B\007".getBytes(StandardCharsets.UTF_8)));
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
            if (unknown) edt(() -> prompt(wizard).doClick());
            app.answer(wizard, "Inspect");
            await(() -> sent.stream().anyMatch(s -> s.startsWith("gateway.example.test:") && s.contains("phase=inspect")));
            assertThat(sent).noneMatch(s -> s.contains("blocked-fixture"));
            var matcher = Pattern.compile("run=([a-f0-9]{32}); revision=([0-9]+); phase=inspect").matcher(sent.getLast());
            assertThat(matcher.find()).isTrue();
            var library = new SnippetLibrary(home.resolve(".audatty"));
            var source = cz.auderis.audatty.app.gui.editor.ServerSnippets.renderForInstall(library,
                    library.loadBuiltIn(new SnippetLibrary.Key(SnippetShell.BASH, "shell-integration")), null,
                    new cz.auderis.audatty.app.gui.editor.ServerSnippets.Context(cz.auderis.audatty.settings.ShellTimeoutSettings.defaults(), Map.of(), values -> values), Optional.empty()).body();
            String review = review(matcher.group(1), matcher.group(2), SnippetInstallManifest.digest(source.getBytes(StandardCharsets.UTF_8)));
            edt(() -> target.terminalPanel().acceptOutput(review.getBytes(StandardCharsets.UTF_8)));
            if (unknown) {
                await(() -> children(wizard).filter(JTextArea.class::isInstance).map(JTextArea.class::cast).anyMatch(a -> a.getText().contains("Review expires at")));
                assertThat(edt(() -> prompt(wizard).isSelected())).isFalse();
                assertThat(edt(() -> buttons(wizard).filter(b -> "Apply reviewed plan".equals(b.getText())).findFirst().orElseThrow().isEnabled())).isFalse();
                edt(() -> prompt(wizard).doClick());
            }
            await(() -> buttons(wizard).anyMatch(b -> "Apply reviewed plan".equals(b.getText()) && b.isEnabled()));
            int writesBeforeApproval = sent.size();
            if (!disconnect) {
                edt(() -> {
                    var table = children(wizard).filter(JTable.class::isInstance).map(JTable.class::cast)
                            .filter(t -> "Legacy migration choices".equals(t.getAccessibleContext().getAccessibleName())).findFirst().orElseThrow();
                    assertThat(table.getRowCount()).isEqualTo(1);
                    table.setValueAt(true, 0, 6);
                });
                assertThat(edt(() -> buttons(wizard).filter(b -> "Apply reviewed plan".equals(b.getText())).findFirst().orElseThrow().isEnabled())).isFalse();
                assertThat(sent).hasSize(writesBeforeApproval);
            } else {
                app.answer(wizard, "Apply reviewed plan");
                await(() -> sent.stream().anyMatch(s -> s.startsWith("gateway.example.test:") && s.contains("phase=apply")));
            }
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

    private static JCheckBox prompt(JDialog wizard) {
        return children(wizard).filter(JCheckBox.class::isInstance).map(JCheckBox.class::cast).filter(box -> box.getText().contains("ready prompt")).findFirst().orElseThrow();
    }
    private static String review(String run, String revision, String sourceDigest) {
        var fields = new TreeMap<>(Map.of("account", "foreground", "host", "nested.fixture", "home", "/fixture", "shell", "bash",
                "fingerprint", "f".repeat(64), "cwd", "/fixture", "startup-root", "/fixture"));
        long expires = Instant.now().getEpochSecond() + 600;
        var manifest = new SnippetInstallPlan.Manifest(java.util.List.of(
                new SnippetInstallPlan.ManifestRecord(SnippetInstallPlan.RecordKind.CONTEXT, "target", fields),
                new SnippetInstallPlan.ManifestRecord(SnippetInstallPlan.RecordKind.INPUT, "i1", new TreeMap<>(Map.of("source", sourceDigest))),
                new SnippetInstallPlan.ManifestRecord(SnippetInstallPlan.RecordKind.EFFECT, "e1", new TreeMap<>(Map.of("item", "1", "id", "file", "action", "create", "path", "/fixture/.bashrc", "summary", "Fixture startup"))),
                new SnippetInstallPlan.ManifestRecord(SnippetInstallPlan.RecordKind.MIGRATION, "legacy", new TreeMap<>(Map.of("path", "/fixture/.bashrc.d/001-audatty", "snippet", "shell-integration", "kind", "whole", "first", "1", "last", "10", "move", "false", "rename", "false", "comment", "false"))),
                new SnippetInstallPlan.ManifestRecord(SnippetInstallPlan.RecordKind.DEADLINE, "window", new TreeMap<>(Map.of("expires", Long.toString(expires))))));
        byte[] bytes = SnippetInstallManifest.canonicalBytes(manifest);
        String prefix = "\033]8248;audatty-install;2;" + run + ";" + revision + ";inspect;";
        return prefix + "1;0;context;" + hex("foreground") + ";" + hex("nested.fixture") + ";" + hex("/fixture") + ";" + hex("bash") + ";" + hex("f".repeat(64)) + ";" + hex("/fixture") + ";" + hex("/fixture") + "\007"
                + prefix + "2;1;effect;file;create;" + hex("/fixture/.bashrc") + ";" + hex("Fixture startup") + "\007"
                + prefix + "3;0;manifest-chunk;0;" + HexFormat.of().formatHex(bytes) + "\007"
                + prefix + "4;0;inspection-end;3;1;" + bytes.length + ";" + expires + ";" + SnippetInstallManifest.sha256(manifest) + "\007";
    }
    private static String hex(String text) { return HexFormat.of().formatHex(text.getBytes(StandardCharsets.UTF_8)); }
}
