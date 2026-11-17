package cz.auderis.audatty.ssh;

import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

import static java.nio.file.LinkOption.NOFOLLOW_LINKS;

/** A validated leaf within the existing directory explicitly selected by the operator. */
record SftpDownloadDestination(Path directory, Path target, boolean overwrite, Object directoryIdentity) {
    private static final Set<String> WINDOWS_DEVICES = Set.of("CON", "PRN", "AUX", "NUL", "CONIN$", "CONOUT$");
    private static final Pattern WINDOWS_NUMBERED_DEVICE = Pattern.compile("(?:COM|LPT)[1-9¹²³]");

    static SftpDownloadDestination resolve(Path selectedDirectory, String remoteName, boolean overwrite) throws IOException {
        Path leaf = safeLeaf(selectedDirectory, remoteName);
        Path directory = selectedDirectory.toRealPath();
        Path target = directory.resolve(leaf);
        if (!directory.equals(target.getParent())) {
            throw new IOException("Download filename must stay in the selected directory");
        }
        BasicFileAttributes attributes = Files.readAttributes(directory, BasicFileAttributes.class, NOFOLLOW_LINKS);
        if (!attributes.isDirectory() || attributes.isOther()) {
            throw new IOException("Download destination must be an existing directory");
        }
        var destination = new SftpDownloadDestination(directory, target, overwrite, identity(directory, attributes));
        destination.verifyTarget();
        return destination;
    }

    static void validatePortableLeaf(String name) throws IOException {
        if (name == null || name.isBlank() || name.endsWith(".") || name.endsWith(" ")
                || name.codePoints().anyMatch(c -> Character.isISOControl(c) || "<>:\"/\\|?*".indexOf(c) >= 0)) {
            throw new IOException("Download requires a single platform-safe filename");
        }
        int dot = name.indexOf('.');
        String stem = (dot < 0 ? name : name.substring(0, dot)).stripTrailing().toUpperCase(Locale.ROOT);
        if (WINDOWS_DEVICES.contains(stem) || WINDOWS_NUMBERED_DEVICE.matcher(stem).matches()) {
            throw new IOException("Download filename is reserved on Windows");
        }
    }

    static Path safeLeaf(Path directory, String name) throws IOException {
        validatePortableLeaf(name);
        try {
            Path leaf = directory.getFileSystem().getPath(name);
            if (leaf.getRoot() == null && leaf.getNameCount() == 1 && leaf.toString().equals(name)) {
                return leaf;
            }
        } catch (InvalidPathException invalid) {
            throw new IOException("Download requires a single platform-safe filename", invalid);
        }
        throw new IOException("Download requires a single platform-safe filename");
    }

    void verifyDirectory() throws IOException {
        BasicFileAttributes current = Files.readAttributes(directory, BasicFileAttributes.class, NOFOLLOW_LINKS);
        if (!current.isDirectory() || current.isOther() || !directory.equals(directory.toRealPath())
                || !directoryIdentity.equals(identity(directory, current))) {
            throw new IOException("Download directory changed during transfer");
        }
    }

    void verifyTarget() throws IOException {
        verifyDirectory();
        BasicFileAttributes attributes;
        try {
            attributes = Files.readAttributes(target, BasicFileAttributes.class, NOFOLLOW_LINKS);
        } catch (NoSuchFileException absent) {
            return;
        }
        if (!overwrite) {
            throw new FileAlreadyExistsException(target.toString());
        }
        if (!attributes.isRegularFile() || !target.equals(target.toRealPath())) {
            throw new IOException("Download can replace only a regular file at the selected destination");
        }
    }

    static Object identity(Path path, BasicFileAttributes attributes) throws IOException {
        if (attributes.fileKey() != null) {
            return attributes.fileKey();
        }
        // Windows NIO exposes no file key. NTFS keeps creation time across writes and renames.
        if ("NTFS".equalsIgnoreCase(Files.getFileStore(path).type())) {
            return attributes.creationTime();
        }
        throw new IOException("The download filesystem does not expose file identity");
    }
}
