package cz.auderis.audatty.app.snippets;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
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
    public enum ExistingFiles { KEEP, REPLACE }

    public record Key(SnippetShell shell, String id) {
        public Key {
            Objects.requireNonNull(shell);
            if (!validId(id)) throw new IllegalArgumentException("Use a portable lowercase snippet ID.");
        }
    }

    public record Entry(Key key, String name, String description, String type, SnippetInstallSpec installSpec, Source source, Path localFile,
                        SnippetFailure issue) {
        @Override public String toString() { return name; }
    }

    public record Template(Key key, String name, String description, String type, SnippetInstallSpec installSpec, String body,
                           Map<String, String> assets, Path localFile, Path sourcePath, int preambleLines, int headerLines,
                           Map<String, Source> assetSources) {
        public Template { assets = Map.copyOf(assets); assetSources = Map.copyOf(assetSources); }

        @Override public String toString() { return name; }

        public SnippetFailure withOriginalLine(SnippetFailure failure) {
            return failure.sourceLine(sourcePath, line -> line <= preambleLines ? line : line + headerLines);
        }

        public Path assetPath(String name) {
            return localFile == null ? Path.of(name) : localFile.resolveSibling(key.id() + ".d").resolve(name);
        }
    }

    public record ExportResult(Path directory, List<Path> copied, List<Path> replaced, List<Path> skipped,
                               List<SnippetFailure> failures) {
        public ExportResult {
            copied = List.copyOf(copied);
            replaced = List.copyOf(replaced);
            skipped = List.copyOf(skipped);
            failures = List.copyOf(failures);
        }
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
                            else invalidNames.add(new Entry(null, "Invalid local filename", "", "", SnippetInstallSpec.MANUAL_ONLY, Source.LOCAL, path,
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
                entries.add(new Entry(key, template.name(), template.description(), template.type(), template.installSpec(),
                        template.localFile() == null ? Source.BUILT_IN : Source.LOCAL, template.localFile(), null));
            } catch (SnippetFailure issue) {
                entries.add(new Entry(key, key.id(), "", "", SnippetInstallSpec.MANUAL_ONLY, Source.LOCAL, local, issue));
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
        var assetSources = new LinkedHashMap<String, Source>();
        if (packaged != null) {
            for (String asset : packaged.assets()) {
                Path file = local == null ? null : assetDirectory(key).resolve(asset);
                try {
                    boolean overridden = file != null && SnippetSourceFiles.present(file);
                    var body = overridden ? SnippetSourceFiles.read(root, file) : resource(asset);
                    assets.put(asset, body);
                    assetSources.put(asset, overridden ? Source.LOCAL : Source.BUILT_IN);
                } catch (SnippetFailure failure) {
                    throw failure;
                } catch (IOException | SecurityException failure) {
                    throw new SnippetFailure("SNIPPET_ASSET_UNAVAILABLE", file, 0,
                            "Repair the local helper as a readable UTF-8 file, or move it to use the built-in helper.");
                }
            }
        }
        return new Template(key, metadata.name(), metadata.description(), metadata.type(), metadata.installSpec(), metadata.body(), assets, local, path,
                metadata.preambleLines(), metadata.headerLines(), assetSources);
    }

    public ExportResult exportBuiltIns() throws SnippetFailure {
        return exportBuiltIns(ExistingFiles.KEEP);
    }

    public ExportResult exportBuiltIns(ExistingFiles existingFiles) throws SnippetFailure {
        Objects.requireNonNull(existingFiles);
        var index = packagedIndex();
        ensureDirectory(profileDirectory, root);
        var copied = new ArrayList<Path>();
        var replaced = new ArrayList<Path>();
        var skipped = new ArrayList<Path>();
        var failures = new ArrayList<SnippetFailure>();
        for (var entry : index.entrySet()) {
            var key = entry.getKey();
            var packaged = entry.getValue();
            var file = localFile(key);
            try {
                ensureDirectory(root, file.getParent());
                int previousFailures = failures.size();
                if (!packaged.assets().isEmpty()) {
                    var assets = assetDirectory(key);
                    ensureDirectory(root, assets);
                    for (String asset : packaged.assets()) {
                        try {
                            copyBuiltIn(assets.resolve(asset), asset, existingFiles, copied, replaced, skipped);
                        } catch (SnippetFailure failure) {
                            failures.add(failure);
                        }
                    }
                }
                if (failures.size() == previousFailures) {
                    copyBuiltIn(file, packaged.file(), existingFiles, copied, replaced, skipped);
                }
            } catch (SnippetFailure failure) {
                failures.add(failure);
            }
        }
        return new ExportResult(root, copied, replaced, skipped, failures);
    }

    private static void ensureDirectory(Path parent, Path directory) throws SnippetFailure {
        try {
            try {
                Files.createDirectory(directory);
            } catch (FileAlreadyExistsException existing) {
                if (!Files.isDirectory(directory)) throw existing;
            }
            SnippetSourceFiles.within(parent, directory);
        } catch (IOException | SecurityException failure) {
            throw new SnippetFailure("SNIPPET_EXPORT_FAILED", directory, 0,
                    "Check that this is a writable directory inside the Audatty profile, then copy again.");
        }
    }

    private void copyBuiltIn(Path target, String bundledFile, ExistingFiles existingFiles,
                             List<Path> copied, List<Path> replaced, List<Path> skipped) throws SnippetFailure {
        try {
            var directory = SnippetSourceFiles.within(root, target.getParent());
            var output = directory.resolve(target.getFileName());
            if (existingFiles == ExistingFiles.REPLACE
                    && !directory.equals(root.toRealPath().resolve(root.relativize(target.getParent())))) {
                throw new IOException("Cannot replace through an aliased directory");
            }
            if (existingFiles == ExistingFiles.KEEP && SnippetSourceFiles.present(output)) {
                skipped.add(target);
                return;
            }
            byte[] bytes = resource(bundledFile).getBytes(StandardCharsets.UTF_8);
            if (writeNew(output, bytes)) {
                copied.add(target);
            } else if (existingFiles == ExistingFiles.REPLACE) {
                replaceRegular(output, bytes);
                replaced.add(target);
            } else {
                skipped.add(target);
            }
        } catch (SnippetFailure failure) {
            throw failure;
        } catch (IncompleteCopy failure) {
            throw new SnippetFailure("SNIPPET_EXPORT_FAILED", target, 0,
                    "Check the destination for an incomplete copy and move it aside if present. Then copy again.");
        } catch (IOException | SecurityException failure) {
            throw new SnippetFailure("SNIPPET_EXPORT_FAILED", target, 0,
                    "Check the destination path, permissions and free space, then copy again.");
        }
    }

    private static void replaceRegular(Path output, byte[] bytes) throws IOException {
        var expected = Files.readAttributes(output, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        if (!expected.isRegularFile()) throw new IOException("Cannot replace a link or special file");
        var staged = Files.createTempFile(output.getParent(), ".audatty-snippet-", ".tmp");
        try {
            Files.write(staged, bytes);
            var current = Files.readAttributes(output, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            if (!current.isRegularFile() || !Objects.equals(expected.fileKey(), current.fileKey())
                    || !expected.creationTime().equals(current.creationTime())
                    || !expected.lastModifiedTime().equals(current.lastModifiedTime())
                    || expected.size() != current.size() || !output.getParent().equals(output.getParent().toRealPath())) {
                throw new IOException("Local snippet changed during replacement");
            }
            try {
                Files.move(staged, output, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException unsupported) {
                Files.move(staged, output, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(staged);
        }
    }

    private static boolean writeNew(Path output, byte[] bytes) throws IOException {
        java.io.OutputStream stream;
        try {
            stream = Files.newOutputStream(output, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
        } catch (FileAlreadyExistsException existing) {
            return false;
        }
        Object created = fileKey(output);
        try (stream) {
            stream.write(bytes);
        } catch (IOException | SecurityException interrupted) {
            if (created != null && created.equals(fileKey(output))) {
                try {
                    Files.deleteIfExists(output);
                } catch (IOException | SecurityException cleanupFailed) {
                    throw new IncompleteCopy();
                }
                throw interrupted;
            }
            throw new IncompleteCopy();
        }
        return true;
    }

    private static Object fileKey(Path file) {
        try {
            return Files.readAttributes(file, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS).fileKey();
        } catch (IOException | SecurityException | UnsupportedOperationException unavailable) {
            return null;
        }
    }

    private static final class IncompleteCopy extends IOException {
        private static final long serialVersionUID = 1L;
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
