package cz.auderis.audatty.app.gui.session;

import cz.auderis.audatty.app.session.ShellTimeout;
import cz.auderis.audatty.app.gui.WorkspaceIcon;

/** Consistent warning icon for the terminal header and Connections tree. */
public final class ShellTimeoutIndicator {
    private ShellTimeoutIndicator() {}

    public static WorkspaceIcon icon(ShellTimeout.Warning warning) {
        return switch (warning.protection()) {
            case NONE -> WorkspaceIcon.ALARM;
            case ARMED -> WorkspaceIcon.ALARM_ARMED;
            case ACKNOWLEDGED -> WorkspaceIcon.ALARM_ACKNOWLEDGED;
        };
    }
}
