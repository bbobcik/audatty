package cz.auderis.audatty.terminal.swing.sim;

import javax.swing.SwingUtilities;

public final class TerminalSimulatorTool {

    private TerminalSimulatorTool() {
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new TerminalSimulatorFrame().setVisible(true));
    }
}
