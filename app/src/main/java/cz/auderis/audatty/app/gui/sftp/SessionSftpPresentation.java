package cz.auderis.audatty.app.gui.sftp;

import java.util.function.BooleanSupplier;

/** Tracks the host of one session's SFTP workspace on the EDT. */
public final class SessionSftpPresentation {
    enum Mode { WINDOW, OVERLAY }

    public enum State {
        CLOSED("Open SFTP"),
        WINDOW("SFTP in a separate window. Switch to overlay"),
        OVERLAY("SFTP over the terminal. Switch to separate window");

        private final String action;

        State(String action) { this.action = action; }
        public String action() { return action; }
    }

    interface Hosts {
        void attach(Mode mode, boolean focus);
        void detach(Mode mode);
    }

    private final Hosts hosts;
    private final BooleanSupplier mayMove;
    private Mode preferred;
    private Mode mounted;

    SessionSftpPresentation(Hosts hosts, BooleanSupplier mayMove, Mode preferred) {
        this.hosts = hosts;
        this.mayMove = mayMove;
        this.preferred = preferred;
    }

    State state() {
        if (mounted == null) return State.CLOSED;
        return mounted == Mode.WINDOW ? State.WINDOW : State.OVERLAY;
    }

    Mode preferred() { return preferred; }

    void toggle() {
        if (mounted == null) show(preferred, true);
        else show(mounted == Mode.WINDOW ? Mode.OVERLAY : Mode.WINDOW, true);
    }

    boolean separateForFullScreen() {
        return mounted != Mode.OVERLAY || show(Mode.WINDOW, false);
    }

    boolean show(Mode mode, boolean focus) {
        if (mounted == mode) return true;
        if (!mayMove.getAsBoolean()) return false;
        close();
        hosts.attach(mode, focus);
        mounted = mode;
        preferred = mode;
        return true;
    }

    void close() {
        if (mounted == null) return;
        var old = mounted;
        mounted = null;
        hosts.detach(old);
    }
}
