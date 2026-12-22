package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.HelpSurfaces;
import cz.auderis.audatty.app.gui.session.ActiveSessionNode;

import cz.auderis.audatty.app.session.CommandRanges;
import cz.auderis.audatty.app.diagnostics.OperationDiagnostics;
import cz.auderis.audatty.app.gui.dialog.FixedWidthFonts;
import cz.auderis.audatty.app.gui.dialog.ResizableFileChooser;
import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import cz.auderis.audatty.terminal.swing.TerminalPanel;
import lombok.extern.slf4j.Slf4j;
import net.miginfocom.swing.MigLayout;

import javax.swing.JButton;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.ListSelectionModel;
import javax.swing.SwingWorker;
import java.awt.Component;
import java.awt.Font;
import java.io.File;
import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/** Two-step selection and review for evidence from one desktop session. */
@Slf4j
final class IncidentEvidenceDialog {
    static final String TITLE = "Export Incident Evidence";

    record Choice(String label, Supplier<Optional<IncidentEvidence.Item>> sample) {
        @Override public String toString() {
            return label;
        }
    }

    private IncidentEvidenceDialog() {}

    static void show(Component owner, ActiveSessionNode session, String profileKey,
                     List<IncidentEvidence.ProbeSummary> probes, Font font) {
        var coordinator = session.coordinator();
        var snapshot = coordinator.semanticStateSource().snapshot();
        var identity = snapshot.identity().filter(value -> value.sessionId().equals(session.id())).orElse(null);
        if (identity == null) {
            message(owner, "Connection context is unavailable for the selected session.");
            return;
        }
        var choices = new ArrayList<Choice>();
        choices.add(new Choice("Connection context", () -> Optional.of(IncidentEvidence.connection(snapshot, identity))));
        choices.add(new Choice("Session diagnostics", () -> Optional.of(IncidentEvidence.diagnostics(snapshot))));
        coordinator.executionContext().binding().ifPresent(binding -> choices.add(new Choice("Verified SSH path",
                () -> coordinator.executionContext().binding().filter(current -> current.attemptId().equals(binding.attemptId()))
                        .map(current -> IncidentEvidence.verifiedSshPath(current, snapshot.updatedAt())))));
        boolean allowTerminal = coordinator.terminalEvidenceAvailable();
        if (allowTerminal) {
            choices.add(new Choice("Terminal selection", () -> coordinator.terminalEvidenceAvailable()
                    ? session.terminalPanel().capture(TerminalPanel.CaptureArea.SELECTION).map(capture ->
                    new IncidentEvidence.Item("Terminal selection", Instant.now(), capture.plainText(true, false)))
                    : Optional.empty()));
            List<CommandRanges.Block> blocks = coordinator.commandRanges().stream()
                    .filter(CommandRanges.Block::hasOutput).toList();
            for (int index = 0; index < blocks.size(); index++) {
                var block = blocks.get(index);
                int number = index + 1;
                String label = "Command %d  •  Exit %s  •  %s".formatted(number,
                        block.exitCode() == null ? "unknown" : block.exitCode(), block.completedAt());
                choices.add(new Choice(label, () -> coordinator.terminalEvidenceAvailable()
                        ? IncidentEvidence.command(session.terminalPanel().screen(), block, number) : Optional.empty()));
            }
        }
        for (var probe : IncidentEvidence.matchingProbes(new IncidentEvidence.Target(profileKey, identity), probes)) {
            choices.add(new Choice("Probe %s  •  %s  •  %s".formatted(probe.result().probeId(),
                    probe.result().status(), probe.observedAt()), () -> Optional.of(probe.item())));
        }
        show(owner, identity.username() + "@" + identity.remoteHost() + ":" + identity.remotePort(),
                choices, allowTerminal, coordinator.captureEvidenceTarget(), Clock.systemUTC(), font);
    }

    static void show(Component owner, String destination, List<Choice> choices, boolean allowTerminal,
                     BooleanSupplier targetCurrent, Clock clock, Font font) {
        show(owner, destination, choices, allowTerminal, targetCurrent, clock, font, "", false);
    }

    static void show(Component owner, String destination, List<Choice> choices, boolean allowTerminal,
                     BooleanSupplier targetCurrent, Clock clock, Font font, String initialNote, boolean selectAll) {
        var list = new JList<>(choices.toArray(Choice[]::new));
        list.setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
        list.setVisibleRowCount(6);
        var notes = textArea(4);
        notes.setText(initialNote);
        if (selectAll && !choices.isEmpty()) list.setSelectionInterval(0, choices.size() - 1);
        var scope = new JLabel(destination);
        scope.putClientProperty("html.disable", true);
        var evidenceLabel = new JLabel("Evidence to include");
        evidenceLabel.setLabelFor(list);
        var notesLabel = new JLabel("Operator notes");
        notesLabel.setLabelFor(notes);
        var pane = new JPanel(new MigLayout("fill, insets 0", "[grow,fill]", "[][][][][][]"));
        pane.add(scope, "wrap");
        pane.add(evidenceLabel, "wrap");
        pane.add(new JScrollPane(list), "grow, wmin 360, wrap");
        if (!allowTerminal) {
            pane.add(new JLabel("Terminal excerpts are unavailable for this session."), "wrap");
        }
        pane.add(notesLabel, "wrap");
        pane.add(new JScrollPane(notes), "growx");
        while (choose(owner, pane, TITLE, "Preview") == 0) {
            if (!targetCurrent.getAsBoolean()) {
                message(owner, "The selected session changed. Reopen the export.");
                return;
            }
            try {
                var selection = List.copyOf(list.getSelectedValuesList());
                var selected = sample(selection);
                String preview = IncidentEvidence.preview(selected, notes.getText(), clock.instant());
                BooleanSupplier exportCurrent = selectAll
                        ? () -> targetCurrent.getAsBoolean() && selection.stream().allMatch(choice -> choice.sample().get().isPresent())
                        : targetCurrent;
                if (!review(owner, preview, exportCurrent, font)) {
                    return;
                }
            } catch (IllegalArgumentException exception) {
                message(owner, exception.getMessage());
            }
        }
    }

    private static List<IncidentEvidence.Item> sample(List<Choice> choices) {
        if (choices.size() > IncidentEvidence.MAX_ITEMS) {
            throw new IllegalArgumentException("Select up to " + IncidentEvidence.MAX_ITEMS + " items.");
        }
        return choices.stream().map(choice -> choice.sample().get()
                .orElseThrow(() -> new IllegalArgumentException(
                        "A selected excerpt is unavailable. Select a smaller range or remove the item."))).toList();
    }

    /** Returns true when the operator chooses to go back to the evidence selection. */
    private static boolean review(Component owner, String preview, BooleanSupplier targetCurrent, Font font) {
        var text = textArea(17);
        text.setEditable(false);
        text.setFont(FixedWidthFonts.forText(font.deriveFont(text.getFont().getSize2D()), preview));
        text.setText(preview);
        text.setCaretPosition(0);
        var redact = new JButton("Redact Selection");
        redact.setEnabled(false);
        text.addCaretListener(event -> redact.setEnabled(text.getSelectionStart() != text.getSelectionEnd()));
        redact.addActionListener(event -> {
            int start = text.getSelectionStart();
            text.replaceRange(IncidentEvidence.REDACTED, start, text.getSelectionEnd());
            text.setCaretPosition(start);
            text.requestFocusInWindow();
        });
        var pane = new JPanel(new MigLayout("fill, insets 0", "[grow,fill]", "[][grow][]"));
        var prompt = new JLabel("Review the text and redact any remaining private information before saving.");
        prompt.setLabelFor(text);
        pane.add(prompt, "wrap");
        pane.add(new JScrollPane(text), "grow, wrap");
        pane.add(redact, "align left");
        Object[] actions = {"Save As…", "Back", "Cancel"};
        int action = ResizableOptionPane.showOptionDialog(owner, HelpSurfaces.withHelp(pane, "diagnostics.evidence"), "Review Incident Evidence", JOptionPane.DEFAULT_OPTION,
                JOptionPane.PLAIN_MESSAGE, null, actions, actions[1]);
        if (action == 0) {
            save(owner, text.getText(), targetCurrent);
        }
        return action == 1;
    }

    private static void save(Component owner, String reviewed, BooleanSupplier targetCurrent) {
        var chooser = new ResizableFileChooser();
        chooser.setSelectedFile(new File("incident-evidence.txt"));
        if (chooser.showSaveDialog(owner) == JFileChooser.APPROVE_OPTION) {
            if (!targetCurrent.getAsBoolean()) {
                message(owner, "The selected session changed. Reopen the export.");
                return;
            }
            var path = chooser.getSelectedFile().toPath();
            new SwingWorker<Boolean, Void>() {
                @Override protected Boolean doInBackground() throws IOException {
                    if (!targetCurrent.getAsBoolean()) return false;
                    IncidentEvidence.write(path, reviewed);
                    return true;
                }

                @Override protected void done() {
                    try {
                        if (!get()) {
                            message(owner, OperationDiagnostics.report(log, "Save incident evidence", "EVIDENCE_SCOPE_CHANGED",
                                    "Evidence access changed. Reopen the export and review the available items."));
                        }
                    } catch (InterruptedException exception) {
                        Thread.currentThread().interrupt();
                    } catch (ExecutionException exception) {
                        message(owner, OperationDiagnostics.forFailure(log, "Save incident evidence", exception,
                                "The evidence could not be saved. Choose a new file name in a writable directory."));
                        save(owner, reviewed, targetCurrent);
                    }
                }
            }.execute();
        }
    }

    private static JTextArea textArea(int rows) {
        var area = new JTextArea(rows, 52);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        return area;
    }

    private static int choose(Component owner, JPanel pane, String title, String first) {
        Object[] actions = {first, "Cancel"};
        return ResizableOptionPane.showOptionDialog(owner, HelpSurfaces.withHelp(pane, "diagnostics.evidence"), title, JOptionPane.DEFAULT_OPTION,
                JOptionPane.PLAIN_MESSAGE, null, actions, actions[1]);
    }

    private static void message(Component owner, String text) {
        ResizableOptionPane.showMessageDialog(owner, text, TITLE, JOptionPane.INFORMATION_MESSAGE);
    }
}
