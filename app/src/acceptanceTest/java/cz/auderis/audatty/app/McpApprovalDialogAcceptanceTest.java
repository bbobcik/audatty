package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.mcp.SwingMcpApprovalHandler;
import cz.auderis.audatty.app.gui.mcp.McpApprovalFixture;

import cz.auderis.audatty.mcp.api.McpApprovalHandler.Decision;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import javax.swing.JCheckBox;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JWindow;
import java.awt.Component;
import java.awt.Robot;
import java.awt.Window;
import java.awt.event.WindowEvent;
import java.util.Arrays;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static cz.auderis.audatty.app.GuiWorkspaceFixture.await;
import static cz.auderis.audatty.app.GuiWorkspaceFixture.buttons;
import static cz.auderis.audatty.app.GuiWorkspaceFixture.children;
import static cz.auderis.audatty.app.GuiWorkspaceFixture.edt;
import static org.assertj.core.api.Assertions.assertThat;

class McpApprovalDialogAcceptanceTest {
    @Test
    @Timeout(15)
    void backgroundAlertIsVisibleAndOpensThePendingPrompt() throws Exception {
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            await(() -> McpApprovalFixture.foregroundWindow() == null);
            var result = executor.submit(() -> new SwingMcpApprovalHandler().approve("desktop fixture"));
            try {
                await(() -> showingDialog() != null && alert() != null);
                var banner = edt(McpApprovalDialogAcceptanceTest::alert);
                edt(() -> {
                    assertThat(banner.isAlwaysOnTop()).isTrue();
                    assertThat(banner.getFocusableWindowState()).isFalse();
                    assertThat(banner.getModalExclusionType()).isEqualTo(java.awt.Dialog.ModalExclusionType.APPLICATION_EXCLUDE);
                });
                // Capture the actual desktop region occupied by the alert before opening the prompt.
                var bounds = edt(() -> banner.getBounds());
                var robot = new Robot();
                var image = robot.createScreenCapture(bounds);
                var report = java.nio.file.Path.of("build", "reports", "mcp-approval");
                java.nio.file.Files.createDirectories(report);
                javax.imageio.ImageIO.write(image, "png", report.resolve("background-alert.png").toFile());
                clickOnScreen(robot, edt(() -> buttons(banner)
                        .filter(candidate -> "Review request".equals(candidate.getText())).findFirst().orElseThrow()));
                await(() -> showingDialog().isActive() && !banner.isShowing());
                edt(() -> buttons(showingDialog()).filter(button -> "Deny".equals(button.getText()))
                        .findFirst().orElseThrow().doClick(0));
                assertThat(result.get(5, TimeUnit.SECONDS)).isEqualTo(Decision.DENY);
            } finally {
                edt(() -> {
                    if (showingDialog() != null) showingDialog().dispose();
                    if (alert() != null) alert().dispose();
                });
            }
        }
    }

    private static JWindow alert() {
        return Arrays.stream(Window.getWindows()).filter(JWindow.class::isInstance).map(JWindow.class::cast)
                .filter(window -> window.isShowing() && "Audatty MCP access request".equals(window.getName()))
                .findFirst().orElse(null);
    }

    @ParameterizedTest
    @CsvSource({
            "false, Allow, ALLOW_ONCE",
            "true, Allow, ALLOW_FOR_LISTENER_RUN",
            "true, Deny, DENY",
            "true, Close, DENY"
    })
    void approvesForTheRunOnlyWhenTheOperatorChecksTheBoxAndAllows(boolean check, String action, Decision expected) throws Exception {
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var result = executor.submit(() -> McpApprovalFixture.handler(_ -> () -> {}).approve("approved-1 at 127.0.0.1"));
            try {
                await(() -> showingDialog() != null);
                edt(() -> {
                    var dialog = showingDialog();
                    assertThat(dialog.getModalityType()).isEqualTo(java.awt.Dialog.ModalityType.APPLICATION_MODAL);
                    var checkbox = children(dialog).filter(JCheckBox.class::isInstance).map(JCheckBox.class::cast)
                            .findFirst().orElseThrow();
                    assertThat(checkbox.isSelected()).isFalse();
                    assertThat(dialog.getRootPane().getDefaultButton().getText()).isEqualTo("Deny");
                    if (check) checkbox.doClick(0);
                    if (action.equals("Close")) {
                        dialog.dispatchEvent(new WindowEvent(dialog, WindowEvent.WINDOW_CLOSING));
                    } else {
                        buttons(dialog).filter(button -> action.equals(button.getText())).findFirst().orElseThrow().doClick(0);
                    }
                });
                assertThat(result.get(5, TimeUnit.SECONDS)).isEqualTo(expected);
            } finally {
                edt(() -> {
                    var dialog = showingDialog();
                    if (dialog != null) dialog.dispose();
                });
            }
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void ownsThePromptAndAlertsOnlyInTheBackground(boolean foreground) throws Exception {
        var notifications = new AtomicInteger();
        var cleanups = new AtomicInteger();
        var handler = McpApprovalFixture.handler(_ -> {
            notifications.incrementAndGet();
            return cleanups::incrementAndGet;
        });
        var frame = edt(() -> {
            var window = new JFrame("Audatty fixture");
            window.setSize(400, 300);
            if (foreground) {
                window.setLocationRelativeTo(null);
                window.setVisible(true);
            }
            handler.setMainWindow(window);
            return window;
        });
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            if (foreground) clickOnScreen(new Robot(), frame);
            await(() -> McpApprovalFixture.foregroundWindow() == (foreground ? frame : null));
            var pending = executor.submit(() -> handler.approve("fixture"));
            try {
                await(() -> showingDialog() != null);
                edt(() -> {
                    var dialog = showingDialog();
                    assertThat(dialog.getOwner()).isSameAs(frame);
                    assertThat(dialog.getModalityType()).isEqualTo(java.awt.Dialog.ModalityType.APPLICATION_MODAL);
                    assertThat(notifications.get()).isEqualTo(foreground ? 0 : 1);
                    buttons(dialog).filter(button -> "Deny".equals(button.getText())).findFirst().orElseThrow().doClick(0);
                });
                assertThat(pending.get(5, TimeUnit.SECONDS)).isEqualTo(Decision.DENY);
                assertThat(cleanups.get()).isEqualTo(notifications.get());
            } finally {
                edt(() -> { if (showingDialog() != null) showingDialog().dispose(); });
            }
        } finally {
            edt(frame::dispose);
        }
    }

    private static void clickOnScreen(Robot robot, Component component) {
        var point = edt(() -> {
            var position = component.getLocationOnScreen();
            position.translate(component.getWidth() / 2, component.getHeight() / 2);
            return position;
        });
        robot.mouseMove(point.x, point.y);
        robot.mousePress(java.awt.event.InputEvent.BUTTON1_DOWN_MASK);
        robot.mouseRelease(java.awt.event.InputEvent.BUTTON1_DOWN_MASK);
    }

    private static JDialog showingDialog() {
        return Arrays.stream(Window.getWindows()).filter(JDialog.class::isInstance).map(JDialog.class::cast)
                .filter(dialog -> dialog.isShowing() && "MCP Access Request".equals(dialog.getTitle()))
                .findFirst().orElse(null);
    }
}
