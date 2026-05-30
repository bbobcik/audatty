package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.config.ServerConfigurationModel;
import cz.auderis.audatty.settings.SavedServerProfile;

/**
 * Provides server node behavior for the surrounding package.
 */
final class ServerNode implements ServerConfigurationModel {
    private final boolean persisted;
    private final String sourceId;
    SavedServerProfile profile;

    ServerNode(SavedServerProfile profile) {
        this(profile, true);
    }

    ServerNode(SavedServerProfile profile, boolean persisted) {
        this(profile, persisted, "internal");
    }

    ServerNode(SavedServerProfile profile, boolean persisted, String sourceId) {
        this.profile = profile;
        this.persisted = persisted;
        this.sourceId = sourceId == null ? "" : sourceId;
    }

    @Override
    public SavedServerProfile profile() {
        return profile;
    }

    @Override
    public void profile(SavedServerProfile profile) {
        this.profile = profile;
    }

    @Override
    public boolean persisted() {
        return persisted;
    }

    @Override
    public String sourceId() {
        return sourceId;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public String toString() {
        return profile.name();
    }
}
