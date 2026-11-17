package cz.auderis.audatty.settings.inventory;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

class FileInventoryTest {
    private static final Instant LOAD_TIME = Instant.parse("2026-01-02T03:04:05Z");
    private static final String ROW = """
            {"id":"id", "name":"Gateway", "host":"fe80::1%zone", "port":22}
            """;

    @TempDir
    Path directory;

    @Test
    void keepsExactIdsAndCanonicalFacetValues() throws IOException {
        var snapshot = read("""
                {"schemaVersion":1,"profiles":[
                  {"id":"id", "name":"Gateway", "host":"fe80::1%zone", "port":65535, "account":"backup",
                   "metadata":{"inventory.environment":"test","inventory.site":" Zone 3 ",
                               "system.role":["reporting","backup","backup"]}},
                  {"id":"ID", "name":"Gateway", "host":"example.test", "port":1}
                ]}
                """);

        assertThat(snapshot.loadedAt()).isEqualTo(LOAD_TIME);
        assertThat(snapshot.profiles()).extracting(FileInventoryProfile::id).containsExactly("id", "ID");
        var profile = snapshot.profiles().getFirst();
        assertThat(profile.host()).isEqualTo("fe80::1%zone");
        assertThat(profile.account()).isEqualTo("backup");
        assertThat(profile.facets()).containsEntry("inventory.environment", List.of("TEST"))
                .containsEntry("inventory.site", List.of("Zone 3"))
                .containsEntry("system.role", List.of("backup", "reporting"));
        assertThat(snapshot.profiles().getLast().account()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"\"not-an-environment\"", "[\"TEST\"]", "null", "{}, \"system.role\":\"backup\""})
    void preservesUnknownFacetWithoutPublishingRawValue(String value) throws IOException {
        var profile = read("""
                {"schemaVersion":1,"profiles":[
                  {"id":"id", "name":"Gateway", "host":"example.test", "port":22,
                   "metadata":{"inventory.environment":%s,"inventory.site":"Zone 3"}}
                ]}
                """.formatted(value)).profiles().getFirst();

        assertThat(profile.facets()).containsOnlyKeys("inventory.site");
        assertThat(profile.invalidFacets()).contains("inventory.environment");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            '"port":0' | INVALID_ROW
            '"port":65536' | INVALID_ROW
            '"port":22.5' | INVALID_ROW
            '"port":"22"' | INVALID_ROW
            '"port":22,"account":null' | INVALID_ROW
            '"port":22,"account":"test user"' | INVALID_ROW
            '"port":22,"startupCommand":"private raw value"' | UNKNOWN_FIELD
            '"port":22,"metadata":{"password":"private raw value"}' | UNKNOWN_FIELD
            """)
    void rejectsWholeSnapshotForInvalidRow(String portAndExtraFields, FileInventoryException.Reason reason) {
        String secondRow = ROW.replace("\"id\":\"id\"", "\"id\":\"second\"").replace("\"port\":22", portAndExtraFields);
        assertFailure(document(ROW + "," + secondRow), reason, 2);
    }

    @ParameterizedTest
    @ValueSource(strings = {"example.test:22", "user@example.test", "host/name", "[fe80::1]", "fe80::1%"})
    void rejectsInvalidHost(String host) {
        assertFailure(document(ROW.replace("fe80::1%zone", host)), FileInventoryException.Reason.INVALID_ROW, 1);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            '{"schemaVersion":2,"profiles":[]}' | INVALID_SCHEMA
            '{"schemaVersion":1,"profiles":[],"unknown":true}' | UNKNOWN_FIELD
            '{"schemaVersion":1,"schemaVersion":1,"profiles":[]}' | INVALID_JSON
            '{"schemaVersion":1,"profiles":[]} {}' | INVALID_JSON
            '{"schemaVersion":1,"profiles":[private raw value]}' | INVALID_JSON
            """)
    void rejectsInvalidDocument(String contents, FileInventoryException.Reason reason) {
        assertFailure(contents, reason, 0);
    }

    @Test
    void rejectsExactDuplicateId() {
        assertFailure(document(ROW + "," + ROW), FileInventoryException.Reason.DUPLICATE_ID, 2);
    }

    @Test
    void enforcesRowLimitBeforeVisitingIndividualRows() {
        assertFailure(document("null,".repeat(10_000) + "null"), FileInventoryException.Reason.TOO_MANY_ROWS, 0);
    }

    @Test
    void enforcesTheSameInventoryLimitThroughSnapshotAndReader() throws IOException {
        var profiles = IntStream.range(0, 10_001)
                .mapToObj(i -> new FileInventoryProfile("id" + i, "Gateway", "example.test", 22, "", Map.of(), Set.of()))
                .toList();
        String rows = IntStream.range(0, 10_001)
                .mapToObj(i -> "{\"id\":\"id" + i + "\",\"name\":\"Gateway\",\"host\":\"example.test\",\"port\":22}")
                .collect(Collectors.joining(","));
        String admittedRows = rows.substring(0, rows.lastIndexOf(",{"));

        assertThat(new FileInventorySnapshot(LOAD_TIME, profiles.subList(0, 10_000)).profiles()).hasSize(10_000);
        assertThat(read(document(admittedRows)).profiles()).hasSize(10_000);
        assertThatExceptionOfType(IllegalArgumentException.class)
                .isThrownBy(() -> new FileInventorySnapshot(LOAD_TIME, profiles));
        assertThat(document(rows).getBytes(java.nio.charset.StandardCharsets.UTF_8)).hasSizeLessThan(4 * 1024 * 1024);
        assertFailure(document(rows), FileInventoryException.Reason.TOO_MANY_ROWS, 0);
    }

    @Test
    void enforcesReadLimit() {
        assertFailure(" ".repeat(4 * 1024 * 1024 + 1), FileInventoryException.Reason.TOO_LARGE, 0);
    }

    @Test
    void refusesInvalidUtf8() throws IOException {
        Path source = directory.resolve("inventory.json");
        Files.write(source, new byte[] { '{', (byte) 0xff, '}' });
        assertThatExceptionOfType(FileInventoryException.class)
                .isThrownBy(() -> new FileInventoryReader().read(source, LOAD_TIME))
                .satisfies(failure -> assertThat(failure.reason()).isEqualTo(FileInventoryException.Reason.INVALID_JSON));
    }

    @Test
    void refusesNonRegularInputWithoutRevealingPath() {
        assertThatExceptionOfType(FileInventoryException.class)
                .isThrownBy(() -> new FileInventoryReader().read(directory, LOAD_TIME))
                .satisfies(failure -> assertThat(failure.reason()).isEqualTo(FileInventoryException.Reason.SOURCE_UNREADABLE))
                .withMessageNotContaining(directory.toString());
    }

    @Test
    void cacheTracksExactDeclarationAndReplacesLastSuccess() throws IOException {
        var original = read(document(ROW));
        Path source = directory.resolve("inventory.json");
        var cache = new FileInventoryCache(directory.resolve("cache"));
        cache.save("source", source, original);
        Files.delete(source);

        assertThat(cache.load("source", source)).contains(original);
        assertThat(cache.load("Source", source)).isEmpty();
        assertThat(cache.load("source", directory.resolve("other.json"))).isEmpty();

        var empty = new FileInventorySnapshot(LOAD_TIME.plusSeconds(1), List.of());
        cache.save("source", source, empty);
        assertThat(cache.load("source", source)).contains(empty);
        try (var files = Files.list(directory.resolve("cache"))) {
            assertThat(files.toList()).hasSize(1);
        }
    }

    @Test
    void cachePersistsCanonicalDataAndUnknownFacetIdentity() throws IOException {
        var original = read(document(ROW.replace("\"port\":22", """
                "port":22,"metadata":{"inventory.environment":{"password":"private raw value"}}
                """)));
        Path source = directory.resolve("inventory.json");
        Path cacheDirectory = directory.resolve("cache");
        var cache = new FileInventoryCache(cacheDirectory);
        cache.save("source", source, original);

        try (var files = Files.list(cacheDirectory)) {
            assertThat(Files.readString(files.findFirst().orElseThrow())).doesNotContain("private raw value", "password");
        }
        assertThat(cache.load("source", source)).contains(original);
    }

    @Test
    void corruptCacheReportsOnlySafeDiagnostic() throws IOException {
        var original = read(document(ROW));
        Path source = directory.resolve("inventory.json");
        Path cacheDirectory = directory.resolve("cache");
        var cache = new FileInventoryCache(cacheDirectory);
        cache.save("source", source, original);
        try (var files = Files.list(cacheDirectory)) {
            Files.writeString(files.findFirst().orElseThrow(), "private raw value");
        }

        assertThatExceptionOfType(FileInventoryException.class).isThrownBy(() -> cache.load("source", source))
                .satisfies(failure -> assertThat(failure.reason()).isEqualTo(FileInventoryException.Reason.CACHE_UNREADABLE))
                .withMessageNotContaining("private raw value");
    }

    private FileInventorySnapshot read(String contents) throws IOException {
        Path source = Files.writeString(directory.resolve("inventory.json"), contents);
        return new FileInventoryReader().read(source, LOAD_TIME);
    }

    private void assertFailure(String contents, FileInventoryException.Reason reason, int rowNumber) {
        assertThatExceptionOfType(FileInventoryException.class).isThrownBy(() -> read(contents))
                .satisfies(failure -> {
                    assertThat(failure.reason()).isEqualTo(reason);
                    assertThat(failure.rowNumber()).isEqualTo(rowNumber);
                    assertThat(failure).hasNoCause().hasMessageNotContaining("private raw value");
                });
    }

    private static String document(String rows) {
        return "{\"schemaVersion\":1,\"profiles\":[" + rows + "]}";
    }
}
