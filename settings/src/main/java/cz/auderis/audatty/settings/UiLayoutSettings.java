package cz.auderis.audatty.settings;

import java.util.List;

/**
 * Persisted implicit layout state for the desktop user interface.
 *
 * <p>These values are remembered automatically by the application and are not
 * exposed as explicit preferences.</p>
 */
public record UiLayoutSettings(
        int mainWindowWidth,
        int mainWindowHeight,
        int connectionManagerDividerLocation,
        boolean rememberConnectionTreeExpansion,
        List<String> expandedConnectionNodeKeys,
        String selectedConnectionNodeKey
) {

    public static final int DEFAULT_MAIN_WINDOW_WIDTH = 1_100;
    public static final int DEFAULT_MAIN_WINDOW_HEIGHT = 720;
    public static final int DEFAULT_CONNECTION_MANAGER_DIVIDER_LOCATION = 280;
    public static final String APPLICATION_NODE_KEY = "application";

    public UiLayoutSettings {
        if (mainWindowWidth <= 0) {
            mainWindowWidth = DEFAULT_MAIN_WINDOW_WIDTH;
        }
        if (mainWindowHeight <= 0) {
            mainWindowHeight = DEFAULT_MAIN_WINDOW_HEIGHT;
        }
        if (connectionManagerDividerLocation <= 0) {
            connectionManagerDividerLocation = DEFAULT_CONNECTION_MANAGER_DIVIDER_LOCATION;
        }
        expandedConnectionNodeKeys = expandedConnectionNodeKeys == null ? List.of() : List.copyOf(expandedConnectionNodeKeys);
        selectedConnectionNodeKey = selectedConnectionNodeKey == null || selectedConnectionNodeKey.isBlank()
                ? APPLICATION_NODE_KEY
                : selectedConnectionNodeKey.trim();
    }

    /**
     * Returns default layout state for the first application launch.
     */
    public static UiLayoutSettings defaults() {
        return new UiLayoutSettings(
                DEFAULT_MAIN_WINDOW_WIDTH,
                DEFAULT_MAIN_WINDOW_HEIGHT,
                DEFAULT_CONNECTION_MANAGER_DIVIDER_LOCATION,
                false,
                List.of(),
                APPLICATION_NODE_KEY);
    }
}
