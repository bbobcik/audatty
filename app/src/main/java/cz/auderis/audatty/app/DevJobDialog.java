package cz.auderis.audatty.app;

import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.Timer;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;

final class DevJobDialog {
    private DevJobDialog() {}

    static void show(JFrame owner, DevJobService jobs, String instanceId) {
        var dialog = new JDialog(owner, "Dedicated Development Session", false);
        var panel = new JPanel(new net.miginfocom.swing.MigLayout("wrap 2"));
        var status = new JLabel(jobs.operatorStatus(instanceId));
        status.putClientProperty("html.disable", true);
        var stop = new JButton("Stop Session");
        var share = new JButton("Share Output…");
        var refresh = new Timer(250, event -> {
            status.setText(jobs.operatorStatus(instanceId));
            share.setEnabled(jobs.operatorPreview(instanceId) != null);
        });
        stop.addActionListener(event -> jobs.operatorStop(instanceId));
        share.addActionListener(event -> {
            var preview = jobs.operatorPreview(instanceId);
            if (preview == null) return;
            var text = new JTextArea(preview.text(), 12, 64);
            text.setEditable(false);
            int result = JOptionPane.showConfirmDialog(dialog, new JScrollPane(text), "Share Development Output",
                    JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
            if (result == JOptionPane.OK_OPTION && !jobs.approve(preview)) {
                JOptionPane.showMessageDialog(dialog, "Output changed. Open the preview again.");
            }
        });
        panel.add(status, "span 2, growx");
        panel.add(stop);
        panel.add(share);
        dialog.setContentPane(panel);
        dialog.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
        dialog.addWindowListener(new WindowAdapter() {
            @Override public void windowClosed(WindowEvent event) {
                refresh.stop();
                jobs.operatorStop(instanceId);
            }
        });
        dialog.pack();
        dialog.setLocationRelativeTo(owner);
        refresh.start();
        dialog.setVisible(true);
    }
}
