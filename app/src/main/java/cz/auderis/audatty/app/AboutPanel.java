package cz.auderis.audatty.app;

import cz.auderis.audatty.app.diagnostics.OperationDiagnostics;
import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import lombok.extern.slf4j.Slf4j;
import net.miginfocom.swing.MigLayout;

import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.UIManager;
import javax.swing.table.DefaultTableModel;
import java.awt.Cursor;
import java.awt.Desktop;
import java.awt.Dimension;
import java.awt.Font;
import java.io.IOException;
import java.net.URI;
import java.util.function.Consumer;

/** Product details and offline credits for the libraries shipped with Audatty. */
@Slf4j
final class AboutPanel {
    private static final URI WEBSITE = URI.create("https://auderis.online/");

    private AboutPanel() {}

    static JPanel create() {
        JPanel panel = new JPanel(new MigLayout("insets 12 4 8 12, fill, hidemode 3",
                "[center]24[grow,fill]", "[]4[]6[]24[]6[grow,fill]"));
        panel.add(AudattyArtwork.mascot(), "span 1 5, aligny center");
        JLabel title = new JLabel("Audatty");
        title.setFont(title.getFont().deriveFont(Font.BOLD, title.getFont().getSize2D() * 2.2f));
        panel.add(title, "wrap");
        panel.add(new JLabel("Version " + AudattyVersion.value() + "    ·    Built " + AudattyVersion.buildDate()), "wrap");
        JButton developer = new JButton("<html><u>Developed by Auderis</u></html>");
        developer.setToolTipText(WEBSITE.toString());
        developer.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        developer.setContentAreaFilled(false);
        developer.setBorderPainted(false);
        developer.setMargin(new java.awt.Insets(0, 0, 0, 0));
        developer.setForeground(UIManager.getColor("Component.linkColor"));
        developer.addActionListener(event -> openWebsite(uri -> Desktop.getDesktop().browse(uri),
                message -> ResizableOptionPane.showMessageDialog(panel, message, "Auderis", JOptionPane.WARNING_MESSAGE)));
        panel.add(developer, "align left, growx 0, wrap");
        JLabel heading = new JLabel("Library licenses");
        heading.setFont(heading.getFont().deriveFont(Font.BOLD));
        panel.add(heading, "wrap");
        JTable table = licenses();
        heading.setLabelFor(table);
        panel.add(new JScrollPane(table), "grow");
        return panel;
    }

    @FunctionalInterface
    interface Browser {
        void browse(URI uri) throws IOException;
    }

    static void openWebsite(Browser browser, Consumer<String> warning) {
        try {
            browser.browse(WEBSITE);
        } catch (IOException | UnsupportedOperationException | SecurityException failure) {
            warning.accept(OperationDiagnostics.report(log, "Open Auderis website", "BROWSER_LAUNCH_FAILED",
                    "The browser did not open. Open " + WEBSITE + " manually."));
        }
    }

    private static JTable licenses() {
        String apache = "Apache 2.0";
        String[][] rows = {
                {"AOP Alliance", "Public domain"},
                {"Apache MINA", apache},
                {"Apache MINA SSHD", apache},
                {"Bouncy Castle", "Bouncy Castle License"},
                {"Bouncy Castle PGP", "Bouncy Castle + Apache 2.0"},
                {"Checker Qual", "MIT"},
                {"Corusco", apache},
                {"DejaVu Sans Mono", "Bitstream Vera, Arev, public domain"},
                {"Error Prone Annotations", apache},
                {"FlatLaf", apache},
                {"Guava and supporting modules", apache},
                {"Guice", apache},
                {"J2ObjC Annotations", apache},
                {"Jackson", apache},
                {"Jakarta Inject", apache},
                {"JCL over SLF4J", apache},
                {"JNA", "Apache 2.0 or LGPL 2.1+"},
                {"JSR 305", apache},
                {"Logback", "EPL 2.0 or LGPL 2.1"},
                {"MigLayout", "BSD"},
                {"picocli", apache},
                {"SLF4J", "MIT"}
        };
        JTable table = new JTable(new DefaultTableModel(rows, new String[]{"Library", "License"}) {
            @Override public boolean isCellEditable(int row, int column) { return false; }
        });
        table.setTableHeader(null);
        table.setShowGrid(false);
        table.setRowHeight(table.getFontMetrics(table.getFont()).getHeight() + 6);
        int width = 0;
        for (int column = 0; column < table.getColumnCount(); column++) {
            int preferred = 0;
            for (int row = 0; row < table.getRowCount(); row++) {
                preferred = Math.max(preferred, table.prepareRenderer(table.getCellRenderer(row, column), row, column)
                        .getPreferredSize().width);
            }
            table.getColumnModel().getColumn(column).setPreferredWidth(preferred + 12);
            width += preferred + 12;
        }
        table.setPreferredScrollableViewportSize(new Dimension(width, 6 * table.getRowHeight()));
        return table;
    }
}
