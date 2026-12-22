package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.HelpSurfaces;
import cz.auderis.audatty.app.gui.dialog.SensitiveTextDialog;

import cz.auderis.audatty.app.gui.editor.SnippetEditor;

import cz.auderis.audatty.app.diagnostics.OperationDiagnostics;

import java.awt.Font;

import cz.auderis.audatty.app.config.ConfigurationEditorPanel;
import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import cz.auderis.audatty.settings.ScopedInputSequences;
import cz.auderis.audatty.settings.ScopedInputSequences.Entry;
import net.miginfocom.swing.MigLayout;
import org.slf4j.LoggerFactory;

import javax.swing.*;
import java.awt.Component;
import java.awt.event.HierarchyEvent;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** Edits the entries owned by a single configuration scope. */
public final class InputSequenceCatalogEditor extends JPanel implements ConfigurationEditorPanel.SequenceEditor {
    private static final long serialVersionUID = 1L;

    @Override
    public JComponent view() { return this; }

    interface Access {
        List<Entry> entries();
        boolean canSave(Component owner, List<Entry> baseline);
        boolean save(Component owner, List<Entry> baseline, List<Entry> candidate);
        boolean references(String vaultId);
        long referenceCount(String vaultId);
    }

    private enum Mode { VIEW, NEW, EDIT, VALUE }

    private final transient Access access;
    private final transient SensitiveTextVault vault;
    private final DefaultListModel<Entry> entries = new DefaultListModel<>();
    private final JList<Entry> list = new JList<>(entries);
    private final JTextField name = new JTextField(20);
    private final JComboBox<String> kind = new JComboBox<>(new String[]{"Normal", "Sensitive"});
    private final SnippetEditor body = new SnippetEditor("Sequence text", 6, 24, true);

    void setFixedWidthFont(Font font) {
        body.setFixedWidthFont(font);
    }
    private final JPasswordField value = new JPasswordField(20);
    private final JLabel bodyLabel = new JLabel("Text");
    private final JLabel valueLabel = new JLabel("Sensitive text");
    private final JLabel valueStatus = new JLabel(" ");
    private final JPanel form = new JPanel(new MigLayout("insets 0, fill, hidemode 3", "[][0,grow,fill]", "[][][0,grow][]"));
    private final JButton edit = new JButton("Edit");
    private final JButton setValue = new JButton("Set Value");
    private final JButton remove = new JButton("Remove…");
    private final JButton add = new JButton("New");
    private final JButton lock = new JButton("Lock Vault");
    private final JButton save = new JButton("Save Entry");
    private final JButton cancel = new JButton("Cancel Edit");
    private transient List<Entry> baseline = List.of();
    private transient Entry previous;
    private Mode mode = Mode.VIEW;
    private boolean saving;

    InputSequenceCatalogEditor(String scope, Access access, SensitiveTextVault vault) {
        super(new MigLayout("insets 0, fill, hidemode 3, gap 12 8", "[110:155:210, grow 25,fill][0,grow 75,fill]",
                "[][0,grow,fill][]"));
        this.access = access;
        this.vault = vault;
        getAccessibleContext().setAccessibleName("Input sequence catalog");
        list.getAccessibleContext().setAccessibleName("Saved input sequences");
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
        var title = new JLabel(scope);
        title.putClientProperty("html.disable", true);
        add(title, "span, wrap");
        add(new JScrollPane(list), "grow");
        form.setOpaque(false);
        add(form, "grow, wrap");
        addField(form, new JLabel("Name"), name, "growx, wrap");
        addField(form, new JLabel("Type"), kind, "growx, wrap");
        bodyLabel.setLabelFor(body.textArea());
        addField(form, bodyLabel, body, "grow, wrap");
        addField(form, valueLabel, value, "growx, top, wrap");
        form.add(valueStatus, "skip, top, wrap");
        var actions = new JPanel(new MigLayout("insets 0, fillx, hidemode 3, wrap 3", "[][][grow, left]"));
        for (var button : List.of(add, edit, setValue, remove, lock, save, cancel)) actions.add(button);
        actions.setOpaque(false);
        add(actions, "span, growx");

        list.addListSelectionListener(event -> { if (mode == Mode.VIEW && !event.getValueIsAdjusting()) showSelected(); });
        kind.addActionListener(event -> refreshForm());
        add.addActionListener(event -> begin(Mode.NEW, null));
        edit.addActionListener(event -> begin(Mode.EDIT, list.getSelectedValue()));
        setValue.addActionListener(event -> begin(Mode.VALUE, list.getSelectedValue()));
        remove.addActionListener(event -> {
            remove(this, access, list.getSelectedValue());
            reload(selectedId());
        });
        lock.addActionListener(event -> { vault.lock(); refreshForm(); });
        save.addActionListener(event -> saveEntry());
        cancel.addActionListener(event -> discardDraft());
        addHierarchyListener(event -> {
            if ((event.getChangeFlags() & HierarchyEvent.SHOWING_CHANGED) != 0 && isShowing() && mode == Mode.VIEW) {
                reload(selectedId());
            }
        });
        reload(null);
    }

    private String selectedId() {
        var entry = list.getSelectedValue();
        return entry == null ? null : entry.id();
    }

    private void reload(String selectedId) {
        var current = access.entries();
        entries.clear();
        entries.addAll(current);
        for (int index = 0; index < entries.size(); index++) {
            if (entries.get(index).id().equals(selectedId)) {
                list.setSelectedIndex(index);
                break;
            }
        }
        if (list.isSelectionEmpty() && !entries.isEmpty()) list.setSelectedIndex(0);
        showSelected();
    }

    private void showSelected() {
        fillFields(list.getSelectedValue());
    }

    private void fillFields(Entry entry) {
        name.setText(entry == null ? "" : entry.name());
        body.load(entry == null ? "" : entry.text());
        value.setText("");
        kind.setSelectedIndex(entry != null && entry.sensitive() ? 1 : 0);
        refreshForm();
    }

    private void begin(Mode next, Entry entry) {
        baseline = access.entries();
        if (entry != null && !baseline.contains(entry)) {
            reload(entry.id());
            return;
        }
        mode = next;
        previous = entry;
        fillFields(entry);
        (mode == Mode.VALUE ? value : name).requestFocusInWindow();
    }

    private void refreshForm() {
        var selected = list.getSelectedValue();
        boolean viewing = mode == Mode.VIEW;
        boolean normal = kind.getSelectedIndex() == 0;
        boolean editable = !viewing && !saving;
        list.setEnabled(viewing);
        name.setEditable(editable && mode != Mode.VALUE);
        kind.setEnabled(editable && mode == Mode.NEW);
        body.setEditable(editable && normal);
        body.setVisible(normal);
        bodyLabel.setVisible(normal);
        value.setVisible(!normal && (mode == Mode.NEW || mode == Mode.VALUE));
        valueLabel.setVisible(value.isVisible());
        value.setEditable(editable);
        valueStatus.setVisible(!normal && !value.isVisible());
        if (!normal && !value.isVisible()) {
            if (!vault.exists()) valueStatus.setText("No saved value.");
            else if (!vault.isUnlocked()) valueStatus.setText("Vault locked.");
            else valueStatus.setText(selected != null && vault.contains(selected.vaultId())
                    ? "Value stored in the vault." : "No saved value.");
        }
        add.setVisible(viewing);
        edit.setVisible(viewing);
        edit.setEnabled(selected != null);
        remove.setVisible(viewing);
        remove.setEnabled(selected != null);
        setValue.setVisible(viewing);
        setValue.setEnabled(selected != null && selected.sensitive());
        lock.setVisible(viewing);
        lock.setEnabled(vault.isUnlocked());
        save.setVisible(!viewing);
        save.setEnabled(editable);
        cancel.setVisible(!viewing);
        cancel.setEnabled(editable);
    }

    public boolean hasDraft() {
        return switch (mode) {
            case VIEW -> false;
            case NEW -> !name.getText().isBlank() || !body.text().isEmpty() || value.getDocument().getLength() > 0;
            case EDIT -> !name.getText().strip().equals(previous.name())
                    || !previous.sensitive() && !body.text().equals(previous.text());
            case VALUE -> value.getDocument().getLength() > 0;
        };
    }

    public void discardDraft() {
        if (mode == Mode.VIEW) return;
        mode = Mode.VIEW;
        previous = null;
        baseline = List.of();
        reload(selectedId());
    }

    public boolean canLeave() {
        if (saving) return false;
        if (!hasDraft()) {
            discardDraft();
            return true;
        }
        Object[] options = {"Save Entry", "Discard", "Keep Editing"};
        int choice = ResizableOptionPane.showOptionDialog(this, "Save the input sequence before leaving?",
                "Unsaved Input Sequence", JOptionPane.DEFAULT_OPTION, JOptionPane.WARNING_MESSAGE, null, options, options[2]);
        if (choice == 0) return saveEntry();
        if (choice != 1) return false;
        discardDraft();
        return true;
    }

    private boolean saveEntry() {
        if (mode == Mode.VIEW || saving) return false;
        String label = name.getText().strip();
        String key = ScopedInputSequences.nameKey(label);
        if (key.isEmpty() || baseline.stream().anyMatch(entry -> !Objects.equals(previous, entry)
                && key.equals(ScopedInputSequences.nameKey(entry.name())))) {
            problem(this, "INPUT_SEQUENCE_NAME", "Enter a distinct name for this scope.");
            name.requestFocusInWindow();
            return false;
        }
        String id = previous == null ? UUID.randomUUID().toString() : previous.id();
        saving = true;
        refreshForm();
        try {
            boolean saved = switch (kind.getSelectedIndex()) {
                case 0 -> access.save(this, baseline, replace(baseline, previous, Entry.normal(id, label, body.text())));
                default -> mode == Mode.EDIT
                        ? access.save(this, baseline, replace(baseline, previous, Entry.sensitive(id, label, previous.vaultId())))
                        : saveSensitiveValue(id, label);
            };
            if (!saved) return false;
            mode = Mode.VIEW;
            previous = null;
            baseline = List.of();
            reload(id);
            return true;
        } finally {
            saving = false;
            refreshForm();
        }
    }

    private boolean saveSensitiveValue(String id, String label) {
        char[] entered = value.getPassword();
        try {
            if (entered.length == 0 || entered.length > 2048) {
                problem(this, "INVALID_SEQUENCE_VALUE", "Enter 1 to 2,048 characters.");
                return false;
            }
            return access.canSave(this, baseline) && VaultAccessDialog.unlock(this, vault)
                    && storeValue(this, access, vault, baseline, previous, id, label, entered);
        } finally {
            Arrays.fill(entered, '\0');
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

    private static boolean storeValue(Component owner, Access access, SensitiveTextVault vault, List<Entry> baseline,
                                   Entry old, String id, String name, char[] entered) {
        if (!access.canSave(owner, baseline)) return false;
        String newId = UUID.randomUUID().toString();
        var updated = replace(baseline, old, Entry.sensitive(id, name, newId));
        try {
            if (old != null && access.referenceCount(old.vaultId()) == 1 && vault.contains(old.vaultId())) {
                vault.save(old.vaultId(), entered);
                return true;
            }
            return SequenceVaultUpdates.publish(vault, newId, entered, () -> access.save(owner, baseline, updated), access::references);
        } catch (IOException failure) {
            VaultAccessDialog.showProblem(owner, "Save Input Sequence", VaultAccessDialog.displayFailure(failure));
            return false;
        }
    }

    private static void remove(Component owner, Access access, Entry entry) {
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

    private static void addField(JPanel panel, JLabel label, JComponent field, String constraints) {
        if (label.getLabelFor() == null) label.setLabelFor(field);
        panel.add(label, "top");
        panel.add(field, constraints);
    }

    private static void problem(Component owner, String reason, String recovery) {
        String message = OperationDiagnostics.report(LoggerFactory.getLogger(InputSequenceCatalogEditor.class),
                "Manage input sequences", reason, recovery);
        ResizableOptionPane.showMessageDialog(owner, HelpSurfaces.problem(owner, message, reason), "Input Sequences", JOptionPane.WARNING_MESSAGE);
    }
}
