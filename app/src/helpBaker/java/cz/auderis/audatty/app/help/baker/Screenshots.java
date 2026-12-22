package cz.auderis.audatty.app.help.baker;

import com.fasterxml.jackson.databind.JsonNode;

import javax.imageio.ImageIO;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.TreeMap;

/** Checks that every committed screenshot is described in the catalog, and the reverse. */
final class Screenshots {
    private Screenshots() {}

    /** Returns the alternative text of each screenshot by file name. */
    static Map<String, String> read(Path catalogFile, JsonNode catalog, Path directory) throws IOException {
        var descriptions = new TreeMap<String, String>();
        for (var entry : catalog.path("screenshots")) {
            String file = entry.path("file").asText();
            int line = HelpBaker.lineOf(catalogFile, "\"" + file + "\"");
            if (!file.matches("[a-z0-9-]+\\.png") || !Files.isRegularFile(directory.resolve(file))) {
                throw new HelpSourceException(catalogFile, line, "The screenshot \"" + file + "\" does not exist in img/screens/.");
            }
            if (entry.path("alt").asText().isBlank() || entry.path("version").asText().isBlank()) {
                throw new HelpSourceException(catalogFile, line, "Describe " + file + " in alt, and give the version it shows.");
            }
            if (ImageIO.read(directory.resolve(file).toFile()) == null) {
                throw new HelpSourceException(catalogFile, line, "The screenshot " + file + " is not a readable PNG.");
            }
            descriptions.put(file, entry.path("alt").asText().strip());
        }
        if (Files.isDirectory(directory)) {
            try (var files = Files.list(directory)) {
                for (Path file : files.sorted().toList()) {
                    if (!descriptions.containsKey(file.getFileName().toString())) {
                        throw new HelpSourceException(file, 1, "Describe this screenshot in catalog.json.");
                    }
                }
            }
        }
        return descriptions;
    }
}
