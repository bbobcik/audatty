package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.shell.DisplaySetup;
import cz.auderis.audatty.settings.UiLayoutSettings;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class WorkspaceArrangementControllerTest {
    @Test
    void keepsUnsavedArrangementsAcrossMonitorSwitchesAndSavesBoth() {
        var a = setup(1200);
        var b = setup(1800);
        var profile = new WorkspaceProfile(UUID.randomUUID(), "Operations", List.of(
                new WorkspaceProfile.Slot(UUID.randomUUID(), "Logs", "server:internal:gateway")), List.of(), arrangement(200));
        var controller = new WorkspaceArrangementController();
        controller.activate(profile);
        assertThat(controller.destination(a, null)).isEqualTo(arrangement(200));
        controller.leave(a, arrangement(300));
        assertThat(controller.destination(b, arrangement(300))).isEqualTo(arrangement(300));
        controller.leave(b, arrangement(400));
        assertThat(controller.destination(a, arrangement(400))).isEqualTo(arrangement(300));
        var saved = controller.prepareSave(a, arrangement(500));
        assertThat(saved.arrangement(a)).contains(arrangement(500));
        assertThat(saved.arrangement(b)).contains(arrangement(400));
        assertThat(profile.arrangements()).isEmpty();
        controller.activate(null);
        assertThat(controller.destination(a, arrangement(260))).isEqualTo(arrangement(260));
    }

    private static DisplaySetup setup(int width) {
        return new DisplaySetup(List.of(new DisplaySetup.Screen(0, 0, width, 900, width, 900, 1, 1, true)));
    }

    private static WorkspaceArrangement arrangement(int divider) {
        return new WorkspaceArrangement(new WorkspaceArrangement.Shell(null, null, UiLayoutSettings.ChromeVisibility.defaults(),
                null, divider), null, Map.of());
    }
}
