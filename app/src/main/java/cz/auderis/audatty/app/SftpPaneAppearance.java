package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.WorkspaceIcon;

import javax.swing.Icon;
import javax.swing.UIManager;
import javax.swing.border.LineBorder;
import java.awt.Color;

record SftpPaneAppearance(Color color, Icon icon) {
    private static final int WIDTH = 2;

    static SftpPaneAppearance profile(String ownColor, Integer ownWidth, ExecutionContext.Environment environment) {
        Color color = ownColor != null && ownWidth != null && ownWidth > 0
                ? Color.decode(ownColor) : ConnectionTreeCellRenderer.profileColor(environment);
        return new SftpPaneAppearance(color, ConnectionTreeCellRenderer.profileIcon(environment));
    }

    static SftpPaneAppearance local() {
        Icon computer = UIManager.getIcon("FileView.computerIcon");
        return new SftpPaneAppearance(ConnectionTreeCellRenderer.profileColor(ExecutionContext.Environment.UNSPECIFIED),
                computer == null ? WorkspaceIcon.CONNECTIONS : computer);
    }

    LineBorder border() { return new LineBorder(color, WIDTH); }
}
