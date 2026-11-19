package cz.auderis.audatty.app.snippets;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

/** Discovers, reads, and exports source templates within one Audatty profile. */
public final class SnippetLibrary {
    private static final String RESOURCES = "/cz/auderis/audatty/app/gui/editor/snippets/";
    private static final Pattern ID = Pattern.compile("[a-z][a-z0-9]*(?:-[a-z0-9]+)*");
    private static final Pattern WINDOWS_RESERVED = Pattern.compile("con|prn|aux|nul|(?:com|lpt)[1-9]");
    private static final Set<String> GENERIC_TYPES = Set.of("none", "variables");

    public enum Source { LOCAL, BUILT_IN }

    public record Key(SnippetShell shell, String id) {
        public Key {
            Objects.requireNonNull(shell);
            if (!validId(id)) throw new IllegalArgumentException("Use a portable lowercase snippet ID.");
        }
    }

    public record Entry(Key key, String name, String description, String type, Source source, Path localFile,
                        boolean hasBuiltIn, SnippetFailure issue) {
        @Override public String toString() { return name; }
    }

    public record Template(Key key, String name, String description, String type, String body,
                           Map<String, String> assets, Path localFile, Path sourcePath, int preambleLines, int headerLines) {
        public Template { assets = Map.copyOf(assets); }

        public SnippetFailure withOriginalLine(SnippetFailure failure) {
            return failure.sourceLine(sourcePath, line -> line <= preambleLines ? line : line + headerLines);
        }

        public Path assetPath(String name) {
            return localFile == null ? Path.of(name) : localFile.resolveSibling(key.id() + ".d").resolve(name);
        }
    }

    public record ExportResult(Path localFile, List<Path> copied, List<Path> skipped) {
        public ExportResult { copied = List.copyOf(copied); skipped = List.copyOf(skipped); }
    }

    private record Packaged(String file, String type, List<String> assets) {}

    private final Path profileDirectory;
    private final Path root;

    public SnippetLibrary(Path profileDirectory) {
        this.profileDirectory = profileDirectory.toAbsolutePath().normalize();
        this.root = this.profileDirectory.resolve("snippets");
    }

    public Path profileDirectory() { return profileDirectory; }

    public List<Entry> list(SnippetShell shell) throws SnippetFailure {
        var index = packagedIndex();
        var keys = new LinkedHashSet<Key>();
        index.keySet().stream().filter(key -> key.shell() == shell).forEach(keys::add);
        var invalidNames = new ArrayList<Entry>();
        Path directory = root.resolve(shell.directory());
        try {
            if (SnippetSourceFiles.present(directory)) {
                SnippetSourceFiles.within(profileDirectory, root);
                try (var paths = Files.list(SnippetSourceFiles.within(root, directory))) {
                    paths.forEach(path -> {
                        String name = path.getFileName().toString();
                        if (name.endsWith(shell.extension())) {
                            String id = name.substring(0, name.length() - shell.extension().length());
                            if (validId(id)) keys.add(new Key(shell, id));
                            else invalidNames.add(new Entry(null, "Invalid local filename", "", "", Source.LOCAL, path, false,
                                    new SnippetFailure("INVALID_SNIPPET_FILENAME", path, 0, "Rename the file to a portable lowercase snippet ID.")));
                        }
                    });
                }
            }
        } catch (IOException | UncheckedIOException | SecurityException unavailable) {
            throw new SnippetFailure("SNIPPET_DIRECTORY_UNAVAILABLE", directory, 0,
                    "Check that the shell directory is readable and stays inside the profile's snippet directory.");
        }

        var entries = new ArrayList<Entry>();
        for (var key : keys) {
            var packaged = index.get(key);
            Path local = localFile(key);
            try {
                var template = load(key, packaged);
                entries.add(new Entry(key, template.name(), template.description(), template.type(),
                        template.localFile() == null ? Source.BUILT_IN : Source.LOCAL, template.localFile(), packaged != null, null));
            } catch (SnippetFailure issue) {
                entries.add(new Entry(key, key.id(), "", "", Source.LOCAL, local, packaged != null, issue));
            }
        }
        entries.addAll(invalidNames);
        return entries.stream().sorted(Comparator.comparing(Entry::name, String.CASE_INSENSITIVE_ORDER)
                .thenComparing(entry -> entry.key() == null ? "" : entry.key().id())).toList();
    }

    public Template load(Key key) throws SnippetFailure { return load(key, packagedIndex().get(key)); }

    public Template loadBuiltIn(Key key) throws SnippetFailure {
        var packaged = requireBuiltIn(key);
        return readTemplate(key, packaged, resource(packaged.file()), null);
    }

    private Template load(Key key, Packaged packaged) throws SnippetFailure {
        Path local = localFile(key);
        try {
            if (SnippetSourceFiles.present(local)) {
                SnippetSourceFiles.within(profileDirectory, root);
                return readTemplate(key, packaged, SnippetSourceFiles.read(root, local), local);
            }
        } catch (SnippetFailure failure) {
            throw failure;
        } catch (IOException | SecurityException failure) {
            throw new SnippetFailure("SNIPPET_SOURCE_UNAVAILABLE", local, 0,
                    "Check that the override is a readable UTF-8 file inside the snippet directory, or move it to restore the built-in version.");
        }
        if (packaged == null) throw new SnippetFailure("SNIPPET_MISSING", local, 0, "Refresh the library and choose an available snippet.");
        return readTemplate(key, packaged, resource(packaged.file()), null);
    }

    private Template readTemplate(Key key, Packaged packaged, String text, Path local) throws SnippetFailure {
        Path path = local == null ? Path.of(packaged.file()) : local;
        var metadata = SnippetMetadata.parse(text.replace('\r', '\n'), key.id(), path);
        boolean validType = packaged == null || GENERIC_TYPES.contains(packaged.type())
                ? GENERIC_TYPES.contains(metadata.type()) : packaged.type().equals(metadata.type());
        if (!validType) throw new SnippetFailure("INVALID_SNIPPET_TYPE", path, 0,
                "Use a supported template type for this snippet and shell. Check a built-in copy for the required type.");

        var assets = new LinkedHashMap<String, String>();
        if (packaged != null) {
            for (String asset : packaged.assets()) {
                Path file = local == null ? null : assetDirectory(key).resolve(asset);
                try {
                    var body = file != null && SnippetSourceFiles.present(file) ? SnippetSourceFiles.read(root, file) : resource(asset);
                    assets.put(asset, body);
                } catch (SnippetFailure failure) {
                    throw failure;
                } catch (IOException | SecurityException failure) {
                    throw new SnippetFailure("SNIPPET_ASSET_UNAVAILABLE", file, 0,
                            "Repair the local helper as a readable UTF-8 file, or move it to use the built-in helper.");
                }
            }
        }
        return new Template(key, metadata.name(), metadata.description(), metadata.type(), metadata.body(), assets, local, path,
                metadata.preambleLines(), metadata.headerLines());
    }

    public ExportResult export(Key key) throws SnippetFailure {
        var packaged = requireBuiltIn(key);
        Path file = localFile(key);
        Path destination = file.getParent();
        var copied = new ArrayList<Path>();
        var skipped = new ArrayList<Path>();
        try {
            ensureDirectory(profileDirectory, root);
            ensureDirectory(root, destination);
            if (!packaged.assets().isEmpty()) ensureDirectory(root, assetDirectory(key));
            for (String asset : packaged.assets()) {
                copyNew(assetDirectory(key).resolve(asset), resource(asset), copied, skipped);
            }
            copyNew(file, resource(packaged.file()), copied, skipped);
            if (skipped.contains(file)) {
                readTemplate(key, packaged, SnippetSourceFiles.read(root, file), file);
            }
        } catch (SnippetFailure failure) {
            throw failure;
        } catch (IOException | SecurityException failure) {
            throw new SnippetFailure("SNIPPET_EXPORT_FAILED", destination, 0,
                    "Check the destination directory and permissions, then copy again to fill in missing files.");
        }
        return new ExportResult(file, copied, skipped);
    }

    private static void ensureDirectory(Path parent, Path directory) throws IOException {
        try {
            Files.createDirectory(directory);
        } catch (FileAlreadyExistsException existing) {
            if (!Files.isDirectory(directory)) throw existing;
        }
        SnippetSourceFiles.within(parent, directory);
    }

    private void copyNew(Path target, String text, List<Path> copied, List<Path> skipped) throws SnippetFailure {
        try {
            var directory = SnippetSourceFiles.within(root, target.getParent());
            var output = directory.resolve(target.getFileName());
            if (SnippetSourceFiles.present(output)) {
                preserve(target, skipped);
                return;
            }
            var staged = Files.createTempFile(directory, ".audatty-copy-", ".tmp");
            try {
                Files.writeString(staged, text, StandardCharsets.UTF_8);
                Files.createLink(output, staged);
                copied.add(target);
            } catch (FileAlreadyExistsException existing) {
                preserve(target, skipped);
            } finally {
                Files.deleteIfExists(staged);
            }
        } catch (IOException | SecurityException | UnsupportedOperationException failure) {
            throw new SnippetFailure("SNIPPET_EXPORT_FAILED", target, 0,
                    "Check that the destination is writable, supports hard links, and has no unusable file. Then copy again.");
        }
    }

    private void preserve(Path target, List<Path> skipped) throws IOException {
        SnippetSourceFiles.read(root, target);
        skipped.add(target);
    }

    private Path localFile(Key key) { return root.resolve(key.shell().directory()).resolve(key.id() + key.shell().extension()); }
    private Path assetDirectory(Key key) { return localFile(key).resolveSibling(key.id() + ".d"); }

    private static boolean validId(String id) {
        return id != null && id.length() <= 64 && ID.matcher(id).matches() && !WINDOWS_RESERVED.matcher(id).matches();
    }

    private static Packaged requireBuiltIn(Key key) throws SnippetFailure {
        var builtin = packagedIndex().get(key);
        if (builtin == null) throw new SnippetFailure("BUILTIN_SNIPPET_MISSING", null, 0, "Choose a bundled snippet for this shell.");
        return builtin;
    }

    private static Map<Key, Packaged> packagedIndex() throws SnippetFailure {
        var results = new LinkedHashMap<Key, Packaged>();
        try {
            for (String line : resource("catalog.index").lines().toList()) {
                String[] cells = line.split(" ");
                if (cells.length < 4) throw new IllegalArgumentException();
                var key = new Key(SnippetShell.valueOf(cells[0]), cells[1]);
                var entry = new Packaged(cells[2], cells[3], List.of(cells).subList(4, cells.length));
                if (results.putIfAbsent(key, entry) != null) throw new IllegalArgumentException();
            }
        } catch (IllegalArgumentException invalid) {
            throw new SnippetFailure("INVALID_BUILTIN_SNIPPET_INDEX", null, 0, "Reinstall Audatty to restore the bundled snippet index.");
        }
        return results;
    }

    private static String resource(String file) throws SnippetFailure {
        try (var stream = SnippetLibrary.class.getResourceAsStream(RESOURCES + file)) {
            if (stream == null) throw new IOException();
            return SnippetSourceFiles.read(stream);
        } catch (IOException failure) {
            throw new SnippetFailure("BUILTIN_SNIPPET_UNAVAILABLE", Path.of(file), 0, "Reinstall Audatty to restore the bundled snippet.");
        }
    }
}
