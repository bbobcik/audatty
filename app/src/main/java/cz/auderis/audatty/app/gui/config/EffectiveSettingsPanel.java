package cz.auderis.audatty.app.gui.config;

import cz.auderis.audatty.settings.EffectiveConnectionExplanation;
import cz.auderis.audatty.settings.EffectiveConnectionExplanation.Entry;
import cz.auderis.audatty.settings.EffectiveConnectionExplanation.Ownership;
import cz.auderis.audatty.settings.EffectiveConnectionExplanation.SourceState;

import javax.swing.BorderFactory;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JViewport;
import javax.swing.UIManager;
import javax.swing.event.AncestorEvent;
import javax.swing.event.AncestorListener;
import javax.swing.table.AbstractTableModel;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.event.MouseEvent;
import java.util.List;
import java.util.function.Supplier;

/** Read-only table in the standard saved-server configuration panel. */
public final class EffectiveSettingsPanel extends JPanel {
    private static final long serialVersionUID = 1L;

    private final transient Supplier<EffectiveConnectionExplanation> source;
    private final JTextArea identity = new JTextArea();
    private final JTextArea ignored = new JTextArea();
    private final Entries rows = new Entries();
    private final JScrollPane tablePane;
    private final JScrollPane ignoredPane;

    public EffectiveSettingsPanel(Supplier<EffectiveConnectionExplanation> source) {
        super(new BorderLayout(0, 8));
        this.source = source;
        setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        var table = new SettingsTable(rows);
        table.setToolTipText("");
        table.getAccessibleContext().setAccessibleName("Effective settings");
        table.setFillsViewportHeight(true);
        table.getTableHeader().setReorderingAllowed(false);
        table.setRowHeight(Math.max(table.getRowHeight(), table.getFontMetrics(table.getFont()).getHeight() + 4));
        table.getColumnModel().getColumn(0).setPreferredWidth(138);
        table.getColumnModel().getColumn(1).setPreferredWidth(155);
        table.getColumnModel().getColumn(2).setPreferredWidth(174);
        tablePane = new JScrollPane(table);
        tablePane.setPreferredSize(new Dimension(390, 240));

        configure(identity, "Profile and source");
        configure(ignored, "Unsupported OpenSSH directives");
        add(identity, BorderLayout.NORTH);
        add(tablePane, BorderLayout.CENTER);
        ignoredPane = new JScrollPane(ignored);
        ignoredPane.setPreferredSize(new Dimension(360, 75));
        add(ignoredPane, BorderLayout.SOUTH);
        refresh();
        addAncestorListener(new AncestorListener() {
            @Override public void ancestorAdded(AncestorEvent event) {
                refresh();
            }
            @Override public void ancestorRemoved(AncestorEvent event) { }
            @Override public void ancestorMoved(AncestorEvent event) { }
        });
    }

    void refresh() {
        var explanation = source.get();
        var key = explanation.profile();
        String detail = switch (explanation.sourceState()) {
            case IMPORTED_SNAPSHOT -> "OpenSSH config read at startup";
            case SOURCE_CURRENT -> "File inventory · Current";
            case SOURCE_STALE -> "File inventory · Stale. Refresh the source before opening a connection.";
            case AMBIGUOUS -> "Multiple profiles have this ID in the same source.";
            case UNAVAILABLE -> "This profile is no longer available.";
            case LOCAL -> "";
        };
        identity.setText(explanation.profileName() + "\n" + key.sourceId() + " / " + key.profileId()
                + (detail.isEmpty() ? "" : "\n" + detail));
        identity.setRows(detail.isEmpty() ? 2 : 3);
        rows.replace(explanation.entries());
        tablePane.setVisible(explanation.sourceState() != SourceState.UNAVAILABLE && explanation.sourceState() != SourceState.AMBIGUOUS);
        List<String> names = explanation.unsupportedDirectives().stream()
                .map(directive -> directive.name() + switch (directive.reason()) {
                    case UNSUPPORTED -> " (unsupported)";
                    case INVALID -> " (invalid)";
                    case OUT_OF_SCOPE -> " (outside imported host)";
                    case CONDITIONAL_SCOPE_UNSUPPORTED -> " (conditional scope unsupported)";
                })
                .toList();
        ignored.setText(names.isEmpty() ? "" : "OpenSSH directive limitations\n" + String.join(", ", names));
        ignoredPane.setVisible(!names.isEmpty());
        identity.setCaretPosition(0);
        ignored.setCaretPosition(0);
    }

    private static String escapeTooltip(String text) {
        return "<html>" + text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;") + "</html>";
    }

    private static final class SettingsTable extends JTable {
        private static final long serialVersionUID = 1L;

        SettingsTable(Entries model) {
            super(model);
        }

        @Override
        public boolean getScrollableTracksViewportWidth() {
            return getParent() instanceof JViewport viewport
                    && viewport.getExtentSize().width >= getPreferredSize().width;
        }

        @Override
        public String getToolTipText(MouseEvent event) {
            int row = rowAtPoint(event.getPoint());
            int column = columnAtPoint(event.getPoint());
            return row >= 0 && column >= 0 ? escapeTooltip(getValueAt(row, column).toString()) : null;
        }
    }

    private static void configure(JTextArea text, String accessibleName) {
        text.setFont(UIManager.getFont("Label.font"));
        text.setEditable(false);
        text.setLineWrap(true);
        text.setWrapStyleWord(true);
        text.setOpaque(false);
        text.getAccessibleContext().setAccessibleName(accessibleName);
    }

    private static final class Entries extends AbstractTableModel {
        private static final long serialVersionUID = 1L;
        private static final List<String> COLUMNS = List.of("Setting", "Effective value", "Source");
        private transient List<Entry> entries = List.of();

        void replace(List<Entry> entries) {
            this.entries = entries;
            fireTableDataChanged();
        }

        @Override public int getRowCount() { return entries.size(); }
        @Override public int getColumnCount() { return COLUMNS.size(); }
        @Override public String getColumnName(int column) { return COLUMNS.get(column); }

        @Override public String getValueAt(int row, int column) {
            Entry entry = entries.get(row);
            return switch (column) {
                case 0 -> entry.label();
                case 1 -> entry.usesDefaultKeepalive()
                        ? SshProfilePanel.defaultIntervalLabel() : entry.value();
                case 2 -> entry.origin().label()
                        + (entry.origin().ownership() == Ownership.EXTERNAL_READ_ONLY ? " (read-only)" : "");
                default -> throw new IndexOutOfBoundsException(column);
            };
        }
    }
}
