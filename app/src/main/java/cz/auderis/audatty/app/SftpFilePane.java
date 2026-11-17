package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.WorkspaceIcon;
import cz.auderis.audatty.ssh.SftpFileEntry;
import cz.auderis.audatty.ssh.SftpLocation;
import net.miginfocom.swing.MigLayout;

import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.JToolBar;
import javax.swing.RowFilter;
import javax.swing.UIManager;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.TableRowSorter;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

final class SftpFilePane {
    private final SftpPaneState<SftpLocation, SftpFileEntry> state = new SftpPaneState<>();
    private final Rows model = new Rows();
    private final JTable files = new JTable(model);
    private final JTextField filter = new JTextField(12);
    private JPanel panel;

    SftpFilePane() {
        var sorter = new TableRowSorter<>(model);
        files.setRowSorter(sorter);
        files.setFillsViewportHeight(true);
        files.getColumnModel().getColumn(0).setPreferredWidth(30);
        files.getColumnModel().getColumn(0).setMaxWidth(40);
        files.getColumnModel().getColumn(1).setPreferredWidth(170);
        files.getColumnModel().getColumn(3).setPreferredWidth(130);
        files.setDefaultRenderer(String.class, new CellRenderer());
        files.setDefaultRenderer(Instant.class, new CellRenderer());
        files.setDefaultRenderer(SftpFileEntry.Kind.class, new CellRenderer());
        filter.getAccessibleContext().setAccessibleName("Filter file names");
        filter.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent event) { update(); }
            @Override public void removeUpdate(DocumentEvent event) { update(); }
            @Override public void changedUpdate(DocumentEvent event) { update(); }

            private void update() {
                String term = filter.getText().strip().toLowerCase(Locale.ROOT);
                sorter.setRowFilter(term.isEmpty() ? null : new RowFilter<Rows, Integer>() {
                    @Override public boolean include(Entry<? extends Rows, ? extends Integer> row) {
                        return row.getStringValue(1).toLowerCase(Locale.ROOT).contains(term);
                    }
                });
            }
        });
    }

    JTable files() { return files; }

    long invalidate() {
        long generation = state.invalidate();
        model.set(List.of());
        return generation;
    }

    boolean isCurrent(long generation) { return state.isCurrent(generation); }

    boolean complete(long generation, SftpLocation path, List<SftpFileEntry> entries) {
        if (!state.complete(generation, path, entries)) return false;
        model.set(entries);
        return true;
    }

    Optional<SftpPaneState.Listing<SftpLocation, SftpFileEntry>> current() { return state.current(); }

    List<SftpFileEntry> selection() {
        return Arrays.stream(files.getSelectedRows()).map(files::convertRowIndexToModel)
                .mapToObj(model.rows::get).toList();
    }

    JPanel panel(JComponent identity, String side, JTextField path, JButton refresh, JButton up,
                 JButton open, JComponent shortcut, JLabel status, JComponent... actions) {
        var pane = new JPanel(new MigLayout("insets 8, fill", "[grow,fill][]", "[][][][grow,fill][][][]"));
        panel = pane;
        pane.getAccessibleContext().setAccessibleName(side + " SFTP pane");
        identity.getAccessibleContext().setAccessibleName(side + " endpoint");
        path.getAccessibleContext().setAccessibleName(side + " directory");
        filter.getAccessibleContext().setAccessibleName(side + " filename filter");
        files.getAccessibleContext().setAccessibleName(side + " files");
        pane.add(identity, "span, wmin 0, wrap");
        var toolbar = new JToolBar();
        toolbar.setFloatable(false);
        toolbar.setBorderPainted(false);
        toolbar.getAccessibleContext().setAccessibleName(side + " file toolbar");
        iconButton(up, WorkspaceIcon.UP);
        iconButton(refresh, WorkspaceIcon.RECONNECT);
        iconButton(open, WorkspaceIcon.FILES);
        toolbar.add(up);
        toolbar.add(refresh);
        toolbar.add(open);
        pane.add(path, "wmin 0");
        pane.add(toolbar, "wrap");
        var filterLabel = new JLabel("Filter");
        filterLabel.setLabelFor(filter);
        pane.add(filterLabel, "split 2, span");
        pane.add(filter, "growx, wmin 0, wrap");
        pane.add(new JScrollPane(files), "span, wmin 0, hmin 80, wrap");
        var actionRow = new JPanel(new MigLayout("insets 0", "", "[]"));
        for (JComponent action : actions) actionRow.add(action);
        pane.add(actionRow, "span, wrap");
        pane.add(shortcut, "span, wrap");
        pane.add(status, "span, wmin 0, wrap");
        return pane;
    }

    void setAppearance(SftpPaneAppearance appearance) {
        panel.setBorder(appearance.border());
    }

    private static void iconButton(JButton button, WorkspaceIcon icon) {
        String label = button.getText();
        button.setToolTipText(label);
        button.getAccessibleContext().setAccessibleName(label);
        button.setText(null);
        button.setIcon(icon);
    }

    @SuppressWarnings("serial")
    private static final class Rows extends AbstractTableModel {
        private static final String[] HEADERS = {"Type", "Name", "Size", "Modified", "Permissions"};
        private static final Class<?>[] TYPES = {
                SftpFileEntry.Kind.class, String.class, Long.class, Instant.class, String.class
        };
        private List<SftpFileEntry> rows = List.of();

        void set(List<SftpFileEntry> entries) {
            rows = List.copyOf(entries);
            fireTableDataChanged();
        }

        @Override public int getRowCount() { return rows.size(); }
        @Override public int getColumnCount() { return HEADERS.length; }
        @Override public String getColumnName(int column) { return HEADERS[column]; }
        @Override public Class<?> getColumnClass(int column) { return TYPES[column]; }
        @Override public Object getValueAt(int row, int column) {
            var entry = rows.get(row);
            return switch (column) {
                case 0 -> entry.kind();
                case 1 -> entry.name();
                case 2 -> entry.directory() || entry.size() < 0 ? null : entry.size();
                case 3 -> entry.modifiedTime();
                case 4 -> entry.permissions() == null ? null : String.format(Locale.ROOT, "%04o", entry.permissions());
                default -> throw new IndexOutOfBoundsException(column);
            };
        }
    }

    @SuppressWarnings("serial")
    private static final class CellRenderer extends DefaultTableCellRenderer {
        private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
                .withZone(ZoneId.systemDefault());

        CellRenderer() {
            putClientProperty("html.disable", true);
        }

        @Override protected void setValue(Object value) {
            setToolTipText(null);
            setIcon(null);
            if (value instanceof SftpFileEntry.Kind kind) {
                setText(switch (kind) {
                    case SYMLINK -> "↗";
                    case OTHER -> "·";
                    default -> "";
                });
                setIcon(switch (kind) {
                    case DIRECTORY -> UIManager.getIcon("FileView.directoryIcon");
                    case REGULAR -> UIManager.getIcon("FileView.fileIcon");
                    default -> null;
                });
                setToolTipText(kind.toString());
                getAccessibleContext().setAccessibleName(kind.toString());
            } else {
                getAccessibleContext().setAccessibleName(null);
                super.setValue(value instanceof Instant time ? DATE.format(time) : value);
            }
        }
    }
}
