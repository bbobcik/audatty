package cz.auderis.audatty.app;

import cz.auderis.audatty.app.session.ExecutionContext;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/** Stores operator classifications by source-qualified profile identity. */
final class LocalEnvironmentSettings {
    private LocalEnvironmentSettings() {}

    static ExecutionContext.Environment read(String profileKey) {
        try {
            Path entry = path(profileKey);
            return Files.exists(entry) && Files.size(entry) <= 32
                    ? ExecutionContext.Environment.valueOf(Files.readString(entry).strip())
                    : ExecutionContext.Environment.UNSPECIFIED;
        } catch (IOException | RuntimeException exception) {
            return ExecutionContext.Environment.UNSPECIFIED;
        }
    }

    static void write(String profileKey, ExecutionContext.Environment environment) throws IOException {
        Path entry = path(profileKey);
        Path directory = Files.createDirectories(entry.getParent());
        Path staged = Files.createTempFile(directory, "environment-", ".tmp");
        try {
            Files.writeString(staged, environment.name());
            Files.move(staged, entry, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(staged);
        }
    }

    private static Path path(String profileKey) {
        return ApplicationPaths.audattyHome().resolve("profile-environments").resolve(storageKey(profileKey));
    }

    private static String storageKey(String profileKey) {
        try {
            byte[] id = java.security.MessageDigest.getInstance("SHA-256")
                    .digest(profileKey.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return java.util.HexFormat.of().formatHex(id);
        } catch (java.security.NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }
}
