package cz.auderis.audatty.app;

import com.google.inject.Inject;
import cz.auderis.audatty.mcp.api.McpArgument;
import cz.auderis.audatty.mcp.api.McpControlGrantResult;
import cz.auderis.audatty.mcp.api.McpOperations;
import cz.auderis.audatty.mcp.api.McpTerminalInputResult;
import cz.auderis.audatty.mcp.api.McpTool;
import lombok.extern.slf4j.Slf4j;

@Slf4j
final class TerminalControlMcpOperations implements McpOperations {

    static final String CONTROL_GRANT_REQUEST_TOOL_NAME = "sessions.control_grant.request";
    static final String CONTROL_GRANT_RELEASE_TOOL_NAME = "sessions.control_grant.release";
    static final String TERMINAL_TEXT_SEND_TOOL_NAME = "terminal.text.send";
    static final String TERMINAL_KEYS_SEND_TOOL_NAME = "terminal.keys.send";
    static final String TERMINAL_COMMAND_RUN_TOOL_NAME = "terminal.command.run";

    private final AppMcpSessionRegistry sessionRegistry;

    @Inject
    TerminalControlMcpOperations(AppMcpSessionRegistry sessionRegistry) {
        this.sessionRegistry = sessionRegistry;
    }

    @McpTool(
            name = CONTROL_GRANT_REQUEST_TOOL_NAME,
            description = "Request exclusive MCP terminal control for one active session.",
            title = "Request terminal control",
            readOnlyHint = false,
            destructiveHint = false,
            idempotentHint = true,
            openWorldHint = false,
            arguments = {
                    @McpArgument(name = "sessionId", description = "Active session identifier."),
                    @McpArgument(name = "clientId", description = "Stable MCP client label.", required = false)
            })
    McpControlGrantResult requestControlGrant(McpControlGrantRequest request) {
        log.info("MCP control grant request tool invoked sessionId={} clientId={}", request.sessionId(), request.clientId());
        return sessionRegistry.requestControl(request.sessionId(), request.clientId());
    }

    @McpTool(
            name = CONTROL_GRANT_RELEASE_TOOL_NAME,
            description = "Release exclusive MCP terminal control for one active session.",
            title = "Release terminal control",
            readOnlyHint = false,
            destructiveHint = false,
            idempotentHint = true,
            openWorldHint = false,
            arguments = {
                    @McpArgument(name = "sessionId", description = "Active session identifier."),
                    @McpArgument(name = "clientId", description = "Stable MCP client label.", required = false)
            })
    McpControlGrantResult releaseControlGrant(McpControlGrantRequest request) {
        log.info("MCP control grant release tool invoked sessionId={} clientId={}", request.sessionId(), request.clientId());
        return sessionRegistry.releaseControl(request.sessionId(), request.clientId());
    }

    @McpTool(
            name = TERMINAL_TEXT_SEND_TOOL_NAME,
            description = "Send text to a controlled terminal session.",
            title = "Send terminal text",
            readOnlyHint = false,
            destructiveHint = true,
            idempotentHint = false,
            openWorldHint = true,
            arguments = {
                    @McpArgument(name = "sessionId", description = "Active session identifier."),
                    @McpArgument(name = "clientId", description = "Stable MCP client label.", required = false),
                    @McpArgument(name = "text", description = "Text to send to the terminal session.")
            })
    McpTerminalInputResult sendTerminalText(McpTerminalTextRequest request) {
        log.info("MCP terminal text tool invoked sessionId={} clientId={} characters={}",
                request.sessionId(),
                request.clientId(),
                request.text().length());
        return sessionRegistry.sendText(request.sessionId(), request.clientId(), request.text());
    }

    @McpTool(
            name = TERMINAL_COMMAND_RUN_TOOL_NAME,
            description = "Submit a command to a controlled interactive terminal session.",
            title = "Run terminal command",
            readOnlyHint = false,
            destructiveHint = true,
            idempotentHint = false,
            openWorldHint = true,
            arguments = {
                    @McpArgument(name = "sessionId", description = "Active session identifier."),
                    @McpArgument(name = "clientId", description = "Stable MCP client label.", required = false),
                    @McpArgument(name = "command", description = "Command text to submit. A trailing line break is added when missing.")
            })
    McpTerminalInputResult runTerminalCommand(McpTerminalCommandRequest request) {
        log.info("MCP terminal command tool invoked sessionId={} clientId={} characters={}",
                request.sessionId(),
                request.clientId(),
                request.command().length());
        return sessionRegistry.runCommand(request.sessionId(), request.clientId(), request.command());
    }

    @McpTool(
            name = TERMINAL_KEYS_SEND_TOOL_NAME,
            description = "Send normalized key names to a controlled terminal session.",
            title = "Send terminal keys",
            readOnlyHint = false,
            destructiveHint = true,
            idempotentHint = false,
            openWorldHint = true,
            arguments = {
                    @McpArgument(name = "sessionId", description = "Active session identifier."),
                    @McpArgument(name = "clientId", description = "Stable MCP client label.", required = false),
                    @McpArgument(name = "keys", type = "array", description = "Normalized key names such as ENTER, Ctrl+B, or LEFT.")
            })
    McpTerminalInputResult sendTerminalKeys(McpTerminalKeysRequest request) {
        log.info("MCP terminal keys tool invoked sessionId={} clientId={} keyCount={}",
                request.sessionId(),
                request.clientId(),
                request.keys().size());
        return sessionRegistry.sendKeys(request.sessionId(), request.clientId(), request.keys());
    }
}
