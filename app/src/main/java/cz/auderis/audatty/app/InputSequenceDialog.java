package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import cz.auderis.audatty.settings.InputSequence;
import net.miginfocom.swing.MigLayout;

import javax.swing.DefaultListCellRenderer;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.WindowConstants;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.function.Predicate;

/** Edits saved input sequences and reviews a single draft for replay. */
final class InputSequenceDialog extends JDialog {
    private static final long serialVersionUID = 1L;

    private final transient Predicate<List<InputSequence>> saver;
    private final InputTargetControl target;
    private final DefaultListModel<Draft> rows = new DefaultListModel<>();
    private final JList<Draft> sequenceList = new JList<>(rows);
    private final JTextField nameField = new JTextField(24);
    private final JTextArea textArea = new JTextArea(12, 48);
    private final JButton save = new JButton("Save");
    private final JButton remove = new JButton("Remove");
    private final JButton replay = new JButton("Replay");
    private final JLabel status = new JLabel(" ");
    private transient List<Draft> baseline;
    private boolean loading;
    private boolean reviewing;
    private boolean closing;

    InputSequenceDialog(JFrame owner, List<InputSequence> sequences, Predicate<List<InputSequence>> saver,
                        InputTargetControl target) {
        super(owner, "Input Sequences", false);
        this.saver = saver;
        this.target = target;
        baseline = sequences.stream().map(Draft::from).toList();
        setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent event) {
                if (canClose()) setVisible(false);
            }
        });
        setContentPane(contentPane());
        target.onTargetChanged(this::refreshActions);
        getContentPane().setPreferredSize(new Dimension(820, 520));
        pack();
        setLocationRelativeTo(owner);
        resetDraft();
    }

    private JPanel contentPane() {
        sequenceList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        sequenceList.setCellRenderer(new SequenceCellRenderer());
        sequenceList.addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting()) showSelection();
        });
        var edits = new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent event) { updateSelection(); }
            @Override public void removeUpdate(DocumentEvent event) { updateSelection(); }
            @Override public void changedUpdate(DocumentEvent event) { updateSelection(); }
        };
        nameField.getDocument().addDocumentListener(edits);
        textArea.getDocument().addDocumentListener(edits);

        JPanel editor = new JPanel(new MigLayout("fill, insets 8", "[][grow]", "[][grow]"));
        var nameLabel = new JLabel("Name");
        nameLabel.setLabelFor(nameField);
        editor.add(nameLabel);
        editor.add(nameField, "growx, wrap");
        var textLabel = new JLabel("Text");
        textLabel.setLabelFor(textArea);
        editor.add(textLabel, "top");
        editor.add(new JScrollPane(textArea), "grow, wrap");

        JPanel buttons = new JPanel(new MigLayout("insets 8, fillx", "[][][][0,grow][]", ""));
        var add = new JButton("New");
        add.addActionListener(event -> {
            rows.addElement(Draft.from(new InputSequence("", "New Sequence", "")));
            sequenceList.setSelectedIndex(rows.size() - 1);
            nameField.requestFocusInWindow();
        });
        save.addActionListener(event -> saveAll());
        remove.addActionListener(event -> removeSelection());
        replay.addActionListener(event -> replaySelection());
        buttons.add(add);
        buttons.add(save);
        buttons.add(remove);
        buttons.add(status, "growx");
        buttons.add(replay);

        JPanel panel = new JPanel(new BorderLayout());
        panel.add(target, BorderLayout.NORTH);
        panel.add(new JScrollPane(sequenceList), BorderLayout.WEST);
        panel.add(editor, BorderLayout.CENTER);
        panel.add(buttons, BorderLayout.SOUTH);
        return panel;
    }

    private void resetDraft() {
        loading = true;
        try {
            rows.clear();
            baseline.forEach(rows::addElement);
            if (!rows.isEmpty()) sequenceList.setSelectedIndex(0);
        } finally {
            loading = false;
        }
        showSelection();
    }

    private void showSelection() {
        if (loading) return;
        Draft selected = sequenceList.getSelectedValue();
        loading = true;
        try {
            nameField.setText(selected == null ? "" : selected.name());
            textArea.setText(selected == null ? "" : selected.text());
        } finally {
            loading = false;
        }
        refreshActions();
    }

    private void updateSelection() {
        int index = sequenceList.getSelectedIndex();
        if (loading || index < 0 || index >= rows.size()) return;
        rows.set(index, new Draft(rows.get(index).id(), nameField.getText(), textArea.getText()));
        refreshActions();
    }

    private void removeSelection() {
        int index = sequenceList.getSelectedIndex();
        if (index < 0) return;
        loading = true;
        try {
            rows.remove(index);
            sequenceList.setSelectedIndex(Math.min(index, rows.size() - 1));
        } finally {
            loading = false;
        }
        showSelection();
    }

    private boolean isDirty() {
        return !baseline.equals(Collections.list(rows.elements()));
    }

    private void refreshActions() {
        boolean selected = sequenceList.getSelectedIndex() >= 0;
        nameField.setEnabled(selected);
        textArea.setEnabled(selected);
        remove.setEnabled(selected);
        replay.setEnabled(selected && target.isCurrent() && !textArea.getText().isEmpty() && !reviewing);
        save.setEnabled(isDirty());
        status.setText(isDirty() ? "Unsaved changes" : " ");
    }

    private boolean saveAll() {
        var candidate = new ArrayList<InputSequence>(rows.size());
        for (int index = 0; index < rows.size(); index++) {
            var draft = rows.get(index);
            if (draft.name().isBlank()) {
                sequenceList.setSelectedIndex(index);
                ResizableOptionPane.showMessageDialog(this, "Enter a name for the selected sequence.",
                        "Input Sequence", JOptionPane.WARNING_MESSAGE);
                nameField.requestFocusInWindow();
                return false;
            }
            candidate.add(new InputSequence(draft.id(), draft.name().trim(), draft.text()));
        }
        if (!saver.test(List.copyOf(candidate))) return false;
        int selected = sequenceList.getSelectedIndex();
        baseline = candidate.stream().map(Draft::from).toList();
        resetDraft();
        sequenceList.setSelectedIndex(selected);
        return true;
    }

    boolean canClose() {
        if (reviewing || closing) return false;
        if (!isDirty()) return true;
        closing = true;
        try {
            Object[] options = {"Save", "Discard", "Stay"};
            int choice = ResizableOptionPane.showOptionDialog(this, "Save changes to input sequences before closing?",
                    "Unsaved Input Sequences", JOptionPane.DEFAULT_OPTION, JOptionPane.WARNING_MESSAGE,
                    null, options, options[2]);
            if (choice == 0) return saveAll();
            if (choice == 1) {
                resetDraft();
                return true;
            }
            return false;
        } finally {
            closing = false;
        }
    }

    private void replaySelection() {
        Draft selected = sequenceList.getSelectedValue();
        if (reviewing || selected == null || selected.text().isEmpty()) return;
        reviewing = true;
        refreshActions();
        try {
            target.review((coordinator, destination) -> reviewReplay(coordinator, destination, selected.text()));
        } finally {
            reviewing = false;
            refreshActions();
        }
    }

    private void reviewReplay(TerminalSessionCoordinator coordinator, String destination, String template) {
        var stillCurrent = target.captureReviewGuard(coordinator);
        var values = new LinkedHashMap<String, String>();
        try {
            for (var parameter : ProcedureParameters.parameters(template)) {
                String value = ResizableOptionPane.showInputDialog(this, parameter.label(), "Procedure Parameter", JOptionPane.QUESTION_MESSAGE);
                if (value == null || !stillCurrent.getAsBoolean()) return;
                values.put(parameter.name(), value);
            }
            var expanded = ProcedureParameters.expand(template, values);
            if (expanded.isEmpty()) {
                ResizableOptionPane.showMessageDialog(this, "A value did not match its parameter type.",
                        "Procedure Parameter", JOptionPane.WARNING_MESSAGE);
                return;
            }
            var preview = new JTextArea(destination + "\n\n" + expanded.get(), 10, 58);
            preview.setEditable(false);
            Object[] choices = {"Replay", "Cancel"};
            if (ResizableOptionPane.showOptionDialog(this, new JScrollPane(preview), "Review Procedure",
                    JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE, null, choices, choices[1]) == 0
                    && stillCurrent.getAsBoolean()) {
                coordinator.replayInputSequence(expanded.get());
            }
        } catch (IllegalArgumentException failure) {
            ResizableOptionPane.showMessageDialog(this, failure.getMessage(), "Procedure Parameter", JOptionPane.WARNING_MESSAGE);
        }
    }

    void showDialog() {
        target.refresh();
        setVisible(true);
        toFront();
    }

    void refreshTarget() {
        if (isShowing()) target.refresh();
    }

    void selectFrom(java.util.function.Supplier<java.util.Optional<ActiveSessionNode>> selection, boolean retarget) {
        target.selectFrom(selection, retarget);
    }

    private record Draft(String id, String name, String text) {
        static Draft from(InputSequence saved) {
            return new Draft(saved.id(), saved.name(), saved.text());
        }
    }

    private static final class SequenceCellRenderer extends DefaultListCellRenderer {
        private static final long serialVersionUID = 1L;

        @Override
        public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                       boolean isSelected, boolean cellHasFocus) {
            super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
            if (value instanceof Draft draft) setText(draft.name().isBlank() ? "Unnamed sequence" : draft.name());
            return this;
        }
    }
}
