package cz.auderis.audatty.app.gui.diagnostics;

import cz.auderis.audatty.app.gui.HelpSurfaces;
import cz.auderis.audatty.app.diagnostics.RawCommunicationCaptureBuffer;
import cz.auderis.audatty.app.diagnostics.RawCommunicationCaptureListener;
import cz.auderis.audatty.app.diagnostics.RawCommunicationDumpFormatter;
import cz.auderis.audatty.app.diagnostics.RawCommunicationPacket;
import cz.auderis.audatty.app.diagnostics.RawCommunicationPacketKind;
import net.miginfocom.swing.MigLayout;

import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextPane;
import javax.swing.SwingUtilities;
import javax.swing.WindowConstants;
import javax.swing.text.BadLocationException;
import javax.swing.text.AttributeSet;
import javax.swing.text.DefaultCaret;
import javax.swing.text.DefaultStyledDocument;
import javax.swing.text.Style;
import javax.swing.text.StyleConstants;
import javax.swing.text.StyleContext;
import javax.swing.text.StyledDocument;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Point;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.ArrayDeque;

/**
 * Shows a modeless live hex dump of raw bytes exchanged by one terminal session.
 */
public final class LiveCommunicationDialog extends JDialog {

    private static final long serialVersionUID = 1L;
    private static final int DEFAULT_COLUMNS = 92;
    private static final int DEFAULT_ROWS = 28;
    private static final int MAX_RENDERED_CHARS = 256_000;
    private static final int BYTES_PER_TURN = 1_024;

    private final transient RawCommunicationCaptureBuffer captureBuffer;
    private final transient RawCommunicationDumpFormatter formatter;
    private final transient RawCommunicationCaptureListener captureListener;
    private final JTextPane outputPane;
    private final JScrollPane scrollPane;
    private final JButton resume = new JButton("Resume Live");
    private final JLabel readingStatus = new JLabel("Following live");
    private final transient Object refreshLock = new Object();
    private final transient ArrayDeque<Integer> renderedLengths = new ArrayDeque<>();
    private long nextSequence = 1;
    private int nextOffset;
    private boolean refreshScheduled;
    private boolean disposed;
    private boolean listening;
    private boolean following = true;
    private boolean adjustingView;
    private boolean tailQueued;
    private boolean readPositionEvicted;
    private int previousScrollValue;

    /**
     * Creates a live communication diagnostics window for one session.
     */
    public LiveCommunicationDialog(JFrame owner, String sessionTitle, RawCommunicationCaptureBuffer captureBuffer, Font font) {
        super(owner, "Live Communication - " + sessionTitle, false);
        this.captureBuffer = captureBuffer;
        this.formatter = new RawCommunicationDumpFormatter();
        this.captureListener = this::appendPacketLater;
        this.outputPane = new JTextPane();
        // Styled text usually resolves a font by name. Keep the actual bundled Font object.
        outputPane.setStyledDocument(new DefaultStyledDocument() {
            @Override public Font getFont(AttributeSet attributes) {
                return outputPane.getFont();
            }
        });
        setFixedWidthFont(font);
        this.scrollPane = new JScrollPane(outputPane);
        setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        setContentPane(contentPanel());
        HelpSurfaces.attach(this, "diagnostics.live");
        pack();
        setLocationRelativeTo(owner);
        installListenerLifecycle();
        installReadingControls();
    }

    private JPanel contentPanel() {
        final JPanel panel = new JPanel(new MigLayout("insets 8, fill", "[grow,fill]", "[grow,fill][]"));
        outputPane.setEditable(false);
        registerStyles(outputPane.getStyledDocument());
        ((DefaultCaret) outputPane.getCaret()).setUpdatePolicy(DefaultCaret.NEVER_UPDATE);
        final Font outputFont = outputPane.getFont();
        final java.awt.FontMetrics fontMetrics = outputPane.getFontMetrics(outputFont);
        final int preferredWidth = fontMetrics.charWidth('W') * DEFAULT_COLUMNS;
        final int preferredHeight = fontMetrics.getHeight() * DEFAULT_ROWS;
        scrollPane.setPreferredSize(new Dimension(preferredWidth, preferredHeight));
        panel.add(scrollPane, "grow, wrap");

        final JPanel buttons = new JPanel(new MigLayout("insets 0, fillx", "[0,grow,fill][][]", ""));
        final JButton clear = new JButton("Clear View");
        clear.addActionListener(event -> clearView());
        resume.addActionListener(event -> resumeLive());
        resume.setEnabled(false);
        buttons.add(readingStatus, "growx");
        buttons.add(resume);
        buttons.add(clear);
        panel.add(buttons, "growx");
        return panel;
    }

    private void installListenerLifecycle() {
        addComponentListener(new ComponentAdapter() {
            @Override public void componentShown(ComponentEvent event) { listen(true); }
            @Override public void componentHidden(ComponentEvent event) { listen(false); }
        });
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosed(WindowEvent event) {
                listen(false);
                synchronized (refreshLock) {
                    disposed = true;
                }
            }
        });
    }

    private void listen(boolean active) {
        synchronized (refreshLock) {
            if (disposed || listening == active) return;
            listening = active;
            if (active) captureBuffer.addListener(captureListener);
            else captureBuffer.removeListener(captureListener);
        }
        if (active) appendPacketLater(null);
    }

    private void installReadingControls() {
        outputPane.addCaretListener(event -> {
            if (!adjustingView && event.getDot() != event.getMark()) pause();
        });
        scrollPane.addMouseWheelListener(event -> {
            if (event.getWheelRotation() < 0 || !atTail()) pause();
        });
        var bar = scrollPane.getVerticalScrollBar();
        bar.addAdjustmentListener(event -> {
            boolean away = event.getValueIsAdjusting() || (!tailQueued && event.getValue() < previousScrollValue);
            previousScrollValue = event.getValue();
            if (!adjustingView && away && !atTail()) pause();
        });
    }

    private boolean atTail() {
        var bar = scrollPane.getVerticalScrollBar();
        return bar.getValue() + bar.getVisibleAmount() >= bar.getMaximum() - 2;
    }

    private void pause() {
        if (!following) return;
        following = false;
        updateReadingStatus();
    }

    public void setFixedWidthFont(Font font) {
        Font sized = font.deriveFont(12f);
        outputPane.setFont(sized);
        outputPane.getStyle(StyleContext.DEFAULT_STYLE).addAttribute(Font.class, sized);
    }

    public void resumeLive() {
        following = true;
        readPositionEvicted = false;
        updateReadingStatus();
        queueTail();
    }

    private void updateReadingStatus() {
        readingStatus.setText(readPositionEvicted ? "Earlier output is no longer retained."
                : following ? "Following live" : "Reading position paused");
        resume.setEnabled(!following);
    }

    private void queueTail() {
        if (tailQueued) return;
        tailQueued = true;
        SwingUtilities.invokeLater(() -> {
            adjustingView = true;
            try {
                if (following && isShowing()) {
                    outputPane.setCaretPosition(outputPane.getDocument().getLength());
                    var bar = scrollPane.getVerticalScrollBar();
                    bar.setValue(bar.getMaximum());
                }
            } finally {
                adjustingView = false;
                tailQueued = false;
            }
        });
    }

    private void appendPacketLater(RawCommunicationPacket packet) {
        synchronized (refreshLock) {
            if (!listening || disposed) {
                return;
            }
            if (!refreshScheduled) {
                refreshScheduled = true;
                SwingUtilities.invokeLater(this::drainOne);
            }
        }
    }

    private void drainOne() {
        RawCommunicationCaptureBuffer.Slice slice;
        synchronized (refreshLock) {
            slice = disposed || !listening || !isShowing() ? null : captureBuffer.read(nextSequence, nextOffset, BYTES_PER_TURN);
            if (slice == null) {
                refreshScheduled = false;
                return;
            }
            nextSequence = slice.nextSequence();
            nextOffset = slice.nextOffset();
        }
        appendPacket(slice.packet());
        SwingUtilities.invokeLater(this::drainOne);
    }

    private void clearView() {
        synchronized (refreshLock) {
            nextSequence = captureBuffer.endSequence();
            nextOffset = 0;
        }
        renderedLengths.clear();
        outputPane.setText("");
        resumeLive();
    }

    private void appendPacket(RawCommunicationPacket packet) {
        final StyledDocument document = outputPane.getStyledDocument();
        final String text = formatter.format(packet) + System.lineSeparator();
        try {
            final int documentEnd = document.getLength();
            final RawCommunicationPacketKind packetKind = packet.kind();
            final Style packetStyle = styleFor(document, packetKind);
            int remove = 0;
            while (documentEnd - remove + text.length() > MAX_RENDERED_CHARS && !renderedLengths.isEmpty()) {
                remove += renderedLengths.removeFirst();
            }
            var reading = !following && remove > 0 ? readingPosition() : null;
            adjustingView = true;
            try {
                if (remove > 0) document.remove(0, remove);
                document.insertString(document.getLength(), text, packetStyle);
                renderedLengths.addLast(text.length());
                if (reading != null) restoreReadingPosition(reading, remove);
                if (following) queueTail();
            } finally {
                adjustingView = false;
            }
        } catch (BadLocationException exception) {
            throw new IllegalStateException("Unable to append raw communication packet", exception);
        }
    }

    private record ReadingPosition(int offset, int x, int relativeY, int dot, int mark) { }

    private ReadingPosition readingPosition() throws BadLocationException {
        Point current = scrollPane.getViewport().getViewPosition();
        int offset = Math.max(0, outputPane.viewToModel2D(current));
        var line = outputPane.modelToView2D(offset);
        var caret = outputPane.getCaret();
        return new ReadingPosition(offset, current.x, line == null ? 0 : current.y - (int) line.getY(),
                caret.getDot(), caret.getMark());
    }

    private void restoreReadingPosition(ReadingPosition saved, int removed) throws BadLocationException {
        var caret = outputPane.getCaret();
        caret.setDot(Math.max(0, saved.mark() - removed));
        caret.moveDot(Math.max(0, saved.dot() - removed));
        boolean evicted = saved.offset() < removed;
        var line = outputPane.modelToView2D(Math.max(0, saved.offset() - removed));
        int y = evicted || line == null ? 0 : Math.max(0, (int) line.getY() + saved.relativeY());
        scrollPane.getViewport().setViewPosition(new Point(saved.x(), y));
        if (evicted && !readPositionEvicted) {
            readPositionEvicted = true;
            updateReadingStatus();
        }
    }

    private void registerStyles(StyledDocument document) {
        configureStyle(document, RawCommunicationPacketKind.INCOMING_DISPLAYED, Color.BLACK);
        configureStyle(document, RawCommunicationPacketKind.INCOMING_HIDDEN, Color.GRAY);
        configureStyle(document, RawCommunicationPacketKind.OUTGOING_KEYBOARD, new Color(190, 35, 35));
        configureStyle(document, RawCommunicationPacketKind.OUTGOING_MOUSE, new Color(170, 35, 170));
        configureStyle(document, RawCommunicationPacketKind.OUTGOING_OTHER, Color.GRAY);
        configureStyle(document, RawCommunicationPacketKind.OUTGOING_SENSITIVE, Color.GRAY);
    }

    private void configureStyle(StyledDocument document, RawCommunicationPacketKind kind, Color color) {
        final Style style = document.addStyle(kind.name(), null);
        StyleConstants.setForeground(style, color);
    }

    private Style styleFor(StyledDocument document, RawCommunicationPacketKind kind) {
        return document.getStyle(kind.name());
    }
}
