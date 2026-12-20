package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.shell.DisplaySetup;
import cz.auderis.audatty.app.gui.shell.WindowPlacementSupport;
import cz.auderis.audatty.app.workspace.AnonymousWorkspaceLayouts;
import cz.auderis.audatty.app.workspace.WorkspaceArrangement;
import cz.auderis.audatty.settings.SettingsJsonMapper;
import cz.auderis.audatty.settings.UiLayoutSettings;
import cz.auderis.audatty.ssh.SshConnectionState;
import cz.auderis.audatty.ssh.SshShellSession;
import cz.auderis.audatty.terminal.core.TerminalSize;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import javax.swing.JComponent;
import javax.swing.JRootPane;
import java.awt.Frame;
import java.awt.Rectangle;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static cz.auderis.audatty.app.GuiWorkspaceFixture.*;
import static org.assertj.core.api.Assertions.assertThat;

class MainWindowDisplaySetupAcceptanceTest {
    @TempDir Path home;

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void shouldKeepNativeFrameControlsAndFitLiveTerminalAfterMonitorSetupChanges() throws Exception {
        var initial = edt(() -> DisplaySetup.current().orElseThrow());
        var screen = initial.screens().getFirst();
        var destination = new DisplaySetup(List.of(new DisplaySetup.Screen(screen.x(), screen.y(), screen.width(),
                screen.height(), screen.pixelWidth(), screen.pixelHeight(), screen.scaleX() + 0.25, screen.scaleY() + 0.25, true)));
        var large = new Rectangle(screen.x() + 60, screen.y() + 40, 1000, 650);
        var small = new Rectangle(large.x, large.y, 940, 590);
        var layouts = new AnonymousWorkspaceLayouts(Files.createDirectories(home.resolve(".audatty")), new SettingsJsonMapper());
        var chrome = new UiLayoutSettings.ChromeVisibility(false, true);
        layouts.save(initial, new WorkspaceArrangement.Shell(
                edt(() -> WindowPlacementSupport.placementOf(large, false)), null, chrome, null, 246));
        layouts.save(destination, new WorkspaceArrangement.Shell(
                edt(() -> WindowPlacementSupport.placementOf(small, false)), null, chrome, null, 246));
        var sample = new AtomicReference<>(initial);
        var ptySize = new AtomicReference<TerminalSize>();
        try (var app = new GuiWorkspaceFixture(home, (_, _, _) -> new SshShellSession() {
            @Override public SshConnectionState state() { return SshConnectionState.CONNECTED; }
            @Override public void write(byte[] bytes) {}
            @Override public void resize(TerminalSize size) { ptySize.set(size); }
            @Override public void close() {}
        }, sample::get)) {
            await(() -> app.frame.getBounds().equals(large));
            app.open("gateway");
            await(() -> app.sessions().anyMatch(session -> session.status().connectionState() == SshConnectionState.CONNECTED));
            var session = edt(() -> app.sessions().findFirst().orElseThrow());
            var terminal = session.terminalPanel();
            var before = edt(terminal.screen()::size);

            sample.set(destination);
            await(() -> {
                var resized = terminal.screen().size();
                return app.frame.getBounds().equals(small) && resized.equals(ptySize.get())
                        && resized.columns() < before.columns() && resized.rows() < before.rows();
            });
            edt(() -> {
                var toolbar = children(session.view()).filter(JComponent.class::isInstance).map(JComponent.class::cast)
                        .filter(component -> "Session toolbar".equals(component.getAccessibleContext().getAccessibleName()))
                        .findFirst().orElseThrow();
                assertThat(toolbar.isShowing()).isTrue();
                assertThat(toolbar.getVisibleRect().getSize()).isEqualTo(toolbar.getSize());
                assertThat(terminal.getVisibleRect().getSize()).isEqualTo(terminal.getSize());
                var menuBar = app.frame.getJMenuBar();
                assertThat(menuBar.isShowing()).isTrue();
                assertThat(menuBar.getVisibleRect().getSize()).isEqualTo(menuBar.getSize());
                assertThat(menuBar.getWidth()).isEqualTo(app.frame.getContentPane().getWidth());
                assertThat(session.status().connectionState()).isEqualTo(SshConnectionState.CONNECTED);
                assertThat(app.frame.getExtendedState()).isEqualTo(Frame.NORMAL);
                assertThat(app.frame.isUndecorated()).isFalse();
                assertThat(app.frame.getRootPane().getWindowDecorationStyle()).as("system-managed Windows caption")
                        .isEqualTo(JRootPane.NONE);
            });
        }
    }
}
