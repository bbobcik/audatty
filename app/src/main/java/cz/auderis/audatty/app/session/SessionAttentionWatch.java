package cz.auderis.audatty.app.session;

import cz.auderis.audatty.settings.SessionAttentionSettings;

import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

/** A desktop session's one-shot watch. Accessed from its EDT owner. */
public final class SessionAttentionWatch {
    public enum Marker { NONE, PROMINENT, ACKNOWLEDGED }
    public enum Reason { OSC, OUTPUT_RESUMED }
    public record Alert(Reason reason, long quietSeconds, SessionAttentionSettings settings) {}

    private final LongSupplier clock;
    private final Consumer<Alert> alerts;
    private SessionAttentionSettings settings = SessionAttentionSettings.DEFAULTS;
    private boolean armed;
    private boolean foreground;
    private Marker marker = Marker.NONE;
    private long lastOutput;
    private long lastContent;
    private long lastLine;
    private long foregroundSince;
    private int acknowledgementSeconds;
    private Runnable changed = () -> {};
    private Alert latestAlert;

    SessionAttentionWatch(LongSupplier clock, Consumer<Alert> alerts) {
        this.clock = clock;
        this.alerts = alerts;
        reset();
    }

    public boolean armed() { return armed; }
    public Marker marker() { return marker; }
    public Alert latestAlert() { return latestAlert; }

    public void onChanged(Runnable listener) {
        changed = listener;
    }

    public void settings(SessionAttentionSettings value) {
        settings = value;
    }

    public void arm(boolean enabled) {
        armed = enabled;
        if (enabled) marker = Marker.NONE;
        changed.run();
    }

    public void reset() {
        armed = false;
        marker = Marker.NONE;
        lastOutput = lastContent = lastLine = clock.getAsLong();
        changed.run();
    }

    public void foreground(boolean visible) {
        if (foreground == visible) return;
        foreground = visible;
        if (visible && marker != Marker.NONE) {
            marker = Marker.ACKNOWLEDGED;
            foregroundSince = clock.getAsLong();
            changed.run();
        }
    }

    public void keyboardInput() {
        if (marker != Marker.NONE) {
            marker = Marker.NONE;
            changed.run();
        }
    }

    public void tick() {
        if (foreground && marker == Marker.ACKNOWLEDGED
                && clock.getAsLong() - foregroundSince >= TimeUnit.SECONDS.toNanos(acknowledgementSeconds)) {
            keyboardInput();
        }
    }

    void explicitNotification() {
        if (settings.trigger() != SessionAttentionSettings.Trigger.ACTIVITY) fire(Reason.OSC, 0);
    }

    void output(boolean received, boolean changed, boolean newLine) {
        long now = clock.getAsLong();
        long quiet = switch (settings.activity()) {
            case ANY_OUTPUT -> received ? now - lastOutput : 0;
            case CONTENT -> changed ? now - lastContent : 0;
            case NEW_LINES -> newLine ? now - lastLine : 0;
        };
        if (received) lastOutput = now;
        if (changed) lastContent = now;
        if (newLine) lastLine = now;
        if (settings.trigger() != SessionAttentionSettings.Trigger.OSC
                && quiet >= TimeUnit.SECONDS.toNanos(settings.silenceSeconds())) {
            fire(Reason.OUTPUT_RESUMED, TimeUnit.NANOSECONDS.toSeconds(quiet));
        }
    }

    private void fire(Reason reason, long quietSeconds) {
        if (!armed || foreground) return;
        armed = false;
        acknowledgementSeconds = settings.acknowledgementSeconds();
        marker = settings.icon() ? Marker.PROMINENT : Marker.NONE;
        latestAlert = new Alert(reason, quietSeconds, settings);
        changed.run();
        alerts.accept(latestAlert);
    }
}
