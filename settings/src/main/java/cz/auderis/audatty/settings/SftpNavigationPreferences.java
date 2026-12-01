package cz.auderis.audatty.settings;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

/** Credential-free directory metadata remembered by the SFTP browser. */
public record SftpNavigationPreferences(List<Location> lastLocations, List<Bookmark> bookmarks) {
    public SftpNavigationPreferences {
        lastLocations = lastLocations == null ? List.of() : List.copyOf(lastLocations);
        bookmarks = bookmarks == null ? List.of() : List.copyOf(bookmarks);
    }

    public static SftpNavigationPreferences empty() { return new SftpNavigationPreferences(List.of(), List.of()); }

    public Optional<Location> last(EndpointKey endpoint) {
        return lastLocations.stream().filter(location -> location.endpoint().equals(endpoint)).findFirst();
    }

    public SftpNavigationPreferences remember(Location location) {
        if (last(location.endpoint()).filter(location::equals).isPresent()) return this;
        var updated = new ArrayList<>(lastLocations);
        updated.removeIf(previous -> previous.endpoint().equals(location.endpoint()));
        updated.add(location);
        return new SftpNavigationPreferences(updated, bookmarks);
    }

    public SftpNavigationPreferences withBookmarks(List<Bookmark> bookmarks) {
        return new SftpNavigationPreferences(lastLocations, bookmarks);
    }

    public record EndpointKey(String profileId, String host, int port, String account) {
        public EndpointKey {
            Objects.requireNonNull(profileId);
            host = Objects.requireNonNull(host).toLowerCase(Locale.ROOT);
            Objects.requireNonNull(account);
        }

        public static EndpointKey local() { return new EndpointKey("", "", 0, ""); }
    }

    public record Location(EndpointKey endpoint, String path) {
        public Location {
            Objects.requireNonNull(endpoint);
            if (path == null || path.isBlank() || path.indexOf(0) >= 0) throw new IllegalArgumentException("Invalid SFTP directory");
        }
    }

    public record Bookmark(String name, Location first, Location second) {
        public Bookmark {
            name = Objects.requireNonNull(name).strip();
            if (name.isEmpty()) throw new IllegalArgumentException("Bookmark name is required");
            Objects.requireNonNull(first);
        }

        @Override public String toString() { return name; }
    }
}
