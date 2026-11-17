package cz.auderis.audatty.app.gui.shell;

import javax.swing.Timer;
import java.util.Optional;
import java.util.function.BiConsumer;
import java.util.function.Supplier;

/** Accepts a new display setup after two consecutive samples. All operations run on the EDT. */
public final class DisplaySetupMonitor {
    private final BiConsumer<DisplaySetup, DisplaySetup> changed;
    private final Runnable returned;
    private final Timer timer;
    private final Supplier<DisplaySetup> sampler;
    private DisplaySetup stable;
    private DisplaySetup candidate;
    private boolean unsettled;

    public DisplaySetupMonitor(DisplaySetup initial, BiConsumer<DisplaySetup, DisplaySetup> changed) {
        this(initial, changed, () -> {});
    }

    public DisplaySetupMonitor(DisplaySetup initial, BiConsumer<DisplaySetup, DisplaySetup> changed, Runnable returned) {
        this(initial, changed, returned, () -> DisplaySetup.current().orElse(null));
    }

    public DisplaySetupMonitor(DisplaySetup initial, BiConsumer<DisplaySetup, DisplaySetup> changed, Runnable returned,
                               Supplier<DisplaySetup> sampler) {
        stable = initial;
        this.changed = changed;
        this.returned = returned;
        this.sampler = sampler;
        timer = new Timer(250, null);
    }

    public void start(Runnable captureStableGeometry) {
        timer.addActionListener(event -> {
            if (observe(sampler.get())) captureStableGeometry.run();
        });
        timer.start();
    }

    public void stop() {
        timer.stop();
    }

    public Optional<DisplaySetup> stableSetup() {
        return Optional.ofNullable(stable);
    }

    public boolean settled() {
        return stable != null && !unsettled;
    }

    boolean observe(DisplaySetup sample) {
        if (sample == null) {
            candidate = null;
            unsettled = true;
            return false;
        }
        if (sample.equals(stable)) {
            boolean recover = unsettled;
            candidate = null;
            unsettled = false;
            if (recover) returned.run();
            return !recover;
        }
        unsettled = true;
        if (sample.equals(candidate)) {
            var previous = stable;
            stable = sample;
            candidate = null;
            unsettled = false;
            changed.accept(previous, sample);
        } else {
            candidate = sample;
        }
        return false;
    }
}
