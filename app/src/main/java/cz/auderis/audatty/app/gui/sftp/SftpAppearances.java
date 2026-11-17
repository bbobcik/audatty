package cz.auderis.audatty.app.gui.sftp;

import cz.auderis.audatty.app.session.ExecutionContext;
import cz.auderis.audatty.app.gui.connection.ConnectionProfileAppearance;
import java.awt.Color;

public final class SftpAppearances {
    private SftpAppearances() {}

    public static SftpPaneAppearance profile(String ownColor, Integer ownWidth, ExecutionContext.Environment environment) {
        Color color = ownColor != null && ownWidth != null && ownWidth > 0
                ? Color.decode(ownColor) : ConnectionProfileAppearance.color(environment);
        return new SftpPaneAppearance(color, ConnectionProfileAppearance.icon(environment));
    }
}
