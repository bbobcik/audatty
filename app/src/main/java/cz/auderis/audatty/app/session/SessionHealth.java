package cz.auderis.audatty.app.session;

import org.slf4j.Logger;

import javax.swing.Timer;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

/** One coordinator's history across successive attempts. Owned by the EDT. */
final class SessionHealth {
    enum End { LOCAL_DISCONNECT, SYSTEM_SLEEP, SESSION_CLOSED, CONNECT_FAILED, WRITE_FAILED,
        TRANSPORT_ERROR, REMOTE_DISCONNECT, IDLE_TIMEOUT, UNKNOWN }

    private final UUID id = UUID.randomUUID();
    private final LongSupplier nanos;
    private final Logger log;
    private final Timer timer = new Timer(300_000, _ -> sample());
    private long number;
    private long started;
    private long connected;
    private boolean live;
    private ShellTraffic traffic;
    private ShellTraffic.Snapshot last;

    SessionHealth(LongSupplier nanos, Logger log) {
        this.nanos = nanos;
        this.log = log;
    }

    void begin(long number, boolean resume, long keepaliveSeconds, ShellTraffic traffic) {
        this.number = number;
        this.traffic = traffic;
        this.started = nanos.getAsLong();
        last = traffic.snapshot();
        live = false;
        log.atInfo().addKeyValue("sshHealthId", id).log("SSH health session={} attempt={} event=START trigger={} keepaliveSeconds={}",
                id, number, resume ? "WAKE" : number == 1 ? "INITIAL" : "RECONNECT", keepaliveSeconds);
    }

    void connected() {
        connected = nanos.getAsLong();
        live = true;
        log.atInfo().addKeyValue("sshHealthId", id).log("SSH health session={} attempt={} event=CONNECTED setupMs={}",
                id, number, TimeUnit.NANOSECONDS.toMillis(connected - started));
        timer.restart();
    }

    void sample() {
        if (!live) return;
        var current = traffic.snapshot();
        if (!current.equals(last)) {
            report("ACTIVITY", null, current);
            last = current;
        }
    }

    void end(End reason) {
        if (traffic == null) return;
        timer.stop();
        report("END", reason, traffic.snapshot());
        traffic = null;
        last = null;
        live = false;
    }

    private void report(String event, End reason, ShellTraffic.Snapshot s) {
        long now = nanos.getAsLong();
        log.atInfo().addKeyValue("sshHealthId", id).log("SSH health session={} attempt={} event={} reason={} elapsedMs={} connectedMs={} "
                        + "reads={} receivedBytes={} lastRead={} writes={} sentBytes={} lastWrite={}",
                id, number, event, reason == null ? "ACTIVE" : reason, TimeUnit.NANOSECONDS.toMillis(now - started),
                live ? TimeUnit.NANOSECONDS.toMillis(now - connected) : 0,
                s.reads(), s.receivedBytes(), s.lastRead(), s.writes(), s.sentBytes(), s.lastWrite());
    }
}
