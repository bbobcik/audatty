package cz.auderis.audatty.app;

import cz.auderis.audatty.app.session.ShellTimeout;
import cz.auderis.audatty.app.gui.WorkspaceIcon;

/** Consistent warning icon for the terminal header and Connections tree. */
final class ShellTimeoutIndicator {
    private ShellTimeoutIndicator() {}

    static WorkspaceIcon icon(ShellTimeout.Warning warning) {
        return switch (warning.protection()) {
            case NONE -> WorkspaceIcon.ALARM;
            case ARMED -> WorkspaceIcon.ALARM_ARMED;
            case ACKNOWLEDGED -> WorkspaceIcon.ALARM_ACKNOWLEDGED;
        };
    }
}
