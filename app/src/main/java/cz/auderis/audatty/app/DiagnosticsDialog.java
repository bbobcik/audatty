package cz.auderis.audatty.app;

import cz.auderis.audatty.app.logging.InternalLogBuffer;
import cz.auderis.audatty.app.logging.InternalLogBufferSnapshot;
import cz.auderis.audatty.app.logging.InternalLogLevel;
import cz.auderis.audatty.app.logging.InternalLogRecord;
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

/**
 * Provides diagnostics dialog behavior for desktop application code.
 */

@Slf4j
final class DiagnosticsDialog extends JDialog {

    private static final long serialVersionUID = 1L;

    private final transient InternalLogBuffer buffer;
    private final DiagnosticsLogTableModel tableModel;
    private final JTable table;
    private final JComboBox<InternalLogLevel> thresholdSelector;
    private final JLabel summaryLabel;

    DiagnosticsDialog(JFrame owner, InternalLogBuffer buffer) {
        super(owner, "Diagnostics", true);
        this.buffer = buffer;
        this.tableModel = new DiagnosticsLogTableModel();
        this.table = new JTable(tableModel);
        this.thresholdSelector = new JComboBox<>(InternalLogLevel.values());
        this.summaryLabel = new JLabel();

        setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        setContentPane(contentPane());
        setMinimumSize(new Dimension(900, 520));
        setSize(new Dimension(1100, 650));
        setLocationRelativeTo(owner);
        refresh();
    }

    static void showDialog(JFrame owner, InternalLogBuffer buffer) {
        DiagnosticsDialog dialog = new DiagnosticsDialog(owner, buffer);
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

    /**
     * Coordinates the content pane helper behavior for the surrounding workflow.
     */
    private JPanel contentPane() {
        configureTable();

        thresholdSelector.setSelectedItem(InternalLogLevel.TRACE);
        thresholdSelector.addActionListener(event -> refresh());

        JPanel filters = new JPanel(new MigLayout("insets 8, fillx", "[][160!][grow][]", ""));
        filters.add(new JLabel("Level threshold"));
        filters.add(thresholdSelector, "growx");
        filters.add(summaryLabel, "growx");
        JButton refreshButton = new JButton("Refresh");
        refreshButton.addActionListener(event -> refresh());
        filters.add(refreshButton);

        JButton detailsButton = new JButton("Details");
        detailsButton.addActionListener(event -> showSelectedDetail());
        JButton closeButton = new JButton("Close");
        closeButton.addActionListener(event -> dispose());

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT));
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
        table.getColumnModel()
             .getColumn(0)
             .setPreferredWidth(170);
        table.getColumnModel()
             .getColumn(1)
             .setPreferredWidth(90);
        table.getColumnModel()
             .getColumn(2)
             .setPreferredWidth(700);
        table.getColumnModel()
             .getColumn(1)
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

    private void refresh() {
        InternalLogBufferSnapshot snapshot = buffer.snapshot();
        InternalLogLevel threshold = (InternalLogLevel) thresholdSelector.getSelectedItem();
        tableModel.setSnapshot(snapshot, threshold);
        summaryLabel.setText(summaryText(snapshot, tableModel.getRowCount()));
        log.debug("Diagnostics log viewer refreshed threshold={} visibleRecords={}", threshold, tableModel.getRowCount());
    }

    /**
     * Shows the show selected detail UI or diagnostic view.
     */
    private void showSelectedDetail() {
        int selectedRow = table.getSelectedRow();
        if (selectedRow < 0) {
            JOptionPane.showMessageDialog(this, "Select a log record first.", "Diagnostics", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        int modelRow = table.convertRowIndexToModel(selectedRow);
        InternalLogRecord record = tableModel.recordAt(modelRow);
        log.debug("Diagnostics log record detail opened level={} logger={} hasStackTrace={}",
                record.level(), record.loggerName(), !record.throwableText()
                                                            .isBlank());
        LogRecordDetailDialog.showDialog(this, record);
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
                case TRACE -> new Color(105, 105, 105);
                case DEBUG -> new Color(38, 96, 133);
                case INFO -> new Color(24, 114, 57);
                case WARN -> new Color(156, 92, 0);
                case ERROR -> new Color(180, 32, 32);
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
                g2.setColor(new Color(180, 32, 32));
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
        private LogRecordDetailDialog(Window owner, InternalLogRecord record) {
            super(owner, "Log Record Detail", ModalityType.APPLICATION_MODAL);
            setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
            setContentPane(contentPane(record));
            setMinimumSize(new Dimension(760, 440));
            setSize(new Dimension(900, 600));
            setLocationRelativeTo(owner);
        }

        /**
         * Coordinates the content pane helper behavior for the surrounding workflow.
         */
        private JPanel contentPane(InternalLogRecord record) {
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
            throwableArea.setFont(Font.decode(Font.MONOSPACED));

            JPanel textPanel = new JPanel(new MigLayout("fill, insets 0", "[grow]", "[][100!][][grow]"));
            textPanel.add(new JLabel("Message"), "wrap");
            textPanel.add(new JScrollPane(messageArea), "grow, wrap");
            textPanel.add(new JLabel("Stack trace"), "wrap");
            textPanel.add(new JScrollPane(throwableArea), "grow");

            JButton closeButton = new JButton("Close");
            closeButton.addActionListener(event -> dispose());
            JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT));
            buttons.add(closeButton);

            JPanel panel = new JPanel(new BorderLayout(8, 8));
            panel.add(metadata, BorderLayout.NORTH);
            panel.add(textPanel, BorderLayout.CENTER);
            panel.add(buttons, BorderLayout.SOUTH);
            return panel;
        }

        static void showDialog(Window owner, InternalLogRecord record) {
            new LogRecordDetailDialog(owner, record).setVisible(true);
        }

    }

}
