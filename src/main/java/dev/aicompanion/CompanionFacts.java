package dev.aicompanion;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.List;
import java.util.Set;
import java.util.random.RandomGenerator;

/**
 * The facts of the knowledge base he tells without the model (idea 26DKY): never one of the last {@link #RECENT} and never the
 * same within an hour of real time. One that fits what stands around the player goes first. No game classes.
 */
public final class CompanionFacts {
    public static final int RECENT = 20;
    public static final long HOUR = 60L * 60 * 1000;
    /** His own facts come far more rarely than murmurs (one to two minutes): at least this long apart, at most twice it. */
    private static final int GAP = 20 * 60 * 20;

    public record Fact(Set<String> tags, String text) { }

    public static final List<Fact> ALL = load();

    private final HashMap<String, Long> toldAt = new HashMap<>();
    private final ArrayDeque<String> recent = new ArrayDeque<>();

    /** A fact to tell, or null when every one has been told within the hour. {@code shortOnly}: only those that fit a short remark. */
    public String poll(long now, Set<String> context, boolean shortOnly, RandomGenerator random) {
        var eligible = ALL.stream().filter(fact -> {
            Long told = toldAt.get(fact.text());
            return (told == null || now - told >= HOUR) && !recent.contains(fact.text())
                    && (!shortOnly || CompanionConversation.fitsMurmur(fact.text()));
        }).toList();
        var fitting = eligible.stream().filter(fact -> fact.tags().stream().anyMatch(context::contains)).toList();
        var pool = fitting.isEmpty() ? eligible : fitting;
        if (pool.isEmpty()) return null;
        String text = pool.get(random.nextInt(pool.size())).text();
        toldAt.put(text, now);
        recent.addLast(text);
        if (recent.size() > RECENT) recent.removeFirst();
        return text;
    }

    /** Ticks to the next fact of his own, stretched with the player's pause between remarks. */
    public static long gap(int percent, int jitter) {
        long minimum = (long) GAP * percent / 100;
        return minimum + Math.floorMod((long) jitter, minimum + 1);
    }

    private static List<Fact> load() {
        try (InputStream in = CompanionFacts.class.getResourceAsStream("/data/aicompanion/knowledge/facts.txt")) {
            if (in == null) throw new IllegalStateException("Missing facts.txt");
            return new String(in.readAllBytes(), StandardCharsets.UTF_8).lines()
                    .filter(line -> !line.isBlank() && !line.startsWith("#"))
                    .map(line -> {
                        String[] parts = line.split("\\|", 2);
                        return new Fact(Set.of(parts[0].trim().split(" +")), parts[1].trim());
                    }).toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
