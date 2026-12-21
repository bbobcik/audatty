package cz.auderis.audatty.app.gui.session;

import cz.auderis.audatty.app.gui.GuiPalette;
import cz.auderis.audatty.app.gui.connection.ConnectionTreeCellRenderer;
import cz.auderis.audatty.app.gui.connection.NodeIcon;
import cz.auderis.audatty.app.gui.connection.NodeIconKind;
import cz.auderis.audatty.app.gui.WorkspaceIcon;
import cz.auderis.audatty.app.session.SessionAttentionWatch;
import cz.auderis.audatty.app.session.ShellTimeout;

import javax.swing.Icon;
import java.awt.Color;

/** Adapts live session state to an immutable connection-tree presentation. */
public final class SessionTreePresentation {
    private SessionTreePresentation() {}

    public static ConnectionTreeCellRenderer.SessionRow row(Object value) {
        if (!(value instanceof ActiveSessionNode session)) return null;
        var warning = session.timeoutWarning();
        String state = session.stateLabel();
        boolean locked = session.coordinator().snippetInstallationActive();
        if (locked) state += " · Input blocked by the snippet wizard";
        if (session.shellHeld()) state += " · Shell held";
        if (warning != null) state += " · " + ShellTimeout.describe(warning);
        if (!session.shellTimeoutDiagnostic().isBlank()) state += " · " + session.shellTimeoutDiagnostic();
        if (session.armedTmuxPanes() > 0) state += " · " + ShellTimeout.describeArmed(session.armedTmuxPanes());
        var watch = session.coordinator().attentionWatch();
        var marker = watch.marker();
        Icon attention = switch (marker) {
            case NONE -> null;
            case PROMINENT -> WorkspaceIcon.NOTIFICATION_PENDING;
            case ACKNOWLEDGED -> WorkspaceIcon.NOTIFICATION_ACKNOWLEDGED;
        };
        if (attention != null) {
            var alert = watch.latestAlert();
            state += alert.reason() == SessionAttentionWatch.Reason.OSC
                    ? " · Terminal notification" : " · Output resumed after " + alert.quietSeconds() + " seconds";
            if (marker == SessionAttentionWatch.Marker.ACKNOWLEDGED) {
                state += " · Acknowledged";
            }
        }
        if (session.coordinator().desktopSudo().flatMap(approval -> approval.pendingRequest()).isPresent()) {
            state += " · Sudo approval pending";
            if (attention == null) attention = WorkspaceIcon.KEY;
        }
        return new ConnectionTreeCellRenderer.SessionRow(
                (warning == null ? "" : warning.text() + "  ") + session.displayLabel(),
                session.displayLabel() + " · " + state,
                session.targetLabel() + " · " + state + (session.remoteTitle().isBlank() ? "" : " · " + session.remoteTitle()),
                locked ? beside(icon(session), WorkspaceIcon.SNIPPET_LOCK) : icon(session), attention == null && warning != null ? ShellTimeoutIndicator.icon(warning) : attention, false);
    }

    private static Icon beside(Icon connection, Icon lock) {
        return new Icon() {
            public int getIconWidth() { return connection.getIconWidth() + 3 + lock.getIconWidth(); }
            public int getIconHeight() { return Math.max(connection.getIconHeight(), lock.getIconHeight()); }
            public void paintIcon(java.awt.Component owner, java.awt.Graphics graphics, int x, int y) {
                connection.paintIcon(owner, graphics, x, y); lock.paintIcon(owner, graphics, x + connection.getIconWidth() + 3, y);
            }
        };
    }

    private static Icon icon(ActiveSessionNode session) {
        if (session.isRetiring()) {
            return session.retirementFailed()
                    ? new NodeIcon(GuiPalette.FAILURE.ink(), NodeIconKind.SESSION_CLOSE_FAILED)
                    : new NodeIcon(GuiPalette.SECONDARY.ink(), NodeIconKind.SESSION_DISCONNECTING);
        }
        return switch (session.status().connectionState()) {
            case CONNECTED -> session.shellHeld()
                    ? new NodeIcon(GuiPalette.HELD.ink(), NodeIconKind.SESSION_HELD)
                    : new NodeIcon(GuiPalette.CONNECTED.ink(), NodeIconKind.SESSION_ACTIVE);
            case CONNECTING -> new NodeIcon(GuiPalette.ATTENTION.ink(), NodeIconKind.SESSION_CONNECTING);
            case DISCONNECTING -> new NodeIcon(GuiPalette.SECONDARY.ink(), NodeIconKind.SESSION_DISCONNECTING);
            case DISCONNECTED -> new NodeIcon(GuiPalette.SECONDARY.ink(), NodeIconKind.SESSION_DISCONNECTED);
            case FAILED -> new NodeIcon(GuiPalette.FAILURE.ink(), NodeIconKind.SESSION_FAILED);
        };
    }
}
