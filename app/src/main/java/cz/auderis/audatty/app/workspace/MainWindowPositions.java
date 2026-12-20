package cz.auderis.audatty.app.workspace;

import cz.auderis.audatty.settings.DisplayAppearanceProfile.DisplayId;
import cz.auderis.audatty.settings.SettingsJsonMapper;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/** Local, work-area-relative offsets for the main window on individual displays. */
public final class MainWindowPositions {
    public record Position(DisplayId display, int x, int y) {
        public Position { Objects.requireNonNull(display); }
    }

    public record Document(int version, List<Position> positions, DisplayId lastUsed) {
        public Document {
            positions = List.copyOf(positions);
            var displays = new HashSet<DisplayId>();
            for (var position : positions) {
                if (!displays.add(position.display())) throw new IllegalArgumentException("Duplicate remembered display");
            }
            if (version != 1 || lastUsed != null && !displays.contains(lastUsed)) {
                throw new IllegalArgumentException("Invalid window position document");
            }
        }

        public static Document empty() { return new Document(1, List.of(), null); }

        public Optional<Position> position(DisplayId display) {
            return positions.stream().filter(position -> position.display().equals(display)).findFirst();
        }

        public Document afterMove(Position position) {
            if (position == null) return new Document(version, positions, null);
            var updated = new ArrayList<>(positions);
            updated.removeIf(entry -> entry.display().equals(position.display()));
            updated.add(position);
            return new Document(version, updated, position.display());
        }
    }

    private final WorkspaceMetadataFile<Document> file;

    public MainWindowPositions(Path directory, SettingsJsonMapper mapper) {
        file = new WorkspaceMetadataFile<>(directory.resolve("main-window-display-positions-v1.json"), mapper, Document.class);
    }

    public Document read() throws IOException {
        return file.read().orElseGet(Document::empty);
    }

    public void save(Position position) throws IOException {
        file.locked(() -> {
            var previous = read();
            var next = previous.afterMove(position);
            if (!next.equals(previous)) file.write(next);
        });
    }
}
