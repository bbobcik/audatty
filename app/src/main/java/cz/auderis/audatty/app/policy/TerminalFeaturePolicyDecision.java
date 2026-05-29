package cz.auderis.audatty.app.policy;

public record TerminalFeaturePolicyDecision(
        String feature,
        TerminalFeaturePolicyOutcome outcome,
        String reason) {

    public TerminalFeaturePolicyDecision {
        if (feature == null || feature.isBlank()) {
            throw new IllegalArgumentException("Terminal feature must be specified");
        }
        if (outcome == null) {
            throw new IllegalArgumentException("Terminal feature policy outcome must be specified");
        }
        if (reason == null) {
            reason = "";
        }
    }

    public static TerminalFeaturePolicyDecision deny(String feature, String reason) {
        return new TerminalFeaturePolicyDecision(feature, TerminalFeaturePolicyOutcome.DENY, reason);
    }

    public static TerminalFeaturePolicyDecision allow(String feature, String reason) {
        return new TerminalFeaturePolicyDecision(feature, TerminalFeaturePolicyOutcome.ALLOW, reason);
    }

    public static TerminalFeaturePolicyDecision ignore(String feature, String reason) {
        return new TerminalFeaturePolicyDecision(feature, TerminalFeaturePolicyOutcome.IGNORE, reason);
    }
}
