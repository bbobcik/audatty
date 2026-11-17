package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.shell.DisplaySetup;
import cz.auderis.audatty.settings.SettingsJsonMapper;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

final class AnonymousWorkspaceLayouts {
    record Entry(DisplaySetup setup, WorkspaceArrangement.Shell shell) {
        Entry { Objects.requireNonNull(setup); Objects.requireNonNull(shell); }
    }

    record Document(int version, List<Entry> layouts) {
        Document {
            layouts = List.copyOf(layouts);
            if (version != 1 || layouts.stream().map(Entry::setup).distinct().count() != layouts.size()) {
                throw new IllegalArgumentException("Invalid anonymous workspace layouts");
            }
        }

        Optional<WorkspaceArrangement.Shell> exact(DisplaySetup setup) {
            return layouts.stream().filter(entry -> entry.setup().equals(setup)).map(Entry::shell).findFirst();
        }

        Optional<WorkspaceArrangement.Shell> forStartup(DisplaySetup setup) {
            return exact(setup).or(() -> layouts.isEmpty() ? Optional.empty() : Optional.of(layouts.getFirst().shell()));
        }
    }

    private final WorkspaceMetadataFile<Document> file;

    AnonymousWorkspaceLayouts(Path home, SettingsJsonMapper mapper) {
        file = new WorkspaceMetadataFile<>(home.resolve("anonymous-workspace-layouts-v1.json"), mapper, Document.class);
    }

    Document read() throws IOException {
        return file.read().orElseGet(() -> new Document(1, List.of()));
    }

    void save(DisplaySetup setup, WorkspaceArrangement.Shell shell) throws IOException {
        file.locked(() -> {
            var entries = new ArrayList<>(read().layouts());
            entries.removeIf(entry -> entry.setup().equals(setup));
            entries.addFirst(new Entry(setup, shell));
            file.write(new Document(1, entries));
        });
    }
}
