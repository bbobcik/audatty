package cz.auderis.audatty.app.gui.connection;

import cz.auderis.audatty.app.session.ExecutionContext;

import javax.swing.Icon;
import java.awt.Color;

/** Shared profile colors and icons for connection presentation. */
public final class ConnectionProfileAppearance {
    private ConnectionProfileAppearance() {}

    public static Color color(ExecutionContext.Environment environment) {
        return switch (environment) {
            case PRODUCTION -> new Color(200, 66, 57);
            case TEST -> new Color(180, 122, 31);
            case DEVELOPMENT -> new Color(32, 132, 130);
            case UNSPECIFIED -> new Color(112, 112, 112);
        };
    }

    public static Icon icon(ExecutionContext.Environment environment) {
        return new NodeIcon(color(environment), NodeIconKind.SERVER);
    }
}
