package cz.auderis.audatty.app;

import cz.auderis.audatty.mcp.api.McpArgument;
import cz.auderis.audatty.mcp.api.McpCommandEvidence;
import cz.auderis.audatty.mcp.api.McpStagedCommand;
import com.google.inject.Inject;
import cz.auderis.audatty.mcp.api.McpRequestContext;
import cz.auderis.audatty.mcp.api.McpControlGrantResult;
import cz.auderis.audatty.mcp.api.McpCommandWaitResult;
import cz.auderis.audatty.mcp.api.McpOperations;
import cz.auderis.audatty.mcp.api.McpSessionOperationResult;
import cz.auderis.audatty.mcp.api.McpTerminalInputResult;
import cz.auderis.audatty.mcp.api.McpTool;
import lombok.extern.slf4j.Slf4j;

/**
 * Provides terminal control mcp operations behavior for desktop application code.
 */

@Slf4j
final class TerminalControlMcpOperations implements McpOperations {

    static final String CONTROL_GRANT_REQUEST_TOOL_NAME = "sessions.control_grant.request";
    static final String CONTROL_GRANT_RELEASE_TOOL_NAME = "sessions.control_grant.release";
    static final String TERMINAL_TEXT_SEND_TOOL_NAME = "terminal.text.send";
    static final String TERMINAL_KEYS_SEND_TOOL_NAME = "terminal.keys.send";
    static final String TERMINAL_PASTE_SEND_TOOL_NAME = "terminal.paste.send";
    static final String TERMINAL_COMMAND_RUN_TOOL_NAME = "terminal.command.run";
    static final String TERMINAL_COMMAND_WAIT_TOOL_NAME = "terminal.command.wait";
    static final String TERMINAL_COMMAND_CANCEL_TOOL_NAME = "terminal.command.cancel";

    private final AppMcpSessionRegistry sessionRegistry;
    private final AppMcpSessionLifecycleService lifecycleService;

    TerminalControlMcpOperations(AppMcpSessionRegistry sessionRegistry) {
        this(sessionRegistry, new AppMcpSessionLifecycleService(sessionRegistry));
    }

    @Inject
    TerminalControlMcpOperations(AppMcpSessionRegistry sessionRegistry, AppMcpSessionLifecycleService lifecycleService) {
        this.sessionRegistry = sessionRegistry;
        this.lifecycleService = lifecycleService;
    }

    record StageRequest(
            @McpArgument(description = "The target session ID.", required = true) String sessionId,
            @McpArgument(description = "The single-line proposal.", required = true) String command) {}

    record StageStatusRequest(
            @McpArgument(description = "The staged proposal ID.", required = true) String proposalId) {}

    @McpTool(name = "terminal.command.stage", description = "Stage a command for local review.",
            title = "Stage command", readOnlyHint = false, destructiveHint = false,
            idempotentHint = false, openWorldHint = false)
    McpStagedCommand.Result stageCommand(StageRequest request) {
        return sessionRegistry.stageCommand(new McpStagedCommand.Request(request.sessionId(), request.command(), null),
                McpRequestContext.identity());
    }

    @McpTool(name = "terminal.command.stage.status", description = "Read the disposition of a staged command.",
            title = "Read staged command status", readOnlyHint = true, destructiveHint = false,
            idempotentHint = true, openWorldHint = false)
    McpStagedCommand.Result stageStatus(StageStatusRequest request) {
        return sessionRegistry.stagedCommands().read(request.proposalId(), McpRequestContext.identity());
    }

    @McpTool(name = "terminal.command.output.read", description = "Read a command excerpt shared by the operator.",
            title = "Read command excerpt", readOnlyHint = true, destructiveHint = false,
            idempotentHint = true, openWorldHint = false)
    McpCommandEvidence.Result readCommandOutput(
            McpCommandEvidence.Ref request) {
        return sessionRegistry.readEvidence(request, McpRequestContext.identity());
    }

    @McpTool(name = "terminal.command.output.list", description = "List command excerpts shared with this client.",
            title = "List shared command excerpts", readOnlyHint = true, destructiveHint = false,
            idempotentHint = true, openWorldHint = false)
    java.util.List<McpCommandEvidence.Ref> listCommandOutput(McpSessionIdRequest request) {
        return sessionRegistry.evidence().list(request.sessionId(), McpRequestContext.identity());
    }

    @McpTool(
            name = "sessions.open",
            description = "Open an MCP-enabled saved profile through the normal application session path.",
            title = "Open session",
            readOnlyHint = false,
            destructiveHint = false,
            idempotentHint = false,
            openWorldHint = true)
    McpSessionOperationResult openSession(McpProfileIdRequest request) {
        log.info("MCP session open tool invoked profileId={} clientId={}", request.profileId(), McpRequestContext.identity());
        return lifecycleService.open(request.profileId(), McpRequestContext.identity());
    }

    @McpTool(
            name = "sessions.close",
            description = "Close one active session through the normal application path.",
            title = "Close session",
            readOnlyHint = false,
            destructiveHint = true,
            idempotentHint = true,
            openWorldHint = true)
    McpSessionOperationResult closeSession(McpSessionLifecycleRequest request) {
        log.info("MCP session close tool invoked sessionId={} clientId={}", request.sessionId(), McpRequestContext.identity());
        return lifecycleService.close(request.sessionId(), McpRequestContext.identity());
    }

    @McpTool(
            name = "sessions.reconnect",
            description = "Reconnect one active session through the normal application path.",
            title = "Reconnect session",
            readOnlyHint = false,
            destructiveHint = true,
            idempotentHint = false,
            openWorldHint = true)
    McpSessionOperationResult reconnectSession(McpSessionLifecycleRequest request) {
        log.info("MCP session reconnect tool invoked sessionId={} clientId={}", request.sessionId(), McpRequestContext.identity());
        return lifecycleService.reconnect(request.sessionId(), McpRequestContext.identity());
    }

    /**
     * Coordinates the select session helper behavior for the surrounding workflow.
     */
    @McpTool(
            name = "sessions.select",
            description = "Select one active session in the application.",
            title = "Select session",
            readOnlyHint = false,
            destructiveHint = false,
            idempotentHint = true,
            openWorldHint = false)
    McpSessionOperationResult selectSession(McpSessionLifecycleRequest request) {
        log.info("MCP session select tool invoked sessionId={} clientId={}", request.sessionId(), McpRequestContext.identity());
        return lifecycleService.select(request.sessionId(), McpRequestContext.identity());
    }

    /**
     * Coordinates the wait for session state helper behavior for the surrounding workflow.
     */
    @McpTool(
            name = "sessions.wait_for_state",
            description = "Wait for one active session to reach a connection state.",
            title = "Wait for session state",
            readOnlyHint = true,
            destructiveHint = false,
            idempotentHint = true,
            openWorldHint = false)
    McpSessionOperationResult waitForSessionState(McpSessionWaitRequest request) {
        log.info("MCP session wait tool invoked sessionId={} state={} timeoutMillis={}",
                request.sessionId(),
                request.state(),
                request.timeoutMillis());
        return sessionRegistry.waitForState(request.sessionId(), request.state(), timeoutMillis(request.timeoutMillis()));
    }

    private int timeoutMillis(Integer timeoutMillis) {
        if (timeoutMillis == null || timeoutMillis <= 0) {
            return 5_000;
        }
        return Math.min(timeoutMillis, 60_000);
    }

    @McpTool(
            name = CONTROL_GRANT_REQUEST_TOOL_NAME,
            description = "Request exclusive MCP terminal control for one active session.",
            title = "Request terminal control",
            readOnlyHint = false,
            destructiveHint = false,
            idempotentHint = true,
            openWorldHint = false)
    McpControlGrantResult requestControlGrant(McpControlGrantRequest request) {
        log.info("MCP control grant request tool invoked sessionId={} clientId={}", request.sessionId(), McpRequestContext.identity());
        return sessionRegistry.requestControl(request.sessionId(), McpRequestContext.identity());
    }

    @McpTool(
            name = CONTROL_GRANT_RELEASE_TOOL_NAME,
            description = "Release exclusive MCP terminal control for one active session.",
            title = "Release terminal control",
            readOnlyHint = false,
            destructiveHint = false,
            idempotentHint = true,
            openWorldHint = false)
    McpControlGrantResult releaseControlGrant(McpControlGrantRequest request) {
        log.info("MCP control grant release tool invoked sessionId={} clientId={}", request.sessionId(), McpRequestContext.identity());
        return sessionRegistry.releaseControl(request.sessionId(), McpRequestContext.identity());
    }

    /**
     * Coordinates the send terminal text helper behavior for the surrounding workflow.
     */
    @McpTool(
            name = TERMINAL_TEXT_SEND_TOOL_NAME,
            description = "Send text to a controlled terminal session.",
            title = "Send terminal text",
            readOnlyHint = false,
            destructiveHint = true,
            idempotentHint = false,
            openWorldHint = true)
    McpTerminalInputResult sendTerminalText(McpTerminalTextRequest request) {
        log.info("MCP terminal text tool invoked sessionId={} clientId={} characters={}",
                request.sessionId(),
                McpRequestContext.identity(),
                request.text() == null ? 0 : request.text()
                                                    .length());
        return sessionRegistry.sendText(request.sessionId(), McpRequestContext.identity(), request.text());
    }

    /**
     * Coordinates the run terminal command helper behavior for the surrounding workflow.
     */
    @McpTool(
            name = TERMINAL_COMMAND_RUN_TOOL_NAME,
            description = "Submit a command to a controlled interactive terminal session.",
            title = "Run terminal command",
            readOnlyHint = false,
            destructiveHint = true,
            idempotentHint = false,
            openWorldHint = true)
    McpTerminalInputResult runTerminalCommand(McpTerminalCommandRequest request) {
        log.info("MCP terminal command tool invoked sessionId={} clientId={} characters={}",
                request.sessionId(),
                McpRequestContext.identity(),
                request.command() == null ? 0 : request.command()
                                                       .length());
        return sessionRegistry.runCommand(request.sessionId(), McpRequestContext.identity(), request.command());
    }

    /**
     * Coordinates the send terminal paste helper behavior for the surrounding workflow.
     */
    @McpTool(
            name = TERMINAL_PASTE_SEND_TOOL_NAME,
            description = "Send text through the terminal paste path for a controlled session.",
            title = "Send terminal paste",
            readOnlyHint = false,
            destructiveHint = true,
            idempotentHint = false,
            openWorldHint = true)
    McpTerminalInputResult sendTerminalPaste(McpTerminalPasteRequest request) {
        log.info("MCP terminal paste tool invoked sessionId={} clientId={} characters={}",
                request.sessionId(),
                McpRequestContext.identity(),
                request.text()
                       .length());
        return sessionRegistry.sendPaste(request.sessionId(), McpRequestContext.identity(), request.text());
    }

    /**
     * Coordinates the wait for terminal command helper behavior for the surrounding workflow.
     */
    @McpTool(
            name = TERMINAL_COMMAND_WAIT_TOOL_NAME,
            description = "Wait for best-effort interactive command completion in one session.",
            title = "Wait for command",
            readOnlyHint = true,
            destructiveHint = false,
            idempotentHint = true,
            openWorldHint = false)
    McpCommandWaitResult waitForTerminalCommand(McpCommandWaitRequest request) {
        log.info("MCP terminal command wait tool invoked sessionId={} timeoutMillis={}",
                request.sessionId(),
                request.timeoutMillis());
        return sessionRegistry.waitForCommand(request.sessionId(), request.operationId(), timeoutMillis(request.timeoutMillis()));
    }

    @McpTool(
            name = TERMINAL_COMMAND_CANCEL_TOOL_NAME,
            description = "Cancel a command wait operation. Interactive remote process cancellation remains explicit terminal input.",
            title = "Cancel command wait",
            readOnlyHint = false,
            destructiveHint = false,
            idempotentHint = true,
            openWorldHint = false)
    McpSessionOperationResult cancelTerminalCommand(McpSessionLifecycleRequest request) {
        log.info("MCP terminal command cancel tool invoked sessionId={} clientId={}", request.sessionId(), McpRequestContext.identity());
        boolean visible = sessionRegistry.canSeeSession(request.sessionId());
        return new McpSessionOperationResult(visible, visible ? "NO_ACTIVE_WAIT" : "SESSION_NOT_FOUND", "", request.sessionId(), "", "");
    }

    /**
     * Coordinates the send terminal keys helper behavior for the surrounding workflow.
     */
    @McpTool(
            name = TERMINAL_KEYS_SEND_TOOL_NAME,
            description = "Send normalized key names to a controlled terminal session.",
            title = "Send terminal keys",
            readOnlyHint = false,
            destructiveHint = true,
            idempotentHint = false,
            openWorldHint = true)
    McpTerminalInputResult sendTerminalKeys(McpTerminalKeysRequest request) {
        log.info("MCP terminal keys tool invoked sessionId={} clientId={} keyCount={}",
                request.sessionId(),
                McpRequestContext.identity(),
                request.keys()
                       .size());
        return sessionRegistry.sendKeys(request.sessionId(), McpRequestContext.identity(), request.keys());
    }
}
