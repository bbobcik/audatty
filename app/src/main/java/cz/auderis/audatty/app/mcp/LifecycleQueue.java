package cz.auderis.audatty.app.mcp;

@FunctionalInterface
public interface LifecycleQueue {
    void execute(Runnable task);
}
