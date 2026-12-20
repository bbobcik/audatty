package cz.auderis.audatty.app.gui.workspace;

import cz.auderis.audatty.app.gui.session.ActiveSessionNode;

import cz.auderis.audatty.app.workspace.WorkspaceArrangement;
import cz.auderis.audatty.app.workspace.WorkspaceProfile;

import cz.auderis.audatty.app.gui.shell.DisplaySetup;
import cz.auderis.audatty.app.gui.shell.DetachedSessionWindow;
import cz.auderis.audatty.settings.WindowPlacement;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** In-memory arrangements for exactly one working workspace. */
public final class WorkspaceArrangementController {
    public interface Effects {
        default DisplaySetup sample() { return null; }
        default WorkspaceArrangement capture() { return null; }
        default void apply(WorkspaceArrangement arrangement, boolean showMain, boolean selectMain) {}
        default void captureDialogs(DisplaySetup setup, boolean immediate) {}
        default void changeDialogs(DisplaySetup setup) {}
        default void recoverDialogs() {}
        default void saveAnonymous(DisplaySetup setup, WorkspaceArrangement.Shell shell) {}
        default WorkspaceArrangement.Shell anonymousShell(DisplaySetup setup, WorkspaceArrangement.Shell fallback) { return fallback; }
        default boolean hasAnonymousShell(DisplaySetup setup) { return false; }
        default boolean acceptsSaves() { return true; }
        default boolean resetWindows() { return false; }
        default DisplaySetup stableSetupForCapture() { return null; }
        default Map<UUID, ActiveSessionNode> liveSlots() { return Map.of(); }
        default List<ActiveSessionNode> sessions() { return List.of(); }
        default boolean live(ActiveSessionNode session) { return false; }
        default DetachedSessionWindow detached(ActiveSessionNode session) { return null; }
        default boolean canDock(ActiveSessionNode session, DetachedSessionWindow window) { return false; }
        default void recover(DetachedSessionWindow window) {}
        default void restore(DetachedSessionWindow window, WindowPlacement placement) {}
        default void detach(ActiveSessionNode session, WindowPlacement placement) {}
        default void park(ActiveSessionNode session, DetachedSessionWindow window) {}
        default boolean canShowMain() { return false; }
        default void showMain(ActiveSessionNode session, boolean select) {}
        default void refresh() {}
    }

    private final Effects effects;
    private WorkspaceArrangement lastStableArrangement;
    private WorkspaceArrangement pendingArrangement;
    private Runnable pendingSave;
    private final Map<ActiveSessionNode, Boolean> deferredDocks = new LinkedHashMap<>();

    public WorkspaceArrangementController() { this(new Effects() {}); }
    public WorkspaceArrangementController(Effects effects) { this.effects = effects; }

    public void captureStable(DisplaySetup setup, boolean immediate) {
        if (setup == null || !setup.equals(effects.sample())) return;
        effects.captureDialogs(setup, immediate);
        if (!immediate) finishDeferredDocks();
        var captured = effects.capture();
        if (!setup.equals(effects.sample())) return;
        if (immediate || captured.equals(pendingArrangement)) {
            lastStableArrangement = captured;
            if (profile == null) effects.saveAnonymous(setup, captured.shell());
            if (pendingSave != null && !immediate && effects.acceptsSaves()) {
                var save = pendingSave;
                pendingSave = null;
                save.run();
            }
        }
        pendingArrangement = captured;
    }

    public void switchSetup(DisplaySetup previous, DisplaySetup current) {
        var outgoing = lastStableArrangement;
        if (previous != null && outgoing != null) {
            leave(previous, outgoing);
            if (profile == null) effects.saveAnonymous(previous, outgoing.shell());
        }
        var fallback = outgoing;
        if (profile == null) {
            var saved = effects.anonymousShell(current, outgoing == null ? null : outgoing.shell());
            fallback = new WorkspaceArrangement(saved, outgoing == null ? null : outgoing.mainSlot(),
                    outgoing == null ? Map.of() : outgoing.slots());
        }
        var destination = destination(current, fallback);
        if (destination != null) apply(destination, true, false);
        effects.changeDialogs(current);
        lastStableArrangement = null;
        pendingArrangement = null;
    }

    public void recoverStableSetup() {
        if (lastStableArrangement != null) apply(lastStableArrangement, true, false);
        effects.recoverDialogs();
        pendingArrangement = null;
    }

    public void resetWindowPositions() {
        if (effects.resetWindows()) captureStable(effects.stableSetupForCapture(), true);
    }

    public void saveWhenSettled(boolean settled, Runnable save) {
        if (settled) save.run();
        else pendingSave = save;
    }

    public void apply(WorkspaceArrangement arrangement, boolean showMain, boolean selectMain) {
        effects.apply(arrangement, showMain, selectMain);
        applied(arrangement);
        deferredDocks.clear();
        var live = effects.liveSlots();
        var main = arrangement.mainSlot() == null ? null : live.get(arrangement.mainSlot());
        for (var entry : live.entrySet()) {
            var session = entry.getValue();
            if (!effects.live(session)) continue;
            var placement = arrangement.slots().get(entry.getKey());
            var detached = effects.detached(session);
            if (placement == null) {
                if (detached != null) effects.recover(detached);
            } else if (placement.detached() != null) {
                if (detached != null) effects.restore(detached, placement.detached());
                else effects.detach(session, placement.detached());
            } else if (detached != null) {
                if (!effects.canDock(session, detached)) {
                    effects.recover(detached);
                    deferredDocks.put(session, session == main && showMain);
                } else effects.park(session, detached);
            }
        }
        if (showMain && main != null && effects.canShowMain() && effects.detached(main) == null) {
            effects.showMain(main, selectMain);
        }
        for (var session : effects.sessions()) {
            if (!live.containsValue(session)) {
                var detached = effects.detached(session);
                if (detached != null) effects.recover(detached);
            }
        }
        effects.refresh();
    }

    private void finishDeferredDocks() {
        var pending = deferredDocks.entrySet().iterator();
        while (pending.hasNext()) {
            var entry = pending.next();
            var session = entry.getKey();
            var detached = effects.detached(session);
            if (detached == null || !effects.live(session)) pending.remove();
            else if (effects.canDock(session, detached)) {
                effects.park(session, detached);
                if (entry.getValue() && effects.canShowMain()) effects.showMain(session, false);
                pending.remove();
                effects.refresh();
            }
        }
    }
    private WorkspaceProfile profile;
    private WorkspaceArrangement applied;
    private final LinkedHashMap<DisplaySetup, WorkspaceArrangement> cached = new LinkedHashMap<>();

    public void activate(WorkspaceProfile profile) {
        this.profile = profile == null || profile.fallback() == null ? null : profile;
        applied = null;
        cached.clear();
    }

    public void clearPlacement(boolean clearSave) {
        lastStableArrangement = null;
        pendingArrangement = null;
        deferredDocks.clear();
        if (clearSave) pendingSave = null;
    }

    public WorkspaceProfile profile() {
        return profile;
    }

    public void acknowledge(WorkspaceProfile expected, WorkspaceProfile saved) {
        if (java.util.Objects.equals(profile, expected)) profile = saved;
    }

    public void leave(DisplaySetup setup, WorkspaceArrangement outgoing) {
        cached.put(setup, outgoing);
    }

    public WorkspaceArrangement destination(DisplaySetup setup, WorkspaceArrangement fallback) {
        var previous = cached.get(setup);
        if (previous != null) return previous;
        if (profile == null) return fallback;
        return profile.arrangement(setup).orElse(fallback == null ? profile.fallback() : fallback);
    }

    boolean hasExactArrangement(DisplaySetup setup) {
        if (setup == null) return false;
        if (cached.containsKey(setup)) return true;
        return profile == null ? effects.hasAnonymousShell(setup) : profile.arrangement(setup).isPresent();
    }

    public void applied(WorkspaceArrangement arrangement) {
        applied = arrangement;
    }

    public WorkspaceArrangement captureBaseline(DisplaySetup setup) {
        return applied == null ? destination(setup, null) : applied;
    }

    public WorkspaceProfile prepareSave(DisplaySetup setup, WorkspaceArrangement current) {
        var arrangements = new LinkedHashMap<DisplaySetup, WorkspaceArrangement>();
        profile.arrangements().forEach(variant -> arrangements.put(variant.setup(), variant.arrangement()));
        arrangements.putAll(cached);
        arrangements.put(setup, current);
        List<WorkspaceProfile.Variant> variants = arrangements.entrySet().stream()
                .map(entry -> new WorkspaceProfile.Variant(entry.getKey(), entry.getValue())).toList();
        return new WorkspaceProfile(profile.id(), profile.name(), profile.slots(), variants, current);
    }
}
