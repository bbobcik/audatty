package cz.auderis.audatty.app.semantic;

public enum SessionShellState {

    UNKNOWN,
    PROMPT_RENDERING,
    PROMPT_IDLE,
    COMMAND_EDITING,
    COMMAND_RUNNING,
    COMMAND_FINISHED

}
