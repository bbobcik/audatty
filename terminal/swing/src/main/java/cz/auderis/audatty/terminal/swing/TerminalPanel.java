package cz.auderis.audatty.terminal.swing;

import com.google.inject.Inject;
import cz.auderis.audatty.terminal.core.TerminalCell;
import cz.auderis.audatty.terminal.core.TerminalColor;
import cz.auderis.audatty.terminal.core.TerminalParser;
import cz.auderis.audatty.terminal.core.TerminalScreen;
import cz.auderis.audatty.terminal.core.TerminalSize;
import cz.auderis.audatty.terminal.core.TerminalTextStyle;
import cz.auderis.audatty.terminal.core.TerminalMouseTrackingMode;
import lombok.extern.slf4j.Slf4j;

import javax.swing.JComponent;
import javax.swing.KeyStroke;
import javax.swing.Timer;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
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
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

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
    private final transient TerminalMouseEncoder mouseEncoder;
    private final transient TerminalScreen screen;
    private transient volatile TerminalSize lastReportedSize;
    private transient TerminalPanelPreferences preferences;
    private transient TerminalPasteConfirmation pasteConfirmation;
    private transient SelectionPoint selectionAnchor;
    private transient SelectionPoint selectionEnd;
    private transient boolean specialKeysSentToServer;
    private transient List<Consumer<Boolean>> specialKeyModeListeners;
    private transient Timer resizeNotificationTimer;

    @Inject
    public TerminalPanel() {
        this(new TerminalScreen(new TerminalSize(DEFAULT_COLUMNS, DEFAULT_ROWS), DEFAULT_SCROLLBACK));
    }

    public TerminalPanel(TerminalScreen screen) {
        this.screen = screen;
        this.parser = new TerminalParser(screen);
        this.mouseEncoder = new TerminalMouseEncoder();
        this.inputEncoder = new TerminalInputEncoder();
        this.inputListeners = new ArrayList<>();
        this.sizeListeners = new ArrayList<>();
        this.lastReportedSize = screen.size();
        this.preferences = TerminalPanelPreferences.defaults();
        this.pasteConfirmation = ignored -> true;
        this.specialKeysSentToServer = true;
        this.specialKeyModeListeners = new ArrayList<>();
        this.resizeNotificationTimer = new Timer(120, event -> notifyTerminalSizeListeners());
        this.resizeNotificationTimer.setRepeats(false);
        setFocusable(true);
        setFocusTraversalKeysEnabled(false);
        setOpaque(true);
        applyPreferences(preferences);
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
        int border = outerBorderSize();
        int contentWidth = Math.max(1, getWidth() - border * 2);
        int contentHeight = Math.max(1, getHeight() - border * 2);
        int columns = Math.max(1, contentWidth / Math.max(1, metrics.charWidth('W')));
        int rows = Math.max(1, contentHeight / Math.max(1, metrics.getHeight()));
        return new TerminalSize(columns, rows);
    }

    public TerminalSize currentTerminalSize() {
        refreshTerminalSize();
        return lastReportedSize;
    }

    public boolean alternateScreen() {
        return screen.alternateScreen();
    }

    public boolean bracketedPaste() {
        return screen.bracketedPaste();
    }

    public void applyPreferences(TerminalPanelPreferences preferences) {
        this.preferences = preferences == null ? TerminalPanelPreferences.defaults() : preferences;
        setFont(new Font(this.preferences.fontFamily(), Font.PLAIN, this.preferences.fontSize()));
        setForeground(this.preferences.theme().foreground());
        setBackground(this.preferences.theme().background());
        setBorder(null);
        updatePreferredTerminalSize();
        refreshTerminalSize();
        revalidate();
        repaintImmediately();
    }

    public TerminalPanelPreferences preferences() {
        return preferences;
    }

    public void setPasteConfirmation(TerminalPasteConfirmation pasteConfirmation) {
        this.pasteConfirmation = pasteConfirmation == null ? ignored -> true : pasteConfirmation;
    }

    public boolean specialKeysSentToServer() {
        return specialKeysSentToServer;
    }

    public void setSpecialKeysSentToServer(boolean specialKeysSentToServer) {
        if (this.specialKeysSentToServer == specialKeysSentToServer) {
            return;
        }
        this.specialKeysSentToServer = specialKeysSentToServer;
        specialKeyModeListeners.forEach(listener -> listener.accept(specialKeysSentToServer));
    }

    public void addSpecialKeyModeListener(Consumer<Boolean> listener) {
        specialKeyModeListeners.add(listener);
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
        String text = selectedText();
        if (text.isEmpty()) {
            text = visibleText();
        }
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
                emitPasteText(text);
            }
        } catch (UnsupportedFlavorException | IOException exception) {
            log.warn("Terminal paste failed", exception);
        }
    }

    public boolean emitPasteText(String text) {
        if (text == null || text.isEmpty()) {
            return false;
        }
        if (isMultiline(text)) {
            if (preferences.pastePolicy() == TerminalPastePolicy.REJECT_MULTILINE) {
                log.info("Terminal multiline paste rejected by policy characters={} lines={}", text.length(), lineCount(text));
                return false;
            }
            if (preferences.pastePolicy() == TerminalPastePolicy.CONFIRM_MULTILINE && !pasteConfirmation.confirmMultilinePaste(text)) {
                log.info("Terminal multiline paste cancelled characters={} lines={}", text.length(), lineCount(text));
                return false;
            }
        }
        log.info("Terminal paste requested characters={} lines={} bracketed={}", text.length(), lineCount(text), screen.bracketedPaste());
        emitInput(inputEncoder.encodePaste(text, screen.bracketedPaste()));
        return true;
    }

    public String selectedText() {
        if (selectionAnchor == null || selectionEnd == null) {
            return "";
        }
        SelectionPoint start = Comparator.<SelectionPoint>comparingInt(SelectionPoint::row)
                .thenComparingInt(SelectionPoint::column)
                .compare(selectionAnchor, selectionEnd) <= 0 ? selectionAnchor : selectionEnd;
        SelectionPoint end = start == selectionAnchor ? selectionEnd : selectionAnchor;
        StringBuilder result = new StringBuilder();
        for (int row = start.row(); row <= end.row(); row++) {
            int from = row == start.row() ? start.column() : 0;
            int to = row == end.row() ? end.column() : screen.size().columns() - 1;
            if (row > start.row()) {
                result.append(System.lineSeparator());
            }
            result.append(screen.lineText(row, from, to));
        }
        return result.toString().stripTrailing();
    }

    public void clearSelection() {
        selectionAnchor = null;
        selectionEnd = null;
        repaint();
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        Graphics2D graphics2d = (Graphics2D) graphics.create();
        try {
            graphics2d.setColor(getBackground());
            graphics2d.fillRect(0, 0, getWidth(), getHeight());
            applyFontRendering(graphics2d);
            FontMetrics metrics = graphics2d.getFontMetrics(getFont());
            int cellWidth = Math.max(1, metrics.charWidth('W'));
            int cellHeight = Math.max(1, metrics.getHeight());
            int baselineOffset = metrics.getAscent();
            int border = outerBorderSize();
            for (int row = 0; row < screen.size().rows(); row++) {
                for (int column = 0; column < screen.size().columns(); column++) {
                    paintCell(graphics2d, metrics, cellWidth, cellHeight, baselineOffset, border, column, row);
                }
            }
            paintTint(graphics2d, border);
            paintCursor(graphics2d, cellWidth, cellHeight, border);
            paintOuterBorder(graphics2d);
        } finally {
            graphics2d.dispose();
        }
    }

    private void applyFontRendering(Graphics2D graphics) {
        switch (preferences.fontRendering()) {
            case NORMAL -> graphics.setRenderingHint(
                    RenderingHints.KEY_TEXT_ANTIALIASING,
                    RenderingHints.VALUE_TEXT_ANTIALIAS_OFF);
            case ANTIALIAS -> graphics.setRenderingHint(
                    RenderingHints.KEY_TEXT_ANTIALIASING,
                    RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            case CLEAR_TYPE -> graphics.setRenderingHint(
                    RenderingHints.KEY_TEXT_ANTIALIASING,
                    RenderingHints.VALUE_TEXT_ANTIALIAS_LCD_HRGB);
        }
    }

    private void paintTint(Graphics2D graphics, int border) {
        if (preferences.tintColor() == null || preferences.tintStrength() <= 0) {
            return;
        }
        Color tint = preferences.tintColor();
        int alpha = Math.clamp((int) Math.round(90.0 * preferences.tintStrength() / 100.0), 0, 90);
        graphics.setColor(new Color(tint.getRed(), tint.getGreen(), tint.getBlue(), alpha));
        graphics.fillRect(border, border, Math.max(0, getWidth() - border * 2), Math.max(0, getHeight() - border * 2));
    }

    private void paintOuterBorder(Graphics2D graphics) {
        int border = outerBorderSize();
        if (border <= 0) {
            return;
        }
        graphics.setColor(preferences.borderColor());
        graphics.fillRect(0, 0, getWidth(), border);
        graphics.fillRect(0, Math.max(0, getHeight() - border), getWidth(), border);
        graphics.fillRect(0, 0, border, getHeight());
        graphics.fillRect(Math.max(0, getWidth() - border), 0, border, getHeight());
    }

    private void paintCell(
            Graphics2D graphics,
            FontMetrics metrics,
            int cellWidth,
            int cellHeight,
            int baselineOffset,
            int border,
            int column,
            int row
    ) {
        TerminalCell cell = screen.cellAt(column, row);
        if (cell.width() == 0) {
            return;
        }
        TerminalTextStyle style = cell.style();
        int x = border + column * cellWidth;
        int y = border + row * cellHeight;
        Color foreground = colorOf(style.foreground(), getForeground());
        Color background = colorOf(style.background(), getBackground());
        if (style.inverse()) {
            Color swap = foreground;
            foreground = background;
            background = swap;
        }
        if (isSelected(column, row)) {
            foreground = preferences.theme().selectionForeground();
            background = preferences.theme().selectionBackground();
        }
        graphics.setColor(background);
        graphics.fillRect(x, y, cellWidth * cell.width(), cellHeight);
        graphics.setColor(foreground);
        graphics.drawString(cell.text(), x, y + baselineOffset);
        if (style.underline()) {
            graphics.drawLine(x, y + baselineOffset + 1, x + Math.max(metrics.stringWidth(cell.text()), cellWidth * cell.width()), y + baselineOffset + 1);
        }
    }

    private void paintCursor(Graphics2D graphics, int cellWidth, int cellHeight, int border) {
        if (!screen.cursor().visible()) {
            return;
        }
        graphics.setColor(preferences.theme().cursor());
        int x = border + screen.cursor().column() * cellWidth;
        int y = border + screen.cursor().row() * cellHeight;
        switch (preferences.cursorStyle()) {
            case BLOCK -> graphics.drawRect(x, y, cellWidth - 1, cellHeight - 1);
            case UNDERLINE -> graphics.fillRect(x, y + cellHeight - 2, cellWidth, 2);
            case BAR -> graphics.fillRect(x, y, 2, cellHeight);
        }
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
                if (emitMouseEvent(event)) {
                    return;
                }
                SelectionPoint point = selectionPoint(event);
                if (event.getClickCount() >= 3) {
                    selectionAnchor = new SelectionPoint(0, point.row());
                    selectionEnd = new SelectionPoint(screen.size().columns() - 1, point.row());
                } else if (event.getClickCount() == 2) {
                    selectWord(point);
                } else {
                    selectionAnchor = point;
                    selectionEnd = point;
                }
                repaint();
            }

            @Override
            public void mouseReleased(MouseEvent event) {
                if (emitMouseEvent(event)) {
                    return;
                }
                selectionEnd = selectionPoint(event);
                repaint();
            }
        });
        addMouseMotionListener(new MouseAdapter() {
            @Override
            public void mouseDragged(MouseEvent event) {
                if (emitMouseEvent(event)) {
                    return;
                }
                selectionEnd = selectionPoint(event);
                repaint();
            }

            @Override
            public void mouseMoved(MouseEvent event) {
                emitMouseEvent(event);
            }
        });
        addMouseWheelListener(event -> emitMouseEvent(event));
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

    private boolean emitMouseEvent(MouseEvent event) {
        if (event.isShiftDown()) {
            return false;
        }
        if (screen.mouseTrackingMode() == TerminalMouseTrackingMode.NONE) {
            return false;
        }
        TerminalPoint point = terminalPoint(event);
        Optional<byte[]> encoded = mouseEncoder.encode(event, point, screen.mouseTrackingMode(), screen.sgrMouseMode());
        encoded.ifPresent(bytes -> {
            log.trace(
                    "Terminal mouse input emitted event={} column={} row={} mode={} sgr={} bytes={}",
                    event.getID(),
                    point.column(),
                    point.row(),
                    screen.mouseTrackingMode(),
                    screen.sgrMouseMode(),
                    bytes.length);
            emitInput(bytes);
        });
        return encoded.isPresent();
    }

    private void installResizeHandling() {
        addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent event) {
                refreshTerminalSize();
                repaintImmediately();
            }
        });
    }

    private void refreshTerminalSize() {
        TerminalSize size = estimateTerminalSize();
        if (!size.equals(lastReportedSize)) {
            lastReportedSize = size;
            screen.resize(size);
            clearSelection();
            log.info("Terminal resized columns={} rows={}", size.columns(), size.rows());
            resizeNotificationTimer.restart();
        }
    }

    private void notifyTerminalSizeListeners() {
        TerminalSize size = lastReportedSize;
        sizeListeners.forEach(listener -> listener.onTerminalSizeChanged(size));
    }

    private void updatePreferredTerminalSize() {
        FontMetrics metrics = getFontMetrics(getFont());
        int cellWidth = Math.max(1, metrics.charWidth('W'));
        int cellHeight = Math.max(1, metrics.getHeight());
        int border = outerBorderSize();
        setPreferredSize(new Dimension(DEFAULT_COLUMNS * cellWidth + border * 2, DEFAULT_ROWS * cellHeight + border * 2));
    }

    private void repaintImmediately() {
        repaint(0, 0, getWidth(), getHeight());
    }

    private void encodeAndEmit(KeyEvent event) {
        if (event.getID() == KeyEvent.KEY_PRESSED && isTerminalSpecialKey(event.getKeyCode())) {
            return;
        }
        if (event.getID() == KeyEvent.KEY_PRESSED && !specialKeysSentToServer && isTerminalControlKey(event)) {
            return;
        }
        inputEncoder.encode(event, screen.applicationCursorKeys(), screen.applicationKeypad()).ifPresent(bytes -> {
            log.trace(
                    "Terminal keyboard input emitted kind={} keyCode={} modifiers={} bytes={}",
                    inputKind(event),
                    event.getKeyCode(),
                    event.getModifiersEx(),
                    bytes.length);
            emitInput(bytes);
        });
    }

    @Override
    protected boolean processKeyBinding(KeyStroke keyStroke, KeyEvent event, int condition, boolean pressed) {
        if (pressed
                && condition == WHEN_FOCUSED
                && event.getID() == KeyEvent.KEY_PRESSED
                && isTerminalSpecialKey(event.getKeyCode())) {
            return handleTerminalSpecialKey(event.getKeyCode(), event.getModifiersEx());
        }
        return super.processKeyBinding(keyStroke, event, condition, pressed);
    }

    boolean handleTerminalSpecialKey(int keyCode, int modifiersEx) {
        if (!specialKeysSentToServer || !isTerminalSpecialKey(keyCode)) {
            return false;
        }
        inputEncoder.encodePressedKey(keyCode, modifiersEx, screen.applicationCursorKeys(), screen.applicationKeypad())
                .ifPresent(this::emitInput);
        return true;
    }

    private boolean isTerminalSpecialKey(int keyCode) {
        return switch (keyCode) {
            case KeyEvent.VK_ENTER,
                 KeyEvent.VK_BACK_SPACE,
                 KeyEvent.VK_TAB,
                 KeyEvent.VK_ESCAPE,
                 KeyEvent.VK_DELETE,
                 KeyEvent.VK_UP,
                 KeyEvent.VK_DOWN,
                 KeyEvent.VK_RIGHT,
                 KeyEvent.VK_LEFT,
                 KeyEvent.VK_HOME,
                 KeyEvent.VK_END,
                 KeyEvent.VK_PAGE_UP,
                 KeyEvent.VK_PAGE_DOWN -> true;
            default -> keyCode >= KeyEvent.VK_F1 && keyCode <= KeyEvent.VK_F12;
        };
    }

    private boolean isTerminalControlKey(KeyEvent event) {
        if ((event.getModifiersEx() & KeyEvent.CTRL_DOWN_MASK) == 0) {
            return false;
        }
        if ((event.getModifiersEx() & (KeyEvent.ALT_DOWN_MASK | KeyEvent.META_DOWN_MASK)) != 0) {
            return false;
        }
        int keyCode = event.getKeyCode();
        return (keyCode >= KeyEvent.VK_A && keyCode <= KeyEvent.VK_Z)
                || keyCode == KeyEvent.VK_OPEN_BRACKET
                || keyCode == KeyEvent.VK_BACK_SLASH
                || keyCode == KeyEvent.VK_CLOSE_BRACKET
                || keyCode == KeyEvent.VK_6
                || keyCode == KeyEvent.VK_MINUS
                || keyCode == KeyEvent.VK_SPACE;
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

    private boolean isMultiline(String text) {
        return text.indexOf('\n') >= 0 || text.indexOf('\r') >= 0;
    }

    private SelectionPoint selectionPoint(MouseEvent event) {
        TerminalPoint point = terminalPoint(event);
        return new SelectionPoint(point.column(), point.row());
    }

    private TerminalPoint terminalPoint(MouseEvent event) {
        FontMetrics metrics = getFontMetrics(getFont());
        int cellWidth = Math.max(1, metrics.charWidth('W'));
        int cellHeight = Math.max(1, metrics.getHeight());
        int border = outerBorderSize();
        int column = Math.clamp((event.getX() - border) / cellWidth, 0, screen.size().columns() - 1);
        int row = Math.clamp((event.getY() - border) / cellHeight, 0, screen.size().rows() - 1);
        return new TerminalPoint(column, row);
    }

    private int outerBorderSize() {
        return preferences.borderColor() == null ? 0 : preferences.borderSize();
    }

    private void selectWord(SelectionPoint point) {
        String line = screen.lineText(point.row());
        int start = Math.min(point.column(), line.length() - 1);
        if (start < 0 || Character.isWhitespace(line.charAt(start))) {
            selectionAnchor = point;
            selectionEnd = point;
            return;
        }
        int end = start;
        while (start > 0 && !Character.isWhitespace(line.charAt(start - 1))) {
            start--;
        }
        while (end + 1 < line.length() && !Character.isWhitespace(line.charAt(end + 1))) {
            end++;
        }
        selectionAnchor = new SelectionPoint(start, point.row());
        selectionEnd = new SelectionPoint(end, point.row());
    }

    private boolean isSelected(int column, int row) {
        if (selectionAnchor == null || selectionEnd == null) {
            return false;
        }
        SelectionPoint start = Comparator.<SelectionPoint>comparingInt(SelectionPoint::row)
                .thenComparingInt(SelectionPoint::column)
                .compare(selectionAnchor, selectionEnd) <= 0 ? selectionAnchor : selectionEnd;
        SelectionPoint end = start == selectionAnchor ? selectionEnd : selectionAnchor;
        if (row < start.row() || row > end.row()) {
            return false;
        }
        int from = row == start.row() ? start.column() : 0;
        int to = row == end.row() ? end.column() : screen.size().columns() - 1;
        return column >= from && column <= to;
    }

    private record SelectionPoint(int column, int row) {
    }
}
