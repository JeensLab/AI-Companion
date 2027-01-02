package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.OpenRouterConfig;
import dev.aicompanion.client.CompanionAbilities;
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
import net.neoforged.fml.config.ConfigTracker;
import net.neoforged.fml.config.ModConfigs;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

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

    /**
     * Game 30.12, the stair up to a blaze spawner, three blocks wide, with the player two steps before him: the bow for two seconds, the sword
     * for three, and so on for two minutes with no arrow. A blaze he cannot get to and the player on the line: he steps out from behind the player and shoots.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 600, batch = "bow_distance")
    public static void heStepsOutFromBehindThePlayerToShoot(GameTestHelper h) {
        var rig = rig(h);
        for (int z = 1; z < 31; z++) for (int y = 1; y <= 4; y++) for (int side : new int[] {-2, 2}) h.setBlock(new BlockPos(X + side, GROUND + y, z), Blocks.BEDROCK);
        var blaze = h.spawn(EntityType.BLAZE, X, GROUND + 5, Z + 12);
        blaze.setNoAi(true);
        blaze.setNoGravity(true);
        var stand = h.absolutePos(new BlockPos(X, GROUND + 1, Z + 2));
        rig.player.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        rig.c.setTarget(blaze);
        // As after its first shots (CompanionCover): he does not walk up to it under fire.
        h.onEachTick(() -> rig.c.waterBucket.shooters.outOfReach(blaze, 100));
        h.succeedWhen(() -> {
            h.assertTrue(rig.player.getHealth() == rig.player.getMaxHealth(), "The player was hurt");
            h.assertTrue(blaze.getHealth() < blaze.getMaxHealth(), "Not one hit; he is at " + h.relativePos(rig.c.blockPosition()) + " with " + rig.c.getMainHandItem() + ", target " + rig.c.getTarget());
        });
    }

    /** The same fight: a blaze over a drop, four and a half blocks off, no way to it. Too near for the bow and too far for the sword, he stood under its fire. */
    @GameTest(template = "tall_tree", timeoutTicks = 300, batch = "bow_distance")
    public static void aBlazeHeCannotGetToIsShotFromNearby(GameTestHelper h) {
        var rig = rig(h);
        for (int x = X - 3; x <= X + 3; x++) for (int z = Z + 2; z <= Z + 7; z++) for (int y = 1; y <= GROUND; y++) h.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        var blaze = h.spawn(EntityType.BLAZE, X, GROUND + 1, Z + 5);
        blaze.setNoAi(true);
        blaze.setNoGravity(true);
        blaze.moveTo(rig.c.getX(), rig.c.getY() + .5, rig.c.getZ() + 4.5);
        rig.c.setTarget(blaze);
        h.onEachTick(() -> rig.c.waterBucket.shooters.outOfReach(blaze, 100));
        h.succeedWhen(() -> h.assertTrue(blaze.getHealth() < blaze.getMaxHealth(), "Not one hit at " + rig.c.distanceTo(blaze) + " blocks, in hand " + rig.c.getMainHandItem()));
    }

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
        boolean[] beside = {false}, near = {false};
        // Once they are no longer on two sides of him, backing away from both is right. Stricter than the mechanic's own 120 degrees by a tick's movement.
        h.onEachTick(() -> {
            if (!front.isAlive() || !behind.isAlive()) return;
            var at = rig.c.position();
            beside[0] |= front.position().subtract(at).multiply(1, 0, 1).normalize().dot(behind.position().subtract(at).multiply(1, 0, 1).normalize()) > -.7;
            if (beside[0]) return;
            near[0] |= rig.c.distanceTo(front) < 8 || rig.c.distanceTo(behind) < 8;
            if (rig.c.archery.distance.stepping) steps[0]++;
        });
        rig.say(List.of(new PlannedAction("hunt_mobs", 0, 2)));
        h.succeedWhen(() -> {
            h.assertTrue(!front.isAlive() && !behind.isAlive(), "Alive: " + front.getHealth() + " and " + behind.getHealth());
            h.assertTrue(rig.struckWithTheSword(), "No sword");
            h.assertTrue(near[0], "They never came at him from two sides");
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

    /**
     * «Держать врага на расстоянии лука» off: only its line leaves the list of abilities. The client's settings are loaded for this one
     * synchronous call, in a batch of its own.
     */
    @GameTest(template = "empty", batch = "bow_settings")
    public static void switchedOffOnlyItsAbilityLeavesTheList(GameTestHelper h) {
        boolean loaded = OpenRouterConfig.SPEC.isLoaded();
        if (!loaded) ConfigTracker.acceptSyncedConfig(ModConfigs.getModConfigs(AICompanionMod.MOD_ID).getFirst(), new byte[0]);
        boolean before = OpenRouterConfig.BOW_DISTANCE.get();
        try {
            OpenRouterConfig.BOW_DISTANCE.set(true);
            Set<String> on = listed();
            OpenRouterConfig.BOW_DISTANCE.set(false);
            Set<String> off = listed();
            Set<String> gone = new java.util.HashSet<>(on);
            gone.removeAll(off);
            h.assertTrue(on.containsAll(off) && gone.size() == 1 && gone.iterator().next().startsWith("с луком"), "The switch takes out: " + gone);
        } finally {
            OpenRouterConfig.BOW_DISTANCE.set(before);
            if (!loaded) OpenRouterConfig.SPEC.acceptConfig(null);
        }
        h.succeed();
    }

    /** The phrases «расскажи все умения» names now. */
    private static Set<String> listed() {
        String answer = CompanionAbilities.answer(CompanionLocalCommands.route("расскажи все умения", "Олег"));
        return CompanionAbilities.phrases().stream().filter(answer::contains).collect(Collectors.toSet());
    }

    private static void fightsWithTheBlade(Rig rig, net.minecraft.world.entity.LivingEntity husk) {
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
                if (command.startsWith("/")) typed(rig, command.substring(1));
                else rig.say(CompanionLocalCommands.actions(command));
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

    private static void typed(Rig rig, String command) {
        try {
            rig.h.getLevel().getServer().getCommands().getDispatcher().execute(command, rig.player.createCommandSourceStack());
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) { throw new IllegalStateException(e); }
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

    /** The floor under the whole arena. */
    private static void floor(Rig rig, int y, int upTo, net.minecraft.world.level.block.state.BlockState state) {
        for (int x = 1; x < 31; x++) for (int z = 1; z <= upTo; z++) rig.h.getLevel().setBlock(rig.h.absolutePos(new BlockPos(x, y, z)), state, 18);
    }

    /** Backs away from a husk on the ground as it is by now: steps with the bow, never one towards it. */
    private static void backsOff(Rig rig, double least, java.util.function.BooleanSupplier also) {
        var husk = husk(rig, Z + 8, 40);
        var start = rig.c.position();
        double[] back = {0}, last = {start.z};
        int[] towards = {0};
        boolean[] was = {false};
        rig.h.onEachTick(() -> {
            back[0] = Math.max(back[0], rig.backWithTheBow(start));
            // The first tick back still carries the run with the blade before it: the frame of a portal hid the husk for a moment.
            if (was[0] && rig.c.archery.distance.stepping && husk.isAlive() && rig.c.getZ() - last[0] > .03) towards[0]++;
            was[0] = rig.c.archery.distance.stepping;
            last[0] = rig.c.getZ();
        });
        rig.hunt();
        rig.h.succeedWhen(() -> {
            rig.h.assertTrue(rig.c.isAlive() && !husk.isAlive(), "Alive with " + husk.getHealth() + ", he went back " + back[0]);
            rig.h.assertTrue(towards[0] == 0, "Backing, he went at it for " + towards[0] + " ticks");
            rig.h.assertTrue(back[0] > least, "He went back only " + back[0]);
            rig.h.assertTrue(also.getAsBoolean(), "At " + rig.h.relativeVec(rig.c.position()));
        });
    }

    private static void onFloor(GameTestHelper h, Block block) {
        var rig = rig(h);
        floor(rig, GROUND, 30, block.defaultBlockState());
        backsOff(rig, 2, () -> true);
    }

    @GameTest(template = "tall_tree", timeoutTicks = 900, batch = "bow_distance")
    public static void heBacksOffOnADirtPath(GameTestHelper h) { onFloor(h, Blocks.DIRT_PATH); }

    @GameTest(template = "tall_tree", timeoutTicks = 900, batch = "bow_distance")
    public static void heBacksOffOnSoulSand(GameTestHelper h) { onFloor(h, Blocks.SOUL_SAND); }

    @GameTest(template = "tall_tree", timeoutTicks = 900, batch = "bow_distance")
    public static void heBacksOffOnSlabs(GameTestHelper h) { onFloor(h, Blocks.STONE_SLAB); }

    @GameTest(template = "tall_tree", timeoutTicks = 900, batch = "bow_distance")
    public static void heBacksOffAlongARiver(GameTestHelper h) {
        var rig = rig(h);
        for (int x = X + 1; x <= X + 2; x++) for (int z = 1; z < 31; z++) h.setBlock(new BlockPos(x, GROUND, z), Blocks.WATER);
        backsOff(rig, 2, () -> !rig.c.isInWater());
    }

    @GameTest(template = "tall_tree", timeoutTicks = 900, batch = "bow_distance")
    public static void heStepsDownABlockBackwards(GameTestHelper h) {
        var rig = rig(h);
        floor(rig, GROUND, Z - 3, Blocks.AIR.defaultBlockState());
        double y = rig.c.getY();
        double[] low = {y};
        h.onEachTick(() -> low[0] = Math.min(low[0], rig.c.getY()));
        backsOff(rig, 4, () -> low[0] < y - .5);
    }

    @GameTest(template = "tall_tree", timeoutTicks = 900, batch = "bow_distance")
    public static void heStepsUpABlockBackwards(GameTestHelper h) {
        var rig = rig(h);
        floor(rig, GROUND + 1, Z - 3, Blocks.BEDROCK.defaultBlockState());
        double y = rig.c.getY();
        double[] high = {y};
        h.onEachTick(() -> high[0] = Math.max(high[0], rig.c.getY()));
        backsOff(rig, 4, () -> high[0] > y + .5);
    }

    /** He stands in the portal he came through, its cooldown running: out of it backwards, with no crash. */
    @GameTest(template = "tall_tree", timeoutTicks = 900, batch = "bow_distance")
    public static void heBacksOutOfAPortalHeCameThrough(GameTestHelper h) {
        var rig = rig(h);
        for (int y = GROUND + 1; y <= GROUND + 4; y++) for (int x = X - 1; x <= X + 1; x++) {
            boolean frame = x != X || y == GROUND + 4;
            h.getLevel().setBlock(h.absolutePos(new BlockPos(x, y, Z)), (frame ? Blocks.OBSIDIAN : Blocks.NETHER_PORTAL).defaultBlockState(), 18);
        }
        h.onEachTick(() -> rig.c.setPortalCooldown(600));
        backsOff(rig, 1.5, () -> rig.c.level() == h.getLevel());
    }

    /** A lit portal behind him is a wall, as to his own ways. */
    @GameTest(template = "tall_tree", timeoutTicks = 900, batch = "bow_distance")
    public static void heDoesNotBackIntoAPortal(GameTestHelper h) {
        var rig = rig(h);
        for (int x = 1; x < 31; x++) for (int y = GROUND + 1; y <= GROUND + 2; y++)
            h.getLevel().setBlock(h.absolutePos(new BlockPos(x, y, Z - 5)), Blocks.NETHER_PORTAL.defaultBlockState(), 18);
        var husk = husk(rig, Z + 8, 40);
        var start = rig.c.position();
        double[] back = {0};
        boolean[] in = {false}, blows = {false};
        // His own steps only: once a blow lands either way, the game may knock him anywhere.
        h.onEachTick(() -> {
            blows[0] |= rig.struckWithTheSword() || rig.c.getHealth() < rig.c.getMaxHealth();
            if (blows[0]) return;
            back[0] = Math.max(back[0], rig.backWithTheBow(start));
            in[0] |= rig.c.isRemoved() || h.getLevel().getBlockStates(rig.c.getBoundingBox()).anyMatch(state -> state.is(Blocks.NETHER_PORTAL));
        });
        rig.hunt();
        h.succeedWhen(() -> {
            h.assertTrue(blows[0] || !husk.isAlive(), "No blow yet, he went back " + back[0]);
            h.assertTrue(!in[0], "He backed into the portal");
            h.assertTrue(back[0] > 1.5 && back[0] < 5.5, "He went back " + back[0]);
        });
    }

    /** With no bow it walks at him a fifth faster than a zombie: faster than his step back. */
    @GameTest(template = "tall_tree", timeoutTicks = 900, batch = "bow_distance")
    public static void aSkeletonWithoutABowGetsTheBlade(GameTestHelper h) {
        var rig = rig(h);
        var skeleton = h.spawn(EntityType.SKELETON, X, GROUND + 1, Z + 8);
        skeleton.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET));
        skeleton.getAttribute(Attributes.MAX_HEALTH).setBaseValue(40);
        skeleton.setHealth(40);
        skeleton.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        skeleton.setTarget(rig.c);
        fightsWithTheBlade(rig, skeleton);
    }

    /** The guard order with «ближайший к игроку враг» off backs away like the other: a few blocks from the player. */
    @GameTest(template = "tall_tree", timeoutTicks = 900, batch = "bow_distance")
    public static void guardingWithoutTheWatchHeBacksOffToo(GameTestHelper h) {
        var rig = rig(h);
        rig.c.setGuardByPlayer(false);
        var husk = husk(rig, Z + 8, 40);
        int[] steps = {0};
        h.onEachTick(() -> { if (rig.c.archery.distance.stepping) steps[0]++; });
        rig.say(List.of(new PlannedAction("protect", 0, 1)));
        h.succeedWhen(() -> h.assertTrue(!husk.isAlive() && steps[0] > 0, "Alive with " + husk.getHealth() + ", steps back " + steps[0]));
    }

    @GameTest(template = "tall_tree", timeoutTicks = 900, batch = "bow_distance")
    public static void theTypedStayEndsTheStepsBack(GameTestHelper h) { orderedMidway(h, "/companion stay"); }

    @GameTest(template = "tall_tree", timeoutTicks = 900, batch = "bow_distance")
    public static void theTypedFollowEndsTheStepsBack(GameTestHelper h) { orderedMidway(h, "/companion follow"); }

    /** «Стоп» is said in one fight; the next one, seconds later, is another. */
    @GameTest(template = "tall_tree", timeoutTicks = 900, batch = "bow_distance")
    public static void aNewFoeAfterStopIsKeptOff(GameTestHelper h) {
        var rig = rig(h);
        var first = husk(rig, Z + 8, 40);
        Husk[] second = {null};
        int[] steps = {0};
        rig.hunt();
        h.runAtTickTime(30, () -> rig.say(CompanionLocalCommands.actions("companion stop")));
        h.runAtTickTime(35, () -> first.discard());
        h.runAtTickTime(60, () -> {
            second[0] = husk(rig, Z + 7, 40);
            rig.c.setTarget(second[0]);
        });
        h.onEachTick(() -> { if (second[0] != null && rig.c.archery.distance.stepping) steps[0]++; });
        h.succeedWhen(() -> h.assertTrue(second[0] != null && !second[0].isAlive() && steps[0] > 0, "Steps back from the second " + steps[0]));
    }

    /** «Убей монстров» after «стоп» is a new order to fight. */
    @GameTest(template = "tall_tree", timeoutTicks = 900, batch = "bow_distance")
    public static void anOrderToFightLiftsTheStop(GameTestHelper h) {
        var rig = rig(h);
        var husk = husk(rig, Z + 8, 40);
        int[] steps = {0};
        rig.hunt();
        h.runAtTickTime(5, () -> rig.say(CompanionLocalCommands.actions("companion stop")));
        h.runAtTickTime(15, () -> rig.hunt());
        h.onEachTick(() -> { if (h.getTick() > 15 && rig.c.archery.distance.stepping) steps[0]++; });
        h.succeedWhen(() -> h.assertTrue(!husk.isAlive() && steps[0] > 0, "Alive with " + husk.getHealth() + ", steps back " + steps[0]));
    }

    /**
     * He was asked about the foe up on a ledge two blocks high, then walked down to it: on the flat below he still backs away. The height
     * that counts is where the foe comes near, not where the fight began.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 900, batch = "bow_distance")
    public static void havingComeDownToTheFoeHeStillBacksOff(GameTestHelper h) {
        var rig = rig(h);
        for (int x = 1; x < 31; x++) for (int z = 1; z <= 5; z++) {
            h.setBlock(new BlockPos(x, GROUND + 1, z), Blocks.BEDROCK);
            if (z <= 3) h.setBlock(new BlockPos(x, GROUND + 2, z), Blocks.BEDROCK);
        }
        var top = h.absolutePos(new BlockPos(X, GROUND + 3, 2));
        rig.c.teleportTo(top.getX() + .5, top.getY(), top.getZ() + .5);
        var husk = husk(rig, 30, 100);
        husk.setNoAi(true);
        rig.c.archery.distance.holdsBow(husk, 4, false);
        double[] from = {Double.NaN}, back = {0};
        h.onEachTick(() -> {
            if (Double.isNaN(from[0])) {
                rig.c.setTarget(husk);
                if (!rig.c.onGround() || rig.c.getY() > top.getY() - 1.9 || rig.c.distanceTo(husk) > 20.5) return;
                from[0] = h.relativeVec(rig.c.position()).z;
                var near = h.absoluteVec(new net.minecraft.world.phys.Vec3(X + .5, GROUND + 1, from[0] + 10));
                husk.teleportTo(near.x, near.y, near.z);
                husk.setNoAi(false);
            } else if (rig.c.archery.distance.stepping && !rig.struckWithTheSword())
                back[0] = Math.max(back[0], from[0] - h.relativeVec(rig.c.position()).z);
        });
        h.succeedWhen(() -> h.assertTrue(back[0] > 2 && !rig.struckWithTheSword(), "Came down at " + from[0] + ", went back " + back[0]));
    }

    /** A flight of steps down behind him: a block down and no more, however long the foe comes after him. */
    @GameTest(template = "tall_tree", timeoutTicks = 900, batch = "bow_distance")
    public static void heDoesNotBackDownAHill(GameTestHelper h) {
        var rig = rig(h);
        for (int x = 1; x < 31; x++) for (int z = 1; z <= Z - 3; z++)
            for (int y = GROUND - Math.min(3, (Z - z) / 3) + 1; y <= GROUND; y++) h.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        var husk = husk(rig, Z + 8, 40);
        var start = rig.c.position();
        double[] back = {0}, low = {start.y};
        // His own steps only: a blow may knock him farther down.
        h.onEachTick(() -> {
            back[0] = Math.max(back[0], rig.backWithTheBow(start));
            if (rig.c.archery.distance.stepping) low[0] = Math.min(low[0], rig.c.getY());
        });
        rig.hunt();
        h.succeedWhen(() -> {
            h.assertTrue(!husk.isAlive(), "Alive with " + husk.getHealth() + ", he went back " + back[0]);
            h.assertTrue(back[0] > 1.5 && low[0] > start.y - 1.5, "He went back " + back[0] + ", down to " + low[0] + " from " + start.y);
        });
    }

    /**
     * A foe out of sight for a moment, or out of the bow's range, costs him nothing: back at five blocks it is the bow's as before. One that
     * came right up to him does: the blade stays, though the foe is at five blocks again. All in one tick, the eyes looking anew each time.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 100, batch = "bow_distance")
    public static void aBlinkDoesNotGiveTheBowUp(GameTestHelper h) {
        var rig = rig(h);
        var husk = husk(rig, Z + 5, 40);
        husk.setNoAi(true);
        h.runAtTickTime(10, () -> {
            // Five blocks from wherever he stands by now.
            var near = rig.c.position().add(0, 0, 5);
            husk.setPos(near.x, near.y, near.z);
            h.assertTrue(looks(rig, husk), "On open ground at five blocks the bow is not taken, so the rest proves nothing");
            wall(rig, Blocks.BEDROCK);
            h.assertTrue(!looks(rig, husk), "He sees through the wall");
            wall(rig, Blocks.AIR);
            h.assertTrue(looks(rig, husk), "After a blink of sight the bow is not taken");
            husk.setPos(near.x, near.y, near.z + 40);
            h.assertTrue(!looks(rig, husk), "He shoots beyond the bow's range");
            husk.setPos(near.x, near.y, near.z);
            h.assertTrue(looks(rig, husk), "Back from out of range the bow is not taken");
            husk.setPos(near.x, near.y, near.z - 3);
            h.assertTrue(!looks(rig, husk), "He shoots at two blocks");
            husk.setPos(near.x, near.y, near.z);
            h.assertTrue(!looks(rig, husk), "Having taken the blade he is back to the bow at once");
            h.succeed();
        });
    }

    private static boolean looks(Rig rig, Husk husk) {
        rig.c.getSensing().tick();
        return rig.c.archery.wants(husk);
    }

    /** A wall across the arena two blocks in front of him. */
    private static void wall(Rig rig, Block block) {
        BlockPos at = rig.c.blockPosition().offset(0, 0, 2);
        for (int x = -12; x <= 12; x++) for (int y = 0; y < 4; y++) rig.h.getLevel().setBlockAndUpdate(at.offset(x, y, 0), block.defaultBlockState());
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
