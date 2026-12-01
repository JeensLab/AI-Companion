package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.CompanionConversation;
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
            // Saved and loaded again, with the pacing and the twenty minutes per topic run out: the first-time line is spent.
            var saved = new CompoundTag(); c.addAdditionalSaveData(saved);
            readyToTalk(h, c, saved);
            c.tickCount = 598;
            h.runAfterDelay(5, () -> {
                String next = c.socialObservation();
                h.assertTrue(c.socialSequence() == 2 && CompanionConversation.isLine(next), "The second sight got no line: " + next);
                h.assertTrue(Event.DIAMOND.lines().contains(CompanionConversation.stripLine(next)), "The first-time line came again: " + next);
                h.succeed();
            });
        });
    }

    @GameTest(template = "tall_tree", batch = "instant_lightning")
    public static void lightningNearbyGetsAReadyMurmur(GameTestHelper h) {
        var rig = rig(h); var c = rig.companion();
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

    @GameTest(template = "empty")
    public static void everyLineIsAMurmurAndADeckNeverRepeatsInARow(GameTestHelper h) {
        var lines = new CompanionInstantLines();
        var random = RandomSource.create(7);
        for (Event event : Event.values()) {
            h.assertTrue(event.lines().size() >= 3, "Too small a deck: " + event);
            for (String line : event.lines()) h.assertTrue(CompanionConversation.fitsMurmur(line), "Not a murmur: " + line);
            if (event.first() != null) h.assertTrue(CompanionConversation.fitsMurmur(event.first()), "Not a murmur: " + event.first());
            String previous = null;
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
