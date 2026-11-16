package cz.auderis.audatty.app;

import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import javax.swing.JFileChooser;
import javax.swing.JList;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static cz.auderis.audatty.app.GuiWorkspaceFixture.*;
import static org.assertj.core.api.Assertions.assertThat;

class IncidentHandoffAcceptanceTest {
    @TempDir Path home;

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void localReviewControlsSelectionAndExport(boolean save) throws Exception {
        try (var app = new GuiWorkspaceFixture(home, (parameters, size, listener) -> {
            throw new AssertionError("Handoff preview should not open an SSH connection");
        })) {
            var path = home.resolve("reviewed.txt");
            var now = Instant.EPOCH;
            var choices = List.of(
                    new IncidentEvidenceDialog.Choice("Command 1", () ->
                            Optional.of(new IncidentEvidence.Item("OSC133", now, "literal command result"))),
                    new IncidentEvidenceDialog.Choice("Probe 1", () ->
                            Optional.of(new IncidentEvidence.Item("SSH_NO_PTY_PROBE", now, "kernel-version 6.6.1"))),
                    new IncidentEvidenceDialog.Choice("Unrelated", () ->
                            Optional.of(new IncidentEvidence.Item("OSC133", now, "remove this entry"))));
            SwingUtilities.invokeLater(() -> IncidentEvidenceDialog.show(app.frame, "fixture", choices, true,
                    () -> true, Clock.fixed(now, ZoneOffset.UTC), new java.awt.Font(java.awt.Font.MONOSPACED, java.awt.Font.PLAIN, 12),
                    "Agent note", true));
            var picker = app.dialog(IncidentEvidenceDialog.TITLE);
            edt(() -> children(picker).filter(JList.class::isInstance).map(JList.class::cast)
                    .findFirst().orElseThrow().setSelectionInterval(0, 1));
            app.answer(picker, "Preview");
            var review = app.dialog("Review Incident Evidence");
            String shown = edt(() -> children(review).filter(JTextArea.class::isInstance).map(JTextArea.class::cast)
                    .findFirst().orElseThrow().getText());
            assertThat(shown).contains("literal command result", "SSH_NO_PTY_PROBE", "Agent note")
                    .doesNotContain("remove this entry");
            assertThat(path).doesNotExist();
            app.answer(review, save ? "Save As…" : "Cancel");
            if (save) {
                var chooser = app.dialog("Save");
                edt(() -> {
                    var fileChooser = children(chooser).filter(JFileChooser.class::isInstance)
                            .map(JFileChooser.class::cast).findFirst().orElseThrow();
                    fileChooser.setSelectedFile(path.toFile());
                    fileChooser.approveSelection();
                });
                await(() -> Files.isRegularFile(path));
                assertThat(Files.readString(path)).isEqualTo(shown);
            } else {
                await(() -> !review.isShowing());
                assertThat(path).doesNotExist();
            }
        }
    }
}
