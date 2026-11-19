package cz.auderis.audatty.app.session;

import cz.auderis.audatty.terminal.core.SudoAskpassSignal;

/** Tracks one private sudo request on one connection attempt. */
final class SessionSudoRequest {
    private volatile String token;
    private volatile java.util.UUID identity;
    private volatile boolean dispatched;
    private volatile java.util.UUID receipt;
    private java.util.UUID uncertaintyReported;
    private boolean ready;

    boolean accept(SudoAskpassSignal signal) {
        if (signal.kind() == SudoAskpassSignal.Kind.CHALLENGE) {
            if (token != null) return false;
            identity = java.util.UUID.randomUUID();
            dispatched = false;
            ready = false;
            token = signal.token();
            return true;
        }
        if (!isCurrent(signal.token())) return false;
        if (signal.kind() == SudoAskpassSignal.Kind.READY) {
            if (ready) return false;
            ready = true;
        }
        if (signal.kind() == SudoAskpassSignal.Kind.RECEIPT) receipt = identity;
        if (signal.kind() == SudoAskpassSignal.Kind.FINISHED || signal.kind() == SudoAskpassSignal.Kind.RECEIPT) token = null;
        return true;
    }

    boolean isCurrent(String candidate) { return token != null && token.equals(candidate); }
    java.util.UUID identity() { return identity; }
    boolean isCurrent(String candidate, java.util.UUID expected) {
        return expected != null && expected.equals(identity) && isCurrent(candidate);
    }
    void markDispatched(java.util.UUID expected) { if (expected != null && expected.equals(identity)) dispatched = true; }
    boolean dispatched() { return dispatched; }
    synchronized boolean reportUncertain(java.util.UUID expected) {
        if (expected == null || expected.equals(receipt) || expected.equals(uncertaintyReported)) return false;
        uncertaintyReported = expected;
        return true;
    }
    String token() { return token; }
    void close() { token = null; ready = false; }
}
