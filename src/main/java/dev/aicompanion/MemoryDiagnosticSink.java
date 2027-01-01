package dev.aicompanion;

import java.time.Clock;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** In-memory diagnostic sink for tests: no game directory, no executor, rows kept as written JSON lines. */
public final class MemoryDiagnosticSink extends DiagnosticSinkBase {
    private final List<String> lines = new CopyOnWriteArrayList<>();

    public MemoryDiagnosticSink() { this(Clock.systemUTC()); }

    public MemoryDiagnosticSink(Clock clock) { super(clock); }

    @Override protected void append(String line) { lines.add(redactor.maskJsonLine(line)); }

    public List<String> lines() { return List.copyOf(lines); }

    public void clear() { lines.clear(); }
}
