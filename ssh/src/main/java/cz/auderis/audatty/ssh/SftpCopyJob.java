package cz.auderis.audatty.ssh;

import java.util.List;
import java.util.concurrent.CompletionStage;

public record SftpCopyJob(SftpTransferHandle handle, CompletionStage<Result> result) {
    public enum Decision { SKIP, REPLACE, KEEP_BOTH }

    public enum Status { COPIED, SKIPPED, FAILED, CANCELLED, REVIEW_REQUIRED }

    public record Approval(Decision decision, SftpCopyPlan.Proof proof) {}

    public record Progress(int currentItemId, int completedItems, long transferredBytes, long totalBytes) {}

    public record ItemResult(int itemId, Status status, SftpCopyPlan.Reason reason) {}

    public record Result(List<ItemResult> items, SftpCopyPlan.Reason warning) {
        public Result {
            items = List.copyOf(items);
        }

        public Result(List<ItemResult> items) {
            this(items, null);
        }
    }
}
