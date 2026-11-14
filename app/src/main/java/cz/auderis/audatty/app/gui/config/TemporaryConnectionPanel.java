package cz.auderis.audatty.app.gui.config;

import net.miginfocom.swing.MigLayout;

import javax.swing.Action;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;

/** Shows the endpoint and the explicit save action for an ad hoc connection. */
public final class TemporaryConnectionPanel extends JPanel {
    private static final long serialVersionUID = 1L;

    public TemporaryConnectionPanel(String endpoint, Action saveAsProfile) {
        super(new MigLayout("insets 12, fillx", "[0,grow,fill]", ""));
        add(new JLabel("Temporary connection"), "wrap");
        var value = new JTextField(endpoint);
        value.setEditable(false);
        value.getAccessibleContext().setAccessibleName("Endpoint");
        add(value, "growx, wrap");
        add(new JButton(saveAsProfile), "left");
    }
}
