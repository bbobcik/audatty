package cz.auderis.audatty.app.launch;

/** A saved object to review after the desktop has started. */
public sealed interface LaunchIntent permits ConnectionOpenIntent, LaunchIntent.Workspace {
    record Workspace(String name) implements LaunchIntent {
        public static boolean validName(String value) {
            return value != null && !value.isBlank() && value.length() <= 64 && value.chars().noneMatch(Character::isISOControl);
        }

        public Workspace {
            if (!validName(name)) {
                throw new IllegalArgumentException("Invalid workspace name");
            }
        }
    }
}
