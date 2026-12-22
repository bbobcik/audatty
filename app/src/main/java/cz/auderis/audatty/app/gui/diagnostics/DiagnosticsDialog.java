package cz.auderis.audatty.app.gui.diagnostics;

import cz.auderis.audatty.app.gui.HelpSurfaces;
import cz.auderis.audatty.app.gui.GuiPalette;
import cz.auderis.audatty.app.gui.dialog.FixedWidthFonts;

import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import cz.auderis.audatty.app.logging.AudattyLogging;
import cz.auderis.audatty.app.logging.InternalLogBuffer;
import cz.auderis.audatty.app.logging.InternalLogBufferSnapshot;
import cz.auderis.audatty.app.logging.InternalLogLevel;
import cz.auderis.audatty.app.logging.InternalLogRecord;
import cz.auderis.corusco.core.key.ResourceKey;
import cz.auderis.corusco.core.resource.Resources;
import cz.auderis.corusco.core.table.ColumnDescriptor;
import cz.auderis.corusco.swing.binding.BindingScope;
import cz.auderis.corusco.swing.command.CommandResources;
import cz.auderis.corusco.swing.command.SwingActionAdapter;
import cz.auderis.corusco.swing.table.TableHeaderTooltipBinding;
import lombok.extern.slf4j.Slf4j;
import net.miginfocom.swing.MigLayout;

import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.WindowConstants;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.TableColumn;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.RenderingHints;
import java.awt.Window;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.Map;

/**
 * Provides diagnostics dialog behavior for desktop application code.
 */

@Slf4j
public final class DiagnosticsDialog extends JDialog {

    private static final long serialVersionUID = 1L;
    private static final Resources RESOURCES = Resources.of(Map.ofEntries(
            resource(DiagnosticsLogRecordRowTableResources.TIME_HEADER, "Time"),
            resource(DiagnosticsLogRecordRowTableResources.LEVEL_HEADER, "Level"),
            resource(DiagnosticsLogRecordRowTableResources.MESSAGE_HEADER, "Message"),
            resource(DiagnosticsDialogActionsActions.REFRESH_TEXT, "Refresh"),
            resource(DiagnosticsDialogActionsActions.SHOW_DETAILS_TEXT, "Details"),
            resource(DiagnosticsDialogActionsActions.CLOSE_TEXT, "Close")
    ));
    private static final CommandResources COMMAND_RESOURCES = key -> RESOURCES.resolve(key, key.id());

    private final transient InternalLogBuffer buffer;
    private final transient BindingScope bindings;
    private final transient DiagnosticsLogTableModel tableModel;
    private final JTable table;
    private final JComboBox<InternalLogLevel> thresholdSelector;
    private final JComboBox<InternalLogLevel> recording = new JComboBox<>(new InternalLogLevel[]{
            InternalLogLevel.INFO, InternalLogLevel.DEBUG, InternalLogLevel.TRACE});
    private final javax.swing.Timer recordingRefresh = new javax.swing.Timer(1000, _ -> syncRecording());
    private final javax.swing.JTextField query = new javax.swing.JTextField(16);
    private final JComboBox<String> health = new JComboBox<>();
    private InternalLogBufferSnapshot snapshot;
    private boolean loading;
    private final JLabel summaryLabel;
    private final Font fixedWidthFont;

    DiagnosticsDialog(JFrame owner, InternalLogBuffer buffer, Font fixedWidthFont) {
        super(owner, "Application Log", true);
        this.buffer = buffer;
        this.fixedWidthFont = fixedWidthFont;
        this.bindings = new BindingScope();
        this.table = new JTable();
        this.tableModel = new DiagnosticsLogTableModel(table, bindings);
        this.thresholdSelector = new JComboBox<>(InternalLogLevel.values());
        this.summaryLabel = new JLabel();

        setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        setContentPane(contentPane());
        HelpSurfaces.attach(this, "help.log");
        cz.auderis.audatty.app.gui.GuiLayouts.packEditor(this, 1100, 650);
        setLocationRelativeTo(owner);
        refresh();
        javax.swing.SwingUtilities.invokeLater(this::jumpToLatest);
        recordingRefresh.start();
    }

    private void syncRecording() {
        if (!recording.isPopupVisible() && recording.getSelectedItem() != AudattyLogging.recordingLevel()) {
            recording.setSelectedItem(AudattyLogging.recordingLevel());
        }
    }

    @Override
    public void dispose() {
        recordingRefresh.stop();
        bindings.close();
        super.dispose();
    }

    public static void showDialog(JFrame owner, InternalLogBuffer buffer, Font fixedWidthFont) {
        DiagnosticsDialog dialog = new DiagnosticsDialog(owner, buffer, fixedWidthFont);
        log.info("Diagnostics log viewer opened");
        dialog.setVisible(true);
    }

    /**
     * Coordinates the summary text helper behavior for the surrounding workflow.
     */
    private static String summaryText(InternalLogBufferSnapshot snapshot, int visibleRecords) {
        return "Showing "
                + visibleRecords
                + " of "
                + snapshot.chronologicalMessages()
                          .size()
                + " buffered records (fresh "
                + snapshot.allMessages()
                          .size()
                + ", retained "
                + snapshot.retainedMessages()
                          .size()
                + ")";
    }

    private static Map.Entry<String, Object> resource(ResourceKey<String> key, String value) {
        return Map.entry(key.id(), value);
    }

    /**
     * Coordinates the content pane helper behavior for the surrounding workflow.
     */
    private JPanel contentPane() {
        configureTable();

        thresholdSelector.setSelectedItem(InternalLogLevel.TRACE);
        thresholdSelector.addActionListener(event -> applyFilters());

        syncRecording();
        recording.addActionListener(_ -> {
            var level = (InternalLogLevel) recording.getSelectedItem();
            if (level != AudattyLogging.recordingLevel()) AudattyLogging.recordAt(level);
        });
        JPanel filters = new JPanel(new MigLayout("insets 10 14, fillx", "[][grow,fill][][grow,fill][]", ""));
        filters.add(caption("Recording level", recording));
        filters.add(recording, "left, wmin 100");
        filters.add(new JLabel("DEBUG and TRACE expire after 15 minutes"), "span 3, wrap");
        filters.add(caption("Show from", thresholdSelector));
        filters.add(thresholdSelector, "left, wmin 100");
        filters.add(caption("SSH health ID", health));
        health.setToolTipText("Correlation ID for SSH health events, separate from the runtime session ID");
        filters.add(health, "growx, wrap");
        filters.add(caption("Filter text", query));
        filters.add(query, "growx");
        filters.add(summaryLabel, "span 2, growx");
        health.addActionListener(event -> applyFilters());
        query.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            @Override public void insertUpdate(javax.swing.event.DocumentEvent event) { applyFilters(); }
            @Override public void removeUpdate(javax.swing.event.DocumentEvent event) { applyFilters(); }
            @Override public void changedUpdate(javax.swing.event.DocumentEvent event) { applyFilters(); }
        });
        DiagnosticsDialogActions actions = new DiagnosticsDialogActions(this::refresh, this::showSelectedDetail, this::dispose);
        JButton refreshButton = new JButton(new SwingActionAdapter(
                DiagnosticsDialogActionsActions.refreshCommand(actions),
                COMMAND_RESOURCES));
        filters.add(refreshButton);

        JButton detailsButton = new JButton(new SwingActionAdapter(
                DiagnosticsDialogActionsActions.showDetailsCommand(actions),
                COMMAND_RESOURCES));
        JButton closeButton = new JButton(new SwingActionAdapter(
                DiagnosticsDialogActionsActions.closeCommand(actions),
                COMMAND_RESOURCES));

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        var latest = new JButton("Jump to latest");
        latest.addActionListener(event -> jumpToLatest());
        buttons.add(latest);
        buttons.add(detailsButton);
        buttons.add(closeButton);

        JPanel panel = new JPanel(new BorderLayout());
        panel.add(filters, BorderLayout.NORTH);
        panel.add(new JScrollPane(table), BorderLayout.CENTER);
        panel.add(buttons, BorderLayout.SOUTH);
        return panel;
    }

    /**
     * Coordinates the refresh helper behavior for the surrounding workflow.
     */
    private void configureTable() {
        table.setAutoCreateRowSorter(true);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setFillsViewportHeight(true);
        final int preferredRowHeight = table.getRowHeight() + 4;
        final int rowHeight = Math.max(22, preferredRowHeight);
        table.setRowHeight(rowHeight);
        applyTableResources();
        int levelColumn = table.convertColumnIndexToView(tableModel.columnIndex(DiagnosticsLogRecordRowColumns.LEVEL_KEY));
        table.getColumnModel()
             .getColumn(levelColumn)
             .setCellRenderer(new LevelCellRenderer(tableModel));
        table.addMouseListener(new MouseAdapter() {

            /**
             * {@inheritDoc}
             */
            @Override
            public void mouseClicked(MouseEvent event) {
                if (event.getClickCount() == 2 && SwingUtilities.isLeftMouseButton(event)) {
                    showSelectedDetail();
                }
            }
        });
    }

    private void applyTableResources() {
        for (int view = 0; view < table.getColumnModel()
                                       .getColumnCount(); view++) {
            TableColumn column = table.getColumnModel()
                                      .getColumn(view);
            int modelIndex = column.getModelIndex();
            ColumnDescriptor<DiagnosticsLogRecordRow, ?> descriptor = tableModel.tableModel()
                                                                               .descriptor()
                                                                               .column(modelIndex)
                                                                               .descriptor();
            column.setHeaderValue(RESOURCES.resolve(descriptor.headerKey(), descriptor.headerKey()
                                                                               .id()));
            column.setPreferredWidth(descriptor.defaults()
                                               .width());
        }
        table.getTableHeader()
             .repaint();
        bindings.add(TableHeaderTooltipBinding.install(table, tableModel.tableModel(), RESOURCES));
    }

    private static JLabel caption(String text, javax.swing.JComponent field) {
        JLabel label = new JLabel(text);
        label.setLabelFor(field);
        field.getAccessibleContext().setAccessibleName(text);
        return label;
    }

    private void jumpToLatest() {
        if (tableModel.getRowCount() == 0) return;
        int view = table.convertRowIndexToView(tableModel.getRowCount() - 1);
        table.setRowSelectionInterval(view, view);
        table.scrollRectToVisible(table.getCellRect(view, 0, true));
    }

    private void refresh() {
        var visible = table.getVisibleRect();
        int index = table.getSelectedRow();
        var selected = index < 0 ? null : tableModel.recordAt(table.convertRowIndexToModel(index));
        snapshot = buffer.snapshot();
        String previous = (String) health.getSelectedItem();
        loading = true;
        try {
            health.removeAllItems();
            health.addItem("All sessions");
            health.addItem("Unscoped");
            snapshot.chronologicalMessages().stream().map(InternalLogRecord::healthId)
                    .filter(java.util.Objects::nonNull).distinct().forEach(id -> health.addItem(id.toString()));
            if (previous != null) health.setSelectedItem(previous);
        } finally {
            loading = false;
        }
        applyFilters();
        if (selected != null) {
            for (int i = 0; i < tableModel.getRowCount(); i++) {
                if (selected.equals(tableModel.recordAt(i))) {
                    int view = table.convertRowIndexToView(i);
                    table.setRowSelectionInterval(view, view);
                    break;
                }
            }
        }
        table.scrollRectToVisible(visible);
        log.debug("Diagnostics log viewer refreshed visibleRecords={}", tableModel.getRowCount());
    }

    private void applyFilters() {
        if (loading || snapshot == null) return;
        tableModel.setSnapshot(snapshot, (InternalLogLevel) thresholdSelector.getSelectedItem(),
                query.getText(), (String) health.getSelectedItem());
        summaryLabel.setText(summaryText(snapshot, tableModel.getRowCount()));
    }

    /**
     * Shows the show selected detail UI or diagnostic view.
     */
    private void showSelectedDetail() {
        int selectedRow = table.getSelectedRow();
        if (selectedRow < 0) {
            ResizableOptionPane.showMessageDialog(this, "Select a log record first.", "Application Log", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        int modelRow = table.convertRowIndexToModel(selectedRow);
        InternalLogRecord record = tableModel.recordAt(modelRow);
        log.debug("Diagnostics log record detail opened level={} logger={} hasStackTrace={}",
                record.level(), record.loggerName(), !record.throwableText()
                                                            .isBlank());
        new LogRecordDetailDialog(this, record, fixedWidthFont).setVisible(true);
    }

    /**
     * Provides level cell renderer behavior for desktop application code.
     */
    private static final class LevelCellRenderer extends DefaultTableCellRenderer {

        private static final long serialVersionUID = 1L;
        private static final IconWithStackTrace STACK_TRACE_ICON = new IconWithStackTrace();

        private final transient DiagnosticsLogTableModel model;

        private LevelCellRenderer(DiagnosticsLogTableModel model) {
            this.model = model;
            setHorizontalAlignment(CENTER);
        }

        @Override
        public Component getTableCellRendererComponent(
                JTable table,
                Object value,
                boolean isSelected,
                boolean hasFocus,
                int row,
                int column
        ) {
            Component component = super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
            if (!(component instanceof JLabel label) || !(value instanceof InternalLogLevel level)) {
                return component;
            }
            label.setText(level.name());
            label.setFont(label.getFont()
                               .deriveFont(Font.BOLD));
            label.setIcon(model.hasStackTrace(table.convertRowIndexToModel(row)) ? STACK_TRACE_ICON : null);
            label.setIconTextGap(6);
            if (!isSelected) {
                label.setForeground(colorFor(level));
            }
            return label;
        }

        private static Color colorFor(InternalLogLevel level) {
            return switch (level) {
                case TRACE -> GuiPalette.SECONDARY.ink();
                case DEBUG -> GuiPalette.SECONDARY.ink();
                case INFO -> GuiPalette.INFORMATION.ink();
                case WARN -> GuiPalette.ATTENTION.ink();
                case ERROR -> GuiPalette.FAILURE.ink();
            };
        }

    }

    /**
     * Provides icon with stack trace behavior for desktop application code.
     */
    private static final class IconWithStackTrace implements javax.swing.Icon {

        private static final int SIZE = 12;

        /**
         * {@inheritDoc}
         */
        @Override
        public void paintIcon(Component component, Graphics graphics, int x, int y) {
            Graphics2D g2 = (Graphics2D) graphics.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(GuiPalette.FAILURE.ink());
                g2.drawRoundRect(x + 2, y + 1, 7, 9, 2, 2);
                g2.drawLine(x + 4, y + 4, x + 11, y + 4);
                g2.drawLine(x + 4, y + 7, x + 11, y + 7);
                g2.drawLine(x + 4, y + 10, x + 9, y + 10);
            } finally {
                g2.dispose();
            }
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public int getIconWidth() {
            return SIZE;
        }

        @Override
        public int getIconHeight() {
            return SIZE;
        }

    }

    /**
     * Provides log record detail dialog behavior for desktop application code.
     */
    private static final class LogRecordDetailDialog extends JDialog {

        private static final long serialVersionUID = 1L;

        /**
         * Coordinates the log record detail dialog helper behavior for the surrounding workflow.
         */
        private LogRecordDetailDialog(Window owner, InternalLogRecord record, Font fixedWidthFont) {
            super(owner, "Log Record Detail", ModalityType.APPLICATION_MODAL);
            setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
            setContentPane(contentPane(record, fixedWidthFont));
            getContentPane().setPreferredSize(new Dimension(900, 600));
            pack();
            setLocationRelativeTo(owner);
        }

        /**
         * Coordinates the content pane helper behavior for the surrounding workflow.
         */
        private JPanel contentPane(InternalLogRecord record, Font fixedWidthFont) {
            JPanel metadata = new JPanel(new GridLayout(0, 2, 8, 4));
            metadata.add(new JLabel("Time"));
            metadata.add(new JLabel(record.timestamp()
                                          .toString()));
            metadata.add(new JLabel("Level"));
            metadata.add(new JLabel(record.level()
                                          .name()));
            metadata.add(new JLabel("Thread"));
            metadata.add(new JLabel(record.threadName()));
            metadata.add(new JLabel("Logger"));
            metadata.add(new JLabel(record.loggerName()));

            JTextArea messageArea = new JTextArea(record.message());
            messageArea.setEditable(false);
            messageArea.setLineWrap(true);
            messageArea.setWrapStyleWord(true);

            JTextArea throwableArea = new JTextArea(record.throwableText());
            throwableArea.setEditable(false);
            throwableArea.setFont(FixedWidthFonts.forText(fixedWidthFont.deriveFont(12f), record.throwableText()));

            JPanel textPanel = new JPanel(new MigLayout("fill, insets 0", "[grow]", "[][100!][][grow]"));
            textPanel.add(new JLabel("Message"), "wrap");
            textPanel.add(new JScrollPane(messageArea), "grow, wrap");
            textPanel.add(new JLabel("Stack trace"), "wrap");
            textPanel.add(new JScrollPane(throwableArea), "grow");

            DiagnosticsDialogActions actions = new DiagnosticsDialogActions(() -> {
            }, () -> {
            }, this::dispose);
            JButton closeButton = new JButton(new SwingActionAdapter(
                    DiagnosticsDialogActionsActions.closeCommand(actions),
                    COMMAND_RESOURCES));
            JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT));
            buttons.add(closeButton);

            JPanel panel = new JPanel(new BorderLayout(8, 8));
            panel.add(metadata, BorderLayout.NORTH);
            panel.add(textPanel, BorderLayout.CENTER);
            panel.add(buttons, BorderLayout.SOUTH);
            return panel;
        }
    }

}
