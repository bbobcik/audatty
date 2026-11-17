package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.shell.DisplaySetup;

import java.util.LinkedHashMap;
import java.util.List;

/** In-memory arrangements for exactly one working workspace. */
final class WorkspaceArrangementController {
    private WorkspaceProfile profile;
    private WorkspaceArrangement applied;
    private final LinkedHashMap<DisplaySetup, WorkspaceArrangement> cached = new LinkedHashMap<>();

    void activate(WorkspaceProfile profile) {
        this.profile = profile == null || profile.fallback() == null ? null : profile;
        applied = null;
        cached.clear();
    }

    WorkspaceProfile profile() {
        return profile;
    }

    void acknowledge(WorkspaceProfile expected, WorkspaceProfile saved) {
        if (java.util.Objects.equals(profile, expected)) profile = saved;
    }

    void leave(DisplaySetup setup, WorkspaceArrangement outgoing) {
        cached.put(setup, outgoing);
    }

    WorkspaceArrangement destination(DisplaySetup setup, WorkspaceArrangement fallback) {
        var previous = cached.get(setup);
        if (previous != null) return previous;
        if (profile == null) return fallback;
        return profile.arrangement(setup).orElse(fallback == null ? profile.fallback() : fallback);
    }

    void applied(WorkspaceArrangement arrangement) {
        applied = arrangement;
    }

    WorkspaceArrangement captureBaseline(DisplaySetup setup) {
        return applied == null ? destination(setup, null) : applied;
    }

    WorkspaceProfile prepareSave(DisplaySetup setup, WorkspaceArrangement current) {
        var arrangements = new LinkedHashMap<DisplaySetup, WorkspaceArrangement>();
        profile.arrangements().forEach(variant -> arrangements.put(variant.setup(), variant.arrangement()));
        arrangements.putAll(cached);
        arrangements.put(setup, current);
        List<WorkspaceProfile.Variant> variants = arrangements.entrySet().stream()
                .map(entry -> new WorkspaceProfile.Variant(entry.getKey(), entry.getValue())).toList();
        return new WorkspaceProfile(profile.id(), profile.name(), profile.slots(), variants, current);
    }
}
