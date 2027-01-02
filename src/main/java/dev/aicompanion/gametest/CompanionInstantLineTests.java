package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.CompanionConversation;
import dev.aicompanion.client.CompanionWarningTurns;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.entity.CompanionInstantLines;
import dev.aicompanion.entity.CompanionInstantLines.Event;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.TntBlock;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.HashSet;

/** Instant lines: his ready words on events of the world, with no model request; warnings over everything, the rest as murmurs. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionInstantLineTests {
    private record Rig(CompanionEntity companion, ServerPlayer player) { }

    @GameTest(template = "tall_tree", batch = "instant_creeper", timeoutTicks = 100)
    public static void creeperHissIsWarnedAtOnceEvenWhenHeCannotTalk(GameTestHelper h) {
        var rig = rig(h); var c = rig.companion();
        // The client is busy (a model request, an open question): an ordinary remark would wait, a warning does not.
        c.setConversationAvailable(false);
        var creeper = h.spawn(EntityType.CREEPER, 20, 1, 16);
        creeper.setNoAi(false);
        creeper.ignite();
        h.runAfterDelay(3, () -> {
            String said = c.socialObservation();
            creeper.discard();
            h.assertTrue(c.socialSequence() == 1 && CompanionConversation.isWarning(said), "The hiss was not warned of: " + said);
            h.assertTrue(Event.CREEPER.lines().contains(CompanionConversation.stripLine(said)), "Not a creeper line: " + said);
            h.succeed();
        });
    }

    @GameTest(template = "tall_tree", batch = "instant_tnt")
    public static void litTntIsWarnedOnlyWithinEarshotAndOnceInAWhile(GameTestHelper h) {
        var rig = rig(h); var c = rig.companion(); var p = rig.player();
        BlockPos tnt = h.absolutePos(new BlockPos(19, 1, 16));
        p.teleportTo(c.getX() + 50, c.getY(), c.getZ());
        TntBlock.explode(h.getLevel(), tnt);
        h.assertTrue(c.socialSequence() == 0, "Warned with nobody to hear: " + c.socialObservation());
        p.teleportTo(c.getX() - 3, c.getY(), c.getZ() - 3);
        TntBlock.explode(h.getLevel(), tnt);
        String said = c.socialObservation();
        h.assertTrue(c.socialSequence() == 1 && CompanionConversation.isWarning(said), "Lit TNT was not warned of: " + said);
        h.assertTrue(Event.TNT.lines().contains(CompanionConversation.stripLine(said)), "Not a TNT line: " + said);
        TntBlock.explode(h.getLevel(), tnt);
        h.assertTrue(c.socialSequence() == 1, "A second warning at once: " + c.socialObservation());
        h.getLevel().getEntitiesOfClass(PrimedTnt.class, new AABB(tnt).inflate(4)).forEach(PrimedTnt::discard);
        h.succeed();
    }

    @GameTest(template = "tall_tree", batch = "instant_quiet")
    public static void noWarningWhenHeKeepsQuietOrTheFuseIsTooFarToHear(GameTestHelper h) {
        var rig = rig(h); var c = rig.companion();
        TntBlock.explode(h.getLevel(), h.absolutePos(new BlockPos(16, 1, 34)));
        h.assertTrue(c.socialSequence() == 0, "Heard a fuse eighteen blocks away: " + c.socialObservation());
        c.setLifestyle(false, false);
        TntBlock.explode(h.getLevel(), h.absolutePos(new BlockPos(19, 1, 16)));
        h.assertTrue(c.socialSequence() == 0, "Warned with talking on his own off: " + c.socialObservation());
        h.getLevel().getEntitiesOfClass(PrimedTnt.class, new AABB(h.absolutePos(new BlockPos(16, 1, 16))).inflate(24)).forEach(PrimedTnt::discard);
        h.succeed();
    }

    @GameTest(template = "tall_tree", batch = "instant_hidden", timeoutTicks = 100)
    public static void noLineOnADiamondBehindAWallNorLightningUnderARoof(GameTestHelper h) {
        var rig = rig(h); var c = rig.companion();
        // A diamond walled in on every side within his look around, and a roof over his head.
        h.setBlock(new BlockPos(19, 1, 16), Blocks.DIAMOND_ORE);
        for (var side : new BlockPos[]{new BlockPos(18, 1, 16), new BlockPos(20, 1, 16), new BlockPos(19, 1, 15), new BlockPos(19, 1, 17),
                new BlockPos(19, 2, 16)}) h.setBlock(side, Blocks.STONE);
        for (int y = 2; y < 48; y++) h.setBlock(new BlockPos(16, y, 16), Blocks.AIR);
        h.setBlock(new BlockPos(16, 3, 16), Blocks.STONE);
        readyToTalk(h, c, null);
        c.setFollowing(false);
        var bolt = EntityType.LIGHTNING_BOLT.create(h.getLevel());
        bolt.setVisualOnly(true);
        bolt.moveTo(c.getX() + 6, c.getY(), c.getZ() + 6);
        h.getLevel().addFreshEntity(bolt);
        bolt.discard();
        h.assertTrue(c.socialSequence() == 0, "Saw lightning under a roof: " + c.socialObservation());
        c.tickCount = 398;
        h.runAfterDelay(5, () -> {
            h.assertTrue(c.socialSequence() == 0, "Saw a diamond through stone: " + c.socialObservation());
            h.succeed();
        });
    }

    /** A diamond at the bottom of a lava pool within his look around: nobody sees through lava, and mine_ore would say «не вижу», so he has no line for it either. */
    @GameTest(template = "tall_tree", batch = "instant_hidden", timeoutTicks = 100)
    public static void noLineOnADiamondSeenOnlyThroughLava(GameTestHelper h) {
        var rig = rig(h); var c = rig.companion();
        h.setBlock(new BlockPos(19, 1, 16), Blocks.DIAMOND_ORE);
        for (var side : new BlockPos[]{new BlockPos(20, 1, 16), new BlockPos(19, 1, 15), new BlockPos(19, 1, 17)}) h.setBlock(side, Blocks.STONE);
        for (var pool : new BlockPos[]{new BlockPos(18, 1, 16), new BlockPos(18, 2, 16), new BlockPos(19, 2, 16)}) h.setBlock(pool, Blocks.LAVA);
        readyToTalk(h, c, null);
        c.tickCount = 398;
        h.runAfterDelay(5, () -> {
            h.assertTrue(c.socialSequence() == 0, "Saw a diamond through lava: " + c.socialObservation());
            h.succeed();
        });
    }

    @GameTest(template = "tall_tree", batch = "instant_diamond", timeoutTicks = 200)
    public static void firstDiamondIsSaidOnceAndRememberedInTheWorld(GameTestHelper h) {
        var rig = rig(h); var c = rig.companion();
        h.setBlock(new BlockPos(18, 1, 16), Blocks.DIAMOND_ORE);
        readyToTalk(h, c, null);
        c.tickCount = 398;
        h.runAfterDelay(5, () -> {
            String first = c.socialObservation();
            h.assertTrue(c.socialSequence() == 1 && CompanionConversation.isLine(first) && !CompanionConversation.isUrgent(first),
                    "The first diamond got no ready line: " + first);
            h.assertTrue(CompanionConversation.stripLine(first).equals(Event.DIAMOND.first()), "Not the first-time line: " + first);
            // Saved and loaded into a fresh companion, with the pacing and the twenty minutes per topic run out: the line is spent.
            var saved = new CompoundTag(); c.addAdditionalSaveData(saved);
            var loaded = h.spawn(AICompanionMod.COMPANION.get(), 16, 1, 14);
            readyToTalk(h, loaded, saved);
            loaded.setFollowing(false); loaded.tickCount = 598;
            h.runAfterDelay(5, () -> {
                String next = loaded.socialObservation();
                h.assertTrue(loaded.socialSequence() == 1 && CompanionConversation.isLine(next), "The second sight got no line: " + next);
                h.assertTrue(Event.DIAMOND.lines().contains(CompanionConversation.stripLine(next)), "The first-time line came again: " + next);
                h.succeed();
            });
        });
    }

    @GameTest(template = "tall_tree", batch = "instant_lightning")
    public static void lightningNearbyGetsAReadyMurmur(GameTestHelper h) {
        var rig = rig(h); var c = rig.companion();
        // The template's tree hangs over him; open sky is what lets him see the flash.
        for (int y = 2; y < 48; y++) h.setBlock(new BlockPos(16, y, 16), Blocks.AIR);
        readyToTalk(h, c, null);
        var bolt = EntityType.LIGHTNING_BOLT.create(h.getLevel());
        bolt.setVisualOnly(true);
        bolt.moveTo(c.getX() + 6, c.getY(), c.getZ());
        h.getLevel().addFreshEntity(bolt);
        String said = c.socialObservation();
        bolt.discard();
        h.assertTrue(c.socialSequence() == 1 && CompanionConversation.isLine(said) && !CompanionConversation.isUrgent(said),
                "The lightning got no ready line: " + said);
        h.assertTrue(Event.LIGHTNING.lines().contains(CompanionConversation.stripLine(said)), "Not a lightning line: " + said);
        h.succeed();
    }

    /** The player faces +z (yRot 0); a zombie after him stands at the given offset, Oleg beside him. */
    private static net.minecraft.world.entity.monster.Zombie zombieAfter(GameTestHelper h, Rig rig, double dx, double dz) {
        var c = rig.companion(); var p = rig.player();
        p.teleportTo(c.getX() + 1, c.getY(), c.getZ()); p.setYRot(0); p.setXRot(0);
        var zombie = h.spawn(EntityType.ZOMBIE, 17, 1, 16);
        zombie.setNoAi(true);
        zombie.moveTo(p.getX() + dx, p.getY(), p.getZ() + dz);
        zombie.setTarget(p);
        readyToTalk(h, c, null);
        c.tickCount = 398;
        return zombie;
    }

    @GameTest(template = "tall_tree", batch = "instant_behind", timeoutTicks = 120)
    public static void monsterBehindThePlayerIsCalledOutAtOnceAndOnlyOnceInAWhile(GameTestHelper h) {
        var rig = rig(h); var c = rig.companion();
        var zombie = zombieAfter(h, rig, 0, -4);
        h.runAfterDelay(5, () -> {
            String said = c.socialObservation();
            h.assertTrue(c.socialSequence() == 1 && CompanionConversation.isWarning(said), "No call behind the player: " + said);
            h.assertTrue(Event.BEHIND.lines().contains(CompanionConversation.stripLine(said)), "Not a behind line: " + said);
            // The next social tick, a few seconds on: inside the interval, so no second call.
            c.tickCount = 438;
            h.runAfterDelay(5, () -> {
                zombie.discard();
                h.assertTrue(c.socialSequence() == 1, "A second call inside the interval: " + c.socialObservation());
                h.succeed();
            });
        });
    }

    @GameTest(template = "tall_tree", batch = "instant_front", timeoutTicks = 100)
    public static void noCallForAMonsterInFrontOfThePlayer(GameTestHelper h) {
        var rig = rig(h); var c = rig.companion();
        var zombie = zombieAfter(h, rig, 0, 4);
        h.runAfterDelay(5, () -> {
            zombie.discard();
            h.assertTrue(!Event.BEHIND.lines().contains(CompanionConversation.stripLine(c.socialObservation())), "Called out a monster in front: " + c.socialObservation());
            h.succeed();
        });
    }

    @GameTest(template = "tall_tree", batch = "instant_not_after", timeoutTicks = 100)
    public static void noCallForAMonsterBehindNotAfterThePlayerOrTooFar(GameTestHelper h) {
        var rig = rig(h); var c = rig.companion(); var p = rig.player();
        var idle = zombieAfter(h, rig, 0, -4);
        idle.setTarget(null);
        var far = h.spawn(EntityType.ZOMBIE, 17, 1, 16);
        far.setNoAi(true);
        far.moveTo(p.getX() + 1, p.getY(), p.getZ() - 9);
        far.setTarget(p);
        h.runAfterDelay(5, () -> {
            idle.discard(); far.discard();
            h.assertTrue(!Event.BEHIND.lines().contains(CompanionConversation.stripLine(c.socialObservation())), "Called out a monster not after the player or too far: " + c.socialObservation());
            h.succeed();
        });
    }

    @GameTest(template = "tall_tree", batch = "instant_wall", timeoutTicks = 100)
    public static void noCallForAMonsterBehindAWallHeCannotSee(GameTestHelper h) {
        var rig = rig(h); var c = rig.companion();
        for (int y = 1; y < 4; y++) for (int x = 10; x < 24; x++) h.setBlock(new BlockPos(x, y, 14), Blocks.STONE);
        var zombie = zombieAfter(h, rig, 0, -4);
        h.runAfterDelay(5, () -> {
            zombie.discard();
            h.assertTrue(c.socialSequence() == 0, "Called out a monster he cannot see: " + c.socialObservation());
            h.succeed();
        });
    }

    @GameTest(template = "tall_tree", batch = "instant_once", timeoutTicks = 500)
    public static void eachMonsterBehindIsCalledOutOnlyOnceHoweverLongItStays(GameTestHelper h) {
        var rig = rig(h); var c = rig.companion();
        var first = zombieAfter(h, rig, 0, -4);
        // Oleg hits it and the sun burns it: it must still stand there for the test to mean anything.
        first.setInvulnerable(true);
        // Past several social ticks and the five-second interval: still one line for the same zombie.
        h.runAfterDelay(300, () -> {
            h.assertTrue(first.isAlive(), "The zombie behind did not live to the check");
            h.assertTrue(c.socialSequence() == 1, "The same monster was called out again: " + c.socialSequence());
            var p = rig.player();
            var second = h.spawn(EntityType.ZOMBIE, 17, 1, 16);
            second.setNoAi(true);
            second.moveTo(p.getX() + 1, p.getY(), p.getZ() - 4);
            second.setTarget(p);
            h.runAfterDelay(50, () -> {
                first.discard(); second.discard();
                h.assertTrue(c.socialSequence() == 2, "A second monster got no call: " + c.socialSequence());
                h.succeed();
            });
        });
    }

    /** Game 31.12: «Сзади!» every few seconds as one enderman after another turned on the player. */
    @GameTest(template = "tall_tree", batch = "instant_kind", timeoutTicks = 300)
    public static void anotherMonsterOfTheSameKindBehindIsNotCalledAtOnceAndAnotherKindIs(GameTestHelper h) {
        var rig = rig(h); var c = rig.companion(); var p = rig.player();
        var first = zombieAfter(h, rig, 0, -4);
        first.setInvulnerable(true);
        h.runAfterDelay(5, () -> {
            h.assertTrue(c.socialSequence() == 1, "No first call: " + c.socialSequence());
            first.discard();
            var second = h.spawn(EntityType.ZOMBIE, 17, 1, 16);
            second.setNoAi(true); second.setInvulnerable(true);
            second.moveTo(p.getX() + 1, p.getY(), p.getZ() - 4);
            second.setTarget(p);
            // Past the five seconds of any call behind, inside the pause for the same kind.
            h.runAfterDelay(150, () -> {
                second.discard();
                h.assertTrue(c.socialSequence() == 1, "The same threat called again: " + c.socialObservation());
                var other = h.spawn(EntityType.HUSK, 17, 1, 16);
                other.setNoAi(true); other.setInvulnerable(true);
                other.moveTo(p.getX() + 1, p.getY(), p.getZ() - 4);
                other.setTarget(p);
                h.runAfterDelay(45, () -> {
                    other.discard();
                    h.assertTrue(c.socialSequence() == 2, "Another kind got no call: " + c.socialSequence());
                    h.succeed();
                });
            });
        });
    }

    @GameTest(template = "tall_tree", batch = "instant_gap", timeoutTicks = 200)
    public static void aCallBehindWaitsForACreeperWarningToBeHeardThrough(GameTestHelper h) {
        var rig = rig(h); var c = rig.companion();
        var creeper = h.spawn(EntityType.CREEPER, 20, 1, 16);
        creeper.setNoAi(false);
        creeper.ignite();
        h.runAfterDelay(3, () -> {
            creeper.discard();
            h.assertTrue(c.socialSequence() == 1, "No creeper warning: " + c.socialSequence());
            var zombie = zombieAfter(h, rig, 0, -4);
            h.runAfterDelay(5, () -> {
                h.assertTrue(c.socialSequence() == 1, "Cut the creeper warning off at once: " + c.socialObservation());
                h.runAfterDelay(70, () -> {
                    c.tickCount = 398;
                    h.runAfterDelay(5, () -> {
                        zombie.discard();
                        h.assertTrue(c.socialSequence() == 2 && Event.BEHIND.lines().contains(CompanionConversation.stripLine(c.socialObservation())),
                                "No call once the gap was over: " + c.socialObservation());
                        h.succeed();
                    });
                });
            });
        });
    }

    @GameTest(template = "tall_tree", batch = "instant_behind_first", timeoutTicks = 120)
    public static void aCreeperHissRightAfterABehindCallIsStillWarnedOf(GameTestHelper h) {
        var rig = rig(h); var c = rig.companion();
        var zombie = zombieAfter(h, rig, 0, -4);
        h.runAfterDelay(5, () -> {
            h.assertTrue(c.socialSequence() == 1 && Event.BEHIND.lines().contains(CompanionConversation.stripLine(c.socialObservation())),
                    "No call behind the player: " + c.socialObservation());
            // The hiss is heard once: a warning held back now would never come.
            var creeper = h.spawn(EntityType.CREEPER, 20, 1, 16);
            creeper.setNoAi(false);
            creeper.ignite();
            h.runAfterDelay(3, () -> {
                creeper.discard(); zombie.discard();
                String said = c.socialObservation();
                h.assertTrue(c.socialSequence() == 2 && Event.CREEPER.lines().contains(CompanionConversation.stripLine(said)),
                        "The hiss after a call behind was lost: " + said);
                h.succeed();
            });
        });
    }

    /**
     * Ticket 40: the «хм» before a slow answer is on by default, takes only a line whose audio is ready, never the one last heard,
     * and every line comes up; with no other ready line he says nothing rather than repeat himself.
     */
    @GameTest(template = "empty")
    public static void theFillerBeforeASlowAnswerVariesItsLine(GameTestHelper h) {
        var lines = dev.aicompanion.client.CompanionFillerLines.LINES;
        var fillers = new dev.aicompanion.client.CompanionFillerLines();
        var random = new java.util.Random(40);
        h.assertTrue(fillers.next(random, i -> false) == -1, "A filler line was said with no audio ready");
        var heard = new java.util.HashSet<Integer>();
        int last = -1;
        for (int i = 0; i < 200; i++) {
            int line = fillers.next(random, index -> index != 2);
            h.assertTrue(line >= 0 && line != last && line != 2, "Wrong filler line after " + last + ": " + line);
            heard.add(line); last = line;
        }
        h.assertTrue(heard.size() == lines.size() - 1, "Not every ready filler line came up: " + heard);
        int only = last;
        h.assertTrue(fillers.next(random, index -> index == only) == -1, "The line last heard was said again");
        h.assertTrue(dev.aicompanion.OpenRouterConfig.THINKING_SOUND.getDefault(), "The filler is off by default");
        h.succeed();
    }

    /**
     * Oleg-Soroko, #453: a synthesis that fails to even start (Inworld cannot put a key with Cyrillic in a header) threw out of the
     * filler's preparation, past the model request. Now it is a line not ready, and only its class is reported. Ordered again only
     * once the settings (a voice, a key) change.
     */
    @GameTest(template = "empty")
    public static void aFillerSynthesisThatCannotStartDoesNotKeepTheRequestFromTheModel(GameTestHelper h) {
        var reports = new java.util.ArrayList<String>();
        var fillers = new dev.aicompanion.client.CompanionFillerLines(() -> 0, (reason, error) -> reports.add(reason + ":" + error));
        var moment = new Moment();
        moment.voice = "inworld|Ashley|";
        try {
            fillers.prepare("inworld|Ashley|", "k1", () -> "k1", line -> { throw new IllegalArgumentException("Illegal header value: ключ-тест"); });
        } catch (RuntimeException error) { h.fail("The synthesis error got out of the preparation: " + error); return; }
        h.assertTrue(reports.equals(java.util.List.of("synthesis_not_started:IllegalArgumentException")), "Not the class name only: " + reports);
        h.assertTrue(fillers.say("inworld|Ashley|", moment.wanted(), new java.util.Random(1), (line, wav, mayStart) -> {
            h.fail("A line that never started was played"); return null;
        }) == null, "A line was said with no audio");
        var asked = new java.util.ArrayList<String>();
        fillers.prepare("inworld|Ashley|", "k2", () -> "k2", line -> { asked.add(line); return java.util.concurrent.CompletableFuture.completedFuture(new byte[] {1}); });
        h.assertTrue(asked.size() == 4, "The lines were not tried again with another key: " + asked);
        h.assertTrue(fillers.say("inworld|Ashley|", moment.wanted(), new java.util.Random(1), (line, wav, mayStart) -> java.util.concurrent.CompletableFuture.completedFuture(null)) != null,
                "No line was said after the second try");
        h.succeed();
    }

    /** What a message of the player orders of a filler: the lines asked of the synthesis, with {@code made} said of each. */
    private static int ordered(dev.aicompanion.client.CompanionFillerLines fillers, String settings,
            java.util.function.Function<String, java.util.concurrent.CompletableFuture<byte[]>> made) {
        var asked = new int[1];
        fillers.prepare("inworld|Ashley|", settings, () -> settings, line -> { asked[0]++; return made.apply(line); });
        return asked[0];
    }

    /**
     * #453 review: a wrong key, a quota or no network failed the lines, and every message of the player ordered four more requests.
     * Now a failure orders nothing until the voice, provider or key changes (the settings hash), or ten minutes passed; one request
     * is ordered at a time, so the failure costs one, and only the class name of the error is reported.
     */
    @GameTest(template = "empty")
    public static void aFailedFillerIsNotOrderedAgainBeforeTheSettingsChange(GameTestHelper h) {
        var now = new long[1];
        var reports = new java.util.ArrayList<String>();
        var fillers = new dev.aicompanion.client.CompanionFillerLines(() -> now[0], (reason, error) -> reports.add(reason + ":" + error));
        java.util.function.Function<String, java.util.concurrent.CompletableFuture<byte[]>> refused = line ->
                java.util.concurrent.CompletableFuture.failedFuture(new IllegalStateException("401 key=секрет"));
        h.assertTrue(ordered(fillers, "k1", refused) == 1, "The first message did not order one line, or ordered more than one");
        h.assertTrue(reports.equals(java.util.List.of("synthesis_failed:IllegalStateException")), "Not the class name only: " + reports);
        for (int message = 0; message < 5; message++)
            h.assertTrue(ordered(fillers, "k1", refused) == 0, "A failed line was ordered again by message " + message);
        now[0] = dev.aicompanion.client.CompanionFillerLines.RETRY_MS - 1;
        h.assertTrue(ordered(fillers, "k1", refused) == 0, "A failed line was ordered again before the pause passed");
        h.assertTrue(ordered(fillers, "k2", refused) == 1, "The settings changed, yet nothing was ordered");
        h.assertTrue(ordered(fillers, "k2", refused) == 0, "The new settings failed and were ordered again at once");
        now[0] += dev.aicompanion.client.CompanionFillerLines.RETRY_MS;
        h.assertTrue(ordered(fillers, "k2", refused) == 1, "After the pause the failed line was not tried again");
        h.succeed();
    }

    /**
     * #453 review: the system voice speaks on one thread, and four lines ordered at once held a creeper's warning behind them. Now
     * the next line is ordered only after the previous is ready, however many messages come meanwhile.
     */
    @GameTest(template = "empty")
    public static void fillerLinesAreOrderedOneAtATime(GameTestHelper h) {
        var fillers = new dev.aicompanion.client.CompanionFillerLines();
        var pending = new java.util.ArrayDeque<java.util.concurrent.CompletableFuture<byte[]>>();
        var total = new int[1];
        java.util.function.Function<String, java.util.concurrent.CompletableFuture<byte[]>> slow = line -> {
            var made = new java.util.concurrent.CompletableFuture<byte[]>();
            total[0]++;
            pending.add(made);
            return made;
        };
        for (int ready = 0; ready < 4; ready++) {
            ordered(fillers, "k1", slow);
            ordered(fillers, "k1", slow); // another message while the line is still being made
            h.assertTrue(total[0] == ready + 1 && pending.size() == 1, "Not one line alone in the queue: ordered " + total[0] + ", waiting " + pending.size());
            pending.poll().complete(new byte[] {1});
            h.assertTrue(total[0] == Math.min(ready + 2, 4), "The next line was not ordered once the previous was ready: " + total[0]);
        }
        h.assertTrue(ordered(fillers, "k1", slow) == 0 && total[0] == 4, "A line was ordered with all four ready");
        h.succeed();
    }

    /**
     * #453 review: the voice changed from A to B while a line of A was being made, and B failed. The line of A, ready or failed later,
     * orders nothing more of A and does not end the pause of B.
     */
    @GameTest(template = "empty")
    public static void aLateLineOfTheFormerVoiceOrdersNothingAndLeavesThePause(GameTestHelper h) {
        for (boolean ready : new boolean[] {true, false}) {
            var fillers = new dev.aicompanion.client.CompanionFillerLines(() -> 0, (reason, error) -> { });
            var late = new java.util.concurrent.CompletableFuture<byte[]>();
            int[] a = {0}, b = {0};
            Runnable toA = () -> fillers.prepare("A|", "a", () -> "a", line -> a[0]++ == 0 ? late : java.util.concurrent.CompletableFuture.completedFuture(new byte[] {1}));
            Runnable toB = () -> fillers.prepare("B|", "b", () -> "b", line -> { b[0]++; return java.util.concurrent.CompletableFuture.failedFuture(new IllegalStateException()); });
            toA.run(); toB.run(); toB.run();
            h.assertTrue(a[0] == 1 && b[0] == 1, "Before the late line: A " + a[0] + ", B " + b[0]);
            if (ready) late.complete(new byte[] {1}); else late.completeExceptionally(new IllegalStateException());
            h.assertTrue(a[0] == 1, "The late line of the former voice ordered more of it: " + a[0]);
            toB.run();
            h.assertTrue(b[0] == 1, "The late line of the former voice ended the pause of the new one: " + b[0]);
            toA.run();
            h.assertTrue(a[0] == (ready ? 4 : 5), "Back at the former voice its lines are not made: " + a[0]);
        }
        h.succeed();
    }

    /**
     * #453 review: the player changed the voice or the key, or turned «Хм.» off, while a line was being made and wrote nothing since:
     * the finished line orders no more with the former settings.
     */
    @GameTest(template = "empty")
    public static void aLineReadyAfterTheSettingsChangedOrdersNoMore(GameTestHelper h) {
        for (String now : new String[] {"b", null, "a"}) {
            var fillers = new dev.aicompanion.client.CompanionFillerLines(() -> 0, (reason, error) -> { });
            var late = new java.util.concurrent.CompletableFuture<byte[]>();
            int[] orders = {0};
            String[] settings = {"a"};
            fillers.prepare("A|", "a", () -> settings[0], line -> orders[0]++ == 0 ? late : java.util.concurrent.CompletableFuture.completedFuture(new byte[] {1}));
            settings[0] = now;
            late.complete(new byte[] {1});
            h.assertTrue(orders[0] == ("a".equals(now) ? 4 : 1), "With the settings " + now + " now the line of \"a\" ordered " + orders[0] + " lines in all");
        }
        h.succeed();
    }

    /**
     * #453 review: a line that was made but cannot be decoded or played stayed «ready» for ever, and he fell silent with nothing in
     * the journal. Now it is dropped and reported (the class name only); it is not ordered at once, but after the settings change.
     */
    @GameTest(template = "empty")
    public static void aFillerThatCannotBePlayedIsDroppedAndReported(GameTestHelper h) {
        var reports = new java.util.ArrayList<String>();
        var fillers = new dev.aicompanion.client.CompanionFillerLines(() -> 0, (reason, error) -> reports.add(reason + ":" + error));
        java.util.function.Function<String, java.util.concurrent.CompletableFuture<byte[]>> made = line ->
                java.util.concurrent.CompletableFuture.completedFuture(new byte[] {1});
        h.assertTrue(ordered(fillers, "k1", made) == 4, "The four lines were not made");
        var moment = new Moment();
        moment.voice = "inworld|Ashley|";
        var broken = new String[1];
        var played = fillers.say("inworld|Ashley|", moment.wanted(), new java.util.Random(3), (line, wav, mayStart) -> {
            broken[0] = line;
            return java.util.concurrent.CompletableFuture.failedFuture(new java.io.IOException("not a wav, key=секрет"));
        });
        h.assertTrue(played != null && played.isCompletedExceptionally(), "The failure of the sound did not reach the caller");
        h.assertTrue(reports.equals(java.util.List.of("playback_failed:IOException")), "Not reported by the class name only: " + reports);
        var heard = new java.util.HashSet<String>();
        for (int i = 0; i < 100; i++)
            fillers.say("inworld|Ashley|", moment.wanted(), new java.util.Random(i), (line, wav, mayStart) -> {
                heard.add(line); return java.util.concurrent.CompletableFuture.completedFuture(null);
            });
        h.assertTrue(heard.size() == 3 && !heard.contains(broken[0]), "The line that failed was said again: " + heard);
        h.assertTrue(ordered(fillers, "k1", made) == 0, "The line that failed to play was ordered again at once");
        var again = new java.util.ArrayList<String>();
        h.assertTrue(ordered(fillers, "k2", line -> { again.add(line); return made.apply(line); }) == 1 && again.equals(java.util.List.of(broken[0])),
                "After the settings changed not only the dropped line was made again: " + again);
        h.succeed();
    }

    /** What the player does while the sound of a «хм» is decoded, as the game asks it: his request still waited for, the voice, speech. */
    private static final class Moment {
        boolean waited = true, speaking;
        String voice = "windows|ru|";
        dev.aicompanion.client.CompanionFillerLines.Wanted wanted() { return new dev.aicompanion.client.CompanionFillerLines.Wanted(() -> waited, () -> voice, () -> speaking); }
    }

    private static final dev.aicompanion.client.CompanionFillerLines.Wanted SAYING = new Moment().wanted();

    /** The first try of {@code fillers} in a moment: the start check it hands to the player, null when it plays nothing. */
    private static java.util.function.BooleanSupplier handedStartCheck(Moment moment) {
        var fillers = new dev.aicompanion.client.CompanionFillerLines();
        fillers.prepare("windows|ru|", "k", () -> "k", line -> java.util.concurrent.CompletableFuture.completedFuture(new byte[] {1}));
        var check = new java.util.function.BooleanSupplier[1];
        fillers.say("windows|ru|", moment.wanted(), new java.util.Random(2), (line, wav, mayStart) -> { check[0] = mayStart; return java.util.concurrent.CompletableFuture.completedFuture(null); });
        return check[0];
    }

    /**
     * Oleg-Soroko, #453: between the 0.7 s timer and the start of the sound (decoding) he said «стоп», or turned «Хм» off: the check
     * before the start asked only whether he was speaking. Now it is asked of that request: still waited for (not cancelled, same
     * session, switch on). Control: a warning that began meanwhile still keeps it from starting, and with nothing changed it starts.
     */
    @GameTest(template = "empty")
    public static void aFillerDoesNotStartForARequestNoLongerWaitedFor(GameTestHelper h) {
        var moment = new Moment();
        var check = handedStartCheck(moment);
        h.assertTrue(check != null && check.getAsBoolean(), "Nothing changed, yet the filler may not start");
        moment.waited = false;
        h.assertFalse(check.getAsBoolean(), "The filler started after «стоп» or the switch off");
        moment.waited = true;
        h.assertTrue(check.getAsBoolean(), "The filler did not start once its request was waited for again");
        moment.speaking = true;
        h.assertFalse(check.getAsBoolean(), "The filler started over a warning that began meanwhile");
        var cancelled = new Moment();
        cancelled.waited = false;
        h.assertTrue(handedStartCheck(cancelled) == null, "A filler was played for a request already cancelled");
        var talking = new Moment();
        talking.speaking = true;
        h.assertTrue(handedStartCheck(talking) == null, "A filler was played over his speech");
        h.succeed();
    }

    /**
     * Oleg-Soroko, #453: the system voice turned off (or another chosen) within the 0.7 s: the filler still sounded in the voice the
     * request was asked with. Now the voice chosen at the start must be that one.
     */
    @GameTest(template = "empty")
    public static void aFillerInAVoiceNoLongerChosenDoesNotSound(GameTestHelper h) {
        var moment = new Moment();
        var check = handedStartCheck(moment);
        moment.voice = null;
        h.assertFalse(check.getAsBoolean(), "The filler sounded after his voice was turned off");
        moment.voice = "inworld|Ashley|";
        h.assertFalse(check.getAsBoolean(), "The filler sounded in an old voice after another was chosen");
        moment.voice = "windows|ru|";
        h.assertTrue(check.getAsBoolean(), "The filler did not sound in the voice that is still chosen");
        var gone = new Moment();
        gone.voice = null;
        h.assertTrue(handedStartCheck(gone) == null, "A filler was played with his voice already off");
        h.succeed();
    }

    /**
     * A call behind, then a creeper's hiss, both of their audio ready before the client's next frame: the two sounds wait to start in
     * that frame, and only the creeper warning is heard, not the two voices at once (Oleg-Soroko, #391). A newer warning whose audio
     * comes after the older one has started still starts, cutting it. An older warning whose audio is decoded after the newer one's is
     * not heard at all.
     */
    @GameTest(template = "empty")
    public static void ofTwoWarningsDueToStartInOneFrameOnlyTheNewerIsHeard(GameTestHelper h) throws Exception {
        var oneFrame = new CompanionWarningTurns();
        int behind = oneFrame.ask(), creeper = oneFrame.ask();
        h.assertTrue(oneFrame.ready(behind, voice(4800)) != null && oneFrame.ready(creeper, voice(4800)) != null, "A warning was dropped before its sound was due");
        h.assertFalse(oneFrame.startsNow(behind), "The call behind started in the same frame as the creeper warning");
        h.assertTrue(oneFrame.startsNow(creeper), "The creeper warning did not start");
        var later = new CompanionWarningTurns();
        behind = later.ask(); creeper = later.ask();
        h.assertTrue(later.ready(behind, voice(4800)) != null && later.startsNow(behind), "The call behind did not start while it was the newest");
        h.assertTrue(later.ready(creeper, voice(4800)) != null && later.startsNow(creeper), "The creeper warning, ready later, did not start");
        var overtaken = new CompanionWarningTurns();
        behind = overtaken.ask(); creeper = overtaken.ask();
        h.assertTrue(overtaken.ready(creeper, voice(4800)) != null, "The creeper warning was dropped though it was the newest");
        h.assertTrue(overtaken.ready(behind, voice(4800)) == null, "The call behind, decoded after the creeper warning, was not dropped");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void aNewerWarningWhoseAudioDoesNotDecodeLeavesTheOlderOneHeard(GameTestHelper h) throws Exception {
        // Both synthesized before the client's next frame; the creeper line came back as a WAV header without samples (#417).
        var turns = new CompanionWarningTurns();
        int behind = turns.ask(), creeper = turns.ask();
        h.assertTrue(turns.ready(behind, voice(4800)) != null, "The call behind was dropped before the creeper audio came");
        try { turns.ready(creeper, voice(0)); h.fail("Audio without samples decoded"); }
        catch (java.io.IOException empty) { }
        h.assertTrue(turns.startsNow(behind), "Neither is heard: the creeper audio did not decode, yet it dropped the call behind");
        h.succeed();
    }

    /**
     * A reply ready while a warning sounds waits for its end and does not talk over it. A newer warning cuts the older one before it
     * sounds itself: the reply still waits for the newer one. With no warning it starts at once.
     */
    @GameTest(template = "empty")
    public static void aReplyReadyWhileAWarningSoundsStartsOnlyAfterIt(GameTestHelper h) {
        var turns = new CompanionWarningTurns();
        var client = new java.util.ArrayDeque<Runnable>();
        var started = new java.util.concurrent.atomic.AtomicInteger();
        Runnable reply = new Runnable() { @Override public void run() { if (!turns.holds(client::add, this)) started.incrementAndGet(); } };
        reply.run();
        h.assertTrue(started.get() == 1, "A reply waited with no warning sounding");
        var older = new java.util.concurrent.CompletableFuture<Void>();
        var newer = new java.util.concurrent.CompletableFuture<Void>();
        turns.sounds(older);
        reply.run();
        h.assertTrue(started.get() == 1 && client.isEmpty(), "A reply started on top of a warning");
        older.complete(null);
        h.assertTrue(started.get() == 1, "The reply started before the warning that cut the older one could sound");
        turns.sounds(newer);
        client.remove().run();
        h.assertTrue(started.get() == 1 && client.isEmpty(), "A reply started on top of the newer warning");
        newer.complete(null);
        client.remove().run();
        h.assertTrue(started.get() == 2 && client.isEmpty(), "The reply did not start once after the warning");
        h.succeed();
    }

    /** A voice WAV of so many bytes of silent 16-bit samples; 0 gives a whole header with no samples. */
    private static byte[] voice(int bytes) throws java.io.IOException {
        var format = new javax.sound.sampled.AudioFormat(24000, 16, 1, true, false);
        var wav = new java.io.ByteArrayOutputStream();
        try (var samples = new javax.sound.sampled.AudioInputStream(new java.io.ByteArrayInputStream(new byte[bytes]), format, bytes / 2)) {
            javax.sound.sampled.AudioSystem.write(samples, javax.sound.sampled.AudioFileFormat.Type.WAVE, wav);
        }
        return wav.toByteArray();
    }

    @GameTest(template = "empty")
    public static void everyLineIsAMurmurAndADeckNeverRepeatsInARow(GameTestHelper h) {
        var lines = new CompanionInstantLines();
        var random = RandomSource.create(7);
        for (Event event : Event.values()) {
            h.assertTrue(event.lines().size() >= 3, "Too small a deck: " + event);
            // A question would leave an open question behind and hold back his remarks until the player answers.
            for (String line : event.lines())
                h.assertTrue(CompanionConversation.fitsMurmur(line) && !line.contains("?"), "Not a murmur without a question: " + line);
            if (event.first() != null) h.assertTrue(CompanionConversation.fitsMurmur(event.first()), "Not a murmur: " + event.first());
            String previous = null;
            // The first-time line is no card of the deck: say it up front so the rounds below are whole decks.
            if (event.first() != null) { h.assertTrue(event.first().equals(lines.next(event, random)), "No first-time line first"); lines.said(event); previous = event.first(); }
            for (int round = 0; round < 5; round++) {
                var seen = new HashSet<String>();
                for (int i = 0; i < event.lines().size(); i++) {
                    String line = lines.next(event, random);
                    lines.said(event);
                    h.assertTrue(!line.equals(previous), "Twice in a row: " + line);
                    h.assertTrue(seen.add(line), "Again before the deck was through: " + line);
                    previous = line;
                }
            }
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void firstTimeLineWaitsUntilSaidAndSurvivesASave(GameTestHelper h) {
        var lines = new CompanionInstantLines();
        var random = RandomSource.create(3);
        // An old save has no record of first times: the first-time line is still ahead.
        lines.load(new CompoundTag());
        h.assertTrue(Event.DIAMOND.first().equals(lines.next(Event.DIAMOND, random)), "No first-time line in an old save");
        h.assertTrue(Event.DIAMOND.first().equals(lines.next(Event.DIAMOND, random)), "A first-time line never said was spent");
        lines.said(Event.DIAMOND);
        var tag = new CompoundTag(); lines.save(tag);
        var loaded = new CompanionInstantLines(); loaded.load(tag);
        h.assertTrue(Event.DIAMOND.lines().contains(loaded.next(Event.DIAMOND, random)), "The first-time line came after a load");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void warningIsTakenOverAnOpenQuestionButNotWhenStale(GameTestHelper h) {
        String warning = CompanionConversation.URGENT_MARK + CompanionConversation.LINE_MARK + "Крипер!";
        h.assertTrue(CompanionConversation.isWarning(warning) && CompanionConversation.isLine(warning), "A warning was not recognised");
        h.assertTrue("Крипер!".equals(CompanionConversation.stripLine(warning)), "Marks left in: " + CompanionConversation.stripLine(warning));
        h.assertTrue(!CompanionConversation.isWarning(CompanionConversation.URGENT_MARK + "Товарищ погиб."), "A HIGH fact taken for a warning");
        h.assertTrue(!CompanionConversation.isLine("Начался дождь."), "A fact for the model taken for a ready line");
        var c = new CompanionConversation(); c.reset(0, 0);
        long t = 5_000;
        c.delivered("Пойдём в шахту?", t, 0);
        h.assertTrue(c.awaitingAnswer(), "No open question");
        h.assertTrue(!c.takeObservation(1, 0, t, false, false, 0, true) && c.urgentPending(t) == 1, "No pending urgent fact");
        h.assertTrue(c.takeWarning(2, 0), "A fresh warning waited for an answer");
        h.assertTrue(c.urgentPending(t) == 1, "The warning dropped the pending urgent fact");
        h.assertTrue(!c.takeWarning(2, 0), "The same warning was taken twice");
        h.assertTrue(!c.takeWarning(3, CompanionConversation.WARNING_FRESH + 1), "A stale warning was taken");
        h.succeed();
    }

    /** Pacing run out and, unlike a fresh companion, no topic seen in the last twenty minutes. */
    private static void readyToTalk(GameTestHelper h, CompanionEntity c, CompoundTag saved) {
        if (saved == null) { saved = new CompoundTag(); c.addAdditionalSaveData(saved); }
        var cadence = new CompoundTag(); cadence.putLong("Next", h.getLevel().getGameTime());
        saved.put("SocialCadence", cadence);
        c.readAdditionalSaveData(saved);
    }

    private static Rig rig(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        var c = h.spawn(AICompanionMod.COMPANION.get(), 16, 1, 16);
        var p = h.makeMockServerPlayerInLevel();
        p.teleportTo(c.getX() - 3, c.getY(), c.getZ() - 3);
        c.setOwnerId(p.getUUID());
        p.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(p);
        c.setFollowing(false); c.setLifestyle(false, true); c.tickCount = 300;
        return new Rig(c, p);
    }
}
