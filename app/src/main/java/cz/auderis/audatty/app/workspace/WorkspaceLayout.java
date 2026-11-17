package cz.auderis.audatty.app.workspace;

import cz.auderis.audatty.app.launch.LaunchIntent;
import cz.auderis.audatty.app.launch.ConnectionOpenIntent;

import cz.auderis.audatty.settings.UiLayoutSettings;
import cz.auderis.audatty.settings.WindowPlacement;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/** Persisted placement and role labels keyed by saved-profile references. */
public record WorkspaceLayout(List<Slot> slots, String mainRole, WindowPlacement mainPlacement,
                       WindowPlacement overviewPlacement, UiLayoutSettings.ChromeVisibility chromeVisibility,
                       UiLayoutSettings.ChromeVisibility chromeBeforeCompact, int dividerLocation) {
    public static final int MAX_SLOTS = 32;

    public record Slot(String role, String profileReference, WindowPlacement detachedPlacement) {
        public Slot {
            if (!LaunchIntent.Workspace.validName(role) || !role.equals(role.strip())) throw new IllegalArgumentException("Invalid session role");
            profileReference = ConnectionOpenIntent.parse(profileReference).profile().externalForm();
            validatePlacement(detachedPlacement);
        }
    }

    public WorkspaceLayout {
        slots = List.copyOf(slots);
        if (slots.isEmpty() || slots.size() > MAX_SLOTS || dividerLocation <= 0) {
            throw new IllegalArgumentException("Invalid workspace layout");
        }
        Objects.requireNonNull(chromeVisibility);
        var roles = new HashSet<String>();
        for (var slot : slots) {
            if (!roles.add(slot.role().toLowerCase(Locale.ROOT))) throw new IllegalArgumentException("Session roles must be unique");
        }
        if (mainRole != null && slots.stream().noneMatch(slot -> slot.role().equals(mainRole) && slot.detachedPlacement() == null)) {
            throw new IllegalArgumentException("The main role must be a session in the main window");
        }
        validatePlacement(mainPlacement);
        validatePlacement(overviewPlacement);
    }

    private static void validatePlacement(WindowPlacement placement) {
        if (placement != null && !placement.hasUsableSize()) throw new IllegalArgumentException("Invalid window placement");
    }
}
