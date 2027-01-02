package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.CompanionConversation;
import dev.aicompanion.OpenRouterConfig;
import dev.aicompanion.entity.CompanionBond;
import dev.aicompanion.entity.CompanionBonds;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.entity.CompanionGrumble;
import dev.aicompanion.entity.CompanionGrumble.Step;
import dev.aicompanion.entity.CompanionInstantLines.Event;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The owner hits Oleg: a ready word and a turn of the head, a softer one in a fight, an odd grudge when offended; no model request. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionGrumbleTests {
    private static final long MINUTE = 20 * 60, FIGHT_GAP = 20 * 30;

    private record Rig(CompanionEntity companion, ServerPlayer player) { }

    @GameTest(template = "empty")
    public static void theWordsGrowWithEachBlowAndFallSilentUntilAMinuteWithoutOne(GameTestHelper h) {
        var g = new CompanionGrumble();
        long t = 5000;
        h.assertTrue(g.hit(t, false) == Step.FIRST, "The first blow got no first word");
        h.assertTrue(g.hit(t + 30 * 20, false) == Step.AGAIN, "The second blow in a minute got no «enough»");
        h.assertTrue(g.hit(t + 59 * 20, false) == Step.AGAIN, "The third blow in a minute got no «enough»");
        h.assertTrue(g.hit(t + 100 * 20, false) == Step.NONE, "The fourth blow got a word");
        // Each blow in silence starts the minute again, so the silence holds while he is hit more often than a minute apart.
        h.assertTrue(g.hit(t + 150 * 20, false) == Step.NONE, "A blow less than a minute after the last got a word");
        h.assertTrue(g.hit(t + 150 * 20 + MINUTE, false) == Step.FIRST, "A minute without a blow did not begin it again");
        h.assertTrue(g.hit(t + 150 * 20 + MINUTE + 5, false) == Step.AGAIN, "The ladder did not go on from the first word");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void inAFightItIsOnlyIAmOneOfYoursAtMostOnceInHalfAMinuteAndTheLadderStandsStill(GameTestHelper h) {
        var g = new CompanionGrumble();
        h.assertTrue(g.hit(1000, true) == Step.FOE, "No «I am yours» in a fight");
        h.assertTrue(g.hit(1000 + FIGHT_GAP - 1, true) == Step.NONE, "A second «I am yours» inside half a minute");
        h.assertTrue(g.hit(1000 + FIGHT_GAP, true) == Step.FOE, "No «I am yours» half a minute on");
        h.assertTrue(g.hit(1000 + FIGHT_GAP + 10, false) == Step.FIRST, "A blow in a fight moved the ladder");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void withTheSwitchOffNothingIsSaidNorCounted(GameTestHelper h) {
        var g = new CompanionGrumble();
        g.setOn(false);
        h.assertTrue(g.hit(1000, false) == Step.NONE && g.hit(1010, true) == Step.NONE, "A word with the switch off");
        g.setOn(true);
        h.assertTrue(g.hit(1020, false) == Step.FIRST, "Blows with the switch off were counted");
        h.assertTrue(OpenRouterConfig.HIT_GRUMBLE.getDefault(), "The switch does not open on");
        h.assertTrue(OpenRouterConfig.HIT_GRUMBLE_SECONDS.getDefault() == 60 && OpenRouterConfig.GRUDGE_MINUTES.getDefault() == 5,
                "The grumble pauses do not keep their usual defaults");
        h.succeed();
    }

    @GameTest(template = "tall_tree", batch = "grumble_hit", timeoutTicks = 120)
    public static void theOwnersBlowsGetTheThreeStepsAndTheHeadTurnsToHim(GameTestHelper h) {
        var rig = rig(h); var c = rig.companion(); var p = rig.player();
        readyToTalk(h, c);
        // He looks away from the player first, so a turn is seen.
        p.teleportTo(c.getX() - 3, c.getY(), c.getZ() - 3);
        hit(c, p);
        String first = c.socialObservation();
        h.assertTrue(c.socialSequence() == 1 && CompanionConversation.isWarning(first) && Event.HIT.lines().contains(CompanionConversation.stripLine(first)),
                "No first word for the first blow: " + c.socialSequence() + ", " + first);
        h.runAfterDelay(4, () -> {
            var look = c.getLookControl();
            h.assertTrue(look.isLookingAtTarget() && Math.abs(look.getWantedX() - p.getX()) < 1.5 && Math.abs(look.getWantedZ() - p.getZ()) < 1.5,
                    "He did not turn to the player: " + look.getWantedX() + ", " + look.getWantedZ());
            hit(c, p);
            String again = c.socialObservation();
            h.assertTrue(c.socialSequence() == 2 && Event.HIT_AGAIN.lines().contains(CompanionConversation.stripLine(again)), "No second step for the second blow: " + again);
            h.runAfterDelay(12, () -> {
                hit(c, p);
                h.assertTrue(c.socialSequence() == 3 && Event.HIT_AGAIN.lines().contains(CompanionConversation.stripLine(c.socialObservation())), "No second step for the third blow");
                h.runAfterDelay(12, () -> {
                    hit(c, p);
                    h.assertTrue(c.socialSequence() == 3, "A word for the fourth blow: " + c.socialObservation());
                    h.succeed();
                });
            });
        });
    }

    @GameTest(template = "tall_tree", batch = "grumble_fight", timeoutTicks = 100)
    public static void aBlowInAFightIsIAmOneOfYoursAndTheBondStandsStill(GameTestHelper h) {
        var rig = rig(h); var c = rig.companion(); var p = rig.player();
        readyToTalk(h, c);
        var zombie = h.spawn(EntityType.ZOMBIE, 16, 1, 16);
        zombie.setNoAi(true);
        zombie.setInvulnerable(true);
        zombie.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET));
        zombie.moveTo(c.getX(), c.getY(), c.getZ() + 4);
        int before = bond(h, p).score();
        hit(c, p);
        zombie.discard();
        String said = c.socialObservation();
        h.assertTrue(c.socialSequence() == 1 && Event.HIT_FOE.lines().contains(CompanionConversation.stripLine(said)), "No «I am yours» in the fight: " + c.socialSequence() + ", " + said);
        h.assertTrue(bond(h, p).score() == before, "The bond moved for a blow in a fight: " + bond(h, p).score());
        h.succeed();
    }

    @GameTest(template = "tall_tree", batch = "grumble_fuse", timeoutTicks = 100)
    public static void aBlowWhileAFuseWarningIsHeardDoesNotCutIt(GameTestHelper h) {
        var rig = rig(h); var c = rig.companion(); var p = rig.player();
        readyToTalk(h, c);
        h.getLevel().playSound(null, c.blockPosition(), net.minecraft.sounds.SoundEvents.TNT_PRIMED, net.minecraft.sounds.SoundSource.BLOCKS, 1, 1);
        int warned = c.socialSequence();
        h.assertTrue(warned == 1 && Event.TNT.lines().contains(CompanionConversation.stripLine(c.socialObservation())), "No fuse warning: " + c.socialObservation());
        hit(c, p);
        h.assertTrue(c.socialSequence() == warned, "A blow's word cut the fuse warning: " + c.socialObservation());
        h.succeed();
    }

    @GameTest(template = "tall_tree", batch = "grumble_off", timeoutTicks = 100)
    public static void withTheSwitchOffHeSaysNothingAndAnotherPlayersOrAMobsBlowGetsNoWordEither(GameTestHelper h) {
        var rig = rig(h); var c = rig.companion(); var p = rig.player();
        readyToTalk(h, c);
        var stranger = h.makeMockServerPlayerInLevel();
        stranger.teleportTo(c.getX() + 3, c.getY(), c.getZ() + 3);
        hit(c, stranger);
        var zombie = h.spawn(EntityType.ZOMBIE, 16, 1, 16);
        zombie.setNoAi(true);
        zombie.setInvulnerable(true);
        c.invulnerableTime = 0;
        c.hurt(c.damageSources().mobAttack(zombie), 1);
        zombie.discard();
        h.assertTrue(c.socialSequence() == 0, "A word for a blow by a stranger or a mob: " + c.socialObservation());
        CompanionGrumble.configure(c, false, OpenRouterConfig.HIT_GRUMBLE_SECONDS.getDefault(), OpenRouterConfig.GRUDGE_MINUTES.getDefault());
        hit(c, p);
        h.assertTrue(c.socialSequence() == 0, "A word with the switch off: " + c.socialObservation());
        h.succeed();
    }

    @GameTest(template = "tall_tree", batch = "grumble_grudge", timeoutTicks = 400)
    public static void anOffendedOlegMentionsItOnceInAWhileNearThePlayerAndOthersNeverDo(GameTestHelper h) {
        var rig = rig(h); var c = rig.companion(); var p = rig.player();
        readyToTalk(h, c);
        c.tickCount = 398;
        h.runAfterDelay(8, () -> {
            h.assertTrue(c.socialSequence() == 0, "A grudge from an Oleg who is not offended: " + c.socialObservation());
            offend(h, p);
            h.assertTrue(bond(h, p).tier() == CompanionBond.Tier.OFFENDED, "The setup did not offend him: " + bond(h, p).score());
            readyToTalk(h, c);
            c.tickCount = 598;
            h.runAfterDelay(8, () -> {
                String said = c.socialObservation();
                h.assertTrue(c.socialSequence() == 1 && CompanionConversation.isLine(said) && !CompanionConversation.isUrgent(said)
                        && Event.GRUDGE.lines().contains(CompanionConversation.stripLine(said)), "No grudge from an offended Oleg: " + c.socialSequence() + ", " + said);
                // The next look two hundred ticks on: the pause between two grudges has not run out, however ready he is to talk.
                readyToTalk(h, c);
                c.tickCount = 798;
                h.runAfterDelay(8, () -> {
                    h.assertTrue(c.socialSequence() == 1, "A second grudge inside the pause: " + c.socialObservation());
                    h.succeed();
                });
            });
        });
    }

    @GameTest(template = "tall_tree", batch = "grumble_grudge_far", timeoutTicks = 100)
    public static void anOffendedOlegFarFromThePlayerKeepsHisGrudge(GameTestHelper h) {
        var rig = rig(h); var c = rig.companion(); var p = rig.player();
        offend(h, p);
        readyToTalk(h, c);
        p.teleportTo(c.getX() + 60, c.getY(), c.getZ());
        c.tickCount = 398;
        h.runAfterDelay(8, () -> {
            h.assertTrue(c.socialSequence() == 0, "A grudge said to nobody: " + c.socialObservation());
            h.succeed();
        });
    }

    private static void hit(CompanionEntity c, ServerPlayer by) {
        c.invulnerableTime = 0;
        c.hurt(c.damageSources().playerAttack(by), 1);
    }

    private static CompanionBond bond(GameTestHelper h, ServerPlayer p) { return CompanionBonds.get(h.getLevel().getServer()).bond(p.getUUID()); }

    /** Hits by the player over some days, as the bond rules allow them, until the bond is at the bottom. */
    private static void offend(GameTestHelper h, ServerPlayer p) {
        var bonds = CompanionBonds.get(h.getLevel().getServer());
        for (long day = 0; day < 10 && bond(h, p).tier() != CompanionBond.Tier.OFFENDED; day++) {
            bonds.hitByPlayer(p.getUUID(), day, day * CompanionBond.DAY_TICKS, false);
            bonds.hitByPlayer(p.getUUID(), day, day * CompanionBond.DAY_TICKS + 700, false);
        }
    }

    /** The pacing of his own remarks run out, so only the rule under test holds him back. */
    private static void readyToTalk(GameTestHelper h, CompanionEntity c) {
        var saved = new CompoundTag(); c.addAdditionalSaveData(saved);
        // What he has said is kept (the per-topic pause), only the pacing of the next remark is run out.
        var cadence = saved.contains("SocialCadence") ? saved.getCompound("SocialCadence") : new CompoundTag();
        cadence.putLong("Next", h.getLevel().getGameTime());
        saved.put("SocialCadence", cadence);
        c.readAdditionalSaveData(saved);
    }

    /** Oleg standing, talking on his own, the player four blocks off within earshot. */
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
