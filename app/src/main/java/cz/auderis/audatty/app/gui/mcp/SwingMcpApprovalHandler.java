package cz.auderis.audatty.app.gui.mcp;

import cz.auderis.audatty.app.gui.HelpSurfaces;
import cz.auderis.audatty.app.diagnostics.OperationDiagnostics;

import com.google.inject.Singleton;
import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import cz.auderis.audatty.mcp.api.McpApprovalHandler;
import lombok.extern.slf4j.Slf4j;

import javax.swing.JCheckBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import java.awt.Dialog;
import java.awt.KeyboardFocusManager;
import java.awt.Window;
import java.lang.reflect.InvocationTargetException;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;

/**
 * Provides swing mcp approval handler behavior for desktop application code.
 */

@Slf4j
@Singleton
public final class SwingMcpApprovalHandler implements McpApprovalHandler {
    private final Function<JDialog, Runnable> notifyBackground;
    private Window mainWindow;

    public SwingMcpApprovalHandler() {
        this(McpApprovalAttention::notify);
    }

    SwingMcpApprovalHandler(Function<JDialog, Runnable> notifyBackground) {
        this.notifyBackground = notifyBackground;
    }

    public void setMainWindow(Window window) {
        mainWindow = window;
    }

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
        var prompt = new JLabel("Allow MCP access from " + clientDescription + "?");
        prompt.putClientProperty("html.disable", true);
        var pane = new JOptionPane(new Object[] {prompt, allowForRun,
                        "You can turn this off from Tools > Reset AI Access.", HelpSurfaces.row("ai.approval")},
                JOptionPane.WARNING_MESSAGE, JOptionPane.YES_NO_OPTION, null, options, options[1]);
        Window active = foregroundWindow();
        var dialog = ResizableOptionPane.createDialog(pane, active == null ? mainWindow : active, "MCP Access Request");
        dialog.setModalityType(Dialog.ModalityType.APPLICATION_MODAL);
        dialog.setAutoRequestFocus(active != null);
        Runnable cleanup = () -> {};
        try {
            pane.selectInitialValue();
            if (active == null) {
                try {
                    cleanup = notifyBackground.apply(dialog);
                } catch (RuntimeException failure) {
                    OperationDiagnostics.report(log, "MCP approval desktop alert", "DESKTOP_ALERT_UNAVAILABLE",
                            "Bring Audatty to the foreground to review the MCP access request.");
                }
            } else {
                SwingUtilities.invokeLater(() -> {
                    if (dialog.isShowing()) {
                        dialog.toFront();
                        dialog.requestFocus();
                    }
                });
            }
            dialog.setVisible(true);
        } finally {
            dialog.dispose();
            cleanup.run();
        }
        Decision decision = options[0].equals(pane.getValue())
                ? (allowForRun.isSelected() ? Decision.ALLOW_FOR_LISTENER_RUN : Decision.ALLOW_ONCE)
                : Decision.DENY;
        log.info("MCP access approval completed client={} decision={}", clientDescription, decision);
        return decision;
    }

    static Window foregroundWindow() {
        Window active = KeyboardFocusManager.getCurrentKeyboardFocusManager().getActiveWindow();
        return active != null && active.isShowing() ? active : null;
    }
}
