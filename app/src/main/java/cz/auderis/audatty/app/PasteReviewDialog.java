package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.HelpSurfaces;
import cz.auderis.audatty.app.gui.editor.SnippetEditor;

import cz.auderis.audatty.app.diagnostics.OperationDiagnostics;

import java.awt.Font;

import cz.auderis.audatty.terminal.core.paste.PasteInspectionAction;
import cz.auderis.audatty.terminal.core.paste.PasteInspectionFinding;
import cz.auderis.audatty.terminal.swing.TerminalPastePolicyOutcome;
import cz.auderis.audatty.terminal.swing.TerminalPasteReviewRequest;
import net.miginfocom.swing.MigLayout;

import javax.swing.AbstractAction;
import javax.swing.ButtonGroup;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JRadioButtonMenuItem;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.KeyStroke;
import javax.swing.Timer;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.Window;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;

import static cz.auderis.audatty.terminal.core.paste.PasteInspectionAction.*;

/** Reviews a clipboard or snippet draft against the same paste assessment used at emission. */
final class PasteReviewDialog extends JDialog {
    private static final long serialVersionUID = 1L;

    private final SnippetEditor editor = new SnippetEditor("Text to paste", 12, 64, false);
    private final JTextArea findings = new JTextArea(3, 48);
    private final JLabel status = new JLabel();
    private final JButton paste = new JButton("Paste");
    private final transient TerminalPasteReviewRequest request;
    private final transient BooleanSupplier current;
    private final Timer refresh = new Timer(150, event -> refreshCandidate());
    private PasteInspectionAction mode = PASTE_AS_IS;
    private transient TerminalPasteReviewRequest.Candidate presented;
    private transient TerminalPasteReviewRequest.Draft result;

    PasteReviewDialog(Window owner, String target, String context, TerminalPasteReviewRequest request, BooleanSupplier current,
                      Font font) {
        super(owner, "Review Paste", ModalityType.APPLICATION_MODAL);
        this.request = request;
        this.current = current;
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setResizable(true);
        refresh.setRepeats(false);
        editor.load(request.text());
        editor.onChange(() -> {
            paste.setEnabled(false);
            refresh.restart();
        });

        findings.setEditable(false);
        findings.setLineWrap(true);
        findings.setWrapStyleWord(true);
        findings.getAccessibleContext().setAccessibleName("Current paste warnings");
        var warnings = new JScrollPane(findings);
        warnings.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        var header = new JPanel(new MigLayout("insets 8, fillx", "[0,grow,fill]", ""));
        header.add(plainLabel("Target: " + target), "wrap");
        header.add(plainLabel(context), "wrap");
        header.add(warnings, "growx, wrap");
        if (request.enter()) header.add(new JLabel("Enter follows the paste."));

        var options = new JButton("Paste Options");
        var menu = new JPopupMenu();
        var group = new ButtonGroup();
        addMode(menu, group, "Paste As Is", PASTE_AS_IS);
        addMode(menu, group, "Strip Final Newline", STRIP_FINAL_NEWLINE);
        addMode(menu, group, "Paste Line by Line", PASTE_LINE_BY_LINE);
        if (request.allowEditorHandoff()) {
            menu.addSeparator();
            var openEditor = new JMenuItem("Open in Command Editor");
            openEditor.addActionListener(event -> accept(OPEN_IN_COMMAND_EDITOR));
            menu.add(openEditor);
        }
        options.setComponentPopupMenu(menu);
        options.addActionListener(event -> menu.show(options, 0, options.getHeight()));
        editor.setFixedWidthFont(font);

        var cancel = new JButton("Cancel");
        cancel.addActionListener(event -> dispose());
        paste.addActionListener(event -> accept(mode));
        getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "cancelPaste");
        getRootPane().getActionMap().put("cancelPaste", new AbstractAction() {
            @Override public void actionPerformed(ActionEvent event) { dispose(); }
        });
        var footer = new JPanel(new MigLayout("insets 8, fillx", "[][0,grow,fill][][]", ""));
        footer.add(options);
        footer.add(status);
        footer.add(paste);
        footer.add(cancel);

        var content = new JPanel(new BorderLayout());
        content.add(header, BorderLayout.NORTH);
        content.add(editor, BorderLayout.CENTER);
        content.add(footer, BorderLayout.SOUTH);
        content.setPreferredSize(new Dimension(700, 440));
        setContentPane(content);
        HelpSurfaces.attach(this, "paste.review");
        refreshCandidate();
        pack();
        setLocationRelativeTo(owner);
        addWindowListener(new java.awt.event.WindowAdapter() {
            @Override public void windowOpened(java.awt.event.WindowEvent event) {
                editor.textArea().requestFocusInWindow();
            }
        });
    }

    private static JLabel plainLabel(String text) {
        var label = new JLabel();
        label.putClientProperty("html.disable", true);
        label.setText(text);
        label.setToolTipText(text);
        return label;
    }

    private void addMode(JPopupMenu menu, ButtonGroup group, String label, PasteInspectionAction action) {
        var item = new JRadioButtonMenuItem(label, mode == action);
        item.addActionListener(event -> {
            mode = action;
            refreshCandidate();
        });
        group.add(item);
        menu.add(item);
    }

    private void refreshCandidate() {
        refresh.stop();
        if (!current.getAsBoolean()) {
            staleTarget();
            return;
        }
        present(request.evaluate().apply(new TerminalPasteReviewRequest.Draft(mode, editor.text())));
    }

    private void present(TerminalPasteReviewRequest.Candidate candidate) {
        presented = candidate;
        var warnings = candidate.inspection().findings();
        findings.setText(warnings.isEmpty() ? "No paste warnings." : warnings.stream()
                .map(PasteInspectionFinding::explanation).distinct().collect(Collectors.joining("\n")));
        findings.setCaretPosition(0);
        String description = candidate.decision().outcome() == TerminalPastePolicyOutcome.DENY
                ? "The current paste policy blocks this text."
                : !candidate.hasText() ? "Enter text to paste." : switch (mode) {
                    case STRIP_FINAL_NEWLINE -> "Removes the final line break.";
                    case PASTE_LINE_BY_LINE -> "Uses carriage returns for line breaks.";
                    default -> " ";
                };
        status.setText(description);
        paste.setEnabled(candidate.canSend());
    }

    private void accept(PasteInspectionAction action) {
        if (!current.getAsBoolean()) {
            staleTarget();
            return;
        }
        var draft = new TerminalPasteReviewRequest.Draft(action, editor.text());
        if (action != OPEN_IN_COMMAND_EDITOR) {
            var checked = request.evaluate().apply(draft);
            if (!checked.equals(presented) || !checked.canSend()) {
                present(checked);
                return;
            }
        }
        result = draft;
        dispose();
    }

    Optional<TerminalPasteReviewRequest.Draft> result() {
        return Optional.ofNullable(result);
    }

    private void staleTarget() {
        paste.setEnabled(false);
        if (!"The session changed. Close this review and paste again.".equals(status.getText())) {
            status.setText(OperationDiagnostics.report(org.slf4j.LoggerFactory.getLogger(PasteReviewDialog.class),
                    "Review paste", "PASTE_TARGET_CHANGED", "The session changed. Close this review and paste again."));
        }
    }

    @Override public void dispose() {
        refresh.stop();
        super.dispose();
    }
}
