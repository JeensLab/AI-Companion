package dev.aicompanion;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.Clock;
import java.util.Objects;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.LockSupport;
import java.util.function.Supplier;

/** The rotating JSONL journal in the game directory; writes happen on the given executor and never block a tick. */
public final class FileDiagnosticSink extends DiagnosticSinkBase {
    private static final String LATEST = "companion-latest.jsonl";
    private static final String PREFIX = "companion-";
    private static final String SUFFIX = ".jsonl";
    private static final long FLUSH_SECONDS = 10;
    private static final long FLUSH_RETRY_MILLIS = 10;
    /** Resolved on the first write, so a sink created before the game loader knows its directory does not fail. */
    private final Supplier<Path> directory;
    private final Executor writer;
    private final AtomicLong dropped = new AtomicLong();
    private volatile boolean ioWarning;

    public FileDiagnosticSink(Path directory, Executor writer, Clock clock) {
        this(() -> directory, writer, clock);
    }

    public FileDiagnosticSink(Supplier<Path> directory, Executor writer, Clock clock) {
        super(clock);
        this.directory = Objects.requireNonNull(directory, "directory");
        this.writer = Objects.requireNonNull(writer, "writer");
    }

    @Override protected void append(String line) {
        try {
            writer.execute(() -> write(line));
        } catch (RuntimeException rejected) {
            dropped.incrementAndGet();
        }
    }

    private void write(String line) {
        try {
            Path folder = directory.get();
            Files.createDirectories(folder);
            Path latest = folder.resolve(LATEST);
            rotate(folder, latest);
            long skipped = dropped.getAndSet(0);
            if (skipped > 0) Files.writeString(latest, "{\"event\":\"diagnostic_overflow\",\"dropped\":" + skipped + "}\n",
                    StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            Files.writeString(latest, redactor.maskJsonLine(line) + "\n",
                    StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            ioWarning = false;
        } catch (IOException | RuntimeException error) {
            if (!ioWarning) AICompanionMod.LOGGER.warn("AI Companion diagnostic file could not be written ({})", error.getClass().getSimpleName());
            ioWarning = true;
        }
    }

    private void rotate(Path folder, Path latest) throws IOException {
        if (!Files.exists(latest) || Files.size(latest) < MAX_FILE_BYTES) return;
        for (int index = RETAINED_FILES - 1; index >= 1; index--) {
            Path source = index == 1 ? latest : folder.resolve(PREFIX + (index - 1) + SUFFIX);
            if (Files.exists(source)) Files.move(source, folder.resolve(PREFIX + index + SUFFIX), StandardCopyOption.REPLACE_EXISTING);
        }
    }

    @Override public void flush() {
        if (!(writer instanceof ExecutorService service)) return;
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(FLUSH_SECONDS);
        while (true) {
            long remaining = deadline - System.nanoTime();
            if (remaining <= 0 || Thread.currentThread().isInterrupted()) return;
            try {
                service.submit(() -> { }).get(remaining, TimeUnit.NANOSECONDS);
                return;
            } catch (RejectedExecutionException saturated) {
                // A full queue rejects the marker at once: wait for the writer to drain and try again, as a bounded drain.
                LockSupport.parkNanos(Math.min(remaining, TimeUnit.MILLISECONDS.toNanos(FLUSH_RETRY_MILLIS)));
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                return;
            } catch (Exception ignored) {
                // A failed or timed-out drain must not fail the game or the test that asked for it.
                return;
            }
        }
    }
}
