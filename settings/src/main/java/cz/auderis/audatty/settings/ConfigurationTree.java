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
        OrganizationSettings organization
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
        return new ConfigurationTree(version, sources, overlays, organization);
    }

    public ConfigurationTree withOrganization(OrganizationSettings updated) {
        return new ConfigurationTree(version, sources, virtualServerOverlays, updated);
    }

    public ConfigurationTree withSources(List<ConfigurationSourceSettings> updated) {
        return new ConfigurationTree(version, updated, virtualServerOverlays, organization);
    }
}
