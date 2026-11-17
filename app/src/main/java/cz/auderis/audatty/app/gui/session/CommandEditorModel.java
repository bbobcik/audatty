package cz.auderis.audatty.app.gui.session;

/**
 * Provides command editor model behavior for desktop application code.
 */

final class CommandEditorModel {

    private CommandEditorModel() {
    }

    static boolean canSend(String text) {
        return text != null && !text.isEmpty();
    }

}
