package cz.auderis.audatty.app.snippets;

/** Shell variants supported by the local and bundled snippet libraries. */
public enum SnippetShell {
    BASH("bash", ".sh", "Bash"), ZSH("zsh", ".zsh", "Zsh"), FISH("fish", ".fish", "fish");

    private final String directory;
    private final String extension;
    private final String label;

    SnippetShell(String directory, String extension, String label) {
        this.directory = directory;
        this.extension = extension;
        this.label = label;
    }

    public String directory() { return directory; }
    public String extension() { return extension; }

    public String quote(String value) {
        return this == FISH ? "'" + value.replace("\\", "\\\\").replace("'", "\\'") + "'"
                : "'" + value.replace("'", "'\"'\"'") + "'";
    }

    @Override public String toString() { return label; }
}
