package dev.aicompanion.client;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.TargetDataLine;
import javax.sound.sampled.AudioSystem;
import java.io.ByteArrayOutputStream;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;

/** Captures mono 16 kHz LINEAR16 microphone audio while the push-to-talk key is held. */
public final class MicrophoneRecorder {
    public static final AudioFormat FORMAT = new AudioFormat(16_000, 16, 1, true, false);
    /**
     * Recorded after the key is released: the last word is still being said when the key comes up (30.11: «забудь всё
     * вообще» arrived as «забудь всё»). 300 ms of mono 16 kHz LINEAR16.
     */
    private static final int TAIL_BYTES = 16_000 * 2 * 300 / 1000;
    /** A microphone that has gone quiet for good gives no tail: the phrase ends with what was heard before. */
    private static final long TAIL_WAIT_NANOS = 1_000_000_000L;
    private static AtomicBoolean activeStop;
    private static CompletableFuture<byte[]> activeRecording;

    private MicrophoneRecorder() {
    }

    public static synchronized CompletableFuture<byte[]> start() {
        if (activeRecording != null) return activeRecording;
        AtomicBoolean stop = new AtomicBoolean();
        CompletableFuture<byte[]> result = new CompletableFuture<>();
        activeStop = stop;
        activeRecording = result;
        Thread captureThread = new Thread(() -> capture(result, stop), "aicompanion-microphone");
        captureThread.setDaemon(true);
        captureThread.start();
        return result;
    }

    /** The key is held and the microphone listens; one that did not open is not a recording. */
    static synchronized boolean recording() { return activeRecording != null && !activeRecording.isDone(); }

    /** Ends the held recording; it completes after its tail. A new press may start the next one meanwhile. */
    public static synchronized CompletableFuture<byte[]> stop() {
        if (activeRecording == null) return CompletableFuture.completedFuture(new byte[0]);
        activeStop.set(true);
        CompletableFuture<byte[]> result = activeRecording;
        activeRecording = null;
        activeStop = null;
        return result;
    }

    private static void capture(CompletableFuture<byte[]> result, AtomicBoolean stop) {
        ByteArrayOutputStream audio = new ByteArrayOutputStream();
        TargetDataLine line = null;
        try {
            line = (TargetDataLine) AudioSystem.getLine(new DataLine.Info(TargetDataLine.class, FORMAT));
            line.open(FORMAT);
            line.start();
            record(line, stop, audio);
            result.complete(audio.toByteArray());
        } catch (Exception exception) {
            if (stop.get()) result.complete(audio.toByteArray());
            else result.completeExceptionally(new IllegalStateException("Не удалось открыть микрофон: " + exception.getMessage(), exception));
        } finally {
            if (line != null && line.isOpen()) line.close();
        }
    }

    /** Until {@code stop} and the tail after it; the release is noticed without closing the line, which threw away what it still held. */
    static void record(TargetDataLine line, AtomicBoolean stop, ByteArrayOutputStream audio) throws InterruptedException {
        byte[] buffer = new byte[2048];
        while (!stop.get()) readReady(line, buffer, buffer.length, audio);
        long released = System.nanoTime();
        for (int tail = TAIL_BYTES; tail > 0 && System.nanoTime() - released < TAIL_WAIT_NANOS; ) {
            tail -= readReady(line, buffer, Math.min(buffer.length, tail), audio);
        }
    }

    /** Asks only for what the line already holds: a read of more never returns when the headset is switched off meanwhile. */
    private static int readReady(TargetDataLine line, byte[] buffer, int limit, ByteArrayOutputStream audio) throws InterruptedException {
        int ready = Math.min(line.available(), limit) / FORMAT.getFrameSize() * FORMAT.getFrameSize();
        if (ready <= 0) {
            Thread.sleep(10);
            return 0;
        }
        int count = line.read(buffer, 0, ready);
        audio.write(buffer, 0, count);
        return count;
    }
}
