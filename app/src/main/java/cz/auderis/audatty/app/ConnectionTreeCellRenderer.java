package cz.auderis.audatty.app;

import cz.auderis.audatty.ssh.SshConnectionState;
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
            setIcon(sessionIcon(session));
        }
        var definitions = tags.apply((DefaultMutableTreeNode) value);
        Icon chips = ConnectionTagChips.icon(definitions, getFontMetrics(getFont()));
        if (chips != null && getIcon() != null) {
            Icon original = getIcon();
            setIcon(new Icon() {
                @Override public int getIconWidth() { return original.getIconWidth() + 5 + chips.getIconWidth(); }
                @Override public int getIconHeight() { return Math.max(original.getIconHeight(), chips.getIconHeight()); }
                @Override public void paintIcon(Component owner, Graphics graphics, int x, int y) {
                    original.paintIcon(owner, graphics, x, y + (getIconHeight() - original.getIconHeight()) / 2);
                    chips.paintIcon(owner, graphics, x + original.getIconWidth() + 5, y);
                }
            });
            setToolTipText(definitions.stream().map(TagDefinition::label).collect(java.util.stream.Collectors.joining(", ", "Tags: ", "")));
        } else {
            setToolTipText(null);
        }
        return component;
    }

    private Icon sessionIcon(ActiveSessionNode session) {
        if (session.isRetiring()) {
            return session.retirementFailed
                    ? new NodeIcon(new Color(197, 76, 70), NodeIconKind.SESSION_RECONNECT_FAILED)
                    : new NodeIcon(new Color(132, 141, 151), NodeIconKind.SESSION_DISCONNECTED);
        }
        if (session.status.connectionState() == SshConnectionState.FAILED && session.coordinator.canReconnect()) {
            return new NodeIcon(new Color(197, 76, 70), NodeIconKind.SESSION_RECONNECT_FAILED);
        }
        if (session.status.connectionState() == SshConnectionState.DISCONNECTED) {
            return new NodeIcon(new Color(132, 141, 151), NodeIconKind.SESSION_DISCONNECTED);
        }
        return new NodeIcon(new Color(68, 157, 99), NodeIconKind.SESSION_ACTIVE);
    }
}
