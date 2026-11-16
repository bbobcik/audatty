package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import cz.auderis.audatty.mcp.api.McpApprovalHandler;
import lombok.extern.slf4j.Slf4j;

import javax.swing.JCheckBox;
import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import java.lang.reflect.InvocationTargetException;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Provides swing mcp approval handler behavior for desktop application code.
 */

@Slf4j
public final class SwingMcpApprovalHandler implements McpApprovalHandler {

    /**
     * {@inheritDoc}
     */
    @Override
    public Decision approve(String clientDescription) {
        log.info("MCP access approval requested client={}", clientDescription);
        if (SwingUtilities.isEventDispatchThread()) {
            return showApproval(clientDescription);
        }
        var approved = new AtomicReference<>(Decision.DENY);
        try {
            SwingUtilities.invokeAndWait(() -> approved.set(showApproval(clientDescription)));
            return approved.get();
        } catch (InterruptedException exception) {
            Thread.currentThread()
                  .interrupt();
            log.warn("MCP access approval interrupted client={}", clientDescription, exception);
            return Decision.DENY;
        } catch (InvocationTargetException exception) {
            log.warn("MCP access approval dialog failed client={}", clientDescription, exception);
            return Decision.DENY;
        }
    }

    private Decision showApproval(String clientDescription) {
        var allowForRun = new JCheckBox("Allow all local MCP clients for this run");
        var options = new Object[] {"Allow", "Deny"};
        int result = ResizableOptionPane.showOptionDialog(
                null,
                new Object[] {"Allow MCP access from " + clientDescription + "?", allowForRun,
                        "You can turn this off from Help > Reset AI access."},
                "MCP Access Request",
                JOptionPane.YES_NO_OPTION,
                JOptionPane.WARNING_MESSAGE, null, options, options[1]);
        Decision decision = result == 0
                ? (allowForRun.isSelected() ? Decision.ALLOW_FOR_LISTENER_RUN : Decision.ALLOW_ONCE)
                : Decision.DENY;
        log.info("MCP access approval completed client={} decision={}", clientDescription, decision);
        return decision;
    }
}
