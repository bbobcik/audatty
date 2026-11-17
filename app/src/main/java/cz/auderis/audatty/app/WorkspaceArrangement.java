package cz.auderis.audatty.app;

import cz.auderis.audatty.settings.UiLayoutSettings;
import cz.auderis.audatty.settings.WindowPlacement;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;

record WorkspaceArrangement(Shell shell, UUID mainSlot, Map<UUID, SlotPlacement> slots) {
    record SlotPlacement(WindowPlacement detached) { }

    record Shell(WindowPlacement main, WindowPlacement overview, UiLayoutSettings.ChromeVisibility chrome,
                 UiLayoutSettings.ChromeVisibility beforeCompact, int divider) {
        Shell {
            Objects.requireNonNull(chrome);
            if (divider <= 0) throw new IllegalArgumentException("Invalid workspace divider");
        }

        static Shell from(UiLayoutSettings ui) {
            return new Shell(ui.mainWindowPlacement(), ui.overviewWindowPlacement(), ui.chromeVisibility(),
                    ui.chromeBeforeCompact(), ui.connectionManagerDividerLocation());
        }
    }

    WorkspaceArrangement {
        Objects.requireNonNull(shell);
        slots = Map.copyOf(slots);
        if (mainSlot != null && (!slots.containsKey(mainSlot) || slots.get(mainSlot).detached() != null)) {
            throw new IllegalArgumentException("The main slot must be docked");
        }
    }
}
