package cz.auderis.audatty.app.session;

import cz.auderis.audatty.settings.SystemPreferences.WakePolicy;
import lombok.extern.slf4j.Slf4j;

import javax.swing.SwingUtilities;
import javax.swing.Timer;
import java.awt.Desktop;
import java.awt.Window;
import java.awt.desktop.SystemSleepEvent;
import java.awt.desktop.SystemSleepListener;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/** Closes shell transports on suspend and applies the wake policy after the network has had time to settle. */
@Slf4j
public final class SystemSleepCoordinator implements SystemSleepListener {
    public static final String UNAVAILABLE = "System sleep notifications are unavailable on this desktop.";
    private static final String IP_UNAVAILABLE =
            "Could not confirm the same local IP addresses after sleep. Reconnect manually.";
    private static final String IP_CHANGED =
            "Local IP addresses changed during sleep. Reconnect manually.";

    private final Supplier<WakePolicy> policy;
    private final Supplier<List<TerminalSessionCoordinator>> sessions;
    private final Supplier<Set<InetAddress>> addresses;
    private final BooleanSupplier appOpen;
    private final Runnable lockVault;
    private final Timer settleTimer;
    private SleepCycle cycle;
    private long generation;

    private record SleepCycle(Set<InetAddress> addresses,
                              Map<TerminalSessionCoordinator, TerminalSessionCoordinator.SleepSuspension> sessions) {}

    SystemSleepCoordinator(Supplier<WakePolicy> policy, Supplier<List<TerminalSessionCoordinator>> sessions,
                           Supplier<Set<InetAddress>> addresses, BooleanSupplier appOpen, Runnable lockVault) {
        this.policy = policy;
        this.sessions = sessions;
        this.addresses = addresses;
        this.appOpen = appOpen;
        this.lockVault = lockVault;
        settleTimer = new Timer(2_000, _ -> finishWake());
        settleTimer.setRepeats(false);
    }

    public static void install(Window owner, Supplier<WakePolicy> policy, Supplier<List<TerminalSessionCoordinator>> sessions,
                        BooleanSupplier appOpen, Runnable lockVault) {
        if (!isSupported()) {
            log.info(UNAVAILABLE);
            return;
        }
        var desktop = Desktop.getDesktop();
        var listener = new SystemSleepCoordinator(policy, sessions, SystemSleepCoordinator::localAddresses, appOpen, lockVault);
        try {
            desktop.addAppEventListener(listener);
        } catch (UnsupportedOperationException | SecurityException failure) {
            log.warn("System sleep notifications could not be registered. Disconnect SSH sessions before sleeping this machine.");
            return;
        }
        owner.addWindowListener(new WindowAdapter() {
            @Override public void windowClosed(WindowEvent event) {
                listener.settleTimer.stop();
                listener.cycle = null;
                listener.generation++;
                desktop.removeAppEventListener(listener);
            }
        });
        log.info("System sleep notifications registered");
    }

    public static boolean isSupported() {
        return Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.APP_EVENT_SYSTEM_SLEEP);
    }

    @Override public void systemAboutToSleep(SystemSleepEvent event) { onEdt(this::suspend); }

    @Override public void systemAwoke(SystemSleepEvent event) {
        onEdt(() -> {
            if (cycle != null && !settleTimer.isRunning()) settleTimer.start();
        });
    }

    void suspend() {
        if (!appOpen.getAsBoolean()) return;
        lockVault.run();
        settleTimer.stop();
        if (cycle != null) return;
        generation++;
        var active = sessions.get();
        if (active.isEmpty()) return;
        var snapshot = addresses.get();
        var suspended = new LinkedHashMap<TerminalSessionCoordinator, TerminalSessionCoordinator.SleepSuspension>();
        for (var session : active) {
            var suspension = session.suspendForSleep();
            if (suspension != null) suspended.put(session, suspension);
        }
        cycle = new SleepCycle(snapshot, suspended);
        log.info("System sleep interrupted shell transports count={}", suspended.size());
    }

    void finishWake() {
        var suspended = cycle;
        cycle = null;
        if (suspended == null || !appOpen.getAsBoolean() || suspended.sessions().isEmpty()) return;
        long observedGeneration = generation;
        BooleanSupplier wakeStillCurrent = () -> observedGeneration == generation && appOpen.getAsBoolean();
        WakePolicy wakePolicy = policy.get();
        if (wakePolicy == WakePolicy.REMAIN_DISCONNECTED) {
            log.info("System wake left shell sessions disconnected by preference");
            return;
        }
        String skip = wakePolicy == WakePolicy.IF_IP_UNCHANGED
                ? addressChange(suspended.addresses(), addresses.get()) : null;
        if (skip != null) {
            log.info("System wake reconnect skipped. {}", skip);
            suspended.sessions().forEach((session, ticket) -> session.reportWakeSkipped(ticket, wakeStillCurrent, skip));
        } else {
            suspended.sessions().forEach((session, ticket) -> session.resumeAfterSleep(ticket, wakeStillCurrent));
        }
    }

    private static String addressChange(Set<InetAddress> before, Set<InetAddress> after) {
        if (before.isEmpty() || after.isEmpty()) return IP_UNAVAILABLE;
        return before.equals(after) ? null : IP_CHANGED;
    }

    private static Set<InetAddress> localAddresses() {
        var result = new HashSet<InetAddress>();
        try (var interfaces = NetworkInterface.networkInterfaces()) {
            for (var network : interfaces.toList()) {
                if (network.isUp() && !network.isLoopback()) {
                    network.inetAddresses().filter(ip -> !ip.isLinkLocalAddress() && !ip.isLoopbackAddress()
                            && !ip.isAnyLocalAddress() && !ip.isMulticastAddress()).forEach(result::add);
                }
            }
            return Set.copyOf(result);
        } catch (SocketException failure) {
            log.debug("Could not enumerate local interface addresses");
            return Set.of();
        }
    }

    private static void onEdt(Runnable task) {
        if (SwingUtilities.isEventDispatchThread()) task.run();
        else SwingUtilities.invokeLater(task);
    }
}
