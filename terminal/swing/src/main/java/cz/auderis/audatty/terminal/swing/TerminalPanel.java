package cz.auderis.audatty.terminal.swing;

import com.google.inject.Inject;
import cz.auderis.audatty.terminal.core.DefaultTerminalParserPlugin;
import cz.auderis.audatty.terminal.core.TerminalColor;
import cz.auderis.audatty.terminal.core.TerminalCapture;
import cz.auderis.audatty.terminal.core.TerminalHostResponder;
import cz.auderis.audatty.terminal.core.TerminalParserOptions;
import cz.auderis.audatty.terminal.core.TerminalParserPlugin;
import cz.auderis.audatty.terminal.core.TerminalScreen;
import cz.auderis.audatty.terminal.core.TerminalSize;
import cz.auderis.audatty.terminal.core.TerminalMouseTrackingMode;
import cz.auderis.audatty.terminal.core.TerminalOperation;
import cz.auderis.audatty.terminal.core.TerminalOperationType;
import cz.auderis.audatty.terminal.core.TerminalSemanticEvent;
import cz.auderis.audatty.terminal.core.TerminalSemanticEventListener;
import cz.auderis.audatty.terminal.core.SnippetInstallSignal;
import cz.auderis.audatty.terminal.core.TerminalSemanticEventType;
import cz.auderis.audatty.terminal.core.TerminalStreamParser;
import cz.auderis.audatty.terminal.core.TerminalTextMatch;
import cz.auderis.audatty.terminal.core.paste.GenericTerminalPasteInspector;
import cz.auderis.audatty.terminal.core.paste.PasteInspectionAction;
import cz.auderis.audatty.terminal.core.paste.TerminalPasteInspector;
import lombok.extern.slf4j.Slf4j;

import javax.swing.Action;
import javax.swing.JComponent;
import javax.swing.KeyStroke;
import javax.swing.Timer;
import java.awt.Dimension;
import java.awt.EventQueue;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Toolkit;
import java.awt.datatransfer.Clipboard;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.StringSelection;
import java.awt.datatransfer.UnsupportedFlavorException;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * Swing terminal component that joins the terminal core model with user input,
 * painting, selection, hyperlinks, paste policy, and size reporting.
 * <p>
 * A panel owns a {@link TerminalScreen} and feeds incoming output bytes through
 * a parser created by a {@link TerminalParserPlugin}.
 * Parser mutations are rendered by {@link TerminalScreenPainter}; keyboard,
 * mouse, and paste gestures are encoded by {@link TerminalInputEncoder} and
 * {@link TerminalMouseEncoder} and emitted to registered
 * {@link TerminalInputListener}s.
 * The panel also emits semantic events to
 * observers, tracks focus and special-key presentation state, and coordinates
 * paste inspection with UI/policy extension points.
 */

@Slf4j
public final class TerminalPanel extends JComponent {

    private static final long serialVersionUID = 1L;
    private static final int DEFAULT_COLUMNS = 80;
    private static final int DEFAULT_ROWS = 24;
    private static final int DEFAULT_SCROLLBACK = 1_000;
    private static final int BELL_FLASH_MILLIS = 150;
    private static final int SYNCHRONIZED_OUTPUT_TIMEOUT_MILLIS = 2_000;

    private final transient TerminalInputEncoder inputEncoder;
    private final transient TerminalKeyboardHandler keyboard;
    private final transient TerminalMouseHandler mouse;
    private final transient TerminalViewport viewport;
    private final transient List<TerminalInputListener> inputListeners;
    private final transient List<TerminalSizeListener> sizeListeners;
    private final transient List<TerminalSemanticEventListener> semanticEventListeners;
    private transient java.util.function.Consumer<SnippetInstallSignal> installListener = ignored -> {};
    private transient java.util.function.Consumer<cz.auderis.audatty.terminal.core.SudoAskpassSignal> sudoListener = ignored -> {};
    private final transient List<TerminalPasteActivityListener> pasteActivityListeners;
    private final transient List<Consumer<Boolean>> focusStateListeners;
    private final transient TerminalParserPlugin parserPlugin;
    private transient TerminalStreamParser parser;
    private final transient TerminalScreen screen;
    private final transient Timer viewportResizeTimer;
    private final transient Timer synchronizedOutputRepaintTimer;
    private final transient Timer bellFlashTimer;
    private transient volatile TerminalSize terminalSize;
    private transient TerminalPanelPreferences preferences;
    private transient TerminalPasteInspector pasteInspector;
    private transient TerminalPasteReviewRequest.Reviewer pasteReviewer;
    transient Supplier<BooleanSupplier> pasteTargetGuard = () -> () -> true;
    private transient TerminalPastePolicyEvaluator pastePolicyEvaluator;
    private final transient TerminalSelection selection;
    private boolean viewportResizeSuspended;
    private transient boolean acceptedOutputDisplayed;
    private transient Clipboard clipboard;
    private final transient List<Consumer<String>> titleListeners;
    private final transient List<Runnable> bellListeners;
    private transient String title = "";
    private transient long bellFlashUntilNanos;

    @Inject
    public TerminalPanel() {
        this(defaultScreen());
    }

    private static TerminalScreen defaultScreen() {
        final TerminalSize defaultSize = new TerminalSize(DEFAULT_COLUMNS, DEFAULT_ROWS);
        return new TerminalScreen(defaultSize, DEFAULT_SCROLLBACK);
    }

    public TerminalPanel(TerminalScreen screen) {
        this(screen, new DefaultTerminalParserPlugin());
    }

    /**
     * Creates a terminal panel backed by the supplied screen and parser plugin.
     * Null parser plugins fall back to the default terminal-core parser.
     */
    public TerminalPanel(TerminalScreen screen, TerminalParserPlugin parserPlugin) {
        this.screen = screen;
        this.selection = new TerminalSelection(screen);
        this.semanticEventListeners = new ArrayList<>();
        this.pasteActivityListeners = new ArrayList<>();
        this.focusStateListeners = new ArrayList<>();
        this.parserPlugin = parserPlugin == null ? new DefaultTerminalParserPlugin() : parserPlugin;
        this.titleListeners = new ArrayList<>();
        this.bellListeners = new ArrayList<>();
        this.parser = newConnectionParser();
        this.inputEncoder = new TerminalInputEncoder();
        this.mouse = new TerminalMouseHandler(this, screen, selection, inputEncoder);
        this.keyboard = new TerminalKeyboardHandler(this, screen, selection, inputEncoder);
        this.inputListeners = new ArrayList<>();
        this.sizeListeners = new ArrayList<>();
        this.terminalSize = screen.size();
        this.preferences = TerminalPanelPreferences.defaults();
        this.pasteInspector = new GenericTerminalPasteInspector();
        this.pasteReviewer = TerminalPanel::pasteAsIs;
        this.pastePolicyEvaluator = ReviewedPaste::defaultPolicyDecision;
        this.viewportResizeTimer = new Timer(120, event -> applyPendingViewportResize());
        this.viewportResizeTimer.setRepeats(false);
        this.synchronizedOutputRepaintTimer = new Timer(SYNCHRONIZED_OUTPUT_TIMEOUT_MILLIS, event -> repaintImmediately());
        this.synchronizedOutputRepaintTimer.setRepeats(false);
        this.bellFlashTimer = new Timer(BELL_FLASH_MILLIS, event -> repaintImmediately());
        this.bellFlashTimer.setRepeats(false);
        this.viewport = new TerminalViewport(this, screen);
        setFocusable(true);
        setFocusTraversalKeysEnabled(false);
        setOpaque(true);
        applyPreferences(preferences);
        installInputHandling();
        installFocusHandling();
        installResizeHandling();
        log.debug("Terminal panel created parserPlugin={} columns={} rows={}",
                this.parserPlugin.id(),
                screen.size()
                      .columns(),
                screen.size()
                      .rows());
    }

    /**
     * Starts a new protocol stream while keeping the main screen and scrollback.
     * Call on the EDT between connections.
     */
    public void resetConnectionState() {
        parser = newConnectionParser();
        screen.resetConnectionState();
        repaintImmediately();
    }

    public void clearCaptureContents() {
        screen.clearCaptureContents();
        clearSelection();
        scrollToBottom();
        repaintImmediately();
    }

    private TerminalStreamParser newConnectionParser() {
        return parserPlugin.createParser(
                screen,
                TerminalParserOptions.defaults(),
                new TerminalSemanticEventListener() {
                    @Override public void onTerminalSemanticEvent(TerminalSemanticEvent event) { emitTerminalSemanticEvent(event); }
                    @Override public void onSnippetInstallSignal(SnippetInstallSignal signal) { installListener.accept(signal); }
                    @Override public void onSudoAskpassSignal(cz.auderis.audatty.terminal.core.SudoAskpassSignal signal) { sudoListener.accept(signal); }
                },
                this::observeTerminalOperation,
                new PanelHostResponder());
    }

    /**
     * Handles the screen operation.
     */
    public TerminalScreen screen() {
        return screen;
    }

    public Runnable observeSnippetInstallation(java.util.function.Consumer<SnippetInstallSignal> observer) {
        installListener = observer;
        return () -> { if (installListener == observer) installListener = ignored -> {}; };
    }

    public Runnable observeSudoAskpass(java.util.function.Consumer<cz.auderis.audatty.terminal.core.SudoAskpassSignal> observer) {
        sudoListener = observer;
        return () -> { if (sudoListener == observer) sudoListener = ignored -> {}; };
    }

    /**
     * Accepts bytes received from the terminal backend, parses them into the
     * screen model, and schedules repainting.
     * <p>
     * When synchronized-output mode is active, repainting is deferred until the
     * mode is cleared or a timeout fires, reducing flicker for applications that
     * bracket large screen updates.
     *
     * @return {@code true} when the accepted output included printable text
     */
    public boolean acceptOutput(byte[] bytes) {
        log.trace("Terminal output accepted bytes={}", bytes.length);
        acceptedOutputDisplayed = false;
        boolean wasSynchronized = screen.synchronizedOutput();
        parser.accept(bytes);
        viewport.followOutputScroll();
        mouse.refreshLinkCursorIfNeeded();
        if (screen.synchronizedOutput()) {
            synchronizedOutputRepaintTimer.restart();
        } else {
            if (wasSynchronized) {
                synchronizedOutputRepaintTimer.stop();
            }
            repaint();
        }
        return acceptedOutputDisplayed;
    }

    private void observeTerminalOperation(TerminalOperation operation) {
        if (operation.type() == TerminalOperationType.PRINT_TEXT) {
            final String text = operation.attributes()
                                         .getOrDefault("text", "");
            acceptedOutputDisplayed = acceptedOutputDisplayed || !text.isEmpty();
        }
    }

    /**
     * Handles the add input listener operation.
     */
    public void addInputListener(TerminalInputListener listener) {
        inputListeners.add(listener);
        log.trace("Terminal input listener added listenerCount={}", inputListeners.size());
    }

    /**
     * Handles the add size listener operation.
     */
    public void addSizeListener(TerminalSizeListener listener) {
        sizeListeners.add(listener);
        log.trace("Terminal size listener added listenerCount={}", sizeListeners.size());
    }

    /**
     * Handles the add semantic event listener operation.
     */
    public void addSemanticEventListener(TerminalSemanticEventListener listener) {
        semanticEventListeners.add(listener);
        log.trace("Terminal semantic event listener added listenerCount={}", semanticEventListeners.size());
    }

    /**
     * Updates the set hyperlink activation handler value.
     */
    public void setHyperlinkActivationHandler(TerminalHyperlinkActivationHandler handler) { mouse.setHyperlinkActivationHandler(handler); }

    /**
     * Handles the add paste activity listener operation.
     */
    public void addPasteActivityListener(TerminalPasteActivityListener listener) {
        pasteActivityListeners.add(listener);
        log.trace("Terminal paste activity listener added listenerCount={}", pasteActivityListeners.size());
    }

    /**
     * Handles the add special key presentation listener operation.
     */
    public void addSpecialKeyPresentationListener(Consumer<String> listener) { keyboard.addSpecialKeyPresentationListener(listener); }
    public void removeSpecialKeyPresentationListener(Consumer<String> listener) { keyboard.removeSpecialKeyPresentationListener(listener); }
    public PresentationKeystrokeMode presentationKeystrokeMode() { return keyboard.presentationKeystrokeMode(); }
    public void setPresentationKeystrokeMode(PresentationKeystrokeMode mode) { keyboard.setPresentationKeystrokeMode(mode); }

    /**
     * Handles the add focus state listener operation.
     */
    public void addFocusStateListener(Consumer<Boolean> listener) {
        focusStateListeners.add(listener);
    }

    /** Returns the grid in use by the terminal model. */
    public TerminalSize currentTerminalSize() {
        return terminalSize;
    }

    /** Applies the initial grid for a new connection whose PTY is about to be created. Call on the EDT. */
    public TerminalSize prepareInitialTerminalSize() {
        if (!viewportResizeSuspended) {
            viewportResizeTimer.stop();
            applyTerminalSize(estimateTerminalSize());
        }
        return terminalSize;
    }

    private void scheduleViewportResize() {
        if (!viewportResizeSuspended) viewportResizeTimer.restart();
    }

    private void applyPendingViewportResize() {
        if (viewportResizeSuspended) return;
        var size = estimateTerminalSize();
        if (applyTerminalSize(size)) notifyTerminalSizeListeners(size);
    }

    private boolean applyTerminalSize(TerminalSize size) {
        if (size.equals(terminalSize)) return false;
        screen.resize(size);
        terminalSize = size;
        selection.invalidateEndpoints();
        setScrollOffset(viewport.scrollOffset());
        repaint();
        log.info("Terminal resized columns={} rows={}", size.columns(), size.rows());
        return true;
    }

    /**
     * Coalesces viewport sizing across a move between Swing hosts.
     */
    public void setViewportResizeSuspended(boolean suspended) {
        if (viewportResizeSuspended == suspended) return;
        viewportResizeSuspended = suspended;
        if (suspended) {
            viewportResizeTimer.stop();
        } else {
            scheduleViewportResize();
        }
    }

    /**
     * Estimates terminal columns and rows from the component's current pixel
     * size, font metrics, and configured outer border.
     */
    public TerminalSize estimateTerminalSize() {
        FontMetrics metrics = getFontMetrics(getFont());
        int border = contentInset();
        int contentWidth = contentAreaWidth() - border * 2;
        int contentHeight = getHeight() - border * 2;
        final int measuredCellWidth = Math.max(1, metrics.charWidth('W'));
        final int measuredCellHeight = Math.max(1, metrics.getHeight());
        if (contentWidth < measuredCellWidth || contentHeight < measuredCellHeight) return terminalSize;
        return new TerminalSize(contentWidth / measuredCellWidth, contentHeight / measuredCellHeight);
    }

    /**
     * Handles the clear selection operation.
     */
    public void clearSelection() {
        selection.clear();
        repaint();
    }

    public boolean hasSelection() {
        return selection.hasSelection();
    }

    public boolean hasPreviousSelection() {
        return selection.hasPrevious();
    }

    public boolean restorePreviousSelection() {
        var restored = selection.restore();
        if (restored.isEmpty()) return false;
        long first = restored.get().first();
        long last = restored.get().last();
        long top = viewTopLine();
        if (first < top) {
            setScrollOffset((int) (screen.scrolledLineCount() - first));
        } else if (last >= top + screen.size().rows()) {
            setScrollOffset((int) (screen.scrolledLineCount() + screen.size().rows() - last - 1));
        }
        repaint();
        return true;
    }

    public void setCaptureRequestHandler(Runnable handler) {
        mouse.setCaptureRequestHandler(handler);
    }

    /** Supplies the application's terminal action when the local popup opens. */
    public void setContextMenuAction(Supplier<Action> action) {
        mouse.setContextMenuAction(action);
    }

    int contentInset() {
        return TerminalScreenPainter.contentInset(preferences);
    }

    /**
     * Returns whether alternate screen is true for the current state.
     */
    public boolean alternateScreen() {
        return screen.alternateScreen();
    }

    /**
     * Returns whether bracketed paste is true for the current state.
     */
    public boolean bracketedPaste() {
        return screen.bracketedPaste();
    }

    /**
     * Applies visual and interaction preferences to the component.
     * Font changes trigger preferred-size recalculation, layout invalidation,
     * repainting, and a deferred grid resize.
     */
    public void applyPreferences(TerminalPanelPreferences preferences) {
        this.preferences = preferences == null ? TerminalPanelPreferences.defaults() : preferences;
        setFont(this.preferences.font());
        setForeground(this.preferences.theme()
                                      .foreground());
        setBackground(this.preferences.theme()
                                      .background());
        setBorder(null);
        updatePreferredTerminalSize();
        scheduleViewportResize();
        revalidate();
        repaintImmediately();
        log.info("Terminal preferences applied fontFamily={} fontSize={} pastePolicy={}",
                this.preferences.fontFamily(),
                this.preferences.fontSize(),
                this.preferences.pastePolicy());
    }

    /**
     * Handles the preferences operation.
     */
    public TerminalPanelPreferences preferences() {
        return preferences;
    }

    /**
     * Updates the set paste inspector value.
     */
    public void setPasteInspector(TerminalPasteInspector pasteInspector) {
        this.pasteInspector = pasteInspector == null ? new GenericTerminalPasteInspector() : pasteInspector;
        log.debug("Terminal paste inspector configured inspectorId={}", this.pasteInspector.id());
    }

    /** Installs a reviewer that can return edited text as part of its decision. */
    public void setEditablePasteReviewer(TerminalPasteReviewRequest.Reviewer reviewer) {
        pasteReviewer = reviewer == null ? TerminalPanel::pasteAsIs : reviewer;
    }

    private static Optional<TerminalPasteReviewRequest.Draft> pasteAsIs(TerminalPasteReviewRequest request) {
        return Optional.of(new TerminalPasteReviewRequest.Draft(PasteInspectionAction.PASTE_AS_IS, request.text()));
    }

    /**
     * Updates the set paste policy evaluator value.
     */
    public void setPastePolicyEvaluator(TerminalPastePolicyEvaluator pastePolicyEvaluator) {
        this.pastePolicyEvaluator = pastePolicyEvaluator == null
                ? ReviewedPaste::defaultPolicyDecision
                : pastePolicyEvaluator;
        log.debug("Terminal paste policy evaluator configured evaluator={}", this.pastePolicyEvaluator.getClass()
                                                                                                      .getName());
    }

    /** Captures a validity check for the input target before entering paste review. */
    public void setPasteTargetGuard(Supplier<BooleanSupplier> pasteTargetGuard) {
        this.pasteTargetGuard = pasteTargetGuard;
    }

    /**
     * Returns whether special keys sent to server is true for the current state.
     */
    public boolean specialKeysSentToServer() { return keyboard.specialKeysSentToServer(); }
    public void setSpecialKeysSentToServer(boolean enabled) { keyboard.setSpecialKeysSentToServer(enabled); }
    public void addSpecialKeyModeListener(Consumer<Boolean> listener) { keyboard.addSpecialKeyModeListener(listener); }

    /**
     * Handles the visible text operation.
     */
    public String visibleText() {
        StringBuilder result = new StringBuilder();
        for (int row = 0; row < screen.size()
                                      .rows(); row++) {
            if (row > 0) {
                result.append(System.lineSeparator());
            }
            result.append(screen.absoluteLineText(viewTopLine() + row, 0, screen.size()
                                                                       .columns() - 1)
                                .stripTrailing());
        }
        return result.toString();
    }

    /**
     * Handles the copy visible text to clipboard operation.
     */
    public void copyVisibleTextToClipboard() {
        String text = selectedText();
        if (text.isEmpty() && !selection.hasAny()) {
            text = visibleText();
        }
        log.info("Terminal copy requested characters={} lines={}", text.length(), ReviewedPaste.lineCount(text));
        clipboard().setContents(new StringSelection(text), null);
    }

    /**
     * Handles the paste clipboard text operation.
     */
    public void pasteClipboardText() {
        var event = java.awt.EventQueue.getCurrentEvent();
        pasteClipboardText(event instanceof KeyEvent ? TerminalInputSource.KEYBOARD
                : event instanceof MouseEvent ? TerminalInputSource.MOUSE : TerminalInputSource.OTHER);
    }

    void pasteClipboardText(TerminalInputSource source) {
        if (localInputBlocked) return;
        if (!inputMode.allowsPaste(source)) {
            log.debug("Terminal clipboard paste blocked by input mode mode={} source={}", inputMode, source);
            return;
        }
        try {
            Object value = clipboard().getData(DataFlavor.stringFlavor);
            if (value instanceof String text) {
                emitPasteText(text, () -> inputMode.allowsPaste(source),
                        bytes -> emitInput(source, bytes));
            }
        } catch (UnsupportedFlavorException | IOException | IllegalStateException exception) {
            log.warn("Terminal paste failed", exception);
        }
    }

    Clipboard clipboard() {
        return clipboard != null ? clipboard : Toolkit.getDefaultToolkit()
                                                      .getSystemClipboard();
    }

    /**
     * Replaces the clipboard used by copy and paste gestures.
     * A {@code null} value restores the system clipboard.
     */
    void useClipboard(Clipboard clipboard) {
        this.clipboard = clipboard;
    }

    /**
     * Delivers a key event through key listeners and focused key bindings in
     * the same order AWT uses for the focus owner.
     */
    void dispatchKeyEvent(KeyEvent event) {
        processKeyEvent(event);
    }

    private boolean localInputBlocked;
    private TerminalInputMode inputMode = TerminalInputMode.ENABLE_ALL;

    public TerminalInputMode inputMode() {
        return inputMode;
    }

    public void setInputMode(TerminalInputMode mode) {
        inputMode = java.util.Objects.requireNonNull(mode);
    }

    /** Temporarily consumes local input during a session operation. */
    public void setLocalInputBlocked(boolean blocked) {
        localInputBlocked = blocked;
    }

    @Override
    protected void processKeyEvent(KeyEvent event) {
        if (localInputBlocked) event.consume();
        else super.processKeyEvent(event);
    }

    @Override
    protected void processMouseEvent(MouseEvent event) {
        if (localInputBlocked) event.consume();
        else super.processMouseEvent(event);
    }

    @Override
    protected void processMouseMotionEvent(MouseEvent event) {
        if (localInputBlocked) event.consume();
        else super.processMouseMotionEvent(event);
    }

    @Override
    protected void processMouseWheelEvent(MouseWheelEvent event) {
        if (localInputBlocked) event.consume();
        else super.processMouseWheelEvent(event);
    }

    /**
     * Inspects, authorizes, transforms, encodes, and emits paste text.
     * <p>
     * This method is the boundary between core paste findings and Swing policy:
     * inspection finds hazards, policy decides whether review is needed,
     * reviewer selection chooses an action, and only the resulting text is
     * encoded for the terminal input listeners.
     */
    public boolean emitPasteText(String text) {
        return emitPasteText(text, () -> true, bytes -> emitInput(TerminalInputSource.OTHER, bytes));
    }

    /** Applies the shared paste review and sends the resulting bytes through the supplied guarded writer. */
    public boolean emitPasteText(String text, BooleanSupplier permitted, java.util.function.Predicate<byte[]> writer) {
        return emitPasteText(text, false, permitted, writer);
    }

    /** Sends Enter after the reviewed paste, outside the closing bracketed-paste marker. */
    public boolean emitPasteText(String text, boolean enter, BooleanSupplier permitted, java.util.function.Predicate<byte[]> writer) {
        return emitPasteText(text, enter, permitted, ignored -> true, writer);
    }

    public boolean emitPasteText(String text, boolean enter, BooleanSupplier permitted,
                                 java.util.function.Predicate<String> allowedText,
                                 java.util.function.Predicate<byte[]> writer) {
        return emitPasteText(text, enter, true, permitted, allowedText, writer);
    }

    /** Inspects a submitted snippet. The editor confirms ordinary line breaks, while other findings follow paste policy. */
    public boolean emitInspectedEditorText(String text, boolean enter, BooleanSupplier permitted,
                                           java.util.function.Predicate<byte[]> writer) {
        return emitPasteText(text, enter, false, permitted, ignored -> true, writer);
    }

    /** An operation owns the writer while local keyboard and mouse input stay blocked. */
    public boolean emitSessionOperationText(String text, BooleanSupplier permitted, java.util.function.Predicate<byte[]> writer) {
        return emitPasteText(text, true, false, permitted, ignored -> true, writer, true);
    }

    private boolean emitPasteText(String text, boolean enter, boolean allowEditorHandoff, BooleanSupplier permitted,
                                  java.util.function.Predicate<String> allowedText, java.util.function.Predicate<byte[]> writer) {
        return emitPasteText(text, enter, allowEditorHandoff, permitted, allowedText, writer, false);
    }

    private boolean emitPasteText(String text, boolean enter, boolean allowEditorHandoff, BooleanSupplier permitted,
                                  java.util.function.Predicate<String> allowedText, java.util.function.Predicate<byte[]> writer,
                                  boolean operationOwner) {
        if ((!operationOwner && localInputBlocked) || text == null || text.isEmpty()) return false;
        BooleanSupplier currentTarget = pasteTargetGuard.get();
        BooleanSupplier isCurrent = () -> (operationOwner || !localInputBlocked) && currentTarget.getAsBoolean() && permitted.getAsBoolean();
        var reviewedPaste = new ReviewedPaste(() -> pasteInspector, () -> preferences.pastePolicy(),
                () -> pastePolicyEvaluator, () -> pasteReviewer, screen::bracketedPaste,
                activity -> pasteActivityListeners.forEach(listener -> listener.onTerminalPasteActivity(activity)),
                this::sendComposedText);
        return reviewedPaste.submit(text, enter, allowEditorHandoff, isCurrent, allowedText, writer);
    }

    /** Sends text explicitly submitted from the local Command Editor. */
    public boolean sendEditorText(String text, boolean enter) {
        return text != null && !text.isEmpty() && sendComposedText(text, enter, bytes -> emitInput(TerminalInputSource.OTHER, bytes));
    }

    private boolean sendComposedText(String text, boolean enter, java.util.function.Predicate<byte[]> writer) {
        scrollToBottom();
        final byte[] pasteBytes = inputEncoder.encodePaste(text, screen.bracketedPaste(), enter);
        try {
            return writer.test(pasteBytes);
        } finally {
            java.util.Arrays.fill(pasteBytes, (byte) 0);
        }
    }

    /**
     * Selects the selected text target.
     */
    public String selectedText() {
        return capture(CaptureArea.SELECTION).map(capture -> capture.plainText(false, false).stripTrailing()).orElse("");
    }

    public enum SelectionMode {
        LINE("Line"), BLOCK("Block");

        private final String label;

        SelectionMode(String label) { this.label = label; }

        @Override public String toString() { return label; }
    }

    public record SelectionCaptures(SelectionMode mode, java.util.Map<SelectionMode, TerminalCapture> captures) {
        public SelectionCaptures {
            captures = java.util.Map.copyOf(captures);
        }

        public Optional<TerminalCapture> primary() {
            return Optional.ofNullable(captures.get(mode));
        }
    }

    public enum CaptureArea {
        SELECTION("Selection"),
        VIEWPORT("Current screen"),
        SCROLLBACK("Scrollback and screen");

        private final String label;

        CaptureArea(String label) {
            this.label = label;
        }

        @Override public String toString() {
            return label;
        }
    }

    public Optional<TerminalCapture> capture(CaptureArea area) {
        return switch (area) {
            case SELECTION -> selection.capture();
            case VIEWPORT -> sampleLines(viewTopLine(), viewTopLine() + screen.size().rows() - 1);
            case SCROLLBACK -> sampleLines(screen.firstCapturableLine(), screen.scrolledLineCount() + screen.size().rows() - 1);
        };
    }

    private Optional<TerminalCapture> sampleLines(long first, long last) {
        return TerminalCapture.snapshotRows(screen, first, last);
    }

    public SelectionCaptures captureSelectionModes() {
        return selection.captures();
    }

    /**
     * Returns the window title most recently set by the remote application
     * through OSC 0 or OSC 2, or an empty string.
     */
    public String title() {
        return title;
    }

    /**
     * Registers a listener notified with each OSC 0/2 window title change.
     */
    public void addTitleListener(Consumer<String> listener) {
        if (listener != null) {
            titleListeners.add(listener);
        }
    }

    /**
     * Registers a listener notified when the remote application rings the bell.
     */
    public void addBellListener(Runnable listener) {
        if (listener != null) {
            bellListeners.add(listener);
        }
    }

    /**
     * Returns whether the visual bell flash is currently shown.
     */
    public boolean bellFlashActive() {
        return System.nanoTime() < bellFlashUntilNanos;
    }

    /**
     * Shows a short visual bell flash and notifies bell listeners.
     */
    private void ringBell() {
        bellFlashUntilNanos = System.nanoTime() + java.util.concurrent.TimeUnit.MILLISECONDS.toNanos(BELL_FLASH_MILLIS);
        bellFlashTimer.restart();
        repaintImmediately();
        bellListeners.forEach(Runnable::run);
    }

    /**
     * Sends parser replies to the session as terminal-reply input and answers
     * dynamic color queries from the active theme.
     */
    private final class PanelHostResponder implements TerminalHostResponder {

        @Override
        public void reply(byte[] bytes) {
            emitInput(TerminalInputSource.TERMINAL_REPLY, bytes);
        }

        @Override
        public Optional<TerminalColor.Rgb> dynamicColor(int oscCode) {
            final java.awt.Color color = switch (oscCode) {
                case 10 -> preferences.theme()
                                      .foreground();
                case 11 -> preferences.theme()
                                      .background();
                case 12 -> preferences.theme()
                                      .cursor();
                default -> null;
            };
            return Optional.ofNullable(color)
                           .map(value -> new TerminalColor.Rgb(value.getRed(), value.getGreen(), value.getBlue()));
        }
    }

    /**
     * Returns how many lines the view is scrolled back into scrollback; zero
     * means the live screen is shown.
     */
    public int scrollOffset() {
        return viewport.scrollOffset();
    }

    /**
     * Scrolls the view back into scrollback by the given number of lines;
     * negative values scroll towards the live screen.
     */
    public void scrollViewBy(int lines) {
        setScrollOffset(viewport.scrollOffset() + lines);
    }

    /**
     * Returns the view to the live screen.
     */
    public void scrollToBottom() {
        setScrollOffset(0);
    }

    /** Scrolls to and selects a retained main-screen match. */
    public boolean revealTextMatch(TerminalTextMatch match) {
        return viewport.revealTextMatch(match, selection);
    }

    void setScrollOffset(int offset) { viewport.setScrollOffset(offset); }
    long viewTopLine() { return viewport.viewTopLine(); }
    private int scrollBarWidth() { return viewport.scrollBarWidth(); }
    /** Width in component coordinates, including current padding, frame and scrollbar. */
    public int widthForColumns(int columns) {
        return Math.max(1, getFontMetrics(getFont()).charWidth('W')) * columns + 2 * contentInset() + scrollBarWidth();
    }

    int contentAreaWidth() { return viewport.contentAreaWidth(); }

    /**
     * {@inheritDoc}
     */
    @Override
    public void doLayout() {
        viewport.layout();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    protected void paintComponent(Graphics graphics) {
        Graphics2D graphics2d = (Graphics2D) graphics.create();
        try {
            graphics2d.clipRect(0, 0, contentAreaWidth(), getHeight());
            TerminalScreenPainter.paint(
                    graphics2d,
                    screen,
                    preferences,
                    getFont(),
                    contentAreaWidth(),
                    getHeight(),
                    this::isSelected,
                    true,
                    isFocusOwner(),
                    viewport.scrollOffset());
            if (bellFlashActive()) {
                final java.awt.Color foreground = preferences.theme()
                                                             .foreground();
                graphics2d.setColor(new java.awt.Color(foreground.getRed(), foreground.getGreen(), foreground.getBlue(), 60));
                graphics2d.fillRect(0, 0, contentAreaWidth(), getHeight());
            }
        } finally {
            graphics2d.dispose();
        }
    }

    /**
     * Returns whether is selected is true for the current state.
     */
    private boolean isSelected(int column, int viewRow) {
        return selection.contains(column, viewTopLine() + viewRow);
    }

    private void installInputHandling() {
        mouse.install();
        addKeyListener(new KeyAdapter() {
            @Override
            public void keyTyped(KeyEvent event) {
                keyboard.handleKeyTyped(event);
            }

            /**
             * {@inheritDoc}
             */
            @Override
            public void keyPressed(KeyEvent event) {
                if (event.getKeyCode() == KeyEvent.VK_CONTROL) mouse.updateLinkCursorForModifiers(event.getModifiersEx());
                keyboard.handleKeyPressed(event);
            }

            @Override public void keyReleased(KeyEvent event) {
                if (event.getKeyCode() == KeyEvent.VK_CONTROL) mouse.updateLinkCursorForModifiers(event.getModifiersEx());
            }
        });
        keyboard.installBindings();
    }

    /**
     * Coordinates the install focus handling helper behavior for the surrounding workflow.
     */
    private void installResizeHandling() {
        addComponentListener(new ComponentAdapter() {

            /**
             * {@inheritDoc}
             */
            @Override
            public void componentResized(ComponentEvent event) {
                scheduleViewportResize();
                repaintImmediately();
            }
        });
        addPropertyChangeListener("graphicsConfiguration", event -> EventQueue.invokeLater(() -> {
            updatePreferredTerminalSize();
            revalidate();
            scheduleViewportResize();
            repaintImmediately();
        }));
    }

    private void installFocusHandling() {
        addFocusListener(new FocusAdapter() {

            /**
             * {@inheritDoc}
             */
            @Override
            public void focusGained(FocusEvent event) {
                emitFocusEvent(true);
            }

            /**
             * {@inheritDoc}
             */
            @Override
            public void focusLost(FocusEvent event) {
                emitFocusEvent(false);
            }
        });
    }

    private void emitFocusEvent(boolean focused) {
        repaint();
        focusStateListeners.forEach(listener -> listener.accept(focused));
        log.trace("Terminal focus changed focused={} focusReporting={}", focused, screen.focusReporting());
        if (!screen.focusReporting()) {
            return;
        }
        final byte[] bytes = (focused ? "\u001B[I" : "\u001B[O").getBytes(java.nio.charset.StandardCharsets.UTF_8);
        emitInput(TerminalInputSource.OTHER, bytes);
    }

    /**
     * Coordinates the notify terminal size listeners helper behavior for the surrounding workflow.
     */
    private void notifyTerminalSizeListeners(TerminalSize size) {
        log.debug("Terminal size listeners notified columns={} rows={} listenerCount={}",
                size.columns(),
                size.rows(),
                sizeListeners.size());
        sizeListeners.forEach(listener -> listener.onTerminalSizeChanged(size));
    }

    /**
     * Updates the update preferred terminal size state from the latest inputs.
     */
    private void updatePreferredTerminalSize() {
        FontMetrics metrics = getFontMetrics(getFont());
        int cellWidth = Math.max(1, metrics.charWidth('W'));
        int cellHeight = Math.max(1, metrics.getHeight());
        int border = contentInset();
        setPreferredSize(new Dimension(
                DEFAULT_COLUMNS * cellWidth + border * 2 + scrollBarWidth(),
                DEFAULT_ROWS * cellHeight + border * 2));
    }

    private void repaintImmediately() {
        repaint(0, 0, getWidth(), getHeight());
    }

    /**
     * {@inheritDoc}
     */
    @Override
    protected boolean processKeyBinding(KeyStroke keyStroke, KeyEvent event, int condition, boolean pressed) {
        if (pressed
                && condition == WHEN_FOCUSED
                && event.getID() == KeyEvent.KEY_PRESSED
                && keyboard.handleScrollbackKey(event)) {
            return true;
        }
        if (pressed
                && condition == WHEN_FOCUSED
                && event.getID() == KeyEvent.KEY_PRESSED
                && keyboard.isTerminalSpecialKey(event.getKeyCode())) {
            return keyboard.handleTerminalSpecialKey(event.getKeyCode(), event.getModifiersEx());
        }
        return super.processKeyBinding(keyStroke, event, condition, pressed);
    }

    boolean handleTerminalSpecialKey(int keyCode, int modifiersEx) { return keyboard.handleTerminalSpecialKey(keyCode, modifiersEx); }

    boolean emitInput(TerminalInputSource source, byte[] bytes) {
        boolean accepted = true;
        for (TerminalInputListener listener : inputListeners) {
            accepted &= listener.acceptInput(source, bytes);
        }
        return accepted;
    }

    private void emitTerminalSemanticEvent(TerminalSemanticEvent event) {
        log.trace("Terminal semantic event received type={} payloadBytes={}", event.type(), event.payloadBytes());
        if (event.type() == TerminalSemanticEventType.TITLE_CHANGED && !"icon".equals(event.attributes()
                                                                                          .get("target"))) {
            title = event.attributes()
                         .getOrDefault("title", "");
            titleListeners.forEach(listener -> listener.accept(title));
        } else if (event.type() == TerminalSemanticEventType.BELL) {
            ringBell();
        }
        semanticEventListeners.forEach(listener -> listener.onTerminalSemanticEvent(event));
    }

    javax.swing.JPopupMenu localPopupAt(java.awt.Point point) { return mouse.localPopupAt(point); }

}
