package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.CompanionShoutLines;
import dev.aicompanion.CompanionShoutLines.Kind;
import dev.aicompanion.OpenRouterConfig;
import dev.aicompanion.client.CompanionDecency;
import dev.aicompanion.client.CompanionShoutAudio;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;

/** A short ready shout after his own kill and at a sharp change of mood: the limits, the words, and who counts as a kill. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionShoutTests {
    /** A pace whose first look, which only remembers the mood, is behind it. */
    private static CompanionShouts.Pace pace() {
        var pace = new CompanionShouts.Pace();
        pace.step(0, false, false, true);
        return pace;
    }

    @GameTest(template = "empty")
    public static void atMostOneShoutInTenSecondsAndWhatCannotBeSaidIsLost(GameTestHelper h) {
        var pace = pace();
        pace.kill(1000, Kind.KILL);
        h.assertTrue(pace.step(1005, false, false, true) == null, "A shout before the kills had settled");
        h.assertTrue(pace.step(1010, false, false, true) == Kind.KILL, "No shout for a kill");
        pace.kill(1100, Kind.CREEPER);
        h.assertTrue(pace.step(1110, false, false, true) == null, "A second shout inside ten seconds");
        h.assertTrue(pace.step(1210, false, false, true) == null, "The shout was kept for later");
        pace.kill(1220, Kind.SKELETON);
        h.assertTrue(pace.step(1230, false, false, false) == null, "A shout while something speaks against it");
        h.assertTrue(pace.step(1235, false, false, true) == null, "The silenced shout came later");
        h.succeed();
    }

    /** Ticket 391: a kill every eleven seconds all night was a word every eleven seconds. */
    @GameTest(template = "empty")
    public static void ordinaryKillsGetAWordHalfAMinuteApartAndASavedPlayerSooner(GameTestHelper h) {
        var pace = pace();
        var said = new ArrayList<Long>();
        for (long t = 1000; t < 1000 + 20 * 60; t++) {
            // Each far enough from the last one to be a fight of its own.
            if ((t - 1000) % 220 == 0) pace.kill(t, Kind.SPIDER);
            if (pace.step(t, false, false, true) != null) said.add(t);
        }
        h.assertTrue(said.equals(java.util.List.of(1010L, 1670L)), "Words in a minute of kills: " + said);
        pace.kill(2210, Kind.KILL);
        h.assertTrue(pace.step(2220, false, false, true) == null, "A kill soon after a shout");
        pace.kill(2221, Kind.SAVED);
        h.assertTrue(pace.step(2231, false, false, true) == Kind.SAVED, "The player saved waited as an ordinary kill does");
        h.succeed();
    }

    /** Ticket 391: «отхожу» once a minute, and not right after a monster's name, which it would cut. */
    @GameTest(template = "tall_tree", batch = "shout_back_off", timeoutTicks = 1500)
    public static void backingOffIsSaidOnceAMinuteAndNotOverAMonstersName(GameTestHelper h) {
        var c = rig(h).companion();
        h.runAtTickTime(5, () -> {
            h.assertTrue(c.social.shout(CompanionInstantLines.Event.FOE, "зомби"), "No monster's name");
            c.combat.danger.backOffBegan();
            h.assertTrue(!backsOff(c), "«Отхожу» over a monster's name: " + c.socialObservation());
        });
        h.runAtTickTime(70, () -> {
            c.combat.danger.backOffBegan();
            h.assertTrue(backsOff(c), "Nothing said of backing off: " + c.socialObservation());
        });
        var serial = new int[1];
        h.runAtTickTime(1200, () -> {
            serial[0] = c.socialSequence();
            c.combat.danger.backOffBegan();
            h.assertTrue(c.socialSequence() == serial[0], "Said again within a minute: " + c.socialObservation());
        });
        h.runAtTickTime(1280, () -> {
            serial[0] = c.socialSequence();
            c.combat.danger.backOffBegan();
            h.assertTrue(c.socialSequence() > serial[0] && backsOff(c), "Never said again");
            h.succeed();
        });
    }

    private static boolean backsOff(CompanionEntity c) {
        String said = dev.aicompanion.CompanionConversation.stripLine(c.socialObservation());
        return java.util.stream.Stream.of(CompanionInstantLines.Event.BACK_OFF, CompanionInstantLines.Event.BACK_OFF_ARMOUR,
                CompanionInstantLines.Event.BACK_OFF_HEALTH).anyMatch(event -> event.lines().contains(said));
    }

    @GameTest(template = "empty")
    public static void severalAtOnceAreOneAndTheWeightierWordWins(GameTestHelper h) {
        var pace = pace();
        pace.kill(1000, Kind.KILL);
        pace.kill(1002, Kind.SPIDER);
        h.assertTrue(pace.step(1010, false, false, true) == Kind.MANY, "Two at once were not «several»");
        pace.kill(2000, Kind.KILL);
        pace.kill(2000, Kind.SAVED);
        pace.kill(2001, Kind.LOW_HEALTH);
        h.assertTrue(pace.step(2010, false, false, true) == Kind.SAVED, "Saving the player did not come first");
        pace.kill(3000, Kind.CREEPER);
        pace.kill(3000, Kind.LOW_HEALTH);
        h.assertTrue(pace.step(3010, false, false, true) == Kind.LOW_HEALTH, "A near death did not come over several");
        pace.kill(4000, Kind.KILL);
        h.assertTrue(pace.step(4010, true, false, true) == Kind.ALARM, "The turn of mood did not go ahead of a plain kill");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void aLongFightGetsTwoPlainWordsAndOneAboutTheWhole(GameTestHelper h) {
        var pace = pace();
        var said = new ArrayList<Kind>();
        for (long t = 1000; t <= 2000; t++) {
            if (t % 100 == 0 && t <= 1700) pace.kill(t, Kind.KILL);
            var due = pace.step(t, false, false, true);
            if (due != null) said.add(due);
        }
        h.assertTrue(said.equals(java.util.List.of(Kind.KILL, Kind.KILL, Kind.FIGHT_OVER)), "A long fight: " + said);
        // A short one of two kills has no word about the whole.
        pace.kill(5000, Kind.KILL);
        h.assertTrue(pace.step(5010, false, false, true) == Kind.KILL, "A new fight did not begin afresh");
        h.assertTrue(pace.step(5400, false, false, true) == null, "A word about a fight of one");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void aFightGoingOnWithoutHisKillsIsNotOver(GameTestHelper h) {
        var pace = pace();
        var said = new ArrayList<String>();
        for (long t = 1000; t <= 3000; t++) {
            if (t % 100 == 0 && t <= 1500) pace.kill(t, Kind.KILL);
            var due = pace.step(t, false, t <= 2500, true);
            if (due == Kind.FIGHT_OVER) said.add("" + t);
        }
        h.assertTrue(said.equals(java.util.List.of("2700")), "Over at " + said);
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void perilIsShoutedOnceAndReliefOnlyAfterItHasLasted(GameTestHelper h) {
        var hurt = new CompanionShouts.Pace();
        h.assertTrue(hurt.step(100, true, false, true) == null, "Entering the world hurt was a change of mood");
        var pace = pace();
        h.assertTrue(pace.step(1000, true, false, true) == Kind.ALARM, "No shout at real peril");
        h.assertTrue(pace.step(1005, true, false, true) == null, "The same peril shouted twice");
        h.assertTrue(pace.step(1300, false, false, true) == Kind.RELIEF, "No relief after it");
        h.assertTrue(pace.step(1600, true, false, true) == null, "A second alarm inside a minute");
        h.assertTrue(pace.step(1610, false, false, true) == null, "Relief after a moment's flicker");
        h.assertTrue(pace.step(3000, true, false, true) == Kind.ALARM, "No alarm a minute and more on");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void withTheSwitchOffNothingIsDue(GameTestHelper h) {
        var pace = pace();
        pace.setOn(false);
        pace.kill(1000, Kind.SAVED);
        h.assertTrue(pace.step(1010, false, false, true) == null && pace.step(1020, true, false, true) == null, "A shout with the switch off");
        h.assertTrue(OpenRouterConfig.BATTLE_SHOUTS.getDefault(), "The switch does not open on");
        h.assertTrue(OpenRouterConfig.BATTLE_SHOUT_SECONDS.getDefault() == 10 && OpenRouterConfig.BATTLE_MOOD_SECONDS.getDefault() == 60,
                "The shout pauses do not keep their usual defaults");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void theBankIsBigShortAndSwearsOnlyWhenAllowed(GameTestHelper h) {
        var all = new HashSet<String>();
        for (Kind kind : Kind.values()) {
            for (String line : kind.clean()) {
                h.assertTrue(CompanionDecency.clean(line, false).equals(line), "A clean line is taken for swearing: " + line);
                all.add(line);
            }
            for (String line : kind.swearing()) h.assertTrue(!CompanionDecency.clean(line, false).equals(line), "A swear line passes the switch: " + line);
            var both = new ArrayList<>(kind.clean());
            both.addAll(kind.swearing());
            for (String line : both)
                h.assertTrue(line.split("\\s+").length <= 4 && CompanionDecency.clean(line, true).equals(line), "Too long or not decent: " + line);
        }
        for (String line : Kind.ALARM.clean()) h.assertTrue(!line.contains("горяч"), "An alarm speaks of heat: " + line);
        for (String line : java.util.List.of("Готов!", "Лёг!", "Был и нет!", "Отписался!", "Уноси готовенького!"))
            h.assertTrue(!Kind.KILL.clean().contains(line), "A word with a gender about any mob: " + line);
        h.assertTrue(all.size() >= 40, "Only " + all.size() + " lines");
        var audio = new CompanionShoutAudio(() -> 0);
        var playing = new CompletableFuture<Void>();
        audio.sounding(playing);
        audio.giveWay();
        h.assertTrue(playing.isDone(), "A shout did not give way to a reply");
        var lines = new CompanionShoutLines();
        var random = new java.util.Random(7);
        var last = new ArrayList<String>();
        for (int i = 0; i < 400; i++) {
            Kind kind = Kind.values()[i % 12];
            String line = lines.pick(kind, false, random);
            h.assertTrue(line != null && !last.contains(line), "A repeat or nothing for " + kind + ": " + line);
            h.assertTrue(java.util.Arrays.stream(Kind.values()).noneMatch(k -> k.swearing().contains(line)), "Swearing with the switch off: " + line);
            last.add(line);
            if (last.size() > 8) last.removeFirst();
        }
        h.assertTrue(CompanionShoutLines.parse(CompanionShoutLines.MARK + "BLAZE") == Kind.BLAZE && CompanionShoutLines.parse("BLAZE") == null
                && CompanionShoutLines.parse(CompanionShoutLines.MARK + "?") == null, "The channel mark is read wrong");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void aLineIsOrderedFromTheProviderOnceAndAFailureStopsOrdering(GameTestHelper h) {
        var clock = new long[1];
        var audio = new CompanionShoutAudio(() -> clock[0]);
        var asked = new AtomicInteger();
        for (int i = 0; i < 3; i++) audio.get("voice|a", () -> { asked.incrementAndGet(); return CompletableFuture.completedFuture(new byte[1]); });
        h.assertTrue(asked.get() == 1, "The same line was paid for " + asked.get() + " times");
        audio.get("voice|b", () -> { asked.incrementAndGet(); return CompletableFuture.failedFuture(new IllegalStateException("quota")); });
        h.assertTrue(audio.get("voice|c", () -> { asked.incrementAndGet(); return CompletableFuture.completedFuture(new byte[1]); }) == null
                && asked.get() == 2, "Ordered again right after a failure");
        h.assertTrue(audio.get("voice|a", () -> null) != null, "A made line was lost with the failure");
        clock[0] += CompanionShoutAudio.RETRY_MS;
        h.assertTrue(audio.get("voice|b", () -> CompletableFuture.completedFuture(new byte[1])) != null, "Never ordered again");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void aSoundReadyLateStartsOnlyIfAShoutMayStillBeSaid(GameTestHelper h) {
        var clock = new long[] { 5000 };
        var audio = new CompanionShoutAudio(() -> clock[0]);
        var quiet = new CompanionShoutAudio.Moment(false, false, true, true, true);
        var now = new CompanionShoutAudio.Moment[] { quiet };
        var synthesis = new CompletableFuture<byte[]>();
        var mayStart = audio.mayStart(() -> now[0]);
        var started = new ArrayList<Boolean>();
        audio.get("voice|late", () -> synthesis).thenAccept(wav -> started.add(mayStart.getAsBoolean()));
        clock[0] += 1000;
        synthesis.complete(new byte[1]);
        h.assertTrue(started.equals(java.util.List.of(true)), "Nothing changed and no start");
        var changed = java.util.Map.of(
                "a screen is open", new CompanionShoutAudio.Moment(true, false, true, true, true),
                "the game is paused", new CompanionShoutAudio.Moment(false, true, true, true, true),
                "the shouts are off", new CompanionShoutAudio.Moment(false, false, false, true, true),
                "his own talk is off", new CompanionShoutAudio.Moment(false, false, true, false, true),
                "out of earshot", new CompanionShoutAudio.Moment(false, false, true, true, false));
        for (var change : changed.entrySet()) {
            now[0] = change.getValue();
            h.assertTrue(!mayStart.getAsBoolean(), "A start though " + change.getKey());
        }
        now[0] = quiet;
        clock[0] += CompanionShoutAudio.LATE_MS - 1000;
        h.assertTrue(mayStart.getAsBoolean(), "No start at exactly two seconds");
        clock[0]++;
        h.assertTrue(!mayStart.getAsBoolean(), "A start later than two seconds");
        h.succeed();
    }

    private record Rig(CompanionEntity companion, ServerPlayer player) { }

    @GameTest(template = "tall_tree", batch = "shout_kill", timeoutTicks = 100)
    public static void hisOwnKillIsShoutedByTheKindOfMob(GameTestHelper h) {
        var rig = rig(h);
        kill(rig.companion(), mob(h, EntityType.SKELETON, rig.companion()));
        expect(h, rig.companion(), Kind.SKELETON);
    }

    @GameTest(template = "tall_tree", batch = "shout_saved", timeoutTicks = 100)
    public static void killingThePlayersAttackerIsSayingSo(GameTestHelper h) {
        var rig = rig(h);
        var zombie = mob(h, EntityType.ZOMBIE, rig.companion());
        rig.player().setLastHurtByMob(zombie);
        kill(rig.companion(), zombie);
        expect(h, rig.companion(), Kind.SAVED);
    }

    @GameTest(template = "tall_tree", batch = "shout_others", timeoutTicks = 100)
    public static void aPlayersOrAPetsKillAndAFarmAnimalGetNoShout(GameTestHelper h) {
        var rig = rig(h); var c = rig.companion(); var p = rig.player();
        var first = mob(h, EntityType.ZOMBIE, c);
        first.hurt(c.damageSources().playerAttack(p), 1000);
        var wolf = mob(h, EntityType.WOLF, c);
        var second = mob(h, EntityType.ZOMBIE, c);
        second.hurt(c.damageSources().mobAttack(wolf), 1000);
        var cow = mob(h, EntityType.COW, c);
        kill(c, cow);
        h.assertTrue(!first.isAlive() && !second.isAlive() && !cow.isAlive(), "The setup killed nobody");
        silent(h, c);
    }

    @GameTest(template = "tall_tree", batch = "shout_off", timeoutTicks = 100)
    public static void withTheSwitchOffHisKillGetsNoShout(GameTestHelper h) {
        var rig = rig(h);
        CompanionShouts.configure(rig.companion(), false, OpenRouterConfig.BATTLE_SHOUT_SECONDS.getDefault(), OpenRouterConfig.BATTLE_MOOD_SECONDS.getDefault());
        kill(rig.companion(), mob(h, EntityType.ZOMBIE, rig.companion()));
        silent(h, rig.companion());
    }

    @GameTest(template = "tall_tree", batch = "shout_sneak", timeoutTicks = 100)
    public static void whileHeSneaksOrThePlayerIsFarHeKeepsQuiet(GameTestHelper h) {
        var rig = rig(h); var c = rig.companion();
        c.setShiftKeyDown(true);
        c.setPose(net.minecraft.world.entity.Pose.CROUCHING);
        h.onEachTick(() -> c.setPose(net.minecraft.world.entity.Pose.CROUCHING));
        kill(c, mob(h, EntityType.ZOMBIE, c));
        h.runAfterDelay(30, () -> {
            h.assertTrue(c.socialSequence() == 0, "A shout while sneaking: " + c.socialObservation());
            rig.player().teleportTo(c.getX() + 60, c.getY(), c.getZ());
            h.onEachTick(() -> c.setPose(net.minecraft.world.entity.Pose.STANDING));
            kill(c, mob(h, EntityType.ZOMBIE, c));
            silent(h, c);
        });
    }

    @GameTest(template = "tall_tree", batch = "shout_peril", timeoutTicks = 100)
    public static void aSuddenLossOfHealthIsShouted(GameTestHelper h) {
        var rig = rig(h); var c = rig.companion();
        h.runAfterDelay(10, () -> {
            c.setHealth(c.getMaxHealth() * .2F);
            expect(h, c, Kind.ALARM);
        });
    }

    @GameTest(template = "tall_tree", batch = "shout_fireproof", timeoutTicks = 100)
    public static void fireHeIsProofAgainstIsNoAlarm(GameTestHelper h) {
        var rig = rig(h); var c = rig.companion();
        c.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.FIRE_RESISTANCE, 1000));
        h.runAfterDelay(10, () -> {
            c.setRemainingFireTicks(100);
            silent(h, c);
        });
    }

    /** A death told while a screen is open waits on the channel: a kill seconds later does not write over it. */
    @GameTest(template = "tall_tree", batch = "shout_fact", timeoutTicks = 200)
    public static void anImportantFactOnTheChannelIsNotWrittenOver(GameTestHelper h) {
        var rig = rig(h); var c = rig.companion();
        String fact = dev.aicompanion.CompanionConversation.URGENT_MARK + "Товарищ погиб.";
        var data = c.getEntityData();
        data.set(CompanionEntity.DATA_SOCIAL, fact);
        data.set(CompanionEntity.DATA_SOCIAL_SERIAL, 1);
        data.set(CompanionEntity.DATA_SOCIAL_TIME, h.getLevel().getGameTime());
        h.runAfterDelay(70, () -> {
            kill(c, mob(h, EntityType.ZOMBIE, c));
            h.runAfterDelay(30, () -> {
                h.assertTrue(c.socialObservation().equals(fact), "Written over: " + c.socialObservation());
                h.succeed();
            });
        });
    }

    private static void expect(GameTestHelper h, CompanionEntity c, Kind kind) {
        h.runAfterDelay(30, () -> {
            h.assertTrue(c.socialSequence() == 1 && CompanionShoutLines.parse(c.socialObservation()) == kind,
                    "Expected " + kind + ": " + c.socialSequence() + ", " + c.socialObservation());
            h.succeed();
        });
    }

    private static void silent(GameTestHelper h, CompanionEntity c) {
        h.runAfterDelay(30, () -> {
            h.assertTrue(c.socialSequence() == 0, "A shout: " + c.socialObservation());
            h.succeed();
        });
    }

    private static <T extends Mob> T mob(GameTestHelper h, EntityType<T> type, CompanionEntity near) {
        var mob = h.spawn(type, 16, 1, 16);
        mob.setNoAi(true);
        mob.moveTo(near.getX(), near.getY(), near.getZ() + 4);
        return mob;
    }

    private static void kill(CompanionEntity c, LivingEntity victim) {
        victim.invulnerableTime = 0;
        victim.hurt(c.damageSources().mobAttack(c), 1000);
    }

    /** Oleg standing, talking on his own, the player four blocks off within earshot; no monster is named, so only the shout speaks. */
    private static Rig rig(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        var c = h.spawn(AICompanionMod.COMPANION.get(), 16, 1, 16);
        var p = h.makeMockServerPlayerInLevel();
        p.teleportTo(c.getX() - 3, c.getY(), c.getZ() - 3);
        c.setOwnerId(p.getUUID());
        p.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(p);
        c.setFollowing(false); c.setLifestyle(false, true); c.tickCount = 300;
        CompanionInstantLines.setFoeCalls(c, false, 60);
        return new Rig(c, p);
    }
}
