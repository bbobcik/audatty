package cz.auderis.audatty.terminal.sim;

import com.formdev.flatlaf.FlatLightLaf;

import javax.swing.UIManager;
import javax.swing.SwingUtilities;

public final class TerminalSimulatorTool {

    private TerminalSimulatorTool() {
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            FlatLightLaf.setup();
            UIManager.put("Component.focusWidth", 1);
            new TerminalSimulatorFrame().setVisible(true);
        });
    }
}
