package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import cz.auderis.audatty.settings.SensitiveTextEntry;
import net.miginfocom.swing.MigLayout;

import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.Component;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Predicate;

/** Prompts for credentials and manages labeled recall for one live connection. */
final class SensitiveTextDialog {
    private SensitiveTextDialog() {}

    static Optional<char[]> promptPassword(Component owner, String title, String prompt) {
        return promptSensitiveText(owner, title, prompt, "Password");
    }

    static Optional<char[]> promptSensitiveText(Component owner, String title, String prompt, String fieldLabel) {
        var field = new JPasswordField(24);
        var panel = new JPanel(new MigLayout("fillx, insets 0", "[][grow][]", ""));
        panel.add(plainLabel(prompt), "span, wrap");
        panel.add(caption(fieldLabel == null || fieldLabel.isBlank() ? "Sensitive text" : fieldLabel, field));
        panel.add(field, "growx");
        panel.add(reveal(field), "wrap");
        try {
            int result = ResizableOptionPane.showConfirmDialog(owner, panel, title, JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
            return result == JOptionPane.OK_OPTION ? Optional.of(field.getPassword()) : Optional.empty();
        } finally {
            field.setText("");
        }
    }

    static Optional<char[]> promptLabeledSensitiveText(Component owner, String title, String prompt,
            List<SensitiveTextEntry> entries, Predicate<List<SensitiveTextEntry>> saver,
            Consumer<JDialog> showPrompt, SensitiveTextVault vault, BooleanSupplier isCurrent) {
        return new SendForm(entries, saver, vault, isCurrent).show(owner, title, prompt, showPrompt);
    }

    private record Choice(SensitiveTextEntry entry) {
        @Override public String toString() { return entry == null ? "One-time value" : entry.name(); }
    }

    private static final class SendForm {
        private final JComboBox<Choice> choices = new JComboBox<>();
        private final JPasswordField value = new JPasswordField(30);
        private final JButton saveValue = new JButton("Save to Vault");
        private final JButton forget = new JButton("Forget Value");
        private final JButton lock = new JButton("Lock Vault");
        private final JButton rename = new JButton("Rename Label…");
        private final JButton delete = new JButton("Delete Label…");
        private final JButton send = new JButton("Send");
        private final JLabel state = new JLabel(" ");
        private final Predicate<List<SensitiveTextEntry>> saver;
        private final SensitiveTextVault vault;
        private final BooleanSupplier current;
        private List<SensitiveTextEntry> labels;

        SendForm(List<SensitiveTextEntry> entries, Predicate<List<SensitiveTextEntry>> saver,
                 SensitiveTextVault vault, BooleanSupplier current) {
            this.labels = List.copyOf(entries);
            this.saver = saver;
            this.vault = vault;
            this.current = current;
            choices.setRenderer(new DefaultListCellRenderer() {
                @Override public Component getListCellRendererComponent(JList<?> list, Object item, int index,
                                                                         boolean selected, boolean focused) {
                    putClientProperty("html.disable", true);
                    return super.getListCellRendererComponent(list, item, index, selected, focused);
                }
            });
            loadLabels(null);
            choices.addActionListener(event -> {
                value.setText("");
                refresh();
            });
            value.getDocument().addDocumentListener(new DocumentListener() {
                @Override public void insertUpdate(DocumentEvent event) { refresh(); }
                @Override public void removeUpdate(DocumentEvent event) { refresh(); }
                @Override public void changedUpdate(DocumentEvent event) { refresh(); }
            });
            lock.addActionListener(event -> {
                vault.lock();
                value.setText("");
                refresh();
            });
            refresh();
        }

        Optional<char[]> show(Component owner, String title, String prompt, Consumer<JDialog> showPrompt) {
            var panel = new JPanel(new MigLayout("fillx, insets 0, gapy 7", "[][grow,fill][]", ""));
            panel.add(plainLabel(prompt), "span, wmin 0, wrap");
            panel.add(caption("Label", choices));
            panel.add(choices, "span 2, w 260:350:520, wrap");
            var add = new JButton("New Label…");
            add.addActionListener(event -> editLabel(panel, null));
            rename.addActionListener(event -> editLabel(panel, selected()));
            delete.addActionListener(event -> deleteLabel(panel));
            panel.add(add, "skip, span 2, split 3");
            panel.add(rename);
            panel.add(delete, "wrap");
            panel.add(caption("Sensitive text", value), "gaptop 5");
            panel.add(value, "growx, wmin 0");
            panel.add(reveal(value), "wrap");
            panel.add(state, "skip, span 2, wrap");
            saveValue.addActionListener(event -> saveValue(panel));
            forget.addActionListener(event -> {
                var entry = selected();
                if (entry != null && forgetValue(panel, entry)) refresh();
            });
            panel.add(saveValue, "skip, span 2, split 3");
            panel.add(forget);
            panel.add(lock, "wrap");

            var pane = new JOptionPane(panel, JOptionPane.PLAIN_MESSAGE, JOptionPane.OK_CANCEL_OPTION,
                    null, new Object[]{send, "Cancel"}, send);
            var result = new AtomicReference<char[]>();
            send.addActionListener(event -> {
                if (!current.getAsBoolean()) return;
                var label = selected();
                char[] text = value.getPassword();
                if (text.length == 0) {
                    if (label == null || !vault.exists() || !VaultAccessDialog.unlock(panel, vault) || !current.getAsBoolean()) return;
                    text = vault.recall(label.id()).orElse(text);
                    if (text.length == 0) {
                        refresh();
                        return;
                    }
                }
                result.set(text);
                pane.setValue(send);
            });
            var dialog = ResizableOptionPane.createDialog(pane, owner, title);
            dialog.getRootPane().setDefaultButton(send);
            SwingUtilities.invokeLater(value::requestFocusInWindow);
            var timer = new Timer(1000, event -> refresh());
            try {
                timer.start();
                showPrompt.accept(dialog);
                if (pane.getValue() == send && current.getAsBoolean()) return Optional.ofNullable(result.getAndSet(null));
                return Optional.empty();
            } finally {
                timer.stop();
                value.setText("");
                char[] unused = result.getAndSet(null);
                if (unused != null) Arrays.fill(unused, '\0');
            }
        }

        private void refresh() {
            var label = selected();
            boolean live = current.getAsBoolean();
            boolean saved = label != null && vault.contains(label.id());
            boolean locked = vault.exists() && !vault.isUnlocked();
            boolean typed = value.getDocument().getLength() > 0;
            send.setEnabled(live && (typed || saved || label != null && locked));
            saveValue.setEnabled(label != null && typed);
            forget.setEnabled(saved || label != null && locked);
            lock.setEnabled(vault.isUnlocked());
            rename.setEnabled(label != null);
            delete.setEnabled(label != null);
            String caption = " ";
            if (!live) caption = "This connection is no longer available.";
            else if (saved) caption = typed ? "Send will use the value you entered." : "Ready to use the saved value.";
            else if (label != null && locked && !typed) caption = "Unlock the vault to use a saved value.";
            else if (label != null) caption = "Enter a value for this label.";
            state.setText(caption);
        }

        private void saveValue(Component owner) {
            var entry = selected();
            if (entry == null || !VaultAccessDialog.unlock(owner, vault)) return;
            char[] text = value.getPassword();
            try {
                vault.save(entry.id(), text);
                value.setText("");
                refresh();
            } catch (java.io.IOException failure) {
                VaultAccessDialog.showProblem(owner, "Save Sensitive Text", VaultAccessDialog.displayFailure(failure));
            } finally {
                Arrays.fill(text, '\0');
            }
        }

        private boolean forgetValue(Component owner, SensitiveTextEntry entry) {
            if (!vault.exists()) return true;
            if (!VaultAccessDialog.unlock(owner, vault)) return false;
            try {
                vault.forget(entry.id());
                return true;
            } catch (java.io.IOException failure) {
                VaultAccessDialog.showProblem(owner, "Forget Sensitive Text", VaultAccessDialog.displayFailure(failure));
                return false;
            }
        }

        private SensitiveTextEntry selected() {
            return choices.getSelectedItem() instanceof Choice choice ? choice.entry() : null;
        }

        private void editLabel(Component owner, SensitiveTextEntry old) {
            var field = new JTextField(old == null ? "" : old.name(), 24);
            String title = old == null ? "New Label" : "Rename Label";
            if (ResizableOptionPane.showConfirmDialog(owner, new Object[]{"Label name", field}, title,
                    JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) != JOptionPane.OK_OPTION) return;
            String name = field.getText().strip();
            if (name.isBlank() || labels.stream().anyMatch(label -> label != old && label.name().equalsIgnoreCase(name))) {
                ResizableOptionPane.showMessageDialog(owner, "Enter a unique label name.", title, JOptionPane.WARNING_MESSAGE);
                return;
            }
            var updated = new ArrayList<>(labels);
            var entry = old == null ? new SensitiveTextEntry("", name) : old.withName(name);
            if (old == null) updated.add(entry);
            else updated.set(updated.indexOf(old), entry);
            if (saver.test(List.copyOf(updated))) {
                labels = List.copyOf(updated);
                loadLabels(entry);
            }
        }

        private void deleteLabel(Component owner) {
            var entry = selected();
            if (entry == null || ResizableOptionPane.showConfirmDialog(owner, "Delete this label and forget its value?",
                    "Delete Label", JOptionPane.OK_CANCEL_OPTION, JOptionPane.WARNING_MESSAGE) != JOptionPane.OK_OPTION) return;
            var updated = labels.stream().filter(label -> !label.id().equals(entry.id())).toList();
            if (forgetValue(owner, entry) && saver.test(updated)) {
                labels = updated;
                loadLabels(null);
            }
        }

        private void loadLabels(SensitiveTextEntry selected) {
            var model = new DefaultComboBoxModel<Choice>();
            model.addElement(new Choice(null));
            labels.forEach(entry -> model.addElement(new Choice(entry)));
            choices.setModel(model);
            choices.setSelectedItem(new Choice(selected));
        }
    }

    private static JLabel plainLabel(String text) {
        var label = new JLabel(text);
        label.putClientProperty("html.disable", true);
        return label;
    }

    private static JLabel caption(String text, JComponent field) {
        var label = plainLabel(text);
        label.setLabelFor(field);
        return label;
    }

    private static JCheckBox reveal(JPasswordField field) {
        char echo = field.getEchoChar();
        var show = new JCheckBox("Show");
        show.addActionListener(event -> field.setEchoChar(show.isSelected() ? (char) 0 : echo));
        return show;
    }
}
