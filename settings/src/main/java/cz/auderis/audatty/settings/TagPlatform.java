package cz.auderis.audatty.settings;

/**
 * The Linux platform that a tag states for its servers.
 * Both parts are kept as written, so that a platform which this version does not know survives a load and save.
 * {@link PlatformCatalog} decides what they mean.
 */
public record TagPlatform(String id, String version) {}
