package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.HelpSurfaces;
import cz.auderis.audatty.app.diagnostics.OperationDiagnostics;

import cz.auderis.audatty.app.gui.dialog.FixedWidthFonts;
import cz.auderis.audatty.app.gui.dialog.ResizableFileChooser;
import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import lombok.extern.slf4j.Slf4j;

import cz.auderis.audatty.terminal.core.TerminalCapture;
import cz.auderis.audatty.terminal.swing.TerminalPanel;
import cz.auderis.audatty.terminal.swing.TerminalPanel.CaptureArea;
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
import java.io.IOException;
import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.concurrent.ExecutionException;

/** Samples terminal content on the EDT and previews the same snapshot before writing it. */
@Slf4j
final class TerminalCaptureDialog {
    private TerminalCaptureDialog() {}

    static void show(Component owner, TerminalPanel terminal, String title, Font font) {
        show(owner, terminal, title, font, ignored -> {});
    }

    static void show(Component owner, TerminalPanel terminal, String title, Font font, java.util.function.Consumer<JDialog> place) {
        show(owner, title, captureScreenSources(terminal), font, place);
    }

    static Map<CaptureArea, TerminalCapture> captureScreenSources(TerminalPanel terminal) {
        var captured = new EnumMap<CaptureArea, TerminalCapture>(CaptureArea.class);
        terminal.capture(CaptureArea.VIEWPORT).ifPresent(value -> captured.put(CaptureArea.VIEWPORT, value));
        var screen = terminal.screen();
        boolean hasHistory = !screen.alternateScreen() && screen.scrollbackSize() > 0;
        if (hasHistory) {
            terminal.capture(CaptureArea.SCROLLBACK).ifPresent(value -> captured.put(CaptureArea.SCROLLBACK, value));
        }

        return Collections.unmodifiableMap(captured);
    }

    static <T> void show(Component owner, String title, Map<T, TerminalCapture> captured, Font font) {
        show(owner, title, captured, font, ignored -> {});
    }

    private static <T> void show(Component owner, String title, Map<T, TerminalCapture> captured,
                                 Font font, java.util.function.Consumer<JDialog> place) {
        var source = new JComboBox<>(new java.util.Vector<>(captured.keySet()));
        var join = new JCheckBox("Join soft wraps", true);
        var spaces = new JCheckBox("Keep trailing spaces");
        var rich = new JCheckBox("Rich text (HTML)");
        var preview = new JTextArea(18, 56);
        var notice = new JLabel("Preview is shortened. Export saves the full capture.");
        Font sized = font.deriveFont(preview.getFont().getSize2D());
        preview.setEditable(false);
        Runnable update = () -> {
            var value = captured.get(source.getSelectedItem());
            var output = value == null ? new TerminalCaptureOutput.Preview("", false)
                    : new TerminalCaptureOutput(value, join.isSelected(), spaces.isSelected()).preview();
            var text = output.text();
            preview.setFont(FixedWidthFonts.forText(sized, text));
            preview.setText(text);
            preview.setCaretPosition(0);
            notice.setVisible(output.truncated());
        };
        source.addActionListener(event -> update.run());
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
        controls.add(join, "span 2, split 3");
        controls.add(spaces);
        controls.add(rich, "wrap");

        var content = new JPanel(new MigLayout("fill, insets 12, hidemode 3", "[grow,fill]", "[][grow,fill][][]"));
        content.add(controls, "wrap");
        content.add(new JScrollPane(preview), "hmin 64, wrap");
        if (captured.isEmpty()) {
            notice.setText(OperationDiagnostics.report(log, "Capture terminal screen", "CAPTURE_UNAVAILABLE",
                    "The terminal content is unavailable. Reopen Capture Terminal to try again."));
            notice.setVisible(true);
        }
        content.add(notice, "wrap");
        int action = showPreview(owner, content, !captured.isEmpty(), place);
        var value = captured.get(source.getSelectedItem());
        if (value == null || action < 0 || action == 2) {
            return;
        }
        var output = new TerminalCaptureOutput(value, join.isSelected(), spaces.isSelected());
        boolean html = rich.isSelected();
        if (action == 0) {
            copy(owner, output, html);
            return;
        }
        var chooser = new ResizableFileChooser();
        chooser.setSelectedFile(new java.io.File(html ? "terminal.html" : "terminal.txt"));
        if (chooser.showSaveDialog(owner) == JFileChooser.APPROVE_OPTION) {
            var path = chooser.getSelectedFile().toPath();
            new SwingWorker<Void, Void>() {
                @Override protected Void doInBackground() throws IOException {
                    output.export(path, html);
                    return null;
                }

                @Override protected void done() {
                    try {
                        get();
                    } catch (InterruptedException exception) {
                        Thread.currentThread().interrupt();
                    } catch (ExecutionException exception) {
                        String guidance = OperationDiagnostics.forFailure(log, "Save terminal capture", exception,
                                "The capture could not be saved. Choose a new file name in a writable directory.");
                        ResizableOptionPane.showMessageDialog(owner, guidance,
                                "Capture Terminal", JOptionPane.ERROR_MESSAGE);
                    }
                }
            }.execute();
        }
    }

    private static void copy(Component owner, TerminalCaptureOutput output, boolean rich) {
        new SwingWorker<Transferable, Void>() {
            @Override protected Transferable doInBackground() throws IOException {
                var plain = output.clipboardText(false);
                return rich ? new RichClipboard(plain, output.clipboardText(true)) : new StringSelection(plain);
            }

            @Override protected void done() {
                try {
                    Toolkit.getDefaultToolkit().getSystemClipboard().setContents(get(), null);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                } catch (IllegalStateException unavailable) {
                    String guidance = OperationDiagnostics.report(log, "Copy terminal capture", "CLIPBOARD_BUSY",
                            "The clipboard is temporarily busy. Close any clipboard dialog and try Copy again.");
                    ResizableOptionPane.showMessageDialog(owner, guidance, "Capture Terminal", JOptionPane.ERROR_MESSAGE);
                } catch (ExecutionException failure) {
                    ResizableOptionPane.showMessageDialog(owner, copyFailureGuidance(failure), "Capture Terminal", JOptionPane.ERROR_MESSAGE);
                }
            }
        }.execute();
    }

    static String copyFailureGuidance(ExecutionException failure) {
        if (failure.getCause() instanceof TerminalCaptureOutput.TextLimitReached) {
            return OperationDiagnostics.report(log, "Copy terminal capture", "CLIPBOARD_CAPTURE_LIMIT",
                    "The capture is too large to copy. Open Capture Terminal and choose Export to save it to a file.");
        }
        return OperationDiagnostics.forFailure(log, "Copy terminal capture", failure,
                "The capture could not be copied. Try Export to save it to a file.");
    }

    private static int showPreview(Component owner, JPanel content, boolean hasCapture, java.util.function.Consumer<JDialog> place) {
        var window = owner == null || owner instanceof java.awt.Window
                ? (java.awt.Window) owner : SwingUtilities.getWindowAncestor(owner);
        var dialog = new JDialog(window, "Capture Terminal", Dialog.ModalityType.APPLICATION_MODAL);
        var buttons = new JPanel(new MigLayout("insets 0", "[][][]"));
        var copy = new JButton("Copy");
        var export = new JButton("Export…");
        var cancel = new JButton("Cancel");
        copy.setEnabled(hasCapture);
        export.setEnabled(hasCapture);
        int[] result = {2};
        copy.addActionListener(event -> { result[0] = 0; dialog.dispose(); });
        export.addActionListener(event -> { result[0] = 1; dialog.dispose(); });
        cancel.addActionListener(event -> dialog.dispose());
        buttons.add(copy);
        buttons.add(export);
        buttons.add(cancel);
        content.add(buttons, "growx 0, alignx right");
        dialog.setContentPane(content);
        HelpSurfaces.attach(dialog, "terminal.capture");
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
