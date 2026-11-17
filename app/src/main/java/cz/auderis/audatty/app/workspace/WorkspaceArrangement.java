package cz.auderis.audatty.app.workspace;

import cz.auderis.audatty.settings.UiLayoutSettings;
import cz.auderis.audatty.settings.WindowPlacement;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;

public record WorkspaceArrangement(Shell shell, UUID mainSlot, Map<UUID, SlotPlacement> slots) {
    public record SlotPlacement(WindowPlacement detached) {
        public SlotPlacement { validate(detached); }
    }

    public record Shell(WindowPlacement main, WindowPlacement overview, UiLayoutSettings.ChromeVisibility chrome,
                 UiLayoutSettings.ChromeVisibility beforeCompact, int divider) {
        public Shell {
            Objects.requireNonNull(chrome);
            if (divider <= 0) throw new IllegalArgumentException("Invalid workspace divider");
            validate(main);
            validate(overview);
        }

        public static Shell from(UiLayoutSettings ui) {
            return new Shell(usable(ui.mainWindowPlacement()), usable(ui.overviewWindowPlacement()), ui.chromeVisibility(),
                    ui.chromeBeforeCompact(), ui.connectionManagerDividerLocation());
        }

        private static WindowPlacement usable(WindowPlacement placement) {
            return placement != null && placement.hasUsableSize() ? placement : null;
        }
    }

    public WorkspaceArrangement {
        Objects.requireNonNull(shell);
        slots = Map.copyOf(slots);
        if (mainSlot != null && (!slots.containsKey(mainSlot) || slots.get(mainSlot).detached() != null)) {
            throw new IllegalArgumentException("The main slot must be docked");
        }
    }

    private static void validate(WindowPlacement placement) {
        if (placement != null && !placement.hasUsableSize()) throw new IllegalArgumentException("Invalid window bounds");
    }
}
