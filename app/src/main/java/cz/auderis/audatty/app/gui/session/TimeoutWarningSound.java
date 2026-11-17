package cz.auderis.audatty.app.gui.session;

import cz.auderis.audatty.app.diagnostics.OperationDiagnostics;

import org.slf4j.LoggerFactory;
import org.slf4j.Logger;

import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.LineEvent;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.UnsupportedAudioFileException;
import java.awt.Toolkit;
import java.io.IOException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/** Plays the timeout warning cue without blocking the Swing event thread. */
public final class TimeoutWarningSound {
    private static final String FILE_NAME = "timeout-warning.wav";
    private static final Logger LOG = LoggerFactory.getLogger(TimeoutWarningSound.class);
    private final Path file;
    private final Executor worker;
    private final Playback playback;
    private final Runnable fallback;
    private final AtomicBoolean playing = new AtomicBoolean();

    public TimeoutWarningSound(Path profile) {
        this(profile, Thread::startVirtualThread, TimeoutWarningSound::playWave,
                () -> Toolkit.getDefaultToolkit().beep());
    }

    TimeoutWarningSound(Path profile, Executor worker, Playback playback, Runnable fallback) {
        file = profile.resolve(FILE_NAME);
        this.worker = worker;
        this.playback = playback;
        this.fallback = fallback;
    }

    public void play() {
        if (playing.compareAndSet(false, true)) worker.execute(this::playOrBeep);
    }

    private void playOrBeep() {
        try {
            if (!playProfileSound()) playBundledSoundOrBeep();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } finally {
            playing.set(false);
        }
    }

    private boolean playProfileSound() throws InterruptedException {
        if (Files.notExists(file)) return false;
        try {
            playback.play(file.toUri().toURL());
            return true;
        } catch (IOException | UnsupportedAudioFileException | LineUnavailableException | IllegalArgumentException failure) {
            OperationDiagnostics.report(LOG, "Play custom timeout warning sound", "TIMEOUT_CUSTOM_SOUND_UNAVAILABLE",
                    "Replace or remove timeout-warning.wav in your Audatty profile. Audatty will try the bundled sound.");
            return false;
        }
    }

    private void playBundledSoundOrBeep() throws InterruptedException {
        try {
            URL bundled = TimeoutWarningSound.class.getResource("/cz/auderis/audatty/app/media/" + FILE_NAME);
            if (bundled == null) throw new IOException("Bundled timeout warning sound is missing.");
            playback.play(bundled);
        } catch (IOException | UnsupportedAudioFileException | LineUnavailableException | IllegalArgumentException failure) {
            OperationDiagnostics.report(LOG, "Play bundled timeout warning sound", "TIMEOUT_SOUND_UNAVAILABLE",
                    "Audatty used the system beep. Check your playback device and reinstall Audatty if the problem persists.");
            fallback.run();
        }
    }

    private static void playWave(URL source)
            throws IOException, UnsupportedAudioFileException, LineUnavailableException, InterruptedException {
        try (var samples = AudioSystem.getAudioInputStream(source); var clip = AudioSystem.getClip()) {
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
        void play(URL source) throws IOException, UnsupportedAudioFileException, LineUnavailableException, InterruptedException;
    }
}
