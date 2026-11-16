package cz.auderis.audatty.app;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import cz.auderis.audatty.settings.ScopedInputSequences;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.slf4j.LoggerFactory;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class SavedSensitiveSequenceSendTest {
    enum Change { NONE, CANCEL, DURING_UNLOCK, SNIPPET_REMOVED, DURING_RECALL }

    @ParameterizedTest
    @EnumSource(Change.class)
    void revalidatesAndClearsRecalledText(Change change) {
        var live = new AtomicBoolean(true);
        var recalled = new AtomicBoolean();
        var written = new AtomicBoolean();
        char[] value = "fixture secret".toCharArray();
        var choice = new InputSequenceDialog.Choice(new ScopedInputSequences.Effective(
                ScopedInputSequences.Scope.application(), ScopedInputSequences.Entry.sensitive("id", "Name", "vault-id")),
                "Application");
        var catalog = new AtomicReference<>(List.of(choice));
        var logger = (Logger) LoggerFactory.getLogger(SavedSensitiveSequenceSend.class);
        var logs = new ListAppender<ILoggingEvent>();
        logs.start();
        logger.addAppender(logs);
        try {
            var failure = SavedSensitiveSequenceSend.write(() -> live.get() && choice.remainsIn(catalog.get()), () -> {
                if (change == Change.DURING_UNLOCK) live.set(false);
                if (change == Change.SNIPPET_REMOVED) catalog.set(List.of());
                return change != Change.CANCEL;
            }, () -> {
                recalled.set(true);
                if (change == Change.DURING_RECALL) live.set(false);
                return Optional.of(value);
            }, text -> {
                assertThat(text).containsExactly("fixture secret".toCharArray());
                written.set(true);
                return true;
            });
            assertThat(written.get()).isEqualTo(change == Change.NONE);
            assertThat(recalled.get()).isEqualTo(change == Change.NONE || change == Change.DURING_RECALL);
            if (recalled.get()) assertThat(value).containsOnly('\0');
            if (change == Change.NONE) {
                assertThat(failure).isNull();
                assertThat(logs.list).isEmpty();
            } else {
                assertThat(logs.list).extracting(ILoggingEvent::getFormattedMessage).singleElement()
                        .satisfies(message -> assertThat(message).contains(failure.name(), failure.guidance())
                                .doesNotContain("fixture secret"));
            }
        } finally {
            Arrays.fill(value, '\0');
            logger.detachAppender(logs);
            logs.stop();
        }
    }
}
