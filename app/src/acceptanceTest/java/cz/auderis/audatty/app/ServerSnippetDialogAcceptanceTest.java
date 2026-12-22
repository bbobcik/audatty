package cz.auderis.audatty.app;

import cz.auderis.audatty.app.diagnostics.PlatformNotice;
import cz.auderis.audatty.app.gui.editor.ServerSnippetDialog;
import cz.auderis.audatty.app.gui.editor.ServerSnippets;
import cz.auderis.audatty.app.snippets.SnippetLibrary;
import cz.auderis.audatty.app.snippets.SnippetShell;
import cz.auderis.audatty.settings.PlatformChoice;
import cz.auderis.audatty.settings.ShellTimeoutSettings;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import java.awt.Window;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static cz.auderis.audatty.app.GuiWorkspaceFixture.await;
import static cz.auderis.audatty.app.GuiWorkspaceFixture.buttons;
import static cz.auderis.audatty.app.GuiWorkspaceFixture.children;
import static cz.auderis.audatty.app.GuiWorkspaceFixture.edt;
import static org.assertj.core.api.Assertions.assertThat;

class ServerSnippetDialogAcceptanceTest {
    @TempDir Path profile;

    @Test
    void showsSelectedTemplateAndExpandsPreviewWhenResized() throws Exception {
        var rendered = new AtomicReference<String>();
        var context = new ServerSnippets.Context(ShellTimeoutSettings.defaults(), Map.of(), values -> values,
                new PlatformNotice(PlatformChoice.Status.RESOLVED, "Platform: Debian 12 · tag Web", null, null));
        SwingUtilities.invokeLater(() -> rendered.set(ServerSnippetDialog.choose(null, "fixture@host",
                ServerSnippets.Task.SHELL_INTEGRATION, new SnippetLibrary(profile), () -> context,
                failure -> {}, key -> {})));
        await(() -> picker() != null);
        var dialog = edt(ServerSnippetDialogAcceptanceTest::picker);
        try {
            await(() -> preview(dialog) != null && preview(dialog).getText().contains("AudaTTY integration"));
            assertThat(edt(() -> children(dialog).filter(JTextArea.class::isInstance).map(JTextArea.class::cast)
                    .filter(area -> area.isVisible() && area.getText().equals("Platform: Debian 12 · tag Web")).count()))
                    .isOne();
            int before = edt(() -> preview(dialog).getParent().getHeight());
            edt(() -> {
                dialog.setSize(dialog.getWidth() + 200, dialog.getHeight() + 200);
                dialog.validate();
            });
            assertThat(edt(() -> preview(dialog).getParent().getHeight())).isGreaterThan(before + 100);
            edt(() -> {
                var combo = children(dialog).filter(JComboBox.class::isInstance).map(JComboBox.class::cast)
                        .filter(box -> box.getItemCount() > 0 && box.getItemAt(0) instanceof SnippetLibrary.Entry)
                        .findFirst().orElseThrow();
                for (int i = 0; i < combo.getItemCount(); i++) {
                    var entry = (SnippetLibrary.Entry) combo.getItemAt(i);
                    if (entry.key() != null && entry.key().id().equals("sudo-askpass")) combo.setSelectedIndex(i);
                }
            });
            await(() -> preview(dialog).getText().contains("sudo already has an alias"));
            edt(() -> buttons(dialog).filter(button -> "Review Snippet".equals(button.getText()))
                    .findFirst().orElseThrow().doClick());
            await(() -> rendered.get() != null);
            assertThat(rendered.get()).contains("SUDO_ASKPASS").doesNotContain("@@SUDO_BODY@@");
        } finally {
            edt(dialog::dispose);
        }
    }

    @Test
    void installsTheSelectedSnippet() throws Exception {
        var selected = new AtomicReference<SnippetLibrary.Key>();
        SwingUtilities.invokeLater(() -> ServerSnippetDialog.choose(null, "fixture@host",
                ServerSnippets.Task.SHELL_INTEGRATION, new SnippetLibrary(profile), () -> null,
                failure -> {}, selected::set));
        await(() -> picker() != null);
        var dialog = edt(ServerSnippetDialogAcceptanceTest::picker);
        try {
            await(() -> preview(dialog) != null && preview(dialog).getText().contains("AudaTTY integration"));
            edt(() -> buttons(dialog).filter(button -> "Install…".equals(button.getText()))
                    .findFirst().orElseThrow().doClick());
            await(() -> selected.get() != null);
            assertThat(selected.get()).isEqualTo(new SnippetLibrary.Key(SnippetShell.BASH, "shell-integration"));
        } finally {
            edt(dialog::dispose);
        }
    }

    private static JDialog picker() {
        return Arrays.stream(Window.getWindows()).filter(JDialog.class::isInstance).map(JDialog.class::cast)
                .filter(dialog -> dialog.isShowing() && dialog.getTitle().equals("Target Server Snippets"))
                .findFirst().orElse(null);
    }

    private static JTextArea preview(JDialog dialog) {
        return children(dialog).filter(JTextArea.class::isInstance).map(JTextArea.class::cast)
                .filter(area -> "Snippet template".equals(area.getAccessibleContext().getAccessibleName()))
                .findFirst().orElse(null);
    }
}
