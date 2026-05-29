package cz.auderis.audatty.app.logging;

import java.util.List;

public record InternalLogBufferSnapshot(
        List<InternalLogRecord> allMessages,
        List<InternalLogRecord> retainedMessages,
        long allMessageBytes,
        long retainedMessageBytes,
        long maxAllMessageBytes,
        long maxRetainedMessageBytes) {

    public InternalLogBufferSnapshot {
        allMessages = List.copyOf(allMessages == null ? List.of() : allMessages);
        retainedMessages = List.copyOf(retainedMessages == null ? List.of() : retainedMessages);
    }

    public List<InternalLogRecord> chronologicalMessages() {
        java.util.ArrayList<InternalLogRecord> result = new java.util.ArrayList<>(retainedMessages.size() + allMessages.size());
        result.addAll(retainedMessages);
        result.addAll(allMessages);
        result.sort(java.util.Comparator.comparing(InternalLogRecord::timestamp));
        return List.copyOf(result);
    }
}
