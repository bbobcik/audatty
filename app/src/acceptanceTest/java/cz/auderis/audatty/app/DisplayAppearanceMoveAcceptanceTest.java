package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.shell.DisplayObservation;
import cz.auderis.audatty.app.gui.shell.DisplaySetup;
import cz.auderis.audatty.app.gui.presentation.PresentationWindow;
import cz.auderis.audatty.settings.*;
import cz.auderis.audatty.settings.DisplayAppearanceProfile.DisplayId;
import cz.auderis.audatty.ssh.SshConnectionState;
import cz.auderis.audatty.ssh.SshShellSession;
import cz.auderis.audatty.terminal.core.TerminalSize;
import cz.auderis.audatty.terminal.swing.TerminalMirrorPanel;
import cz.auderis.audatty.terminal.swing.TerminalTheme;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import java.awt.Rectangle;
import java.awt.Window;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Arrays;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static cz.auderis.audatty.app.GuiWorkspaceFixture.*;
import static org.assertj.core.api.Assertions.assertThat;

@EnabledOnOs(OS.WINDOWS)
class DisplayAppearanceMoveAcceptanceTest {
    @TempDir Path home;

    @Test
    void followsThePaneAcrossWindowsAndResizesTheSameTransport() throws Exception {
        writeSettings();
        var opens = new AtomicInteger();
        var sizes = new AtomicReference<TerminalSize>();
        try (var app = new GuiWorkspaceFixture(home, (_, size, _) -> {
            opens.incrementAndGet();
            sizes.set(size);
            return new SshShellSession() {
                @Override public SshConnectionState state() { return SshConnectionState.CONNECTED; }
                @Override public void write(byte[] bytes) {}
                @Override public void resize(TerminalSize size) { sizes.set(size); }
                @Override public void close() {}
            };
        }, () -> DisplaySetup.current().orElse(null), DisplayAppearanceMoveAcceptanceTest::displays)) {
            edt(() -> app.frame.setBounds(20, 40, 1000, 680));
            app.open("gateway");
            await(() -> app.sessions().anyMatch(session -> session.status().connectionState() == SshConnectionState.CONNECTED));
            var session = edt(() -> app.sessions().findFirst().orElseThrow());
            var pane = session.terminalPanel();
            var screen = pane.screen();
            await(() -> pane.preferences().fontSize() == 14);
            edt(() -> app.frame.setLocation(1600, 40));
            await(() -> pane.preferences().fontSize() == 22 && screen.size().equals(sizes.get()));
            assertThat(edt(() -> app.factory.detachSession(session, null, false))).isTrue();
            var detached = edt(() -> app.factory.windowFor(session));
            edt(() -> detached.setBounds(20, 40, 900, 650));
            await(() -> pane.preferences().fontSize() == 14 && screen.size().equals(sizes.get()));
            assertThat(edt(() -> app.factory.reattachSession(session, false))).isTrue();
            await(() -> pane.preferences().fontSize() == 22 && screen.size().equals(sizes.get()));
            edt(() -> menuItem(app.frame, "Presentation Mode").doClick(0));
            var mirror = edt(() -> Arrays.stream(Window.getWindows()).filter(Window::isShowing)
                    .flatMap(GuiWorkspaceFixture::children).filter(TerminalMirrorPanel.class::isInstance)
                    .map(TerminalMirrorPanel.class::cast).findFirst().orElseThrow());
            assertThat(edt(mirror::getBackground)).isEqualTo(TerminalTheme.dark().background());
            edt(PresentationWindow::stopPresenting);
            edt(() -> menuItem(app.frame, "Terminal Full Screen").doClick(0));
            await(() -> app.factory.windowFor(session) != app.frame && pane.isShowing());
            edt(() -> menuItem(app.frame, "Terminal Full Screen").doClick(0));
            await(() -> app.factory.windowFor(session) == app.frame && pane.preferences().fontSize() == 22);
            assertThat(pane.screen()).isSameAs(screen);
            assertThat(opens).hasValue(1);
        }
    }

    private void writeSettings() throws Exception {
        var profile = new SavedServerProfile("gateway", "Gateway", "example.test", 22, "operator",
                SavedServerAuthentication.KEYBOARD_INTERACTIVE, "", "", InheritableTerminalPreferences.empty());
        var visual = new TerminalVisualPreferences("DejaVu Sans Mono", 22, TerminalThemeName.LIGHT, CursorStyle.BLOCK,
                FontRenderingMode.ANTIALIAS, null, null, null, null, null);
        var row = new DisplayAppearanceProfile(new DisplayId("right"), "Right", new DisplayAppearanceSnapshot(visual, 4));
        var settings = ApplicationSettings.defaults();
        var tree = GroupEdits.addProfile(settings.configurationTree(), new GroupIdentity("internal", "root"), profile)
                .withDisplayAppearanceProfiles(DisplayAppearanceProfile.Scope.application(), List.of(row));
        var file = Files.createDirectories(home.resolve(".audatty")).resolve("settings.json");
        new ApplicationSettingsStore(file, new SettingsJsonMapper()).save(settings.withConfigurationTree(tree));
    }

    private static List<DisplayObservation> displays() {
        return List.of(display("left", new Rectangle(-2000, -1000, 3300, 3000)),
                display("right", new Rectangle(1300, -1000, 3400, 3000)));
    }

    private static DisplayObservation display(String key, Rectangle bounds) {
        return new DisplayObservation(key, bounds, key, bounds.width, bounds.height, 1, 1,
                Optional.empty(), Optional.of(new DisplayId(key)));
    }
}
