package cz.auderis.audatty.app.gui.session;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.slf4j.LoggerFactory;

import javax.sound.sampled.AudioFileFormat;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.LineUnavailableException;
import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class TimeoutWarningSoundTest {
    @TempDir Path profile;

    enum SoundFile { ABSENT, INVALID, WAV }

    @ParameterizedTest
    @CsvSource({
            "ABSENT, false, bundled, 0, ''",
            "WAV, false, profile, 0, ''",
            "INVALID, false, bundled, 0, TIMEOUT_CUSTOM_SOUND_UNAVAILABLE",
            "ABSENT, true, bundled, 1, TIMEOUT_SOUND_UNAVAILABLE",
            "INVALID, true, bundled, 1, TIMEOUT_CUSTOM_SOUND_UNAVAILABLE TIMEOUT_SOUND_UNAVAILABLE"
    })
    void playsOneAlertOnTheWorkerAndFallsBackWhenNeeded(SoundFile file, boolean deviceUnavailable,
                                                       String expectedSource, int expectedBeeps, String reasons) throws Exception {
        Path wave = profile.resolve("timeout-warning.wav");
        switch (file) {
            case WAV -> {
                var format = new AudioFormat(8_000, 16, 1, true, false);
                try (var audio = new AudioInputStream(new ByteArrayInputStream(new byte[16]), format, 8)) {
                    AudioSystem.write(audio, AudioFileFormat.Type.WAVE, wave.toFile());
                }
            }
            case INVALID -> Files.writeString(wave, "bad sound");
            case ABSENT -> { }
        }
        var dispatch = new ArrayDeque<Runnable>();
        var decoded = new ArrayList<String>();
        var beeps = new AtomicInteger();
        String profileSource = wave.toUri().toURL().toExternalForm();
        var sound = new TimeoutWarningSound(profile, dispatch::addLast, source -> {
            try (var audio = AudioSystem.getAudioInputStream(source)) {
                boolean fromProfile = source.toExternalForm().equals(profileSource);
                assertThat(audio.getFormat().getSampleRate()).isEqualTo(fromProfile ? 8_000 : 11_025);
                decoded.add(fromProfile ? "profile" : "bundled");
                if (deviceUnavailable) throw new LineUnavailableException("private-fixture-device");
            }
        }, beeps::incrementAndGet);
        var logger = (Logger) LoggerFactory.getLogger(TimeoutWarningSound.class);
        var captured = new ListAppender<ILoggingEvent>();
        captured.start();
        logger.addAppender(captured);
        try {
            sound.play();
            sound.play();
            assertThat(dispatch).hasSize(1);
            assertThat(decoded).isEmpty();
            assertThat(beeps).hasValue(0);

            dispatch.removeFirst().run();

            assertThat(decoded).containsExactly(expectedSource);
            assertThat(beeps).hasValue(expectedBeeps);
            var messages = captured.list.stream().map(ILoggingEvent::getFormattedMessage).toList();
            assertThat(messages).allSatisfy(message -> assertThat(message).doesNotContain("private-fixture-device"));
            if (reasons.isEmpty()) {
                assertThat(messages).isEmpty();
            } else {
                String[] expectedReasons = reasons.split(" ");
                assertThat(messages).hasSameSizeAs(expectedReasons);
                for (int index = 0; index < expectedReasons.length; index++) {
                    String reason = expectedReasons[index];
                    assertThat(messages.get(index)).contains("reason=" + reason + ".", reason.equals("TIMEOUT_SOUND_UNAVAILABLE")
                            ? "system beep" : "Replace or remove timeout-warning.wav");
                }
            }
            sound.play();
            assertThat(dispatch).hasSize(1);
        } finally {
            logger.detachAppender(captured);
            captured.stop();
        }
    }
}
