package cz.auderis.audatty.app;

/** A saved object to review after the desktop has started. */
sealed interface LaunchIntent permits ConnectionOpenIntent, LaunchIntent.Workspace {
    record Workspace(String name) implements LaunchIntent {
        public Workspace {
            if (!WorkspaceBookmarks.validName(name)) {
                throw new IllegalArgumentException("Invalid workspace name");
            }
        }
    }
}
