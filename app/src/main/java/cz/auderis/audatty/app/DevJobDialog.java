package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;

import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.KeyStroke;
import javax.swing.Timer;
import javax.swing.WindowConstants;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;

final class DevJobDialog {
    private DevJobDialog() {}

    static void show(JFrame owner, DevJobService jobs, String instanceId) {
        var dialog = new JDialog(owner, "Dedicated Development Session", false);
        var panel = new JPanel(new net.miginfocom.swing.MigLayout("insets 12, fillx", "[grow][]", "[]12[]"));
        var status = new JLabel(jobs.operatorStatus(instanceId));
        status.putClientProperty("html.disable", true);
        var stop = new JButton("Stop Session…");
        var share = new JButton("Share Output…");
        share.setEnabled(false);
        stop.setEnabled(jobs.operatorStoppable(instanceId));
        var refresh = new Timer(250, event -> {
            status.setText(jobs.operatorStatus(instanceId));
            share.setEnabled(jobs.operatorPreview(instanceId) != null);
            stop.setEnabled(jobs.operatorStoppable(instanceId));
        });
        stop.addActionListener(event -> {
            if (confirmStop(dialog, jobs, instanceId)) jobs.operatorStop(instanceId);
        });
        share.addActionListener(event -> {
            var preview = jobs.operatorPreview(instanceId);
            if (preview == null) return;
            var text = new JTextArea(preview.text(), 12, 64);
            text.setEditable(false);
            if (ResizableOptionPane.confirm(dialog, new JScrollPane(text),
                    "Share Development Output", "Share", JOptionPane.PLAIN_MESSAGE) && !jobs.approve(preview)) {
                JOptionPane.showMessageDialog(dialog, "Output changed. Open the preview again.");
            }
        });
        Runnable close = () -> {
            if (confirmStop(dialog, jobs, instanceId)) dialog.dispose();
        };
        panel.add(status, "span 2, growx, wmin 0, wrap");
        panel.add(share, "left");
        panel.add(stop, "right");
        dialog.setContentPane(panel);
        dialog.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        dialog.getRootPane().registerKeyboardAction(event -> close.run(),
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
        dialog.addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent event) { close.run(); }
            @Override public void windowClosed(WindowEvent event) {
                refresh.stop();
                jobs.operatorStop(instanceId);
            }
        });
        dialog.pack();
        dialog.setSize(Math.max(420, dialog.getWidth()), dialog.getHeight());
        dialog.setLocationRelativeTo(owner);
        refresh.start();
        dialog.setVisible(true);
    }

    /** Asks before ending a live session; an already ended one needs no confirmation. */
    private static boolean confirmStop(JDialog dialog, DevJobService jobs, String instanceId) {
        return !jobs.operatorStoppable(instanceId) || ResizableOptionPane.confirm(dialog,
                "Stop the development session?\nAny command still running in it is ended.",
                "Stop Development Session", "Stop Session", JOptionPane.WARNING_MESSAGE);
    }
}
