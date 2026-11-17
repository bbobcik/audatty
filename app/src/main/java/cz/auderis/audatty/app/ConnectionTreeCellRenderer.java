package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.connection.ConnectionTagChips;
import cz.auderis.audatty.app.gui.connection.NodeIcon;
import cz.auderis.audatty.app.gui.connection.NodeIconKind;
import cz.auderis.audatty.app.gui.connection.ConnectionProfileAppearance;


import cz.auderis.audatty.app.session.ExecutionContext;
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
    private final transient Function<Object, SessionRow> sessions;

    record SessionRow(String text, String accessibleName, String details, Icon icon, Icon warning) { }

    ConnectionTreeCellRenderer(Function<DefaultMutableTreeNode, List<TagDefinition>> tags,
                               Function<ServerNode, ExecutionContext.Environment> environment,
                               Function<Object, SessionRow> sessions) {
        this.tags = tags;
        this.environment = environment;
        this.sessions = sessions;
        putClientProperty("html.disable", true);
    }

    @Override
    public Component getTreeCellRendererComponent(JTree tree, Object value, boolean selected, boolean expanded, boolean leaf, int row, boolean hasFocus) {
        Component component = super.getTreeCellRendererComponent(tree, value, selected, expanded, leaf, row, hasFocus);
        Object userObject = ((DefaultMutableTreeNode) value).getUserObject();
        SessionRow session = sessions.apply(userObject);
        String details = "";
        String accessibleName = getText();
        if (userObject instanceof ApplicationNode) {
            setIcon(new NodeIcon(new Color(89, 101, 120), NodeIconKind.APPLICATION));
        } else if (userObject instanceof GroupNode) {
            setIcon(new NodeIcon(NEUTRAL_ICON, NodeIconKind.GROUP));
        } else if (userObject instanceof ServerNode server) {
            var classification = environment.apply(server);
            setIcon(ConnectionProfileAppearance.icon(classification));
            details = switch (classification) {
                case PRODUCTION -> "Production";
                case TEST -> "Test";
                case DEVELOPMENT -> "Development";
                case UNSPECIFIED -> "";
            };
            if (!details.isEmpty()) accessibleName += " · " + details;
        } else if (session != null) {
            setIcon(session.icon());
            setText(session.text());
            accessibleName = session.accessibleName();
            details = session.details();
        }
        getAccessibleContext().setAccessibleName(accessibleName);
        var definitions = tags.apply((DefaultMutableTreeNode) value);
        Icon chips = ConnectionTagChips.icon(definitions, getFontMetrics(getFont()));
        if (chips != null && getIcon() != null) {
            setIcon(beside(getIcon(), chips));
            details += definitions.stream().map(TagDefinition::label).collect(java.util.stream.Collectors.joining(", ",
                    details.isEmpty() ? "Tags: " : " · Tags: ", ""));
        }
        if (session != null && session.warning() != null) {
            setIcon(beside(getIcon(), session.warning()));
        }
        setToolTipText(details.isEmpty() ? null : details);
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

}
