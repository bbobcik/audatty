package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.workspace.WorkspaceArrangementController;

import cz.auderis.audatty.app.workspace.WorkspaceArrangement;
import cz.auderis.audatty.app.workspace.WorkspaceProfile;

import cz.auderis.audatty.app.gui.shell.DisplaySetup;
import cz.auderis.audatty.settings.UiLayoutSettings;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.ArrayList;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class WorkspaceArrangementControllerTest {
    @Test
    void savesOnceAfterRecoveryAndTwoMatchingCaptures() {
        var setup = setup(1200);
        var original = arrangement(300);
        var displayed = new AtomicReference<>(original);
        var sample = new AtomicReference<>(setup);
        var flipDuringCapture = new java.util.concurrent.atomic.AtomicBoolean();
        var savedArrangement = new AtomicReference<WorkspaceArrangement>();
        var saveCount = new AtomicInteger();
        var effects = new ArrayList<String>();
        var controller = new WorkspaceArrangementController(new WorkspaceArrangementController.Effects() {
            @Override public DisplaySetup sample() { return sample.get(); }
            @Override public WorkspaceArrangement capture() {
                effects.add("capture");
                if (flipDuringCapture.getAndSet(false)) sample.set(setup(1800));
                return displayed.get();
            }
            @Override public void apply(WorkspaceArrangement value, boolean showMain, boolean selectMain) {
                assertThat(showMain).isTrue();
                assertThat(selectMain).isFalse();
                effects.add("apply"); displayed.set(value);
            }
            @Override public void recoverDialogs() { effects.add("recover dialogs"); }
        });
        controller.captureStable(setup, true);
        controller.saveWhenSettled(false, () -> { saveCount.incrementAndGet(); savedArrangement.set(displayed.get()); });
        displayed.set(arrangement(500));
        controller.recoverStableSetup();
        sample.set(setup(1800));
        controller.captureStable(setup, false);
        assertThat(effects).containsExactly("capture", "apply", "recover dialogs");
        assertThat(saveCount.get()).isZero();
        sample.set(setup);
        flipDuringCapture.set(true);
        controller.captureStable(setup, false);
        assertThat(saveCount.get()).isZero();
        sample.set(setup);
        controller.captureStable(setup, false);
        assertThat(saveCount.get()).isZero();
        controller.captureStable(setup, false);
        assertThat(saveCount.get()).isEqualTo(1);
        assertThat(savedArrangement.get()).isEqualTo(original);
        assertThat(effects).containsExactly("capture", "apply", "recover dialogs", "capture", "capture", "capture");
    }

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
