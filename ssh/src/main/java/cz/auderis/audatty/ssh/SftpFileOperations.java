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
                String destination = checkedChild(filesystem, directory, request.argument());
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
                for (var item : plan.items()) {
                    validateBeforeRequest(filesystem, plan, item);
                    checkCurrent(current);
                    var result = mutate(filesystem, plan.kind(), item);
                    results.add(result);
                    if (result.status() != COMPLETED) break;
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

    private static void validateBeforeRequest(SftpFileSystem fs, Plan plan, Item item) throws IOException {
        if (item.source() != null) {
            fs.checkDirectory(fs.parent(item.source()));
            if (plan.kind() == Kind.DELETE && item.entryKind() == DIRECTORY) {
                fs.checkDirectory(item.source());
                if (!fs.list(item.source()).isEmpty()) throw new Failure(DIRECTORY_CHANGED);
            } else if (!Objects.equals(plan.versions.get(item.source()), fs.stat(item.source()))) {
                throw new Failure(STALE);
            }
        }
        if (item.destination() != null) {
            fs.checkDirectory(fs.parent(item.destination()));
            requireAbsent(fs, item.destination());
        }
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

    static boolean matches(SftpFileEntry entry, SftpCopyPlan.Version version) {
        return version != null && entry.kind() == version.kind()
                && (entry.size() < 0 || version.size() < 0 || entry.size() == version.size())
                && (entry.modifiedTime() == null || version.modified() == null || entry.modifiedTime().equals(version.modified()))
                && (entry.permissions() == null || version.access() == null || version.access().mode() == null
                || entry.permissions().equals(version.access().mode()));
    }

    private static void checkCurrent(BooleanSupplier current) throws Failure {
        if (!current.getAsBoolean() || Thread.currentThread().isInterrupted()) throw new Failure(STALE);
    }

    private static boolean isRename(Kind kind) { return kind == Kind.RENAME || kind == Kind.MOVE; }

    private static void requireAbsent(SftpFileSystem fs, String destination) throws IOException {
        if (fs.stat(destination) != null) throw new Failure(DESTINATION_EXISTS);
    }

    private static String checkedChild(SftpFileSystem fs, String parent, String name) throws IOException {
        if (name == null) throw new Failure(INVALID_DESTINATION);
        try {
            return fs.child(parent, name);
        } catch (IOException | IllegalArgumentException invalid) {
            throw new Failure(INVALID_DESTINATION);
        }
    }

    private static List<String> childPaths(SftpFileSystem fs, String directory) throws IOException {
        var paths = new ArrayList<String>();
        for (var entry : fs.list(directory)) {
            String child = checkedChild(fs, directory, entry.name());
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
                String source = checkedChild(filesystem, directory, selected.name());
                if (!source.equals(selected.path()) || !seen.add(source)) throw new Failure(INVALID_SELECTION);
                var version = capture(source);
                if (!matches(selected, version)) throw new Failure(STALE);
                if (request.kind() == Kind.DELETE) {
                    planDelete(source, version.kind(), request.recursive());
                } else {
                    String leaf = request.kind() == Kind.RENAME ? request.argument() : selected.name();
                    String destination = checkedChild(filesystem, destinationDirectory, leaf);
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
