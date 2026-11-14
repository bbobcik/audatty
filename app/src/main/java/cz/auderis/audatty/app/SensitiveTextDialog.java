package cz.auderis.audatty.app;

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
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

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

        int result = JOptionPane.showConfirmDialog(owner, panel, title, JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (result != JOptionPane.OK_OPTION) {
            log.debug("Sensitive text prompt cancelled title={}", title);
            return Optional.empty();
        }
        char[] value = field.getPassword();
        log.info("Sensitive text prompt accepted title={} characterCount={}", title, value.length);
        return Optional.of(value);
    }

    static Optional<char[]> promptStoredSensitiveText(
            Component owner,
            String title,
            String prompt,
            List<SensitiveTextEntry> entries,
            Consumer<List<SensitiveTextEntry>> saver,
            Consumer<JDialog> showPrompt
    ) {
        log.trace("Showing stored sensitive text dialog title={}", title);
        DefaultListModel<SensitiveTextEntry> listModel = new DefaultListModel<>();
        (entries == null ? List.<SensitiveTextEntry>of() : entries).forEach(listModel::addElement);
        JList<SensitiveTextEntry> entryList = new JList<>(listModel);
        entryList.setCellRenderer(new EntryRenderer());
        JTextField nameField = new JTextField(24);
        JPasswordField valueField = new JPasswordField(24);
        char echoChar = valueField.getEchoChar();
        JCheckBox show = new JCheckBox("Show");
        show.addActionListener(event -> valueField.setEchoChar(show.isSelected() ? (char) 0 : echoChar));

        JButton addButton = new JButton("Add");
        JButton saveButton = new JButton("Save Entry");
        JButton deleteButton = new JButton("Delete");
        entryList.addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting()) {
                SensitiveTextEntry selected = entryList.getSelectedValue();
                if (selected != null) {
                    nameField.setText(selected.name());
                    valueField.setText(selected.text());
                }
            }
        });
        addButton.addActionListener(event -> {
            SensitiveTextEntry entry = new SensitiveTextEntry("", "New Sensitive Text", "");
            listModel.addElement(entry);
            entryList.setSelectedValue(entry, true);
            log.debug("Sensitive text entry added entryCount={}", listModel.size());
            persist(listModel, saver);
        });
        saveButton.addActionListener(event -> {
            int index = entryList.getSelectedIndex();
            final String entryName = nameField.getText()
                                              .trim();
            final String entryText = String.valueOf(valueField.getPassword());
            if (index < 0) {
                SensitiveTextEntry entry = new SensitiveTextEntry("", entryName, entryText);
                listModel.addElement(entry);
                entryList.setSelectedValue(entry, true);
            } else {
                listModel.set(index, listModel.get(index)
                                              .withNameAndText(entryName, entryText));
            }
            log.debug("Sensitive text entry saved selectedIndex={} entryCount={}", entryList.getSelectedIndex(), listModel.size());
            persist(listModel, saver);
        });
        deleteButton.addActionListener(event -> {
            int index = entryList.getSelectedIndex();
            if (index >= 0) {
                listModel.remove(index);
                log.debug("Sensitive text entry deleted index={} entryCount={}", index, listModel.size());
                persist(listModel, saver);
            }
        });

        JPanel panel = new JPanel(new MigLayout("fill, insets 0", "[180!][grow]", "[][grow][][]"));
        panel.add(new JLabel(prompt), "span 2, growx, wrap");
        panel.add(new JScrollPane(entryList), "grow, spany 3");
        panel.add(new JLabel("Name"), "");
        panel.add(nameField, "growx, wrap");
        panel.add(new JLabel("Sensitive text"), "");
        panel.add(valueField, "split 2, growx");
        panel.add(show, "wrap");
        panel.add(addButton, "split 3");
        panel.add(saveButton);
        panel.add(deleteButton, "wrap");

        JOptionPane pane = new JOptionPane(panel, JOptionPane.PLAIN_MESSAGE, JOptionPane.OK_CANCEL_OPTION,
                null, new Object[] { "Send", "Cancel" }, "Send");
        try {
            showPrompt.accept(pane.createDialog(owner, title));
            if (!"Send".equals(pane.getValue())) {
                log.debug("Stored sensitive text dialog cancelled title={}", title);
                return Optional.empty();
            }
            char[] value = valueField.getPassword();
            log.info("Stored sensitive text selected for sending title={} characterCount={}", title, value.length);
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
