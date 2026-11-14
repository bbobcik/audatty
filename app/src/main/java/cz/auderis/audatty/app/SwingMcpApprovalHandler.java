package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import cz.auderis.audatty.mcp.api.McpApprovalHandler;
import lombok.extern.slf4j.Slf4j;

import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import java.lang.reflect.InvocationTargetException;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Provides swing mcp approval handler behavior for desktop application code.
 */

@Slf4j
public final class SwingMcpApprovalHandler implements McpApprovalHandler {

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean approve(String remoteAddress) {
        log.info("MCP access approval requested remoteAddress={}", remoteAddress);
        if (SwingUtilities.isEventDispatchThread()) {
            return showApproval(remoteAddress);
        }
        AtomicBoolean approved = new AtomicBoolean(false);
        try {
            SwingUtilities.invokeAndWait(() -> approved.set(showApproval(remoteAddress)));
            return approved.get();
        } catch (InterruptedException exception) {
            Thread.currentThread()
                  .interrupt();
            log.warn("MCP access approval interrupted remoteAddress={}", remoteAddress, exception);
            return false;
        } catch (InvocationTargetException exception) {
            log.warn("MCP access approval dialog failed remoteAddress={}", remoteAddress, exception);
            return false;
        }
    }

    private boolean showApproval(String remoteAddress) {
        int result = ResizableOptionPane.showConfirmDialog(
                null,
                "Allow MCP access from " + remoteAddress + "?",
                "MCP Access Request",
                JOptionPane.YES_NO_OPTION,
                JOptionPane.WARNING_MESSAGE);
        boolean approved = result == JOptionPane.YES_OPTION;
        log.info("MCP access approval completed remoteAddress={} approved={}", remoteAddress, approved);
        return approved;
    }
}
