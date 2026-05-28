package cz.auderis.audatty.mcp.api;

public interface McpRuntime {

    void start();

    void stop();

    McpRuntimeStatus status();
}
