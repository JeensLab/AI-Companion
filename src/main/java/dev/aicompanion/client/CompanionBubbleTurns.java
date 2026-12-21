package dev.aicompanion.client;

import java.util.ArrayList;
import java.util.List;

/**
 * Which of his lines the bubble above him shows, and for how long. A line with a voice stays while it sounds; without one, or once
 * the sound is over or cut, as long as its length takes to read, counted from the first show. A warning goes over everything; of the
 * replies the sounding one, else the oldest, as the voice queue plays them; the «хм» of thinking only when there is nothing else.
 * Time is the client's ticks. No client classes here: the server's GameTest checks it. Client thread only.
 */
public final class CompanionBubbleTurns<T> {
    public enum Kind { REPLY, WARNING, FILLER }
    private enum Voice { WAITING, SOUNDING, SILENT }

    /** Ticks: the shortest and the longest reading time; the longest is also how long a shown line waits for its voice. */
    public static final int MIN = 40, MAX = 160;
    /** The bubble's lower edge and the two ends of the tail's base, in its own units (down is positive). */
    public static final float BOTTOM = 8, TAIL_TOP = -1, TAIL_BOTTOM = 6;
    private static final int KEPT = 4;

    public static final class Line<T> {
        private final Kind kind;
        private final String trace, spoken;
        private final int length;
        private final T payload;
        private Voice voice;
        private long shownAt = -1;

        private Line(Kind kind, String trace, String spoken, int length, T payload, Voice voice) {
            this.kind = kind; this.trace = trace; this.spoken = spoken; this.length = length; this.payload = payload; this.voice = voice;
        }

        public T payload() { return payload; }
    }

    private final List<Line<T>> lines = new ArrayList<>();

    /** A new line; {@code voiced}: its sound is still to come or going on, and {@link #ended} will be called for it. */
    public Line<T> add(Kind kind, String trace, String spoken, int length, T payload, boolean voiced) {
        if (kind == Kind.WARNING) lines.removeIf(line -> line.kind == Kind.WARNING);
        if (kind != Kind.FILLER) lines.removeIf(line -> line.kind == Kind.FILLER);
        var added = new Line<>(kind, trace, spoken, length, payload, voiced ? Voice.WAITING : Voice.SILENT);
        lines.add(added);
        // Too many: the oldest one with no voice to come goes. A voice waited for or sounding ends by itself.
        if (lines.size() > KEPT) for (int i = 0; i < lines.size() - 1; i++) {
            if (lines.get(i).voice == Voice.SILENT) { lines.remove(i); break; }
        }
        return added;
    }

    /** The sound of this reply or warning is about to start: the oldest one still waiting for it. */
    public void sounding(String trace, String spoken) {
        for (var line : lines) if (line.voice == Voice.WAITING && line.trace.equals(trace) && line.spoken.equals(spoken)) {
            line.voice = Voice.SOUNDING;
            return;
        }
    }

    /** Its voice is over, was cut or never came. */
    public void ended(Line<T> line) { line.voice = Voice.SILENT; }

    /** The line to show now, or null. */
    public Line<T> current(long now) {
        lines.removeIf(line -> line.voice == Voice.SILENT && !live(line, now));
        var next = pick(now);
        if (next == null) return null;
        if (next.shownAt < 0) next.shownAt = now;
        // A reply read and followed by a newer one must not come back once that one goes.
        if (next.kind == Kind.REPLY) lines.subList(0, lines.indexOf(next))
                .removeIf(line -> line.kind == Kind.REPLY && line.voice == Voice.SILENT && line.shownAt >= 0);
        return next;
    }

    private Line<T> pick(long now) {
        for (var line : lines) if (line.kind == Kind.WARNING && live(line, now)) return line;
        for (var line : lines) if (line.kind == Kind.REPLY && line.voice == Voice.SOUNDING) return line;
        Line<T> read = null;
        for (var line : lines) {
            if (line.kind != Kind.REPLY || !live(line, now)) continue;
            // With no voice and read for two seconds, it gives way to the next one.
            if (line.voice != Voice.SILENT || line.shownAt < 0 || now - line.shownAt < MIN) return line;
            read = line;
        }
        if (read != null) return read;
        for (var line : lines) if (line.kind == Kind.FILLER && live(line, now)) return line;
        return null;
    }

    private boolean live(Line<T> line, long now) {
        // The «хм» is only its sound: nothing to read after it.
        return switch (line.voice) {
            case SOUNDING -> true;
            case WAITING -> line.shownAt < 0 || now - line.shownAt < MAX;
            case SILENT -> line.kind != Kind.FILLER && (line.shownAt < 0 || now - line.shownAt < reading(line.length));
        };
    }

    public boolean isEmpty() { return lines.isEmpty(); }

    public void clear() { lines.clear(); }

    /** Ticks to read a line of {@code length} characters: 2 seconds up to 8. */
    public static int reading(int length) { return Math.clamp((length * 6L + 4) / 5, MIN, MAX); }

    /** At most {@code max} wrapped lines; a cut text ends with «…». */
    public static List<String> fit(List<String> lines, int max) {
        if (lines.size() <= max) return lines;
        var kept = new ArrayList<>(lines.subList(0, max));
        String last = kept.get(max - 1);
        int end = last.length();
        while (end > 0 && (Character.isWhitespace(last.charAt(end - 1)) || ",;:—…".indexOf(last.charAt(end - 1)) >= 0)) end--;
        kept.set(max - 1, last.substring(0, end) + "…");
        return kept;
    }

    /**
     * Where the tail ends and where the body begins, sideways from him: past the health bar and the damage numbers, and past his
     * name, which does not grow with the distance as the bubble does and so is widest against it far away.
     */
    public static float tip(int nameWidth) { return Math.max(22, (nameWidth / 2F + 1) / 2.17F + 2); }

    public static float gap(int nameWidth) { return Math.max(44, (nameWidth / 2F + 1) / 1.625F + 2); }
}
