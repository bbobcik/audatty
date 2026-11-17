package cz.auderis.audatty.app;

import cz.auderis.audatty.app.diagnostics.OperationDiagnostics;

import cz.auderis.audatty.app.gui.dialog.FixedWidthFonts;
import cz.auderis.audatty.app.gui.dialog.ResizableFileChooser;
import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import lombok.extern.slf4j.Slf4j;

import cz.auderis.audatty.terminal.core.TerminalCapture;
import cz.auderis.audatty.terminal.core.TerminalCell;
import cz.auderis.audatty.terminal.swing.TerminalPanel;
import net.miginfocom.swing.MigLayout;

import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import java.awt.Component;
import java.awt.Dialog;
import java.awt.Font;
import java.awt.Toolkit;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.StringSelection;
import java.awt.datatransfer.Transferable;
import java.awt.datatransfer.UnsupportedFlavorException;
import java.awt.event.KeyEvent;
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
        show(owner, terminal, title, font, ignored -> {});
    }

    static void show(Component owner, TerminalPanel terminal, String title, Font font, java.util.function.Consumer<JDialog> place) {
        var captured = new EnumMap<TerminalPanel.CaptureArea, TerminalCapture>(TerminalPanel.CaptureArea.class);
        var selection = terminal.captureSelectionModes();
        for (var area : TerminalPanel.CaptureArea.values()) {
            if (area == TerminalPanel.CaptureArea.SELECTION) continue;
            terminal.capture(area).ifPresent(value -> captured.put(area, value));
        }
        selection.primary().ifPresent(value -> captured.put(TerminalPanel.CaptureArea.SELECTION, value));
        String selectionProblem = terminal.hasSelection() && selection.primary().isEmpty()
                ? OperationDiagnostics.report(log, "Capture terminal selection", "SELECTION_UNAVAILABLE",
                        "The terminal selection is unavailable. Select a smaller or retained range in the terminal and reopen Capture Terminal.")
                : null;
        show(owner, title, captured, !captured.containsKey(TerminalPanel.CaptureArea.SCROLLBACK), font,
                TerminalPanel.CaptureArea.SELECTION, selection, selectionProblem, place);
    }

    static <T> void show(Component owner, String title, Map<T, TerminalCapture> captured, boolean scrollbackUnavailable,
                         Font font) {
        show(owner, title, captured, scrollbackUnavailable, font, null, null, null, ignored -> {});
    }

    private static <T> void show(Component owner, String title, Map<T, TerminalCapture> captured,
                                 boolean scrollbackUnavailable, Font font, T selectionSource,
                                 TerminalPanel.SelectionCaptures selection, String selectionProblem,
                                 java.util.function.Consumer<JDialog> place) {
        var source = new JComboBox<>(new java.util.Vector<>(captured.keySet()));
        var availableModes = selection == null || !captured.containsKey(selectionSource) ? new TerminalPanel.SelectionMode[0]
                : java.util.Arrays.stream(TerminalPanel.SelectionMode.values())
                        .filter(selection.captures()::containsKey).toArray(TerminalPanel.SelectionMode[]::new);
        var mode = new JComboBox<>(availableModes);
        if (selection != null && selection.captures().containsKey(selection.mode())) mode.setSelectedItem(selection.mode());
        var modeLabel = new JLabel("Selection mode");
        modeLabel.setLabelFor(mode);
        java.util.function.BooleanSupplier usingSelection = () -> selectionSource != null
                && selectionSource.equals(source.getSelectedItem());
        java.util.function.Supplier<TerminalCapture> currentCapture = () -> usingSelection.getAsBoolean()
                ? selection.captures().get(mode.getSelectedItem()) : captured.get(source.getSelectedItem());
        var join = new JCheckBox("Join soft wraps", true);
        var spaces = new JCheckBox("Keep trailing spaces");
        var rich = new JCheckBox("Rich text (HTML)");
        var preview = new JTextArea(18, 56);
        Font sized = font.deriveFont(preview.getFont().getSize2D());
        preview.setEditable(false);
        Runnable update = () -> {
            boolean selected = usingSelection.getAsBoolean();
            mode.setEnabled(selected && availableModes.length > 1);
            join.setEnabled(!selected || mode.getSelectedItem() != TerminalPanel.SelectionMode.BLOCK);
            var value = currentCapture.get();
            String text = value == null ? "" : value.plainText(join.isSelected(), spaces.isSelected());
            preview.setFont(FixedWidthFonts.forText(sized, text));
            preview.setText(text);
            preview.setCaretPosition(0);
        };
        source.addActionListener(event -> update.run());
        mode.addActionListener(event -> update.run());
        join.addActionListener(event -> update.run());
        spaces.addActionListener(event -> update.run());
        update.run();

        var controls = new JPanel(new MigLayout("fillx, insets 0", "[][grow]"));
        var target = new JLabel(title);
        target.putClientProperty("html.disable", true);
        controls.add(target, "span 2, wrap");
        var captureLabel = new JLabel("Capture");
        captureLabel.setLabelFor(source);
        controls.add(captureLabel);
        controls.add(source, "wrap");
        if (availableModes.length > 0) {
            controls.add(modeLabel);
            controls.add(mode, "wrap");
        }
        controls.add(join, "span 2, split 3");
        controls.add(spaces);
        controls.add(rich, "wrap");

        var content = new JPanel(new MigLayout("fill, insets 12", "[grow,fill]", "[][grow,fill][][][]"));
        content.add(controls, "wrap");
        content.add(new JScrollPane(preview), "hmin 64, wrap");
        if (selectionProblem != null) content.add(new JLabel(selectionProblem), "wrap");
        if (scrollbackUnavailable) {
            content.add(new JLabel("Scrollback exceeds the capture limit. Select a smaller range."), "wrap");
        }
        int action = showPreview(owner, content, place);
        var value = currentCapture.get();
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

    private static int showPreview(Component owner, JPanel content, java.util.function.Consumer<JDialog> place) {
        var window = owner == null || owner instanceof java.awt.Window
                ? (java.awt.Window) owner : SwingUtilities.getWindowAncestor(owner);
        var dialog = new JDialog(window, "Capture Terminal", Dialog.ModalityType.APPLICATION_MODAL);
        var buttons = new JPanel(new MigLayout("insets 0", "[][][]"));
        var copy = new JButton("Copy");
        var export = new JButton("Export…");
        var cancel = new JButton("Cancel");
        int[] result = {2};
        copy.addActionListener(event -> { result[0] = 0; dialog.dispose(); });
        export.addActionListener(event -> { result[0] = 1; dialog.dispose(); });
        cancel.addActionListener(event -> dialog.dispose());
        buttons.add(copy);
        buttons.add(export);
        buttons.add(cancel);
        content.add(buttons, "growx 0, alignx right");
        dialog.setContentPane(content);
        dialog.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
        dialog.getRootPane().setDefaultButton(cancel);
        dialog.getRootPane().registerKeyboardAction(event -> dialog.dispose(),
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), javax.swing.JComponent.WHEN_IN_FOCUSED_WINDOW);
        dialog.pack();
        dialog.setMinimumSize(dialog.getMinimumSize());
        dialog.setLocationRelativeTo(owner);
        place.accept(dialog);
        dialog.setVisible(true);
        return result[0];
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
