package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.CompanionConversation;
import dev.aicompanion.CompanionJokeBank.Joke;
import dev.aicompanion.CompanionJokeBank.Theme;
import dev.aicompanion.CompanionJokes;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionJokeContext;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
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
    private static CompanionEntity distantWalker(GameTestHelper h) {
        for (int x = 8; x <= 82; x++) for (int z = 18; z <= 30; z++)
            h.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
        var c = h.spawn(AICompanionMod.COMPANION.get(), 72, 1, 24);
        var player = h.makeMockServerPlayerInLevel();
        var at = h.absolutePos(new BlockPos(20, 1, 24));
        player.teleportTo(at.getX() + .5, at.getY(), at.getZ() + .5);
        c.setOwnerId(player.getUUID());
        c.setSearchRadius(16);
        c.setLifestyle(false, true);
        c.startRoaming();
        return c;
    }

    @GameTest(template = "large_search", batch = "joke_approach", timeoutTicks = 700)
    public static void aRoamingCompanionWalksIntoEarshotBeforeTheJoke(GameTestHelper h) {
        var c = distantWalker(h);
        var player = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
        var jokes = new CompanionJokes();
        jokes.reset(-100_000, 0);
        double[] previous = {c.distanceTo(player)};
        h.onEachTick(() -> {
            long now = h.getTick();
            double distance = c.distanceTo(player);
            h.assertTrue(distance >= previous[0] - 2, "Teleported to the listener");
            previous[0] = distance;
            if (now % 41 == 5) CompanionJokeContext.requestApproach(c, c.getUUID());
            h.assertTrue(c.isRoaming() && !c.isFollowing() && !c.hasActiveWorkOrder(), "The joke replaced the walk");
            h.assertTrue(jokes.due(now, 30), "Consumed a joke on the way");
            if (distance >= 32) return;
            h.assertTrue(jokes.poll(now, 30, true, 0) != null && jokes.poll(now, 30, true, 0) == null, "Expected one joke on arrival");
            h.succeed();
        });
    }

    @GameTest(template = "large_search", batch = "joke_stay", timeoutTicks = 550)
    public static void aJokeCannotOverrideStayOrAnOrder(GameTestHelper h) {
        var c = distantWalker(h);
        c.setFollowing(false);
        var start = c.blockPosition();
        var tree = new BlockPos(76, 1, 24);
        h.setBlock(tree, Blocks.OAK_LOG);
        h.runAtTickTime(10, () -> CompanionJokeContext.requestApproach(c, c.getUUID()));
        h.runAtTickTime(55, () -> {
            h.assertTrue(!c.isFollowing() && !c.isRoaming() && c.blockPosition().equals(start)
                    && c.getNavigation().isDone(), "A pending joke overrode stay");
            c.startGatheringLogs(1);
            CompanionJokeContext.requestApproach(c, c.getUUID());
            h.assertTrue(c.isGatheringLogs() && !c.isFollowing() && !c.isRoaming(), "The joke replaced the order");
        });
        h.succeedWhen(() -> h.assertTrue(h.getTick() > 55 && h.getBlockState(tree).isAir(), "He did not finish cutting the log"));
    }

    @GameTest(template = "large_search", batch = "joke_cancel", timeoutTicks = 480)
    public static void aCancelledJokeLetsTheWalkResume(GameTestHelper h) {
        var c = distantWalker(h);
        var player = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
        c.getRandom().setSeed(42);
        long[] cancelled = {-1};
        h.onEachTick(() -> {
            if (cancelled[0] >= 0) return;
            if (h.getTick() % 41 == 5) CompanionJokeContext.requestApproach(c, c.getUUID());
            if (c.distanceTo(player) < 43) {
                cancelled[0] = h.getTick();
                CompanionJokeContext.requestApproach(c, null);
            }
        });
        h.succeedWhen(() -> {
            h.assertTrue(cancelled[0] >= 0 && h.getTick() > cancelled[0] + 65, "Waiting for the walk to resume");
            h.assertTrue(c.isRoaming() && !c.isFollowing() && c.distanceTo(player) > 36
                    && !c.getNavigation().isDone(), "Did not resume the free walk");
        });
    }

    @GameTest(template = "empty")
    public static void onlyAnEligibleJokeCanCallHimOver(GameTestHelper h) {
        var jokes = new CompanionJokes();
        jokes.reset(0, 0);
        h.assertTrue(!jokes.available(1199, 1), "Started walking before the interval");
        jokes.reloadBank(List.of());
        h.assertTrue(!jokes.available(1200, 1), "Walked over with an empty joke bank");
        jokes.reloadBank(List.of(CompanionJokes.BUNDLED.getFirst()));
        h.assertTrue(jokes.available(1200, 1) && jokes.poll(1200, 1, true, 0) != null, "Checking the walk used up the joke");
        h.assertTrue(!jokes.available(2400, 1), "Walked over for a story he could not repeat");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void timedJokesPreferADifferentThemeWhenOneIsAvailable(GameTestHelper h) {
        var jokes = new CompanionJokes();
        var first = new Joke("В шахте нашли кирку. Объявили её начальником смены.", Set.of(Theme.MINE, Theme.SURVIVAL));
        var same = new Joke("В шахте потеряли факел. Он уже устроился сторожем.", Set.of(Theme.MINE));
        var different = new Joke("В деревне построили колодец. Воду назначили заведующей.", Set.of(Theme.VILLAGE));
        var random = new Random(0) {
            @Override public int nextInt(int bound) { return 0; }
        };
        var forest = new Joke("Лесник нарубил дров. Теперь он директор лесопилки.", Set.of(Theme.FOREST));
        jokes.reloadBank(List.of(first, same, different, forest));
        jokes.reset(0, 0);
        h.assertTrue(first.text().equals(jokes.poll(1200, 1, true, 0, Set.of(), Set.of(Theme.MINE), random)), "Didn't pick the first theme");
        h.assertTrue(different.text().equals(jokes.poll(2400, 1, true, 0, Set.of(), Set.of(Theme.MINE), random)), "Repeated an available theme");
        h.assertTrue(forest.text().equals(jokes.poll(3600, 1, true, 0, Set.of(), Set.of(Theme.MINE), random)), "Forgot a theme after one other joke");
        jokes.reset(0, 0);
        jokes.poll(36000, 30, true, 0, Set.of(), Set.of(), random);
        h.assertTrue(different.text().equals(jokes.poll(72000, 30, true, 0, Set.of(), Set.of(), random)), "Repeated a theme at the default interval");
        jokes.reloadBank(List.of(first, same));
        jokes.reset(0, 0);
        h.assertTrue(first.text().equals(jokes.poll(1200, 1, true, 0, Set.of(), Set.of(Theme.MINE), random)), "Didn't pick from the single-theme bank");
        h.assertTrue(same.text().equals(jokes.poll(2400, 1, true, 0, Set.of(), Set.of(Theme.MINE), random)), "A single-theme bank went quiet");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void recentJokeTopicsDoNotReturnInModelRemarks(GameTestHelper h) {
        var talk = new CompanionConversation();
        talk.reset(0, 0);
        talk.delivered("Анекдот про шахтёра с факелами. Выход есть!", 100, 0);
        talk.delivered("Проверю сундуки.", 1100, 0);
        String again = "Помнишь шутку про шахтёра? Пока есть факелы, выход найдётся!";
        h.assertTrue(talk.ready(3700), "The initiative slot is still closed");
        long revision = talk.revision();
        h.assertTrue(!talk.acceptReply(revision, again, true, false), "Rephrased the same joke three minutes later");
        h.assertTrue(talk.acceptReply(revision, again, true, false, true), "Blocked an urgent line");
        h.assertTrue(talk.acceptReply(revision, "Ставь факелы справа, так шахтёр найдёт выход.", true, false), "Blocked mining advice");
        h.assertTrue(talk.acceptReply(revision, "Анекдот про деревню и колодец.", true, false), "Blocked a new topic");
        h.assertTrue(talk.ready(13000) && talk.acceptReply(revision, again, true, false), "Kept the topic past its window");
        talk.delivered("Анекдот про шахтёра с факелами. Выход есть!", 14000, 0);
        talk.reset(0, 0);
        h.assertTrue(talk.acceptReply(talk.revision(), again, true, false), "Topic leaked into another world");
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
