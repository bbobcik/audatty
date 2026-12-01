package cz.auderis.audatty.app.gui.sftp;

import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import cz.auderis.audatty.settings.SftpNavigationPreferences.Bookmark;
import cz.auderis.audatty.settings.SftpNavigationPreferences.Location;

import javax.swing.JMenu;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPopupMenu;
import java.util.ArrayList;
import java.util.Objects;

/** Shows the bookmarks applicable to the currently selected endpoints. */
final class SftpBookmarkMenu {
    private final SftpWorkspace workspace;
    private final SftpNavigation.Catalog catalog;
    private final SftpNavigation navigation;
    private final SftpBrowser left;
    private final SftpBrowser right;

    SftpBookmarkMenu(SftpWorkspace workspace, SftpNavigation.Catalog catalog, SftpNavigation navigation,
                     SftpBrowser left, SftpBrowser right) {
        this.workspace = workspace;
        this.catalog = catalog;
        this.navigation = navigation;
        this.left = left;
        this.right = right;
    }

    void show(SftpNavigation.Side side) {
        var browser = side == SftpNavigation.Side.LEFT ? left : right;
        var here = location(browser);
        var first = location(left);
        var second = location(right);
        var popup = new JPopupMenu();
        var add = item("Bookmark this folder…", () -> save(browser, here, null));
        add.setEnabled(here != null);
        popup.add(add);
        var addPair = item("Bookmark both folders…", () -> save(browser, first, second));
        addPair.setEnabled(first != null && second != null);
        popup.add(addPair);
        var remove = new JMenu("Remove bookmark");
        for (var bookmark : catalog.read().get().bookmarks()) {
            if (!applicable(bookmark, browser)) continue;
            popup.add(item(bookmark.name(), () -> {
                if (!navigation.openBookmark(bookmark, side, left.endpointKey(), right.endpointKey())) {
                    browser.status.setText("Select the bookmarked endpoints and try again.");
                }
            }));
            remove.add(item(bookmark.name(), () -> catalog.update().apply(value -> {
                var bookmarks = new ArrayList<>(value.bookmarks());
                bookmarks.remove(bookmark);
                return value.withBookmarks(bookmarks);
            }, true)));
        }
        if (remove.getItemCount() > 0) popup.add(remove);
        popup.show(browser.bookmarks, 0, browser.bookmarks.getHeight());
    }

    private boolean applicable(Bookmark bookmark, SftpBrowser browser) {
        return bookmark.second() == null ? bookmark.first().endpoint().equals(browser.endpointKey())
                : bookmark.first().endpoint().equals(left.endpointKey()) && bookmark.second().endpoint().equals(right.endpointKey());
    }

    private void save(SftpBrowser browser, Location first, Location second) {
        if (first == null) return;
        String input = workspace.interact(() -> ResizableOptionPane.showInputDialog(browser.owner(),
                "Name the selected location.", "SFTP Bookmark", JOptionPane.PLAIN_MESSAGE));
        if (input == null || input.isBlank() || workspace.isClosed()) return;
        if (second == null ? !first.equals(location(browser))
                : !first.equals(location(left)) || !second.equals(location(right))) return;
        var bookmark = new Bookmark(input, first, second);
        boolean exists = catalog.read().get().bookmarks().stream().anyMatch(old -> old.name().equals(bookmark.name())
                && old.first().endpoint().equals(first.endpoint())
                && Objects.equals(old.second() == null ? null : old.second().endpoint(), second == null ? null : second.endpoint()));
        if (exists) {
            browser.status.setText("Choose a different bookmark name for these endpoints.");
            return;
        }
        catalog.update().apply(value -> {
            var bookmarks = new ArrayList<>(value.bookmarks());
            bookmarks.add(bookmark);
            return value.withBookmarks(bookmarks);
        }, true);
    }

    private static Location location(SftpBrowser browser) {
        var key = browser.endpointKey();
        return key == null ? null : browser.current().map(listing -> new Location(key, listing.path().path())).orElse(null);
    }

    private static JMenuItem item(String label, Runnable action) {
        var item = new JMenuItem();
        item.putClientProperty("html.disable", true);
        item.setText(label);
        item.addActionListener(ignored -> action.run());
        return item;
    }
}
