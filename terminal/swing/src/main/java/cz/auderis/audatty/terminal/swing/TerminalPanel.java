package cz.auderis.audatty.terminal.swing;

import com.google.inject.Inject;
import cz.auderis.audatty.terminal.core.TerminalCell;
import cz.auderis.audatty.terminal.core.TerminalColor;
import cz.auderis.audatty.terminal.core.TerminalParser;
import cz.auderis.audatty.terminal.core.TerminalScreen;
import cz.auderis.audatty.terminal.core.TerminalSize;
import cz.auderis.audatty.terminal.core.TerminalTextStyle;
import lombok.extern.slf4j.Slf4j;

import javax.swing.JComponent;
import javax.swing.KeyStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Toolkit;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.StringSelection;
import java.awt.datatransfer.UnsupportedFlavorException;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

@Slf4j
public final class TerminalPanel extends JComponent {

    private static final long serialVersionUID = 1L;
    private static final int DEFAULT_COLUMNS = 80;
    private static final int DEFAULT_ROWS = 24;
    private static final int DEFAULT_SCROLLBACK = 1_000;

    private final transient TerminalInputEncoder inputEncoder;
    private final transient List<TerminalInputListener> inputListeners;
    private final transient List<TerminalSizeListener> sizeListeners;
    private final transient TerminalParser parser;
    private final transient TerminalScreen screen;
    private transient volatile TerminalSize lastReportedSize;

    @Inject
    public TerminalPanel() {
        this(new TerminalScreen(new TerminalSize(DEFAULT_COLUMNS, DEFAULT_ROWS), DEFAULT_SCROLLBACK));
    }

    public TerminalPanel(TerminalScreen screen) {
        this.screen = screen;
        this.parser = new TerminalParser(screen);
        this.inputEncoder = new TerminalInputEncoder();
        this.inputListeners = new ArrayList<>();
        this.sizeListeners = new ArrayList<>();
        this.lastReportedSize = screen.size();
        setFocusable(true);
        setOpaque(true);
        setBackground(Color.BLACK);
        setForeground(Color.LIGHT_GRAY);
        setFont(new Font(Font.MONOSPACED, Font.PLAIN, 14));
        setPreferredSize(new Dimension(DEFAULT_COLUMNS * 9, DEFAULT_ROWS * 17));
        installInputHandling();
        installResizeHandling();
    }

    public TerminalScreen screen() {
        return screen;
    }

    public void acceptOutput(byte[] bytes) {
        parser.accept(bytes);
        repaint();
    }

    public void addInputListener(TerminalInputListener listener) {
        inputListeners.add(listener);
    }

    public void addSizeListener(TerminalSizeListener listener) {
        sizeListeners.add(listener);
    }

    public TerminalSize estimateTerminalSize() {
        if (getWidth() <= 0 || getHeight() <= 0) {
            return lastReportedSize;
        }
        FontMetrics metrics = getFontMetrics(getFont());
        int columns = Math.max(1, getWidth() / Math.max(1, metrics.charWidth('W')));
        int rows = Math.max(1, getHeight() / Math.max(1, metrics.getHeight()));
        return new TerminalSize(columns, rows);
    }

    public TerminalSize currentTerminalSize() {
        return lastReportedSize;
    }

    public String visibleText() {
        StringBuilder result = new StringBuilder();
        for (int row = 0; row < screen.size().rows(); row++) {
            if (row > 0) {
                result.append(System.lineSeparator());
            }
            result.append(screen.lineText(row).stripTrailing());
        }
        return result.toString();
    }

    public void copyVisibleTextToClipboard() {
        String text = visibleText();
        log.info("Terminal copy requested characters={} lines={}", text.length(), lineCount(text));
        Toolkit.getDefaultToolkit()
                .getSystemClipboard()
                .setContents(new StringSelection(text), null);
    }

    public void pasteClipboardText() {
        try {
            Object value = Toolkit.getDefaultToolkit()
                    .getSystemClipboard()
                    .getData(DataFlavor.stringFlavor);
            if (value instanceof String text) {
                log.info("Terminal paste requested characters={} lines={}", text.length(), lineCount(text));
                emitInput(inputEncoder.encodePaste(text));
            }
        } catch (UnsupportedFlavorException | IOException exception) {
            log.warn("Terminal paste failed", exception);
        }
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        super.paintComponent(graphics);
        Graphics2D graphics2d = (Graphics2D) graphics.create();
        try {
            FontMetrics metrics = graphics2d.getFontMetrics(getFont());
            int cellWidth = Math.max(1, metrics.charWidth('W'));
            int cellHeight = Math.max(1, metrics.getHeight());
            int baselineOffset = metrics.getAscent();
            for (int row = 0; row < screen.size().rows(); row++) {
                for (int column = 0; column < screen.size().columns(); column++) {
                    paintCell(graphics2d, metrics, cellWidth, cellHeight, baselineOffset, column, row);
                }
            }
            paintCursor(graphics2d, cellWidth, cellHeight);
        } finally {
            graphics2d.dispose();
        }
    }

    private void paintCell(
            Graphics2D graphics,
            FontMetrics metrics,
            int cellWidth,
            int cellHeight,
            int baselineOffset,
            int column,
            int row
    ) {
        TerminalCell cell = screen.cellAt(column, row);
        TerminalTextStyle style = cell.style();
        int x = column * cellWidth;
        int y = row * cellHeight;
        Color foreground = colorOf(style.foreground(), getForeground());
        Color background = colorOf(style.background(), getBackground());
        if (style.inverse()) {
            Color swap = foreground;
            foreground = background;
            background = swap;
        }
        graphics.setColor(background);
        graphics.fillRect(x, y, cellWidth, cellHeight);
        graphics.setColor(foreground);
        graphics.drawString(String.valueOf(cell.character()), x, y + baselineOffset);
        if (style.underline()) {
            graphics.drawLine(x, y + baselineOffset + 1, x + metrics.charWidth(cell.character()), y + baselineOffset + 1);
        }
    }

    private void paintCursor(Graphics2D graphics, int cellWidth, int cellHeight) {
        if (!screen.cursor().visible()) {
            return;
        }
        graphics.setColor(new Color(220, 220, 220, 160));
        graphics.drawRect(screen.cursor().column() * cellWidth, screen.cursor().row() * cellHeight, cellWidth - 1, cellHeight - 1);
    }

    private Color colorOf(TerminalColor color, Color fallback) {
        return switch (color) {
            case TerminalColor.Default ignored -> fallback;
            case TerminalColor.Indexed indexed -> indexedColor(indexed.index(), fallback);
            case TerminalColor.Rgb rgb -> new Color(rgb.red(), rgb.green(), rgb.blue());
        };
    }

    private Color indexedColor(int index, Color fallback) {
        Color[] colors = {
                Color.BLACK,
                new Color(205, 49, 49),
                new Color(13, 188, 121),
                new Color(229, 229, 16),
                new Color(36, 114, 200),
                new Color(188, 63, 188),
                new Color(17, 168, 205),
                new Color(229, 229, 229),
                new Color(102, 102, 102),
                new Color(241, 76, 76),
                new Color(35, 209, 139),
                new Color(245, 245, 67),
                new Color(59, 142, 234),
                new Color(214, 112, 214),
                new Color(41, 184, 219),
                Color.WHITE
        };
        return index >= 0 && index < colors.length ? colors[index] : fallback;
    }

    private void installInputHandling() {
        addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent event) {
                requestFocusInWindow();
            }
        });
        addKeyListener(new KeyAdapter() {
            @Override
            public void keyTyped(KeyEvent event) {
                encodeAndEmit(event);
            }

            @Override
            public void keyPressed(KeyEvent event) {
                encodeAndEmit(event);
            }
        });
        getInputMap(WHEN_FOCUSED).put(KeyStroke.getKeyStroke("control C"), "copy-visible");
        getActionMap().put("copy-visible", new javax.swing.AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent event) {
                copyVisibleTextToClipboard();
            }
        });
        getInputMap(WHEN_FOCUSED).put(KeyStroke.getKeyStroke("control V"), "paste-clipboard");
        getActionMap().put("paste-clipboard", new javax.swing.AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent event) {
                pasteClipboardText();
            }
        });
    }

    private void installResizeHandling() {
        addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent event) {
                TerminalSize size = estimateTerminalSize();
                if (!size.equals(lastReportedSize)) {
                    lastReportedSize = size;
                    screen.resize(size);
                    log.info("Terminal resized columns={} rows={}", size.columns(), size.rows());
                    repaint();
                    sizeListeners.forEach(listener -> listener.onTerminalSizeChanged(size));
                }
            }
        });
    }

    private void encodeAndEmit(KeyEvent event) {
        inputEncoder.encode(event).ifPresent(bytes -> {
            log.trace(
                    "Terminal keyboard input emitted kind={} keyCode={} modifiers={} bytes={}",
                    inputKind(event),
                    event.getKeyCode(),
                    event.getModifiersEx(),
                    bytes.length);
            emitInput(bytes);
        });
    }

    private void emitInput(byte[] bytes) {
        byte[] copy = bytes.clone();
        inputListeners.forEach(listener -> listener.onInput(copy.clone()));
    }

    private String inputKind(KeyEvent event) {
        if (event.getID() == KeyEvent.KEY_TYPED) {
            return "printable";
        }
        return switch (event.getKeyCode()) {
            case KeyEvent.VK_ENTER -> "enter";
            case KeyEvent.VK_BACK_SPACE -> "backspace";
            case KeyEvent.VK_TAB -> "tab";
            case KeyEvent.VK_ESCAPE -> "escape";
            case KeyEvent.VK_DELETE -> "delete";
            case KeyEvent.VK_UP, KeyEvent.VK_DOWN, KeyEvent.VK_RIGHT, KeyEvent.VK_LEFT -> "arrow";
            case KeyEvent.VK_HOME, KeyEvent.VK_END, KeyEvent.VK_PAGE_UP, KeyEvent.VK_PAGE_DOWN -> "navigation";
            default -> "special";
        };
    }

    private int lineCount(String text) {
        if (text.isEmpty()) {
            return 0;
        }
        return (int) text.chars().filter(character -> character == '\n').count() + 1;
    }
}
