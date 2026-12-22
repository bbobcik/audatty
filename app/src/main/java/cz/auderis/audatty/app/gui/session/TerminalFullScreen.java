package cz.auderis.audatty.app.gui.session;

import cz.auderis.audatty.app.gui.HelpSurfaces;
import cz.auderis.audatty.app.gui.shell.MainWindowKeyBindings;
import cz.auderis.audatty.terminal.swing.TerminalPanel;

import javax.swing.AbstractAction;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.MenuSelectionManager;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Container;
import java.awt.KeyEventDispatcher;
import java.awt.KeyboardFocusManager;
import java.awt.Window;
import java.awt.event.ActionEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.beans.PropertyChangeListener;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Moves the editable terminal between its session view and an undecorated host on the EDT. */
public final class TerminalFullScreen {
    private final KeyboardFocusManager focus = KeyboardFocusManager.getCurrentKeyboardFocusManager();
    // Focus can temporarily be null while AWT switches between two Audatty windows.
    private final Timer focusSettled = new Timer(120, event -> updateForeground());
    private final PropertyChangeListener focusListener = event -> focusSettled.restart();
    private final WindowAdapter originListener = new WindowAdapter() {
        @Override public void windowClosed(WindowEvent event) { exitFrom((JFrame) event.getWindow()); }
    };
    private final Consumer<JFrame> reportFailure;
    private Request request;
    private JDialog host;

    public TerminalFullScreen(Consumer<JFrame> reportFailure) {
        this.reportFailure = reportFailure;
        focusSettled.setRepeats(false);
    }

    public Window host(TerminalPanel terminal) {
        return request != null && request.terminal == terminal ? host : null;
    }

    public boolean isRequested(JFrame owner, TerminalPanel terminal) {
        return request != null && request.origin == owner && request.terminal == terminal;
    }

    public void exitFrom(JFrame owner) {
        if (request != null && request.origin == owner) exit(false);
    }

    public void exitFor(TerminalPanel terminal) {
        if (request != null && request.terminal == terminal) exit(false);
    }

    public void toggle(JFrame source, TerminalPanel terminal) {
        if (isRequested(source, terminal)) {
            exit(true);
            return;
        }
        if (!terminal.isShowing() || SwingUtilities.getWindowAncestor(terminal) != source) return;
        exit(false);
        request = new Request(source, terminal.getParent(), terminal, source.getMostRecentFocusOwner());
        source.addWindowListener(originListener);
        focus.addPropertyChangeListener("focusedWindow", focusListener);
        openHost();
    }

    private void updateForeground() {
        if (request == null) return;
        var focusedWindow = focus.getFocusedWindow();
        if (host != null && focusedWindow == null) {
            closeHost(request, false);
        } else if (host == null && focusedWindow instanceof JFrame) {
            if (!request.terminal.isShowing() || SwingUtilities.getWindowAncestor(request.terminal) != request.origin) {
                exit(false);
                return;
            }
            openHost();
        }
    }

    private void openHost() {
        var active = request;
        try {
            showHost(active);
        } catch (RuntimeException failure) {
            exit(false);
            reportFailure.accept(active.origin);
        }
    }

    private void showHost(Request active) {
        var terminal = active.terminal;
        var configuration = active.origin.getGraphicsConfiguration();
        var window = new JDialog(active.origin, active.origin.getTitle(), JDialog.ModalityType.MODELESS, configuration);
        window.setUndecorated(true);
        window.setType(Window.Type.UTILITY);
        window.setDefaultCloseOperation(JDialog.DO_NOTHING_ON_CLOSE);
        window.setIconImages(active.origin.getIconImages());
        window.setBounds(configuration.getBounds());
        host = window;
        window.addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent event) { exitForHost(); }
            @Override public void windowClosed(WindowEvent event) { exitForHost(); }

            private void exitForHost() {
                if (host == window) exit(true);
            }
        });
        installShortcut(window, () -> host == window, () -> exit(true));
        var copy = new AbstractAction() {
            @Override public void actionPerformed(ActionEvent event) { terminal.copyVisibleTextToClipboard(); }
        };
        var paste = new AbstractAction() {
            @Override public void actionPerformed(ActionEvent event) { terminal.pasteClipboardText(); }
        };
        MainWindowKeyBindings.bindWorkspaceCommand(window, "fullscreen.copy", KeyEvent.VK_C, copy);
        MainWindowKeyBindings.bindWorkspaceCommand(window, "fullscreen.paste", KeyEvent.VK_V, paste);
        terminal.setViewportResizeSuspended(true);
        try {
            window.setContentPane(terminal);
            HelpSurfaces.mark(window.getRootPane(), "view.full-screen");
            window.setVisible(true);
            window.validate();
            terminal.requestFocusInWindow();
        } finally {
            terminal.setViewportResizeSuspended(false);
        }
    }

    public void exit(boolean restoreFocus) {
        var active = request;
        if (active == null) return;
        request = null;
        active.origin.removeWindowListener(originListener);
        focus.removePropertyChangeListener("focusedWindow", focusListener);
        focusSettled.stop();
        closeHost(active, restoreFocus);
    }

    private void closeHost(Request active, boolean restoreFocus) {
        var window = host;
        if (window == null) return;
        host = null;
        active.terminal.setViewportResizeSuspended(true);
        try {
            window.setContentPane(new JPanel());
            active.parent.add(active.terminal, BorderLayout.CENTER);
            window.dispose();
            active.origin.validate();
            if (restoreFocus && active.origin.isShowing()) {
                active.origin.toFront();
                SwingUtilities.invokeLater(() -> {
                    if (active.previousFocus == null || !active.previousFocus.isShowing()
                            || !active.previousFocus.requestFocusInWindow()) active.terminal.requestFocusInWindow();
                });
            }
        } finally {
            active.terminal.setViewportResizeSuspended(false);
        }
    }

    public static void installShortcut(Window window, BooleanSupplier available, Runnable toggle) {
        var focus = KeyboardFocusManager.getCurrentKeyboardFocusManager();
        var dispatcher = new KeyEventDispatcher() {
            private boolean enter;

            private void reset() { enter = false; }

            @Override public boolean dispatchKeyEvent(KeyEvent event) {
                if (focus.getFocusedWindow() != window) {
                    enter = false;
                    return false;
                }
                if (enter && event.getID() == KeyEvent.KEY_TYPED
                        && (event.getKeyChar() == '\n' || event.getKeyChar() == '\r')) return true;
                if (event.getKeyCode() != KeyEvent.VK_ENTER) return false;
                if (enter && event.getID() == KeyEvent.KEY_RELEASED) {
                    enter = false;
                    if (available.getAsBoolean()) toggle.run();
                    return true;
                }
                if (event.getID() == KeyEvent.KEY_PRESSED && (enter
                        || event.getModifiersEx() == InputEvent.ALT_DOWN_MASK && available.getAsBoolean()
                        && MenuSelectionManager.defaultManager().getSelectedPath().length == 0)) {
                    enter = true;
                    return true;
                }
                return false;
            }
        };
        focus.addKeyEventDispatcher(dispatcher);
        var cleanup = new WindowAdapter() {
            @Override public void windowLostFocus(WindowEvent event) { dispatcher.reset(); }
            @Override public void windowClosed(WindowEvent event) { focus.removeKeyEventDispatcher(dispatcher); }
        };
        window.addWindowFocusListener(cleanup);
        window.addWindowListener(cleanup);
    }

    private record Request(JFrame origin, Container parent, TerminalPanel terminal, Component previousFocus) {}
}
