package cz.auderis.audatty.settings;

import java.util.List;
import java.util.Optional;

/**
 * Versioned persisted configuration tree containing Audatty and virtual sources.
 */
public record ConfigurationTree(
        int version,
        List<ConfigurationSourceSettings> sources,
        List<VirtualServerOverlay> virtualServerOverlays,
        OrganizationSettings organization,
        ScopedInputSequences inputSequenceCatalog
) {

    public static final int CURRENT_VERSION = 2;

    public ConfigurationTree {
        if (version <= 0) {
            version = CURRENT_VERSION;
        }
        if (sources == null || sources.isEmpty()) {
            sources = List.of(ConfigurationSourceSettings.internalRoot(ConnectionGroup.root()));
        } else {
            sources = List.copyOf(sources);
        }
        virtualServerOverlays = virtualServerOverlays == null ? List.of() : List.copyOf(virtualServerOverlays);
        organization = organization == null ? OrganizationSettings.empty() : organization;
    }

    public ConfigurationTree(int version, List<ConfigurationSourceSettings> sources, List<VirtualServerOverlay> virtualServerOverlays) {
        this(version, sources, virtualServerOverlays, null);
    }

    public ConfigurationTree(int version, List<ConfigurationSourceSettings> sources, List<VirtualServerOverlay> virtualServerOverlays,
                             OrganizationSettings organization) {
        this(version, sources, virtualServerOverlays, organization, null);
    }

    /**
     * Creates the current tree format from the legacy single root group.
     */
    public static ConfigurationTree fromLegacyRoot(ConnectionGroup rootGroup) {
        return new ConfigurationTree(CURRENT_VERSION, List.of(ConfigurationSourceSettings.internalRoot(rootGroup)), List.of());
    }

    /**
     * Creates a default tree with Audatty and OpenSSH source declarations.
     */
    public static ConfigurationTree defaults() {
        return new ConfigurationTree(
                CURRENT_VERSION,
                List.of(ConfigurationSourceSettings.internalRoot(ConnectionGroup.root()), ConfigurationSourceSettings.sshConfig()),
                List.of());
    }

    /**
     * Returns the Audatty-owned source root used by legacy callers and inheritance resolution.
     */
    public ConnectionGroup internalRootGroup() {
        return sources.stream()
                      .filter(source -> source.type() == ConfigurationSourceType.INTERNAL)
                      .findFirst()
                      .map(ConfigurationSourceSettings::rootGroup)
                      .orElseGet(ConnectionGroup::root);
    }

    /**
     * Locates an overlay for a virtual server by stable source and server identity.
     */
    public Optional<VirtualServerOverlay> overlay(String sourceId, String serverKey) {
        return virtualServerOverlays.stream()
                                    .filter(overlay -> overlay.sourceId()
                                                              .equals(sourceId))
                                    .filter(overlay -> overlay.serverKey()
                                                              .equals(serverKey))
                                    .findFirst();
    }

    /**
     * Returns a tree with the Audatty-owned root replaced.
     */
    public ConfigurationTree withInternalRoot(ConnectionGroup rootGroup) {
        List<ConfigurationSourceSettings> updated = sources.stream()
                                                           .map(source -> source.type() == ConfigurationSourceType.INTERNAL
                                                                   ? ConfigurationSourceSettings.internalRoot(rootGroup)
                                                                   : source)
                                                           .toList();
        if (updated.stream()
                   .noneMatch(source -> source.type() == ConfigurationSourceType.INTERNAL)) {
            updated = java.util.stream.Stream.concat(
                                  java.util.stream.Stream.of(ConfigurationSourceSettings.internalRoot(rootGroup)),
                                  updated.stream())
                                             .toList();
        }
        return withSources(updated);
    }

    /**
     * Returns a tree with virtual server overlays replaced by the supplied list.
     */
    public ConfigurationTree withVirtualServerOverlays(List<VirtualServerOverlay> overlays) {
        return new ConfigurationTree(version, sources, overlays, organization, inputSequenceCatalog);
    }

    public ConfigurationTree withOrganization(OrganizationSettings updated) {
        return new ConfigurationTree(version, sources, virtualServerOverlays, updated, inputSequenceCatalog);
    }

    public ConfigurationTree withSources(List<ConfigurationSourceSettings> updated) {
        return new ConfigurationTree(version, updated, virtualServerOverlays, organization, inputSequenceCatalog);
    }

    public ConfigurationTree withInputSequenceCatalog(ScopedInputSequences updated) {
        return new ConfigurationTree(version, sources, virtualServerOverlays, organization, updated);
    }

    public ConfigurationTree withoutInputSequences(ScopedInputSequences.Scope scope) {
        return inputSequenceCatalog == null ? this : withInputSequenceCatalog(inputSequenceCatalog.with(scope, List.of()));
    }

    private java.util.stream.Stream<String> sequenceReferences() {
        var local = inputSequenceCatalog == null ? java.util.stream.Stream.<ScopedInputSequences.Entry>empty()
                : inputSequenceCatalog.layers().stream().flatMap(layer -> layer.entries().stream());
        var overlay = virtualServerOverlays.stream().flatMap(value -> value.sequenceEntries().stream());
        return java.util.stream.Stream.concat(local, overlay).map(ScopedInputSequences.Entry::vaultId)
                .filter(java.util.Objects::nonNull);
    }

    public boolean referencesSequenceValue(String vaultId) {
        return sequenceReferences().anyMatch(vaultId::equals);
    }

    public long sequenceReferenceCount(String vaultId) {
        return sequenceReferences().filter(vaultId::equals).count();
    }

    public java.util.Set<String> retiredSequenceValues(ConfigurationTree updated) {
        var remaining = updated.sequenceReferences().collect(java.util.stream.Collectors.toUnmodifiableSet());
        return sequenceReferences().filter(key -> !remaining.contains(key)).collect(java.util.stream.Collectors.toUnmodifiableSet());
    }
}
