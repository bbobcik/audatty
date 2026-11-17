package cz.auderis.audatty.app.workspace;

import cz.auderis.audatty.settings.SettingsJsonMapper;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;

public final class WorkspaceProfileMigration {
    private WorkspaceProfileMigration() { }

    static List<WorkspaceProfile> read(Path home, SettingsJsonMapper mapper) throws IOException {
        var bookmarks = new WorkspaceBookmarks(home).read();
        var layouts = new WorkspaceLayouts(home, mapper).read();
        var names = new HashSet<>(bookmarks.keySet());
        names.addAll(layouts.keySet());
        var result = new ArrayList<WorkspaceProfile>();
        layouts.forEach((name, layout) -> {
            var bookmark = bookmarks.get(name);
            if (bookmark == null || new HashSet<>(bookmark.stream().map(intent -> intent.profile().externalForm()).toList())
                    .equals(new HashSet<>(layout.slots().stream().map(WorkspaceLayout.Slot::profileReference).toList()))) {
                bookmarks.remove(name);
                result.add(fromLayout(name, layout));
            } else {
                result.add(fromLayout(uniqueLayoutName(name, names), layout));
            }
        });
        bookmarks.forEach((name, intents) -> {
            var slots = new ArrayList<WorkspaceProfile.Slot>();
            for (var intent : intents) {
                slots.add(new WorkspaceProfile.Slot(UUID.randomUUID(), "Session " + (slots.size() + 1),
                        intent.profile().externalForm()));
            }
            result.add(new WorkspaceProfile(UUID.randomUUID(), name, slots, List.of(), null));
        });
        return List.copyOf(result);
    }

    public static WorkspaceProfile fromLayout(String name, WorkspaceLayout layout) {
        var positions = new LinkedHashMap<UUID, WorkspaceArrangement.SlotPlacement>();
        var slots = new ArrayList<WorkspaceProfile.Slot>();
        UUID main = null;
        for (var slot : layout.slots()) {
            var id = UUID.randomUUID();
            slots.add(new WorkspaceProfile.Slot(id, slot.role(), slot.profileReference()));
            positions.put(id, new WorkspaceArrangement.SlotPlacement(slot.detachedPlacement()));
            if (slot.role().equals(layout.mainRole())) main = id;
        }
        var shell = new WorkspaceArrangement.Shell(layout.mainPlacement(), layout.overviewPlacement(),
                layout.chromeVisibility(), layout.chromeBeforeCompact(), layout.dividerLocation());
        return new WorkspaceProfile(UUID.randomUUID(), name, slots, List.of(), new WorkspaceArrangement(shell, main, positions));
    }

    private static String uniqueLayoutName(String name, HashSet<String> names) {
        for (int suffix = 1; ; suffix++) {
            String addition = suffix == 1 ? " (layout)" : " (layout " + suffix + ")";
            String candidate = name.substring(0, Math.min(name.length(), 64 - addition.length())) + addition;
            if (names.add(candidate)) return candidate;
        }
    }
}
