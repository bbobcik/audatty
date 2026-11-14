package cz.auderis.audatty.app.gui.connection;

import javax.swing.AbstractAction;
import javax.swing.JPopupMenu;
import javax.swing.JTree;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.tree.TreePath;
import java.awt.event.ActionEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.function.Consumer;
import java.util.function.Function;

/** Routes keyboard and pointer commands to the row that initiated them. */
public final class ConnectionTreeActions {
    private ConnectionTreeActions() { }

    public static void install(JTree tree, Consumer<TreePath> activate, Function<TreePath, JPopupMenu> menu) {
        bind(tree, KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "activate-row", () -> {
            var path = tree.getLeadSelectionPath();
            if (path != null) activate.accept(path);
        });
        bind(tree, KeyStroke.getKeyStroke(KeyEvent.VK_F10, InputEvent.SHIFT_DOWN_MASK), "row-menu", () -> {
            var path = tree.getLeadSelectionPath();
            if (path == null) return;
            tree.scrollPathToVisible(path);
            var bounds = tree.getPathBounds(path);
            if (bounds != null) show(tree, menu.apply(path), bounds.x, bounds.y + bounds.height);
        });
        tree.addMouseListener(new MouseAdapter() {
            @Override public void mousePressed(MouseEvent event) { popup(event); }
            @Override public void mouseReleased(MouseEvent event) { popup(event); }

            @Override public void mouseClicked(MouseEvent event) {
                if (event.getClickCount() != 2 || !SwingUtilities.isLeftMouseButton(event)) return;
                var path = tree.getPathForLocation(event.getX(), event.getY());
                if (path != null) activate.accept(path);
            }

            private void popup(MouseEvent event) {
                if (!event.isPopupTrigger()) return;
                var path = tree.getPathForLocation(event.getX(), event.getY());
                if (path != null) show(tree, menu.apply(path), event.getX(), event.getY());
            }
        });
    }

    private static void bind(JTree tree, KeyStroke key, String id, Runnable run) {
        tree.getInputMap().put(key, id);
        tree.getActionMap().put(id, new AbstractAction() {
            @Override public void actionPerformed(ActionEvent event) { run.run(); }
        });
    }

    private static void show(JTree tree, JPopupMenu menu, int x, int y) {
        if (menu != null && menu.getComponentCount() > 0) menu.show(tree, x, y);
    }
}
