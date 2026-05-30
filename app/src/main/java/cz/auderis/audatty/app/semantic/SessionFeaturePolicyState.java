package cz.auderis.audatty.app.semantic;

/**
 * Carries session feature policy state data across semantic session boundaries.
 */

public record SessionFeaturePolicyState(
        String pastePolicy,
        String remoteClipboardPolicy,
        String hyperlinkPolicy,
        String inlineGraphicsPolicy) {

    public SessionFeaturePolicyState {
        pastePolicy = normalize(pastePolicy, "UNKNOWN");
        remoteClipboardPolicy = normalize(remoteClipboardPolicy, "UNKNOWN");
        hyperlinkPolicy = normalize(hyperlinkPolicy, "UNKNOWN");
        inlineGraphicsPolicy = normalize(inlineGraphicsPolicy, "UNKNOWN");
    }

    private static String normalize(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }

    /**
     * Handles the conservative operation.
     */
    public static SessionFeaturePolicyState conservative(String pastePolicy) {
        return new SessionFeaturePolicyState(
                pastePolicy,
                "ASK",
                "IGNORE",
                "DISABLED");
    }

}
