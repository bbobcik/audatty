package cz.auderis.audatty.app.gui.workspace;

import cz.auderis.audatty.app.gui.shell.WindowPlacementSupport.Display;
import cz.auderis.audatty.app.workspace.MainWindowPositions.Document;
import cz.auderis.audatty.app.workspace.MainWindowPositions.Position;
import cz.auderis.audatty.settings.DisplayAppearanceProfile.DisplayId;
import cz.auderis.audatty.settings.WindowPlacement;

import java.awt.Rectangle;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;

/** Learns settled normal-window positions and resolves per-display fallback placement. */
final class MainWindowPositionState {
    record Target(DisplayId display, Display workArea) {}

    private Document saved;
    private Set<DisplayId> preferences;
    private final Consumer<Position> persist;
    private Position candidate;
    private Position settled;

    MainWindowPositionState(Document saved, Set<DisplayId> preferences, Consumer<Position> persist) {
        this.saved = saved;
        this.preferences = preferences;
        this.persist = persist;
    }

    boolean canRestore(Set<DisplayId> enabled) {
        return saved.positions().stream().anyMatch(position -> enabled.contains(position.display()));
    }

    void rebaseline() {
        candidate = null;
        settled = null;
    }

    void observe(Position position, Set<DisplayId> enabled) {
        if (position == null || !position.equals(candidate)) {
            candidate = position;
            return;
        }
        var display = position.display();
        boolean remembered = enabled.contains(display);
        boolean moved = settled != null && !settled.equals(position);
        boolean newlyEnabled = remembered && !preferences.contains(display);
        settled = position;
        preferences = enabled;
        if (!moved && !newlyEnabled) return;

        var savedPosition = remembered ? position : null;
        var changed = saved.afterMove(savedPosition);
        if (changed.equals(saved)) return;
        saved = changed;
        persist.accept(savedPosition);
    }

    Optional<WindowPlacement> restore(List<Target> targets, String ordinaryDisplay, Rectangle bounds,
                                      boolean maximized, Set<DisplayId> enabled) {
        return placements(targets, enabled, bounds, maximized, target -> target.display().equals(saved.lastUsed()))
                .or(() -> placements(targets, enabled, bounds, maximized, target -> target.workArea().id().equals(ordinaryDisplay)));
    }

    private Optional<WindowPlacement> placements(List<Target> targets, Set<DisplayId> enabled, Rectangle bounds,
                                                 boolean maximized, java.util.function.Predicate<Target> matches) {
        return targets.stream().filter(matches).filter(target -> enabled.contains(target.display()))
                .flatMap(target -> saved.position(target.display()).stream().map(position -> new WindowPlacement(
                        target.workArea().id(), position.x(), position.y(), bounds.width, bounds.height, maximized)))
                .findFirst();
    }
}
