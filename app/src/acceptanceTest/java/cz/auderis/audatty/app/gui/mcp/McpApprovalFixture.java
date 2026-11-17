package cz.auderis.audatty.app.gui.mcp;

import javax.swing.JDialog;
import java.awt.Window;
import java.util.function.Function;

/** Test-only access to the approval handler's desktop attention seam. */
public final class McpApprovalFixture {
    public static Window foregroundWindow() { return SwingMcpApprovalHandler.foregroundWindow(); }
    public static SwingMcpApprovalHandler handler(Function<JDialog, Runnable> attention) {
        return new SwingMcpApprovalHandler(attention);
    }
    private McpApprovalFixture() {}
}
