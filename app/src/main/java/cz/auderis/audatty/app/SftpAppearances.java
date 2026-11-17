package cz.auderis.audatty.app;

import cz.auderis.audatty.app.session.ExecutionContext;
import cz.auderis.audatty.app.gui.sftp.SftpPaneAppearance;
import java.awt.Color;

final class SftpAppearances {
    private SftpAppearances() {}

    static SftpPaneAppearance profile(String ownColor, Integer ownWidth, ExecutionContext.Environment environment) {
        Color color = ownColor != null && ownWidth != null && ownWidth > 0
                ? Color.decode(ownColor) : ConnectionTreeCellRenderer.profileColor(environment);
        return new SftpPaneAppearance(color, ConnectionTreeCellRenderer.profileIcon(environment));
    }
}
