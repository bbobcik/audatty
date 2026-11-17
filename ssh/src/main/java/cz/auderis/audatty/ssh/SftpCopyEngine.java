package cz.auderis.audatty.ssh;

import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.security.DigestInputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import static cz.auderis.audatty.ssh.SftpCopyJob.*;
import static cz.auderis.audatty.ssh.SftpCopyPlan.*;
import static cz.auderis.audatty.ssh.SftpFileEntry.Kind;

final class SftpCopyEngine {
    private final SftpFileSystem.Factory filesystems;

    SftpCopyEngine(SftpFileSystem.Factory filesystems) {
        this.filesystems = filesystems;
    }

    Result copy(SftpCopyPlan plan, Map<Integer, Approval> approvals, BooleanSupplier current,
                SftpTransferTask cancellation, Consumer<Progress> progress) {
        var outcomes = new ArrayList<ItemResult>();
        var blocked = new HashSet<String>();
        var directories = new HashMap<String, Version>();
        Reason warning = null;
        long knownTotal = 0;
        for (Item item : plan.items()) {
            if (item.kind() == Kind.REGULAR && item.disposition() != Disposition.SKIP) {
                if (item.size() < 0 || Long.MAX_VALUE - knownTotal < item.size()) {
                    knownTotal = -1;
                    break;
                }
                knownTotal += item.size();
            }
        }
        var tally = new Tally(knownTotal, progress);
        try (var from = cancellation.interruptible(() -> filesystems.open(plan.sourceDirectory().endpoint()));
             var to = cancellation.interruptible(() -> filesystems.open(plan.destinationDirectory().endpoint()))) {
            var reserved = new HashSet<String>();
            for (var item : plan.items()) reserved.add(to.nameKey(item.destination()));
            directories.put(plan.destinationDirectory().path(), plan.destinationRoot());
            for (var item : plan.items()) {
                ItemResult result;
                try {
                    checkCurrent(current, cancellation);
                    if (item.disposition() == Disposition.SKIP) {
                        result = result(item, Status.SKIPPED, item.reason());
                    } else if (blocked.stream().anyMatch(path -> to.inside(path, to.parent(item.destination())))) {
                        result = result(item, Status.FAILED, Reason.DESTINATION_CHANGED);
                    } else {
                        checkDirectory(from, plan.sourceDirectory().path(), plan.sourceRoot());
                        checkDirectory(to, plan.destinationDirectory().path(), plan.destinationRoot());
                        String parent = to.parent(item.destination());
                        checkDirectory(to, parent, directories.get(parent));
                        result = copyItem(item, approvals.get(item.id()), from, to, directories, reserved,
                                current, cancellation, tally);
                    }
                } catch (CancellationException cancelled) {
                    result = result(item, Status.CANCELLED, current.getAsBoolean() ? Reason.CANCELLED : Reason.UNAVAILABLE);
                } catch (IOException | UnsupportedOperationException failure) {
                    Reason reason = reason(failure);
                    boolean review = reason == Reason.SOURCE_CHANGED || reason == Reason.DESTINATION_CHANGED;
                    result = result(item, review ? Status.REVIEW_REQUIRED
                            : cancellation.cancelled() && reason != Reason.CLEANUP_FAILED ? Status.CANCELLED : Status.FAILED,
                            reason);
                }
                if (item.kind() == Kind.DIRECTORY && result.status() != Status.COPIED) {
                    blocked.add(item.destination());
                }
                outcomes.add(result);
                tally.finished(item.id());
            }
        } catch (IOException | CancellationException failure) {
            warning = Reason.UNAVAILABLE;
            for (int index = outcomes.size(); index < plan.items().size(); index++) {
                outcomes.add(result(plan.items().get(index),
                        cancellation.cancelled() ? Status.CANCELLED : Status.FAILED, Reason.UNAVAILABLE));
            }
        }
        return new Result(outcomes, warning);
    }

    private static ItemResult copyItem(Item item, Approval approval, SftpFileSystem from, SftpFileSystem to,
                                       Map<String, Version> directories, Set<String> reserved, BooleanSupplier current,
                                       SftpTransferTask cancellation, Tally tally) throws IOException {
        String destination = item.destination();
        if (item.kind() == Kind.DIRECTORY) {
            checkDirectory(from, item.source(), item.sourceVersion());
            if (item.disposition() == Disposition.CREATE) {
                checkCurrent(current, cancellation);
                cancellation.interruptible(() -> { to.createDirectory(destination); return null; });
            }
            checkDirectory(to, destination, item.destinationVersion());
            directories.put(destination, to.stat(destination));
            return result(item, Status.COPIED, null);
        }

        Decision decision = approval == null ? Decision.SKIP : approval.decision();
        if (item.disposition() == Disposition.CONFLICT && decision == Decision.SKIP) {
            return result(item, Status.SKIPPED, Reason.USER_SKIP);
        }
        boolean replace = item.disposition() == Disposition.CONFLICT && decision == Decision.REPLACE;
        String target = item.disposition() == Disposition.CONFLICT && decision == Decision.KEEP_BOTH
                ? unusedName(to, destination, reserved) : destination;
        Proof proof = approval == null ? null : approval.proof();
        Version expected = replace ? item.destinationVersion() : null;
        verifiedVersion(from, item.source(), item.sourceVersion(), Reason.SOURCE_CHANGED);
        verifiedVersion(to, target, expected, Reason.DESTINATION_CHANGED);
        checkCurrent(current, cancellation);

        boolean published = false;
        try (var staged = to.stage(target, replace)) {
            var digest = SftpContentFingerprint.newDigest();
            long written;
            try (var input = new DigestInputStream(cancellation.interruptible(() -> from.openRead(item.source())), digest);
                 var output = cancellation.interruptible(staged::open)) {
                written = SftpTransferEngine.copyBytes(input, output, cancellation, bytes -> tally.bytes(item.id(), bytes));
            }
            tally.transferred += written;
            verifiedVersion(from, item.source(), item.sourceVersion(), Reason.SOURCE_CHANGED);
            if (item.size() >= 0 && item.size() != written) throw new SftpStagedFile.Failure(Reason.SOURCE_CHANGED);
            if (proof != null && !HexFormat.of().formatHex(digest.digest()).equals(proof.sourceSha256())) {
                throw new SftpStagedFile.Failure(Reason.SOURCE_CHANGED);
            }
            if (replace) staged.preserve(expected.access());
            checkDirectory(to, to.parent(target), directories.get(to.parent(target)));
            verifiedVersion(to, target, expected, Reason.DESTINATION_CHANGED);
            if (replace && proof != null) {
                byte[] latest = SftpContentFingerprint.readLimited(to, target);
                if (!SftpContentFingerprint.sha256(latest).equals(proof.destinationSha256())) {
                    throw new SftpStagedFile.Failure(Reason.DESTINATION_CHANGED);
                }
            }
            staged.publish(() -> checkCurrent(current, cancellation));
            published = true;
        } catch (FileAlreadyExistsException collision) {
            throw new SftpStagedFile.Failure(Reason.DESTINATION_CHANGED, collision);
        } catch (IOException failure) {
            if (published && reason(failure) == Reason.CLEANUP_FAILED) {
                return result(item, Status.COPIED, Reason.CLEANUP_FAILED);
            }
            throw failure;
        }
        return result(item, Status.COPIED, null);
    }

    private static void checkDirectory(SftpFileSystem fs, String directory, Version expected) throws IOException {
        fs.checkDirectory(directory);
        if (expected != null && expected.identity() != null
                && !Objects.equals(expected.identity(), fs.stat(directory).identity())) {
            throw new SftpStagedFile.Failure(Reason.DESTINATION_CHANGED);
        }
    }

    private static void verifiedVersion(SftpFileSystem fs, String path, Version expected, Reason changed)
            throws IOException {
        if (!Objects.equals(expected, fs.stat(path))) throw new SftpStagedFile.Failure(changed);
    }

    private static String unusedName(SftpFileSystem fs, String expected, Set<String> reserved) throws IOException {
        String name = fs.name(expected);
        int dot = name.lastIndexOf('.');
        String stem = dot > 0 ? name.substring(0, dot) : name;
        String extension = dot > 0 ? name.substring(dot) : "";
        for (int number = 1; number <= 999; number++) {
            String suffix = number == 1 ? " (copy)" : " (copy " + number + ")";
            String target = fs.child(fs.parent(expected), stem + suffix + extension);
            if (fs.stat(target) == null && reserved.add(fs.nameKey(target))) return target;
        }
        throw new SftpStagedFile.Failure(Reason.NAME_COLLISION);
    }

    private static void checkCurrent(BooleanSupplier current, SftpTransferTask cancellation) {
        cancellation.checkCancelled();
        if (!current.getAsBoolean()) throw new CancellationException("Copy endpoint disconnected");
    }

    private static Reason reason(Throwable problem) {
        if (problem instanceof SftpStagedFile.Failure failure) return failure.reason;
        for (Throwable suppressed : problem.getSuppressed()) {
            if (reason(suppressed) == Reason.CLEANUP_FAILED) return Reason.CLEANUP_FAILED;
        }
        return Reason.COPY_FAILED;
    }

    private static ItemResult result(Item item, Status status, Reason reason) {
        return new ItemResult(item.id(), status, reason);
    }

    private static final class Tally {
        final long total;
        final Consumer<Progress> listener;
        long transferred;
        int complete;

        Tally(long total, Consumer<Progress> listener) {
            this.total = total;
            this.listener = listener;
        }

        void bytes(int item, long bytes) {
            listener.accept(new Progress(item, complete, transferred + bytes, total));
        }

        void finished(int item) {
            complete++;
            bytes(item, 0);
        }
    }
}
