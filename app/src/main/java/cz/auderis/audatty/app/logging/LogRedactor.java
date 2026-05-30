package cz.auderis.audatty.app.logging;

import java.util.regex.Pattern;

/**
 * Provides log redactor behavior for application logging code.
 */

final class LogRedactor {

    private static final String REDACTED = "<redacted>";
    private static final String REDACTED_PATH = "<redacted-path>";
    private static final String REDACTED_COMMENT = "<redacted-comment>";
    private static final Pattern WINDOWS_PATH = Pattern.compile("[A-Za-z]:\\\\[^\\s),;]+");
    private static final Pattern UNIX_PATH = Pattern.compile("(?<![A-Za-z0-9])/[^\\s),;]+");
    private static final Pattern KEY_RESOURCE_METHOD = Pattern.compile(
            "(?i)\\b(extractKeyPairs|readPrivateKeys|reloadClientIdentity|doLoadKeys)\\(([^)]*)\\)");
    private static final Pattern PUBLIC_KEY_COMMENT = Pattern.compile(
            "(?i)(read public key #\\d+: \\S+ \\S+) \\S+");
    private static final Pattern PRIVATE_KEY_COMMENT = Pattern.compile(
            "(?i)(add private key #\\d+: \\S+) \\S+");
    private static final Pattern HEX_CHUNK = Pattern.compile(
            "(?i)(\\[chunk #\\d+]\\([^)]*\\) ).*");
    private static final Pattern PASSWORD_VALUE = Pattern.compile(
            "(?i)(\\b(?:password|passphrase|secret)(?:\\s+(?:fingerprint|identity))?\\s*[=:]\\s*)\\S+");
    private static final Pattern KEYBOARD_INTERACTIVE_RESPONSE = Pattern.compile(
            "(?i)(\\bresponse #\\d+:\\s*).*");
    private static final Pattern SENSITIVE_ASSIGNMENT = Pattern.compile(
            "(?i)(\\b(?:verification data|generated signature|expected signature|signature|data|cookie|seed)\\s*[:=]\\s*).*");
    private static final Pattern DH_PAYLOAD = Pattern.compile(
            "(\\[(?:K_S|f|sigH)]\\s*:\\s*)[0-9A-Fa-f: ]+");

    private LogRedactor() {
    }

    /**
     * Coordinates the redact message helper behavior for the surrounding workflow.
     */
    static String redactMessage(String loggerName, String message) {
        if (message == null || message.isEmpty()) {
            return "";
        }
        String redacted = redactGenericSecrets(message);
        if (loggerName != null && loggerName.startsWith("org.apache.sshd")) {
            redacted = redactApacheSshdTrace(redacted);
        }
        return redacted;
    }

    /**
     * Coordinates the redact generic secrets helper behavior for the surrounding workflow.
     */
    private static String redactGenericSecrets(String message) {
        String redacted = PASSWORD_VALUE.matcher(message)
                                        .replaceAll("$1" + REDACTED);
        if (containsSensitivePathContext(redacted)) {
            redacted = redactSensitivePaths(redacted);
        }
        return redacted;
    }

    /**
     * Coordinates the redact apache sshd trace helper behavior for the surrounding workflow.
     */
    private static String redactApacheSshdTrace(String message) {
        String redacted = KEY_RESOURCE_METHOD.matcher(message)
                                             .replaceAll("$1(" + REDACTED_PATH + ")");
        redacted = PUBLIC_KEY_COMMENT.matcher(redacted)
                                     .replaceAll("$1 " + REDACTED_COMMENT);
        redacted = PRIVATE_KEY_COMMENT.matcher(redacted)
                                      .replaceAll("$1 " + REDACTED_COMMENT);
        redacted = HEX_CHUNK.matcher(redacted)
                            .replaceAll("$1" + REDACTED);
        redacted = KEYBOARD_INTERACTIVE_RESPONSE.matcher(redacted)
                                                .replaceAll("$1" + REDACTED);
        redacted = SENSITIVE_ASSIGNMENT.matcher(redacted)
                                       .replaceAll("$1" + REDACTED);
        redacted = DH_PAYLOAD.matcher(redacted)
                             .replaceAll("$1" + REDACTED);
        return redacted;
    }

    /**
     * Returns whether contains sensitive path context is true for the current state.
     */
    private static boolean containsSensitivePathContext(String message) {
        String lower = message.toLowerCase(java.util.Locale.ROOT);
        return lower.contains("key")
                || lower.contains("identity")
                || lower.contains("password")
                || lower.contains("passphrase")
                || lower.contains("secret");
    }

    private static String redactSensitivePaths(String message) {
        String redacted = WINDOWS_PATH.matcher(message)
                                      .replaceAll(REDACTED_PATH);
        return UNIX_PATH.matcher(redacted)
                        .replaceAll(REDACTED_PATH);
    }

    /**
     * Coordinates the redact throwable helper behavior for the surrounding workflow.
     */
    static String redactThrowable(String throwableText) {
        if (throwableText == null || throwableText.isEmpty()) {
            return "";
        }
        return redactSensitivePaths(redactGenericSecrets(throwableText));
    }
}
