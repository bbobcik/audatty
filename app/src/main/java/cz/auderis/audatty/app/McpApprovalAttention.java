package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.WorkspaceIcon;
import lombok.extern.slf4j.Slf4j;

import javax.swing.JDialog;
import javax.swing.SwingUtilities;
import java.awt.AWTException;
import java.awt.Frame;
import java.awt.SystemTray;
import java.awt.Taskbar;
import java.awt.TrayIcon;
import java.awt.image.BufferedImage;

/** Requests desktop attention while the approval remains available in Audatty. */
@Slf4j
final class McpApprovalAttention {
    private McpApprovalAttention() {}

    static Runnable notify(JDialog dialog) {
        SwingUtilities.invokeLater(() -> requestTaskbarAttention(dialog));
        if (!SystemTray.isSupported()) {
            reportUnavailable();
            return () -> {};
        }
        try {
            var tray = SystemTray.getSystemTray();
            var icon = new TrayIcon(iconImage(), "Audatty MCP access request");
            icon.setImageAutoSize(true);
            icon.addActionListener(_ -> SwingUtilities.invokeLater(() -> {
                if (dialog.isShowing()) {
                    if (dialog.getOwner() instanceof Frame owner) {
                        owner.setExtendedState(owner.getExtendedState() & ~Frame.ICONIFIED);
                    }
                    dialog.setAutoRequestFocus(true);
                    dialog.toFront();
                    dialog.requestFocus();
                }
            }));
            tray.add(icon);
            try {
                icon.displayMessage("Audatty MCP access request", "Open Audatty to review the request.",
                        TrayIcon.MessageType.INFO);
            } catch (RuntimeException failure) {
                tray.remove(icon);
                throw failure;
            }
            return () -> tray.remove(icon);
        } catch (AWTException | RuntimeException failure) {
            reportUnavailable();
            return () -> {};
        }
    }

    private static void requestTaskbarAttention(JDialog dialog) {
        if (!dialog.isShowing() || !Taskbar.isTaskbarSupported()) return;
        try {
            var taskbar = Taskbar.getTaskbar();
            if (taskbar.isSupported(Taskbar.Feature.USER_ATTENTION_WINDOW)) {
                taskbar.requestWindowUserAttention(dialog.getOwner() == null ? dialog : dialog.getOwner());
            }
        } catch (RuntimeException failure) {
            OperationDiagnostics.report(log, "MCP approval taskbar alert", "TASKBAR_ALERT_UNAVAILABLE",
                    "Bring Audatty to the foreground to review the MCP access request.");
        }
    }

    private static BufferedImage iconImage() {
        var icon = WorkspaceIcon.KEY;
        var image = new BufferedImage(icon.getIconWidth(), icon.getIconHeight(), BufferedImage.TYPE_INT_ARGB);
        var graphics = image.createGraphics();
        try {
            icon.paintIcon(null, graphics, 0, 0);
        } finally {
            graphics.dispose();
        }
        return image;
    }

    private static void reportUnavailable() {
        OperationDiagnostics.report(log, "MCP approval desktop notification", "DESKTOP_NOTIFICATION_UNAVAILABLE",
                "Bring Audatty to the foreground to review the MCP access request.");
    }
}
