package cz.auderis.audatty.app.gui.sftp;

import cz.auderis.audatty.settings.SftpNavigationPreferences.Bookmark;
import cz.auderis.audatty.settings.SftpNavigationPreferences.EndpointKey;
import cz.auderis.audatty.settings.SftpNavigationPreferences;
import cz.auderis.audatty.ssh.SftpEndpoint;
import cz.auderis.audatty.ssh.SftpLocation;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;

/** Navigation history and linked roots are scoped to one workspace. */
final class SftpNavigation {
    enum Side {
        LEFT, RIGHT;
        Side other() { return this == LEFT ? RIGHT : LEFT; }
    }

    enum NavigationCause { INITIAL, REMEMBERED, DIRECT, REFRESH, HISTORY, LINKED, BOOKMARK }

    @FunctionalInterface
    interface Navigate {
        void to(Side side, String path, NavigationCause cause);
    }

    @FunctionalInterface
    interface UpdatePreferences {
        boolean apply(UnaryOperator<SftpNavigationPreferences> change, boolean persistNow);
    }

    record Catalog(Supplier<SftpNavigationPreferences> read, UpdatePreferences update) {
        static Catalog transientCatalog() {
            var value = new java.util.concurrent.atomic.AtomicReference<>(SftpNavigationPreferences.empty());
            return new Catalog(value::get, (change, ignored) -> {
                value.updateAndGet(change);
                return true;
            });
        }
    }

    private final Navigate navigate;
    private final Consumer<Side> cancelFollow;
    private final EnumMap<Side, History> histories = new EnumMap<>(Side.class);
    private final EnumMap<Side, SftpLocation> roots = new EnumMap<>(Side.class);

    SftpNavigation(Navigate navigate, Consumer<Side> cancelFollow) {
        this.navigate = navigate;
        this.cancelFollow = cancelFollow;
        for (var side : Side.values()) histories.put(side, new History());
    }

    boolean linked() { return !roots.isEmpty(); }
    List<SftpLocation> history(Side side) { return List.copyOf(histories.get(side).paths); }
    Optional<SftpLocation> current(Side side) { return histories.get(side).current(); }
    boolean canBack(Side side) { return histories.get(side).index > 0; }
    boolean canForward(Side side) {
        var history = histories.get(side);
        return history.index >= 0 && history.index + 1 < history.paths.size();
    }

    void back(Side side) {
        if (canBack(side)) historyMove(side, -1);
    }

    void forward(Side side) {
        if (canForward(side)) historyMove(side, 1);
    }

    private void historyMove(Side side, int delta) {
        var history = histories.get(side);
        history.pending = history.index + delta;
        navigate.to(side, history.paths.get(history.pending).path(), NavigationCause.HISTORY);
    }

    boolean setLinked(boolean enabled) {
        clearLinked();
        if (!enabled) return false;
        for (var side : Side.values()) current(side).ifPresent(path -> roots.put(side, path));
        if (roots.size() != Side.values().length) roots.clear();
        return linked();
    }

    void endpointChanged(Side side) {
        clearLinked();
        histories.put(side, new History());
    }

    void committed(Side side, SftpLocation location, NavigationCause cause) {
        var history = histories.get(side);
        boolean changed = history.current().filter(location::equals).isEmpty();
        history.record(location, cause);
        if (!changed || !linked() || cause == NavigationCause.LINKED || cause == NavigationCause.BOOKMARK) return;
        var relative = relative(roots.get(side), location);
        var other = side.other();
        var target = relative.flatMap(parts -> resolve(roots.get(other), parts));
        if (target.isEmpty()) clearLinked();
        else if (current(other).map(SftpLocation::path).filter(target.get()::equals).isEmpty()) {
            navigate.to(other, target.get(), NavigationCause.LINKED);
        } else {
            cancelFollow.accept(other);
        }
    }

    void failed(Side side, NavigationCause cause) {
        histories.get(side).pending = -1;
        if (cause == NavigationCause.LINKED) clearLinked();
    }

    boolean openBookmark(Bookmark bookmark, Side side, EndpointKey left, EndpointKey right) {
        var first = bookmark.first();
        var second = bookmark.second();
        if (second == null) {
            if (!first.endpoint().equals(side == Side.LEFT ? left : right)) return false;
            navigate.to(side, first.path(), NavigationCause.DIRECT);
            return true;
        }
        if (!first.endpoint().equals(left) || !second.endpoint().equals(right)) return false;
        clearLinked();
        navigate.to(Side.LEFT, first.path(), NavigationCause.BOOKMARK);
        navigate.to(Side.RIGHT, second.path(), NavigationCause.BOOKMARK);
        return true;
    }

    private void clearLinked() {
        if (!linked()) return;
        roots.clear();
        for (var side : Side.values()) cancelFollow.accept(side);
    }

    private static Optional<List<String>> relative(SftpLocation root, SftpLocation child) {
        if (!root.endpoint().equals(child.endpoint())) return Optional.empty();
        if (root.path().equals(child.path())) return Optional.of(List.of());
        if (root.endpoint() instanceof SftpEndpoint.Local) {
            var origin = Path.of(root.path());
            var location = Path.of(child.path());
            if (!location.startsWith(origin)) return Optional.empty();
            var parts = new ArrayList<String>();
            origin.relativize(location).forEach(part -> parts.add(part.toString()));
            return Optional.of(parts);
        }
        String prefix = root.path().endsWith("/") ? root.path() : root.path() + "/";
        if (!child.path().startsWith(prefix)) return Optional.empty();
        return Optional.of(List.of(child.path().substring(prefix.length()).split("/")));
    }

    private static Optional<String> resolve(SftpLocation root, List<String> parts) {
        if (root.endpoint() instanceof SftpEndpoint.Remote) {
            String path = root.path();
            for (String part : parts) path = SftpBrowser.child(path, part);
            return Optional.of(path);
        }
        try {
            var path = Path.of(root.path());
            for (String part : parts) {
                var name = Path.of(part);
                if (name.getRoot() != null || name.getNameCount() != 1 || part.equals(".") || part.equals("..")) return Optional.empty();
                path = path.resolve(name);
            }
            return Optional.of(path.toString());
        } catch (InvalidPathException unavailable) {
            return Optional.empty();
        }
    }

    private static final class History {
        final List<SftpLocation> paths = new ArrayList<>();
        int index = -1;
        int pending = -1;

        Optional<SftpLocation> current() {
            return index < 0 ? Optional.empty() : Optional.of(paths.get(index));
        }

        void record(SftpLocation location, NavigationCause cause) {
            if (cause == NavigationCause.HISTORY && pending >= 0 && paths.get(pending).equals(location)) {
                index = pending;
            } else if (current().filter(location::equals).isEmpty()) {
                paths.subList(index + 1, paths.size()).clear();
                paths.add(location);
                index++;
            }
            pending = -1;
        }
    }
}
