package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import cz.auderis.audatty.settings.ScopedInputSequences.Entry;
import net.miginfocom.swing.MigLayout;
import org.slf4j.LoggerFactory;

import javax.swing.*;
import java.awt.Component;
import java.awt.Dimension;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

/** Edits the entries owned by a single configuration scope. */
final class InputSequenceCatalogEditor {
    interface Access {
        List<Entry> entries();
        boolean canSave(Component owner, List<Entry> baseline);
        boolean save(Component owner, List<Entry> baseline, List<Entry> candidate);
        boolean references(String vaultId);
        long referenceCount(String vaultId);
    }

    private InputSequenceCatalogEditor() {}

    static void show(Component owner, String scope, Access access, SensitiveTextVault vault) {
        var model = new DefaultListModel<Entry>();
        var list = new JList<>(model);
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setCellRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> ownerList, Object value, int index,
                                                          boolean selected, boolean focused) {
                super.getListCellRendererComponent(ownerList, value, index, selected, focused);
                putClientProperty("html.disable", true);
                if (value instanceof Entry entry) setText(entry.name() + (entry.sensitive() ? " · Sensitive" : ""));
                return this;
            }
        });
        var edit = new JButton("Edit…");
        var setValue = new JButton("Set Value…");
        var remove = new JButton("Remove…");
        var add = new JButton("New…");
        var lock = new JButton("Lock Vault");
        var panel = new JPanel(new MigLayout("insets 0, fill", "[][][][][grow]", "[][grow,fill][]"));
        var title = new JLabel(scope);
        title.putClientProperty("html.disable", true);
        panel.add(title, "span, wrap");
        panel.add(new JScrollPane(list), "span, grow, wrap");
        panel.add(add);
        panel.add(edit);
        panel.add(setValue);
        panel.add(remove);
        panel.add(lock);
        panel.setPreferredSize(new Dimension(560, 340));
        Runnable enable = () -> {
            var selected = list.getSelectedValue();
            edit.setEnabled(selected != null);
            remove.setEnabled(selected != null);
            setValue.setEnabled(selected != null && selected.sensitive());
            lock.setEnabled(vault.isUnlocked());
        };
        Runnable reload = () -> {
            var previous = list.getSelectedValue();
            model.clear();
            model.addAll(access.entries());
            if (previous != null) {
                for (int i = 0; i < model.size(); i++) {
                    if (model.get(i).id().equals(previous.id())) {
                        list.setSelectedIndex(i);
                        break;
                    }
                }
            }
            if (list.isSelectionEmpty() && !model.isEmpty()) list.setSelectedIndex(0);
            enable.run();
        };
        list.addListSelectionListener(event -> enable.run());
        add.addActionListener(event -> { editEntry(panel, access, vault, null); reload.run(); });
        edit.addActionListener(event -> { editEntry(panel, access, vault, list.getSelectedValue()); reload.run(); });
        setValue.addActionListener(event -> { setValue(panel, access, vault, list.getSelectedValue()); reload.run(); });
        remove.addActionListener(event -> { remove(panel, access, vault, list.getSelectedValue()); reload.run(); });
        lock.addActionListener(event -> { vault.lock(); enable.run(); });
        reload.run();
        Object[] close = {"Close"};
        ResizableOptionPane.showOptionDialog(owner, panel, "Manage Input Sequences", JOptionPane.DEFAULT_OPTION,
                JOptionPane.PLAIN_MESSAGE, null, close, close[0]);
    }

    private static void editEntry(Component owner, Access access, SensitiveTextVault vault, Entry previous) {
        var baseline = access.entries();
        if (previous != null && !baseline.contains(previous)) return;
        var name = new JTextField(previous == null ? "" : previous.name(), 30);
        var kind = new JComboBox<>(new String[]{"Normal", "Sensitive"});
        if (previous != null && previous.sensitive()) kind.setSelectedIndex(1);
        var body = new JTextArea(previous == null ? "" : previous.text(), 7, 34);
        var editor = new JScrollPane(body);
        var value = new JPasswordField(30);
        var bodyLabel = new JLabel("Text");
        var valueLabel = new JLabel("Sensitive text");
        var form = new JPanel(new MigLayout("insets 0, fillx, hidemode 3", "[][grow,fill]"));
        addField(form, new JLabel("Name"), name);
        if (previous == null) addField(form, new JLabel("Type"), kind);
        bodyLabel.setLabelFor(body);
        addField(form, bodyLabel, editor);
        addField(form, valueLabel, value);
        Runnable showFields = () -> {
            boolean normal = kind.getSelectedIndex() == 0;
            editor.setVisible(normal);
            bodyLabel.setVisible(normal);
            value.setVisible(!normal && previous == null);
            valueLabel.setVisible(value.isVisible());
        };
        kind.addActionListener(event -> showFields.run());
        showFields.run();
        var title = previous == null ? "New Input Sequence" : "Edit Input Sequence";
        var choices = new Object[]{"Save", "Cancel"};
        try {
            while (ResizableOptionPane.showOptionDialog(owner, form, title, JOptionPane.DEFAULT_OPTION,
                    JOptionPane.PLAIN_MESSAGE, null, choices, choices[0]) == 0) {
                String label = name.getText().strip();
                if (label.isEmpty() || baseline.stream().anyMatch(entry -> entry != previous
                        && cz.auderis.audatty.settings.ScopedInputSequences.nameKey(label)
                                .equals(cz.auderis.audatty.settings.ScopedInputSequences.nameKey(entry.name())))) {
                    problem(owner, "INPUT_SEQUENCE_NAME", "Enter a distinct name for this scope.");
                    continue;
                }
                String id = previous == null ? UUID.randomUUID().toString() : previous.id();
                if (kind.getSelectedIndex() == 0) {
                    access.save(owner, baseline, replace(baseline, previous, Entry.normal(id, label, body.getText())));
                    return;
                }
                if (previous != null) {
                    access.save(owner, baseline, replace(baseline, previous, Entry.sensitive(id, label, previous.vaultId())));
                    return;
                }
                char[] entered = value.getPassword();
                try {
                    if (entered.length == 0 || entered.length > 2048) {
                        problem(owner, "INVALID_SEQUENCE_VALUE", "Enter 1 to 2,048 characters.");
                        continue;
                    }
                    if (VaultAccessDialog.unlock(owner, vault)) storeValue(owner, access, vault, baseline, null, id, label, entered);
                    return;
                } finally {
                    Arrays.fill(entered, '\0');
                }
            }
        } finally {
            value.setText("");
        }
    }

    static void setValue(Component owner, Access access, SensitiveTextVault vault, Entry entry) {
        var baseline = access.entries();
        if (entry == null || !entry.sensitive() || !baseline.contains(entry)) return;
        SensitiveTextDialog.promptSensitiveText(owner, "Set Sensitive Sequence Value", entry.name(), "New value")
                .ifPresent(entered -> {
                    try {
                        if (VaultAccessDialog.unlock(owner, vault)) {
                            storeValue(owner, access, vault, baseline, entry, entry.id(), entry.name(), entered);
                        }
                    } finally {
                        Arrays.fill(entered, '\0');
                    }
                });
    }

    private static void storeValue(Component owner, Access access, SensitiveTextVault vault, List<Entry> baseline,
                                   Entry old, String id, String name, char[] entered) {
        if (!access.canSave(owner, baseline)) return;
        String newId = UUID.randomUUID().toString();
        var updated = replace(baseline, old, Entry.sensitive(id, name, newId));
        try {
            if (old != null && access.referenceCount(old.vaultId()) == 1 && vault.contains(old.vaultId())) {
                vault.save(old.vaultId(), entered);
            } else {
                SequenceVaultUpdates.publish(vault, newId, entered, () -> access.save(owner, baseline, updated), access::references);
            }
        } catch (IOException failure) {
            VaultAccessDialog.showProblem(owner, "Save Input Sequence", VaultAccessDialog.displayFailure(failure));
        }
    }

    private static void remove(Component owner, Access access, SensitiveTextVault vault, Entry entry) {
        var baseline = access.entries();
        if (entry == null || !baseline.contains(entry)) return;
        Object[] options = {"Remove", "Cancel"};
        if (ResizableOptionPane.showOptionDialog(owner, "Remove the selected input sequence?", "Remove Input Sequence",
                JOptionPane.DEFAULT_OPTION, JOptionPane.WARNING_MESSAGE, null, options, options[1]) != 0) return;
        access.save(owner, baseline, replace(baseline, entry, null));
    }

    private static List<Entry> replace(List<Entry> baseline, Entry old, Entry next) {
        var result = new ArrayList<>(baseline);
        if (old == null) result.add(next);
        else if (next == null) result.remove(old);
        else result.set(result.indexOf(old), next);
        return List.copyOf(result);
    }

    private static void addField(JPanel panel, JLabel label, JComponent field) {
        if (label.getLabelFor() == null) label.setLabelFor(field);
        panel.add(label, "top");
        panel.add(field, "growx, wrap");
    }

    private static void problem(Component owner, String reason, String recovery) {
        String message = OperationDiagnostics.report(LoggerFactory.getLogger(InputSequenceCatalogEditor.class),
                "Manage input sequences", reason, recovery);
        ResizableOptionPane.showMessageDialog(owner, message, "Input Sequences", JOptionPane.WARNING_MESSAGE);
    }
}
