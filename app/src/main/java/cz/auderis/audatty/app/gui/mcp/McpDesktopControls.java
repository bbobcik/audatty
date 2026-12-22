package cz.auderis.audatty.app.gui.mcp;

import cz.auderis.audatty.app.gui.HelpSurfaces;
import cz.auderis.audatty.app.diagnostics.OperationDiagnostics;
import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import cz.auderis.audatty.app.gui.dialog.SensitiveTextDialog;
import cz.auderis.audatty.app.gui.mcp.PermanentMcpTokenDialog;
import cz.auderis.audatty.mcp.api.McpRuntime;
import cz.auderis.audatty.mcp.api.McpRuntimeStatus;
import cz.auderis.audatty.settings.McpSettings;
import org.slf4j.Logger;

import javax.swing.JFrame;
import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import java.util.Arrays;
import java.util.concurrent.CompletableFuture;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Owns the desktop MCP status and token operations, including the shutdown join. */
public final class McpDesktopControls {
    private final McpRuntime mcpRuntime;
    private final Supplier<McpSettings> settings;
    private final BooleanSupplier acceptsSessions;
    private final Consumer<McpRuntimeStatus> updateStatus;
    private final Logger log;
    private CompletableFuture<Void> tokenStart = CompletableFuture.completedFuture(null);

    public McpDesktopControls(McpRuntime mcpRuntime, Supplier<McpSettings> settings, BooleanSupplier acceptsSessions,
                       Consumer<McpRuntimeStatus> updateStatus, Logger log) {
        this.mcpRuntime = mcpRuntime;
        this.settings = settings;
        this.acceptsSessions = acceptsSessions;
        this.updateStatus = updateStatus;
        this.log = log;
    }

    public CompletableFuture<Void> pendingTokenOperation() {
        return tokenStart;
    }

    /**
     * Shows the show mcp status UI or diagnostic view.
     */
    public void showMcpStatus(JFrame frame) {
        McpRuntimeStatus status = mcpRuntime.status();
        log.info("MCP status requested state={} bindAddress={} port={}", status.state(), status.bindAddress(), status.port());
        String endpoint = status.bindAddress()
                                .isBlank() ? "not available" : "http://" + status.bindAddress() + ":" + status.port() + "/mcp";
        String details = /* language=text */ """
                        State: %s
                        Endpoint: %s%s""".formatted(status.state(), endpoint, status.message().isBlank() ? "" : "\nMessage: " + status.message());

        if (acceptsSessions.getAsBoolean() && tokenStart.isDone() && settings.get().enabled()
                && settings.get().authorizationMode() == cz.auderis.audatty.settings.McpAuthorizationMode.TOKEN) {
            var credential = mcpRuntime.permanentTokenState();
            Object[] choices = credential == McpRuntime.PermanentTokenState.ABSENT
                    ? status.state() == cz.auderis.audatty.mcp.api.McpRuntimeState.RUNNING
                        ? new Object[]{"Generate Permanent Token", "Close"}
                        : new Object[]{"Generate Permanent Token", "Enter Temporary Token", "Close"}
                    : new Object[]{"Rotate Token", "Revoke Token", "Close"};
            int choice = ResizableOptionPane.showOptionDialog(frame, HelpSurfaces.withHelp(details + "\nPermanent token: " + credential, "ai.status"),
                    "AI Access Status", JOptionPane.DEFAULT_OPTION, JOptionPane.INFORMATION_MESSAGE,
                    null, choices, choices[choices.length - 1]);
            if (choice == 0) {
                if (credential == McpRuntime.PermanentTokenState.ABSENT
                        || confirmMcpTokenChange(frame, "Rotate Token", "Replace the permanent token and disconnect existing AI clients?")) {
                    changePermanentMcpToken(frame, true);
                }
            } else if (choice == 1 && credential == McpRuntime.PermanentTokenState.ABSENT && choices.length == 3) {
                SensitiveTextDialog.promptSensitiveText(frame, "Start Temporary MCP Token",
                        "Enter the token for this run. The client must use the same token.", "Token")
                        .ifPresent(token -> startMcpWithToken(frame, token));
            } else if (choice == 1 && credential != McpRuntime.PermanentTokenState.ABSENT
                    && confirmMcpTokenChange(frame, "Revoke Token", "Revoke the permanent token and disconnect existing AI clients?")) {
                changePermanentMcpToken(frame, false);
            }
        } else {
            ResizableOptionPane.showMessageDialog(frame, details, "AI Access Status", JOptionPane.INFORMATION_MESSAGE);
        }
        updateStatus.accept(mcpRuntime.status());
    }

    private static boolean confirmMcpTokenChange(JFrame frame, String action, String message) {
        Object[] choices = {action, "Cancel"};
        return ResizableOptionPane.showOptionDialog(frame, HelpSurfaces.withHelp(message, "ai.status"), "AI Access Status", JOptionPane.DEFAULT_OPTION,
                JOptionPane.WARNING_MESSAGE, null, choices, choices[1]) == 0;
    }

    private void changePermanentMcpToken(JFrame frame, boolean generate) {
        if (!acceptsSessions.getAsBoolean() || !tokenStart.isDone()) return;
        CompletableFuture<Void> completed = new CompletableFuture<>();
        tokenStart = completed;
        Thread.ofVirtual().name("audatty-mcp-token-change").start(() -> {
            char[] result = null;
            String failure = null;
            try {
                if (generate) result = mcpRuntime.generatePermanentToken();
                else mcpRuntime.revokePermanentToken();
            } catch (java.io.IOException | RuntimeException exception) {
                failure = OperationDiagnostics.report(log, "Update permanent MCP token", "MCP_TOKEN_UPDATE_FAILED",
                        "The permanent token could not be updated. Check the profile permissions and try again.");
            } finally {
                var token = result;
                var message = failure;
                SwingUtilities.invokeLater(() -> {
                    try {
                        if (!acceptsSessions.getAsBoolean()) return;
                        var status = mcpRuntime.status();
                        updateStatus.accept(status);
                        if (token != null) {
                            PermanentMcpTokenDialog.show(frame, token, settings.get().accessTokenHttpHeader(),
                                    status.message());
                        } else if (message != null) {
                            ResizableOptionPane.showMessageDialog(frame, message, "AI Access Status", JOptionPane.WARNING_MESSAGE);
                        }
                    } finally {
                        if (token != null) Arrays.fill(token, '\0');
                    }
                });
                completed.complete(null);
            }
        });
    }

    private void startMcpWithToken(JFrame frame, char[] token) {
        if (!acceptsSessions.getAsBoolean()) {
            Arrays.fill(token, '\0');
            return;
        }
        CompletableFuture<Void> started = new CompletableFuture<>();
        tokenStart = started;
        Thread.ofVirtual().name("audatty-mcp-token-start").start(() -> {
            try {
                mcpRuntime.startWithToken(token);
                started.complete(null);
            } catch (RuntimeException exception) {
                started.completeExceptionally(exception);
            } finally {
                Arrays.fill(token, '\0');
                SwingUtilities.invokeLater(() -> {
                    if (acceptsSessions.getAsBoolean()) {
                        var status = mcpRuntime.status();
                        updateStatus.accept(status);
                        if (status.state() != cz.auderis.audatty.mcp.api.McpRuntimeState.RUNNING) {
                            ResizableOptionPane.showMessageDialog(frame, status.message(), "AI Access Status", JOptionPane.WARNING_MESSAGE);
                        }
                    }
                });
            }
        });
    }

}
