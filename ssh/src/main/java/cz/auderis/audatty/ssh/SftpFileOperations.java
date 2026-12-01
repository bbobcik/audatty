package cz.auderis.audatty.ssh;

import org.apache.sshd.sftp.common.SftpException;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.BooleanSupplier;

import static cz.auderis.audatty.ssh.SftpFileEntry.Kind.DIRECTORY;
import static cz.auderis.audatty.ssh.SftpFileEntry.Kind.OTHER;
import static cz.auderis.audatty.ssh.SftpFileOperation.*;
import static cz.auderis.audatty.ssh.SftpFileOperation.Reason.*;
import static cz.auderis.audatty.ssh.SftpFileOperation.Status.*;

/** Plans and applies remote directory-entry changes using the copy workflow's verified filesystem. */
final class SftpFileOperations {
    private final SftpFileSystem.Factory filesystems;

    SftpFileOperations(SftpFileSystem.Factory filesystems) { this.filesystems = filesystems; }

    Plan prepare(Request request, BooleanSupplier current) throws IOException {
        checkCurrent(current);
        if (!(request.directory().endpoint() instanceof SftpEndpoint.Remote remote)) throw new Failure(INVALID_SELECTION);
        try (var filesystem = filesystems.open(remote)) {
            var planning = new Planning(filesystem, current);
            String directory = request.directory().path();
            filesystem.checkDirectory(directory);
            planning.capture(directory);
            if (request.kind() == Kind.CREATE_DIRECTORY) {
                if (!request.selection().isEmpty()) throw new Failure(INVALID_SELECTION);
                String destination = checkedChild(directory, request.argument());
                requireAbsent(filesystem, destination);
                planning.items.add(new Item(null, destination, DIRECTORY));
            } else {
                planning.prepareSelection(request, directory);
            }
            checkCurrent(current);
            return new Plan(this, request.kind(), remote, planning.items, planning.versions, planning.children);
        }
    }

    Result perform(Plan plan, BooleanSupplier current) {
        var results = new ArrayList<ItemResult>();
        try {
            checkCurrent(current);
            if (plan.issuer != this) throw new Failure(STALE);
            try (var filesystem = filesystems.open(plan.endpoint())) {
                preflight(filesystem, plan, current);
                var expected = new LinkedHashMap<>(plan.versions);
                for (var item : plan.items()) {
                    validateBeforeRequest(filesystem, plan, item, expected);
                    checkCurrent(current);
                    var result = mutate(filesystem, plan.kind(), item);
                    results.add(result);
                    if (result.status() != COMPLETED) break;
                    if (plan.kind() == Kind.DELETE) rememberOwnDirectoryChange(filesystem, plan, item, expected);
                }
            }
        } catch (IOException failure) {
            if (results.size() < plan.items().size()) {
                Reason reason = failure instanceof Failure typed ? typed.reason() : UNAVAILABLE;
                results.add(new ItemResult(plan.items().get(results.size()), FAILED, reason));
            }
        }
        for (int i = results.size(); i < plan.items().size(); i++) {
            results.add(new ItemResult(plan.items().get(i), UNATTEMPTED, null));
        }
        return new Result(results);
    }

    private static void preflight(SftpFileSystem fs, Plan plan, BooleanSupplier current) throws IOException {
        if (isRename(plan.kind()) && !fs.supportsNoReplaceRename()) throw new Failure(RENAME_UNAVAILABLE);
        for (var entry : plan.versions.entrySet()) {
            checkCurrent(current);
            if (!Objects.equals(fs.stat(entry.getKey()), entry.getValue())) throw new Failure(STALE);
        }
        for (var entry : plan.children.entrySet()) {
            checkCurrent(current);
            if (!childPaths(fs, entry.getKey()).equals(entry.getValue())) throw new Failure(DIRECTORY_CHANGED);
        }
        for (var item : plan.items()) {
            if (item.destination() != null) requireAbsent(fs, item.destination());
        }
    }

    private static void validateBeforeRequest(SftpFileSystem fs, Plan plan, Item item,
                                              Map<String, SftpCopyPlan.Version> expected) throws IOException {
        if (item.source() != null) {
            String parent = fs.parent(item.source());
            fs.checkDirectory(parent);
            if (plan.kind() == Kind.DELETE && plan.children.containsKey(parent)) requireVersion(fs, parent, expected);
            requireVersion(fs, item.source(), expected);
            if (plan.kind() == Kind.DELETE && item.entryKind() == DIRECTORY) {
                fs.checkDirectory(item.source());
                if (!fs.list(item.source()).isEmpty()) throw new Failure(DIRECTORY_CHANGED);
            }
        }
        if (item.destination() != null) {
            fs.checkDirectory(fs.parent(item.destination()));
            requireAbsent(fs, item.destination());
        }
    }

    private static void requireVersion(SftpFileSystem fs, String path, Map<String, SftpCopyPlan.Version> expected)
            throws IOException {
        if (!Objects.equals(expected.get(path), fs.stat(path))) throw new Failure(STALE);
    }

    private static void rememberOwnDirectoryChange(SftpFileSystem fs, Plan plan, Item item,
                                                    Map<String, SftpCopyPlan.Version> expected) throws IOException {
        String parent = fs.parent(item.source());
        if (!plan.children.containsKey(parent)) return;
        var before = expected.get(parent);
        var after = fs.stat(parent);
        if (after == null || before.kind() != after.kind() || !Objects.equals(before.identity(), after.identity())
                || !Objects.equals(before.access(), after.access())) throw new Failure(DIRECTORY_CHANGED);
        expected.put(parent, after);
    }

    private static ItemResult mutate(SftpFileSystem fs, Kind kind, Item item) {
        try {
            switch (kind) {
                case CREATE_DIRECTORY -> fs.createDirectory(item.destination());
                case RENAME, MOVE -> fs.renameNoReplace(item.source(), item.destination());
                case DELETE -> fs.remove(item.source(), item.entryKind());
            }
            return new ItemResult(item, COMPLETED, null);
        } catch (SftpException rejected) {
            int status = rejected.getStatus();
            if (status != org.apache.sshd.sftp.common.SftpConstants.SSH_FX_CONNECTION_LOST
                    && status != org.apache.sshd.sftp.common.SftpConstants.SSH_FX_NO_CONNECTION) {
                return new ItemResult(item, FAILED, SERVER_REJECTED);
            }
            return new ItemResult(item, UNKNOWN, UNCONFIRMED);
        } catch (IOException | java.util.concurrent.CancellationException uncertain) {
            return new ItemResult(item, UNKNOWN, UNCONFIRMED);
        }
    }

    private static void checkCurrent(BooleanSupplier current) throws Failure {
        if (!current.getAsBoolean() || Thread.currentThread().isInterrupted()) throw new Failure(STALE);
    }

    private static boolean isRename(Kind kind) { return kind == Kind.RENAME || kind == Kind.MOVE; }

    private static void requireAbsent(SftpFileSystem fs, String destination) throws IOException {
        if (fs.stat(destination) != null) throw new Failure(DESTINATION_EXISTS);
    }

    private static String checkedChild(String parent, String name) throws Failure {
        if (name == null || name.isEmpty() || name.equals(".") || name.equals("..")
                || name.indexOf('/') >= 0 || name.indexOf('\\') >= 0 || name.indexOf(0) >= 0) {
            throw new Failure(INVALID_DESTINATION);
        }
        return (parent.endsWith("/") ? parent : parent + "/") + name;
    }

    private static List<String> childPaths(SftpFileSystem fs, String directory) throws IOException {
        var paths = new ArrayList<String>();
        for (var entry : fs.list(directory)) {
            String child = checkedChild(directory, entry.name());
            if (!child.equals(entry.path())) throw new Failure(INVALID_SELECTION);
            paths.add(child);
        }
        paths.sort(String::compareTo);
        return List.copyOf(paths);
    }

    private static final class Planning {
        final SftpFileSystem filesystem;
        final BooleanSupplier current;
        final List<Item> items = new ArrayList<>();
        final Map<String, SftpCopyPlan.Version> versions = new LinkedHashMap<>();
        final Map<String, List<String>> children = new LinkedHashMap<>();

        Planning(SftpFileSystem filesystem, BooleanSupplier current) {
            this.filesystem = filesystem;
            this.current = current;
        }

        SftpCopyPlan.Version capture(String path) throws IOException {
            checkCurrent(current);
            var version = filesystem.stat(path);
            if (version == null) throw new Failure(STALE);
            if (version.kind() == OTHER) throw new Failure(INVALID_SELECTION);
            versions.put(path, version);
            return version;
        }

        void prepareSelection(Request request, String directory) throws IOException {
            if (request.selection().isEmpty() || request.kind() == Kind.RENAME && request.selection().size() != 1) {
                throw new Failure(INVALID_SELECTION);
            }
            if (isRename(request.kind()) && !filesystem.supportsNoReplaceRename()) throw new Failure(RENAME_UNAVAILABLE);
            String destinationDirectory = request.kind() == Kind.MOVE ? moveDestination(request.argument(), directory) : directory;
            var seen = new java.util.HashSet<String>();
            for (var selected : request.selection()) {
                String source = checkedChild(directory, selected.name());
                if (!source.equals(selected.path()) || !seen.add(source)) throw new Failure(INVALID_SELECTION);
                var version = capture(source);
                if (!selected.matches(version)) throw new Failure(STALE);
                if (request.kind() == Kind.DELETE) {
                    planDelete(source, version.kind(), request.recursive());
                } else {
                    String leaf = request.kind() == Kind.RENAME ? request.argument() : selected.name();
                    String destination = checkedChild(destinationDirectory, leaf);
                    if (version.kind() == DIRECTORY && filesystem.inside(source, destination)) throw new Failure(INVALID_DESTINATION);
                    requireAbsent(filesystem, destination);
                    items.add(new Item(source, destination, version.kind()));
                }
            }
        }

        private String moveDestination(String requested, String source) throws IOException {
            if (requested == null || requested.isBlank() || requested.indexOf(0) >= 0) throw new Failure(INVALID_DESTINATION);
            String candidate = requested.startsWith("/") ? requested : (source.endsWith("/") ? source : source + "/") + requested;
            String canonical = filesystem.canonicalDirectory(candidate);
            capture(canonical);
            return canonical;
        }

        private void planDelete(String source, SftpFileEntry.Kind kind, boolean recursive) throws IOException {
            var remaining = new ArrayDeque<Visit>();
            remaining.push(new Visit(source, kind, false));
            while (!remaining.isEmpty()) {
                checkCurrent(current);
                var entry = remaining.pop();
                if (entry.kind() != DIRECTORY || entry.leaving()) {
                    items.add(new Item(entry.path(), null, entry.kind()));
                    continue;
                }
                var paths = childPaths(filesystem, entry.path());
                if (!paths.isEmpty() && !recursive) throw new Failure(RECURSIVE_REVIEW_REQUIRED);
                children.put(entry.path(), paths);
                remaining.push(new Visit(entry.path(), DIRECTORY, true));
                for (String child : paths.reversed()) remaining.push(new Visit(child, capture(child).kind(), false));
            }
        }
    }

    private record Visit(String path, SftpFileEntry.Kind kind, boolean leaving) {}
}
