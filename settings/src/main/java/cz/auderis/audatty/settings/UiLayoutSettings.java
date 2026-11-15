package cz.auderis.audatty.settings;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;

/**
 * Persisted display preferences and remembered layout for the desktop user interface.
 *
 */
public record UiLayoutSettings(
        int mainWindowWidth,
        int mainWindowHeight,
        int connectionManagerDividerLocation,
        boolean rememberConnectionTreeExpansion,
        List<String> expandedConnectionNodeKeys,
        String selectedConnectionNodeKey,
        boolean showFirstOpenSshAliasOnly,
        ChromeVisibility chromeVisibility,
        ChromeVisibility chromeBeforeCompact,
        WindowPlacement mainWindowPlacement,
        WindowPlacement overviewWindowPlacement
) {

    public static final int DEFAULT_MAIN_WINDOW_WIDTH = 1_100;
    public static final int DEFAULT_MAIN_WINDOW_HEIGHT = 720;
    public static final int DEFAULT_CONNECTION_MANAGER_DIVIDER_LOCATION = 246;
    public static final String APPLICATION_NODE_KEY = "application";

    @JsonIgnoreProperties("editingToolbar")
    public record ChromeVisibility(boolean manager, boolean detailedStatus, Boolean sessionToolbar) {
        public ChromeVisibility(boolean manager, boolean detailedStatus) { this(manager, detailedStatus, true); }

        public ChromeVisibility {
            if (sessionToolbar == null) sessionToolbar = true;
        }

        public static ChromeVisibility defaults() {
            return new ChromeVisibility(true, true);
        }
    }

    public UiLayoutSettings(int mainWindowWidth, int mainWindowHeight, int connectionManagerDividerLocation,
                            boolean rememberConnectionTreeExpansion, List<String> expandedConnectionNodeKeys, String selectedConnectionNodeKey) {
        this(mainWindowWidth, mainWindowHeight, connectionManagerDividerLocation, rememberConnectionTreeExpansion,
                expandedConnectionNodeKeys, selectedConnectionNodeKey, false);
    }

    public UiLayoutSettings withShowFirstOpenSshAliasOnly(boolean firstOnly) {
        return new UiLayoutSettings(mainWindowWidth, mainWindowHeight, connectionManagerDividerLocation,
                rememberConnectionTreeExpansion, expandedConnectionNodeKeys, selectedConnectionNodeKey, firstOnly,
                chromeVisibility, chromeBeforeCompact, mainWindowPlacement, overviewWindowPlacement);
    }

    public UiLayoutSettings(int mainWindowWidth, int mainWindowHeight, int connectionManagerDividerLocation,
                            boolean rememberConnectionTreeExpansion, List<String> expandedConnectionNodeKeys,
                            String selectedConnectionNodeKey, boolean showFirstOpenSshAliasOnly) {
        this(mainWindowWidth, mainWindowHeight, connectionManagerDividerLocation, rememberConnectionTreeExpansion,
                expandedConnectionNodeKeys, selectedConnectionNodeKey, showFirstOpenSshAliasOnly, null, null);
    }

    public UiLayoutSettings withChrome(ChromeVisibility current, ChromeVisibility beforeCompact) {
        return withWorkspacePreferences(rememberConnectionTreeExpansion, showFirstOpenSshAliasOnly, current, beforeCompact);
    }

    public UiLayoutSettings withWorkspacePreferences(boolean rememberExpansion, boolean firstAliasOnly,
                                                       ChromeVisibility current, ChromeVisibility beforeCompact) {
        return new UiLayoutSettings(mainWindowWidth, mainWindowHeight, connectionManagerDividerLocation,
                rememberExpansion, expandedConnectionNodeKeys, selectedConnectionNodeKey,
                firstAliasOnly, current, beforeCompact, mainWindowPlacement, overviewWindowPlacement);
    }

    public UiLayoutSettings(int mainWindowWidth, int mainWindowHeight, int connectionManagerDividerLocation,
                            boolean rememberConnectionTreeExpansion, List<String> expandedConnectionNodeKeys,
                            String selectedConnectionNodeKey, boolean showFirstOpenSshAliasOnly,
                            ChromeVisibility chromeVisibility, ChromeVisibility chromeBeforeCompact) {
        this(mainWindowWidth, mainWindowHeight, connectionManagerDividerLocation, rememberConnectionTreeExpansion,
                expandedConnectionNodeKeys, selectedConnectionNodeKey, showFirstOpenSshAliasOnly,
                chromeVisibility, chromeBeforeCompact, null, null);
    }

    public UiLayoutSettings withWindowPlacements(WindowPlacement main, WindowPlacement overview) {
        return new UiLayoutSettings(mainWindowWidth, mainWindowHeight, connectionManagerDividerLocation,
                rememberConnectionTreeExpansion, expandedConnectionNodeKeys, selectedConnectionNodeKey,
                showFirstOpenSshAliasOnly, chromeVisibility, chromeBeforeCompact, main, overview);
    }

    public UiLayoutSettings {
        if (chromeVisibility == null) chromeVisibility = ChromeVisibility.defaults();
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
