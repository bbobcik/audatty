package cz.auderis.audatty.app.workspace;

import cz.auderis.audatty.app.launch.LaunchIntent;
import cz.auderis.audatty.settings.SettingsJsonMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/** Reads and atomically replaces validated workspace layout metadata. */
final class WorkspaceLayouts {
    private static final int VERSION = 1;
    private static final int MAX_LAYOUTS = 32;

    private record Document(int version, Map<String, WorkspaceLayout> layouts) { }

    private final Path file;
    private final SettingsJsonMapper mapper;

    WorkspaceLayouts(Path profileDirectory, SettingsJsonMapper mapper) {
        file = profileDirectory.resolve("workspace-layouts-v1.json");
        this.mapper = mapper;
    }

    Map<String, WorkspaceLayout> read() throws IOException {
        byte[] contents;
        try (var input = Files.newInputStream(file)) {
            contents = input.readNBytes(ReviewedWorkspaceFile.MAX_BYTES + 1);
        } catch (NoSuchFileException missing) {
            return Map.of();
        }
        if (contents.length > ReviewedWorkspaceFile.MAX_BYTES) throw new IOException("Workspace layouts exceed 256 KiB");
        Document document = mapper.objectMapper().readerFor(Document.class)
                .with(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).readValue(contents);
        if (document == null || document.version() != VERSION || document.layouts() == null
                || document.layouts().size() > MAX_LAYOUTS
                || document.layouts().entrySet().stream().anyMatch(entry ->
                        !LaunchIntent.Workspace.validName(entry.getKey()) || entry.getValue() == null)) {
            throw new IOException("Invalid workspace layout document");
        }
        return Collections.unmodifiableMap(new LinkedHashMap<>(document.layouts()));
    }

    void save(String name, WorkspaceLayout layout, Optional<WorkspaceLayout> expected) throws IOException {
        if (!LaunchIntent.Workspace.validName(name) || layout == null) throw new IOException("Invalid workspace layout name or value");
        ReviewedWorkspaceFile.whileLocked(file, () -> {
            var layouts = new LinkedHashMap<>(read());
            if (!expected.equals(Optional.ofNullable(layouts.get(name)))) throw new Conflict();
            if (!layouts.containsKey(name) && layouts.size() >= MAX_LAYOUTS) throw new IOException("The workspace layout limit is 32");
            layouts.put(name, layout);
            ReviewedWorkspaceFile.replace(file, mapper.objectMapper().writerWithDefaultPrettyPrinter()
                    .writeValueAsBytes(new Document(VERSION, layouts)));
        });
    }

    static final class Conflict extends IOException {
        private static final long serialVersionUID = 1L;

        Conflict() {
            super("The workspace layout changed during review.");
        }
    }
}
