package cz.auderis.audatty.terminal.swing;

import cz.auderis.audatty.terminal.core.TerminalScreen;
import lombok.extern.slf4j.Slf4j;
import javax.swing.JComponent;
import javax.swing.KeyStroke;
import javax.swing.Timer;
import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** Owns keyboard routing, bindings, and presentation-following state. */
@Slf4j
final class TerminalKeyboardHandler {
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
    private final TerminalPanel panel;
    private final TerminalScreen screen;
    private final TerminalSelection selection;
    private final TerminalInputEncoder inputEncoder;
    private final List<Consumer<String>> specialKeyPresentationListeners = new ArrayList<>();
    private final List<Consumer<Boolean>> specialKeyModeListeners = new ArrayList<>();
    private final Timer presentationFollowingTimer;
    private boolean specialKeysSentToServer = true;
    private PresentationKeystrokeMode presentationKeystrokeMode = PresentationKeystrokeMode.NONE;
    private boolean presentationFollowingActive;
    private boolean suppressNextKeyTyped;

    TerminalKeyboardHandler(TerminalPanel panel, TerminalScreen screen, TerminalSelection selection, TerminalInputEncoder inputEncoder) {
        this.panel = panel;
        this.screen = screen;
        this.selection = selection;
        this.inputEncoder = inputEncoder;
        presentationFollowingTimer = new Timer(PRESENTATION_KEYSTROKE_FOLLOWING_MILLIS, event -> presentationFollowingActive = false);
        presentationFollowingTimer.setRepeats(false);
    }

    public void addSpecialKeyPresentationListener(Consumer<String> listener) {
        if (listener != null) {
            specialKeyPresentationListeners.add(listener);
        }
    }

    public void removeSpecialKeyPresentationListener(Consumer<String> listener) {
        specialKeyPresentationListeners.remove(listener);
    }

    public PresentationKeystrokeMode presentationKeystrokeMode() {
        return presentationKeystrokeMode;
    }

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

    public boolean specialKeysSentToServer() {
        return specialKeysSentToServer;
    }

    public void setSpecialKeysSentToServer(boolean specialKeysSentToServer) {
        if (this.specialKeysSentToServer == specialKeysSentToServer) {
            return;
        }
        this.specialKeysSentToServer = specialKeysSentToServer;
        log.info("Terminal special-key routing changed sentToServer={}", specialKeysSentToServer);
        specialKeyModeListeners.forEach(listener -> listener.accept(specialKeysSentToServer));
    }

    public void addSpecialKeyModeListener(Consumer<Boolean> listener) {
        specialKeyModeListeners.add(listener);
    }

    void installBindings() {
        panel.getActionMap().put("copy-visible", new javax.swing.AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent event) {
                panel.copyVisibleTextToClipboard();
            }
        });
        panel.getActionMap().put("paste-clipboard", new javax.swing.AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent event) {
                panel.pasteClipboardText(TerminalInputSource.KEYBOARD);
            }
        });
        for (KeyStroke keyStroke : COPY_KEY_STROKES) {
            panel.getInputMap(JComponent.WHEN_FOCUSED).put(keyStroke, "copy-visible");
        }
        for (KeyStroke keyStroke : PASTE_KEY_STROKES) {
            panel.getInputMap(JComponent.WHEN_FOCUSED).put(keyStroke, "paste-clipboard");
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
                panel.getInputMap(JComponent.WHEN_FOCUSED).put(KeyStroke.getKeyStroke(keyCode, modifier), actionName);
                panel.getActionMap().put(actionName, new javax.swing.AbstractAction() {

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
     * Handles a key press that is not routed through the special-key bindings.
     * <p>
     * Handled presses are consumed so that window accelerators and menu
     * mnemonics do not fire for keys the terminal already sent.
     * The key-typed event that some platforms emit after a handled press (for
     * example the letter after Alt+letter) is suppressed so the key is not sent
     * twice.
     */
    void handleKeyPressed(KeyEvent event) {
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
        long row = selection.extend(horizontal, vertical);
        long top = panel.viewTopLine();
        if (row < top) {
            panel.setScrollOffset((int) (screen.scrolledLineCount() - row));
        } else if (row >= top + screen.size().rows()) {
            panel.setScrollOffset((int) (screen.scrolledLineCount() + screen.size().rows() - row - 1));
        }
        panel.repaint();
        return true;
    }

    /**
     * Handles a key-typed event carrying printable text.
     */
    void handleKeyTyped(KeyEvent event) {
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
        if (!panel.inputMode().keyboardAllowed()) return;
        panel.scrollToBottom();
        emitPresentationKeyLabel(event);
        log.trace(
                "Terminal keyboard input emitted kind={} keyCode={} modifiers={} bytes={}",
                inputKind(event),
                event.getKeyCode(),
                event.getModifiersEx(),
                bytes.length);
        panel.emitInput(TerminalInputSource.KEYBOARD, bytes);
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
     * Handles Shift+PageUp and Shift+PageDown as local scrollback paging on the
     * main screen.
     */
    boolean handleScrollbackKey(KeyEvent event) {
        if ((event.getModifiersEx() & SHORTCUT_MODIFIER_MASK) != KeyEvent.SHIFT_DOWN_MASK || screen.alternateScreen()) {
            return false;
        }
        final int page = Math.max(1, screen.size()
                                           .rows() - 1);
        return switch (event.getKeyCode()) {
            case KeyEvent.VK_PAGE_UP -> {
                panel.scrollViewBy(page);
                yield true;
            }
            case KeyEvent.VK_PAGE_DOWN -> {
                panel.scrollViewBy(-page);
                yield true;
            }
            default -> false;
        };
    }

    /**
     * Returns whether is terminal special key is true for the current state.
     */
    boolean isTerminalSpecialKey(int keyCode) {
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
        if (!panel.inputMode().keyboardAllowed()) return true;
        inputEncoder.encodePressedKey(keyCode, modifiersEx, screen.applicationCursorKeys(), screen.applicationKeypad())
                    .ifPresent(bytes -> {
                        panel.scrollToBottom();
                        if (presentationKeystrokeMode != PresentationKeystrokeMode.NONE) {
                            emitSpecialKeyPresentation(inputKind(keyCode, modifiersEx));
                            activatePresentationFollowing();
                        }
                        panel.emitInput(TerminalInputSource.KEYBOARD, bytes);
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

}
