package cz.auderis.audatty.terminal.core;

/**
 * Replays {@link TerminalOperation} events into a {@link TerminalScreen}.
 * <p>
 * {@link TerminalParser} normally mutates a screen directly while also
 * publishing operations.
 * This listener is useful for mirrors, diagnostics, and tests that need to
 * rebuild equivalent screen state from the operation stream without re-parsing
 * the original byte stream.
 */

public final class TerminalOperationApplier implements TerminalOperationListener {

    private final TerminalScreen screen;

    /**
     * Creates an applier for the target screen that should receive replayed
     * operations.
     */
    public TerminalOperationApplier(TerminalScreen screen) {
        if (screen == null) {
            throw new IllegalArgumentException("Terminal screen must be specified");
        }
        this.screen = screen;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void onTerminalOperation(TerminalOperation operation) {
        switch (operation.type()) {
            case PRINT_TEXT -> printText(operation.attribute("text"));
            case CONTROL -> applyControl(operation.attribute("name"));
            case CURSOR_MOVE -> screen.moveCursorBy(operation.intAttribute("columns", 0), operation.intAttribute("rows", 0));
            case CURSOR_POSITION -> screen.moveCursorTo(operation.intAttribute("column", 0), operation.intAttribute("row", 0));
            case ERASE_DISPLAY -> screen.eraseDisplay(operation.intAttribute("count", 0));
            case ERASE_LINE -> screen.eraseLine(operation.intAttribute("count", 0));
            case ERASE_CHARACTERS -> screen.eraseCharacters(operation.intAttribute("count", 1));
            case INSERT_CHARACTERS -> screen.insertCharacters(operation.intAttribute("count", 1));
            case DELETE_CHARACTERS -> screen.deleteCharacters(operation.intAttribute("count", 1));
            case INSERT_LINES -> screen.insertLines(operation.intAttribute("count", 1));
            case DELETE_LINES -> screen.deleteLines(operation.intAttribute("count", 1));
            case SCROLL -> applyScroll(operation);
            case SCROLL_REGION -> applyScrollRegion(operation);
            case MODE -> applyMode(operation.attribute("name"), operation.booleanAttribute("enabled", false));
            case STYLE -> screen.setCurrentStyle(style(operation));
            case CURSOR_SHAPE -> screen.setCursorShape(shape(operation.intAttribute("count", 0)));
            case SAVE_CURSOR -> screen.saveCursor();
            case RESTORE_CURSOR -> screen.restoreCursor();
        }
    }

    private void printText(String text) {
        text.codePoints()
            .forEach(screen::putCodePoint);
    }

    /**
     * Applies named control operations emitted by the parser.
     */
    private void applyControl(String name) {
        switch (name) {
            case "backspace" -> screen.backspace();
            case "tab" -> screen.tab();
            case "line-feed", "index" -> screen.lineFeed();
            case "carriage-return" -> screen.carriageReturn();
            case "next-line" -> {
                screen.lineFeed();
                screen.carriageReturn();
            }
            case "reverse-index" -> screen.reverseIndex();
            default -> {
            }
        }
    }

    /**
     * Applies the apply scroll operation to the current state.
     */
    private void applyScroll(TerminalOperation operation) {
        int count = operation.intAttribute("count", 1);
        if ("down".equals(operation.attribute("direction"))) {
            screen.scrollDown(count);
        } else {
            screen.scrollUp(count);
        }
    }

    /**
     * Applies the apply scroll region operation to the current state.
     */
    private void applyScrollRegion(TerminalOperation operation) {
        if (!operation.attributes()
                      .containsKey("top")) {
            screen.resetScrollRegion();
            return;
        }
        screen.setScrollRegion(operation.intAttribute("top", 0), operation.intAttribute("bottom", screen.size()
                                                                                                        .rows() - 1));
    }

    /**
     * Applies parser-emitted terminal mode changes to the replay screen.
     */
    private void applyMode(String name, boolean enabled) {
        switch (name) {
            case "application-keypad" -> screen.setApplicationKeypad(enabled);
            case "application-cursor-keys" -> screen.setApplicationCursorKeys(enabled);
            case "focus-reporting" -> screen.setFocusReporting(enabled);
            case "synchronized-output" -> screen.setSynchronizedOutput(enabled);
            case "cursor-visible" -> screen.setCursorVisible(enabled);
            case "mouse-normal" -> screen.setMouseTrackingMode(enabled ? TerminalMouseTrackingMode.NORMAL : TerminalMouseTrackingMode.NONE);
            case "mouse-button-event" -> screen.setMouseTrackingMode(enabled ? TerminalMouseTrackingMode.BUTTON_EVENT : TerminalMouseTrackingMode.NONE);
            case "mouse-any-event" -> screen.setMouseTrackingMode(enabled ? TerminalMouseTrackingMode.ANY_EVENT : TerminalMouseTrackingMode.NONE);
            case "sgr-mouse" -> screen.setSgrMouseMode(enabled);
            case "bracketed-paste" -> screen.setBracketedPaste(enabled);
            case "alternate-screen" -> screen.setAlternateScreen(enabled);
            default -> {
            }
        }
    }

    /**
     * Coordinates the style helper behavior for the surrounding workflow.
     */
    private TerminalTextStyle style(TerminalOperation operation) {
        return new TerminalTextStyle(
                color(operation, "foreground"),
                color(operation, "background"),
                operation.booleanAttribute("bold", false),
                operation.booleanAttribute("faint", false),
                operation.booleanAttribute("italic", false),
                operation.booleanAttribute("underline", false),
                operation.booleanAttribute("strikethrough", false),
                operation.booleanAttribute("inverse", false),
                operation.booleanAttribute("blink", false),
                operation.booleanAttribute("invisible", false),
                operation.booleanAttribute("overline", false),
                underlineStyle(operation));
    }

    private TerminalUnderlineStyle underlineStyle(TerminalOperation operation) {
        try {
            return TerminalUnderlineStyle.valueOf(operation.attributes()
                                                           .getOrDefault("underlineStyle", ""));
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }

    /**
     * Coordinates the shape helper behavior for the surrounding workflow.
     */
    private TerminalCursorShape shape(int value) {
        return switch (value) {
            case 1, 2 -> TerminalCursorShape.BLOCK;
            case 3, 4 -> TerminalCursorShape.UNDERLINE;
            case 5, 6 -> TerminalCursorShape.BAR;
            default -> TerminalCursorShape.DEFAULT;
        };
    }

    /**
     * Coordinates the color helper behavior for the surrounding workflow.
     */
    private TerminalColor color(TerminalOperation operation, String prefix) {
        return switch (operation.attribute(prefix + ".type")) {
            case "indexed" -> TerminalColor.indexed(operation.intAttribute(prefix + ".index", 0));
            case "rgb" -> TerminalColor.rgb(
                    operation.intAttribute(prefix + ".red", 0),
                    operation.intAttribute(prefix + ".green", 0),
                    operation.intAttribute(prefix + ".blue", 0));
            default -> TerminalColor.defaults();
        };
    }

}
