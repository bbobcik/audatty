package cz.auderis.audatty.app.gui.mcp;

import cz.auderis.audatty.app.diagnostics.OperationDiagnostics;

import com.sun.jna.Platform;
import lombok.extern.slf4j.Slf4j;
import net.miginfocom.swing.MigLayout;

import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JWindow;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.border.LineBorder;
import java.awt.Dialog;
import java.awt.Font;
import java.awt.Frame;
import java.awt.MouseInfo;
import java.awt.Taskbar;
import java.awt.Toolkit;
import java.awt.Window;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;

/** Keeps an actionable desktop alert visible until the approval prompt is reached or closed. */
@Slf4j
final class McpApprovalAttention {
    private McpApprovalAttention() {}

    static Runnable notify(JDialog dialog) {
        var banner = new JWindow();
        banner.setName("Audatty MCP access request");
        banner.setAlwaysOnTop(true);
        banner.setFocusableWindowState(false);
        banner.setAutoRequestFocus(false);
        banner.setModalExclusionType(Dialog.ModalExclusionType.APPLICATION_EXCLUDE);
        banner.getAccessibleContext().setAccessibleName("Audatty MCP access request");

        var content = new JPanel(new MigLayout("insets 14, fillx, wrap 1", "[grow,fill]", ""));
        content.setBorder(new LineBorder(UIManager.getColor("Component.borderColor") == null
                ? java.awt.Color.GRAY : UIManager.getColor("Component.borderColor")));
        var title = new JLabel("Audatty needs your approval");
        title.setFont(title.getFont().deriveFont(Font.BOLD));
        content.add(title);
        content.add(new JLabel("An MCP client is waiting for access."));
        var review = new JButton("Review request");
        review.addActionListener(_ -> {
            if (dialog.isShowing()) reveal(dialog);
        });
        content.add(review, "right, gaptop 6");
        banner.setContentPane(content);
        position(banner, dialog);

        var activation = new WindowAdapter() {
            @Override public void windowActivated(WindowEvent event) { banner.dispose(); }
        };
        dialog.addWindowListener(activation);
        banner.setVisible(true);
        log.info("MCP approval desktop alert shown");
        Window attentionTarget = dialog.getOwner() == null ? dialog : dialog.getOwner();
        SwingUtilities.invokeLater(() -> {
            if (dialog.isShowing() && !dialog.isActive()) requestTaskbarAttention(attentionTarget);
        });
        return () -> {
            dialog.removeWindowListener(activation);
            banner.dispose();
            if (Platform.isWindows() && attentionTarget.isDisplayable()) stopWindowsAttention(attentionTarget);
        };
    }

    private static void position(JWindow banner, JDialog dialog) {
        banner.pack();
        var pointer = MouseInfo.getPointerInfo();
        var monitor = pointer == null ? dialog.getGraphicsConfiguration() : pointer.getDevice().getDefaultConfiguration();
        var bounds = monitor.getBounds();
        var insets = Toolkit.getDefaultToolkit().getScreenInsets(monitor);
        int margin = 16;
        banner.setLocation(bounds.x + bounds.width - insets.right - banner.getWidth() - margin,
                bounds.y + bounds.height - insets.bottom - banner.getHeight() - margin);
    }

    private static void reveal(JDialog dialog) {
        if (dialog.getOwner() instanceof Frame owner) {
            owner.setExtendedState(owner.getExtendedState() & ~Frame.ICONIFIED);
        }
        dialog.setAutoRequestFocus(true);
        dialog.toFront();
        dialog.requestFocus();
    }

    private static void requestTaskbarAttention(Window window) {
        if (!window.isDisplayable()) return;
        try {
            if (Platform.isWindows()) {
                WindowsTaskbarAttention.start(window);
            } else if (Taskbar.isTaskbarSupported()) {
                var taskbar = Taskbar.getTaskbar();
                if (taskbar.isSupported(Taskbar.Feature.USER_ATTENTION_WINDOW)) taskbar.requestWindowUserAttention(window);
            }
        } catch (RuntimeException | LinkageError failure) {
            OperationDiagnostics.report(log, "MCP approval taskbar alert", "TASKBAR_ALERT_UNAVAILABLE",
                    "Open Audatty or select Review request on the desktop alert.");
        }
    }

    private static void stopWindowsAttention(Window window) {
        try {
            WindowsTaskbarAttention.stop(window);
        } catch (RuntimeException | LinkageError failure) {
            log.debug("Could not clear MCP approval taskbar attention type={}", failure.getClass().getSimpleName());
        }
    }
}
