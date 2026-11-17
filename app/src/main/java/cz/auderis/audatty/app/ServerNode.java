package cz.auderis.audatty.app;

import cz.auderis.audatty.app.session.ExecutionContext;
import cz.auderis.audatty.app.gui.config.ServerConfigurationModel;
import cz.auderis.audatty.settings.SavedServerProfile;
import cz.auderis.audatty.settings.SshConfigHost;
import cz.auderis.audatty.settings.EffectiveConnectionExplanation.UnsupportedDirective;
import cz.auderis.audatty.settings.inventory.FileInventoryProfile;

import java.nio.file.Path;

import java.util.List;

/**
 * Provides server node behavior for the surrounding package.
 */
final class ServerNode implements ServerConfigurationModel {
    private final boolean persisted;
    private final String sourceId;
    final SshConfigHost importedHost;
    final List<UnsupportedDirective> sourceDirectives;
    final FileInventoryTarget inventoryTarget;
    SavedServerProfile profile;
    ExecutionContext.Environment displayedEnvironment;

    ServerNode(SavedServerProfile profile) {
        this(profile, true);
    }

    ServerNode(SavedServerProfile profile, boolean persisted) {
        this(profile, persisted, "internal");
    }

    ServerNode(SavedServerProfile profile, boolean persisted, String sourceId) {
        this(profile, persisted, sourceId, null, List.of());
    }

    ServerNode(SavedServerProfile profile, boolean persisted, String sourceId, SshConfigHost importedHost,
               List<UnsupportedDirective> sourceDirectives) {
        this(profile, persisted, sourceId, importedHost, sourceDirectives, null);
    }

    ServerNode(SavedServerProfile profile, String sourceId, FileInventoryTarget inventoryTarget) {
        this(profile, false, sourceId, null, List.of(), inventoryTarget);
    }

    private ServerNode(SavedServerProfile profile, boolean persisted, String sourceId, SshConfigHost importedHost,
                       List<UnsupportedDirective> sourceDirectives, FileInventoryTarget inventoryTarget) {
        this.profile = profile;
        this.persisted = persisted;
        this.sourceId = sourceId == null ? "" : sourceId;
        this.importedHost = importedHost;
        this.sourceDirectives = List.copyOf(sourceDirectives);
        this.inventoryTarget = inventoryTarget;
    }

    record FileInventoryTarget(Path path, long generation, FileInventoryProfile sourceProfile,
                               FileInventorySources.State state) { }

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

    boolean isTemporary() {
        return !persisted && "internal".equals(sourceId);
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
