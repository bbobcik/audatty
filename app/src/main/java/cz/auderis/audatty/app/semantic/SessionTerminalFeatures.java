package cz.auderis.audatty.app.semantic;

public record SessionTerminalFeatures(
        boolean focusReporting,
        String cursorShape,
        boolean bracketedPaste,
        boolean synchronizedOutput,
        String mouseMode) {

    public SessionTerminalFeatures {
        if (cursorShape == null || cursorShape.isBlank()) {
            cursorShape = "DEFAULT";
        }
        if (mouseMode == null || mouseMode.isBlank()) {
            mouseMode = "NONE";
        }
    }

    public static SessionTerminalFeatures defaults() {
        return new SessionTerminalFeatures(false, "DEFAULT", false, false, "NONE");
    }

    public SessionTerminalFeatures withMode(String mode, boolean enabled) {
        return switch (mode) {
            case "focus-reporting" -> new SessionTerminalFeatures(enabled, cursorShape, bracketedPaste, synchronizedOutput, mouseMode);
            case "bracketed-paste" -> new SessionTerminalFeatures(focusReporting, cursorShape, enabled, synchronizedOutput, mouseMode);
            case "synchronized-output" -> new SessionTerminalFeatures(focusReporting, cursorShape, bracketedPaste, enabled, mouseMode);
            case "mouse-normal" -> new SessionTerminalFeatures(focusReporting, cursorShape, bracketedPaste, synchronizedOutput, enabled ? "NORMAL" : "NONE");
            case "mouse-button-event" -> new SessionTerminalFeatures(focusReporting, cursorShape, bracketedPaste, synchronizedOutput, enabled ? "BUTTON_EVENT" : "NONE");
            case "mouse-any-event" -> new SessionTerminalFeatures(focusReporting, cursorShape, bracketedPaste, synchronizedOutput, enabled ? "ANY_EVENT" : "NONE");
            default -> this;
        };
    }

    public SessionTerminalFeatures withCursorShape(String cursorShape) {
        return new SessionTerminalFeatures(focusReporting, cursorShape, bracketedPaste, synchronizedOutput, mouseMode);
    }

}
