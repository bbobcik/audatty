package cz.auderis.audatty.terminal.swing;

import cz.auderis.audatty.terminal.core.TerminalScreen;
import cz.auderis.audatty.terminal.core.TerminalTextMatch;
import lombok.extern.slf4j.Slf4j;
import javax.swing.JScrollBar;

/** Owns scrollback position and the component's scroll bar. */
@Slf4j
final class TerminalViewport {
    private final TerminalPanel panel;
    private final TerminalScreen screen;
    private final JScrollBar scrollBar;
    private int scrollOffset;
    private long observedScrolledLines;
    private boolean adjustingScrollBar;

    TerminalViewport(TerminalPanel panel, TerminalScreen screen) {
        this.panel = panel;
        this.screen = screen;
        scrollBar = new JScrollBar(JScrollBar.VERTICAL);
        scrollBar.setFocusable(false);
        scrollBar.addAdjustmentListener(event -> {
            if (!adjustingScrollBar) setScrollOffset(screen.scrollbackSize() - event.getValue());
        });
        panel.add(scrollBar);
        observedScrolledLines = screen.scrolledLineCount();
    }

    int scrollOffset() { return scrollOffset; }

    boolean revealTextMatch(TerminalTextMatch match, TerminalSelection selection) {
        long liveTop = screen.scrolledLineCount();
        if (screen.alternateScreen()
                || match.line() < liveTop - screen.scrollbackSize()
                || match.line() >= liveTop + screen.size().rows()
                || match.lastColumn() >= screen.size().columns()) {
            return false;
        }
        setScrollOffset((int) Math.max(0, liveTop - match.line()));
        selection.selectMatch(match);
        panel.repaint();
        return true;
    }

    void layout() {
        int width = scrollBarWidth();
        scrollBar.setBounds(Math.max(0, panel.getWidth() - width), 0, width, panel.getHeight());
    }

    void setScrollOffset(int offset) {
        final int maximum = screen.alternateScreen() ? 0 : screen.scrollbackSize();
        final int clamped = Math.clamp(offset, 0, maximum);
        if (clamped != scrollOffset) {
            scrollOffset = clamped;
            log.trace("Terminal view scrolled offset={} scrollback={}", scrollOffset, screen.scrollbackSize());
            panel.repaint();
        }
        synchronizeScrollBar();
    }

    /**
     * Keeps a scrolled-back view anchored on the same history lines while new
     * output scrolls the screen; a view at the bottom keeps following output.
     */
    void followOutputScroll() {
        final long scrolledLines = screen.scrolledLineCount();
        final long added = scrolledLines - observedScrolledLines;
        observedScrolledLines = scrolledLines;
        if (screen.alternateScreen()) {
            scrollOffset = 0;
        } else if (scrollOffset > 0 && added > 0) {
            scrollOffset = (int) Math.min((long) scrollOffset + added, screen.scrollbackSize());
        } else {
            scrollOffset = Math.min(scrollOffset, screen.scrollbackSize());
        }
        synchronizeScrollBar();
    }

    private void synchronizeScrollBar() {
        final int scrollback = screen.alternateScreen() ? 0 : screen.scrollbackSize();
        final int rows = screen.size()
                               .rows();
        adjustingScrollBar = true;
        try {
            scrollBar.setValues(scrollback - scrollOffset, rows, 0, scrollback + rows);
            scrollBar.setBlockIncrement(Math.max(1, rows - 1));
            scrollBar.setUnitIncrement(1);
        } finally {
            adjustingScrollBar = false;
        }
    }

    /**
     * Returns the absolute line number shown in the top viewport row.
     */
    long viewTopLine() {
        return screen.scrolledLineCount() - scrollOffset;
    }

    int scrollBarWidth() {
        return scrollBar.getPreferredSize().width;
    }

    int contentAreaWidth() {
        return Math.max(0, panel.getWidth() - scrollBarWidth());
    }

}
