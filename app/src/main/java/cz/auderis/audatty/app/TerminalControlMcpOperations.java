package cz.auderis.audatty.app;

import com.google.inject.Inject;
import cz.auderis.audatty.mcp.api.McpArgument;
import cz.auderis.audatty.mcp.api.McpControlGrantResult;
import cz.auderis.audatty.mcp.api.McpOperations;
import cz.auderis.audatty.mcp.api.McpTerminalInputResult;
import cz.auderis.audatty.mcp.api.McpTool;
import lombok.extern.slf4j.Slf4j;

import java.util.List;
import java.util.Map;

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
    McpControlGrantResult requestControlGrant(Map<String, Object> arguments) {
        String sessionId = textArgument(arguments, "sessionId");
        String clientId = textArgument(arguments, "clientId");
        log.info("MCP control grant request tool invoked sessionId={} clientId={}", sessionId, clientId);
        return sessionRegistry.requestControl(sessionId, clientId);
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
    McpControlGrantResult releaseControlGrant(Map<String, Object> arguments) {
        String sessionId = textArgument(arguments, "sessionId");
        String clientId = textArgument(arguments, "clientId");
        log.info("MCP control grant release tool invoked sessionId={} clientId={}", sessionId, clientId);
        return sessionRegistry.releaseControl(sessionId, clientId);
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
    McpTerminalInputResult sendTerminalText(Map<String, Object> arguments) {
        String sessionId = textArgument(arguments, "sessionId");
        String clientId = textArgument(arguments, "clientId");
        String text = textArgument(arguments, "text");
        log.info("MCP terminal text tool invoked sessionId={} clientId={} characters={}", sessionId, clientId, text.length());
        return sessionRegistry.sendText(sessionId, clientId, text);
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
    McpTerminalInputResult runTerminalCommand(Map<String, Object> arguments) {
        String sessionId = textArgument(arguments, "sessionId");
        String clientId = textArgument(arguments, "clientId");
        String command = textArgument(arguments, "command");
        log.info("MCP terminal command tool invoked sessionId={} clientId={} characters={}",
                sessionId,
                clientId,
                command.length());
        return sessionRegistry.runCommand(sessionId, clientId, command);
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
    McpTerminalInputResult sendTerminalKeys(Map<String, Object> arguments) {
        String sessionId = textArgument(arguments, "sessionId");
        String clientId = textArgument(arguments, "clientId");
        List<String> keys = listArgument(arguments, "keys");
        log.info("MCP terminal keys tool invoked sessionId={} clientId={} keyCount={}", sessionId, clientId, keys.size());
        return sessionRegistry.sendKeys(sessionId, clientId, keys);
    }

    private String textArgument(Map<String, Object> arguments, String name) {
        Object value = arguments == null ? null : arguments.get(name);
        return value == null ? "" : String.valueOf(value);
    }

    private List<String> listArgument(Map<String, Object> arguments, String name) {
        Object value = arguments == null ? null : arguments.get(name);
        if (value instanceof List<?> list) {
            return list.stream().map(String::valueOf).toList();
        }
        if (value == null) {
            return List.of();
        }
        return List.of(String.valueOf(value));
    }
}
