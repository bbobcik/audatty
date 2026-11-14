package cz.auderis.audatty.settings;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.JsonSerializer;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.fasterxml.jackson.databind.module.SimpleModule;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.AclEntry;
import java.nio.file.attribute.AclEntryFlag;
import java.nio.file.attribute.AclEntryPermission;
import java.nio.file.attribute.AclEntryType;
import java.nio.file.attribute.AclFileAttributeView;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.EnumSet;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIOException;

class LegacyCredentialMigrationTest {
    private static final String SECRET = "synthetic-terminal-credential";
    private static final String TOKEN = "synthetic-mcp-credential";
    private static final String LEGACY = """
            {
              "applicationName": "Fixture",
              "lastPort": 22,
              "sensitiveTextEntries": [{"id":"old-id", "name":"Old label", "text":"synthetic-terminal-credential"}],
              "mcpSettings": {"enabled":true, "port":37701, "authorizationMode":"TOKEN", "accessToken":"synthetic-mcp-credential"},
              "inputSequences": [{"id":"seq", "name":"Ordinary sequence", "text":"uptime"}],
              "extra": {"field":"preserve me"}
            }
            """;

    @TempDir Path temp;

    @Test
    void requiresReviewAndKeepsLabelsSequencesAndUnknownSettings() throws Exception {
        Path profile = Files.createDirectory(temp.resolve("profile"));
        protect(profile);
        Path path = Files.writeString(profile.resolve("settings.json"), LEGACY);
        protect(path);
        var store = store(path);
        var review = store.inspectLegacyCredentials().orElseThrow();

        assertThat(review.sensitiveEntries()).isEqualTo(1);
        assertThat(review.mcpToken()).isTrue();
        assertThat(review.reviewFields()).isEqualTo(1);
        assertThat(review.canMigrate()).isTrue();
        assertThat(store.load().sensitiveTextEntries()).containsExactly(new SensitiveTextEntry("old-id", "Old label"));
        assertThatIOException().isThrownBy(() -> store.save(ApplicationSettings.defaults()))
                .withMessageContaining("Review credential migration");
        assertThat(Files.readString(path)).isEqualTo(LEGACY);

        store.migrateLegacyCredentials(review);
        String result = Files.readString(path);
        assertThat(result).contains("schemaVersion", "credentialMigrationCompleted", "old-id", "Old label", "uptime", "preserve me")
                .doesNotContain(SECRET, TOKEN, "\"accessToken\"", "\"text\" : \"" + SECRET);
        assertThat(SettingsFileAccess.privateToCurrentUser(path)).isTrue();
        assertThat(store(path).inspectLegacyCredentials()).isEmpty();
        assertThatIOException().isThrownBy(() -> store.migrateLegacyCredentials(review));
        assertThatIOException().isThrownBy(() -> store.save(ApplicationSettings.defaults())).withMessageContaining("Restart");
        assertThat(Files.readString(path)).isEqualTo(result);
        try (var files = Files.list(profile)) {
            assertThat(files.toList()).containsExactly(path);
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void holdsMigrationForBackupsOrOtherFieldsMatchingTheLegacyCredential(boolean backup) throws Exception {
        Path profile = Files.createDirectory(temp.resolve("profile"));
        protect(profile);
        String input = backup ? LEGACY : LEGACY.replace("uptime", "run " + SECRET);
        Path path = Files.writeString(profile.resolve("settings.json"), input);
        protect(path);
        if (backup) {
            Files.writeString(profile.resolve("settings.json.bak"), LEGACY);
        }
        var store = store(path);
        var review = store.inspectLegacyCredentials().orElseThrow();
        assertThat(review.backups()).isEqualTo(backup ? 1 : 0);
        assertThat(review.matchingFields()).isEqualTo(backup ? 0 : 1);
        assertThat(review.canMigrate()).isFalse();
        assertThatIOException().isThrownBy(() -> store.migrateLegacyCredentials(review));
        assertThat(Files.readString(path)).isEqualTo(input);
    }

    @Test
    void holdsMigrationWhenAnotherPrincipalCanReadTheProfile() throws Exception {
        Path profile = Files.createDirectory(temp.resolve("profile"));
        Path path = Files.writeString(profile.resolve("settings.json"), LEGACY);
        grantOtherAccess(profile);
        var store = store(path);
        var review = store.inspectLegacyCredentials().orElseThrow();
        assertThat(review.privateAccess()).isFalse();
        assertThatIOException().isThrownBy(() -> store.migrateLegacyCredentials(review));
        assertThat(Files.readString(path)).isEqualTo(LEGACY);
    }

    @Test
    void keepsLegacyBytesAndRemovesPartialReplacementOnWriteFailure() throws Exception {
        Path profile = Files.createDirectory(temp.resolve("profile"));
        protect(profile);
        Path path = Files.writeString(profile.resolve("settings.json"), LEGACY);
        protect(path);
        var mapper = new SettingsJsonMapper();
        mapper.objectMapper().registerModule(new SimpleModule().addSerializer(ObjectNode.class, new JsonSerializer<>() {
            @Override
            public void serialize(ObjectNode value, JsonGenerator generator, SerializerProvider serializers) throws IOException {
                generator.writeStartObject();
                generator.writeStringField("applicationName", "fixture interrupted write");
                generator.flush();
                throw new IOException(TOKEN);
            }
        }));
        var store = new ApplicationSettingsStore(path, mapper);
        var approved = store.inspectLegacyCredentials().orElseThrow();

        assertThatIOException().isThrownBy(() -> store.migrateLegacyCredentials(approved))
                .withMessageContaining("previous settings remain").withNoCause();
        assertThat(Files.readString(path)).isEqualTo(LEGACY);
        try (var files = Files.list(profile)) {
            assertThat(files.toList()).containsExactly(path);
        }
    }

    @Test
    void revalidatesReviewedBytesAndAllowsOnlyOneConcurrentCommit() throws Exception {
        Path profile = Files.createDirectory(temp.resolve("profile"));
        protect(profile);
        Path path = Files.writeString(profile.resolve("settings.json"), LEGACY);
        protect(path);
        var first = store(path);
        var second = store(path);
        var stale = first.inspectLegacyCredentials().orElseThrow();
        Files.writeString(path, "\n", StandardOpenOption.APPEND);
        assertThatIOException().isThrownBy(() -> first.migrateLegacyCredentials(stale));
        assertThat(Files.readString(path)).isEqualTo(LEGACY + "\n");
        var current = first.inspectLegacyCredentials().orElseThrow();

        var begin = new CountDownLatch(1);
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var a = executor.submit(() -> migrate(begin, first, current));
            var b = executor.submit(() -> migrate(begin, second, current));
            begin.countDown();
            assertThat(List.of(a.get(10, TimeUnit.SECONDS), b.get(10, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(true, false);
        }
        assertThat(Files.readString(path)).doesNotContain(SECRET, TOKEN);
    }

    @ParameterizedTest
    @ValueSource(strings = {"trailing", "duplicate", "future"})
    void rejectsAmbiguousDocumentsWithoutExposingThem(String shape) throws Exception {
        Path path = temp.resolve("settings.json");
        String input = switch (shape) {
            case "trailing" -> LEGACY + "{\"accessToken\":\"" + TOKEN + "\"}";
            case "duplicate" -> LEGACY.replace("\"lastPort\": 22", "\"lastPort\": 22, \"lastPort\": 222");
            case "future" -> LEGACY.replace("\"lastPort\": 22", "\"lastPort\": 22, \"schemaVersion\": 500");
            default -> throw new AssertionError(shape);
        };
        Files.writeString(path, input);
        var store = store(path);
        assertThatIOException().isThrownBy(store::inspectLegacyCredentials)
                .withMessage("Cannot read settings. Check the JSON format and settings version locally.").withNoCause();
        assertThatIOException().isThrownBy(() -> store.save(ApplicationSettings.defaults()));
        assertThat(Files.readString(path)).isEqualTo(input);
    }

    private static boolean migrate(CountDownLatch begin, ApplicationSettingsStore store, LegacyCredentialReport current)
            throws InterruptedException {
        begin.await();
        try {
            store.migrateLegacyCredentials(current);
            return true;
        } catch (IOException changed) {
            return false;
        }
    }

    private static ApplicationSettingsStore store(Path path) {
        return new ApplicationSettingsStore(path, new SettingsJsonMapper());
    }

    private static void protect(Path path) throws IOException {
        if (Files.getFileAttributeView(path, PosixFileAttributeView.class) != null) {
            Files.setPosixFilePermissions(path, PosixFilePermissions.fromString(Files.isDirectory(path) ? "rwx------" : "rw-------"));
            return;
        }
        var access = Files.getFileAttributeView(path, AclFileAttributeView.class);
        var acl = AclEntry.newBuilder().setType(AclEntryType.ALLOW).setPrincipal(Files.getOwner(path))
                .setPermissions(EnumSet.allOf(AclEntryPermission.class));
        if (Files.isDirectory(path)) {
            acl.setFlags(AclEntryFlag.FILE_INHERIT, AclEntryFlag.DIRECTORY_INHERIT);
        }
        access.setAcl(List.of(acl.build()));
    }

    private static void grantOtherAccess(Path path) throws IOException {
        if (Files.getFileAttributeView(path, PosixFileAttributeView.class) != null) {
            Files.setPosixFilePermissions(path, PosixFilePermissions.fromString("rwxr-xr-x"));
            return;
        }
        var access = Files.getFileAttributeView(path, AclFileAttributeView.class);
        var entries = new java.util.ArrayList<>(access.getAcl());
        entries.add(AclEntry.newBuilder().setType(AclEntryType.ALLOW)
                .setPermissions(AclEntryPermission.READ_DATA)
                .setPrincipal(path.getFileSystem().getUserPrincipalLookupService().lookupPrincipalByName("Everyone")).build());
        access.setAcl(entries);
    }
}
