package cz.auderis.audatty.app.diagnostics;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import cz.auderis.audatty.settings.OrganizationSettings;
import cz.auderis.audatty.settings.PlatformChoice;
import cz.auderis.audatty.settings.TagDefinition;
import cz.auderis.audatty.settings.TagPlatform;
import java.util.List;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.slf4j.LoggerFactory;

import static org.assertj.core.api.Assertions.assertThat;

class PlatformNoticeTest {
    private static final OrganizationSettings ORGANIZATION = OrganizationSettings.empty()
            .withTag(new TagDefinition("one", "web servers", null, null, new TagPlatform("debian", "12")))
            .withTag(new TagDefinition("two", "Database", null, null, new TagPlatform("alpine", null)));

    @ParameterizedTest
    @CsvSource(delimiter = ';', nullValues = "-", textBlock = """
            # status;     id;     version; tags;     reason;                text
            NONE;         -   ;   -   ;    '';       -   ;                  No platform. Give a tag of this connection a platform to supply platform_ variables.
            RESOLVED;     debian; 12;      one;      -   ;                  Platform: Debian 12 · tag web servers
            RESOLVED;     debian; 12;      one two;  -   ;                  Platform: Debian 12 · tags Database, web servers
            RESOLVED;     debian; 99;      one;      -   ;                  Platform: Debian 99 · tag web servers · the catalog does not know release 99, so only values shared by all supported releases apply
            AMBIGUOUS;    -   ;   -   ;    one two;  PLATFORM_AMBIGUOUS;    Platform: ambiguous · tags Database, web servers. Remove one of the named tags, or assign one platform tag directly to the profile.
            UNRECOGNIZED; gentoo; -   ;    two;      PLATFORM_UNRECOGNIZED; Platform: unrecognized · tag Database. Choose a platform for the named tag, or update Audatty.
            """)
    void describesAChoiceAndLogsOnlyItsReason(PlatformChoice.Status status, String id, String version, String tags,
                                             String reason, String text) {
        var platform = id == null ? null : new TagPlatform(id, version);
        var choice = new PlatformChoice(status, platform, tags.isEmpty() ? List.of() : List.of(tags.split(" ")));
        var logger = (Logger) LoggerFactory.getLogger(PlatformNoticeTest.class);
        var events = new ListAppender<ILoggingEvent>();
        events.start();
        logger.addAppender(events);
        try {
            var notice = PlatformNotice.describe(choice, ORGANIZATION);
            notice.report(logger);

            assertThat(notice.text()).isEqualTo(text);
            assertThat(notice.reason()).isEqualTo(reason);
            assertThat(events.list).extracting(ILoggingEvent::getFormattedMessage).isEqualTo(reason == null ? List.of()
                    : List.of("Resolve platform failed reason=" + reason + ". " + notice.recovery()));
            assertThat(events.list).extracting(ILoggingEvent::getFormattedMessage)
                    .noneMatch(message -> message.contains("web servers") || message.contains("Database"));
        } finally {
            logger.detachAppender(events);
        }
    }
}
