package cz.auderis.audatty.ssh;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** A reviewed mutation on one authenticated remote endpoint. */
public final class SftpFileOperation {
    private SftpFileOperation() {}

    public enum Kind { CREATE_DIRECTORY, RENAME, MOVE, DELETE }
    public enum Status { COMPLETED, FAILED, UNKNOWN, UNATTEMPTED }
    public enum Reason {
        STALE, INVALID_SELECTION, INVALID_DESTINATION, DESTINATION_EXISTS, RECURSIVE_REVIEW_REQUIRED,
        DIRECTORY_CHANGED, RENAME_UNAVAILABLE, SERVER_REJECTED, UNAVAILABLE, UNCONFIRMED
    }

    public record Request(Kind kind, SftpLocation directory, List<SftpFileEntry> selection, String argument, boolean recursive) {
        public Request {
            Objects.requireNonNull(kind);
            Objects.requireNonNull(directory);
            selection = List.copyOf(selection);
        }
    }

    public record Item(String source, String destination, SftpFileEntry.Kind entryKind) {}

    public static final class Plan {
        final Object issuer;
        final Map<String, SftpCopyPlan.Version> versions;
        final Map<String, List<String>> children;
        private final Kind kind;
        private final SftpEndpoint.Remote endpoint;
        private final List<Item> items;

        Plan(Object issuer, Kind kind, SftpEndpoint.Remote endpoint, List<Item> items,
             Map<String, SftpCopyPlan.Version> versions, Map<String, List<String>> children) {
            this.issuer = issuer;
            this.kind = kind;
            this.endpoint = endpoint;
            this.items = List.copyOf(items);
            this.versions = Map.copyOf(versions);
            this.children = Map.copyOf(children);
        }

        public Kind kind() { return kind; }
        public SftpEndpoint.Remote endpoint() { return endpoint; }
        public List<Item> items() { return items; }
    }

    public record ItemResult(Item item, Status status, Reason reason) {}

    public record Result(List<ItemResult> items) {
        public Result { items = List.copyOf(items); }
        public int completed() { return (int) items.stream().filter(item -> item.status() == Status.COMPLETED).count(); }
    }

    public static final class Failure extends IOException {
        private static final long serialVersionUID = 1L;
        private final Reason reason;

        Failure(Reason reason) {
            super(reason.name());
            this.reason = reason;
        }

        public Reason reason() { return reason; }
    }
}
