package cz.auderis.audatty.app.gui.connection;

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
public final class ServerNode implements ServerConfigurationModel {
    private final boolean persisted;
    private final String sourceId;
    private final SshConfigHost importedHost;
    private final List<UnsupportedDirective> sourceDirectives;
    private final FileInventoryTarget inventoryTarget;
    private SavedServerProfile profile;
    private ExecutionContext.Environment displayedEnvironment;

    public ServerNode(SavedServerProfile profile) {
        this(profile, true);
    }

    public ServerNode(SavedServerProfile profile, boolean persisted) {
        this(profile, persisted, "internal");
    }

    public ServerNode(SavedServerProfile profile, boolean persisted, String sourceId) {
        this(profile, persisted, sourceId, null, List.of());
    }

    public ServerNode(SavedServerProfile profile, boolean persisted, String sourceId, SshConfigHost importedHost,
               List<UnsupportedDirective> sourceDirectives) {
        this(profile, persisted, sourceId, importedHost, sourceDirectives, null);
    }

    public ServerNode(SavedServerProfile profile, String sourceId, FileInventoryTarget inventoryTarget) {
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

    public record FileInventoryTarget(Path path, long generation, FileInventoryProfile sourceProfile,
                               FileInventorySources.State state) { }

    public SshConfigHost importedHost() { return importedHost; }
    public List<UnsupportedDirective> sourceDirectives() { return sourceDirectives; }
    public FileInventoryTarget inventoryTarget() { return inventoryTarget; }
    public ExecutionContext.Environment displayedEnvironment() { return displayedEnvironment; }
    public void displayedEnvironment(ExecutionContext.Environment environment) { displayedEnvironment = environment; }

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

    public boolean isTemporary() {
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
