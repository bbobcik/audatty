package cz.auderis.audatty.app.workspace;

import cz.auderis.audatty.settings.SettingsJsonMapper;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

public final class WorkspaceProfiles {
    public record Document(int version, List<WorkspaceProfile> profiles, List<UUID> recent) {
        public Document {
            profiles = List.copyOf(profiles);
            recent = List.copyOf(recent);
            var ids = profiles.stream().map(WorkspaceProfile::id).collect(java.util.stream.Collectors.toSet());
            if (version != 1 || ids.size() != profiles.size()
                    || profiles.stream().map(WorkspaceProfile::name).distinct().count() != profiles.size()
                    || recent.stream().distinct().count() != recent.size()
                    || !ids.containsAll(recent)) {
                throw new IllegalArgumentException("Invalid workspace profiles document");
            }
        }

        public List<WorkspaceProfile> startupProfiles() {
            var used = recent.stream().map(id -> profilesById(profiles, id));
            var unused = profiles.stream().filter(profile -> !recent.contains(profile.id()))
                    .sorted(Comparator.comparing(WorkspaceProfile::name, String.CASE_INSENSITIVE_ORDER)
                            .thenComparing(WorkspaceProfile::id));
            return java.util.stream.Stream.concat(used, unused).limit(5).toList();
        }
    }

    public static final class Conflict extends IOException {
        private static final long serialVersionUID = 1L;
    }

    private final WorkspaceMetadataFile<Document> file;
    private final Path home;
    private final SettingsJsonMapper mapper;

    public WorkspaceProfiles(Path home, SettingsJsonMapper mapper) {
        this.home = home;
        this.mapper = mapper;
        file = new WorkspaceMetadataFile<>(home.resolve("workspace-profiles-v1.json"), mapper, Document.class);
    }

    public Document read() throws IOException {
        var persisted = file.read();
        if (persisted.isPresent()) return persisted.get();
        file.locked(() -> {
            if (file.read().isEmpty()) file.write(new Document(1, WorkspaceProfileMigration.read(home, mapper), List.of()));
        });
        return file.read().orElseThrow(() -> new IOException("Missing workspace profiles"));
    }

    public void replace(WorkspaceProfile expected, WorkspaceProfile replacement) throws IOException {
        edit(expected, replacement);
    }

    public void delete(WorkspaceProfile expected) throws IOException {
        edit(expected, null);
    }

    private void edit(WorkspaceProfile expected, WorkspaceProfile replacement) throws IOException {
        read();
        file.locked(() -> {
            var current = file.read().orElseThrow(Conflict::new);
            var id = expected == null ? replacement.id() : expected.id();
            if (!Objects.equals(expected, profilesById(current.profiles(), id))) throw new Conflict();
            var profiles = new ArrayList<>(current.profiles());
            if (replacement == null) {
                profiles.remove(expected);
            } else {
                if (!id.equals(replacement.id()) || profiles.stream().anyMatch(profile ->
                        !profile.id().equals(id) && profile.name().equals(replacement.name()))) throw new Conflict();
                if (expected == null) profiles.add(replacement);
                else profiles.set(profiles.indexOf(expected), replacement);
            }
            var recent = replacement == null ? current.recent().stream().filter(prior -> !id.equals(prior)).toList() : current.recent();
            file.write(new Document(1, profiles, recent));
        });
    }

    public void markOpened(UUID id) throws IOException {
        file.locked(() -> {
            var current = file.read().orElseThrow(Conflict::new);
            if (profilesById(current.profiles(), id) == null) throw new Conflict();
            var recent = new ArrayList<>(current.recent());
            recent.remove(id);
            recent.addFirst(id);
            file.write(new Document(1, current.profiles(), recent));
        });
    }

    private static WorkspaceProfile profilesById(List<WorkspaceProfile> profiles, UUID id) {
        return profiles.stream().filter(profile -> profile.id().equals(id)).findFirst().orElse(null);
    }
}
