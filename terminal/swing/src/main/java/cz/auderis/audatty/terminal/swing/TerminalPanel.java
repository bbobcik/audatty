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
import cz.auderis.audatty.terminal.core.TerminalSemanticEventType;
import cz.auderis.audatty.terminal.core.TerminalStreamParser;
import cz.auderis.audatty.terminal.core.TerminalTextMatch;
import cz.auderis.audatty.terminal.core.paste.GenericTerminalPasteInspector;
import cz.auderis.audatty.terminal.core.paste.PasteInspectionAction;
import cz.auderis.audatty.terminal.core.paste.PasteInspectionResult;
import cz.auderis.audatty.terminal.core.paste.TerminalPasteInspector;
import lombok.extern.slf4j.Slf4j;

import javax.swing.Action;
import javax.swing.JComponent;
import javax.swing.JScrollBar;
import javax.swing.KeyStroke;
import javax.swing.Timer;
import java.awt.Cursor;
import java.awt.Dimension;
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
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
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
    private static final int PRESENTATION_KEYSTROKE_FOLLOWING_MILLIS = 900;
    private static final int[] TERMINAL_SPECIAL_KEY_CODES = {
            KeyEvent.VK_ENTER,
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
            KeyEvent.VK_PAGE_DOWN,
            KeyEvent.VK_F1,
            KeyEvent.VK_F2,
            KeyEvent.VK_F3,
            KeyEvent.VK_F4,
            KeyEvent.VK_F5,
            KeyEvent.VK_F6,
            KeyEvent.VK_F7,
            KeyEvent.VK_F8,
            KeyEvent.VK_F9,
            KeyEvent.VK_F10,
            KeyEvent.VK_F11,
            KeyEvent.VK_F12
    };
    private static final List<KeyStroke> COPY_KEY_STROKES = List.of(
            KeyStroke.getKeyStroke(KeyEvent.VK_C, KeyEvent.CTRL_DOWN_MASK | KeyEvent.SHIFT_DOWN_MASK),
            KeyStroke.getKeyStroke(KeyEvent.VK_INSERT, KeyEvent.CTRL_DOWN_MASK));
    private static final List<KeyStroke> PASTE_KEY_STROKES = List.of(
            KeyStroke.getKeyStroke(KeyEvent.VK_V, KeyEvent.CTRL_DOWN_MASK | KeyEvent.SHIFT_DOWN_MASK),
            KeyStroke.getKeyStroke(KeyEvent.VK_INSERT, KeyEvent.SHIFT_DOWN_MASK));
    private static final int SHORTCUT_MODIFIER_MASK = KeyEvent.CTRL_DOWN_MASK
            | KeyEvent.SHIFT_DOWN_MASK
            | KeyEvent.ALT_DOWN_MASK
            | KeyEvent.META_DOWN_MASK
            | KeyEvent.ALT_GRAPH_DOWN_MASK;
    private static final int DEFAULT_SCROLLBACK = 1_000;
    private static final int WHEEL_SCROLL_LINES = 3;
    private static final int BELL_FLASH_MILLIS = 150;
    private static final int SYNCHRONIZED_OUTPUT_TIMEOUT_MILLIS = 2_000;

    private final transient TerminalInputEncoder inputEncoder;
    private final transient List<TerminalInputListener> inputListeners;
    private final transient List<TerminalSizeListener> sizeListeners;
    private final transient List<TerminalSemanticEventListener> semanticEventListeners;
    private final transient List<TerminalPasteActivityListener> pasteActivityListeners;
    private final transient List<Consumer<String>> specialKeyPresentationListeners;
    private final transient List<Consumer<Boolean>> focusStateListeners;
    private final transient TerminalParserPlugin parserPlugin;
    private transient TerminalStreamParser parser;
    private final transient TerminalMouseEncoder mouseEncoder;
    private final transient TerminalScreen screen;
    private final transient List<Consumer<Boolean>> specialKeyModeListeners;
    private final transient Timer presentationFollowingTimer;
    private final transient Timer resizeNotificationTimer;
    private final transient Timer synchronizedOutputRepaintTimer;
    private final transient Timer bellFlashTimer;
    private transient volatile TerminalSize lastReportedSize;
    private transient TerminalPanelPreferences preferences;
    private transient TerminalPasteConfirmation pasteConfirmation;
    private transient TerminalPasteInspector pasteInspector;
    private transient TerminalPasteReviewRequest.Reviewer pasteReviewer;
    private transient Supplier<BooleanSupplier> pasteTargetGuard = () -> () -> true;
    private transient TerminalPastePolicyEvaluator pastePolicyEvaluator;
    private transient TerminalHyperlinkActivationHandler hyperlinkActivationHandler;
    private transient SelectionPoint selectionAnchor;
    private transient SelectionPoint selectionEnd;
    private transient SavedSelection frozenSelection;
    private transient SavedSelection previousSelection;
    private transient Runnable captureRequestHandler;
    private transient Supplier<Action> contextMenuAction;
    private boolean rectangularSelection;
    private boolean selectionAlternateScreen;
    private boolean selectingWithMouse;
    private java.awt.Point pointerLocation;
    private int pointerModifiers;
    private boolean viewportResizeSuspended;
    private boolean pendingViewportNotification;
    private transient boolean specialKeysSentToServer;
    private transient PresentationKeystrokeMode presentationKeystrokeMode;
    private transient boolean presentationFollowingActive;
    private transient boolean acceptedOutputDisplayed;
    private transient boolean suppressNextKeyTyped;
    private transient Clipboard clipboard;
    private final JScrollBar scrollBar;
    private transient int scrollOffset;
    private transient long observedScrolledLines;
    private transient boolean adjustingScrollBar;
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
        this.semanticEventListeners = new ArrayList<>();
        this.pasteActivityListeners = new ArrayList<>();
        this.specialKeyPresentationListeners = new ArrayList<>();
        this.focusStateListeners = new ArrayList<>();
        this.parserPlugin = parserPlugin == null ? new DefaultTerminalParserPlugin() : parserPlugin;
        this.titleListeners = new ArrayList<>();
        this.bellListeners = new ArrayList<>();
        this.parser = newConnectionParser();
        this.mouseEncoder = new TerminalMouseEncoder();
        this.inputEncoder = new TerminalInputEncoder();
        this.inputListeners = new ArrayList<>();
        this.sizeListeners = new ArrayList<>();
        this.lastReportedSize = screen.size();
        this.preferences = TerminalPanelPreferences.defaults();
        this.pasteConfirmation = ignored -> true;
        this.pasteInspector = new GenericTerminalPasteInspector();
        this.pasteReviewer = TerminalPanel::pasteAsIs;
        this.pastePolicyEvaluator = TerminalPanel::defaultPastePolicyDecision;
        this.hyperlinkActivationHandler = TerminalHyperlinkActivationHandler.IGNORE;
        this.specialKeysSentToServer = true;
        this.specialKeyModeListeners = new ArrayList<>();
        this.presentationKeystrokeMode = PresentationKeystrokeMode.NONE;
        this.presentationFollowingTimer = new Timer(PRESENTATION_KEYSTROKE_FOLLOWING_MILLIS, event -> presentationFollowingActive = false);
        this.presentationFollowingTimer.setRepeats(false);
        this.resizeNotificationTimer = new Timer(120, event -> notifyTerminalSizeListeners());
        this.resizeNotificationTimer.setRepeats(false);
        this.synchronizedOutputRepaintTimer = new Timer(SYNCHRONIZED_OUTPUT_TIMEOUT_MILLIS, event -> repaintImmediately());
        this.synchronizedOutputRepaintTimer.setRepeats(false);
        this.bellFlashTimer = new Timer(BELL_FLASH_MILLIS, event -> repaintImmediately());
        this.bellFlashTimer.setRepeats(false);
        this.scrollBar = new JScrollBar(JScrollBar.VERTICAL);
        this.scrollBar.setFocusable(false);
        this.scrollBar.addAdjustmentListener(event -> {
            if (!adjustingScrollBar) {
                setScrollOffset(screen.scrollbackSize() - event.getValue());
            }
        });
        add(scrollBar);
        this.observedScrolledLines = screen.scrolledLineCount();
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
                this::emitTerminalSemanticEvent,
                this::observeTerminalOperation,
                new PanelHostResponder());
    }

    /**
     * Handles the screen operation.
     */
    public TerminalScreen screen() {
        return screen;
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
        followOutputScroll();
        if (pointerLocation != null && isLinkModifier(pointerModifiers)) refreshLinkCursor();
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
    public void setHyperlinkActivationHandler(TerminalHyperlinkActivationHandler hyperlinkActivationHandler) {
        this.hyperlinkActivationHandler = hyperlinkActivationHandler == null
                ? TerminalHyperlinkActivationHandler.IGNORE
                : hyperlinkActivationHandler;
        log.debug("Terminal hyperlink activation handler configured handler={}",
                this.hyperlinkActivationHandler.getClass()
                                               .getName());
    }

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
    public void addSpecialKeyPresentationListener(Consumer<String> listener) {
        if (listener != null) {
            specialKeyPresentationListeners.add(listener);
        }
    }

    /**
     * Handles the remove special key presentation listener operation.
     */
    public void removeSpecialKeyPresentationListener(Consumer<String> listener) {
        specialKeyPresentationListeners.remove(listener);
    }

    /**
     * Handles the presentation keystroke mode operation.
     */
    public PresentationKeystrokeMode presentationKeystrokeMode() {
        return presentationKeystrokeMode;
    }

    /**
     * Updates the set presentation keystroke mode value.
     */
    public void setPresentationKeystrokeMode(PresentationKeystrokeMode presentationKeystrokeMode) {
        PresentationKeystrokeMode mode = presentationKeystrokeMode == null
                ? PresentationKeystrokeMode.NONE
                : presentationKeystrokeMode;
        if (this.presentationKeystrokeMode == mode) {
            return;
        }
        this.presentationKeystrokeMode = mode;
        this.presentationFollowingActive = false;
        this.presentationFollowingTimer.stop();
        log.info("Terminal presentation keystroke mode changed mode={}", mode);
    }

    /**
     * Handles the add focus state listener operation.
     */
    public void addFocusStateListener(Consumer<Boolean> listener) {
        focusStateListeners.add(listener);
    }

    /**
     * Handles the current terminal size operation.
     */
    public TerminalSize currentTerminalSize() {
        refreshTerminalSize();
        return lastReportedSize;
    }

    /**
     * Coordinates the refresh terminal size helper behavior for the surrounding workflow.
     */
    private void refreshTerminalSize() {
        if (viewportResizeSuspended) return;
        TerminalSize size = estimateTerminalSize();
        if (!size.equals(lastReportedSize)) {
            lastReportedSize = size;
            screen.resize(size);
            selectionAnchor = null;
            selectionEnd = null;
            setScrollOffset(scrollOffset);
            log.info("Terminal resized columns={} rows={}", size.columns(), size.rows());
            resizeNotificationTimer.restart();
        }
    }

    /**
     * Coalesces viewport sizing across a move between Swing hosts.
     */
    public void setViewportResizeSuspended(boolean suspended) {
        if (viewportResizeSuspended == suspended) return;
        viewportResizeSuspended = suspended;
        if (suspended) {
            pendingViewportNotification = resizeNotificationTimer.isRunning();
            resizeNotificationTimer.stop();
        } else {
            refreshTerminalSize();
            if (pendingViewportNotification && !resizeNotificationTimer.isRunning()) resizeNotificationTimer.start();
            pendingViewportNotification = false;
        }
    }

    /**
     * Estimates terminal columns and rows from the component's current pixel
     * size, font metrics, and configured outer border.
     */
    public TerminalSize estimateTerminalSize() {
        if (getWidth() <= 0 || getHeight() <= 0) {
            return lastReportedSize;
        }
        FontMetrics metrics = getFontMetrics(getFont());
        int border = contentInset();
        int contentWidth = Math.max(1, contentAreaWidth() - border * 2);
        int contentHeight = Math.max(1, getHeight() - border * 2);
        final int measuredCellWidth = Math.max(1, metrics.charWidth('W'));
        final int measuredCellHeight = Math.max(1, metrics.getHeight());
        int columns = Math.max(1, contentWidth / measuredCellWidth);
        int rows = Math.max(1, contentHeight / measuredCellHeight);
        return new TerminalSize(columns, rows);
    }

    /**
     * Handles the clear selection operation.
     */
    public void clearSelection() {
        rememberSelection();
        selectionAnchor = null;
        selectionEnd = null;
        frozenSelection = null;
        selectingWithMouse = false;
        repaint();
    }

    public boolean hasSelection() {
        return frozenSelection != null || (selectionAnchor != null && selectionEnd != null);
    }

    public boolean hasPreviousSelection() {
        return previousSelection != null;
    }

    public boolean restorePreviousSelection() {
        var prior = previousSelection;
        if (prior == null || prior.alternateScreen() != screen.alternateScreen()) return false;
        var original = prior.captures().primary();
        var current = sampleSelection(prior.anchor(), prior.end(), prior.captures().mode());
        if (original.isEmpty() || !original.equals(current)) {
            return false;
        }
        previousSelection = frozenSelection;
        selectionAnchor = prior.anchor();
        selectionEnd = prior.end();
        selectionAlternateScreen = prior.alternateScreen();
        rectangularSelection = prior.captures().mode() == SelectionMode.BLOCK;
        selectingWithMouse = false;
        freezeSelection();
        long first = Math.min(selectionAnchor.row(), selectionEnd.row());
        long last = Math.max(selectionAnchor.row(), selectionEnd.row());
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
        captureRequestHandler = handler;
    }

    /** Supplies the application's terminal action when the local popup opens. */
    public void setContextMenuAction(Supplier<Action> action) {
        contextMenuAction = action;
    }

    private int contentInset() {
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
     * Font changes trigger preferred-size recalculation, size refresh, layout
     * invalidation, and immediate repainting.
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
        refreshTerminalSize();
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
     * Updates the set paste confirmation value.
     */
    public void setPasteConfirmation(TerminalPasteConfirmation pasteConfirmation) {
        this.pasteConfirmation = pasteConfirmation == null ? ignored -> true : pasteConfirmation;
        setPasteReviewer(request -> {
            if (!containsFinding(request.inspectionResult(), "paste.multiline")) {
                return Optional.of(PasteInspectionAction.PASTE_AS_IS);
            }
            return this.pasteConfirmation.confirmMultilinePaste(request.text())
                    ? Optional.of(PasteInspectionAction.PASTE_AS_IS)
                    : Optional.of(PasteInspectionAction.CANCEL);
        });
        log.debug("Terminal paste confirmation configured");
    }

    private boolean containsFinding(PasteInspectionResult inspectionResult, String code) {
        return inspectionResult.findings()
                               .stream()
                               .anyMatch(finding -> code.equals(finding.code()));
    }

    /**
     * Updates the set paste inspector value.
     */
    public void setPasteInspector(TerminalPasteInspector pasteInspector) {
        this.pasteInspector = pasteInspector == null ? new GenericTerminalPasteInspector() : pasteInspector;
        log.debug("Terminal paste inspector configured inspectorId={}", this.pasteInspector.id());
    }

    /**
     * Updates the set paste reviewer value.
     */
    public void setPasteReviewer(TerminalPasteReviewer pasteReviewer) {
        setEditablePasteReviewer(pasteReviewer == null ? null : request -> pasteReviewer.reviewPaste(request)
                .map(action -> new TerminalPasteReviewRequest.Draft(action, request.text())));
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
                ? TerminalPanel::defaultPastePolicyDecision
                : pastePolicyEvaluator;
        log.debug("Terminal paste policy evaluator configured evaluator={}", this.pastePolicyEvaluator.getClass()
                                                                                                      .getName());
    }

    /** Captures a validity check for the input target before entering paste review. */
    public void setPasteTargetGuard(Supplier<BooleanSupplier> pasteTargetGuard) {
        this.pasteTargetGuard = pasteTargetGuard;
    }

    /**
     * Default paste policy used when the application has not installed a custom
     * evaluator.
     * The policy rejects multiline text only in reject mode, sends any finding
     * to review in confirm mode, and otherwise allows the paste.
     */
    private static TerminalPastePolicyDecision defaultPastePolicyDecision(TerminalPastePolicyContext context) {
        List<String> findingCodes = context.inspectionResult()
                                           .findings()
                                           .stream()
                                           .map(finding -> finding.code())
                                           .distinct()
                                           .toList();
        if (context.hasFinding("paste.multiline") && context.policy() == TerminalPastePolicy.REJECT_MULTILINE) {
            return TerminalPastePolicyDecision.deny("paste.multiline.rejected", findingCodes);
        }
        if (context.inspectionResult()
                   .hasFindings() && context.policy() == TerminalPastePolicy.CONFIRM_MULTILINE) {
            return TerminalPastePolicyDecision.review("paste.findings.review", findingCodes);
        }
        return TerminalPastePolicyDecision.allow("paste.allowed", findingCodes);
    }

    /**
     * Returns whether special keys sent to server is true for the current state.
     */
    public boolean specialKeysSentToServer() {
        return specialKeysSentToServer;
    }

    /**
     * Updates the set special keys sent to server value.
     */
    public void setSpecialKeysSentToServer(boolean specialKeysSentToServer) {
        if (this.specialKeysSentToServer == specialKeysSentToServer) {
            return;
        }
        this.specialKeysSentToServer = specialKeysSentToServer;
        log.info("Terminal special-key routing changed sentToServer={}", specialKeysSentToServer);
        specialKeyModeListeners.forEach(listener -> listener.accept(specialKeysSentToServer));
    }

    /**
     * Handles the add special key mode listener operation.
     */
    public void addSpecialKeyModeListener(Consumer<Boolean> listener) {
        specialKeyModeListeners.add(listener);
    }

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
        if (text.isEmpty() && frozenSelection == null && selectionAnchor == null) {
            text = visibleText();
        }
        log.info("Terminal copy requested characters={} lines={}", text.length(), lineCount(text));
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

    private Clipboard clipboard() {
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
        if (localInputBlocked || text == null || text.isEmpty()) return false;
        BooleanSupplier currentTarget = pasteTargetGuard.get();
        BooleanSupplier isCurrent = () -> !localInputBlocked && currentTarget.getAsBoolean() && permitted.getAsBoolean();
        if (!isCurrent.getAsBoolean()) return false;
        var original = assessPaste(text);
        if (!original.canSend()) {
            emitPasteActivity(original.decision(), Optional.empty(), text, "", original.decision().findingCodes());
            return false;
        }
        var candidate = original;
        String textToPaste = text;
        PasteInspectionAction action = PasteInspectionAction.PASTE_AS_IS;
        if (original.decision().outcome() == TerminalPastePolicyOutcome.REVIEW) {
            var draft = pasteReviewer.review(new TerminalPasteReviewRequest(text, original.inspection(), enter,
                    edited -> assessPaste(applyPasteAction(edited.text(), edited.action()))));
            if (!isCurrent.getAsBoolean()) return false;
            action = draft.map(TerminalPasteReviewRequest.Draft::action).orElse(PasteInspectionAction.CANCEL);
            textToPaste = draft.map(edited -> applyPasteAction(edited.text(), edited.action())).orElse("");
            if (textToPaste.isEmpty()) {
                emitPasteActivity(original.decision(), Optional.of(action), text, "", original.decision().findingCodes());
                return false;
            }
            candidate = assessPaste(textToPaste);
            if (!candidate.canSend()) {
                emitPasteActivity(candidate.decision(), Optional.of(action), text, "", candidate.decision().findingCodes());
                return false;
            }
        }
        if (!isCurrent.getAsBoolean() || !allowedText.test(textToPaste)) return false;
        var codes = java.util.stream.Stream.concat(original.decision().findingCodes().stream(),
                candidate.decision().findingCodes().stream()).distinct().toList();
        emitPasteActivity(original.decision(), Optional.of(action), text, textToPaste, codes);
        log.info(
                "Terminal paste requested characters={} lines={} bracketed={} findings={}",
                textToPaste.length(),
                lineCount(textToPaste),
                screen.bracketedPaste(),
                candidate.inspection().findings().size());
        return sendComposedText(textToPaste, enter, bytes -> isCurrent.getAsBoolean() && writer.test(bytes));
    }

    private TerminalPasteReviewRequest.Candidate assessPaste(String text) {
        var inspection = pasteInspector.inspect(text);
        boolean bracketed = screen.bracketedPaste();
        var context = new TerminalPastePolicyContext(preferences.pastePolicy(), inspection, text.length(), lineCount(text), bracketed);
        var decision = Optional.ofNullable(pastePolicyEvaluator.decidePaste(context))
                .orElseGet(() -> defaultPastePolicyDecision(context));
        return new TerminalPasteReviewRequest.Candidate(inspection, decision, bracketed, !text.isEmpty());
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
        VIEWPORT("Viewport"),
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
            case SELECTION -> frozenSelection != null
                    ? frozenSelection.captures().primary()
                    : sampleSelection(selectionMode());
            case VIEWPORT -> sampleLines(viewTopLine(), viewTopLine() + screen.size().rows() - 1);
            case SCROLLBACK -> sampleLines(screen.firstCapturableLine(), screen.scrolledLineCount() + screen.size().rows() - 1);
        };
    }

    private Optional<TerminalCapture> sampleLines(long first, long last) {
        return TerminalCapture.sample(screen, new TerminalCapture.Point(first, 0),
                new TerminalCapture.Point(last, Integer.MAX_VALUE), false);
    }

    public SelectionCaptures captureSelectionModes() {
        if (frozenSelection != null) return frozenSelection.captures();
        var captures = new java.util.EnumMap<SelectionMode, TerminalCapture>(SelectionMode.class);
        for (var mode : SelectionMode.values()) {
            sampleSelection(mode).ifPresent(value -> captures.put(mode, value));
        }
        return new SelectionCaptures(selectionMode(), captures);
    }

    private SelectionMode selectionMode() {
        return rectangularSelection ? SelectionMode.BLOCK : SelectionMode.LINE;
    }

    private void freezeSelection() {
        frozenSelection = null;
        var captures = captureSelectionModes();
        if (!captures.captures().isEmpty()) {
            frozenSelection = new SavedSelection(selectionAnchor, selectionEnd, selectionAlternateScreen, captures);
        }
    }

    private void rememberSelection() {
        if (frozenSelection != null) previousSelection = frozenSelection;
    }

    private Optional<TerminalCapture> sampleSelection(SelectionMode mode) {
        if (selectionAnchor == null || selectionEnd == null || selectionAlternateScreen != screen.alternateScreen()) {
            return Optional.empty();
        }
        return sampleSelection(selectionAnchor, selectionEnd, mode);
    }

    private Optional<TerminalCapture> sampleSelection(SelectionPoint anchor, SelectionPoint end, SelectionMode mode) {
        return TerminalCapture.sample(screen, new TerminalCapture.Point(anchor.row(), anchor.column()),
                new TerminalCapture.Point(end.row(), end.column()), mode == SelectionMode.BLOCK);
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
        return scrollOffset;
    }

    /**
     * Scrolls the view back into scrollback by the given number of lines;
     * negative values scroll towards the live screen.
     */
    public void scrollViewBy(int lines) {
        setScrollOffset(scrollOffset + lines);
    }

    /**
     * Returns the view to the live screen.
     */
    public void scrollToBottom() {
        setScrollOffset(0);
    }

    /** Scrolls to and selects a retained main-screen match. */
    public boolean revealTextMatch(TerminalTextMatch match) {
        long liveTop = screen.scrolledLineCount();
        if (screen.alternateScreen()
                || match.line() < liveTop - screen.scrollbackSize()
                || match.line() >= liveTop + screen.size().rows()
                || match.lastColumn() >= screen.size().columns()) {
            return false;
        }
        setScrollOffset((int) Math.max(0, liveTop - match.line()));
        rememberSelection();
        selectionAnchor = new SelectionPoint(match.firstColumn(), match.line());
        selectionEnd = new SelectionPoint(match.lastColumn(), match.line());
        rectangularSelection = false;
        selectionAlternateScreen = screen.alternateScreen();
        freezeSelection();
        repaint();
        return true;
    }

    private void setScrollOffset(int offset) {
        final int maximum = screen.alternateScreen() ? 0 : screen.scrollbackSize();
        final int clamped = Math.clamp(offset, 0, maximum);
        if (clamped != scrollOffset) {
            scrollOffset = clamped;
            log.trace("Terminal view scrolled offset={} scrollback={}", scrollOffset, screen.scrollbackSize());
            repaint();
        }
        synchronizeScrollBar();
    }

    /**
     * Keeps a scrolled-back view anchored on the same history lines while new
     * output scrolls the screen; a view at the bottom keeps following output.
     */
    private void followOutputScroll() {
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
    private long viewTopLine() {
        return screen.scrolledLineCount() - scrollOffset;
    }

    private int scrollBarWidth() {
        return scrollBar.getPreferredSize().width;
    }

    private int contentAreaWidth() {
        return Math.max(0, getWidth() - scrollBarWidth());
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void doLayout() {
        final int width = scrollBarWidth();
        scrollBar.setBounds(Math.max(0, getWidth() - width), 0, width, getHeight());
    }

    /**
     * {@inheritDoc}
     */
    @Override
    protected void paintComponent(Graphics graphics) {
        Graphics2D graphics2d = (Graphics2D) graphics.create();
        try {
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
                    scrollOffset);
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
        if (selectionAnchor == null || selectionEnd == null || selectionAlternateScreen != screen.alternateScreen()) {
            return false;
        }
        final long row = viewTopLine() + viewRow;
        SelectionPoint start = SELECTION_ORDER.compare(selectionAnchor, selectionEnd) <= 0 ? selectionAnchor : selectionEnd;
        SelectionPoint end = start == selectionAnchor ? selectionEnd : selectionAnchor;
        if (row < start.row() || row > end.row()) {
            return false;
        }
        if (rectangularSelection) {
            return column >= Math.min(start.column(), end.column()) && column <= Math.max(start.column(), end.column());
        }
        int from = row == start.row() ? start.column() : 0;
        int to = row == end.row() ? end.column() : screen.size()
                                                         .columns() - 1;
        return column >= from && column <= to;
    }

    private void installInputHandling() {
        addMouseListener(new MouseAdapter() {

            /**
             * {@inheritDoc}
             */
            @Override
            public void mousePressed(MouseEvent event) {
                if (javax.swing.SwingUtilities.isLeftMouseButton(event)) requestFocusInWindow();
                if (emitMouseEvent(event)) return;
                if (!javax.swing.SwingUtilities.isLeftMouseButton(event)) {
                    showLocalPopup(event);
                    return;
                }
                if (activateHyperlink(event)) return;
                selectingWithMouse = true;
                rememberSelection();
                frozenSelection = null;
                rectangularSelection = event.isAltDown();
                selectionAlternateScreen = screen.alternateScreen();
                SelectionPoint point = selectionPoint(event);
                if (event.getClickCount() >= 3) {
                    selectionAnchor = new SelectionPoint(0, point.row());
                    selectionEnd = new SelectionPoint(screen.size()
                                                            .columns() - 1, point.row());
                } else if (event.getClickCount() == 2) {
                    selectWord(point);
                } else {
                    selectionAnchor = point;
                    selectionEnd = point;
                }
                repaint();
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
                if (!selectingWithMouse) {
                    return;
                }
                selectingWithMouse = false;
                if (event.getClickCount() <= 1) {
                    selectionEnd = selectionPoint(event);
                }
                freezeSelection();
                repaint();
            }

            @Override public void mouseExited(MouseEvent event) {
                updateLinkCursor(null, 0);
            }
        });
        addMouseMotionListener(new MouseAdapter() {
            @Override
            public void mouseDragged(MouseEvent event) {
                if (emitMouseEvent(event) || !selectingWithMouse) {
                    return;
                }
                frozenSelection = null;
                selectionEnd = selectionPoint(event);
                repaint();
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
        addMouseWheelListener(this::handleMouseWheel);
        addKeyListener(new KeyAdapter() {
            @Override
            public void keyTyped(KeyEvent event) {
                handleKeyTyped(event);
            }

            /**
             * {@inheritDoc}
             */
            @Override
            public void keyPressed(KeyEvent event) {
                if (event.getKeyCode() == KeyEvent.VK_CONTROL) updateLinkCursor(pointerLocation, event.getModifiersEx());
                handleKeyPressed(event);
            }

            @Override public void keyReleased(KeyEvent event) {
                if (event.getKeyCode() == KeyEvent.VK_CONTROL) updateLinkCursor(pointerLocation, event.getModifiersEx());
            }
        });
        getActionMap().put("copy-visible", new javax.swing.AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent event) {
                copyVisibleTextToClipboard();
            }
        });
        getActionMap().put("paste-clipboard", new javax.swing.AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent event) {
                pasteClipboardText(TerminalInputSource.KEYBOARD);
            }
        });
        for (KeyStroke keyStroke : COPY_KEY_STROKES) {
            getInputMap(WHEN_FOCUSED).put(keyStroke, "copy-visible");
        }
        for (KeyStroke keyStroke : PASTE_KEY_STROKES) {
            getInputMap(WHEN_FOCUSED).put(keyStroke, "paste-clipboard");
        }
        installTerminalSpecialKeyBindings();
    }

    /**
     * Emits the emit mouse event event after applying bounds and policy rules.
     */
    private void installTerminalSpecialKeyBindings() {
        int[] modifiers = {
                0,
                KeyEvent.SHIFT_DOWN_MASK,
                KeyEvent.ALT_DOWN_MASK,
                KeyEvent.CTRL_DOWN_MASK,
                KeyEvent.SHIFT_DOWN_MASK | KeyEvent.ALT_DOWN_MASK,
                KeyEvent.SHIFT_DOWN_MASK | KeyEvent.CTRL_DOWN_MASK,
                KeyEvent.ALT_DOWN_MASK | KeyEvent.CTRL_DOWN_MASK,
                KeyEvent.SHIFT_DOWN_MASK | KeyEvent.ALT_DOWN_MASK | KeyEvent.CTRL_DOWN_MASK
        };
        for (int keyCode : TERMINAL_SPECIAL_KEY_CODES) {
            for (int modifier : modifiers) {
                String actionName = "terminal-special-" + keyCode + '-' + modifier;
                getInputMap(WHEN_FOCUSED).put(KeyStroke.getKeyStroke(keyCode, modifier), actionName);
                getActionMap().put(actionName, new javax.swing.AbstractAction() {

                    /**
                     * {@inheritDoc}
                     */
                    @Override
                    public void actionPerformed(java.awt.event.ActionEvent event) {
                        handleTerminalSpecialKey(keyCode, modifier);
                    }
                });
            }
        }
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
            if (inputMode.mouseAllowed() && screen.alternateScrollMode() && screen.mouseTrackingMode() == TerminalMouseTrackingMode.NONE) {
                final int keyCode = rotation < 0 ? KeyEvent.VK_UP : KeyEvent.VK_DOWN;
                final int presses = Math.abs(rotation) * WHEEL_SCROLL_LINES;
                inputEncoder.encodePressedKey(keyCode, 0, screen.applicationCursorKeys(), screen.applicationKeypad())
                            .ifPresent(bytes -> {
                                for (int press = 0; press < presses; press++) {
                                    emitInput(TerminalInputSource.MOUSE, bytes);
                                }
                            });
            }
            return;
        }
        scrollViewBy(-rotation * WHEEL_SCROLL_LINES);
    }

    private boolean emitMouseEvent(MouseEvent event) {
        if (!inputMode.mouseAllowed() || event.isShiftDown()) {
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
            emitInput(TerminalInputSource.MOUSE, bytes);
        });
        return encoded.isPresent();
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
                refreshTerminalSize();
                repaintImmediately();
            }
        });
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
    private void notifyTerminalSizeListeners() {
        TerminalSize size = lastReportedSize;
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
     * Handles a key press that is not routed through the special-key bindings.
     * <p>
     * Handled presses are consumed so that window accelerators and menu
     * mnemonics do not fire for keys the terminal already sent.
     * The key-typed event that some platforms emit after a handled press (for
     * example the letter after Alt+letter) is suppressed so the key is not sent
     * twice.
     */
    private void handleKeyPressed(KeyEvent event) {
        suppressNextKeyTyped = false;
        if (handleCaptureSelectionKey(event)) {
            event.consume();
            return;
        }
        if (isTerminalSpecialKey(event.getKeyCode()) || isLocalShortcut(event)) {
            return;
        }
        if (!specialKeysSentToServer && isTerminalControlKey(event)) {
            return;
        }
        if (isApplicationShortcut(event)) {
            return;
        }
        inputEncoder.encode(event, screen.applicationCursorKeys(), screen.applicationKeypad())
                    .ifPresent(bytes -> {
                        emitKeyboardInput(event, bytes);
                        event.consume();
                        suppressNextKeyTyped = true;
                    });
    }

    private boolean handleCaptureSelectionKey(KeyEvent event) {
        int modifiers = event.getModifiersEx() & SHORTCUT_MODIFIER_MASK;
        int selectionModifiers = KeyEvent.CTRL_DOWN_MASK | KeyEvent.SHIFT_DOWN_MASK;
        if (modifiers != selectionModifiers || specialKeysSentToServer) {
            return false;
        }
        int horizontal = 0;
        int vertical = 0;
        switch (event.getKeyCode()) {
            case KeyEvent.VK_LEFT -> horizontal = -1;
            case KeyEvent.VK_RIGHT -> horizontal = 1;
            case KeyEvent.VK_UP -> vertical = -1;
            case KeyEvent.VK_DOWN -> vertical = 1;
            default -> { return false; }
        }
        long first = screen.firstCapturableLine();
        long last = screen.scrolledLineCount() + screen.size().rows() - 1;
        if (selectionAnchor == null || selectionEnd == null || selectionAlternateScreen != screen.alternateScreen()
                || selectionAnchor.row() < first || selectionEnd.row() < first) {
            rememberSelection();
            selectionAnchor = new SelectionPoint(screen.cursor().column(), screen.scrolledLineCount() + screen.cursor().row());
            selectionEnd = selectionAnchor;
            rectangularSelection = false;
            selectionAlternateScreen = screen.alternateScreen();
        }
        long row = Math.clamp(selectionEnd.row() + vertical, first, last);
        int column = Math.clamp(selectionEnd.column() + horizontal, 0, screen.capturableLineColumns(row) - 1);
        selectionEnd = new SelectionPoint(column, row);
        freezeSelection();
        long top = viewTopLine();
        if (row < top) {
            setScrollOffset((int) (screen.scrolledLineCount() - row));
        } else if (row >= top + screen.size().rows()) {
            setScrollOffset((int) (screen.scrolledLineCount() + screen.size().rows() - row - 1));
        }
        repaint();
        return true;
    }

    /**
     * Handles a key-typed event carrying printable text.
     */
    private void handleKeyTyped(KeyEvent event) {
        if (suppressNextKeyTyped) {
            suppressNextKeyTyped = false;
            event.consume();
            return;
        }
        inputEncoder.encode(event, screen.applicationCursorKeys(), screen.applicationKeypad())
                    .ifPresent(bytes -> {
                        emitKeyboardInput(event, bytes);
                        event.consume();
                    });
    }

    private void emitKeyboardInput(KeyEvent event, byte[] bytes) {
        if (!inputMode.keyboardAllowed()) return;
        scrollToBottom();
        emitPresentationKeyLabel(event);
        log.trace(
                "Terminal keyboard input emitted kind={} keyCode={} modifiers={} bytes={}",
                inputKind(event),
                event.getKeyCode(),
                event.getModifiersEx(),
                bytes.length);
        emitInput(TerminalInputSource.KEYBOARD, bytes);
    }

    /**
     * Returns whether the key press is a terminal-local clipboard shortcut
     * handled by the panel's focused key bindings.
     */
    private boolean isLocalShortcut(KeyEvent event) {
        final KeyStroke keyStroke = KeyStroke.getKeyStroke(event.getKeyCode(), event.getModifiersEx() & SHORTCUT_MODIFIER_MASK);
        return COPY_KEY_STROKES.contains(keyStroke) || PASTE_KEY_STROKES.contains(keyStroke);
    }

    /**
     * Returns whether the key press is Ctrl+Shift+letter, which is reserved for
     * application shortcuts instead of being sent as a control character.
     */
    private boolean isApplicationShortcut(KeyEvent event) {
        final int modifiers = event.getModifiersEx() & SHORTCUT_MODIFIER_MASK;
        final int keyCode = event.getKeyCode();
        return modifiers == (KeyEvent.CTRL_DOWN_MASK | KeyEvent.SHIFT_DOWN_MASK)
                && keyCode >= KeyEvent.VK_A
                && keyCode <= KeyEvent.VK_Z;
    }

    /**
     * Emits the emit presentation key label event after applying bounds and policy rules.
     */
    private void emitPresentationKeyLabel(KeyEvent event) {
        if (presentationKeystrokeMode == PresentationKeystrokeMode.NONE) {
            return;
        }
        if (event.getID() == KeyEvent.KEY_PRESSED && isPresentationSpecialKey(event)) {
            emitSpecialKeyPresentation(inputKind(event));
            activatePresentationFollowing();
            return;
        }
        if (presentationKeystrokeMode != PresentationKeystrokeMode.SPECIAL_AND_FOLLOWING || !presentationFollowingActive) {
            return;
        }
        if (event.getID() == KeyEvent.KEY_TYPED) {
            String label = printablePresentationLabel(event.getKeyChar());
            if (!label.isBlank()) {
                emitSpecialKeyPresentation(label);
                activatePresentationFollowing();
            }
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    protected boolean processKeyBinding(KeyStroke keyStroke, KeyEvent event, int condition, boolean pressed) {
        if (pressed
                && condition == WHEN_FOCUSED
                && event.getID() == KeyEvent.KEY_PRESSED
                && handleScrollbackKey(event)) {
            return true;
        }
        if (pressed
                && condition == WHEN_FOCUSED
                && event.getID() == KeyEvent.KEY_PRESSED
                && isTerminalSpecialKey(event.getKeyCode())) {
            return handleTerminalSpecialKey(event.getKeyCode(), event.getModifiersEx());
        }
        return super.processKeyBinding(keyStroke, event, condition, pressed);
    }

    /**
     * Handles Shift+PageUp and Shift+PageDown as local scrollback paging on the
     * main screen.
     */
    private boolean handleScrollbackKey(KeyEvent event) {
        if ((event.getModifiersEx() & SHORTCUT_MODIFIER_MASK) != KeyEvent.SHIFT_DOWN_MASK || screen.alternateScreen()) {
            return false;
        }
        final int page = Math.max(1, screen.size()
                                           .rows() - 1);
        return switch (event.getKeyCode()) {
            case KeyEvent.VK_PAGE_UP -> {
                scrollViewBy(page);
                yield true;
            }
            case KeyEvent.VK_PAGE_DOWN -> {
                scrollViewBy(-page);
                yield true;
            }
            default -> false;
        };
    }

    /**
     * Returns whether is terminal special key is true for the current state.
     */
    private boolean isTerminalSpecialKey(int keyCode) {
        for (int specialKeyCode : TERMINAL_SPECIAL_KEY_CODES) {
            if (specialKeyCode == keyCode) {
                return true;
            }
        }
        return false;
    }

    boolean handleTerminalSpecialKey(int keyCode, int modifiersEx) {
        if (!specialKeysSentToServer || !isTerminalSpecialKey(keyCode)) {
            return false;
        }
        if (!inputMode.keyboardAllowed()) return true;
        inputEncoder.encodePressedKey(keyCode, modifiersEx, screen.applicationCursorKeys(), screen.applicationKeypad())
                    .ifPresent(bytes -> {
                        scrollToBottom();
                        if (presentationKeystrokeMode != PresentationKeystrokeMode.NONE) {
                            emitSpecialKeyPresentation(inputKind(keyCode, modifiersEx));
                            activatePresentationFollowing();
                        }
                        emitInput(TerminalInputSource.KEYBOARD, bytes);
                    });
        return true;
    }

    private void emitSpecialKeyPresentation(String label) {
        specialKeyPresentationListeners.forEach(listener -> listener.accept(label));
    }

    /**
     * Coordinates the input kind helper behavior for the surrounding workflow.
     */
    private String inputKind(int keyCode, int modifiersEx) {
        String keyName = switch (keyCode) {
            case KeyEvent.VK_ENTER -> "Enter";
            case KeyEvent.VK_BACK_SPACE -> "Backspace";
            case KeyEvent.VK_TAB -> "Tab";
            case KeyEvent.VK_ESCAPE -> "Esc";
            case KeyEvent.VK_DELETE -> "Delete";
            case KeyEvent.VK_UP -> "↑";
            case KeyEvent.VK_DOWN -> "↓";
            case KeyEvent.VK_RIGHT -> "→";
            case KeyEvent.VK_LEFT -> "←";
            case KeyEvent.VK_HOME -> "Home";
            case KeyEvent.VK_END -> "End";
            case KeyEvent.VK_PAGE_UP -> "PgUp";
            case KeyEvent.VK_PAGE_DOWN -> "PgDn";
            default -> KeyEvent.getKeyText(keyCode);
        };
        String modifiers = modifierText(modifiersEx);
        return modifiers.isEmpty() ? keyName : modifiers + keyName;
    }

    /**
     * Coordinates the activate presentation following helper behavior for the surrounding workflow.
     */
    private void activatePresentationFollowing() {
        if (presentationKeystrokeMode == PresentationKeystrokeMode.SPECIAL_AND_FOLLOWING) {
            presentationFollowingActive = true;
            presentationFollowingTimer.restart();
        }
    }

    private boolean emitInput(TerminalInputSource source, byte[] bytes) {
        boolean accepted = true;
        for (TerminalInputListener listener : inputListeners) {
            accepted &= listener.acceptInput(source, bytes);
        }
        return accepted;
    }

    /**
     * Coordinates the modifier text helper behavior for the surrounding workflow.
     */
    private String modifierText(int modifiersEx) {
        StringBuilder text = new StringBuilder();
        if ((modifiersEx & KeyEvent.CTRL_DOWN_MASK) != 0) {
            text.append("Ctrl+");
        }
        if ((modifiersEx & KeyEvent.ALT_DOWN_MASK) != 0) {
            text.append("Alt+");
        }
        if ((modifiersEx & KeyEvent.SHIFT_DOWN_MASK) != 0) {
            text.append("Shift+");
        }
        if ((modifiersEx & KeyEvent.META_DOWN_MASK) != 0) {
            text.append("Meta+");
        }
        return text.toString();
    }

    private boolean isPresentationSpecialKey(KeyEvent event) {
        return isTerminalControlKey(event) || isAltPrintableKey(event);
    }

    /**
     * Returns whether is alt printable key is true for the current state.
     */
    private boolean isAltPrintableKey(KeyEvent event) {
        if ((event.getModifiersEx() & KeyEvent.ALT_DOWN_MASK) == 0) {
            return false;
        }
        if ((event.getModifiersEx() & (KeyEvent.CTRL_DOWN_MASK | KeyEvent.META_DOWN_MASK)) != 0) {
            return false;
        }
        int keyCode = event.getKeyCode();
        return (keyCode >= KeyEvent.VK_A && keyCode <= KeyEvent.VK_Z)
                || (keyCode >= KeyEvent.VK_0 && keyCode <= KeyEvent.VK_9);
    }

    /**
     * Returns whether is terminal control key is true for the current state.
     */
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

    private boolean activateHyperlink(MouseEvent event) {
        if (event.getButton() != MouseEvent.BUTTON1 || event.getClickCount() != 1
                || !isLinkModifier(event.getModifiersEx())) return false;
        return linkAt(event.getPoint()).filter(hyperlinkActivationHandler::activate).isPresent();
    }

    private void showLocalPopup(MouseEvent event) {
        if (!event.isPopupTrigger()) return;
        if (isShowing()) localPopupAt(event.getPoint()).show(this, event.getX(), event.getY());
        event.consume();
    }

    javax.swing.JPopupMenu localPopupAt(java.awt.Point point) {
        var menu = new javax.swing.JPopupMenu();
        boolean selection = frozenSelection != null || selectionAnchor != null;
        var copy = new javax.swing.JMenuItem(selection ? "Copy Selection" : "Copy Visible Text");
        copy.setEnabled(selection ? !selectedText().isEmpty() : !visibleText().isBlank());
        copy.addActionListener(action -> copyVisibleTextToClipboard());
        menu.add(copy);
        if (captureRequestHandler != null) {
            var capture = new javax.swing.JMenuItem("Use capture");
            capture.addActionListener(action -> captureRequestHandler.run());
            menu.add(capture);
        }
        var paste = new javax.swing.JMenuItem("Paste");
        boolean ready = pasteTargetGuard.get().getAsBoolean();
        boolean deviceAvailable = inputMode.keyboardAllowed() || inputMode.mouseAllowed();
        paste.setEnabled(ready && deviceAvailable && hasClipboardText());
        if (!paste.isEnabled()) {
            paste.setToolTipText(!ready ? "Open or reconnect the session to paste."
                    : !deviceAvailable ? "Enable keyboard or mouse input using the session input menu."
                    : "Copy text to the clipboard to paste it here.");
        }
        paste.addActionListener(action -> pasteClipboardText());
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
            return clipboard().isDataFlavorAvailable(DataFlavor.stringFlavor);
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
        if (getCursor().getType() != cursor) setCursor(Cursor.getPredefinedCursor(cursor));
    }

    private static boolean isLinkModifier(int modifiers) {
        return (modifiers & (KeyEvent.CTRL_DOWN_MASK | KeyEvent.ALT_DOWN_MASK | KeyEvent.ALT_GRAPH_DOWN_MASK | KeyEvent.META_DOWN_MASK))
                == KeyEvent.CTRL_DOWN_MASK;
    }

    private Optional<TerminalHyperlinkActivation> linkAt(java.awt.Point position) {
        var point = visibleCell(position);
        if (point == null) return Optional.empty();
        long top = viewTopLine();
        long line = top + point.row();
        var cell = screen.lineCellAt(point.column(), line);
        var link = cell.hyperlink();
        if (link == null) return Optional.empty();
        long epoch = screen.captureEpoch();
        return Optional.of(new TerminalHyperlinkActivation(link.uri(), link.id(), point.column(), point.row(),
                () -> screen.captureEpoch() == epoch && viewTopLine() == top && point.equals(visibleCell(position))
                        && screen.lineCellAt(point.column(), line) == cell));
    }

    private TerminalPoint visibleCell(java.awt.Point position) {
        int border = contentInset();
        var metrics = getFontMetrics(getFont());
        int x = position.x - border;
        int y = position.y - border;
        if (x < 0 || y < 0 || position.x >= contentAreaWidth() - border || position.y >= getHeight() - border) return null;
        int column = x / Math.max(1, metrics.charWidth('W'));
        int row = y / Math.max(1, metrics.getHeight());
        return column < screen.size().columns() && row < screen.size().rows() ? new TerminalPoint(column, row) : null;
    }

    private void emitPasteActivity(
            TerminalPastePolicyDecision policyDecision,
            Optional<PasteInspectionAction> selectedAction,
            String originalText,
            String emittedText,
            List<String> findingCodes
    ) {
        TerminalPasteActivity activity = new TerminalPasteActivity(
                policyDecision.outcome(),
                selectedAction,
                policyDecision.reason(),
                originalText.length(),
                emittedText.length(),
                lineCount(originalText),
                lineCount(emittedText),
                screen.bracketedPaste(),
                findingCodes);
        log.debug("Terminal paste activity emitted outcome={} selectedAction={} originalCharacters={} emittedCharacters={} findingCount={}",
                activity.outcome(),
                activity.selectedAction()
                        .orElse(null),
                activity.originalCharacterCount(),
                activity.emittedCharacterCount(),
                findingCodes.size());
        pasteActivityListeners.forEach(listener -> listener.onTerminalPasteActivity(activity));
    }

    /**
     * Coordinates the input kind helper behavior for the surrounding workflow.
     */
    private String inputKind(KeyEvent event) {
        if (event.getID() == KeyEvent.KEY_TYPED) {
            return printablePresentationLabel(event.getKeyChar());
        }
        if (isTerminalControlKey(event)) {
            return inputKind(event.getKeyCode(), event.getModifiersEx());
        }
        if (isAltPrintableKey(event)) {
            return inputKind(event.getKeyCode(), event.getModifiersEx());
        }
        return inputKind(event.getKeyCode(), event.getModifiersEx());
    }

    /**
     * Coordinates the printable presentation label helper behavior for the surrounding workflow.
     */
    private String printablePresentationLabel(char character) {
        if (character == KeyEvent.CHAR_UNDEFINED || Character.isISOControl(character)) {
            return "";
        }
        return Character.toString(character);
    }

    /**
     * Coordinates the line count helper behavior for the surrounding workflow.
     */
    private int lineCount(String text) {
        if (text.isEmpty()) {
            return 0;
        }
        int lines = 1;
        for (int index = 0; index < text.length(); index++) {
            char character = text.charAt(index);
            if (character == '\r') {
                lines++;
                if (index + 1 < text.length() && text.charAt(index + 1) == '\n') {
                    index++;
                }
            } else if (character == '\n') {
                lines++;
            }
        }
        return lines;
    }

    /**
     * Applies the action selected by paste policy or user review.
     *
     * @return transformed text to emit, or an empty string when the action cancels
     * or diverts the paste
     */
    private String applyPasteAction(String text, PasteInspectionAction action) {
        return switch (action) {
            case CANCEL, OPEN_IN_COMMAND_EDITOR -> "";
            case PASTE_AS_IS -> text;
            case PASTE_LINE_BY_LINE -> pasteLineByLine(text);
            case STRIP_FINAL_NEWLINE -> stripFinalLineBreak(text);
        };
    }

    /**
     * Coordinates the paste line by line helper behavior for the surrounding workflow.
     */
    private String pasteLineByLine(String text) {
        StringBuilder result = new StringBuilder(text.length());
        for (int index = 0; index < text.length(); index++) {
            char character = text.charAt(index);
            if (character == '\r') {
                result.append('\r');
                if (index + 1 < text.length() && text.charAt(index + 1) == '\n') {
                    index++;
                }
            } else if (character == '\n') {
                result.append('\r');
            } else {
                result.append(character);
            }
        }
        return result.toString();
    }

    /**
     * Coordinates the strip final line break helper behavior for the surrounding workflow.
     */
    private String stripFinalLineBreak(String text) {
        if (text.endsWith("\r\n")) {
            return text.substring(0, text.length() - 2);
        }
        if (text.endsWith("\n") || text.endsWith("\r")) {
            return text.substring(0, text.length() - 1);
        }
        return text;
    }

    private SelectionPoint selectionPoint(MouseEvent event) {
        TerminalPoint point = terminalPoint(event);
        return new SelectionPoint(point.column(), viewTopLine() + point.row());
    }

    /**
     * Coordinates the terminal point helper behavior for the surrounding workflow.
     */
    private TerminalPoint terminalPoint(MouseEvent event) {
        FontMetrics metrics = getFontMetrics(getFont());
        int cellWidth = Math.max(1, metrics.charWidth('W'));
        int cellHeight = Math.max(1, metrics.getHeight());
        int border = contentInset();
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

    /**
     * Coordinates the select word helper behavior for the surrounding workflow.
     */
    private void selectWord(SelectionPoint point) {
        String line = screen.absoluteLineText(point.row(), 0, screen.size()
                                                                   .columns() - 1);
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

    /**
     * Carries selection point data across Swing terminal boundaries.
     */
    private record SelectionPoint(int column, long row) {
    }

    private record SavedSelection(SelectionPoint anchor, SelectionPoint end, boolean alternateScreen,
                                  SelectionCaptures captures) {}

    private static final Comparator<SelectionPoint> SELECTION_ORDER = Comparator.comparingLong(SelectionPoint::row)
                                                                                .thenComparingInt(SelectionPoint::column);
}
