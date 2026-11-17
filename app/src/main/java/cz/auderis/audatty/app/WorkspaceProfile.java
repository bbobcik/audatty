package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.shell.DisplaySetup;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

record WorkspaceProfile(UUID id, String name, List<Slot> slots, List<Variant> arrangements,
                        WorkspaceArrangement fallback) {
    record Slot(UUID id, String role, String reference) {
        Slot {
            Objects.requireNonNull(id);
            if (!WorkspaceBookmarks.validName(role)) throw new IllegalArgumentException("Invalid workspace role");
            reference = ConnectionOpenIntent.parse(reference).profile().externalForm();
        }
    }

    record Variant(DisplaySetup setup, WorkspaceArrangement arrangement) {
        Variant {
            Objects.requireNonNull(setup);
            Objects.requireNonNull(arrangement);
        }
    }

    WorkspaceProfile {
        Objects.requireNonNull(id);
        if (!WorkspaceBookmarks.validName(name)) throw new IllegalArgumentException("Invalid workspace name");
        slots = List.copyOf(slots);
        arrangements = List.copyOf(arrangements);
        var ids = slots.stream().map(Slot::id).collect(java.util.stream.Collectors.toUnmodifiableSet());
        if (slots.isEmpty() || slots.size() > WorkspaceLayout.MAX_SLOTS || ids.size() != slots.size()
                || slots.stream().map(slot -> slot.role().toLowerCase(java.util.Locale.ROOT)).distinct().count() != slots.size()
                || arrangements.stream().map(Variant::setup).distinct().count() != arrangements.size()
                || arrangements.stream().anyMatch(variant -> !ids.containsAll(variant.arrangement().slots().keySet()))
                || fallback != null && !ids.containsAll(fallback.slots().keySet())
                || fallback == null && !arrangements.isEmpty()) {
            throw new IllegalArgumentException("Invalid workspace arrangement or slots");
        }
    }

    Optional<WorkspaceArrangement> arrangement(DisplaySetup setup) {
        return arrangements.stream().filter(variant -> variant.setup().equals(setup)).map(Variant::arrangement).findFirst();
    }

    WorkspaceProfile renamed(String renamed) {
        return new WorkspaceProfile(id, renamed, slots, arrangements, fallback);
    }
}
