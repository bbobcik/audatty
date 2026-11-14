package cz.auderis.audatty.settings;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.List;

/** Inspects and strips only the known credential fields while preserving the rest of the document. */
record LegacySettingsDocument(ObjectNode settings, byte[] revision, int entries, boolean mcpToken, boolean migrated,
                              int reviewFields, int matchingFields) {
    static final String VERSION_KEY = "schemaVersion";
    static final String MIGRATED_KEY = "credentialMigrationCompleted";
    static final int VERSION = 1;

    static LegacySettingsDocument parse(ObjectMapper mapper, byte[] bytes) throws IOException {
        if (!(mapper.readTree(bytes) instanceof ObjectNode root)) {
            throw new IOException("Settings must contain a JSON object.");
        }
        JsonNode version = root.get(VERSION_KEY);
        if (version != null && (!version.isIntegralNumber() || !version.canConvertToInt() || version.intValue() != VERSION)) {
            throw new IOException("This settings version is unsupported.");
        }
        List<String> known = new ArrayList<>();
        JsonNode entries = root.get("sensitiveTextEntries");
        if (entries != null && !entries.isNull()) {
            if (!entries.isArray()) {
                throw new IOException("Sensitive text entries have an invalid format.");
            }
            for (JsonNode entry : entries) {
                if (!(entry instanceof ObjectNode object)) {
                    throw new IOException("A sensitive text entry has an invalid format.");
                }
                addCredential(known, object.remove("text"));
            }
        }
        int count = known.size();
        if (root.get("mcpSettings") instanceof ObjectNode mcp) {
            addCredential(known, mcp.remove("accessToken"));
        }
        int[] findings = new int[2];
        scan(root, "", known, findings);
        return new LegacySettingsDocument(root, digest(bytes), count, count != known.size(),
                root.path(MIGRATED_KEY).asBoolean(false), findings[0], findings[1]);
    }

    private static void addCredential(List<String> known, JsonNode node) throws IOException {
        if (node == null || node.isNull()) {
            return;
        }
        if (!node.isTextual()) {
            throw new IOException("A legacy credential has an invalid format.");
        }
        if (!node.textValue().isEmpty()) {
            known.add(node.textValue());
        }
    }

    private static void scan(JsonNode node, String field, List<String> known, int[] findings) {
        if (node.isObject()) {
            node.properties().forEach(property -> {
                if (containsCredential(property.getKey(), known, false)) {
                    findings[1]++;
                }
                scan(property.getValue(), property.getKey(), known, findings);
            });
        } else if (node.isArray()) {
            node.forEach(item -> scan(item, field, known, findings));
        } else if (node.isTextual() && !node.textValue().isEmpty()) {
            boolean commandField = field.equals("text") || field.equals("sequence") || field.equals("command");
            if (commandField) {
                findings[0]++;
            }
            if (containsCredential(node.textValue(), known, commandField)) {
                findings[1]++;
            }
        }
    }

    private static boolean containsCredential(String field, List<String> known, boolean commandField) {
        return known.stream().anyMatch(value -> field.equals(value)
                || (commandField || value.length() >= 8) && field.contains(value));
    }

    private static byte[] digest(byte[] bytes) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(bytes);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 unavailable", exception);
        }
    }
}
