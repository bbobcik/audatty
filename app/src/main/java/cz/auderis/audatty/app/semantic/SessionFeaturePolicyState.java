package cz.auderis.audatty.app.semantic;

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

    public static SessionFeaturePolicyState conservative(String pastePolicy) {
        return new SessionFeaturePolicyState(
                pastePolicy,
                "DENY",
                "IGNORE",
                "DISABLED");
    }

    private static String normalize(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }

}
