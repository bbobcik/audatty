package cz.auderis.audatty.app.gui.workspace;

import cz.auderis.audatty.app.gui.shell.DisplaySetup;
import cz.auderis.audatty.app.workspace.AnonymousWorkspaceLayouts;
import cz.auderis.audatty.app.workspace.WorkspaceArrangement;
import cz.auderis.audatty.settings.SettingsJsonMapper;
import cz.auderis.audatty.settings.UiLayoutSettings;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;

class AnonymousWorkspaceStateTest {
    @Test
    void restoresLatestPerDisplayAndKeepsWriteOrder(@TempDir Path directory) throws Exception {
        var layouts = new AnonymousWorkspaceLayouts(directory, new SettingsJsonMapper());
        var initial = shell(200);
        var first = shell(300);
        var latest = shell(400);
        var one = setup(1200);
        var two = setup(1800);
        var state = new AnonymousWorkspaceState(layouts, initial, () -> fail("read failed"), () -> fail("write failed"));
        state.load();
        state.save(one, first);
        state.save(two, first);
        state.save(one, latest);
        state.writes().join();

        var restored = new AnonymousWorkspaceState(layouts, initial, () -> fail("read failed"), () -> fail("write failed"));
        restored.load();
        assertThat(restored.hasExactShell(one)).isTrue();
        assertThat(restored.hasExactShell(setup(1600))).isFalse();
        assertThat(restored.shell(one, null)).isEqualTo(latest);
        assertThat(restored.shell(two, null)).isEqualTo(first);
        assertThat(restored.shell(setup(1600), null)).isEqualTo(latest);
        assertThat(restored.shell(setup(1600), first)).isEqualTo(first);
    }

    private static DisplaySetup setup(int width) {
        return new DisplaySetup(List.of(new DisplaySetup.Screen(0, 0, width, 900, width, 900, 1, 1, true)));
    }

    private static WorkspaceArrangement.Shell shell(int divider) {
        return new WorkspaceArrangement.Shell(null, null, UiLayoutSettings.ChromeVisibility.defaults(), null, divider);
    }
}
