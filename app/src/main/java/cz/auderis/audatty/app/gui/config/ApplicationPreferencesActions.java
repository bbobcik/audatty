package cz.auderis.audatty.app.gui.config;

import cz.auderis.corusco.annotations.command.UiAction;

/**
 * Annotated preference dialog actions used by generated Corusco command metadata.
 */
final class ApplicationPreferencesActions {

    private final Runnable chooseTerminalFont;
    private final Runnable chooseTitleFont;
    private final Runnable chooseTitleForegroundColor;
    private final Runnable chooseTitleBackgroundColor;

    ApplicationPreferencesActions(
            Runnable chooseTerminalFont,
            Runnable chooseTitleFont,
            Runnable chooseTitleForegroundColor,
            Runnable chooseTitleBackgroundColor
    ) {
        this.chooseTerminalFont = chooseTerminalFont;
        this.chooseTitleFont = chooseTitleFont;
        this.chooseTitleForegroundColor = chooseTitleForegroundColor;
        this.chooseTitleBackgroundColor = chooseTitleBackgroundColor;
    }

    @UiAction(id = "preferences/application/terminal-font/choose")
    void chooseTerminalFont() {
        chooseTerminalFont.run();
    }

    @UiAction(id = "preferences/application/title-font/choose")
    void chooseTitleFont() {
        chooseTitleFont.run();
    }

    @UiAction(id = "preferences/application/title-foreground/choose")
    void chooseTitleForegroundColor() {
        chooseTitleForegroundColor.run();
    }

    @UiAction(id = "preferences/application/title-background/choose")
    void chooseTitleBackgroundColor() {
        chooseTitleBackgroundColor.run();
    }

}
