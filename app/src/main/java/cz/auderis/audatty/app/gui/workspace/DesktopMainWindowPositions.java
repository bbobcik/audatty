package cz.auderis.audatty.app.gui.workspace;

import cz.auderis.audatty.app.gui.shell.DisplayObservation;
import cz.auderis.audatty.app.gui.shell.DisplaySelection;
import cz.auderis.audatty.app.gui.shell.DisplaySetup;
import cz.auderis.audatty.app.gui.shell.WindowPlacementSupport;
import cz.auderis.audatty.app.gui.shell.WindowPlacementSupport.Display;
import cz.auderis.audatty.app.workspace.MainWindowPositions;
import cz.auderis.audatty.app.workspace.MainWindowPositions.Document;
import cz.auderis.audatty.app.workspace.MainWindowPositions.Position;
import cz.auderis.audatty.settings.DisplayAppearanceProfile.DisplayId;

import javax.swing.JFrame;
import javax.swing.SwingUtilities;
import java.awt.Frame;
import java.awt.Rectangle;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

/** Observes the main frame and queues local position writes in capture order. */
final class DesktopMainWindowPositions {
    private final JFrame frame;
    private final MainWindowPositions store;
    private final Supplier<Set<DisplayId>> enabled;
    private final Runnable writeFailure;
    private final MainWindowPositionState state;
    private CompletableFuture<Void> writes = CompletableFuture.completedFuture(null);

    DesktopMainWindowPositions(JFrame frame, MainWindowPositions store, Supplier<Set<DisplayId>> enabled,
                               Runnable readFailure, Runnable writeFailure) {
        this.frame = frame;
        this.store = store;
        this.enabled = enabled;
        this.writeFailure = writeFailure;
        var saved = Document.empty();
        try {
            saved = store.read();
        } catch (IOException failure) {
            SwingUtilities.invokeLater(readFailure);
        }
        state = new MainWindowPositionState(saved, enabled.get(), this::persist);
    }

    boolean canRestore() { return state.canRestore(enabled.get()); }
    void rebaseline() { state.rebaseline(); }
    CompletableFuture<Void> writes() { return writes; }

    void capture(DisplaySetup setup, List<DisplayObservation> inventory) {
        state.observe(position(setup, inventory), enabled.get());
    }

    private Position position(DisplaySetup setup, List<DisplayObservation> inventory) {
        if (frame.getExtendedState() != Frame.NORMAL || !setup.matchesInventory(inventory)) return null;
        var bounds = frame.getBounds();
        if (bounds.isEmpty()) return null;
        return DisplaySelection.select(bounds, inventory, Optional.empty())
                .flatMap(screen -> positionOn(screen, bounds)).orElse(null);
    }

    private static Optional<Position> positionOn(DisplayObservation screen, Rectangle bounds) {
        return screen.identity().flatMap(id -> workArea(screen, WindowPlacementSupport.displays()).map(display -> {
            var work = display.workArea();
            return new Position(id, bounds.x - work.x, bounds.y - work.y);
        }));
    }

    void restore(WindowPlacementSupport placement, DisplaySetup setup, List<DisplayObservation> inventory) {
        if (setup == null || !setup.matchesInventory(inventory)) return;
        var workAreas = WindowPlacementSupport.displays();
        var targets = new ArrayList<MainWindowPositionState.Target>();
        for (var screen : inventory) {
            var area = workArea(screen, workAreas);
            if (screen.identity().isPresent() && area.isPresent()) {
                targets.add(new MainWindowPositionState.Target(screen.identity().orElseThrow(), area.orElseThrow()));
            }
        }
        var bounds = placement.normalBounds().orElseGet(frame::getBounds);
        boolean maximized = (frame.getExtendedState() & Frame.MAXIMIZED_BOTH) != 0;
        var ordinary = WindowPlacementSupport.placementOf(bounds, maximized, workAreas);
        state.restore(targets, ordinary.displayId(), bounds, maximized, enabled.get()).ifPresent(remembered -> {
            frame.setLocationByPlatform(false);
            placement.restore(remembered, bounds.getSize());
        });
    }

    private static Optional<Display> workArea(DisplayObservation screen, List<Display> displays) {
        return displays.stream().filter(display -> display.legacyId().equals(screen.screenKey())).findFirst();
    }

    private void persist(Position position) {
        writes = writes.thenRunAsync(() -> {
            try {
                store.save(position);
            } catch (IOException failure) {
                SwingUtilities.invokeLater(writeFailure);
            }
        });
    }
}
