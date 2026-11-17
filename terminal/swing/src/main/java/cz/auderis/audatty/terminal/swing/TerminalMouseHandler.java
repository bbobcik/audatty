package cz.auderis.audatty.terminal.swing;

import cz.auderis.audatty.terminal.core.TerminalMouseTrackingMode;
import cz.auderis.audatty.terminal.core.TerminalScreen;
import lombok.extern.slf4j.Slf4j;
import javax.swing.Action;
import java.awt.Cursor;
import java.awt.FontMetrics;
import java.awt.datatransfer.DataFlavor;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.util.Optional;
import java.util.function.Supplier;

/** Owns local mouse selection, hyperlinks, and remote mouse reporting. */
@Slf4j
final class TerminalMouseHandler {
    private static final int WHEEL_SCROLL_LINES = 3;
    private final TerminalPanel panel;
    private final TerminalScreen screen;
    private final TerminalSelection selection;
    private final TerminalInputEncoder inputEncoder;
    private final TerminalMouseEncoder mouseEncoder = new TerminalMouseEncoder();
    private TerminalHyperlinkActivationHandler hyperlinkActivationHandler = TerminalHyperlinkActivationHandler.IGNORE;
    private Runnable captureRequestHandler;
    private Supplier<Action> contextMenuAction;
    private java.awt.Point pointerLocation;
    private int pointerModifiers;

    TerminalMouseHandler(TerminalPanel panel, TerminalScreen screen, TerminalSelection selection, TerminalInputEncoder inputEncoder) {
        this.panel = panel;
        this.screen = screen;
        this.selection = selection;
        this.inputEncoder = inputEncoder;
    }

    void setCaptureRequestHandler(Runnable handler) { captureRequestHandler = handler; }
    void setContextMenuAction(Supplier<Action> action) { contextMenuAction = action; }
    void updateLinkCursorForModifiers(int modifiers) { updateLinkCursor(pointerLocation, modifiers); }
    void refreshLinkCursorIfNeeded() {
        if (pointerLocation != null && isLinkModifier(pointerModifiers)) refreshLinkCursor();
    }

    void install() {
        panel.addMouseListener(new MouseAdapter() {

            /**
             * {@inheritDoc}
             */
            @Override
            public void mousePressed(MouseEvent event) {
                if (javax.swing.SwingUtilities.isLeftMouseButton(event)) panel.requestFocusInWindow();
                if (emitMouseEvent(event)) return;
                if (!javax.swing.SwingUtilities.isLeftMouseButton(event)) {
                    showLocalPopup(event);
                    return;
                }
                if (activateHyperlink(event)) return;
                TerminalPoint point = terminalPoint(event);
                selection.begin(point.column(), panel.viewTopLine() + point.row(), event.isAltDown(), event.getClickCount());
                panel.repaint();
            }

            /**
             * {@inheritDoc}
             */
            @Override
            public void mouseReleased(MouseEvent event) {

                /**
                 * {@inheritDoc}
                 */
                if (emitMouseEvent(event)) return;
                if (!javax.swing.SwingUtilities.isLeftMouseButton(event)) {
                    showLocalPopup(event);
                    return;
                }
                TerminalPoint point = terminalPoint(event);
                if (!selection.finish(point.column(), panel.viewTopLine() + point.row(), event.getClickCount())) return;
                panel.repaint();
            }

            @Override public void mouseExited(MouseEvent event) {
                updateLinkCursor(null, 0);
            }
        });
        panel.addMouseMotionListener(new MouseAdapter() {
            @Override
            public void mouseDragged(MouseEvent event) {
                if (emitMouseEvent(event)) return;
                TerminalPoint point = terminalPoint(event);
                if (!selection.drag(point.column(), panel.viewTopLine() + point.row())) return;
                panel.repaint();
            }

            /**
             * {@inheritDoc}
             */
            @Override
            public void mouseMoved(MouseEvent event) {

                /**
                 * {@inheritDoc}
                 */
                emitMouseEvent(event);
                updateLinkCursor(event.getPoint(), event.getModifiersEx());
            }
        });
        panel.addMouseWheelListener(this::handleMouseWheel);
    }

    public void setHyperlinkActivationHandler(TerminalHyperlinkActivationHandler hyperlinkActivationHandler) {
        this.hyperlinkActivationHandler = hyperlinkActivationHandler == null
                ? TerminalHyperlinkActivationHandler.IGNORE
                : hyperlinkActivationHandler;
        log.debug("Terminal hyperlink activation handler configured handler={}",
                this.hyperlinkActivationHandler.getClass()
                                               .getName());
    }

    /**
     * Routes wheel input to mouse reporting, alternate scroll mode, or local
     * scrollback viewing, in that order.
     */
    private void handleMouseWheel(MouseWheelEvent event) {
        if (emitMouseEvent(event)) {
            return;
        }
        final int rotation = event.getWheelRotation();
        if (rotation == 0) {
            return;
        }
        if (screen.alternateScreen()) {
            if (panel.inputMode().mouseAllowed() && screen.alternateScrollMode() && screen.mouseTrackingMode() == TerminalMouseTrackingMode.NONE) {
                final int keyCode = rotation < 0 ? KeyEvent.VK_UP : KeyEvent.VK_DOWN;
                final int presses = Math.abs(rotation) * WHEEL_SCROLL_LINES;
                inputEncoder.encodePressedKey(keyCode, 0, screen.applicationCursorKeys(), screen.applicationKeypad())
                            .ifPresent(bytes -> {
                                for (int press = 0; press < presses; press++) {
                                    panel.emitInput(TerminalInputSource.MOUSE, bytes);
                                }
                            });
            }
            return;
        }
        panel.scrollViewBy(-rotation * WHEEL_SCROLL_LINES);
    }

    private boolean emitMouseEvent(MouseEvent event) {
        if (!panel.inputMode().mouseAllowed() || event.isShiftDown()) {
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
            panel.emitInput(TerminalInputSource.MOUSE, bytes);
        });
        return encoded.isPresent();
    }

    private boolean activateHyperlink(MouseEvent event) {
        if (event.getButton() != MouseEvent.BUTTON1 || event.getClickCount() != 1
                || !isLinkModifier(event.getModifiersEx())) return false;
        return linkAt(event.getPoint()).filter(hyperlinkActivationHandler::activate).isPresent();
    }

    private void showLocalPopup(MouseEvent event) {
        if (!event.isPopupTrigger()) return;
        if (panel.isShowing()) localPopupAt(event.getPoint()).show(panel, event.getX(), event.getY());
        event.consume();
    }

    javax.swing.JPopupMenu localPopupAt(java.awt.Point point) {
        var menu = new javax.swing.JPopupMenu();
        boolean hasSelection = selection.hasAny();
        var copy = new javax.swing.JMenuItem(hasSelection ? "Copy Selection" : "Copy Visible Text");
        copy.setEnabled(hasSelection ? !panel.selectedText().isEmpty() : !panel.visibleText().isBlank());
        copy.addActionListener(action -> panel.copyVisibleTextToClipboard());
        menu.add(copy);
        if (captureRequestHandler != null) {
            var capture = new javax.swing.JMenuItem("Use capture");
            capture.addActionListener(action -> captureRequestHandler.run());
            menu.add(capture);
        }
        var paste = new javax.swing.JMenuItem("Paste");
        boolean ready = panel.pasteTargetGuard.get().getAsBoolean();
        boolean deviceAvailable = panel.inputMode().keyboardAllowed() || panel.inputMode().mouseAllowed();
        paste.setEnabled(ready && deviceAvailable && hasClipboardText());
        if (!paste.isEnabled()) {
            paste.setToolTipText(!ready ? "Open or reconnect the session to paste."
                    : !deviceAvailable ? "Enable keyboard or mouse input using the session input menu."
                    : "Copy text to the clipboard to paste it here.");
        }
        paste.addActionListener(action -> panel.pasteClipboardText());
        menu.add(paste);
        linkAt(point).ifPresent(activation ->
                menu.add(new javax.swing.JMenuItem("Open Link…")).addActionListener(action -> hyperlinkActivationHandler.activate(activation)));
        if (contextMenuAction != null) {
            menu.addSeparator();
            menu.add(contextMenuAction.get());
        }
        return menu;
    }

    private boolean hasClipboardText() {
        try {
            return panel.clipboard().isDataFlavorAvailable(DataFlavor.stringFlavor);
        } catch (IllegalStateException | java.awt.HeadlessException unavailable) {
            return false;
        }
    }

    private void updateLinkCursor(java.awt.Point pointer, int modifiers) {
        pointerLocation = pointer;
        pointerModifiers = modifiers;
        refreshLinkCursor();
    }

    private void refreshLinkCursor() {
        boolean localMouse = screen.mouseTrackingMode() == TerminalMouseTrackingMode.NONE
                || (pointerModifiers & KeyEvent.SHIFT_DOWN_MASK) != 0;
        boolean link = localMouse && pointerLocation != null && isLinkModifier(pointerModifiers)
                && linkAt(pointerLocation).isPresent();
        int cursor = link ? Cursor.HAND_CURSOR : Cursor.DEFAULT_CURSOR;
        if (panel.getCursor().getType() != cursor) panel.setCursor(Cursor.getPredefinedCursor(cursor));
    }

    private static boolean isLinkModifier(int modifiers) {
        return (modifiers & (KeyEvent.CTRL_DOWN_MASK | KeyEvent.ALT_DOWN_MASK | KeyEvent.ALT_GRAPH_DOWN_MASK | KeyEvent.META_DOWN_MASK))
                == KeyEvent.CTRL_DOWN_MASK;
    }

    private Optional<TerminalHyperlinkActivation> linkAt(java.awt.Point position) {
        var point = visibleCell(position);
        if (point == null) return Optional.empty();
        long top = panel.viewTopLine();
        long line = top + point.row();
        var cell = screen.lineCellAt(point.column(), line);
        var link = cell.hyperlink();
        if (link == null) return Optional.empty();
        long epoch = screen.captureEpoch();
        return Optional.of(new TerminalHyperlinkActivation(link.uri(), link.id(), point.column(), point.row(),
                () -> screen.captureEpoch() == epoch && panel.viewTopLine() == top && point.equals(visibleCell(position))
                        && screen.lineCellAt(point.column(), line) == cell));
    }

    private TerminalPoint visibleCell(java.awt.Point position) {
        int border = panel.contentInset();
        var metrics = panel.getFontMetrics(panel.getFont());
        int x = position.x - border;
        int y = position.y - border;
        if (x < 0 || y < 0 || position.x >= panel.contentAreaWidth() - border || position.y >= panel.getHeight() - border) return null;
        int column = x / Math.max(1, metrics.charWidth('W'));
        int row = y / Math.max(1, metrics.getHeight());
        return column < screen.size().columns() && row < screen.size().rows() ? new TerminalPoint(column, row) : null;
    }

    /**
     * Coordinates the terminal point helper behavior for the surrounding workflow.
     */
    private TerminalPoint terminalPoint(MouseEvent event) {
        FontMetrics metrics = panel.getFontMetrics(panel.getFont());
        int cellWidth = Math.max(1, metrics.charWidth('W'));
        int cellHeight = Math.max(1, metrics.getHeight());
        int border = panel.contentInset();
        final int rawColumn = (event.getX() - border) / cellWidth;
        final int maxColumn = screen.size()
                                    .columns() - 1;
        int column = Math.clamp(rawColumn, 0, maxColumn);
        final int rawRow = (event.getY() - border) / cellHeight;
        final int maxRow = screen.size()
                                 .rows() - 1;
        int row = Math.clamp(rawRow, 0, maxRow);
        return new TerminalPoint(column, row);
    }
}
