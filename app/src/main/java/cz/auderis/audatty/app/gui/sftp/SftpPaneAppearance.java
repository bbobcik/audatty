package cz.auderis.audatty.app.gui.sftp;

import cz.auderis.audatty.app.gui.WorkspaceIcon;
import javax.swing.Icon;
import javax.swing.UIManager;
import javax.swing.border.LineBorder;
import java.awt.Color;

/** Resolved visual identity supplied by desktop composition. */
public record SftpPaneAppearance(Color color, Icon icon) {
    SftpPaneAppearance local() {
        Icon computer = UIManager.getIcon("FileView.computerIcon");
        return new SftpPaneAppearance(color, computer == null ? WorkspaceIcon.CONNECTIONS : computer);
    }

    LineBorder border() { return new LineBorder(color, 2); }
}
