package cz.auderis.audatty.app;

final class CommandEditorModel {

    private CommandEditorModel() {
    }

    static boolean canSend(String text) {
        return text != null && !text.isEmpty();
    }

    static String exact(String text) {
        return text == null ? "" : text;
    }

    static String withEnter(String text) {
        String exact = exact(text);
        if (exact.isEmpty() || exact.endsWith("\n")) {
            return exact;
        }
        return exact + '\n';
    }

}
