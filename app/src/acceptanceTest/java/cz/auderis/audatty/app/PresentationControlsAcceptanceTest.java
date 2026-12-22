package cz.auderis.audatty.app;

import cz.auderis.audatty.terminal.swing.TerminalMirrorPanel;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import cz.auderis.audatty.app.gui.presentation.PresentationWindow;

import cz.auderis.audatty.app.gui.shell.DetachedSessionWindow;
import cz.auderis.audatty.ssh.SshConnectionState;
import cz.auderis.audatty.ssh.SshShellSession;
import cz.auderis.audatty.terminal.core.TerminalSize;
import cz.auderis.audatty.terminal.swing.PresentationKeystrokeMode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.swing.JMenu;
import javax.swing.JToggleButton;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.Window;
import java.nio.file.Path;
import java.util.Arrays;

import static cz.auderis.audatty.app.GuiWorkspaceFixture.*;
import static org.assertj.core.api.Assertions.assertThat;

class PresentationControlsAcceptanceTest {
    @TempDir Path home;

    @ParameterizedTest
    @CsvSource({"1100,420", "560,700"})
    void shrinksTheResizedPresentationWindowAroundTheTerminal(int width, int height) throws Exception {
        try (var app = new GuiWorkspaceFixture(home, (parameters, size, listener) -> new SshShellSession() {
            @Override public SshConnectionState state() { return SshConnectionState.CONNECTED; }
            @Override public void write(byte[] bytes) {}
            @Override public void resize(TerminalSize size) {}
            @Override public void close() {}
        })) {
            app.open("gateway");
            await(() -> app.sessions().anyMatch(n -> n.status().connectionState() == SshConnectionState.CONNECTED));
            var session = edt(() -> app.sessions().findFirst().orElseThrow());
            var grid = edt(session.terminalPanel()::currentTerminalSize);
            edt(() -> menuItem(app.frame, "Presentation Mode").doClick(0));
            await(PresentationWindow::isPresenting);
            var window = edt(PresentationControlsAcceptanceTest::presentationWindow);
            var mirror = edt(() -> children(window).filter(TerminalMirrorPanel.class::isInstance)
                    .map(TerminalMirrorPanel.class::cast).findFirst().orElseThrow());

            edt(() -> window.setSize(width, height));

            await(() -> {
                var fitted = mirror.fittedGridSize(mirror.getSize());
                return window.getWidth() <= width && window.getHeight() <= height
                        && mirror.getWidth() - fitted.width <= 1 && mirror.getHeight() - fitted.height <= 1;
            });
            assertThat(edt(session.terminalPanel()::currentTerminalSize)).isEqualTo(grid);
        } finally {
            edt(PresentationWindow::stopPresenting);
        }
    }

    @Test
    void bindsKeystrokeControlsToThePresentingSessionToolbar() throws Exception {
        try (var app = new GuiWorkspaceFixture(home, (parameters, size, listener) -> new SshShellSession() {
            @Override public SshConnectionState state() { return SshConnectionState.CONNECTED; }
            @Override public void write(byte[] bytes) {}
            @Override public void resize(TerminalSize size) {}
            @Override public void close() {}
        })) {
            edt(() -> app.frame.setSize(1200, 700));
            app.open("gateway");
            await(() -> app.sessions().anyMatch(n -> n.status().connectionState() == SshConnectionState.CONNECTED));
            var session = edt(() -> app.sessions().findFirst().orElseThrow());
            edt(() -> menuItem(app.frame, "Presentation Mode").doClick(0));
            await(PresentationWindow::isPresenting);
            var toolbar = edt(() -> children(session.view())
                    .filter(c -> c.getAccessibleContext() != null
                            && "Session toolbar".equals(c.getAccessibleContext().getAccessibleName()))
                    .findFirst().orElseThrow());
            edt(() -> {
                var choices = keystrokeButtons(toolbar).toList();
                assertThat(choices).hasSize(3).allMatch(button -> button.isShowing() && button.isFocusable());
                var presentation = presentationWindow();
                assertThat(buttons(presentation).filter(JToggleButton.class::isInstance)).isEmpty();
                var modes = (JMenu) menuItem(app.frame, "Presentation Keystrokes");
                choices.get(2).doClick(0);
                assertThat(session.terminalPanel().presentationKeystrokeMode())
                        .isEqualTo(PresentationKeystrokeMode.SPECIAL_AND_FOLLOWING);
                assertThat(modes.getItem(2).isSelected()).isTrue();
                assertThat(choices.get(2).isSelected()).isTrue();

                menuItem(app.frame, "Compact Mode").doClick(0);
                assertThat(app.factory.connectionTree.isShowing()).isFalse();
                assertThat(toolbar.isShowing()).isFalse();
                modes.getItem(1).doClick(0);
                assertThat(session.terminalPanel().presentationKeystrokeMode()).isEqualTo(PresentationKeystrokeMode.SPECIAL_ONLY);
                assertThat(choices.get(1).isSelected()).isTrue();
                menuItem(app.frame, "Compact Mode").doClick(0);
            });
            await(toolbar::isShowing);
            edt(() -> buttons(toolbar).filter(button -> "Move Session Between Windows".equals(name(button)))
                    .findFirst().orElseThrow().doClick(0));
            await(() -> SwingUtilities.getWindowAncestor(toolbar) instanceof DetachedSessionWindow && toolbar.isShowing());

            app.open("staging");
            await(() -> app.sessions().anyMatch(other -> other != session && other.view().isShowing()));
            edt(() -> {
                var other = app.sessions().filter(candidate -> candidate != session).findFirst().orElseThrow();
                assertThat(keystrokeButtons(other.view())).isEmpty();
                assertThat(keystrokeButtons(toolbar)).hasSize(3);
                presentationWindow().dispose();
            });
            await(() -> keystrokeButtons(toolbar).findAny().isEmpty());
            edt(() -> {
                assertThat(session.terminalPanel().presentationKeystrokeMode()).isEqualTo(PresentationKeystrokeMode.NONE);
                var modes = (JMenu) menuItem(app.frame, "Presentation Keystrokes");
                assertThat(modes.getItem(1).isEnabled()).isFalse();
            });
        }
    }

    private static String name(Component component) {
        return component.getAccessibleContext().getAccessibleName();
    }

    private static java.util.stream.Stream<javax.swing.AbstractButton> keystrokeButtons(Component root) {
        return buttons(root).filter(JToggleButton.class::isInstance).filter(button ->
                button.getParent() instanceof cz.auderis.audatty.app.gui.shell.PresentationKeystrokeControls);
    }

    private static Window presentationWindow() {
        return Arrays.stream(Window.getWindows()).filter(PresentationWindow.class::isInstance)
                .filter(Window::isShowing).findFirst().orElseThrow();
    }
}
