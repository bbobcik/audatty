package cz.auderis.audatty.app.gui.session;

import cz.auderis.audatty.app.gui.connection.ConnectionTreeCellRenderer;
import cz.auderis.audatty.app.gui.connection.NodeIcon;
import cz.auderis.audatty.app.gui.connection.NodeIconKind;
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
        if (session.shellHeld()) state += " · Shell held";
        if (warning != null) state += " · " + ShellTimeout.describe(warning);
        if (!session.shellTimeoutDiagnostic().isBlank()) state += " · " + session.shellTimeoutDiagnostic();
        if (session.armedTmuxPanes() > 0) state += " · " + ShellTimeout.describeArmed(session.armedTmuxPanes());
        var watch = session.coordinator().attentionWatch();
        var marker = watch.marker();
        Icon attention = switch (marker) {
            case NONE -> null;
            case PROMINENT -> new NodeIcon(new Color(219, 110, 27), NodeIconKind.SESSION_FAILED);
            case ACKNOWLEDGED -> new NodeIcon(new Color(135, 132, 126), NodeIconKind.SESSION_FAILED);
        };
        if (attention != null) {
            var alert = watch.latestAlert();
            state += alert.reason() == cz.auderis.audatty.app.session.SessionAttentionWatch.Reason.OSC
                    ? " · Terminal notification" : " · Output resumed after " + alert.quietSeconds() + " seconds";
            if (marker == cz.auderis.audatty.app.session.SessionAttentionWatch.Marker.ACKNOWLEDGED) {
                state += " · Acknowledged";
            }
        }
        if (session.coordinator().desktopSudo().flatMap(approval -> approval.pendingRequest()).isPresent()) {
            state += " · Sudo approval pending";
            if (attention == null) attention = new NodeIcon(new Color(219, 110, 27), NodeIconKind.SESSION_FAILED);
        }
        return new ConnectionTreeCellRenderer.SessionRow(
                (warning == null ? "" : warning.text() + "  ") + session.displayLabel(),
                session.displayLabel() + " · " + state,
                session.targetLabel() + " · " + state + (session.remoteTitle().isBlank() ? "" : " · " + session.remoteTitle()),
                icon(session), attention == null && warning != null ? ShellTimeoutIndicator.icon(warning) : attention);
    }

    private static Icon icon(ActiveSessionNode session) {
        if (session.isRetiring()) {
            return session.retirementFailed()
                    ? new NodeIcon(new Color(197, 76, 70), NodeIconKind.SESSION_CLOSE_FAILED)
                    : new NodeIcon(new Color(132, 141, 151), NodeIconKind.SESSION_DISCONNECTING);
        }
        return switch (session.status().connectionState()) {
            case CONNECTED -> session.shellHeld()
                    ? new NodeIcon(new Color(109, 82, 171), NodeIconKind.SESSION_HELD)
                    : new NodeIcon(new Color(68, 157, 99), NodeIconKind.SESSION_ACTIVE);
            case CONNECTING -> new NodeIcon(new Color(176, 126, 36), NodeIconKind.SESSION_CONNECTING);
            case DISCONNECTING -> new NodeIcon(new Color(132, 141, 151), NodeIconKind.SESSION_DISCONNECTING);
            case DISCONNECTED -> new NodeIcon(new Color(132, 141, 151), NodeIconKind.SESSION_DISCONNECTED);
            case FAILED -> new NodeIcon(new Color(197, 76, 70), NodeIconKind.SESSION_FAILED);
        };
    }
}
