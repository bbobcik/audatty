package cz.auderis.audatty.app.mcp;

import cz.auderis.audatty.settings.McpAccessPreset;
import cz.auderis.audatty.mcp.api.McpClientIdentity;

import java.util.HashMap;
import java.util.Map;

/** Current desktop policy and revocable permits for work queued against that policy. */
public final class AppMcpProfileAuthority {

    private Map<String, Profile> profiles = Map.of();
    private long resetGeneration;

    synchronized void replaceProfiles(Map<String, Target> targets) {
        Map<String, Profile> next = new HashMap<>();
        targets.forEach((id, target) -> {
            Profile previous = profiles.get(id);
            if (previous != null && previous.target().equals(target)) {
                next.put(id, previous);
                return;
            }
            Object identity = previous != null && previous.target().sameDestination(target) ? previous.identity() : new Object();
            next.put(id, new Profile(id, target, identity));
        });
        profiles = Map.copyOf(next);
    }

    synchronized Profile visibleProfile(String profileId) {
        Profile profile = profiles.get(profileId);
        return profile != null && profile.target().preset().exposesProfile() ? profile : null;
    }

    synchronized Profile currentProfile(String profileId) {
        return profiles.get(profileId);
    }

    synchronized Permit permit(Profile profile, McpClientIdentity client) {
        if (client == null || !client.allowsControl() || profile == null || profiles.get(profile.id()) != profile || !profile.target().preset().allowsControl()) {
            return null;
        }
        return new Permit(this, profile, resetGeneration, client);
    }

    synchronized void reset() {
        resetGeneration++;
    }

    private synchronized boolean permits(Permit permit) {
        return permit.client().allowsControl() && resetGeneration == permit.generation() && profiles.get(permit.profile().id()) == permit.profile();
    }

    public record Target(String sourceId, String host, int port, String username, McpAccessPreset preset) {
        Target(String host, int port, String username, McpAccessPreset preset) {
            this("internal", host, port, username, preset);
        }
        boolean matches(String host, int port, String username) {
            return this.host.equals(host) && this.port == port && this.username.equals(username);
        }

        boolean sameDestination(Target target) {
            return sourceId.equals(target.sourceId) && matches(target.host, target.port, target.username);
        }
    }

    record Profile(String id, Target target, Object identity) { }

    record Permit(AppMcpProfileAuthority owner, Profile profile, long generation, McpClientIdentity client) {
        boolean isCurrent() {
            return owner.permits(this);
        }
    }
}
