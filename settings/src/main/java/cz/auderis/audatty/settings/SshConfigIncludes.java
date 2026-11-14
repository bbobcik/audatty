package cz.auderis.audatty.settings;

import cz.auderis.audatty.settings.SshConfigCompatibility.Location;
import cz.auderis.audatty.settings.SshConfigReview.Entry;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Captures a bounded include tree for reuse when resolving the startup aliases. */
final class SshConfigIncludes {
    private static final int MAX_DEPTH = 12;
    private static final int MAX_FILES = 128;
    private static final int MAX_FILE_BYTES = 256 * 1024;
    private static final int MAX_TOTAL_BYTES = 1024 * 1024;
    private static final int MAX_GLOB_ENTRIES = 4096;

    private final Path relativeBase;
    private final Path userHome;
    private final Set<Path> parents = new HashSet<>();
    private int files;
    private int bytes;

    SshConfigIncludes(Path relativeBase, Path userHome) {
        this.relativeBase = relativeBase;
        this.userHome = userHome;
    }

    List<Entry> snapshot(String root, Path rootPath) throws IOException {
        parents.add(rootPath.toRealPath());
        bytes = root.getBytes(StandardCharsets.UTF_8).length;
        return parse(root, "OpenSSH config", 0);
    }

    static String read(Path source) throws IOException {
        if (!Files.readAttributes(source, BasicFileAttributes.class).isRegularFile()) {
            throw new IOException("OpenSSH configuration source must be a regular file");
        }
        try (InputStream input = Files.newInputStream(source)) {
            byte[] content = input.readNBytes(MAX_FILE_BYTES + 1);
            if (content.length > MAX_FILE_BYTES) {
                throw new IOException("OpenSSH configuration source exceeds the startup size limit");
            }
            return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(content)).toString();
        }
    }

    private List<Entry> parse(String text, String source, int depth) {
        final var entries = new ArrayList<Entry>();
        String[] lines = text.split("\\R");
        for (int i = 0; i < lines.length; i++) {
            var directive = SshConfigSyntax.parse(lines[i]);
            if (directive == null) {
                continue;
            }
            var location = new Location(source, i + 1);
            if (directive.valid() && directive.name().equals("include")) {
                entries.add(include(directive, location, depth));
            } else {
                entries.add(new Entry(directive, location, List.of(), null));
            }
        }
        return List.copyOf(entries);
    }

    private Entry include(SshConfigSyntax.Directive directive, Location location, int depth) {
        var included = new ArrayList<List<Entry>>();
        String problem = directive.arguments().isEmpty() ? "missing include path" : null;
        for (String pattern : directive.arguments()) {
            try {
                for (Path file : expand(pattern)) {
                    if (depth >= MAX_DEPTH || files >= MAX_FILES || bytes >= MAX_TOTAL_BYTES) {
                        throw new IOException("include limit reached");
                    }
                    Path real = file.toRealPath();
                    if (!parents.add(real)) {
                        throw new IOException("include cycle");
                    }
                    try {
                        String contents = read(real);
                        bytes += contents.getBytes(StandardCharsets.UTF_8).length;
                        if (bytes > MAX_TOTAL_BYTES) {
                            throw new IOException("include limit reached");
                        }
                        included.add(parse(contents, "Include #" + ++files, depth + 1));
                    } finally {
                        parents.remove(real);
                    }
                }
            } catch (IOException | IllegalArgumentException | SecurityException | UncheckedIOException failure) {
                problem = "one or more include paths could not be safely reviewed";
            }
        }
        return new Entry(directive, location, List.copyOf(included), problem);
    }

    private List<Path> expand(String pattern) throws IOException {
        if (pattern.isBlank() || pattern.contains("${") || pattern.contains("%")
                || (pattern.startsWith("~") && !pattern.startsWith("~/"))) {
            throw new IOException("unsupported include expansion");
        }
        Path base = pattern.startsWith("~/") ? userHome : relativeBase;
        String relative = pattern.startsWith("~/") ? pattern.substring(2) : pattern;
        if (!usesGlob(relative)) {
            Path selected = base.resolve(relative);
            try {
                if (!Files.readAttributes(selected, BasicFileAttributes.class).isRegularFile()) {
                    throw new IOException("include is not a regular file");
                }
                return List.of(selected);
            } catch (NoSuchFileException absent) {
                return List.of();
            }
        }
        int slash = Math.max(relative.lastIndexOf('/'), relative.lastIndexOf('\\'));
        String leaf = relative.substring(slash + 1);
        String directory = relative.substring(0, slash + 1);
        if (usesGlob(directory)) {
            throw new IOException("only a filename glob is supported");
        }
        Path parent = directory.isEmpty() ? base : base.resolve(directory);
        var matcher = FileSystems.getDefault().getPathMatcher("glob:" + leaf);
        try (var entries = Files.list(parent)) {
            List<Path> candidates = entries.limit(MAX_GLOB_ENTRIES + 1L).toList();
            if (candidates.size() > MAX_GLOB_ENTRIES) {
                throw new IOException("glob directory exceeds the scan limit");
            }
            return candidates.stream().filter(file -> matcher.matches(file.getFileName()))
                    .filter(file -> leaf.startsWith(".") || !file.getFileName().toString().startsWith("."))
                    .sorted(Comparator.comparing(file -> file.getFileName().toString())).toList();
        } catch (NoSuchFileException absent) {
            return List.of();
        }
    }

    private static boolean usesGlob(String value) {
        return value.indexOf('*') >= 0 || value.indexOf('?') >= 0 || value.indexOf('[') >= 0;
    }
}
