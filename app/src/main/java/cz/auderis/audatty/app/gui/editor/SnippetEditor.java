package cz.auderis.audatty.app.gui.editor;

import cz.auderis.audatty.app.gui.HelpSurfaces;
import cz.auderis.audatty.app.diagnostics.OperationDiagnostics;

import cz.auderis.audatty.app.gui.dialog.FixedWidthFonts;
import cz.auderis.audatty.app.gui.dialog.ResizableFileChooser;
import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import org.slf4j.LoggerFactory;

import javax.swing.AbstractAction;
import javax.swing.ButtonGroup;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JFileChooser;
import javax.swing.JMenu;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JRadioButtonMenuItem;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.KeyStroke;
import javax.swing.SwingWorker;
import javax.swing.TransferHandler;
import javax.swing.UIManager;
import javax.swing.text.BadLocationException;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Point;
import java.awt.Toolkit;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.StringSelection;
import java.awt.datatransfer.Transferable;
import java.awt.datatransfer.UnsupportedFlavorException;
import java.awt.event.ActionEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.io.IOException;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;

import static cz.auderis.audatty.app.gui.editor.SnippetText.Transform.*;

/** Local plain-text editing shared by snippet workflows. */
public final class SnippetEditor extends JPanel {
    private static final long serialVersionUID = 1L;
    private static final List<Charset> CHARSETS = List.of(StandardCharsets.UTF_8, StandardCharsets.UTF_16LE,
            StandardCharsets.UTF_16BE, Charset.forName("windows-1250"), Charset.forName("windows-1252"),
            StandardCharsets.ISO_8859_1);

    private final SnippetDocument document = new SnippetDocument(this::changed);
    private final JTextArea area;
    private Font fixedWidthFont;
    private final LineNumbers lineNumbers;
    private final JPanel controls = new JPanel(new FlowLayout(FlowLayout.LEADING, 0, 3));
    private final JButton tools = new JButton("Tools ▾");
    private transient Charset charset = StandardCharsets.UTF_8;
    private transient Runnable changeListener = () -> {};
    private long revision;

    public SnippetEditor(String name, int rows, int columns, boolean files) {
        super(new BorderLayout());
        area = new JTextArea(document, "", rows, columns);
        fixedWidthFont = FixedWidthFonts.defaultFont(area.getFont().getSize2D());
        area.setFont(fixedWidthFont);
        area.setTabSize(4);
        area.getAccessibleContext().setAccessibleName(name);
        area.setTransferHandler(new SnippetTransfer());
        lineNumbers = new LineNumbers();
        JScrollPane scroll = new JScrollPane(area);
        scroll.setRowHeaderView(lineNumbers);
        scroll.setMinimumSize(new Dimension(0, 0));
        area.addPropertyChangeListener("font", event -> updateLineNumbers());
        add(scroll, BorderLayout.CENTER);
        tools.getAccessibleContext().setAccessibleName("Text tools");
        var menu = toolsMenu(files);
        tools.setComponentPopupMenu(menu);
        tools.addActionListener(event -> menu.show(tools, 0, tools.getHeight()));
        controls.add(tools);
        add(controls, BorderLayout.NORTH);
        int shortcut = java.awt.GraphicsEnvironment.isHeadless() ? InputEvent.CTRL_DOWN_MASK
                : Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx();
        bind(KeyEvent.VK_Z, shortcut, "snippet.undo", document::undo);
        bind(KeyEvent.VK_Y, shortcut, "snippet.redo", document::redo);
        bind(KeyEvent.VK_Z, shortcut | InputEvent.SHIFT_DOWN_MASK, "snippet.redo", document::redo);
    }

    public JTextArea textArea() {
        return area;
    }

    public void setFixedWidthFont(Font font) {
        fixedWidthFont = font;
        refreshDisplayFont();
    }

    public String text() {
        return document.exactText(0, document.getLength());
    }

    public void load(String text) {
        revision++;
        document.load(text == null ? "" : text);
        area.setCaretPosition(0);
    }

    public void setEditable(boolean editable) {
        if (area.isEditable() != editable) revision++;
        area.setEditable(editable);
        controls.setVisible(editable);
    }

    public void onChange(Runnable listener) {
        changeListener = listener;
    }

    private void changed() {
        revision++;
        refreshDisplayFont();
        if (lineNumbers != null) updateLineNumbers();
        changeListener.run();
    }

    private void refreshDisplayFont() {
        var sized = fixedWidthFont.deriveFont(area.getFont().getSize2D());
        area.setFont(FixedWidthFonts.forText(sized, area.getText()));
    }

    private void updateLineNumbers() {
        lineNumbers.revalidate();
        lineNumbers.repaint();
    }

    private void bind(int key, int modifiers, String id, Runnable action) {
        area.getInputMap().put(KeyStroke.getKeyStroke(key, modifiers), id);
        area.getActionMap().put(id, new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent event) {
                if (area.isEditable()) action.run();
            }
        });
    }

    private JPopupMenu toolsMenu(boolean files) {
        var menu = new JPopupMenu();
        var encodings = new JMenu("Character Encoding");
        var group = new ButtonGroup();
        for (Charset encoding : CHARSETS) {
            var item = new JRadioButtonMenuItem(encoding.name(), encoding.equals(charset));
            item.addActionListener(event -> charset = encoding);
            encodings.add(item);
            group.add(item);
        }
        if (files) {
            menu.add(item("Open Text File…", this::openFile));
            menu.add(item("Save Text File As…", this::saveFile));
            menu.addSeparator();
        }
        menu.add(encodings);
        var endings = new JMenu("Line Endings");
        endings.add(transform("LF", LF));
        endings.add(transform("CRLF", CRLF));
        endings.add(transform("CR", CR));
        menu.add(endings);
        var base64 = new JMenu("Base64");
        base64.add(transform("Encode", ENCODE_BASE64));
        base64.add(transform("Decode", DECODE_BASE64));
        menu.add(base64);
        var whitespace = new JMenu("Whitespace");
        whitespace.add(transform("Trim Trailing Spaces and Tabs", TRIM_TRAILING));
        whitespace.add(transform("Expand Tabs", EXPAND_TABS));
        whitespace.add(transform("Add Final Line Break", ADD_FINAL_BREAK));
        whitespace.add(transform("Remove Final Line Break", REMOVE_FINAL_BREAK));
        menu.add(whitespace);
        return menu;
    }

    private JMenuItem transform(String label, SnippetText.Transform action) {
        return item(label, () -> {
            try {
                apply(action);
            } catch (CharacterCodingException failure) {
                problem("Transform text", "TEXT_ENCODING", "The text or decoded bytes do not match the selected character encoding.");
            } catch (IllegalArgumentException invalid) {
                problem("Transform text", "INVALID_BASE64", "Select valid Base64 text and try again.");
            }
        });
    }

    private static JMenuItem item(String label, Runnable action) {
        var item = new JMenuItem(label);
        item.addActionListener(event -> action.run());
        return item;
    }

    void apply(SnippetText.Transform action) throws CharacterCodingException {
        if (!area.isEditable()) return;
        int start = area.getSelectionStart();
        int end = area.getSelectionEnd();
        boolean hadSelection = start != end;
        boolean selectionAllowed = switch (action) {
            case ENCODE_BASE64, DECODE_BASE64, EXPAND_TABS, TRIM_TRAILING -> true;
            default -> false;
        };
        if (!hadSelection || !selectionAllowed) {
            start = 0;
            end = document.getLength();
        } else if (action == TRIM_TRAILING) {
            start = lineStart(document.lineAt(start));
            end = Math.min(document.getLength(), document.getDefaultRootElement().getElement(document.lineAt(end - 1)).getEndOffset());
        }
        int column = 0;
        if (action == EXPAND_TABS) {
            int lineStart = lineStart(document.lineAt(start));
            column = SnippetText.columnAfter(document.exactText(lineStart, start - lineStart));
        }
        String replacement = SnippetText.transform(action, document.exactText(start, end - start),
                charset, document.preferredEnding(), column);
        int caret = area.getCaretPosition();
        int length = document.getLength();
        document.replaceExact(start, end - start, replacement);
        if (hadSelection && selectionAllowed) {
            area.select(start, end + document.getLength() - length);
        } else {
            area.setCaretPosition(Math.min(caret, document.getLength()));
        }
    }

    private int lineStart(int line) {
        return document.getDefaultRootElement().getElement(line).getStartOffset();
    }

    private void openFile() {
        long before = revision;
        var chooser = new ResizableFileChooser();
        if (chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION || !area.isEditable() || revision != before) return;
        var file = chooser.getSelectedFile().toPath();
        var encoding = charset;
        runFileOperation("Open text file", () -> SnippetFiles.open(file, encoding), contents -> {
            if (!isShowing() || !area.isEditable()) return;
            if (revision != before) {
                problem("Open text file", "TEXT_DRAFT_CHANGED", "The draft changed while the file opened. Open the file again to replace this draft.");
                return;
            }
            document.replaceExact(0, document.getLength(), contents);
            area.setCaretPosition(0);
        });
    }

    private void saveFile() {
        long before = revision;
        var chooser = new ResizableFileChooser();
        if (chooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION || !area.isEditable() || revision != before) return;
        var file = chooser.getSelectedFile().toPath();
        String contents = text();
        var encoding = charset;
        runFileOperation("Save text file", () -> Files.exists(file), overwrite -> {
            if (!isShowing() || !area.isEditable() || revision != before) return;
            if (overwrite && !ResizableOptionPane.confirm(this, "Replace the existing text file?",
                    "Save Text File", "Replace", JOptionPane.WARNING_MESSAGE)) return;
            if (!area.isEditable() || revision != before) return;
            runFileOperation("Save text file", () -> {
                SnippetFiles.save(file, contents, encoding, overwrite);
                return null;
            }, ignored -> {});
        });
    }

    private <T> void runFileOperation(String operation, Callable<T> work, Consumer<T> finished) {
        tools.setEnabled(false);
        new SwingWorker<T, Void>() {
            @Override protected T doInBackground() throws Exception { return work.call(); }

            @Override protected void done() {
                tools.setEnabled(true);
                try {
                    finished.accept(get());
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    problem(operation, "FILE_INTERRUPTED", "The file operation was interrupted. Try again.");
                } catch (ExecutionException failure) {
                    switch (failure.getCause()) {
                        case SnippetFiles.BomConflict bom -> problem(operation, "TEXT_BOM_CONFLICT",
                                "The file uses " + bom.detected().name() + ". Choose that encoding and try again.");
                        case CharacterCodingException ignored -> problem(operation, "TEXT_ENCODING",
                                "This text cannot be read or written with the selected encoding. Choose another encoding.");
                        case java.nio.file.FileAlreadyExistsException ignored -> problem(operation, "FILE_EXISTS",
                                "A file already exists at the destination. Choose another name or confirm replacement.");
                        default -> problem(operation, "TEXT_FILE_IO", "Check the file location and permissions, then try again.");
                    }
                }
            }
        }.execute();
    }

    private void problem(String operation, String reason, String guidance) {
        String message = OperationDiagnostics.report(LoggerFactory.getLogger(SnippetEditor.class), operation, reason, guidance);
        if (isShowing()) ResizableOptionPane.showMessageDialog(this, HelpSurfaces.problem(this, message, reason), operation, JOptionPane.WARNING_MESSAGE);
    }

    int baselineForLine(int line) throws BadLocationException {
        return (int) Math.round(area.modelToView2D(lineStart(line)).getY()) + area.getFontMetrics(area.getFont()).getAscent();
    }

    private final class LineNumbers extends JComponent {
        private static final long serialVersionUID = 1L;
        @Override
        public Dimension getPreferredSize() {
            var metrics = area.getFontMetrics(area.getFont());
            int digits = Integer.toString(area.getLineCount()).length();
            return new Dimension(digits * metrics.charWidth('0') + 12, area.getPreferredSize().height);
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            if (area.getWidth() == 0 || area.getHeight() == 0) return;
            var clip = graphics.getClipBounds();
            if (clip == null) clip = new java.awt.Rectangle(0, 0, getWidth(), getHeight());
            graphics.setColor(UIManager.getColor("Panel.background"));
            graphics.fillRect(clip.x, clip.y, clip.width, clip.height);
            graphics.setColor(UIManager.getColor("Label.foreground"));
            graphics.setFont(area.getFont());
            int first = document.lineAt(area.viewToModel2D(new Point(0, clip.y)));
            try {
                for (int line = first; line < area.getLineCount(); line++) {
                    int baseline = baselineForLine(line);
                    if (baseline - graphics.getFontMetrics().getAscent() >= clip.y + clip.height) break;
                    String number = Integer.toString(line + 1);
                    graphics.drawString(number, getWidth() - 6 - graphics.getFontMetrics().stringWidth(number), baseline);
                }
            } catch (BadLocationException staleLayout) {
                // A subsequent layout repaints the gutter using the current document.
            }
        }
    }

    private final class SnippetTransfer extends TransferHandler {
        private static final long serialVersionUID = 1L;
        @Override public int getSourceActions(JComponent component) {
            return area.isEditable() ? COPY_OR_MOVE : COPY;
        }

        @Override protected Transferable createTransferable(JComponent component) {
            int start = area.getSelectionStart();
            int length = area.getSelectionEnd() - start;
            return length == 0 ? null : new StringSelection(document.exactText(start, length));
        }

        @Override protected void exportDone(JComponent component, Transferable data, int action) {
            if (action == MOVE && area.isEditable()) area.replaceSelection("");
        }

        @Override public boolean canImport(TransferSupport support) {
            return area.isEditable() && !support.isDrop() && support.isDataFlavorSupported(DataFlavor.stringFlavor);
        }

        @Override public boolean importData(TransferSupport support) {
            if (!canImport(support)) return false;
            try {
                var text = (String) support.getTransferable().getTransferData(DataFlavor.stringFlavor);
                int start = area.getSelectionStart();
                int end = area.getSelectionEnd();
                int previousLength = document.getLength();
                document.replaceExact(start, end - start, text);
                area.setCaretPosition(end + document.getLength() - previousLength);
                return true;
            } catch (UnsupportedFlavorException | IOException failure) {
                problem("Paste into editor", "CLIPBOARD_UNAVAILABLE", "Copy the text again and retry.");
                return false;
            }
        }
    }
}
