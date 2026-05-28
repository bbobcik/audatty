package cz.auderis.audatty.app;

import cz.auderis.audatty.mcp.api.McpApprovalHandler;

import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import java.lang.reflect.InvocationTargetException;
import java.util.concurrent.atomic.AtomicBoolean;

public final class SwingMcpApprovalHandler implements McpApprovalHandler {

    @Override
    public boolean approve(String remoteAddress) {
        if (SwingUtilities.isEventDispatchThread()) {
            return showApproval(remoteAddress);
        }
        AtomicBoolean approved = new AtomicBoolean(false);
        try {
            SwingUtilities.invokeAndWait(() -> approved.set(showApproval(remoteAddress)));
            return approved.get();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            return false;
        } catch (InvocationTargetException exception) {
            return false;
        }
    }

    private boolean showApproval(String remoteAddress) {
        int result = JOptionPane.showConfirmDialog(
                null,
                "Allow MCP access from " + remoteAddress + "?",
                "MCP Access Request",
                JOptionPane.YES_NO_OPTION,
                JOptionPane.WARNING_MESSAGE);
        return result == JOptionPane.YES_OPTION;
    }
}
