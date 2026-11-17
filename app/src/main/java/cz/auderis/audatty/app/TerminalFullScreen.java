package cz.auderis.audatty.app;

import cz.auderis.audatty.terminal.swing.TerminalPanel;

import javax.swing.JFrame;
import javax.swing.MenuSelectionManager;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.Container;
import java.awt.Component;
import java.awt.GraphicsDevice;
import java.awt.KeyEventDispatcher;
import java.awt.KeyboardFocusManager;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.function.BooleanSupplier;

/** Moves the editable terminal between its session view and an undecorated host on the EDT. */
final class TerminalFullScreen {
    private Mount mount;

    JFrame host(TerminalPanel terminal) {
        return mount != null && mount.terminal == terminal ? mount.host : null;
    }

    void exitFrom(JFrame owner) {
        if (mount != null && mount.origin == owner) exit(false);
    }

    void exitFor(TerminalPanel terminal) {
        if (host(terminal) != null) exit(false);
    }

    void toggle(JFrame source, TerminalPanel terminal) {
        if (host(terminal) != null) {
            exit(true);
            return;
        }
        if (!terminal.isShowing() || SwingUtilities.getWindowAncestor(terminal) != source) return;
        exit(false);
        var configuration = source.getGraphicsConfiguration();
        var device = configuration.getDevice();
        if (device.getFullScreenWindow() != null) throw new IllegalStateException("Monitor already has a full-screen window");
        var frame = new JFrame(source.getTitle(), configuration);
        frame.setUndecorated(true);
        frame.setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        frame.setIconImages(source.getIconImages());
        frame.setBounds(configuration.getBounds());
        var sourceClosed = new WindowAdapter() {
            @Override public void windowClosed(WindowEvent event) { exitFrom(source); }
        };
        var active = new Mount(source, frame, device, terminal.getParent(), terminal, source.getMostRecentFocusOwner(), sourceClosed);
        terminal.setViewportResizeSuspended(true);
        mount = active;
        source.addWindowListener(sourceClosed);
        frame.addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent event) { exitForHost(); }
            @Override public void windowClosed(WindowEvent event) { exitForHost(); }

            private void exitForHost() {
                if (mount == active) exit(true);
            }
        });
        installShortcut(frame, () -> mount == active, () -> exit(true));
        var copy = new javax.swing.AbstractAction() {
            @Override public void actionPerformed(java.awt.event.ActionEvent event) { terminal.copyVisibleTextToClipboard(); }
        };
        var paste = new javax.swing.AbstractAction() {
            @Override public void actionPerformed(java.awt.event.ActionEvent event) { terminal.pasteClipboardText(); }
        };
        cz.auderis.audatty.app.gui.shell.MainWindowKeyBindings.bindWorkspaceCommand(frame, "fullscreen.copy", KeyEvent.VK_C, copy);
        cz.auderis.audatty.app.gui.shell.MainWindowKeyBindings.bindWorkspaceCommand(frame, "fullscreen.paste", KeyEvent.VK_V, paste);
        try {
            frame.setContentPane(terminal);
            device.setFullScreenWindow(frame);
            frame.validate();
            terminal.requestFocusInWindow();
        } catch (RuntimeException failure) {
            exit(true);
            throw failure;
        } finally {
            terminal.setViewportResizeSuspended(false);
        }
    }

    void exit(boolean restoreFocus) {
        var active = mount;
        if (active == null) return;
        mount = null;
        active.origin.removeWindowListener(active.sourceClosed);
        active.terminal.setViewportResizeSuspended(true);
        try {
            active.host.setContentPane(new javax.swing.JPanel());
            active.parent.add(active.terminal, BorderLayout.CENTER);
            if (active.device.getFullScreenWindow() == active.host) active.device.setFullScreenWindow(null);
            active.host.dispose();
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

    static void installShortcut(JFrame window, BooleanSupplier available, Runnable toggle) {
        var focus = KeyboardFocusManager.getCurrentKeyboardFocusManager();
        KeyEventDispatcher dispatcher = new KeyEventDispatcher() {
            private boolean enter;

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
        window.addWindowListener(new WindowAdapter() {
            @Override public void windowClosed(WindowEvent event) { focus.removeKeyEventDispatcher(dispatcher); }
        });
    }

    private record Mount(JFrame origin, JFrame host, GraphicsDevice device, Container parent,
                         TerminalPanel terminal, Component previousFocus, WindowAdapter sourceClosed) {}
}
