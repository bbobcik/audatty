package cz.auderis.audatty.app;

/**
 * Provides application root node behavior for desktop application code.
 */
record ApplicationNode(String name) {
    ApplicationNode(String name) {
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
