package cz.auderis.audatty.app.gui.connection;

/**
 * Receives connection manager selection changes.
 */
@FunctionalInterface
public interface ConnectionManagerListener {

    /**
     * Handles a new logical selection.
     */
    void selectionChanged(ConnectionSelection selection);
}
