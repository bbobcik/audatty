package cz.auderis.audatty.app.gui.sftp;

import java.util.List;
import java.util.Optional;

/** The listing associated with the latest directory request on the EDT. */
final class SftpPaneState<P, E> {
    record Listing<P, E>(long generation, P path, List<E> entries) { }

    private long generation;
    private Listing<P, E> listing;

    long invalidate() {
        listing = null;
        return ++generation;
    }

    boolean isCurrent(long request) {
        return generation == request;
    }

    boolean complete(long request, P path, List<E> entries) {
        if (!isCurrent(request)) return false;
        listing = new Listing<>(request, path, List.copyOf(entries));
        return true;
    }

    Optional<Listing<P, E>> current() {
        return Optional.ofNullable(listing);
    }
}
