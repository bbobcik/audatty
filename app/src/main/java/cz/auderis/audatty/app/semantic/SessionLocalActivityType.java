package cz.auderis.audatty.app.semantic;

/**
 * Enumerates session local activity type values used by semantic session behavior.
 */

public enum SessionLocalActivityType {
    PASTE,
    PORT_FORWARDING,
    SFTP_TRANSFER,
    INPUT_SEQUENCE_REPLAY,
    MCP_TERMINAL_INPUT,
    SENSITIVE_INPUT,
    POLICY_DECISION
}
