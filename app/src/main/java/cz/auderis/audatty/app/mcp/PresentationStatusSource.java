package cz.auderis.audatty.app.mcp;

@FunctionalInterface
public interface PresentationStatusSource {
    boolean isPresenting();
}
