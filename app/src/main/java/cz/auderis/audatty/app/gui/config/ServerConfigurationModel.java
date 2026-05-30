package cz.auderis.audatty.app.gui.config;

import cz.auderis.audatty.settings.SavedServerProfile;

/**
 * Mutable view model used by configuration tabs that edit a saved or virtual server.
 */
public interface ServerConfigurationModel {

    /**
     * Returns the current server profile snapshot.
     */
    SavedServerProfile profile();

    /**
     * Replaces the current server profile snapshot after validation.
     */
    void setProfile(SavedServerProfile profile);

    /**
     * Returns true when the server is owned by Audatty settings.
     */
    boolean persisted();

    /**
     * Returns the source identity used for virtual overlays and stable keys.
     */
    String sourceId();
}
