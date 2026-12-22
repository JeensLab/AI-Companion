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
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.control.LookControl;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** A monster he newly sees: named at once with no model request and glanced at; once in a while for a crowd, never through a wall. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionFoeSightTests {
    private record Rig(CompanionEntity companion, ServerPlayer player) { }

    @GameTest(template = "tall_tree", batch = "foe_seen", timeoutTicks = 100)
    public static void aZombieHeSeesIsNamedAtOnceAndGlancedAt(GameTestHelper h) {
        var c = rig(h).companion();
        var zombie = zombie(h, c, 0, 10);
        h.succeedWhen(() -> {
            String said = c.socialObservation();
            h.assertTrue(c.socialSequence() == 1 && CompanionConversation.isWarning(said), "No word for the zombie he sees: " + said);
            h.assertTrue(CompanionConversation.stripLine(said).toLowerCase(java.util.Locale.ROOT).contains("зомби"), "The zombie is not named: " + said);
            var look = c.getLookControl();
            h.assertTrue(look.isLookingAtTarget() && Math.abs(look.getWantedX() - zombie.getX()) < .5 && Math.abs(look.getWantedZ() - zombie.getZ()) < .5,
                    "He does not look at the zombie: " + look.getWantedX() + ", " + look.getWantedZ());
        });
    }

    @GameTest(template = "tall_tree", batch = "foe_hidden", timeoutTicks = 100)
    public static void noWordForAMonsterOnlyThePlayerSeesNorForANeutralSetOnNobody(GameTestHelper h) {
        var rig = rig(h); var c = rig.companion();
        for (int y = 1; y < 6; y++) for (int x = 6; x < 27; x++) h.setBlock(new BlockPos(x, y, 21), Blocks.STONE);
        var hidden = zombie(h, c, 0, 10);
        // The player is on its side of the wall: it is among the monsters he looks through, but his own eyes do not reach it.
        rig.player().teleportTo(c.getX(), c.getY(), c.getZ() + 8);
        // Neutral, set on neither of them: he would not fight them either.
        var piglin = h.spawn(EntityType.ZOMBIFIED_PIGLIN, 16, 1, 16);
        piglin.setNoAi(true);
        piglin.moveTo(c.getX(), c.getY(), c.getZ() - 6);
        var spider = h.spawn(EntityType.SPIDER, 16, 1, 16);
        spider.setNoAi(true);
        spider.moveTo(c.getX() + 4, c.getY(), c.getZ() - 5);
        h.runAfterDelay(60, () -> {
            hidden.discard(); piglin.discard(); spider.discard();
            h.assertTrue(c.socialSequence() == 0, "A word for a monster he cannot see or a neutral one: " + c.socialObservation());
            h.succeed();
        });
    }

    @GameTest(template = "tall_tree", batch = "foe_crowd", timeoutTicks = 300)
    public static void tenZombiesOneAfterAnotherGetOneWordInAWhile(GameTestHelper h) {
        var c = rig(h).companion();
        var zombies = new java.util.ArrayList<Zombie>();
        for (int i = 0; i < 10; i++) {
            int k = i;
            h.runAfterDelay(1 + 20 * k, () -> zombies.add(zombie(h, c, k - 5, 10)));
        }
        h.runAfterDelay(240, () -> {
            zombies.forEach(Zombie::discard);
            h.assertTrue(c.socialSequence() == 1, "Not one word for the crowd: " + c.socialSequence() + ", " + c.socialObservation());
            h.succeed();
        });
    }

    /**
     * A zombie after the player close behind him and a skeleton, new to Oleg in the same second: «behind you» is heard, then the
     * skeleton is named, once that call is through; never both in one tick, where the client would get only the last. The player
     * turns round at the call: the zombie, now before his eyes and nearer to Oleg, gets no second word.
     */
    @GameTest(template = "tall_tree", batch = "foe_after_behind", timeoutTicks = 200)
    public static void aCallBehindIsHeardFirstAndTheSkeletonSeenWithItIsNamedAfterIt(GameTestHelper h) {
        var rig = rig(h); var c = rig.companion(); var p = rig.player();
        p.teleportTo(c.getX() + 1, c.getY(), c.getZ()); p.setYRot(0); p.setXRot(0);
        var behind = zombie(h, c, 1, -4);
        behind.setTarget(p);
        // He goes for it: it must live on to be the nearest monster when he looks for new ones.
        behind.setInvulnerable(true);
        // Close: this one must stay within his twelve blocks while he fights.
        var ahead = h.spawn(EntityType.SKELETON, 16, 1, 16);
        ahead.setNoAi(true);
        ahead.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET));
        ahead.moveTo(c.getX() - 1, c.getY(), c.getZ() + 6);
        h.runAfterDelay(7, () -> p.setYRot(180));
        c.tickCount = 398;
        var heard = new java.util.ArrayList<String>();
        int[] last = {c.socialSequence()};
        h.onEachTick(() -> {
            int now = c.socialSequence();
            if (now == last[0]) return;
            heard.add((now - last[0] > 1 ? "(" + (now - last[0] - 1) + " hidden) " : "") + CompanionConversation.stripLine(c.socialObservation()));
            last[0] = now;
        });
        h.runAfterDelay(120, () -> {
            behind.discard(); ahead.discard();
            h.assertTrue(heard.size() == 2 && Event.BEHIND.lines().contains(heard.get(0)) && heard.get(1).toLowerCase(java.util.Locale.ROOT).contains("скелет"),
                    "Not «behind you», then the skeleton named: " + heard);
            h.succeed();
        });
    }

    @GameTest(template = "tall_tree", batch = "foe_neutral_after", timeoutTicks = 100)
    public static void aNeutralSetOnThePlayerIsNamed(GameTestHelper h) {
        var rig = rig(h); var c = rig.companion();
        var piglin = h.spawn(EntityType.ZOMBIFIED_PIGLIN, 16, 1, 16);
        piglin.setNoAi(true);
        piglin.moveTo(c.getX(), c.getY(), c.getZ() + 6);
        piglin.setTarget(rig.player());
        // He goes for it: it must live on to the check.
        piglin.setInvulnerable(true);
        h.succeedWhen(() -> h.assertTrue(c.socialSequence() == 1 && CompanionConversation.stripLine(c.socialObservation()).toLowerCase(java.util.Locale.ROOT).contains("пиглин"),
                "No word for a zombified piglin set on the player: " + c.socialObservation()));
    }

    /**
     * A creeper hisses and its fuse goes out before he looks round; a second stands quiet by it, both new to him: the one that hissed
     * is the one warned of and gets no word of its own though nearer; the quiet one is named once the warning is through.
     */
    @GameTest(template = "tall_tree", batch = "foe_by_a_fuse", timeoutTicks = 200)
    public static void aQuietCreeperByAHissingOneIsNamedAfterTheWarning(GameTestHelper h) {
        var c = rig(h).companion();
        // No AI: nothing but the test lights or puts out a fuse, and he leaves them be.
        var hissing = h.spawn(EntityType.CREEPER, 16, 1, 16);
        hissing.setNoAi(true);
        hissing.moveTo(c.getX() + 4, c.getY(), c.getZ());
        var quiet = h.spawn(EntityType.CREEPER, 16, 1, 16);
        quiet.setNoAi(true);
        quiet.moveTo(c.getX() - 1, c.getY(), c.getZ() + 6);
        hissing.setSwellDir(1);
        // The fuse goes out in a few ticks, before his first look, which falls inside the warning.
        c.tickCount = 324;
        h.runAfterDelay(3, () -> hissing.setSwellDir(-1));
        // His eyes in the tick the name is said: on the one named.
        String[] named = {null};
        h.onEachTick(() -> {
            if (named[0] != null || c.socialSequence() < 2) return;
            var look = c.getLookControl();
            named[0] = !look.isLookingAtTarget() ? "nothing" : looksAt(look, quiet) ? "the quiet one" : looksAt(look, hissing) ? "the one that hissed"
                    : look.getWantedX() + ", " + look.getWantedZ();
        });
        h.succeedWhen(() -> {
            String said = c.socialObservation();
            h.assertTrue(c.socialSequence() == 2 && CompanionConversation.stripLine(said).toLowerCase(java.util.Locale.ROOT).contains("крипер"),
                    "No word for the quiet creeper after the warning: " + c.socialSequence() + ", " + said);
            h.assertTrue("the quiet one".equals(named[0]), "The creeper named is not the quiet one: he looks at " + named[0]);
            hissing.discard(); quiet.discard();
        });
    }

    /** The reviewers' scene: the switch for the name is off, a zombie he sees stands in the open: no word, and his eyes stay off it. */
    @GameTest(template = "tall_tree", batch = "foe_switch_off", timeoutTicks = 100)
    public static void withTheNameSwitchOffNoWordNorGlanceForAMonsterHeSees(GameTestHelper h) {
        var c = rig(h).companion();
        CompanionInstantLines.setFoeCalls(c, false, 60);
        var zombie = zombie(h, c, 0, 10);
        // Its groan would turn him by the sound (CompanionAttention), which is not this switch: a zombie without a voice.
        zombie.setSilent(true);
        boolean[] glanced = {false};
        h.onEachTick(() -> glanced[0] |= c.getLookControl().isLookingAtTarget() && looksAt(c.getLookControl(), zombie));
        h.runAfterDelay(80, () -> {
            zombie.discard();
            h.assertTrue(c.socialSequence() == 0, "A word for the zombie with the switch off: " + c.socialObservation());
            h.assertTrue(!glanced[0], "He looked at the zombie with the switch off");
            h.succeed();
        });
    }

    /**
     * The switch off leaves the rest as it was: a zombie after the player behind him is called out, and a creeper's fuse is warned of,
     * while a skeleton in front of him and a quiet creeper are not named.
     */
    @GameTest(template = "tall_tree", batch = "foe_switch_off_rest", timeoutTicks = 300)
    public static void withTheNameSwitchOffTheCallBehindAndTheFuseWarningStay(GameTestHelper h) {
        var rig = rig(h); var c = rig.companion(); var p = rig.player();
        CompanionInstantLines.setFoeCalls(c, false, 60);
        p.teleportTo(c.getX() + 1, c.getY(), c.getZ()); p.setYRot(0); p.setXRot(0);
        var behind = zombie(h, c, 1, -4);
        behind.setTarget(p);
        behind.setInvulnerable(true);
        var ahead = h.spawn(EntityType.SKELETON, 16, 1, 16);
        ahead.setNoAi(true);
        ahead.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET));
        ahead.moveTo(c.getX() - 1, c.getY(), c.getZ() + 6);
        var hissing = h.spawn(EntityType.CREEPER, 16, 1, 16);
        hissing.setNoAi(true);
        hissing.moveTo(c.getX() + 4, c.getY(), c.getZ());
        h.runAfterDelay(140, () -> hissing.setSwellDir(1));
        h.runAfterDelay(143, () -> hissing.setSwellDir(-1));
        var heard = new java.util.ArrayList<String>();
        int[] last = {c.socialSequence()};
        h.onEachTick(() -> {
            int now = c.socialSequence();
            if (now == last[0]) return;
            heard.add(CompanionConversation.stripLine(c.socialObservation()));
            last[0] = now;
        });
        h.runAfterDelay(240, () -> {
            behind.discard(); ahead.discard(); hissing.discard();
            h.assertTrue(heard.size() == 2 && Event.BEHIND.lines().contains(heard.get(0)) && Event.CREEPER.lines().contains(heard.get(1)),
                    "Not «behind you», then the fuse warning, and nothing named: " + heard);
            h.succeed();
        });
    }

    /** The pause between two names is the player's: ten seconds, and a second zombie a quarter of a minute after the first is named too. */
    @GameTest(template = "tall_tree", batch = "foe_gap", timeoutTicks = 500)
    public static void thePauseBetweenNamesIsTheSetting(GameTestHelper h) {
        var c = rig(h).companion();
        h.assertTrue(dev.aicompanion.OpenRouterConfig.FOE_CALL.getDefault() && dev.aicompanion.OpenRouterConfig.FOE_CALL_SECONDS.getDefault() == 60,
                "The settings do not open on a name in a minute, as it was");
        CompanionInstantLines.setFoeCalls(c, true, 10);
        var zombies = new java.util.ArrayList<Zombie>();
        zombies.add(zombie(h, c, -3, 10));
        h.runAfterDelay(300, () -> zombies.add(zombie(h, c, 3, 10)));
        h.runAfterDelay(380, () -> {
            zombies.forEach(Zombie::discard);
            h.assertTrue(c.socialSequence() == 2, "Not a word for each zombie with a pause of ten seconds: " + c.socialSequence() + ", " + c.socialObservation());
            h.succeed();
        });
    }

    /** A pause of ten minutes is cut to ten seconds in the middle of the game: it counts from the last name, so a second zombie a quarter of a minute later is named. */
    @GameTest(template = "tall_tree", batch = "foe_gap_cut", timeoutTicks = 500)
    public static void aShorterPauseSetDuringTheGameAppliesAtOnce(GameTestHelper h) {
        var c = rig(h).companion();
        CompanionInstantLines.setFoeCalls(c, true, 600);
        var zombies = new java.util.ArrayList<Zombie>();
        zombies.add(zombie(h, c, -3, 10));
        h.runAfterDelay(80, () -> {
            h.assertTrue(c.socialSequence() == 1, "The first zombie is not named: " + c.socialSequence());
            CompanionInstantLines.setFoeCalls(c, true, 10);
        });
        h.runAfterDelay(300, () -> zombies.add(zombie(h, c, 3, 10)));
        h.runAfterDelay(400, () -> {
            zombies.forEach(Zombie::discard);
            h.assertTrue(c.socialSequence() == 2, "The shorter pause waits for the old one to run out: " + c.socialSequence() + ", " + c.socialObservation());
            h.succeed();
        });
    }

    /** A body made anew (a portal, a reload) reads the setting from its save, not from the client's next sync: with the switch off a zombie in the open is not named. */
    @GameTest(template = "tall_tree", batch = "foe_switch_saved", timeoutTicks = 100)
    public static void theSwitchIsKeptThroughASaveAndLoad(GameTestHelper h) {
        var c = rig(h).companion();
        CompanionInstantLines.setFoeCalls(c, false, 30);
        var tag = new net.minecraft.nbt.CompoundTag();
        c.addAdditionalSaveData(tag);
        // A new body has the defaults until the client's sync reaches it.
        CompanionInstantLines.setFoeCalls(c, true, 60);
        c.readAdditionalSaveData(tag);
        var zombie = zombie(h, c, 0, 10);
        h.runAfterDelay(80, () -> {
            zombie.discard();
            h.assertTrue(c.socialSequence() == 0, "A word for the zombie after the load, though the save has the switch off: " + c.socialObservation());
            h.succeed();
        });
    }

    private static boolean looksAt(LookControl look, Entity entity) {
        return Math.abs(look.getWantedX() - entity.getX()) < .5 && Math.abs(look.getWantedZ() - entity.getZ()) < .5;
    }

    /** A zombie standing still at the offset from him, a helmet on so the sun leaves it be. */
    private static Zombie zombie(GameTestHelper h, CompanionEntity c, double dx, double dz) {
        var zombie = h.spawn(EntityType.ZOMBIE, 16, 1, 16);
        zombie.setNoAi(true);
        zombie.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET));
        zombie.moveTo(c.getX() + dx, c.getY(), c.getZ() + dz);
        return zombie;
    }

    /** Oleg standing, talking on his own, the player three blocks off within earshot. */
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
