package cz.auderis.audatty.settings;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.extern.slf4j.Slf4j;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.AccessDeniedException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Arrays;
import java.util.Optional;
import java.util.function.Supplier;

import static java.nio.file.LinkOption.NOFOLLOW_LINKS;

/**
 * Provides application settings store behavior for persisted settings code.
 */

@Slf4j
public final class ApplicationSettingsStore {
    private static final String TERMINAL_FONT_MIGRATED = "terminalFontDefaultMigrated";
    private static final String SCROLLBACK_SIZE = "scrollbackSize";
    private static final Object WRITES = new Object();
    private static final int MAX_SETTINGS_BYTES = 16 * 1024 * 1024;
    /** Windows refuses to replace a file that another program has open, usually only for a moment. */
    private static final int[] REPLACE_RETRY_DELAYS_MILLIS = {10, 20, 40, 80, 160, 200};

    private final Path path;
    private final ObjectMapper objectMapper;
    private final Replacement replacement;
    private boolean migrated;
    private volatile boolean storedSettingsKept;

    /** Atomically replaces one file with another. Tests substitute it to simulate a busy target. */
    @FunctionalInterface
    interface Replacement {
        void replace(Path source, Path target) throws IOException;
    }

    public ApplicationSettingsStore(Path path, SettingsJsonMapper mapper) {
        this(path, mapper, (source, target) ->
                Files.move(source, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING));
    }

    ApplicationSettingsStore(Path path, SettingsJsonMapper mapper, Replacement replacement) {
        this.replacement = replacement;
        this.path = path.toAbsolutePath().normalize();
        this.objectMapper = mapper.objectMapper();
    }

    public McpTokenVerifierStore mcpTokenVerifierStore() {
        return new McpTokenVerifierStore(path.getParent());
    }

    /**
     * Handles the load operation.
     */
    public ApplicationSettings load() throws IOException {
        log.trace("Loading application settings path={}", path);
        var document = readDocument();
        if (document == null) {
            log.info("Application settings file is not present; using defaults path={}", path);
            return ApplicationSettings.defaults();
        }
        if (document.matchingFields() != 0) {
            throw new IOException("Legacy credentials also appear in other settings fields. Review the local file before loading it.");
        }
        if ((document.entries() != 0 || document.mcpToken())
                && (!SettingsFileAccess.privateToCurrentUser(path.getParent()) || !SettingsFileAccess.privateToCurrentUser(path))) {
            throw new IOException("Legacy settings need private access. Review Credential Migration.");
        }
        ApplicationSettings settings = toSettings(document);
        log.debug("Application settings loaded path={}", path);
        return settings;
    }

    /**
     * Refuses to save until the application restarts.
     * Call this when the application continues with other settings than the stored ones, so that it cannot replace them.
     */
    public void keepStoredSettings() { storedSettingsKept = true; }

    public boolean storedSettingsKept() { return storedSettingsKept; }

    /**
     * Replaces the stored settings, unless they cannot be loaded.
     */
    public void save(ApplicationSettings settings) throws IOException {
        log.trace("Saving application settings path={}", path);
        synchronized (WRITES) {
            if (migrated) {
                throw new IOException("Restart Audatty before saving settings after credential migration.");
            }
            if (storedSettingsKept) {
                throw new IOException("The stored settings were not loaded. Restart Audatty before saving settings.");
            }
            LegacySettingsDocument document = readDocument();
            if (document != null && (document.entries() != 0 || document.mcpToken())) {
                throw new IOException("Legacy credentials remain. Review credential migration before saving settings.");
            }
            // Settings that cannot be loaded were never shown to the user, so replacing them would lose them.
            if (document != null) toSettings(document);
            ObjectNode data;
            try {
                data = objectMapper.valueToTree(settings);
            } catch (RuntimeException failure) {
                throw new IOException("Cannot prepare settings for writing.");
            }
            data.put(TERMINAL_FONT_MIGRATED, true);
            write(data, document != null && document.migrated());
        }
        log.info("Application settings saved path={}", path);
    }

    /** Updates only the current SFTP preferences under the same lock as other settings writes. */
    public void saveSftpNavigation(Supplier<SftpNavigationPreferences> latest) throws IOException {
        synchronized (WRITES) {
            var stored = load();
            var system = stored.systemPreferences();
            var updated = latest.get();
            if (!system.sftpNavigation().equals(updated)) {
                save(stored.withSystemPreferences(system.withSftpNavigation(updated)));
            }
        }
    }

    public Optional<LegacyCredentialReport> inspectLegacyCredentials() throws IOException {
        LegacySettingsDocument document = readDocument();
        if (document == null || (document.entries() == 0 && !document.mcpToken())) {
            return Optional.empty();
        }
        return Optional.of(report(document));
    }

    /** Applies an explicitly reviewed report. Callers hold the application profile lock. */
    public void migrateLegacyCredentials(LegacyCredentialReport reviewed) throws IOException {
        synchronized (WRITES) {
            LegacySettingsDocument document = readDocument();
            if (document == null || reviewed == null || !reviewed.canMigrate()) {
                throw new IOException("Review credential migration before making changes.");
            }
            LegacyCredentialReport current = report(document);
            if (!reviewed.matches(current) || !current.canMigrate()) {
                throw new IOException("The settings or profile access changed. Review credential migration again.");
            }
            toSettings(document);
            write(document.settings(), true);
            migrated = true;
        }
        log.info("Legacy settings credentials removed; re-entry required");
    }

    private LegacyCredentialReport report(LegacySettingsDocument document) throws IOException {
        return new LegacyCredentialReport(document.revision(), document.entries(), document.mcpToken(),
                document.reviewFields(), document.matchingFields(), SettingsFileAccess.backupCount(path),
                SettingsFileAccess.privateToCurrentUser(path.getParent()) && SettingsFileAccess.privateToCurrentUser(path));
    }

    private LegacySettingsDocument readDocument() throws IOException {
        byte[] bytes;
        // Reading under the write lock keeps this process from blocking its own replacement.
        synchronized (WRITES) {
            bytes = readBytes();
        }
        if (bytes == null) {
            return null;
        }
        try {
            if (bytes.length > MAX_SETTINGS_BYTES) {
                throw new IOException("Settings file exceeds 16 MiB.");
            }
            return LegacySettingsDocument.parse(objectMapper, bytes);
        } catch (IOException | RuntimeException exception) {
            throw new IOException("Cannot read settings. Check the JSON format and settings version locally.");
        } finally {
            Arrays.fill(bytes, (byte) 0);
        }
    }

    private byte[] readBytes() throws IOException {
        try {
            var attributes = Files.readAttributes(path, BasicFileAttributes.class, NOFOLLOW_LINKS);
            if (!attributes.isRegularFile() || !Files.isDirectory(path.getParent(), NOFOLLOW_LINKS)) {
                throw new IOException("Settings must be a regular file inside the profile directory.");
            }
            if (attributes.size() > MAX_SETTINGS_BYTES) {
                throw new IOException("Settings file exceeds 16 MiB.");
            }
            try (var stream = Files.newInputStream(path, NOFOLLOW_LINKS)) {
                return stream.readNBytes(MAX_SETTINGS_BYTES + 1);
            }
        } catch (NoSuchFileException exception) {
            return null;
        }
    }

    private ApplicationSettings toSettings(LegacySettingsDocument document) throws IOException {
        ObjectNode data = document.settings().deepCopy();
        migrateTerminalFontDefault(data);
        applyScrollbackDefault(data);
        try {
            return objectMapper.treeToValue(data, ApplicationSettings.class);
        } catch (IOException | RuntimeException exception) {
            throw new IOException("Cannot load settings. Check the settings values locally.");
        }
    }

    private static void applyScrollbackDefault(ObjectNode data) {
        if (!data.hasNonNull(SCROLLBACK_SIZE)) data.put(SCROLLBACK_SIZE, TerminalPreferences.DEFAULT_SCROLLBACK_ROWS);
        if (data.get("terminalPreferences") instanceof ObjectNode terminal && !terminal.hasNonNull(SCROLLBACK_SIZE)) {
            terminal.set(SCROLLBACK_SIZE, data.get(SCROLLBACK_SIZE));
        }
    }

    private static void migrateTerminalFontDefault(ObjectNode data) {
        if (!data.path(TERMINAL_FONT_MIGRATED).asBoolean(false)
                && data.get("terminalPreferences") instanceof ObjectNode terminal
                && "Monospaced".equalsIgnoreCase(terminal.path("fontFamily").asText())
                && terminal.path("fontFace").asText("").isBlank()) {
            terminal.put("fontFamily", TerminalPreferences.DEFAULT_FONT_FAMILY);
        }
    }

    private void write(ObjectNode document, boolean migratedDocument) throws IOException {
        document.put(LegacySettingsDocument.VERSION_KEY, LegacySettingsDocument.VERSION);
        if (migratedDocument) {
            document.put(LegacySettingsDocument.MIGRATED_KEY, true);
        }
        Path parent = Files.createDirectories(path.getParent());
        if (!Files.isDirectory(parent, NOFOLLOW_LINKS)) {
            throw new IOException("Settings require a regular profile directory.");
        }
        Path temporary = SettingsFileAccess.createTempFile(parent);
        try {
            if (migratedDocument && (!SettingsFileAccess.privateToCurrentUser(parent)
                    || !SettingsFileAccess.privateToCurrentUser(temporary))) {
                throw new IOException("Replacement settings must have private access.");
            }
            try (var output = Files.newOutputStream(temporary, NOFOLLOW_LINKS)) {
                objectMapper.writerWithDefaultPrettyPrinter().writeValue(output, document);
            }
            if (Files.size(temporary) > MAX_SETTINGS_BYTES) {
                throw new IOException("Settings file exceeds 16 MiB.");
            }
            try (var channel = FileChannel.open(temporary, StandardOpenOption.WRITE, NOFOLLOW_LINKS)) {
                channel.force(true);
            }
            replace(temporary);
        } catch (IOException | RuntimeException failure) {
            // Only the exception type is logged; messages can contain local paths.
            log.warn("Application settings write failed reason=SETTINGS_WRITE_FAILED type={}. "
                    + "The previous settings remain in place.", failure.getClass().getSimpleName());
            IOException reported = new IOException("Cannot replace settings. The previous settings remain in place.");
            try {
                Files.deleteIfExists(temporary);
            } catch (IOException cleanupFailure) {
                reported.addSuppressed(new IOException("A temporary settings file could not be removed."));
            }
            throw reported;
        }
    }

    private void replace(Path temporary) throws IOException {
        for (int attempt = 0; ; attempt++) {
            try {
                replacement.replace(temporary, path);
                return;
            } catch (AccessDeniedException busy) {
                if (attempt == REPLACE_RETRY_DELAYS_MILLIS.length) {
                    throw busy;
                }
                try {
                    Thread.sleep(REPLACE_RETRY_DELAYS_MILLIS[attempt]);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw busy;
                }
            }
        }
    }
}
