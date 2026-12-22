package cz.auderis.audatty.app.gui.config;

import cz.auderis.audatty.app.gui.HelpSurfaces;
import cz.auderis.audatty.app.gui.WorkspaceIcon;
import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import cz.auderis.audatty.app.gui.shell.DisplayObservation;
import cz.auderis.audatty.app.gui.shell.WindowsDisplayInventory;
import cz.auderis.audatty.settings.DisplayAppearanceProfile;
import cz.auderis.audatty.settings.DisplayAppearanceProfile.DisplayId;
import cz.auderis.audatty.settings.DisplayAppearanceProfile.Scope;
import cz.auderis.audatty.settings.DisplayAppearanceResolver;
import cz.auderis.audatty.settings.DisplayAppearanceSnapshot;
import cz.auderis.audatty.settings.InheritableTerminalPreferences;
import cz.auderis.audatty.settings.TerminalPreferences;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.WindowConstants;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dialog;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Window;
import java.util.List;
import java.util.ArrayList;
import java.util.Optional;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/** Lists saved profiles and edits a snapshot for the display of the supplied reference pane. */
public final class DisplayAppearanceDialog {
    @FunctionalInterface
    public interface ReferenceDisplay {
        Registration watch(Consumer<Optional<DisplayObservation>> changed);
    }

    @FunctionalInterface
    public interface Registration extends AutoCloseable {
        @Override void close();
    }

    public record Context(ReferenceDisplay reference, boolean applicationScope,
                          BiFunction<DisplayId, List<DisplayAppearanceProfile>, DisplayAppearanceResolver.Result> seed) {}

    private final Context context;
    private final DisplayAppearanceDraft draft;
    private final JDialog dialog;
    private final JLabel displayInfo = plainLabel();
    private final JLabel status = plainLabel();
    private final JButton save = new JButton("Save current");
    private final JButton remove = new JButton("Remove");
    private final JCheckBox rememberPosition = new JCheckBox("Remember position");
    private final JLabel positionDisplay = plainLabel();
    private final JPanel contents = new JPanel(new BorderLayout(0, 8));
    private final JPanel editor = new JPanel(new BorderLayout(0, 8));
    private final JTable table;
    private final TableRows rows;
    private Optional<DisplayObservation> currentDisplay = Optional.empty();
    private DisplayId editingDisplay;
    private DisplayAppearanceSnapshot loaded;
    private TerminalVisualConfigurationTab.VisualControls controls;
    private JTextField padding;

    static void show(Window owner, DisplayAppearanceDraft draft, Context context) {
        var view = new DisplayAppearanceDialog(owner, draft, context);
        var registration = context.reference().watch(view::observe);
        try {
            view.dialog.setVisible(true);
        } finally {
            registration.close();
            view.dialog.dispose();
        }
    }

    private DisplayAppearanceDialog(Window owner, DisplayAppearanceDraft draft, Context context) {
        this.context = context;
        this.draft = draft;
        dialog = new JDialog(owner, "Display Appearance", Dialog.ModalityType.APPLICATION_MODAL);
        rows = new TableRows(draft);
        table = new JTable(rows);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        configureMarker(table);
        table.getSelectionModel().addListSelectionListener(event -> updateSelectionActions());
        var list = new JScrollPane(table);
        list.setPreferredSize(new Dimension(620, 110));
        var header = new JPanel(new BorderLayout(0, 6));
        header.add(displayInfo, BorderLayout.NORTH);
        header.add(list, BorderLayout.CENTER);
        header.add(context.applicationScope() ? positionOptions() : status, BorderLayout.SOUTH);
        contents.setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));
        contents.add(header, BorderLayout.NORTH);
        contents.add(new JScrollPane(editor), BorderLayout.CENTER);
        contents.add(actions(), BorderLayout.SOUTH);
        dialog.setContentPane(contents);
        HelpSurfaces.attach(dialog, "settings.display");
        dialog.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        dialog.setPreferredSize(new Dimension(680, 580));
        dialog.pack();
        dialog.setLocationRelativeTo(owner);
    }

    private JPanel positionOptions() {
        var target = new JPanel(new FlowLayout(FlowLayout.LEADING, 6, 0));
        target.add(rememberPosition);
        target.add(positionDisplay);
        rememberPosition.setEnabled(false);
        rememberPosition.addActionListener(event -> updatePositionPreference());
        var panel = new JPanel(new BorderLayout(0, 4));
        panel.add(status, BorderLayout.NORTH);
        panel.add(target, BorderLayout.SOUTH);
        return panel;
    }

    private void updatePositionPreference() {
        var target = positionTarget();
        if (target == null) return;
        draft.rememberPosition(target.display(), target.label(), rememberPosition.isSelected());
        refreshRows();
    }

    private void updateSelectionActions() {
        var selected = selectedRow();
        remove.setEnabled(selected != null && selected.appearance() != null);
        if (!context.applicationScope()) return;
        var target = positionTarget();
        rememberPosition.setEnabled(target != null);
        rememberPosition.setSelected(target != null && draft.remembersPosition(target.display()));
        positionDisplay.setText(target == null ? "" : "for " + target.label());
    }

    private Row positionTarget() {
        var selected = selectedRow();
        if (selected != null) return selected;
        var id = currentId();
        return id == null ? null : new Row(id, currentDisplay.orElseThrow().label(), null);
    }

    private Row selectedRow() {
        int index = table.getSelectedRow();
        return index < 0 ? null : rows.row(table.convertRowIndexToModel(index));
    }

    private void refreshRows() {
        var selected = selectedRow();
        rows.changed();
        if (selected != null) {
            int index = rows.indexOf(selected.display());
            if (index >= 0) table.setRowSelectionInterval(index, index);
        }
        updateSelectionActions();
    }

    private JPanel actions() {
        var close = new JButton("Close");
        close.addActionListener(event -> dialog.dispose());
        save.addActionListener(event -> saveCurrent());
        remove.addActionListener(event -> removeSelected());
        save.setEnabled(false);
        remove.setEnabled(false);
        var buttons = new JPanel(new FlowLayout(FlowLayout.TRAILING, 6, 0));
        buttons.add(save);
        buttons.add(remove);
        buttons.add(close);
        return buttons;
    }

    private void observe(Optional<DisplayObservation> display) {
        currentDisplay = display;
        var id = currentId();
        rows.markCurrent(id);
        displayInfo.setText(display.map(DisplayAppearanceDialog::describe).orElse("Reference display is unavailable."));
        if (id != null && !id.equals(editingDisplay) && !hasEdits()) loadEditor(id);
        updateActions();
    }

    private void loadEditor(DisplayId id) {
        var effective = context.seed().apply(id, draft.profiles()).preferences();
        loaded = DisplayAppearanceSnapshot.capture(effective, context.applicationScope());
        editingDisplay = id;
        var local = loaded.visual().applyTo(InheritableTerminalPreferences.empty());
        controls = TerminalVisualConfigurationTab.visualControls(dialog, "", () -> local, effective, true);
        editor.removeAll();
        editor.add(controls.panel(), BorderLayout.CENTER);
        if (context.applicationScope()) editor.add(paddingField(effective), BorderLayout.SOUTH);
        editor.revalidate();
        editor.repaint();
    }

    private JPanel paddingField(TerminalPreferences effective) {
        padding = new JTextField(Integer.toString(effective.padding()), 4);
        var label = new JLabel("Terminal padding (px)");
        label.setLabelFor(padding);
        var row = new JPanel(new FlowLayout(FlowLayout.LEADING));
        row.add(label);
        row.add(padding);
        return row;
    }

    private boolean hasEdits() {
        if (loaded == null) return false;
        try {
            return !loaded.equals(candidate());
        } catch (IllegalArgumentException invalid) {
            return true;
        }
    }

    private DisplayAppearanceSnapshot candidate() {
        Integer pixels = null;
        if (context.applicationScope()) {
            try {
                pixels = Integer.valueOf(padding.getText().strip());
            } catch (NumberFormatException invalid) {
                throw new IllegalArgumentException("Terminal padding must be a whole number from 0 to 32.");
            }
        }
        return new DisplayAppearanceSnapshot(controls.read().get(), pixels);
    }

    private void saveCurrent() {
        try {
            var value = candidate();
            draft.saveCurrent(editingDisplay, currentId(), currentDisplay.orElseThrow().label(), value);
            loaded = value;
            refreshRows();
            updateActions();
        } catch (IllegalArgumentException invalid) {
            ResizableOptionPane.showMessageDialog(dialog, invalid.getMessage(), "Display Appearance", JOptionPane.WARNING_MESSAGE);
        }
    }

    private void removeSelected() {
        var selected = selectedRow();
        if (selected == null || selected.appearance() == null) return;
        var id = selected.display();
        boolean reload = id.equals(editingDisplay) && !hasEdits();
        draft.remove(id);
        refreshRows();
        if (reload && currentId() != null) loadEditor(currentId());
        updateActions();
    }

    private void updateActions() {
        var id = currentId();
        save.setEnabled(id != null && id.equals(editingDisplay));
        updateSelectionActions();
        if (id == null) {
            status.setText(WindowsDisplayInventory.IDENTITY_UNAVAILABLE);
        } else if (!id.equals(editingDisplay)) {
            status.setText("Return to the display where this draft was opened to save it.");
        } else if (draft.profiles().stream().anyMatch(row -> row.display().equals(id))) {
            status.setText("This scope has a profile for the current display.");
        } else {
            var inherited = context.seed().apply(id, draft.profiles()).contributingDisplayScopes();
            status.setText(inherited.isEmpty() ? "The current display uses ordinary Appearance settings."
                    : "The current display inherits appearance from " + inherited.stream().map(DisplayAppearanceDialog::describeScope)
                            .collect(Collectors.joining(", ")) + ".");
        }
    }

    private DisplayId currentId() { return currentDisplay.flatMap(DisplayObservation::identity).orElse(null); }

    private static String describe(DisplayObservation display) {
        String size = display.physicalMillimetres().map(value -> " · " + value.width + " × " + value.height + " mm").orElse("");
        long horizontal = Math.round(display.scaleX() * 100);
        long vertical = Math.round(display.scaleY() * 100);
        String scale = horizontal == vertical ? horizontal + "%" : horizontal + "% × " + vertical + "%";
        return display.label() + " · " + display.pixelWidth() + " × " + display.pixelHeight() + " · " + scale + size;
    }

    private static String describeScope(Scope scope) {
        return switch (scope.kind()) {
            case APPLICATION -> "application settings";
            case GROUP -> "group " + scope.targetId();
            case CONNECTION, IMPORTED -> "connection " + scope.targetId();
        };
    }

    private static JLabel plainLabel() {
        var label = new JLabel();
        label.putClientProperty("html.disable", true);
        return label;
    }

    private static void configureMarker(JTable table) {
        var column = table.getColumnModel().getColumn(0);
        column.setPreferredWidth(130);
        column.setCellRenderer(new DefaultTableCellRenderer() {
            @Override public Component getTableCellRendererComponent(JTable source, Object value, boolean selected,
                                                                      boolean focus, int row, int col) {
                super.getTableCellRendererComponent(source, value, selected, focus, row, col);
                boolean current = "Current display".equals(value);
                setIcon(current ? WorkspaceIcon.READY : null);
                getAccessibleContext().setAccessibleName(current ? "Current display" : "");
                getAccessibleContext().setAccessibleDescription(current ? "Current display" : null);
                return this;
            }
        });
        table.setDefaultRenderer(Object.class, new DefaultTableCellRenderer() {
            {
                putClientProperty("html.disable", true);
            }
        });
    }

    private record Row(DisplayId display, String label, DisplayAppearanceSnapshot appearance) {}

    @SuppressWarnings("serial")
    private static final class TableRows extends AbstractTableModel {
        private static final List<String> COLUMNS = List.of("Status", "Display", "Font", "Size");
        private final transient DisplayAppearanceDraft draft;
        private List<Row> entries;
        private DisplayId current;

        TableRows(DisplayAppearanceDraft draft) { this.draft = draft; entries = entries(); }
        @Override public int getRowCount() { return entries.size(); }
        @Override public int getColumnCount() { return COLUMNS.size(); }
        @Override public String getColumnName(int index) { return COLUMNS.get(index); }
        @Override public Object getValueAt(int row, int column) {
            var profile = row(row);
            return switch (column) {
                case 0 -> profile.display().equals(current) ? "Current display" : "";
                case 1 -> profile.label();
                case 2 -> profile.appearance() == null ? "" : profile.appearance().visual().fontFamily();
                case 3 -> profile.appearance() == null ? "" : profile.appearance().visual().fontSize();
                default -> throw new IndexOutOfBoundsException(column);
            };
        }

        void markCurrent(DisplayId value) {
            if (java.util.Objects.equals(current, value)) return;
            current = value;
            if (getRowCount() > 0) fireTableRowsUpdated(0, getRowCount() - 1);
        }

        Row row(int index) { return entries.get(index); }

        int indexOf(DisplayId id) {
            for (int index = 0; index < entries.size(); index++) {
                if (entries.get(index).display().equals(id)) return index;
            }
            return -1;
        }

        void changed() {
            entries = entries();
            fireTableDataChanged();
        }

        private List<Row> entries() {
            var displays = new java.util.LinkedHashMap<DisplayId, Row>();
            for (var profile : draft.profiles()) {
                displays.put(profile.display(), new Row(profile.display(), profile.label(), profile.appearance()));
            }
            for (var preference : draft.positionPreferences()) {
                displays.putIfAbsent(preference.display(), new Row(preference.display(), preference.label(), null));
            }
            return new ArrayList<>(displays.values());
        }
    }
}
