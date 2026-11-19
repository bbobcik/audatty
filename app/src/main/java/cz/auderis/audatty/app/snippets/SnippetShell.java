package cz.auderis.audatty.app.snippets;

/** Shell variants supported by the local and bundled snippet libraries. */
public enum SnippetShell {
    BASH("bash", ".sh", "Bash"), ZSH("zsh", ".zsh", "Zsh"), FISH("fish", ".fish", "fish"),
    GENERIC("generic", ".sh", "Generic");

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

    /** Generic sources run under sh regardless of the login shell receiving the paste. */
    public String prepareCommand(String body) {
        if (this != GENERIC) return body;
        var command = new StringBuilder("command sh -c '");
        for (int index = 0; index < body.length(); index++) {
            char ch = body.charAt(index);
            // Fish interprets backslash before a quote or another backslash inside single quotes.
            // Both shell families accept the escaped character outside single quotes.
            if (ch == '\'' || ch == '\\') command.append("'\\").append(ch).append('\'');
            else command.append(ch);
        }
        return command.append('\'').toString();
    }

    public String quote(String value) {
        return this == FISH ? "'" + value.replace("\\", "\\\\").replace("'", "\\'") + "'"
                : "'" + value.replace("'", "'\"'\"'") + "'";
    }

    @Override public String toString() { return label; }
}
