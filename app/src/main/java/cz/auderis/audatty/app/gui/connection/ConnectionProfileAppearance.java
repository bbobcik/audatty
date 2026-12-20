package cz.auderis.audatty.app.gui.connection;

import cz.auderis.audatty.app.gui.GuiPalette;
import cz.auderis.audatty.app.session.ExecutionContext;

import javax.swing.Icon;
import java.awt.Color;

/** Shared profile colors and icons for connection presentation. */
public final class ConnectionProfileAppearance {
    private ConnectionProfileAppearance() {}

    public static Color color(ExecutionContext.Environment environment) {
        return switch (environment) {
            case PRODUCTION -> GuiPalette.PRODUCTION.ink();
            case TEST -> GuiPalette.ATTENTION.ink();
            case DEVELOPMENT -> GuiPalette.DEVELOPMENT.ink();
            case UNSPECIFIED -> GuiPalette.NEUTRAL.ink();
        };
    }

    public static Icon icon(ExecutionContext.Environment environment) {
        return new NodeIcon(color(environment), NodeIconKind.SERVER);
    }
}
