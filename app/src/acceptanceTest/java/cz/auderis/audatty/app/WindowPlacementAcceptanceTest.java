package cz.auderis.audatty.app;

import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.awt.Frame;
import java.awt.Rectangle;
import java.awt.Toolkit;
import java.awt.event.WindowEvent;
import java.nio.file.Path;

import static cz.auderis.audatty.app.GuiWorkspaceFixture.*;
import static org.assertj.core.api.Assertions.assertThat;

class WindowPlacementAcceptanceTest {
    @TempDir Path home;

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldRestoreNormalBoundsAndOverviewPlacementAfterRestart(boolean maximize) throws Exception {
        Rectangle main;
        Rectangle overview;
        if (maximize) assumeWindowManager();
        try (var app = fixture()) {
            var work = edt(() -> {
                var graphics = app.frame.getGraphicsConfiguration();
                var bounds = graphics.getBounds();
                var insets = Toolkit.getDefaultToolkit().getScreenInsets(graphics);
                return new Rectangle(bounds.x + insets.left, bounds.y + insets.top,
                        bounds.width - insets.left - insets.right, bounds.height - insets.bottom - insets.top);
            });
            main = new Rectangle(work.x + 60, work.y + 40, 1000, 650);
            overview = new Rectangle(work.x + 110, work.y + 90, 720, 430);
            edt(() -> app.frame.setBounds(main));
            await(() -> app.frame.getBounds().equals(main));
            edt(() -> menuItem(app.frame, "Session Overview…").doClick(0));
            var preview = app.dialog("Session Overview");
            edt(() -> preview.setBounds(overview));
            await(() -> preview.getBounds().equals(overview));
            app.answer(preview, "Cancel");
            await(() -> !preview.isShowing());
            int state = maximize ? Frame.MAXIMIZED_BOTH : Frame.ICONIFIED;
            edt(() -> app.frame.setExtendedState(state));
            await(() -> (app.frame.getExtendedState() & state) == state);
            edt(() -> app.frame.dispatchEvent(new WindowEvent(app.frame, WindowEvent.WINDOW_CLOSING)));
            await(() -> !app.frame.isDisplayable());
        }
        try (var app = fixture()) {
            if (maximize) await(() -> (app.frame.getExtendedState() & Frame.MAXIMIZED_BOTH) == Frame.MAXIMIZED_BOTH);
            edt(() -> app.frame.setExtendedState(Frame.NORMAL));
            await(() -> app.frame.getBounds().equals(main));
            edt(() -> menuItem(app.frame, "Session Overview…").doClick(0));
            var restoredPreview = app.dialog("Session Overview");
            Rectangle restored = edt(() -> { return restoredPreview.getBounds(); });
            assertThat(restored).isEqualTo(overview);
        }
    }

    private GuiWorkspaceFixture fixture() throws Exception {
        return new GuiWorkspaceFixture(home, (parameters, size, listener) -> {
            throw new AssertionError("Unexpected connection");
        });
    }
}
