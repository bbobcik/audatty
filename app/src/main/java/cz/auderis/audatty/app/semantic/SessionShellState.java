package cz.auderis.audatty.app.semantic;

/**
 * Enumerates session shell state values used by semantic session behavior.
 */

public enum SessionShellState {

    UNKNOWN,
    PROMPT_RENDERING,
    PROMPT_IDLE,
    COMMAND_EDITING,
    COMMAND_RUNNING,
    COMMAND_FINISHED

}
