package cz.auderis.audatty.app.gui.config;

import cz.auderis.audatty.app.gui.HelpSurfaces;
import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import cz.auderis.audatty.settings.ScopedSnippetVariables;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.event.HierarchyEvent;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.DefaultTableCellRenderer;

/** Saved snippet variables and their winning scopes in the configuration editor. */
public final class SnippetVariablesPanel extends JPanel {
    private static final long serialVersionUID = 1L;

    public record Row(String key, String value, String source) {}

    public interface Editor {
        Map<String, String> values();
        boolean save(Component owner, Map<String, String> baseline, Map<String, String> updated);
        void invalid(Component owner, String recovery);
    }

    public SnippetVariablesPanel(Editor editor, Supplier<List<Row>> rows, String heading) {
        this(editor, rows, heading, () -> "", () -> {});
    }

    /**
     * @param note a remark about the listed values, read with them; empty for none
     * @param shown runs each time the panel comes on screen
     */
    public SnippetVariablesPanel(Editor editor, Supplier<List<Row>> rows, String heading, Supplier<String> note,
                                 Runnable shown) {
        super(new BorderLayout(0, 8));
        var model = new DefaultTableModel(new String[]{"Variable", "Value", "Source"}, 0) {
            @Override public boolean isCellEditable(int row, int column) { return false; }
        };
        var table = plainTable(model);
        table.setFillsViewportHeight(true);
        add(new JScrollPane(table), BorderLayout.CENTER);
        var header = new JPanel(new BorderLayout(8, 0));
        header.setOpaque(false);
        header.add(new JLabel(heading), BorderLayout.CENTER);
        var remark = new JTextArea();
        remark.setEditable(false);
        remark.setFocusable(false);
        remark.setOpaque(false);
        remark.setLineWrap(true);
        remark.setWrapStyleWord(true);
        remark.setFont(header.getFont());
        header.add(remark, BorderLayout.SOUTH);
        var refresh = (Runnable) () -> {
            model.setRowCount(0);
            for (var row : rows.get()) model.addRow(new Object[]{row.key(), row.value(), row.source()});
            remark.setText(note.get());
            remark.setVisible(!remark.getText().isEmpty());
        };
        if (editor != null) {
            var edit = new JButton("Edit Local Variables…");
            edit.addActionListener(event -> {
                edit(this, editor);
                refresh.run();
            });
            header.add(edit, BorderLayout.EAST);
        }
        add(header, BorderLayout.NORTH);
        addHierarchyListener(event -> {
            if ((event.getChangeFlags() & HierarchyEvent.SHOWING_CHANGED) != 0 && isShowing()) {
                refresh.run();
                shown.run();
            }
        });
        refresh.run();
    }

    private static void edit(Component owner, Editor editor) {
        var baseline = editor.values();
        var model = new DefaultTableModel(new String[]{"Variable", "Value"}, 0);
        baseline.entrySet().stream().sorted(Map.Entry.comparingByKey())
                .forEach(entry -> model.addRow(new Object[]{entry.getKey(), entry.getValue()}));
        var table = plainTable(model);
        table.putClientProperty("terminateEditOnFocusLost", true);
        var add = new JButton("Add");
        var remove = new JButton("Remove");
        add.addActionListener(event -> {
            if (table.isEditing() && !table.getCellEditor().stopCellEditing()) return;
            model.addRow(new Object[]{"", ""});
            int index = model.getRowCount() - 1;
            table.changeSelection(index, 0, false, false);
            if (table.editCellAt(index, 0)) table.getEditorComponent().requestFocusInWindow();
        });
        remove.addActionListener(event -> {
            if (table.isEditing()) table.getCellEditor().cancelCellEditing();
            int[] selected = table.getSelectedRows();
            for (int i = selected.length - 1; i >= 0; i--) model.removeRow(selected[i]);
        });
        var actions = new JPanel();
        actions.add(add);
        actions.add(remove);
        var form = new JPanel(new BorderLayout(0, 8));
        form.add(new JLabel("Plain-text values for server snippets"), BorderLayout.NORTH);
        form.add(new JScrollPane(table), BorderLayout.CENTER);
        form.add(actions, BorderLayout.SOUTH);
        form.setPreferredSize(new Dimension(540, 300));
        String[] options = {"Save", "Cancel"};
        while (ResizableOptionPane.showOptionDialog(owner, HelpSurfaces.withHelp(form, "settings.variables"), "Snippet Variables", JOptionPane.DEFAULT_OPTION,
                JOptionPane.PLAIN_MESSAGE, null, options, options[0]) == 0) {
            if (table.isEditing() && !table.getCellEditor().stopCellEditing()) continue;
            Map<String, String> updated;
            try {
                updated = read(model);
            } catch (IllegalArgumentException invalid) {
                editor.invalid(owner, invalid.getMessage());
                continue;
            }
            if (updated.equals(baseline) || editor.save(owner, baseline, updated)) return;
        }
    }

    private static Map<String, String> read(DefaultTableModel model) {
        var values = new LinkedHashMap<String, String>();
        for (int row = 0; row < model.getRowCount(); row++) {
            var key = (String) model.getValueAt(row, 0);
            var value = (String) model.getValueAt(row, 1);
            if (values.putIfAbsent(key, value) != null) {
                throw new IllegalArgumentException("Use each variable name once in this scope.");
            }
        }
        return ScopedSnippetVariables.validate(values);
    }

    private static JTable plainTable(DefaultTableModel model) {
        var table = new JTable(model);
        var renderer = new DefaultTableCellRenderer();
        renderer.putClientProperty("html.disable", true);
        table.setDefaultRenderer(Object.class, renderer);
        return table;
    }
}
