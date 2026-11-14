package cz.auderis.audatty.app.gui.shell;

import cz.auderis.audatty.settings.WindowPlacement;

import javax.swing.Action;
import javax.swing.JFrame;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JMenuItem;
import java.awt.Dimension;
import java.awt.event.ActionEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.Optional;

/** Hosts the same editable view while its session is outside the main workspace. */
public final class DetachedSessionWindow extends JFrame {
    private static final long serialVersionUID = 1L;

    private final transient WindowPlacementSupport placement;
    private final transient Dimension initialSize;
    private final JMenu sessionMenu = new JMenu("Session");

    public DetachedSessionWindow(JFrame owner, SessionTerminalView view, Action returnToMain, Action closeSession) {
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        setMinimumSize(new Dimension(520, 340));
        initialSize = new Dimension(Math.max(640, view.getWidth() + 18), Math.max(420, view.getHeight() + 64));
        setSize(initialSize);
        setLocationRelativeTo(owner);
        placement = new WindowPlacementSupport(this);
        var menuBar = new JMenuBar();
        sessionMenu.add(new JMenuItem(returnToMain));
        sessionMenu.add(new JMenuItem(closeSession));
        menuBar.add(sessionMenu);
        setJMenuBar(menuBar);
        addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent event) {
                returnToMain.actionPerformed(new ActionEvent(DetachedSessionWindow.this, ActionEvent.ACTION_PERFORMED, ""));
            }
        });
    }

    public void mount(SessionTerminalView view) {
        setContentPane(view);
    }

    public void addSessionAction(Action action) {
        sessionMenu.add(new JMenuItem(action));
    }

    public void restore(WindowPlacement saved) {
        placement.restore(saved, initialSize);
    }

    public Optional<WindowPlacement> placement() {
        return placement.snapshot();
    }
}
