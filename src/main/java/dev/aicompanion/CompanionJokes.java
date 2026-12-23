package dev.aicompanion;

import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Set;
import java.util.random.RandomGenerator;
import dev.aicompanion.CompanionJokeBank.Joke;
import dev.aicompanion.CompanionJokeBank.Theme;

/** Local stories share conversation slots, with their own cadence and hourly history. */
public final class CompanionJokes {
    public static final long HOUR = 20L * 60 * 60;
    public static final List<Joke> BUNDLED = CompanionJokeBank.defaults();
    public static final List<String> ALL = BUNDLED.stream().map(Joke::text).toList();
    private List<Joke> bank = BUNDLED;
    private final HashMap<String, Long> toldAt = new HashMap<>();
    private long lastJoke;
    private int delayJitter;
    private Joke previous;
    private final EnumMap<Theme, Long> lastTheme = new EnumMap<>(Theme.class);

    public void reloadBank(List<Joke> lines) { bank = List.copyOf(lines); }
    public void reset(long now, int jitter) {
        toldAt.clear(); lastTheme.clear(); lastJoke = now; delayJitter = jitter; previous = null;
    }
    public static long gap(int minutes, int jitter) {
        long minimum = Math.clamp(minutes, 1, 60) * 60L * 20;
        return minimum + Math.floorMod((long) jitter, minimum + 1);
    }
    public boolean due(long now, int minutes) { return now >= lastJoke + gap(minutes, delayJitter); }
    /** Check without taking a joke or starting the next interval. The player's local bank may be empty. */
    public boolean available(long now, int minutes) {
        return due(now, minutes) && bank.stream().anyMatch(joke -> eligible(joke, now));
    }
    public static int weight(Joke joke, Set<Theme> surroundings, Set<Theme> recent) {
        if (joke.themes().stream().anyMatch(recent::contains)) return 5;
        return joke.themes().stream().anyMatch(surroundings::contains) ? 3 : 1;
    }
    private boolean eligible(Joke joke, long now) {
        Long last = toldAt.get(joke.text());
        return (previous == null || !joke.text().equals(previous.text())) && (last == null || now - last >= HOUR)
                && CompanionJokeBank.valid(joke.text());
    }
    public String poll(long now, int minutes, boolean allowed, int jitter) {
        return poll(now, minutes, allowed, jitter, Set.of(), Set.of(), new java.util.Random(jitter));
    }
    public String poll(long now, int minutes, boolean allowed, int jitter,
                       Set<Theme> surroundings, Set<Theme> recent, RandomGenerator random) {
        if (!allowed || !due(now, minutes)) return null;
        var eligible = bank.stream().filter(joke -> eligible(joke, now)).toList();
        lastTheme.values().removeIf(time -> now - time > dev.aicompanion.entity.CompanionJokeContext.RECENT_TICKS);
        if (previous != null) {
            // Still vary consecutive stories at the usual 30-minute interval or when all themes were recent.
            var different = eligible.stream().filter(joke -> Collections.disjoint(joke.themes(), previous.themes())).toList();
            if (!different.isEmpty()) eligible = different;
            if (!lastTheme.isEmpty()) {
                var fresh = eligible.stream().filter(joke -> Collections.disjoint(joke.themes(), lastTheme.keySet())).toList();
                if (!fresh.isEmpty()) eligible = fresh;
            }
        }
        int total = eligible.stream().mapToInt(joke -> weight(joke, surroundings, recent)).sum();
        if (total == 0) return null;
        int selected = random.nextInt(total);
        for (Joke joke : eligible) {
            selected -= weight(joke, surroundings, recent);
            if (selected >= 0) continue;
            for (Theme theme : joke.themes()) lastTheme.put(theme, now);
            toldAt.put(joke.text(), now); previous = joke; lastJoke = now; delayJitter = jitter;
            return joke.text();
        }
        throw new IllegalStateException("Weighted joke selection failed");
    }
}
