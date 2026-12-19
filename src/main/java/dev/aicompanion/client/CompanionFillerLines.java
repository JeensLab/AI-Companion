package dev.aicompanion.client;

import java.util.List;
import java.util.function.IntPredicate;
import java.util.random.RandomGenerator;

/** Ticket 40 (MYQLX): the short lines he fills a slow answer of the model with, never the one last heard again. */
public final class CompanionFillerLines {
    public static final List<String> LINES = List.of("Хм.", "Так…", "Щас…", "Ага…");
    private int last = -1;

    /** The index in {@link #LINES} of a ready line other than the last one said, at random; -1 when there is none. */
    public int next(RandomGenerator random, IntPredicate ready) {
        int count = 0;
        for (int i = 0; i < LINES.size(); i++) if (i != last && ready.test(i)) count++;
        if (count == 0) return -1;
        int pick = random.nextInt(count);
        for (int i = 0; i < LINES.size(); i++) if (i != last && ready.test(i) && pick-- == 0) return last = i;
        throw new IllegalStateException("Unreachable");
    }
}
