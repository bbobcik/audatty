package cz.auderis.audatty.app;

/**
 * Carries terminal clipboard request data across desktop application boundaries.
 */

public record TerminalClipboardRequest(
        String selection,
        String text,
        int encodedBytes) {

    public TerminalClipboardRequest {
        selection = selection == null ? "" : selection;
        text = text == null ? "" : text;
        encodedBytes = Math.max(0, encodedBytes);
    }

    int characterCount() {
        return text.length();
    }

    /**
     * Coordinates the line count helper behavior for the surrounding workflow.
     */
    int lineCount() {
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

}
