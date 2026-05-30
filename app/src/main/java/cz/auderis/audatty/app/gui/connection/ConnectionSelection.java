package cz.auderis.audatty.app.gui.connection;

/**
 * Describes the currently selected connection manager node.
 */
public record ConnectionSelection(
        ConnectionNodeKey key,
        Object userObject,
        String displayName
) {
}
