package cz.auderis.audatty.app.gui.connection;

/**
 * Provides application root node behavior for desktop application code.
 */
public record ApplicationNode(String name) {
    public ApplicationNode(String name) {
        this.name = name == null || name.isBlank() ? "Audatty" : name;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public String toString() {
        return name;
    }
}
