package cz.auderis.audatty.app;

import cz.auderis.audatty.mcp.api.McpApprovalHandler.Decision;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import javax.swing.JCheckBox;
import javax.swing.JDialog;
import java.awt.Window;
import java.awt.event.WindowEvent;
import java.util.Arrays;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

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
            var result = executor.submit(() -> new SwingMcpApprovalHandler().approve("approved-1 at 127.0.0.1"));
            try {
                await(() -> showingDialog() != null);
                edt(() -> {
                    var dialog = showingDialog();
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

    private static JDialog showingDialog() {
        return Arrays.stream(Window.getWindows()).filter(JDialog.class::isInstance).map(JDialog.class::cast)
                .filter(dialog -> dialog.isShowing() && "MCP Access Request".equals(dialog.getTitle()))
                .findFirst().orElse(null);
    }
}
