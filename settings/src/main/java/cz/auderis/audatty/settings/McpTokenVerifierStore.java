package cz.auderis.audatty.settings;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.AclEntry;
import java.nio.file.attribute.AclEntryPermission;
import java.nio.file.attribute.AclEntryType;
import java.nio.file.attribute.AclFileAttributeView;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;

import static java.nio.file.LinkOption.NOFOLLOW_LINKS;
import static java.nio.file.StandardCopyOption.ATOMIC_MOVE;
import static java.nio.file.StandardCopyOption.REPLACE_EXISTING;
import static java.nio.file.StandardOpenOption.WRITE;

/** Owns the profile-local verifier file. It accepts only the fixed-size verifier format. */
public final class McpTokenVerifierStore {
    public static final int LENGTH = 65;
    public static final byte VERSION = 1;
    private final Path file;

    McpTokenVerifierStore(Path profileDirectory) {
        file = profileDirectory.resolve("mcp-token-verifier.dat");
    }

    public byte[] load() throws IOException {
        BasicFileAttributes attributes;
        try {
            attributes = Files.readAttributes(file, BasicFileAttributes.class, NOFOLLOW_LINKS);
        } catch (NoSuchFileException missing) {
            return null;
        }
        if (!attributes.isRegularFile() || attributes.size() != LENGTH || !SettingsFileAccess.privateToCurrentUser(file)) {
            throw new IOException("MCP token verifier is invalid or lacks private access.");
        }
        try (var input = Files.newInputStream(file, NOFOLLOW_LINKS)) {
            byte[] data = input.readNBytes(LENGTH + 1);
            if (data.length == LENGTH && data[0] == VERSION) return data;
            Arrays.fill(data, (byte) 0);
            throw new IOException("MCP token verifier format is invalid.");
        }
    }

    public void save(byte[] data) throws IOException {
        if (data.length != LENGTH || data[0] != VERSION) throw new IllegalArgumentException("Invalid verifier format");
        var parent = file.getParent();
        if (!Files.isDirectory(parent, NOFOLLOW_LINKS)) throw new IOException("Profile directory unavailable.");
        Path candidate = SettingsFileAccess.createTempFile(parent);
        boolean published = false;
        try {
            var acl = Files.getFileAttributeView(candidate, AclFileAttributeView.class, NOFOLLOW_LINKS);
            if (acl != null) {
                acl.setAcl(List.of(AclEntry.newBuilder().setType(AclEntryType.ALLOW).setPrincipal(acl.getOwner())
                        .setPermissions(EnumSet.allOf(AclEntryPermission.class)).build()));
            }
            if (!SettingsFileAccess.privateToCurrentUser(candidate)) throw new IOException("Cannot secure token verifier.");
            try (var output = FileChannel.open(candidate, WRITE, NOFOLLOW_LINKS)) {
                var buffer = ByteBuffer.wrap(data);
                while (buffer.hasRemaining()) output.write(buffer);
                output.force(true);
            }
            Files.move(candidate, file, ATOMIC_MOVE, REPLACE_EXISTING);
            published = true;
        } finally {
            if (!published) Files.deleteIfExists(candidate);
        }
    }

    public void revoke() throws IOException {
        Files.deleteIfExists(file);
    }
}
