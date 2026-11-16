package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.dialog.FixedWidthFonts;
import cz.auderis.audatty.app.gui.dialog.ResizableFileChooser;
import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import lombok.extern.slf4j.Slf4j;

import cz.auderis.audatty.terminal.core.TerminalCapture;
import cz.auderis.audatty.terminal.core.TerminalCell;
import cz.auderis.audatty.terminal.swing.TerminalPanel;
import net.miginfocom.swing.MigLayout;

import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.SwingWorker;
import java.awt.Component;
import java.awt.Font;
import java.awt.Toolkit;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.StringSelection;
import java.awt.datatransfer.Transferable;
import java.awt.datatransfer.UnsupportedFlavorException;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.io.IOException;
import java.util.EnumMap;
import java.util.Map;

/** Samples one terminal on the EDT and previews the same selected content before writing it. */
@Slf4j
final class TerminalCaptureDialog {
    private TerminalCaptureDialog() {}

    static void show(Component owner, TerminalPanel terminal, String title, Font font) {
        var captured = new EnumMap<TerminalPanel.CaptureArea, TerminalCapture>(TerminalPanel.CaptureArea.class);
        for (var area : TerminalPanel.CaptureArea.values()) {
            terminal.capture(area).ifPresent(value -> captured.put(area, value));
        }
        show(owner, title, captured, !captured.containsKey(TerminalPanel.CaptureArea.SCROLLBACK), font);
    }

    static <T> void show(Component owner, String title, Map<T, TerminalCapture> captured, boolean scrollbackUnavailable,
                         Font font) {
        var source = new JComboBox<>(new java.util.Vector<>(captured.keySet()));
        var join = new JCheckBox("Join soft wraps", true);
        var spaces = new JCheckBox("Keep trailing spaces");
        var rich = new JCheckBox("Rich text (HTML)");
        var preview = new JTextArea(18, 56);
        Font sized = font.deriveFont(preview.getFont().getSize2D());
        preview.setEditable(false);
        Runnable update = () -> {
            var value = captured.get(source.getSelectedItem());
            String text = value == null ? "" : value.plainText(join.isSelected(), spaces.isSelected());
            preview.setFont(FixedWidthFonts.forText(sized, text));
            preview.setText(text);
            preview.setCaretPosition(0);
        };
        source.addActionListener(event -> update.run());
        join.addActionListener(event -> update.run());
        spaces.addActionListener(event -> update.run());
        update.run();

        var panel = new JPanel(new MigLayout("fill, insets 0", "[][grow]", "[][][][grow]"));
        var target = new JLabel(title);
        target.putClientProperty("html.disable", true);
        panel.add(target, "span 2, wrap");
        panel.add(new JLabel("Capture"));
        panel.add(source, "wrap");
        panel.add(join, "span 2, split 3");
        panel.add(spaces);
        panel.add(rich, "wrap");
        panel.add(new JScrollPane(preview), "span 2, grow, wrap");
        if (scrollbackUnavailable) {
            panel.add(new JLabel("Scrollback exceeds the capture limit. Select a smaller range."), "span 2");
        }
        Object[] choices = { "Copy", "Export…", "Cancel" };
        int action = ResizableOptionPane.showOptionDialog(owner, panel, "Capture Terminal", JOptionPane.DEFAULT_OPTION,
                JOptionPane.PLAIN_MESSAGE, null, choices, choices[2]);
        var value = captured.get(source.getSelectedItem());
        if (value == null || action < 0 || action == 2) {
            return;
        }
        String plain = preview.getText();
        String html = rich.isSelected() ? html(value, join.isSelected(), spaces.isSelected()) : null;
        if (action == 0) {
            try {
                Toolkit.getDefaultToolkit().getSystemClipboard().setContents(
                        html == null ? new StringSelection(plain) : new RichClipboard(plain, html), null);
            } catch (IllegalStateException unavailable) {
                String guidance = OperationDiagnostics.report(log, "Copy terminal capture", "CLIPBOARD_BUSY",
                        "The clipboard is temporarily busy. Close any clipboard dialog and try Copy again.");
                ResizableOptionPane.showMessageDialog(owner, guidance, "Capture Terminal", JOptionPane.ERROR_MESSAGE);
            }
            return;
        }
        var chooser = new ResizableFileChooser();
        chooser.setSelectedFile(new java.io.File(html == null ? "terminal.txt" : "terminal.html"));
        if (chooser.showSaveDialog(owner) == JFileChooser.APPROVE_OPTION) {
            var path = chooser.getSelectedFile().toPath();
            new SwingWorker<Void, Void>() {
                @Override protected Void doInBackground() throws IOException {
                    Files.writeString(path, html == null ? plain : html, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
                    return null;
                }

                @Override protected void done() {
                    try {
                        get();
                    } catch (InterruptedException exception) {
                        Thread.currentThread().interrupt();
                    } catch (java.util.concurrent.ExecutionException exception) {
                        String guidance = OperationDiagnostics.forFailure(log, "Save terminal capture", exception,
                                "The capture could not be saved. Choose a new file name in a writable directory.");
                        ResizableOptionPane.showMessageDialog(owner, guidance,
                                "Capture Terminal", JOptionPane.ERROR_MESSAGE);
                    }
                }
            }.execute();
        }
    }

    static String html(TerminalCapture capture, boolean join, boolean preserveSpaces) {
        var html = new StringBuilder("<!doctype html><meta charset=\"utf-8\"><pre>");
        for (int index = 0; index < capture.rows().size(); index++) {
            TerminalCapture.Row row = capture.rows().get(index);
            int count = row.cells().size();
            if (!preserveSpaces) {
                while (count > 0 && TerminalCapture.visibleText(row.cells().get(count - 1)).isBlank()) {
                    count--;
                }
            }
            for (int cellIndex = 0; cellIndex < count; cellIndex++) {
                appendStyled(html, row.cells().get(cellIndex));
            }
            if (index + 1 < capture.rows().size() && !(join && row.softWrapped())) {
                html.append('\n');
            }
        }
        return html.append("</pre>").toString();
    }

    private static void appendStyled(StringBuilder html, TerminalCell cell) {
        var style = cell.style();
        if (style.bold()) html.append("<b>");
        if (style.italic()) html.append("<i>");
        if (style.underline()) html.append("<u>");
        if (style.strikethrough()) html.append("<s>");
        html.append(TerminalCapture.visibleText(cell).replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;"));
        if (style.strikethrough()) html.append("</s>");
        if (style.underline()) html.append("</u>");
        if (style.italic()) html.append("</i>");
        if (style.bold()) html.append("</b>");
    }

    private record RichClipboard(String plain, String html) implements Transferable {
        @Override public DataFlavor[] getTransferDataFlavors() {
            return new DataFlavor[] { DataFlavor.fragmentHtmlFlavor, DataFlavor.stringFlavor };
        }

        @Override public boolean isDataFlavorSupported(DataFlavor flavor) {
            return flavor.equals(DataFlavor.fragmentHtmlFlavor) || flavor.equals(DataFlavor.stringFlavor);
        }

        @Override public Object getTransferData(DataFlavor flavor) throws UnsupportedFlavorException {
            if (flavor.equals(DataFlavor.fragmentHtmlFlavor)) return html;
            if (flavor.equals(DataFlavor.stringFlavor)) return plain;
            throw new UnsupportedFlavorException(flavor);
        }
    }
}
