package cz.auderis.audatty.app;

import cz.auderis.audatty.ssh.SshConnectionState;

import javax.swing.Icon;
import javax.swing.JTree;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeCellRenderer;
import java.awt.Color;
import java.awt.Component;

/**
 * Provides connection tree cell renderer behavior for the surrounding package.
 */
final class ConnectionTreeCellRenderer extends DefaultTreeCellRenderer {
    private static final long serialVersionUID = 1L;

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
        return component;
    }

    private Icon sessionIcon(ActiveSessionNode session) {
        if (session.status.connectionState() == SshConnectionState.FAILED && session.coordinator.canReconnect()) {
            return new NodeIcon(new Color(197, 76, 70), NodeIconKind.SESSION_RECONNECT_FAILED);
        }
        if (session.status.connectionState() == SshConnectionState.DISCONNECTED) {
            return new NodeIcon(new Color(132, 141, 151), NodeIconKind.SESSION_DISCONNECTED);
        }
        return new NodeIcon(new Color(68, 157, 99), NodeIconKind.SESSION_ACTIVE);
    }
}
