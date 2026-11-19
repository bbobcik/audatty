package cz.auderis.audatty.app;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Optional;

/** Remembers sequence identifiers by reported remote account and host. */
final class SudoSequenceMemory {
    private static final int LIMIT = 128;
    private final Path file;
    private record Key(String user, String host) {}
    private final LinkedHashMap<Key, String> entries = new LinkedHashMap<>();
    private boolean loaded;

    SudoSequenceMemory(Path directory) { file = directory.resolve("sudo-sequence-selections-v1"); }

    synchronized Optional<String> find(String user, String host) throws IOException {
        load();
        return Optional.ofNullable(entries.get(key(user, host)));
    }

    synchronized void remember(String user, String host, String id) throws IOException {
        load();
        Key key = key(user, host);
        validate(id);
        entries.remove(key);
        entries.put(key, id);
        while (entries.size() > LIMIT) entries.remove(entries.keySet().iterator().next());
        var lines = new java.util.ArrayList<String>();
        entries.forEach((entry, value) -> lines.add(encode(entry.user()) + ":" + encode(entry.host()) + ":" + encode(value)));
        Files.createDirectories(file.getParent());
        Path temp = Files.createTempFile(file.getParent(), ".sudo-sequences-", ".tmp");
        try {
            Files.write(temp, lines, StandardCharsets.US_ASCII);
            try { Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING); }
            catch (java.nio.file.AtomicMoveNotSupportedException unsupported) { Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING); }
        } finally { Files.deleteIfExists(temp); }
    }

    private void load() throws IOException {
        if (loaded) return;
        if (Files.exists(file)) {
            if (Files.size(file) > 262144) throw new IOException("Sudo sequence preferences exceed their size limit.");
            try {
                for (String line : Files.readAllLines(file, StandardCharsets.US_ASCII)) {
                    String[] parts = line.split(":", -1);
                    if (parts.length != 3 || entries.size() >= LIMIT) throw new IOException("Invalid sudo sequence preferences.");
                    String id = decode(parts[2]);
                    validate(id);
                    entries.put(key(decode(parts[0]), decode(parts[1])), id);
                }
            } catch (IllegalArgumentException malformed) { throw new IOException("Invalid sudo sequence preferences."); }
        }
        loaded = true;
    }

    private static Key key(String user, String host) {
        validate(user);
        validate(host);
        return new Key(user, host.toLowerCase(Locale.ROOT));
    }

    private static void validate(String value) {
        if (value == null || value.isBlank() || value.length() > 256 || value.codePoints().anyMatch(Character::isISOControl))
            throw new IllegalArgumentException("Invalid sudo selection identity");
    }

    private static String encode(String value) { return Base64.getUrlEncoder().withoutPadding().encodeToString(value.getBytes(StandardCharsets.UTF_8)); }
    private static String decode(String value) { return new String(Base64.getUrlDecoder().decode(value), StandardCharsets.UTF_8); }
}
