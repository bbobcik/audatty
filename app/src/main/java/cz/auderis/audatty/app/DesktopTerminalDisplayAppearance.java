package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.session.ActiveSessionNode;
import cz.auderis.audatty.app.gui.shell.DisplayObservation;
import cz.auderis.audatty.app.gui.shell.DisplaySelection;
import cz.auderis.audatty.app.gui.shell.WindowsDisplayInventory;
import cz.auderis.audatty.settings.DisplayAppearanceProfile.DisplayId;
import lombok.extern.slf4j.Slf4j;

import javax.swing.JComponent;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import java.awt.Component;
import java.awt.IllegalComponentStateException;
import java.awt.Rectangle;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.HierarchyBoundsListener;
import java.awt.event.HierarchyEvent;
import java.awt.event.HierarchyListener;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Owns independent pane-to-display observations on the EDT. Native queries run off the EDT. */
@Slf4j
final class DesktopTerminalDisplayAppearance implements AutoCloseable {
    interface Registration extends AutoCloseable {
        @Override void close();
    }

    private final Supplier<List<DisplayObservation>> sampler;
    private final BiConsumer<ActiveSessionNode, Optional<DisplayId>> apply;
    private final List<Reference> references = new ArrayList<>();
    private final IdentityHashMap<ActiveSessionNode, Reference> sessions = new IdentityHashMap<>();
    private final Timer inventoryTimer = new Timer(750, _ -> sample());
    private final Timer geometryTimer = new Timer(100, _ -> refresh());
    private List<DisplayObservation> inventory = List.of();
    private List<DisplayObservation> pendingInventory;
    private CompletableFuture<List<DisplayObservation>> sampling;
    private boolean samplingFailed;
    private boolean closed;

    DesktopTerminalDisplayAppearance(Supplier<List<DisplayObservation>> sampler,
                                     BiConsumer<ActiveSessionNode, Optional<DisplayId>> apply) {
        this.sampler = sampler;
        this.apply = apply;
        geometryTimer.setRepeats(false);
    }

    void start() {
        inventoryTimer.start();
        sample();
    }

    void track(ActiveSessionNode session) {
        if (sessions.containsKey(session)) return;
        var pane = session.terminalPanel();
        var watch = reference(pane, display -> {
            if (pane.isShowing() && !session.isRetiring()) apply.accept(session, display.flatMap(DisplayObservation::identity));
        });
        sessions.put(session, watch);
        watch.measure();
    }

    void untrack(ActiveSessionNode session) {
        var watch = sessions.remove(session);
        if (watch != null) watch.close();
    }

    Optional<DisplayId> currentIdentity(ActiveSessionNode session) {
        var watch = sessions.get(session);
        return watch == null ? Optional.empty() : watch.current.flatMap(DisplayObservation::identity);
    }

    Registration watchDisplay(Component pane, Consumer<Optional<DisplayObservation>> changed) {
        var watch = reference(pane, changed);
        watch.measure();
        return watch;
    }

    private Reference reference(Component pane, Consumer<Optional<DisplayObservation>> changed) {
        if (closed) throw new IllegalStateException("Display observation is closed.");
        var reference = new Reference(pane, changed);
        references.add(reference);
        return reference;
    }

    void refresh() {
        List.copyOf(references).forEach(Reference::measure);
    }

    void acceptInventory(List<DisplayObservation> observed) {
        if (closed) return;
        inventory = List.copyOf(observed);
        if (!geometryTimer.isRunning()) refresh();
    }

    List<DisplayObservation> inventory() { return inventory; }

    CompletableFuture<List<DisplayObservation>> resampleInventory() {
        return sampling == null ? sample() : sampling.thenCompose(_ -> sample());
    }

    CompletableFuture<List<DisplayObservation>> sample() {
        if (closed) return CompletableFuture.completedFuture(List.of());
        if (sampling != null) return sampling.copy();
        var result = new CompletableFuture<List<DisplayObservation>>();
        sampling = result;
        CompletableFuture.supplyAsync(() -> List.copyOf(sampler.get())).whenComplete((observed, failure) -> SwingUtilities.invokeLater(() -> {
            sampling = null;
            if (closed) {
                result.complete(List.of());
                return;
            }
            boolean failed = failure != null;
            if (failed && !samplingFailed) {
                log.warn("Read display identity reason=DISPLAY_IDENTITY_UNAVAILABLE. {}", WindowsDisplayInventory.IDENTITY_UNAVAILABLE);
            }
            samplingFailed = failed;
            var next = failed ? List.<DisplayObservation>of() : observed;
            try {
                if (pendingInventory == null || next.equals(pendingInventory)) acceptInventory(next);
                pendingInventory = next;
            } finally {
                result.complete(next);
            }
        }));
        return result.copy();
    }

    @Override public void close() {
        closed = true;
        inventoryTimer.stop();
        geometryTimer.stop();
        List.copyOf(references).forEach(Reference::close);
        sessions.clear();
    }

    private final class Reference extends ComponentAdapter implements HierarchyListener, HierarchyBoundsListener, Registration {
        private final Component pane;
        private final Consumer<Optional<DisplayObservation>> changed;
        private Optional<DisplayObservation> current = Optional.empty();
        private boolean measured;
        private boolean showing;
        private boolean stopped;

        Reference(Component pane, Consumer<Optional<DisplayObservation>> changed) {
            this.pane = pane;
            this.changed = changed;
            pane.addComponentListener(this);
            pane.addHierarchyListener(this);
            pane.addHierarchyBoundsListener(this);
        }

        void measure() {
            if (stopped) return;
            boolean nowShowing = pane.isShowing();
            var previous = current.flatMap(this::screenKeyFor);
            var next = visiblePane(pane).flatMap(bounds -> DisplaySelection.select(bounds, inventory, previous));
            if (!measured || showing != nowShowing || !next.equals(current)) {
                current = next;
                measured = true;
                showing = nowShowing;
                changed.accept(next);
            }
        }

        private Optional<String> screenKeyFor(DisplayObservation display) {
            if (display.identity().isEmpty()) return Optional.of(display.screenKey());
            return inventory.stream().filter(screen -> screen.identity().equals(display.identity()))
                    .map(DisplayObservation::screenKey).findFirst();
        }

        @Override public void componentMoved(ComponentEvent event) { geometryTimer.restart(); }
        @Override public void componentResized(ComponentEvent event) { geometryTimer.restart(); }
        @Override public void hierarchyChanged(HierarchyEvent event) { geometryTimer.restart(); }
        @Override public void ancestorMoved(HierarchyEvent event) { geometryTimer.restart(); }
        @Override public void ancestorResized(HierarchyEvent event) { geometryTimer.restart(); }

        @Override public void close() {
            stopped = true;
            references.remove(this);
            pane.removeComponentListener(this);
            pane.removeHierarchyListener(this);
            pane.removeHierarchyBoundsListener(this);
        }
    }

    private static Optional<Rectangle> visiblePane(Component pane) {
        if (!pane.isShowing()) return Optional.empty();
        try {
            var origin = pane.getLocationOnScreen();
            var bounds = pane instanceof JComponent view ? view.getVisibleRect() : new Rectangle(pane.getSize());
            bounds.translate(origin.x, origin.y);
            return bounds.isEmpty() ? Optional.empty() : Optional.of(bounds);
        } catch (IllegalComponentStateException moving) {
            return Optional.empty();
        }
    }
}
