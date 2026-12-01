package cz.auderis.audatty.app.gui.sftp;

import cz.auderis.audatty.app.gui.shell.SessionTerminalView;
import org.junit.jupiter.api.Test;

import javax.swing.*;
import java.awt.Rectangle;
import java.util.ArrayList;

import static cz.auderis.audatty.app.gui.sftp.SessionSftpPresentation.Mode.*;
import static cz.auderis.audatty.app.gui.sftp.SessionSftpPresentation.State.CLOSED;
import static org.assertj.core.api.Assertions.assertThat;

class SessionSftpPresentationTest {
    @Test
    void shouldToggleOneWorkspaceForItsExactSession() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            var first = new Fixture();
            var second = new Fixture();
            var states = new ArrayList<SessionSftpPresentation.State>();
            states.add(first.presentation.state());
            for (int click = 0; click < 3; click++) {
                first.presentation.toggle();
                states.add(first.presentation.state());
            }
            assertThat(states).containsExactly(CLOSED, SessionSftpPresentation.State.WINDOW,
                    SessionSftpPresentation.State.OVERLAY, SessionSftpPresentation.State.WINDOW);
            assertThat(first.events).containsExactly("attach WINDOW true", "detach WINDOW",
                    "attach OVERLAY true", "detach OVERLAY", "attach WINDOW true");
            assertThat(second.presentation.state()).isEqualTo(CLOSED);
            assertThat(second.events).isEmpty();
        });
    }

    @Test
    void shouldKeepOverlayWithItsView() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            var terminal = new JPanel();
            terminal.setFocusable(true);
            var overlay = new JPanel();
            var view = new SessionTerminalView("Fixture", terminal);
            var first = new JPanel();
            var second = new JPanel();
            first.add(view);
            view.setSize(800, 600);
            view.doLayout();
            terminal.getParent().getParent().doLayout();
            terminal.getParent().doLayout();
            var original = new Rectangle(terminal.getBounds());

            view.mountSftpOverlay(overlay);
            second.add(view);
            terminal.getParent().getParent().doLayout();
            terminal.getParent().doLayout();

            assertThat(SwingUtilities.isDescendingFrom(overlay, second)).isTrue();
            assertThat(terminal.getBounds()).isEqualTo(original);
            assertThat(terminal.isFocusable()).isFalse();
            view.unmountSftpOverlay(overlay);
            assertThat(overlay.getParent()).isNull();
            assertThat(terminal.isFocusable()).isTrue();
        });
    }

    @Test
    void shouldDetachForFullScreenWithoutClosing() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            var fixture = new Fixture();
            fixture.presentation.show(OVERLAY, true);
            assertThat(fixture.presentation.separateForFullScreen()).isTrue();
            assertThat(fixture.presentation.state()).isEqualTo(SessionSftpPresentation.State.WINDOW);
            assertThat(fixture.events).containsExactly("attach OVERLAY true", "detach OVERLAY", "attach WINDOW false");
        });
    }

    private static final class Fixture implements SessionSftpPresentation.Hosts {
        private final ArrayList<String> events = new ArrayList<>();
        private final SessionSftpPresentation presentation = new SessionSftpPresentation(this, () -> true, WINDOW);

        @Override public void attach(SessionSftpPresentation.Mode mode, boolean focus) {
            events.add("attach " + mode + " " + focus);
        }

        @Override public void detach(SessionSftpPresentation.Mode mode) {
            events.add("detach " + mode);
        }
    }
}
