package cz.auderis.audatty.app;

import org.slf4j.LoggerFactory;

import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.LineEvent;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.UnsupportedAudioFileException;
import java.awt.Toolkit;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/** Plays a local profile cue without blocking timeout processing on the Swing event thread. */
final class TimeoutWarningSound {
    private static final String FILE_NAME = "timeout-warning.wav";
    private final Path file;
    private final Executor worker;
    private final Playback playback;
    private final Runnable fallback;
    private final AtomicBoolean playing = new AtomicBoolean();

    TimeoutWarningSound(Path profile) {
        this(profile, Thread::startVirtualThread, TimeoutWarningSound::playWave,
                () -> Toolkit.getDefaultToolkit().beep());
    }

    TimeoutWarningSound(Path profile, Executor worker, Playback playback, Runnable fallback) {
        file = profile.resolve(FILE_NAME);
        this.worker = worker;
        this.playback = playback;
        this.fallback = fallback;
    }

    void play() {
        if (playing.compareAndSet(false, true)) worker.execute(this::playOrBeep);
    }

    private void playOrBeep() {
        try {
            if (Files.notExists(file)) {
                fallback.run();
                return;
            }
            try {
                playback.play(file);
            } catch (IOException | UnsupportedAudioFileException | LineUnavailableException | IllegalArgumentException failure) {
                OperationDiagnostics.report(LoggerFactory.getLogger(TimeoutWarningSound.class),
                        "Play timeout warning sound", "TIMEOUT_SOUND_UNAVAILABLE",
                        "The desktop beep was used. Check the WAV format and playback device.");
                fallback.run();
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
        } finally {
            playing.set(false);
        }
    }

    private static void playWave(Path file)
            throws IOException, UnsupportedAudioFileException, LineUnavailableException, InterruptedException {
        try (var samples = AudioSystem.getAudioInputStream(file.toFile()); var clip = AudioSystem.getClip()) {
            clip.open(samples);
            var finished = new CountDownLatch(1);
            clip.addLineListener(event -> {
                if (event.getType() == LineEvent.Type.STOP) finished.countDown();
            });
            clip.start();
            long waitMillis = TimeUnit.MICROSECONDS.toMillis(clip.getMicrosecondLength()) + 2_000;
            if (!finished.await(waitMillis, TimeUnit.MILLISECONDS)) throw new IOException("Warning playback did not finish.");
        }
    }

    @FunctionalInterface
    interface Playback {
        void play(Path file) throws IOException, UnsupportedAudioFileException, LineUnavailableException, InterruptedException;
    }
}
