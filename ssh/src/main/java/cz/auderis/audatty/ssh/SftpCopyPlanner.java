package cz.auderis.audatty.ssh;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import static cz.auderis.audatty.ssh.SftpCopyPlan.*;
import static cz.auderis.audatty.ssh.SftpFileEntry.Kind;

final class SftpCopyPlanner {
    static final int MAX_COMPARE_BYTES = 256 * 1024;
    private final SftpFileSystem.Factory filesystems;

    SftpCopyPlanner(SftpFileSystem.Factory filesystems) {
        this.filesystems = filesystems;
    }

    SftpCopyPlan prepareCopy(SftpLocation source, List<SftpFileEntry> selected, SftpLocation destination) throws IOException {
        try (var from = filesystems.open(source.endpoint()); var to = filesystems.open(destination.endpoint())) {
            from.checkDirectory(source.path());
            to.checkDirectory(destination.path());
            var queue = new ArrayDeque<Pending>();
            for (var file : selected) queue.add(new Pending(file.name(), source.path(), destination.path(), ""));
            var items = new ArrayList<Item>();
            var destinations = new HashSet<String>();
            int id = 0;
            while (!queue.isEmpty()) {
                checkInterrupted();
                var pending = queue.removeFirst();
                var item = observe(++id, pending, from, to, destinations);
                items.add(item);
                if (item.kind() == Kind.DIRECTORY && item.disposition() != Disposition.SKIP) {
                    var children = from.list(item.source());
                    for (var entry : children.reversed()) {
                        queue.addFirst(new Pending(entry.name(), item.source(), item.destination(), item.relativePath()));
                    }
                }
            }
            return new SftpCopyPlan(source, destination, items, to.accessPolicy(destination.path()),
                    from.stat(source.path()), to.stat(destination.path()));
        }
    }

    SftpCopyPlan prepareRetry(SftpCopyPlan plan, Set<Integer> selected) throws IOException {
        try (var from = filesystems.open(plan.sourceDirectory().endpoint());
             var to = filesystems.open(plan.destinationDirectory().endpoint())) {
            from.checkDirectory(plan.sourceDirectory().path());
            to.checkDirectory(plan.destinationDirectory().path());
            var items = new ArrayList<Item>();
            var selectedItems = plan.items().stream().filter(item -> selected.contains(item.id())).toList();
            var destinations = new HashSet<String>();
            var blockedDirectories = new HashSet<String>();
            for (var previous : plan.items()) {
                checkInterrupted();
                if (!selected.contains(previous.id()) && (previous.kind() != Kind.DIRECTORY
                        || selectedItems.stream().noneMatch(item -> item.relativePath().startsWith(previous.relativePath() + "/")))) {
                    continue;
                }
                String parent = to.parent(previous.destination());
                if (blockedDirectories.stream().anyMatch(blocked -> to.inside(blocked, parent))) {
                    items.add(skipped(previous.id(), previous.relativePath(), previous.source(), previous.destination(),
                            previous.kind(), Reason.TYPE_CONFLICT));
                    continue;
                }
                var item = observe(previous.id(), previous.relativePath(), previous.source(), previous.destination(),
                        from, to, destinations);
                if (item.kind() == Kind.DIRECTORY && item.disposition() == Disposition.SKIP) {
                    blockedDirectories.add(item.destination());
                }
                items.add(item);
            }
            return new SftpCopyPlan(plan.sourceDirectory(), plan.destinationDirectory(), items, plan.destinationAccess(),
                    from.stat(plan.sourceDirectory().path()), to.stat(plan.destinationDirectory().path()));
        }
    }

    private static Item observe(int id, Pending item, SftpFileSystem from, SftpFileSystem to,
                                Set<String> destinations) throws IOException {
        String relative = item.parentRelative().isEmpty() ? item.name() : item.parentRelative() + "/" + item.name();
        String source;
        String destination;
        try {
            source = from.child(item.sourceParent(), item.name());
            destination = to.child(item.destinationParent(), item.name());
        } catch (IOException unsafe) {
            return skipped(id, relative, item.sourceParent(), item.destinationParent(), Kind.OTHER, Reason.UNSAFE_NAME);
        }
        return observe(id, relative, source, destination, from, to, destinations);
    }

    private static Item observe(int id, String relative, String source, String destination,
                                SftpFileSystem from, SftpFileSystem to, Set<String> destinations) throws IOException {
        from.checkDirectory(from.parent(source));
        var original = from.stat(source);
        if (original == null) return skipped(id, relative, source, destination, Kind.OTHER, Reason.SOURCE_CHANGED);
        var kind = original.kind();
        if (kind == Kind.SYMLINK || kind == Kind.OTHER) {
            return skipped(id, relative, source, destination, kind, Reason.LINK_OR_SPECIAL);
        }
        if (from.sameNamespace(to) && (to.nameKey(source).equals(to.nameKey(destination))
                || kind == Kind.DIRECTORY && to.inside(to.nameKey(source), to.nameKey(destination)))) {
            return skipped(id, relative, source, destination, kind, Reason.SAME_LOCATION);
        }
        if (!destinations.add(to.nameKey(destination))) {
            return skipped(id, relative, source, destination, kind, Reason.NAME_COLLISION);
        }
        Version current = to.stat(destination);
        if (current != null && current.kind() != kind) {
            return skipped(id, relative, source, destination, kind, Reason.TYPE_CONFLICT);
        }
        if (current != null && from.sameNamespace(to) && to.sameFile(source, destination)) {
            return skipped(id, relative, source, destination, kind, Reason.SAME_LOCATION);
        }
        var disposition = current == null ? Disposition.CREATE
                : kind == Kind.DIRECTORY ? Disposition.MERGE_DIRECTORY : Disposition.CONFLICT;
        return new Item(id, relative, source, destination, kind, original, current, disposition, null);
    }

    Comparison compareCopyItem(SftpCopyPlan plan, int id) {
        var item = plan.items().stream().filter(candidate -> candidate.id() == id).findFirst().orElseThrow();
        if (item.disposition() != Disposition.CONFLICT) return Comparison.unavailable(Reason.UNAVAILABLE);
        if (item.size() > MAX_COMPARE_BYTES || item.destinationVersion().size() > MAX_COMPARE_BYTES) {
            return Comparison.unavailable(Reason.FILE_TOO_LARGE);
        }
        try (var from = filesystems.open(plan.sourceDirectory().endpoint());
             var to = filesystems.open(plan.destinationDirectory().endpoint())) {
            if (!Objects.equals(item.sourceVersion(), from.stat(item.source()))
                    || !Objects.equals(item.destinationVersion(), to.stat(item.destination()))) {
                return Comparison.unavailable(Reason.DESTINATION_CHANGED);
            }
            byte[] source = readLimited(from, item.source());
            byte[] target = readLimited(to, item.destination());
            if (source.length > MAX_COMPARE_BYTES || target.length > MAX_COMPARE_BYTES) {
                return Comparison.unavailable(Reason.FILE_TOO_LARGE);
            }
            if (!Objects.equals(item.sourceVersion(), from.stat(item.source()))
                    || !Objects.equals(item.destinationVersion(), to.stat(item.destination()))) {
                return Comparison.unavailable(Reason.DESTINATION_CHANGED);
            }
            String a = text(source);
            String b = text(target);
            return new Comparison(a, b, new Proof(sha256(source), sha256(target)), null);
        } catch (CharacterCodingException binary) {
            return Comparison.unavailable(Reason.BINARY_FILE);
        } catch (IOException unavailable) {
            return Comparison.unavailable(Reason.UNAVAILABLE);
        }
    }

    static byte[] readLimited(SftpFileSystem fs, String path) throws IOException {
        try (var input = fs.openRead(path)) {
            return input.readNBytes(MAX_COMPARE_BYTES + 1);
        }
    }

    private static String text(byte[] bytes) throws CharacterCodingException {
        for (byte value : bytes) {
            if (value >= 0 && value < 32 && value != '\n' && value != '\r' && value != '\t') {
                throw new CharacterCodingException();
            }
        }
        String text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
        return text.startsWith("\uFEFF") ? text.substring(1) : text;
    }

    static String sha256(byte[] bytes) {
        return HexFormat.of().formatHex(newDigest().digest(bytes));
    }

    static MessageDigest newDigest() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static void checkInterrupted() throws IOException {
        if (Thread.currentThread().isInterrupted()) throw new IOException("Copy preparation was cancelled");
    }

    private static Item skipped(int id, String relative, String source, String target, Kind kind, Reason reason) {
        return new Item(id, relative, source, target, kind, null, null, Disposition.SKIP, reason);
    }

    private record Pending(String name, String sourceParent, String destinationParent, String parentRelative) {}
}
