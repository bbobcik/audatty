package cz.auderis.audatty.app.gui.workspace;

import cz.auderis.audatty.app.gui.shell.WindowPlacementSupport.Display;
import cz.auderis.audatty.app.workspace.MainWindowPositions;
import cz.auderis.audatty.app.workspace.MainWindowPositions.Position;
import cz.auderis.audatty.settings.DisplayAppearanceProfile.DisplayId;
import cz.auderis.audatty.settings.SettingsJsonMapper;
import cz.auderis.audatty.settings.WindowPlacement;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.awt.Rectangle;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class MainWindowPositionStateTest {
    private static final DisplayId EXTERNAL = new DisplayId("external");
    private static final DisplayId LAPTOP = new DisplayId("laptop");

    @TempDir Path home;

    @ParameterizedTest
    @CsvSource({"true,true,external", "false,true,laptop", "true,false,laptop"})
    void shouldPreferAnEnabledConnectedLastUsedMonitor(boolean connected, boolean enabled, String expected) throws IOException {
        var storage = storage();
        storage.save(new Position(LAPTOP, 80, 90));
        storage.save(new Position(EXTERNAL, 140, 180));
        var state = new MainWindowPositionState(storage.read(), Set.of(), _ -> {});
        var laptop = new Display("laptop", new Rectangle(0, 0, 1440, 900));
        var external = new Display("external", new Rectangle(-1920, 0, 1920, 1080));
        var targets = new ArrayList<>(List.of(new MainWindowPositionState.Target(LAPTOP, laptop)));
        if (connected) targets.add(new MainWindowPositionState.Target(EXTERNAL, external));
        var preferences = enabled ? Set.of(LAPTOP, EXTERNAL) : Set.of(LAPTOP);

        var placement = state.restore(targets, laptop.id(), new Rectangle(0, 0, 1000, 600), true, preferences);

        var position = expected.equals("external") ? new Position(EXTERNAL, 140, 180) : new Position(LAPTOP, 80, 90);
        assertThat(placement).contains(new WindowPlacement(expected, position.x(), position.y(), 1000, 600, true));
    }

    @Test
    void shouldOnlyLearnSettledMovesAndExplicitEnablement() throws IOException {
        var storage = storage();
        var changes = new ArrayList<Position>();
        var state = new MainWindowPositionState(storage.read(), Set.of(), changes::add);
        var original = new Position(EXTERNAL, 30, 40);
        var drag = new Position(EXTERNAL, 70, 80);
        var moved = new Position(EXTERNAL, 90, 100);
        var automatic = new Position(EXTERNAL, 210, 220);
        var enabled = Set.of(EXTERNAL);

        state.observe(original, Set.of());
        state.observe(original, Set.of());
        state.observe(original, enabled);
        state.observe(drag, enabled);
        state.observe(moved, enabled);
        assertThat(changes).containsExactly(original);
        state.observe(moved, enabled);
        state.rebaseline();
        state.observe(automatic, enabled);
        state.observe(automatic, enabled);

        assertThat(changes).containsExactly(original, moved);
    }

    @Test
    void shouldKeepOtherSavedPositionsWhenLastUsedBecomesIneligible() throws IOException {
        var storage = storage();
        var first = new Position(EXTERNAL, 1, 2);
        var second = new Position(LAPTOP, 3, 4);
        storage.save(first);
        storage.save(second);
        storage.save(null);

        var restored = storage.read();
        assertThat(restored.lastUsed()).isNull();
        assertThat(restored.positions()).containsExactly(first, second);
    }

    private MainWindowPositions storage() {
        return new MainWindowPositions(home, new SettingsJsonMapper());
    }
}
