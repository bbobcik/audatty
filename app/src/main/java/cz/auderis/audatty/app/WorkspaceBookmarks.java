package cz.auderis.audatty.app;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Stores named groups of source-qualified profile references only. */
final class WorkspaceBookmarks {
    private static final int MAX_PROFILES = 32;
    private static final int MAX_BOOKMARKS = 32;
    private static final int MAX_FILE_BYTES = 256 * 1024;
    private final Path file;

    WorkspaceBookmarks(Path home) {
        file = home.resolve("workspace-bookmarks-v1.txt");
    }

    Map<String, List<ConnectionOpenIntent>> read() throws IOException {
        var result = new LinkedHashMap<String, List<ConnectionOpenIntent>>();
        if (!Files.exists(file)) {
            return result;
        }
        if (Files.size(file) > MAX_FILE_BYTES) {
            throw new IOException("Workspace bookmark file is too large");
        }
        for (String line : Files.readAllLines(file)) {
            String[] parts = line.split("\t", -1);
            if (parts.length < 2 || parts.length > MAX_PROFILES + 1 || !validName(parts[0]) || result.size() >= MAX_BOOKMARKS) {
                throw new IOException("Invalid workspace bookmark");
            }
            try {
                var profiles = java.util.Arrays.stream(parts).skip(1).map(ConnectionOpenIntent::parse).distinct().toList();
                if (result.putIfAbsent(parts[0], profiles) != null) {
                    throw new IOException("Duplicate workspace name");
                }
            } catch (IllegalArgumentException exception) {
                throw new IOException("Invalid workspace profile reference");
            }
        }
        return result;
    }

    void save(String name, List<ConnectionOpenIntent> profiles) throws IOException {
        if (!validName(name) || profiles.isEmpty() || profiles.size() > MAX_PROFILES) {
            throw new IOException("Use a short name and include between 1 and 32 profiles");
        }
        var bookmarks = read();
        if (!bookmarks.containsKey(name) && bookmarks.size() >= MAX_BOOKMARKS) {
            throw new IOException("The workspace bookmark limit is 32");
        }
        bookmarks.put(name, List.copyOf(profiles));
        var lines = bookmarks.entrySet().stream().map(entry -> entry.getKey() + "\t" + entry.getValue().stream()
                .map(profile -> profile.profile().externalForm())
                .collect(java.util.stream.Collectors.joining("\t"))).toList();
        if (String.join("\n", lines).getBytes(java.nio.charset.StandardCharsets.UTF_8).length > MAX_FILE_BYTES - 64) {
            throw new IOException("Workspace bookmarks exceed the storage limit");
        }
        Files.createDirectories(file.getParent());
        Path temporary = Files.createTempFile(file.getParent(), "workspace-", ".tmp");
        try {
            Files.write(temporary, lines);
            Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private static boolean validName(String value) {
        return value != null && !value.isBlank() && value.length() <= 64 && value.chars().noneMatch(Character::isISOControl);
    }
}
