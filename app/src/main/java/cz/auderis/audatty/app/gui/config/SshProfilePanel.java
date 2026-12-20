package cz.auderis.audatty.app.gui.config;

import cz.auderis.audatty.ssh.SshKeepalivePolicy;
import net.miginfocom.swing.MigLayout;

import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JSeparator;
import javax.swing.JSpinner;
import javax.swing.Scrollable;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Rectangle;

/** Keeps the SSH form fitted to the settings viewport while allowing vertical scrolling. */
final class SshProfilePanel extends JPanel implements Scrollable {
    static String defaultIntervalLabel() {
        return "Every " + SshKeepalivePolicy.DEFAULT_SHELL_INTERVAL.toHours() + " hours (default)";
    }

    SshProfilePanel(JCheckBox keepalive, JSpinner interval, ForwardingRulesEditor forwarding,
                    JButton sftp, JButton route) {
        super(new MigLayout("insets 16 18 16 18, fillx, hidemode 3", "[0,grow,fill]"));
        setOpaque(false);

        heading("Keepalive", 0);
        add(keepalive, "left, wrap");
        var fallback = new JLabel(defaultIntervalLabel());
        add(fallback, "left, wrap, hidemode 3");
        var seconds = new JLabel("Interval (seconds)");
        Runnable refresh = () -> {
            seconds.setVisible(keepalive.isSelected());
            interval.setVisible(keepalive.isSelected());
            fallback.setVisible(!keepalive.isSelected());
            interval.setEnabled(keepalive.isSelected());
        };
        keepalive.addItemListener(_ -> refresh.run());
        refresh.run();
        seconds.setLabelFor(interval);
        add(seconds, "split 2, left, gapright 8, flowx");
        add(interval, "left, width 84!, wrap");

        heading("Port forwarding", 14);
        add(forwarding, "growx, wrap");

        heading("Connection tools", 14);
        add(sftp, "split 2, left");
        add(route, "left, wrap");
    }

    private void heading(String title, int gapAbove) {
        var heading = new JLabel(title);
        heading.setFont(heading.getFont().deriveFont(Font.BOLD));
        add(heading, "split 2, left, gapright 8, gaptop " + gapAbove);
        add(new JSeparator(), "growx, gaptop " + gapAbove + ", wrap 5");
    }

    @Override public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
    @Override public boolean getScrollableTracksViewportWidth() { return true; }
    @Override public boolean getScrollableTracksViewportHeight() { return false; }
    @Override public int getScrollableUnitIncrement(Rectangle visible, int orientation, int direction) { return 16; }
    @Override public int getScrollableBlockIncrement(Rectangle visible, int orientation, int direction) {
        return Math.max(16, visible.height - 16);
    }
}
