package dev.aicompanion;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.Clock;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/** The rotating JSONL journal in the game directory; writes happen on the given executor and never block a tick. */
public final class FileDiagnosticSink extends DiagnosticSinkBase {
    private static final String LATEST = "companion-latest.jsonl";
    private static final String PREFIX = "companion-";
    private static final String SUFFIX = ".jsonl";
    private static final long FLUSH_SECONDS = 10;
    private final Path directory;
    private final Executor writer;
    private final AtomicLong dropped = new AtomicLong();
    private volatile boolean ioWarning;

    public FileDiagnosticSink(Path directory, Executor writer, Clock clock) {
        super(clock);
        this.directory = directory;
        this.writer = writer;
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
            Files.createDirectories(directory);
            Path latest = directory.resolve(LATEST);
            rotate(latest);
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

    private void rotate(Path latest) throws IOException {
        if (!Files.exists(latest) || Files.size(latest) < MAX_FILE_BYTES) return;
        for (int index = RETAINED_FILES - 1; index >= 1; index--) {
            Path source = index == 1 ? latest : directory.resolve(PREFIX + (index - 1) + SUFFIX);
            if (Files.exists(source)) Files.move(source, directory.resolve(PREFIX + index + SUFFIX), StandardCopyOption.REPLACE_EXISTING);
        }
    }

    @Override public void flush() {
        if (!(writer instanceof ExecutorService service)) return;
        try {
            service.submit(() -> { }).get(FLUSH_SECONDS, TimeUnit.SECONDS);
        } catch (Exception ignored) {
            // A failed or interrupted drain must not fail the game or the test that asked for it.
        }
    }
}
