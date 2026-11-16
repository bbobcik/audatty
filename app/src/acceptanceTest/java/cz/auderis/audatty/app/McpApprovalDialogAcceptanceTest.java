package cz.auderis.audatty.app;

import cz.auderis.audatty.mcp.api.McpApprovalHandler.Decision;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import javax.swing.JCheckBox;
import javax.swing.JDialog;
import javax.swing.JFrame;
import java.awt.KeyboardFocusManager;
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
    @ParameterizedTest
    @CsvSource({
            "false, Allow, ALLOW_ONCE",
            "true, Allow, ALLOW_FOR_LISTENER_RUN",
            "true, Deny, DENY",
            "true, Close, DENY"
    })
    void approvesForTheRunOnlyWhenTheOperatorChecksTheBoxAndAllows(boolean check, String action, Decision expected) throws Exception {
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var result = executor.submit(() -> new SwingMcpApprovalHandler(_ -> () -> {}).approve("approved-1 at 127.0.0.1"));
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
        var handler = new SwingMcpApprovalHandler(_ -> {
            notifications.incrementAndGet();
            return cleanups::incrementAndGet;
        });
        var frame = edt(() -> {
            var window = new JFrame("Audatty fixture");
            window.setSize(400, 300);
            if (foreground) window.setVisible(true);
            handler.setMainWindow(window);
            return window;
        });
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            await(() -> KeyboardFocusManager.getCurrentKeyboardFocusManager().getActiveWindow()
                    == (foreground ? frame : null));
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

    private static JDialog showingDialog() {
        return Arrays.stream(Window.getWindows()).filter(JDialog.class::isInstance).map(JDialog.class::cast)
                .filter(dialog -> dialog.isShowing() && "MCP Access Request".equals(dialog.getTitle()))
                .findFirst().orElse(null);
    }
}
