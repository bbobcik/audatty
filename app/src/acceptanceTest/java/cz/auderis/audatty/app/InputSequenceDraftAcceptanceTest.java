package cz.auderis.audatty.app;

import cz.auderis.audatty.settings.InputSequence;
import cz.auderis.audatty.ssh.SshConnectionState;
import cz.auderis.audatty.ssh.SshShellSession;
import cz.auderis.audatty.terminal.core.TerminalSize;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import javax.swing.JDialog;
import javax.swing.JList;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;

import static cz.auderis.audatty.app.GuiWorkspaceFixture.*;
import static org.assertj.core.api.Assertions.assertThat;

class InputSequenceDraftAcceptanceTest {
    @TempDir Path home;

    @ParameterizedTest
    @ValueSource(strings = {"Cancel", "Replay"})
    void shouldReviewDraftWithoutSaving(String decision) throws Exception {
        var writes = new ConcurrentLinkedQueue<String>();
        var saved = new ArrayList<List<InputSequence>>();
        try (var app = fixture(writes)) {
            app.open("gateway");
            await(() -> app.sessions().anyMatch(node -> node.status.connectionState() == SshConnectionState.CONNECTED));
            var dialog = edt(() -> open(app, saved));
            edt(() -> text(dialog).setText("draft fixture"));
            SwingUtilities.invokeLater(() -> button(dialog, "Replay").doClick(0));
            await(() -> review(dialog) != null);
            var review = edt(() -> review(dialog));
            assertThat(edt(() -> text(review).getText())).contains("draft fixture", "gateway.example.test");
            app.answer(review, decision);
            await(() -> review(dialog) == null);
            if (decision.equals("Replay")) await(() -> writes.contains("draft fixture"));
            assertThat(edt(() -> List.copyOf(saved))).isEmpty();
            if (decision.equals("Replay")) assertThat(writes).containsExactly("draft fixture");
            else assertThat(writes).isEmpty();
        }
    }

    @Test
    void shouldPreserveEditsWhenSwitchingRows() throws Exception {
        var saved = new ArrayList<List<InputSequence>>();
        try (var app = fixture(new ConcurrentLinkedQueue<>())) {
            var dialog = edt(() -> open(app, saved));
            edt(() -> {
                var rows = children(dialog).filter(JList.class::isInstance).map(JList.class::cast).findFirst().orElseThrow();
                text(dialog).setText("draft fixture");
                rows.setSelectedIndex(1);
                assertThat(text(dialog).getText()).isEqualTo("second fixture");
                rows.setSelectedIndex(0);
                assertThat(text(dialog).getText()).isEqualTo("draft fixture");
                assertThat(saved).isEmpty();
            });
        }
    }

    private GuiWorkspaceFixture fixture(ConcurrentLinkedQueue<String> writes) throws java.io.IOException {
        return new GuiWorkspaceFixture(home, (parameters, size, listener) -> new SshShellSession() {
            @Override public SshConnectionState state() { return SshConnectionState.CONNECTED; }
            @Override public void write(byte[] bytes) { writes.add(new String(bytes, StandardCharsets.UTF_8)); }
            @Override public void resize(TerminalSize newSize) { }
            @Override public void close() { }
        });
    }

    private static InputSequenceDialog open(GuiWorkspaceFixture app, List<List<InputSequence>> writes) {
        var dialog = new InputSequenceDialog(app.frame, List.of(new InputSequence("first", "First", "saved fixture text"),
                new InputSequence("second", "Second", "second fixture")), sequences -> writes.add(sequences),
                new InputTargetControl(() -> app.sessions().filter(node -> node.title.equals("Gateway")).findFirst()));
        dialog.showDialog();
        return dialog;
    }

    private static JDialog review(InputSequenceDialog owner) {
        return Arrays.stream(owner.getOwnedWindows()).filter(JDialog.class::isInstance).map(JDialog.class::cast)
                .filter(dialog -> dialog.isShowing() && "Review Procedure".equals(dialog.getTitle())).findFirst().orElse(null);
    }

    private static JTextArea text(JDialog dialog) {
        return children(dialog).filter(JTextArea.class::isInstance).map(JTextArea.class::cast).findFirst().orElseThrow();
    }

    private static javax.swing.AbstractButton button(JDialog dialog, String label) {
        return buttons(dialog).filter(button -> label.equals(button.getText())).findFirst().orElseThrow();
    }
}
