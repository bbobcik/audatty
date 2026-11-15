package cz.auderis.audatty.app;

import cz.auderis.audatty.settings.TagDefinition;
import cz.auderis.audatty.app.gui.WorkspaceIcon;

import javax.swing.Icon;
import javax.swing.JTree;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeCellRenderer;
import java.awt.Color;
import java.awt.Component;
import java.awt.Graphics;
import java.util.List;
import java.util.function.Function;

/**
 * Provides connection tree cell renderer behavior for the surrounding package.
 */
final class ConnectionTreeCellRenderer extends DefaultTreeCellRenderer {
    private static final long serialVersionUID = 1L;
    private final transient Function<DefaultMutableTreeNode, List<TagDefinition>> tags;

    ConnectionTreeCellRenderer(Function<DefaultMutableTreeNode, List<TagDefinition>> tags) {
        this.tags = tags;
        putClientProperty("html.disable", true);
    }

    @Override
    public Component getTreeCellRendererComponent(JTree tree, Object value, boolean selected, boolean expanded, boolean leaf, int row, boolean hasFocus) {
        Component component = super.getTreeCellRendererComponent(tree, value, selected, expanded, leaf, row, hasFocus);
        Object userObject = ((DefaultMutableTreeNode) value).getUserObject();
        if (userObject instanceof ApplicationNode) {
            setIcon(new NodeIcon(new Color(89, 101, 120), NodeIconKind.APPLICATION));
        } else if (userObject instanceof GroupNode) {
            setIcon(new NodeIcon(new Color(212, 154, 42), NodeIconKind.GROUP));
        } else if (userObject instanceof ServerNode) {
            setIcon(new NodeIcon(new Color(74, 128, 191), NodeIconKind.SERVER));
        } else if (userObject instanceof ActiveSessionNode session) {
            var warning = session.timeoutWarning;
            setIcon(warning == null ? sessionIcon(session) : beside(sessionIcon(session), WorkspaceIcon.ALARM));
            String environment = session.appearance().environmentText();
            setText((warning == null ? "" : warning.text() + "  ") + session.displayLabel()
                    + ("Unclassified".equals(environment) ? "" : " · " + environment));
        }
        String timeout = userObject instanceof ActiveSessionNode session && session.timeoutWarning != null
                ? " · " + ShellTimeout.describe(session.timeoutWarning) : "";
        if (userObject instanceof ActiveSessionNode session && !session.shellTimeoutDiagnostic.isBlank()) {
            timeout += " · " + session.shellTimeoutDiagnostic;
        }
        if (userObject instanceof ActiveSessionNode session && session.armedTmuxPanes > 0) {
            timeout += " · " + ShellTimeout.describeArmed(session.armedTmuxPanes);
        }
        getAccessibleContext().setAccessibleName(userObject instanceof ActiveSessionNode session
                ? session.displayLabel() + " · " + session.appearance().accessibleEnvironment() + " · " + session.stateLabel()
                    + timeout
                : getText());
        var definitions = tags.apply((DefaultMutableTreeNode) value);
        Icon chips = ConnectionTagChips.icon(definitions, getFontMetrics(getFont()));
        if (chips != null && getIcon() != null) {
            setIcon(userObject instanceof ActiveSessionNode session && session.timeoutWarning != null
                    ? beside(beside(sessionIcon(session), chips), WorkspaceIcon.ALARM) : beside(getIcon(), chips));
            setToolTipText(definitions.stream().map(TagDefinition::label)
                    .collect(java.util.stream.Collectors.joining(", ", "Tags: ", timeout)));
        } else if (userObject instanceof ActiveSessionNode session) {
            setToolTipText(session.targetLabel() + " · " + session.stateLabel()
                    + (session.remoteTitle.isBlank() ? "" : " · " + session.remoteTitle) + timeout);
        } else {
            setToolTipText(null);
        }
        return component;
    }

    private static Icon beside(Icon first, Icon second) {
        return new Icon() {
            @Override public int getIconWidth() { return first.getIconWidth() + 5 + second.getIconWidth(); }
            @Override public int getIconHeight() { return Math.max(first.getIconHeight(), second.getIconHeight()); }
            @Override public void paintIcon(Component owner, Graphics graphics, int x, int y) {
                first.paintIcon(owner, graphics, x, y + (getIconHeight() - first.getIconHeight()) / 2);
                second.paintIcon(owner, graphics, x + first.getIconWidth() + 5, y + (getIconHeight() - second.getIconHeight()) / 2);
            }
        };
    }

    private Icon sessionIcon(ActiveSessionNode session) {
        if (session.isRetiring()) {
            return session.retirementFailed
                    ? new NodeIcon(new Color(197, 76, 70), NodeIconKind.SESSION_CLOSE_FAILED)
                    : new NodeIcon(new Color(132, 141, 151), NodeIconKind.SESSION_DISCONNECTING);
        }
        return switch (session.status.connectionState()) {
            case CONNECTED -> new NodeIcon(new Color(68, 157, 99), NodeIconKind.SESSION_ACTIVE);
            case CONNECTING -> new NodeIcon(new Color(176, 126, 36), NodeIconKind.SESSION_CONNECTING);
            case DISCONNECTING -> new NodeIcon(new Color(132, 141, 151), NodeIconKind.SESSION_DISCONNECTING);
            case DISCONNECTED -> new NodeIcon(new Color(132, 141, 151), NodeIconKind.SESSION_DISCONNECTED);
            case FAILED -> new NodeIcon(new Color(197, 76, 70), NodeIconKind.SESSION_FAILED);
        };
    }
}
