package cz.auderis.audatty.app.gui.config;

import cz.auderis.audatty.settings.PortForwardingKind;
import cz.auderis.audatty.settings.PortForwardingRule;
import net.miginfocom.swing.MigLayout;

import javax.swing.JButton;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.ListSelectionModel;
import javax.swing.UIManager;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import java.awt.Dimension;
import java.util.ArrayList;
import java.util.List;

/** Owns the forwarding rules in the current profile draft. */
final class ForwardingRulesEditor extends JPanel {
    private final RulesModel model = new RulesModel();
    private final JTable table = new JTable(model);

    ForwardingRulesEditor(List<PortForwardingRule> rules) {
        super(new MigLayout("insets 0, fillx", "[grow,fill]"));
        setOpaque(false);
        setRules(rules);

        var help = new JTextArea("Enabled rules start when you open an SSH session.", 2, 0);
        help.setFont(UIManager.getFont("Label.font"));
        help.setEditable(false);
        help.setOpaque(false);
        help.setLineWrap(true);
        help.setWrapStyleWord(true);
        add(help, "wmin 0, wrap");

        table.getAccessibleContext().setAccessibleName("Forwarding rules");
        var textRenderer = new DefaultTableCellRenderer();
        textRenderer.putClientProperty("html.disable", true);
        table.setDefaultRenderer(String.class, textRenderer);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setFillsViewportHeight(true);
        table.setPreferredScrollableViewportSize(new Dimension(0, table.getRowHeight() * 4));
        table.getColumnModel().getColumn(2).setPreferredWidth(52);
        var scroll = new JScrollPane(table);
        add(scroll, "wmin 0, growx, wrap 7");

        var addRule = new JButton("Add Rule…");
        var editRule = new JButton("Edit Rule…");
        var removeRule = new JButton("Remove Rule");
        editRule.setEnabled(false);
        removeRule.setEnabled(false);
        table.getSelectionModel().addListSelectionListener(event -> {
            boolean selected = table.getSelectedRow() >= 0;
            editRule.setEnabled(selected);
            removeRule.setEnabled(selected);
        });
        addRule.addActionListener(event -> ForwardingRuleDialog.edit(this, null).ifPresent(rule -> {
            int row = model.rules.size();
            model.rules.add(rule);
            model.fireTableRowsInserted(row, row);
            table.setRowSelectionInterval(row, row);
        }));
        editRule.addActionListener(event -> {
            int row = table.getSelectedRow();
            ForwardingRuleDialog.edit(this, model.rules.get(row)).ifPresent(rule -> {
                model.rules.set(row, rule);
                model.fireTableRowsUpdated(row, row);
            });
        });
        removeRule.addActionListener(event -> {
            int row = table.getSelectedRow();
            model.rules.remove(row);
            model.fireTableRowsDeleted(row, row);
        });
        add(addRule, "split 3, left");
        add(editRule, "left");
        add(removeRule, "left, wrap");
    }

    List<PortForwardingRule> rules() {
        return List.copyOf(model.rules);
    }

    void setRules(List<PortForwardingRule> rules) {
        model.rules.clear();
        model.rules.addAll(rules);
        model.fireTableDataChanged();
    }

    void addChangeListener(Runnable listener) {
        model.addTableModelListener(event -> listener.run());
    }

    private static final class RulesModel extends AbstractTableModel {
        private static final List<String> COLUMNS = List.of("Name", "Type", "On", "Listen at", "Destination");
        private final List<PortForwardingRule> rules = new ArrayList<>();

        @Override public int getRowCount() { return rules.size(); }
        @Override public int getColumnCount() { return COLUMNS.size(); }
        @Override public String getColumnName(int column) { return COLUMNS.get(column); }
        @Override public Class<?> getColumnClass(int column) { return column == 2 ? Boolean.class : String.class; }

        @Override
        public Object getValueAt(int row, int column) {
            var rule = rules.get(row);
            return switch (column) {
                case 0 -> rule.name();
                case 1 -> ForwardingRuleDialog.typeLabel(rule.kind());
                case 2 -> rule.enabled();
                case 3 -> endpoint(rule.bindHost(), rule.bindPort());
                case 4 -> rule.kind() == PortForwardingKind.DYNAMIC
                        ? "SOCKS client" : endpoint(rule.targetHost(), rule.targetPort());
                default -> throw new IndexOutOfBoundsException(column);
            };
        }

        private static String endpoint(String host, int port) {
            return (host.contains(":") && !host.startsWith("[") ? "[" + host + "]" : host) + ":" + port;
        }
    }
}
