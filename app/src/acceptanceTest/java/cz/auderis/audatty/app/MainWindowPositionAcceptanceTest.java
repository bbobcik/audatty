package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.shell.DisplayObservation;
import cz.auderis.audatty.app.gui.shell.DisplaySetup;
import cz.auderis.audatty.app.gui.shell.WindowPlacementSupport;
import cz.auderis.audatty.app.workspace.AnonymousWorkspaceLayouts;
import cz.auderis.audatty.app.workspace.MainWindowPositions;
import cz.auderis.audatty.app.workspace.MainWindowPositions.Position;
import cz.auderis.audatty.app.workspace.WorkspaceArrangement;
import cz.auderis.audatty.settings.ApplicationSettings;
import cz.auderis.audatty.settings.ApplicationSettingsStore;
import cz.auderis.audatty.settings.DisplayAppearanceProfile.DisplayId;
import cz.auderis.audatty.settings.DisplayPositionPreference;
import cz.auderis.audatty.settings.SettingsJsonMapper;
import cz.auderis.audatty.settings.WindowPlacement;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import java.awt.Point;
import java.awt.Rectangle;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static cz.auderis.audatty.app.GuiWorkspaceFixture.await;
import static cz.auderis.audatty.app.GuiWorkspaceFixture.edt;
import static org.assertj.core.api.Assertions.assertThat;

@EnabledOnOs(OS.WINDOWS)
class MainWindowPositionAcceptanceTest {
    private static final DisplayId MONITOR = new DisplayId("remembered-display");
    @TempDir Path home;

    @Test
    void shouldRestoreAtStartupAndOnNewSetupWhileExactPlacementWins() throws Exception {
        var directory = Files.createDirectories(home.resolve(".audatty"));
        var mapper = new SettingsJsonMapper();
        var settings = ApplicationSettings.defaults();
        var display = edt(() -> WindowPlacementSupport.displays().getFirst());
        var work = display.workArea();
        var base = new WindowPlacement(display.id(), 12, 14, 630, 400, false);
        var layout = settings.uiLayoutSettings().withWindowPlacements(base, null);
        new ApplicationSettingsStore(directory.resolve("settings.json"), mapper).save(settings.withUiLayoutSettings(layout)
                .withConfigurationTree(settings.configurationTree().withDisplayPositionPreferences(
                        List.of(new DisplayPositionPreference(MONITOR, "Test display")))));
        var positions = new MainWindowPositions(directory, mapper);
        var saved = new Position(MONITOR, 44, 49);
        positions.save(saved);

        var initial = edt(() -> DisplaySetup.current().orElseThrow());
        var alternate = withScaleOffset(initial, 0.125);
        var exact = withScaleOffset(initial, 0.25);
        var exactPlacement = new WindowPlacement(display.id(), 162, 155, base.width(), base.height(), false);
        new AnonymousWorkspaceLayouts(directory, mapper).save(exact, WorkspaceArrangement.Shell.from(
                layout.withWindowPlacements(exactPlacement, null)));
        var samples = new AtomicReference<>(initial);
        try (var app = new GuiWorkspaceFixture(home, (_, _, _) -> {
            throw new AssertionError("Window placement must not open a connection.");
        }, samples::get, () -> inventory(samples.get(), display.legacyId()))) {
            edt(() -> {
                assertThat(app.frame.getLocation()).isEqualTo(new Point(work.x + saved.x(), work.y + saved.y()));
                var ordinary = WindowPlacementSupport.restoreBounds(base, List.of(display), app.frame.getMinimumSize());
                assertThat(app.frame.getSize()).isEqualTo(ordinary.getSize());
            });

            var anonymous = new AnonymousWorkspaceLayouts(directory, mapper);
            await(() -> hasExactLayout(anonymous, initial));
            var moved = new Position(MONITOR, 100, 105);
            var movedLocation = new Point(work.x + moved.x(), work.y + moved.y());
            edt(() -> app.frame.setLocation(movedLocation));
            await(() -> currentPosition(positions).equals(moved));
            edt(() -> assertThat(app.frame.getLocation()).isEqualTo(movedLocation));

            samples.set(alternate);
            edt(() -> app.frame.setLocation(work.x + 5, work.y + 5));
            await(() -> app.frame.getLocation().equals(movedLocation));
            await(() -> hasExactLayout(anonymous, alternate));

            samples.set(exact);
            await(() -> app.frame.getLocation().equals(new Point(work.x + exactPlacement.x(), work.y + exactPlacement.y())));
        }
        assertThat(positions.read().position(MONITOR)).contains(new Position(MONITOR, 100, 105));
    }

    private static DisplaySetup withScaleOffset(DisplaySetup setup, double offset) {
        return new DisplaySetup(setup.screens().stream().map(screen -> screen.primary()
                ? new DisplaySetup.Screen(screen.x(), screen.y(), screen.width(), screen.height(), screen.pixelWidth(),
                        screen.pixelHeight(), screen.scaleX() + offset, screen.scaleY() + offset, true)
                : screen).toList());
    }

    private static List<DisplayObservation> inventory(DisplaySetup setup, String primaryKey) {
        var observations = new ArrayList<DisplayObservation>();
        for (var screen : setup.screens()) {
            var key = screen.primary() ? primaryKey : "fixture:" + screen.x() + ":" + screen.y();
            var bounds = new Rectangle(screen.x(), screen.y(), screen.width(), screen.height());
            observations.add(new DisplayObservation(key, bounds, "Test display", screen.pixelWidth(), screen.pixelHeight(),
                    screen.scaleX(), screen.scaleY(), Optional.empty(), screen.primary() ? Optional.of(MONITOR) : Optional.empty()));
        }
        return observations;
    }

    private static boolean hasExactLayout(AnonymousWorkspaceLayouts layouts, DisplaySetup setup) {
        try {
            return layouts.read().exact(setup).isPresent();
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    private static Position currentPosition(MainWindowPositions store) {
        try {
            return store.read().position(MONITOR).orElseThrow();
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }
}
