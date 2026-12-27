package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionPlanRunner;
import dev.aicompanion.client.CompanionServerPlanPort;
import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.gametest.CompanionFixtureCleanup;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/**
 * With the bow a slow foe is kept off (ticket 73, CompanionBowDistance), and only where that is safe. The foes are husks: zombies that
 * do not burn by day. The fights are ordered as the player orders them, through the plan port.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionBowDistanceTests {
    private static final int GROUND = 5, X = 16, Z = 18;

    private record Rig(GameTestHelper h, CompanionEntity c, ServerPlayer player) {
        /** How far back (towards lower z of the arena) he has gone from where he started. */
        double back(net.minecraft.world.phys.Vec3 start) { return h.relativeVec(start).z - h.relativeVec(c.position()).z; }

        boolean struckWithTheSword() { return sword().getDamageValue() > 0; }

        /** How far back he has gone with the bow in his hand, before any blow: the steps between two blows of the blade are not counted. */
        double backWithTheBow(net.minecraft.world.phys.Vec3 start) { return !struckWithTheSword() && c.getMainHandItem().is(Items.BOW) ? back(start) : 0; }

        ItemStack sword() {
            if (c.getMainHandItem().is(Items.IRON_SWORD)) return c.getMainHandItem();
            for (ItemStack stack : c.companionInventory) if (stack.is(Items.IRON_SWORD)) return stack;
            return ItemStack.EMPTY;
        }

        void say(List<PlannedAction> plan) {
            CompanionPlanRunner.run(plan, new CompanionServerPlanPort(h.getLevel().getServer(), player.getUUID(), "gametest-bow", () -> false));
        }

        void hunt() { say(List.of(new PlannedAction("hunt_mobs", 0, 1))); }
    }

    @AfterBatch(batch = "bow_distance")
    public static void after(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }

    /** Red on main: the husk came within the blade's distance and he changed to the sword. */
    @GameTest(template = "tall_tree", timeoutTicks = 900, batch = "bow_distance")
    public static void aZombieOnOpenGroundIsKeptOffAndShot(GameTestHelper h) {
        var rig = rig(h);
        var husk = husk(rig, Z + 8, 24);
        var start = rig.c.position();
        double[] back = {0};
        h.onEachTick(() -> back[0] = Math.max(back[0], rig.back(start)));
        rig.hunt();
        h.succeedWhen(() -> {
            h.assertTrue(!husk.isAlive(), "Alive with " + husk.getHealth() + ", he went back " + back[0]);
            h.assertTrue(!rig.struckWithTheSword(), "The sword came out; he went back " + back[0]);
            h.assertTrue(rig.c.getHealth() == rig.c.getMaxHealth(), "He was hurt: " + rig.c.getHealth());
            h.assertTrue(back[0] > 1, "He never stepped back");
        });
    }

    /** A wall at his back: nowhere to go, the blade as before. */
    @GameTest(template = "tall_tree", timeoutTicks = 900, batch = "bow_distance")
    public static void withAWallBehindTheBladeComesOut(GameTestHelper h) {
        var rig = rig(h);
        for (int x = 1; x < 31; x++) for (int y = 1; y <= 3; y++) h.setBlock(new BlockPos(x, GROUND + y, Z - 1), Blocks.BEDROCK);
        fightsWithTheBlade(rig, husk(rig, Z + 8, 60));
    }

    @GameTest(template = "tall_tree", timeoutTicks = 900, batch = "bow_distance")
    public static void heDoesNotBackOverACliff(GameTestHelper h) { stopsShortOf(h, Blocks.AIR, 1); }

    @GameTest(template = "tall_tree", timeoutTicks = 900, batch = "bow_distance")
    public static void heDoesNotBackIntoLava(GameTestHelper h) { stopsShortOf(h, Blocks.LAVA, GROUND); }

    @GameTest(template = "tall_tree", timeoutTicks = 900, batch = "bow_distance")
    public static void heDoesNotBackIntoDeepWater(GameTestHelper h) { stopsShortOf(h, Blocks.WATER, GROUND - 2); }

    /** The floor ends five blocks behind him: he backs up to it and no farther (red on main: no step back at all). */
    private static void stopsShortOf(GameTestHelper h, Block hazard, int from) {
        var rig = rig(h);
        for (int x = 1; x < 31; x++) for (int z = 1; z <= Z - 6; z++) for (int y = from; y <= GROUND; y++) h.setBlock(new BlockPos(x, y, z), hazard);
        var husk = husk(rig, Z + 8, 40);
        var start = rig.c.position();
        double[] back = {0}, low = {start.y};
        h.onEachTick(() -> {
            back[0] = Math.max(back[0], rig.backWithTheBow(start));
            low[0] = Math.min(low[0], rig.c.getY());
        });
        rig.hunt();
        h.succeedWhen(() -> {
            h.assertTrue(rig.c.isAlive() && !rig.c.isInWater() && !rig.c.isInLava() && !rig.c.isOnFire() && low[0] > start.y - .6, "He went in: " + low[0] + " from " + start.y);
            h.assertTrue(!husk.isAlive(), "Alive with " + husk.getHealth() + ", he went back " + back[0]);
            h.assertTrue(back[0] > 1.5 && back[0] < 5.5, "He went back " + back[0]);
        });
    }

    /** A baby zombie is faster than he is: no walking backwards from it. */
    @GameTest(template = "tall_tree", timeoutTicks = 900, batch = "bow_distance")
    public static void aFastFoeGetsTheBlade(GameTestHelper h) {
        var rig = rig(h);
        var husk = husk(rig, Z + 8, 60);
        husk.setBaby(true);
        fightsWithTheBlade(rig, husk);
    }

    /** One in front and one behind: surrounded, he does not walk backwards from one into the other. */
    @GameTest(template = "tall_tree", timeoutTicks = 900, batch = "bow_distance")
    public static void zombiesFromTwoSidesGetTheBlade(GameTestHelper h) {
        var rig = rig(h);
        var front = husk(rig, Z + 10, 30);
        var behind = husk(rig, Z - 10, 30);
        int[] steps = {0};
        h.onEachTick(() -> { if (front.isAlive() && behind.isAlive() && rig.c.archery.distance.stepping) steps[0]++; });
        rig.say(List.of(new PlannedAction("hunt_mobs", 0, 2)));
        h.succeedWhen(() -> {
            h.assertTrue(!front.isAlive() && !behind.isAlive(), "Alive: " + front.getHealth() + " and " + behind.getHealth());
            h.assertTrue(rig.struckWithTheSword(), "No sword");
            h.assertTrue(steps[0] == 0, "He backed from one into the other for " + steps[0] + " ticks");
        });
    }

    /** It has struck the player: backing away would lead it off him or leave him with it. */
    @GameTest(template = "tall_tree", timeoutTicks = 900, batch = "bow_distance")
    public static void aFoeThatStruckThePlayerIsNotLedAway(GameTestHelper h) {
        var rig = rig(h);
        var husk = husk(rig, Z + 8, 60);
        h.onEachTick(() -> { if (husk.isAlive()) rig.player.setLastHurtByMob(husk); });
        fightsWithTheBlade(rig, husk);
    }

    @GameTest(template = "tall_tree", timeoutTicks = 900, batch = "bow_distance")
    public static void switchedOffTheBladeComesOutAsBefore(GameTestHelper h) {
        var rig = rig(h);
        rig.c.setBowDistance(false);
        fightsWithTheBlade(rig, husk(rig, Z + 8, 60));
    }

    private static void fightsWithTheBlade(Rig rig, Husk husk) {
        // Knocked back or stepping out between two blows he moves too (CompanionFootwork): what counts is the steps back with the bow.
        int[] steps = {0};
        rig.h.onEachTick(() -> { if (rig.c.archery.distance.stepping && !rig.struckWithTheSword()) steps[0]++; });
        rig.hunt();
        rig.h.succeedWhen(() -> {
            rig.h.assertTrue(!husk.isAlive(), "Alive with " + husk.getHealth() + ", steps back " + steps[0]);
            rig.h.assertTrue(rig.struckWithTheSword(), "No sword, steps back " + steps[0]);
            rig.h.assertTrue(steps[0] == 0, "He backed away with the bow for " + steps[0] + " ticks");
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 900, batch = "bow_distance")
    public static void stopEndsTheStepsBack(GameTestHelper h) { orderedMidway(h, "companion stop"); }

    @GameTest(template = "tall_tree", timeoutTicks = 900, batch = "bow_distance")
    public static void stayEndsTheStepsBack(GameTestHelper h) { orderedMidway(h, "companion stay"); }

    /** Said once he has backed two blocks: no farther from then on, and the fight ends with the blade. Red on main: he never backed. */
    private static void orderedMidway(GameTestHelper h, String command) {
        var rig = rig(h);
        var husk = husk(rig, Z + 8, 40);
        var start = rig.c.position();
        double[] said = {-1};
        int[] since = {0}, after = {0};
        h.onEachTick(() -> {
            if (said[0] < 0) {
                if (rig.backWithTheBow(start) < 2) return;
                rig.say(CompanionLocalCommands.actions(command));
                said[0] = rig.back(start);
            } else if (++since[0] > 1 && rig.c.archery.distance.stepping) after[0]++;
        });
        rig.hunt();
        h.succeedWhen(() -> {
            h.assertTrue(said[0] >= 0, "He never backed two blocks");
            h.assertTrue(!husk.isAlive(), "Alive with " + husk.getHealth());
            h.assertTrue(after[0] == 0, "He backed " + after[0] + " ticks more after «" + command + "»");
            h.assertTrue(rig.struckWithTheSword(), "No sword");
        });
    }

    /** On a mine trip everything stays as it was. The trip is only marked as going: what is asked is the rule, not the mine. */
    @GameTest(template = "tall_tree", timeoutTicks = 100, batch = "bow_distance")
    public static void inAMineHeDoesNotBackAway(GameTestHelper h) {
        var rig = rig(h);
        var husk = husk(rig, Z + 5, 20);
        husk.setNoAi(true);
        h.runAtTickTime(10, () -> {
            h.assertTrue(rig.c.archery.distance.holdsBow(husk, 4, false), "On open ground the bow is not held, so the rest proves nothing");
            try {
                var active = CompanionExpedition.class.getDeclaredField("active");
                active.setAccessible(true);
                active.setBoolean(rig.c.work.expedition, true);
                h.assertTrue(!rig.c.archery.distance.holdsBow(husk, 4, false) && !rig.c.archery.distance.step(husk), "He backs away on a mine trip");
                active.setBoolean(rig.c.work.expedition, false);
            } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
            h.succeed();
        });
    }

    private static Rig rig(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) for (int y = 0; y <= GROUND + 6; y++) {
            boolean border = x == 0 || x == 31 || z == 0 || z == 31;
            h.setBlock(new BlockPos(x, y, z), y <= GROUND || border ? Blocks.BEDROCK : Blocks.AIR);
        }
        CompanionEntity companion = h.spawn(AICompanionMod.COMPANION.get(), X, GROUND + 1, Z);
        var owner = h.makeMockServerPlayerInLevel();
        BlockPos stand = h.absolutePos(new BlockPos(X - 3, GROUND + 1, Z));
        owner.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        companion.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        companion.setSearchRadius(16);
        companion.setItem(0, new ItemStack(Items.BOW));
        companion.setItem(1, new ItemStack(Items.ARROW, 64));
        companion.setItem(2, new ItemStack(Items.IRON_SWORD));
        return new Rig(h, companion, owner);
    }

    /** After him from the start, and tough enough that arrows alone do not end it before it could reach him. */
    private static Husk husk(Rig rig, int z, int health) {
        Husk husk = rig.h.spawn(EntityType.HUSK, X, GROUND + 1, z);
        husk.getAttribute(Attributes.MAX_HEALTH).setBaseValue(health);
        husk.setHealth(health);
        // Arrows would else hold it off all by themselves.
        husk.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        husk.setTarget(rig.c);
        return husk;
    }
}
