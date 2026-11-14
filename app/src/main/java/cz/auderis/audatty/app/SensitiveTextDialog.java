package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import cz.auderis.audatty.settings.SensitiveTextEntry;
import lombok.extern.slf4j.Slf4j;
import net.miginfocom.swing.MigLayout;

import javax.swing.DefaultListCellRenderer;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import java.awt.Component;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.BooleanSupplier;
import javax.swing.JComboBox;

/**
 * Provides sensitive text dialog behavior for desktop application code.
 */

@Slf4j
final class SensitiveTextDialog {

    private SensitiveTextDialog() {
    }

    static Optional<char[]> promptPassword(Component owner, String title, String prompt) {
        return promptSensitiveText(owner, title, prompt, "Password");
    }

    /**
     * Coordinates the prompt sensitive text helper behavior for the surrounding workflow.
     */
    static Optional<char[]> promptSensitiveText(Component owner, String title, String prompt, String fieldLabel) {
        log.trace("Showing sensitive text prompt title={}", title);
        JPasswordField field = new JPasswordField(24);
        char echoChar = field.getEchoChar();
        JCheckBox show = new JCheckBox("Show");
        show.addActionListener(event -> field.setEchoChar(show.isSelected() ? (char) 0 : echoChar));

        JPanel panel = new JPanel(new MigLayout("fillx, insets 0", "[][grow]", ""));
        panel.add(new JLabel(prompt), "span 2, wrap");
        panel.add(new JLabel(fieldLabel == null || fieldLabel.isBlank() ? "Sensitive text" : fieldLabel));
        panel.add(field, "split 2, growx");
        panel.add(show, "wrap");

        try {
            int result = ResizableOptionPane.showConfirmDialog(owner, panel, title, JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
            return result == JOptionPane.OK_OPTION ? Optional.of(field.getPassword()) : Optional.empty();
        } finally {
            field.setText("");
        }
    }

    static Optional<char[]> promptLabeledSensitiveText(
            Component owner,
            String title,
            String prompt,
            List<SensitiveTextEntry> entries,
            Consumer<List<SensitiveTextEntry>> saver,
            Consumer<JDialog> showPrompt,
            SessionCredentialCache credentials,
            BooleanSupplier isCurrent
    ) {
        DefaultListModel<SensitiveTextEntry> listModel = new DefaultListModel<>();
        (entries == null ? List.<SensitiveTextEntry>of() : entries).forEach(listModel::addElement);
        JList<SensitiveTextEntry> entryList = new JList<>(listModel);
        entryList.setCellRenderer(new EntryRenderer());
        JTextField nameField = new JTextField(24);
        JPasswordField valueField = new JPasswordField(24);
        char echoChar = valueField.getEchoChar();
        JCheckBox show = new JCheckBox("Show");
        show.addActionListener(event -> valueField.setEchoChar(show.isSelected() ? (char) 0 : echoChar));
        var purpose = new JComboBox<>(SessionCredentialCache.Purpose.values());
        var remember = new JCheckBox("Remember for this connection (15 minutes)");
        var forget = new JButton("Forget");
        var lock = new JButton("Lock all");
        Runnable updateCredentialState = () -> forget.setEnabled(isCurrent.getAsBoolean()
                && credentials.available((SessionCredentialCache.Purpose) purpose.getSelectedItem()));
        purpose.addActionListener(event -> updateCredentialState.run());
        forget.addActionListener(event -> {
            credentials.remove((SessionCredentialCache.Purpose) purpose.getSelectedItem());
            updateCredentialState.run();
        });
        lock.addActionListener(event -> {
            credentials.lock();
            valueField.setText("");
            remember.setSelected(false);
            updateCredentialState.run();
        });
        updateCredentialState.run();

        JButton addButton = new JButton("Add");
        JButton saveButton = new JButton("Save Label");
        JButton deleteButton = new JButton("Delete");
        entryList.addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting()) {
                SensitiveTextEntry selected = entryList.getSelectedValue();
                if (selected != null) {
                    nameField.setText(selected.name());
                    valueField.setText("");
                }
            }
        });
        addButton.addActionListener(event -> {
            SensitiveTextEntry entry = new SensitiveTextEntry("", "New Sensitive Text");
            listModel.addElement(entry);
            entryList.setSelectedValue(entry, true);
            log.debug("Sensitive text entry added entryCount={}", listModel.size());
            persist(listModel, saver);
        });
        saveButton.addActionListener(event -> {
            int index = entryList.getSelectedIndex();
            final String entryName = nameField.getText()
                                              .trim();
            if (entryName.isEmpty()) {
                return;
            }
            if (index < 0) {
                SensitiveTextEntry entry = new SensitiveTextEntry("", entryName);
                listModel.addElement(entry);
                entryList.setSelectedValue(entry, true);
            } else {
                listModel.set(index, listModel.get(index)
                                              .withName(entryName));
            }
            log.debug("Sensitive text entry saved selectedIndex={} entryCount={}", entryList.getSelectedIndex(), listModel.size());
            persist(listModel, saver);
        });
        deleteButton.addActionListener(event -> {
            int index = entryList.getSelectedIndex();
            if (index >= 0) {
                credentials.lock();
                updateCredentialState.run();
                listModel.remove(index);
                log.debug("Sensitive text entry deleted index={} entryCount={}", index, listModel.size());
                persist(listModel, saver);
            }
        });

        JPanel panel = new JPanel(new MigLayout("fill, insets 0", "[180!][grow]", "[][grow][][]"));
        var destination = new JLabel(prompt);
        destination.putClientProperty("html.disable", true);
        panel.add(destination, "span 2, growx, wrap");
        panel.add(new JScrollPane(entryList), "grow, spany 3");
        panel.add(new JLabel("Label (saved)"), "");
        panel.add(nameField, "growx, wrap");
        panel.add(new JLabel("Sensitive text"), "");
        panel.add(valueField, "split 2, growx");
        panel.add(show, "wrap");
        panel.add(addButton, "split 3");
        panel.add(saveButton);
        panel.add(deleteButton, "wrap");
        panel.add(new JLabel("Purpose"), "skip 1");
        panel.add(purpose, "growx, wrap");
        panel.add(remember, "skip 1, span 2, wrap");
        panel.add(forget, "skip 1, split 2");
        panel.add(lock, "wrap");

        JOptionPane pane = new JOptionPane(panel, JOptionPane.PLAIN_MESSAGE, JOptionPane.OK_CANCEL_OPTION,
                null, new Object[] { "Send Typed Value", "Send Remembered Value", "Cancel" }, "Cancel");
        try {
            showPrompt.accept(ResizableOptionPane.createDialog(pane, owner, title));
            if (!isCurrent.getAsBoolean()) {
                return Optional.empty();
            }
            var selected = (SessionCredentialCache.Purpose) purpose.getSelectedItem();
            if ("Send Remembered Value".equals(pane.getValue())) {
                Optional<char[]> recalled = credentials.recall(selected);
                if (recalled.isEmpty()) {
                    ResizableOptionPane.showMessageDialog(owner, "No remembered value for this connection and purpose. Enter the value again.",
                            title, JOptionPane.INFORMATION_MESSAGE);
                }
                return recalled;
            }
            if (!"Send Typed Value".equals(pane.getValue())) {
                return Optional.empty();
            }
            char[] value = valueField.getPassword();
            if (value.length == 0) {
                Arrays.fill(value, '\0');
                return Optional.empty();
            }
            if (remember.isSelected()) {
                credentials.store(selected, value);
            }
            return Optional.of(value);
        } finally {
            valueField.setText("");
        }
    }

    /**
     * Coordinates the persist helper behavior for the surrounding workflow.
     */
    private static void persist(DefaultListModel<SensitiveTextEntry> listModel, Consumer<List<SensitiveTextEntry>> saver) {
        if (saver == null) {
            log.trace("Sensitive text entry persistence skipped; saver missing");
            return;
        }
        List<SensitiveTextEntry> values = new ArrayList<>(listModel.size());
        for (int index = 0; index < listModel.size(); index++) {
            values.add(listModel.get(index));
        }
        log.trace("Persisting sensitive text entries entryCount={}", values.size());
        saver.accept(values);
    }

    /**
     * Provides entry renderer behavior for desktop application code.
     */
    private static final class EntryRenderer extends DefaultListCellRenderer {

        private static final long serialVersionUID = 1L;

        /**
         * {@inheritDoc}
         */
        @Override
        public Component getListCellRendererComponent(JList<?> list, Object value, int index, boolean selected, boolean focused) {
            JLabel label = (JLabel) super.getListCellRendererComponent(list, value, index, selected, focused);
            if (value instanceof SensitiveTextEntry entry) {
                label.setText(entry.name());
            }
            return label;
        }
    }

}
