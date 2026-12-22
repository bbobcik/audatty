package cz.auderis.audatty.app.diagnostics;

import cz.auderis.audatty.settings.OrganizationSettings;
import cz.auderis.audatty.settings.PlatformCatalog;
import cz.auderis.audatty.settings.PlatformChoice;
import java.util.stream.Collectors;
import org.slf4j.Logger;

/**
 * What to tell the operator about the platform of a connection.
 *
 * @param text the line to show, with the names of the deciding tags
 * @param reason the diagnostic reason when no platform can apply, otherwise null
 * @param recovery what to do about the reason, otherwise null; it names no tag, so that it can be logged
 */
public record PlatformNotice(PlatformChoice.Status status, String text, String reason, String recovery) {
    public static final PlatformNotice NONE = new PlatformNotice(PlatformChoice.Status.NONE,
            "No platform. Give a tag of this connection a platform to supply platform_ variables.", null, null);

    public static PlatformNotice describe(PlatformChoice choice, OrganizationSettings organization) {
        if (choice.status() == PlatformChoice.Status.NONE) return NONE;
        var names = organization.tags().stream().filter(tag -> choice.tagIds().contains(tag.id()))
                .map(tag -> tag.label()).sorted(String.CASE_INSENSITIVE_ORDER).collect(Collectors.joining(", "));
        var tags = (choice.tagIds().size() == 1 ? "tag " : "tags ") + names;
        return switch (choice.status()) {
            case RESOLVED -> {
                var text = "Platform: " + PlatformCatalog.label(choice.platform()) + " · " + tags;
                if (PlatformCatalog.versionState(choice.platform()) == PlatformCatalog.VersionState.UNKNOWN) {
                    text += " · the catalog does not know release " + choice.platform().version()
                            + ", so only values shared by all supported releases apply";
                }
                yield new PlatformNotice(choice.status(), text, null, null);
            }
            case AMBIGUOUS -> problem(choice.status(), "ambiguous", tags, "PLATFORM_AMBIGUOUS",
                    "Remove one of the named tags, or assign one platform tag directly to the profile.");
            case UNRECOGNIZED -> problem(choice.status(), "unrecognized", tags, "PLATFORM_UNRECOGNIZED",
                    "Choose a platform for the named tag, or update Audatty.");
            case NONE -> NONE;
        };
    }

    /** Records why no platform applies; does nothing otherwise. */
    public void report(Logger logger) {
        if (reason != null) OperationDiagnostics.report(logger, "Resolve platform", reason, recovery);
    }

    private static PlatformNotice problem(PlatformChoice.Status status, String state, String tags, String reason,
                                          String recovery) {
        return new PlatformNotice(status, "Platform: " + state + " · " + tags + ". " + recovery, reason, recovery);
    }
}
