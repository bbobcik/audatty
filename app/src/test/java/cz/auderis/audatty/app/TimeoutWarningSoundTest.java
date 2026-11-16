package cz.auderis.audatty.app;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.api.io.TempDir;

import javax.sound.sampled.AudioFileFormat;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class TimeoutWarningSoundTest {
    @TempDir Path profile;

    enum SoundFile { ABSENT, INVALID, WAV }

    @ParameterizedTest
    @EnumSource(SoundFile.class)
    void playsOneAlertOnTheWorkerAndFallsBackWhenNeeded(SoundFile file) throws Exception {
        Path wave = profile.resolve("timeout-warning.wav");
        switch (file) {
            case WAV -> {
                var format = new AudioFormat(11_025, 16, 1, true, false);
                try (var audio = new AudioInputStream(new ByteArrayInputStream(new byte[16]), format, 8)) {
                    AudioSystem.write(audio, AudioFileFormat.Type.WAVE, wave.toFile());
                }
            }
            case INVALID -> Files.writeString(wave, "bad sound");
            case ABSENT -> { }
        }
        var dispatch = new ArrayDeque<Runnable>();
        var custom = new AtomicInteger();
        var fallback = new AtomicInteger();
        var sound = new TimeoutWarningSound(profile, dispatch::addLast, path -> {
            try (var audio = AudioSystem.getAudioInputStream(path.toFile())) {
                assertThat(audio.getFormat().getSampleRate()).isEqualTo(11_025);
                custom.incrementAndGet();
            }
        }, fallback::incrementAndGet);
        sound.play();
        sound.play();
        assertThat(dispatch).hasSize(1);
        assertThat(custom.get() + fallback.get()).isZero();
        dispatch.removeFirst().run();
        assertThat(custom).hasValue(file == SoundFile.WAV ? 1 : 0);
        assertThat(fallback).hasValue(file == SoundFile.WAV ? 0 : 1);
        sound.play();
        assertThat(dispatch).hasSize(1);
    }
}
