package cz.auderis.audatty.app.gui.connection;

import cz.auderis.audatty.app.gui.GuiPalette;
import cz.auderis.audatty.app.session.ExecutionContext;
import cz.auderis.audatty.settings.TagDefinition;

import javax.swing.Icon;
import javax.swing.JTree;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeCellRenderer;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.event.MouseEvent;
import java.util.List;
import java.util.function.Function;

/**
 * Provides connection tree cell renderer behavior for the surrounding package.
 */
public final class ConnectionTreeCellRenderer extends DefaultTreeCellRenderer {
    private static final long serialVersionUID = 1L;
    private static final Color NEUTRAL_ICON = GuiPalette.NEUTRAL.ink();
    private final transient Function<DefaultMutableTreeNode, List<TagDefinition>> tags;
    private final transient Function<ServerNode, ExecutionContext.Environment> environment;
    private final transient Function<Object, SessionRow> sessions;
    private final transient ConnectionTreeTagIcons rowTags = new ConnectionTreeTagIcons();

    /** Presents one session. {@code displayed} marks the terminal that main-window session commands act on. */
    public record SessionRow(String text, String accessibleName, String details, Icon icon, Icon warning, boolean displayed) {
        public SessionRow asDisplayed() {
            return new SessionRow(text, accessibleName + " · Displayed", details + " · Displayed", icon, warning, true);
        }
    }

    public ConnectionTreeCellRenderer(Function<DefaultMutableTreeNode, List<TagDefinition>> tags,
                               Function<ServerNode, ExecutionContext.Environment> environment,
                               Function<Object, SessionRow> sessions) {
        this.tags = tags;
        this.environment = environment;
        this.sessions = sessions;
        putClientProperty("html.disable", true);
    }

    @Override
    public Component getTreeCellRendererComponent(JTree tree, Object value, boolean selected, boolean expanded, boolean leaf, int row, boolean hasFocus) {
        setFont(null);
        Component component = super.getTreeCellRendererComponent(tree, value, selected, expanded, leaf, row, hasFocus);
        var node = (DefaultMutableTreeNode) value;
        Object userObject = node.getUserObject();
        SessionRow session = sessions.apply(userObject);
        if (session != null && session.displayed()) setFont(tree.getFont().deriveFont(java.awt.Font.BOLD));
        String details = "";
        String accessibleName = getText();
        if (userObject instanceof ApplicationNode) {
            setIcon(new NodeIcon(GuiPalette.NEUTRAL.ink(), NodeIconKind.APPLICATION));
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
            int width = tree.getVisibleRect().width - getFontMetrics(getFont()).charWidth('m') * (node.getLevel() + 4);
            setText(width > 0 ? cz.auderis.audatty.app.gui.SessionCaption.shorten(session.text(), getFontMetrics(getFont()), width)
                    : session.text());
            accessibleName = session.accessibleName();
            details = session.text() + " · " + session.details();
        }
        if (session != null && session.warning() != null) {
            setIcon(beside(getIcon(), session.warning()));
        }
        rowTags.update(tags.apply(node));
        getAccessibleContext().setAccessibleName(rowTags.describe(accessibleName));
        details = rowTags.describe(details);
        setToolTipText(details.isEmpty() ? null : details);
        return component;
    }

    @Override
    public Dimension getPreferredSize() {
        return rowTags.reserveSpace(super.getPreferredSize());
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        super.paintComponent(graphics);
        rowTags.paint(this, graphics);
    }

    @Override
    public String getToolTipText(MouseEvent event) {
        return rowTags.tooltip(this, event, super.getToolTipText(event));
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
