package cz.auderis.audatty.app.snippets;

import java.util.*;
import static cz.auderis.audatty.app.snippets.SnippetInstallPlan.*;

/** Allowlisted grammar for reviewed knowledge, separate from canonical byte encoding. */
final class SnippetManifestSchema {
    private SnippetManifestSchema() {}
    static void validate(ManifestRecord record) {
        var f = record.fields();
        if (f.values().stream().anyMatch(v -> v.matches("(?s).*[\\p{Cc}\\p{Cf}].*"))) throw new IllegalArgumentException("Invalid manifest text");
        switch (record.kind()) {
            case CONTEXT -> { exact(f, "account", "host", "home", "shell", "fingerprint", "cwd", "startup-root"); digest(f.get("fingerprint")); }
            case INPUT -> { exact(f, "source"); digest(f.get("source")); if (!record.id().matches("i[1-9][0-9]{0,2}")) throw new IllegalArgumentException(); }
            case EFFECT -> {
                exact(f, "action", "id", "item", "path", "summary");
                if (!Set.of("create", "replace", "current", "mkdir", "blocked", "link").contains(f.get("action")) || !f.get("id").matches("[a-z][a-z0-9_-]{0,63}")) throw new IllegalArgumentException();
                int item = Integer.parseInt(f.get("item")); if (item < 1 || item > 256) throw new IllegalArgumentException();
                absolute(f.get("path"));
            }
            case STATE -> { exact(f, "digest", "path"); digest(f.get("digest")); if (!f.get("path").startsWith("./")) throw new IllegalArgumentException(); }
            case DEADLINE -> { exact(f, "expires"); if (!f.get("expires").matches("[1-9][0-9]{0,11}")) throw new IllegalArgumentException(); }
            case VALIDATION -> {
                exact(f, "path", "reason", "status"); absolute(f.get("path"));
                if (!Set.of("PASSED", "FAILED", "NOT_CHECKED").contains(f.get("status")) || !Set.of("syntax", "parser_unavailable", "parser_invocation", "parser_timeout", "system_startup_hook").contains(f.get("reason"))) throw new IllegalArgumentException();
            }
            case MIGRATION -> {
                var required = Set.of("path", "snippet", "kind", "first", "last", "move", "rename", "comment");
                var allowed = new HashSet<>(required); allowed.addAll(Set.of("backup", "destination"));
                if (!f.keySet().containsAll(required) || !allowed.containsAll(f.keySet())) throw new IllegalArgumentException();
                absolute(f.get("path"));
                if (!Set.of("whole", "block").contains(f.get("kind")) || !f.get("snippet").matches("[a-z][a-z0-9-]{0,63}")) throw new IllegalArgumentException();
                if (Integer.parseInt(f.get("first")) < 1 || Integer.parseInt(f.get("last")) < Integer.parseInt(f.get("first"))) throw new IllegalArgumentException();
                for (var flag : List.of("move", "rename", "comment")) if (!Set.of("true", "false").contains(f.get(flag))) throw new IllegalArgumentException();
                if (f.containsValue("true")) { absolute(f.get("backup")); absolute(f.get("destination")); }
            }
            case BASELINE -> {
                if (!Set.of("path", "digest", "owner", "mode", "parent", "alias", "exists", "type").containsAll(f.keySet())) throw new IllegalArgumentException();
            }
        }
    }
    private static void exact(Map<String, String> fields, String... names) { if (!fields.keySet().equals(Set.of(names))) throw new IllegalArgumentException("Invalid manifest schema"); }
    private static void digest(String digest) { if (digest == null || !digest.matches("[a-f0-9]{64}")) throw new IllegalArgumentException("Invalid digest"); }
    private static void absolute(String path) { if (path == null || !path.startsWith("/") || path.length() > 2048) throw new IllegalArgumentException("Invalid path"); }
}
