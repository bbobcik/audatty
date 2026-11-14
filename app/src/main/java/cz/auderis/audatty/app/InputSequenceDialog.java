package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import cz.auderis.audatty.settings.InputSequence;
import lombok.extern.slf4j.Slf4j;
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
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Provides input sequence dialog behavior for desktop application code.
 */

@Slf4j
final class InputSequenceDialog extends JDialog {

    private static final long serialVersionUID = 1L;

    private final transient Consumer<List<InputSequence>> saver;
    private final InputTargetControl target;
    private final DefaultListModel<InputSequence> listModel;
    private final JList<InputSequence> sequenceList;
    private final JTextField nameField;
    private final JTextArea textArea;

    InputSequenceDialog(
            JFrame owner,
            List<InputSequence> sequences,
            Consumer<List<InputSequence>> saver,
            InputTargetControl target
    ) {
        super(owner, "Input Sequences", false);
        this.saver = saver;
        this.target = target;
        this.listModel = new DefaultListModel<>();
        sequences.forEach(listModel::addElement);
        this.sequenceList = new JList<>(listModel);
        this.nameField = new JTextField(24);
        this.textArea = new JTextArea(12, 48);

        setDefaultCloseOperation(WindowConstants.HIDE_ON_CLOSE);
        setContentPane(contentPane());
        getContentPane().setPreferredSize(new Dimension(820, 520));
        pack();
        setLocationRelativeTo(owner);
        if (!listModel.isEmpty()) {
            sequenceList.setSelectedIndex(0);
        }
    }

    /**
     * Coordinates the content pane helper behavior for the surrounding workflow.
     */
    private JPanel contentPane() {
        sequenceList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        sequenceList.setCellRenderer(new SequenceCellRenderer());
        sequenceList.addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting()) {
                loadSelectedSequence();
            }
        });

        JPanel editor = new JPanel(new MigLayout("fill, insets 8", "[][grow]", "[][grow]"));
        editor.add(new JLabel("Name"));
        editor.add(nameField, "growx, wrap");
        editor.add(new JLabel("Text"), "top");
        editor.add(new JScrollPane(textArea), "grow, wrap");

        JPanel buttons = new JPanel(new MigLayout("insets 8, fillx", "[][][][grow][]", ""));
        JButton addButton = new JButton("New");
        addButton.addActionListener(event -> addSequence());
        JButton saveButton = new JButton("Save");
        saveButton.addActionListener(event -> saveSelectedSequence());
        JButton deleteButton = new JButton("Delete");
        deleteButton.addActionListener(event -> deleteSelectedSequence());
        JButton replayButton = new JButton("Replay");
        replayButton.addActionListener(event -> replaySelectedSequence());
        buttons.add(addButton);
        buttons.add(saveButton);
        buttons.add(deleteButton);
        buttons.add(replayButton, "skip, right");

        JPanel panel = new JPanel(new BorderLayout());
        panel.add(target, BorderLayout.NORTH);
        panel.add(new JScrollPane(sequenceList), BorderLayout.WEST);
        panel.add(editor, BorderLayout.CENTER);
        panel.add(buttons, BorderLayout.SOUTH);
        return panel;
    }

    /**
     * Loads the load selected sequence state into the current view.
     */
    private void loadSelectedSequence() {
        InputSequence selected = sequenceList.getSelectedValue();
        if (selected == null) {
            nameField.setText("");
            textArea.setText("");
            return;
        }
        nameField.setText(selected.name());
        textArea.setText(selected.text());
    }

    /**
     * Coordinates the add sequence helper behavior for the surrounding workflow.
     */
    private void addSequence() {
        InputSequence sequence = new InputSequence("", "New Sequence", "");
        listModel.addElement(sequence);
        sequenceList.setSelectedIndex(listModel.size() - 1);
        log.debug("Input sequence added sequenceCount={}", listModel.size());
        saveAll();
    }

    /**
     * Persists the save selected sequence state from the current view.
     */
    private boolean saveSelectedSequence() {
        int index = sequenceList.getSelectedIndex();
        if (index < 0) {
            return false;
        }
        try {
            final String sequenceName = nameField.getText()
                                                 .trim();
            final String sequenceText = textArea.getText();
            InputSequence updated = listModel.get(index)
                                             .withNameAndText(sequenceName, sequenceText);
            listModel.set(index, updated);
            sequenceList.setSelectedIndex(index);
            saveAll();
            log.debug("Input sequence saved index={} characterCount={}", index, updated.text()
                                                                                       .length());
            return true;
        } catch (IllegalArgumentException exception) {
            log.warn("Input sequence validation failed", exception);
            final String errorMessage = exception.getMessage();
            ResizableOptionPane.showMessageDialog(this, errorMessage, "Input Sequence", JOptionPane.ERROR_MESSAGE);
            return false;
        }
    }

    /**
     * Deletes the selected delete selected sequence state after validation.
     */
    private void deleteSelectedSequence() {
        int index = sequenceList.getSelectedIndex();
        if (index < 0) {
            return;
        }
        listModel.remove(index);
        if (!listModel.isEmpty()) {
            sequenceList.setSelectedIndex(Math.min(index, listModel.size() - 1));
        }
        log.debug("Input sequence deleted index={} sequenceCount={}", index, listModel.size());
        saveAll();
    }

    /**
     * Coordinates the replay selected sequence helper behavior for the surrounding workflow.
     */
    private void replaySelectedSequence() {
        if (saveSelectedSequence()) {
            InputSequence selected = sequenceList.getSelectedValue();
            if (selected != null && !selected.text()
                                             .isEmpty()) {
                log.info("Input sequence replay requested index={} characterCount={}", sequenceList.getSelectedIndex(), selected.text()
                                                                                                                                .length());
                target.review((coordinator, destination) -> reviewReplay(coordinator, destination, selected.text()));
            }
        }
    }

    private void reviewReplay(TerminalSessionCoordinator coordinator, String destination, String template) {
        var stillCurrent = coordinator.captureInputTarget();
        java.util.Map<String, String> values = new java.util.LinkedHashMap<>();
        try {
            for (var parameter : ProcedureParameters.parameters(template)) {
                String value = ResizableOptionPane.showInputDialog(this, parameter.label(), "Procedure Parameter", JOptionPane.QUESTION_MESSAGE);
                if (value == null || !stillCurrent.getAsBoolean()) {
                    return;
                }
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
            Object[] choices = { "Replay", "Cancel" };
            if (ResizableOptionPane.showOptionDialog(this, new JScrollPane(preview), "Review Procedure",
                    JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE, null, choices, choices[1]) == 0
                    && stillCurrent.getAsBoolean()) {
                coordinator.replayInputSequence(expanded.get());
            }
        } catch (IllegalArgumentException exception) {
            ResizableOptionPane.showMessageDialog(this, exception.getMessage(), "Procedure Parameter", JOptionPane.WARNING_MESSAGE);
        }
    }

    /**
     * Persists the save all state from the current view.
     */
    private void saveAll() {
        List<InputSequence> sequences = new ArrayList<>(listModel.size());
        for (int i = 0; i < listModel.size(); i++) {
            sequences.add(listModel.get(i));
        }
        log.trace("Persisting input sequences sequenceCount={}", sequences.size());
        saver.accept(List.copyOf(sequences));
    }

    void showDialog() {
        target.refresh();
        log.info("Input sequence dialog opened sequenceCount={}", listModel.size());
        setVisible(true);
        toFront();
    }

    /**
     * Provides sequence cell renderer behavior for desktop application code.
     */
    private static final class SequenceCellRenderer extends DefaultListCellRenderer {

        private static final long serialVersionUID = 1L;

        @Override
        public Component getListCellRendererComponent(
                JList<?> list,
                Object value,
                int index,
                boolean isSelected,
                boolean cellHasFocus
        ) {
            Component component = super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
            if (component instanceof JLabel label && value instanceof InputSequence sequence) {
                label.setText(sequence.name());
            }
            return component;
        }

    }

}
