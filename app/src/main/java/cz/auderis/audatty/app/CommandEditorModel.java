package cz.auderis.audatty.app;

/**
 * Provides command editor model behavior for desktop application code.
 */

final class CommandEditorModel {

    private CommandEditorModel() {
    }

    static boolean canSend(String text) {
        return text != null && !text.isEmpty();
    }

    /**
     * Coordinates the with enter helper behavior for the surrounding workflow.
     */
    static String withEnter(String text) {
        String exact = exact(text);
        if (exact.isEmpty() || exact.endsWith("\n")) {
            return exact;
        }
        return exact + '\n';
    }

    static String exact(String text) {
        return text == null ? "" : text;
    }

}
