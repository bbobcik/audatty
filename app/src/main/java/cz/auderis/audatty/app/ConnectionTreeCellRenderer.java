package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.connection.ConnectionTagChips;

import cz.auderis.audatty.app.gui.session.ActiveSessionNode;

import cz.auderis.audatty.app.gui.session.ShellTimeoutIndicator;

import cz.auderis.audatty.app.session.ExecutionContext;
import cz.auderis.audatty.app.session.ShellTimeout;
import cz.auderis.audatty.settings.TagDefinition;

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
    private static final Color NEUTRAL_ICON = new Color(112, 112, 112);
    private final transient Function<DefaultMutableTreeNode, List<TagDefinition>> tags;
    private final transient Function<ServerNode, ExecutionContext.Environment> environment;

    ConnectionTreeCellRenderer(Function<DefaultMutableTreeNode, List<TagDefinition>> tags,
                               Function<ServerNode, ExecutionContext.Environment> environment) {
        this.tags = tags;
        this.environment = environment;
        putClientProperty("html.disable", true);
    }

    @Override
    public Component getTreeCellRendererComponent(JTree tree, Object value, boolean selected, boolean expanded, boolean leaf, int row, boolean hasFocus) {
        Component component = super.getTreeCellRendererComponent(tree, value, selected, expanded, leaf, row, hasFocus);
        Object userObject = ((DefaultMutableTreeNode) value).getUserObject();
        String details = "";
        String accessibleName = getText();
        if (userObject instanceof ApplicationNode) {
            setIcon(new NodeIcon(new Color(89, 101, 120), NodeIconKind.APPLICATION));
        } else if (userObject instanceof GroupNode) {
            setIcon(new NodeIcon(NEUTRAL_ICON, NodeIconKind.GROUP));
        } else if (userObject instanceof ServerNode server) {
            var classification = environment.apply(server);
            setIcon(profileIcon(classification));
            details = switch (classification) {
                case PRODUCTION -> "Production";
                case TEST -> "Test";
                case DEVELOPMENT -> "Development";
                case UNSPECIFIED -> "";
            };
            if (!details.isEmpty()) accessibleName += " · " + details;
        } else if (userObject instanceof ActiveSessionNode session) {
            var warning = session.timeoutWarning();
            setIcon(sessionIcon(session));
            setText((warning == null ? "" : warning.text() + "  ") + session.displayLabel());
            String state = session.stateLabel();
            if (session.shellHeld()) state += " · Shell held";
            if (warning != null) state += " · " + ShellTimeout.describe(warning);
            if (!session.shellTimeoutDiagnostic().isBlank()) state += " · " + session.shellTimeoutDiagnostic();
            if (session.armedTmuxPanes() > 0) state += " · " + ShellTimeout.describeArmed(session.armedTmuxPanes());
            accessibleName = session.displayLabel() + " · " + state;
            details = session.targetLabel() + " · " + state + (session.remoteTitle().isBlank() ? "" : " · " + session.remoteTitle());
        }
        getAccessibleContext().setAccessibleName(accessibleName);
        var definitions = tags.apply((DefaultMutableTreeNode) value);
        Icon chips = ConnectionTagChips.icon(definitions, getFontMetrics(getFont()));
        if (chips != null && getIcon() != null) {
            setIcon(beside(getIcon(), chips));
            details += definitions.stream().map(TagDefinition::label).collect(java.util.stream.Collectors.joining(", ",
                    details.isEmpty() ? "Tags: " : " · Tags: ", ""));
        }
        if (userObject instanceof ActiveSessionNode session && session.timeoutWarning() != null) {
            setIcon(beside(getIcon(), ShellTimeoutIndicator.icon(session.timeoutWarning())));
        }
        setToolTipText(details.isEmpty() ? null : details);
        return component;
    }

    static Icon profileIcon(ExecutionContext.Environment environment) {
        return new NodeIcon(profileColor(environment), NodeIconKind.SERVER);
    }

    static Color profileColor(ExecutionContext.Environment environment) {
        return switch (environment) {
            case PRODUCTION -> new Color(200, 66, 57);
            case TEST -> new Color(180, 122, 31);
            case DEVELOPMENT -> new Color(32, 132, 130);
            case UNSPECIFIED -> NEUTRAL_ICON;
        };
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
