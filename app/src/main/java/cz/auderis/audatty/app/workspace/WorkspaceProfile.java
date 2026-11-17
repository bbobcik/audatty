package cz.auderis.audatty.app.workspace;

import cz.auderis.audatty.app.launch.LaunchIntent;
import cz.auderis.audatty.app.launch.ConnectionOpenIntent;

import cz.auderis.audatty.app.gui.shell.DisplaySetup;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

public record WorkspaceProfile(UUID id, String name, List<Slot> slots, List<Variant> arrangements,
                        WorkspaceArrangement fallback) {
    public record Slot(UUID id, String role, String reference) {
        public Slot {
            Objects.requireNonNull(id);
            if (!LaunchIntent.Workspace.validName(role)) throw new IllegalArgumentException("Invalid workspace role");
            reference = ConnectionOpenIntent.parse(reference).profile().externalForm();
        }
    }

    public record Variant(DisplaySetup setup, WorkspaceArrangement arrangement) {
        public Variant {
            Objects.requireNonNull(setup);
            Objects.requireNonNull(arrangement);
        }
    }

    public WorkspaceProfile {
        Objects.requireNonNull(id);
        if (!LaunchIntent.Workspace.validName(name)) throw new IllegalArgumentException("Invalid workspace name");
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

    public Optional<WorkspaceArrangement> arrangement(DisplaySetup setup) {
        return arrangements.stream().filter(variant -> variant.setup().equals(setup)).map(Variant::arrangement).findFirst();
    }

    public WorkspaceProfile renamed(String renamed) {
        return new WorkspaceProfile(id, renamed, slots, arrangements, fallback);
    }
}
