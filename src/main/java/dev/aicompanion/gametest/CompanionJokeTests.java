package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.CompanionConversation;
import dev.aicompanion.CompanionJokeBank.Joke;
import dev.aicompanion.CompanionJokeBank.Theme;
import dev.aicompanion.CompanionJokes;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/** Offline admission and cadence checks; no real-time waits and no paid speech or model requests. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionJokeTests {
    @GameTest(template = "empty")
    public static void timedJokesPreferADifferentThemeWhenOneIsAvailable(GameTestHelper h) {
        var jokes = new CompanionJokes();
        var first = new Joke("В шахте нашли кирку. Объявили её начальником смены.", Set.of(Theme.MINE, Theme.SURVIVAL));
        var same = new Joke("В шахте потеряли факел. Он уже устроился сторожем.", Set.of(Theme.MINE));
        var different = new Joke("В деревне построили колодец. Воду назначили заведующей.", Set.of(Theme.VILLAGE));
        var random = new Random(0) {
            @Override public int nextInt(int bound) { return 0; }
        };
        jokes.reloadBank(List.of(first, same, different));
        jokes.reset(0, 0);
        h.assertTrue(first.text().equals(jokes.poll(1200, 1, true, 0, Set.of(), Set.of(Theme.MINE), random)), "Didn't pick the first theme");
        h.assertTrue(different.text().equals(jokes.poll(2400, 1, true, 0, Set.of(), Set.of(Theme.MINE), random)), "Repeated an available theme");
        jokes.reloadBank(List.of(first, same));
        jokes.reset(0, 0);
        h.assertTrue(first.text().equals(jokes.poll(1200, 1, true, 0, Set.of(), Set.of(Theme.MINE), random)), "Didn't pick from the single-theme bank");
        h.assertTrue(same.text().equals(jokes.poll(2400, 1, true, 0, Set.of(), Set.of(Theme.MINE), random)), "A single-theme bank went quiet");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void fortyStoriesHaveFiveOfEachThemeAndUseTheirOwnLimits(GameTestHelper h) {
        h.assertTrue(CompanionJokes.ALL.size() == 40 && new HashSet<>(CompanionJokes.ALL).size() == 40, "Expected 40 unique stories");
        for (var theme : dev.aicompanion.CompanionJokeBank.Theme.values())
            h.assertTrue(CompanionJokes.BUNDLED.stream().filter(j -> j.themes().contains(theme)).count() == 5, "Expected five stories per theme");
        for (String joke : CompanionJokes.ALL)
            h.assertTrue(dev.aicompanion.CompanionJokeBank.valid(joke), "Invalid story");
        h.assertTrue(!CompanionConversation.fitsMurmur("Число 123"), "Ordinary murmur digit guard changed");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void jokesWaitTheSampledIntervalAndRespectItsSetting(GameTestHelper h) {
        var jokes = new CompanionJokes(); jokes.reset(100, 6000);
        h.assertTrue(jokes.poll(100 + 11999, 5, true, 0) == null, "Joke before its sampled delay");
        h.assertTrue(jokes.poll(100 + 12000, 5, true, 0) != null, "Due joke missing");
        h.assertTrue(jokes.poll(12100 + 5999, 5, true, 0) == null, "Back-to-back joke");
        h.assertTrue(jokes.poll(12100 + 6000, 5, true, 0) != null, "Minimum delay ignored");
        jokes.reset(0, 0);
        h.assertTrue(jokes.poll(6000, 10, true, 0) == null, "Longer interval ignored");
        h.assertTrue(jokes.poll(12000, 10, true, 0) != null, "Changed interval never reached");
        for (int jitter : new int[]{Integer.MIN_VALUE, -1, 0, 6000, Integer.MAX_VALUE}) {
            long gap = CompanionJokes.gap(5, jitter);
            h.assertTrue(gap >= 6000 && gap <= 12000, "Outside five to ten minutes: " + gap);
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void disabledOrBusyOpportunitiesWaitWithoutConsumingAJoke(GameTestHelper h) {
        var jokes = new CompanionJokes(); jokes.reset(0, 0);
        h.assertTrue(jokes.poll(6000, 5, false, 0) == null, "A blocked opportunity spoke");
        h.assertTrue(jokes.poll(6001, 5, true, 0) != null, "Blocking lost the next quiet opportunity");
        var conversation = new CompanionConversation(); conversation.reset(0, 0);
        conversation.playerMessage(10000, 0);
        h.assertTrue(jokes.poll(10000, 1, conversation.ready(10000), 0) == null, "Interrupted the player");
        conversation.initiativeDelivered("Короткая реплика.", 20000, 0);
        h.assertTrue(!conversation.ready(20001), "Joke did not share the ordinary conversation pause");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void jokesDoNotRepeatWithinAnHourEvenWhenTheBankRunsOut(GameTestHelper h) {
        var jokes = new CompanionJokes(); jokes.reset(0, 0);
        var seen = new HashMap<String, Long>(); String previous = "";
        int refused = 0;
        for (long now = 1200; now <= CompanionJokes.HOUR * 2; now += 1200) {
            String line = jokes.poll(now, 1, true, 0);
            if (line == null) { refused++; continue; }
            Long last = seen.put(line, now);
            h.assertTrue(last == null || now - last >= CompanionJokes.HOUR, "Repeated before an hour");
            h.assertTrue(!line.equals(previous), "Repeated consecutively"); previous = line;
        }
        h.assertTrue(refused > 0 && seen.size() == CompanionJokes.ALL.size(), "Exhausted bank was not exercised");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void worldResetStartsAFreshDelayAndDiscardsOldWorldTime(GameTestHelper h) {
        var jokes = new CompanionJokes(); jokes.reset(0, 0);
        h.assertTrue(jokes.poll(6000, 5, true, 0) != null, "First joke missing");
        jokes.reset(20, 0);
        h.assertTrue(jokes.poll(21, 5, true, 0) == null, "Old world joke replayed on join");
        h.assertTrue(jokes.poll(6020, 5, true, 0) != null, "Old world clock prevented jokes");
        h.succeed();
    }
}
