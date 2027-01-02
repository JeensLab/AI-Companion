package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionActionResult;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.entity.CompanionMarkers;
import dev.aicompanion.entity.CompanionPlayerBuilds;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The way of his own over a gap and down to what fell below (PATH7, #105), as the player sees it: a floor of his soil laid across
 * a span no walk crosses, a stair down to a drop under the platform, and both taken back when he is done. What he laid is his to
 * take up; a block the player put down stays where it is, and every block he laid comes back to his bag rather than falling into
 * the gap.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionBridgeDescentTests {
    /** The floor of both islands, and the feet level on it. */
    private static final int FLOOR = 5, FEET = 6;
    /** The span between the islands: ten cells of air, no way round (the bedrock floor below is four blocks down). */
    private static final int SPAN_FROM = 13, SPAN_TO = 22;
    private static final int ORE_X = 23, LANE_Z = 18;

    /**
     * Two stone islands on one level with ten empty cells between them and the bedrock floor of the gap four blocks below; Oleg on
     * the near edge of his island, one lapis ore on the near edge of the far one, a diamond pickaxe and thirty-two blocks of soil in
     * his bag, «Строить себе путь» on, and a remembered place of the player's by the bank so his own floor is taken back after the
     * work.
     */
    private static CompanionEntity islands(GameTestHelper h, boolean buildWay) {
        box(h, 0, 0, 8, 34, 0, 28, Blocks.BEDROCK);
        box(h, 1, 1, 8, 12, FLOOR, 28, Blocks.STONE);
        box(h, ORE_X, 1, 8, 34, FLOOR, 28, Blocks.STONE);
        h.setBlock(new BlockPos(ORE_X, FEET, LANE_Z), Blocks.LAPIS_ORE);
        CompanionEntity c = bind(h, h.spawn(AICompanionMod.COMPANION.get(), 12, FEET, LANE_Z), 32);
        c.setBuildWay(buildWay);
        return c;
    }

    /** A companion with a diamond pickaxe in hand and this much soil in the bag, owned by a mock player standing behind him. */
    private static CompanionEntity bind(GameTestHelper h, CompanionEntity c, int soil) {
        var owner = h.makeMockServerPlayerInLevel();
        owner.teleportTo(c.getX() - 3, c.getY(), c.getZ() + 2);
        c.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        c.setSearchRadius(32);
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.DIAMOND_PICKAXE));
        c.setItem(0, new ItemStack(Items.DIRT, soil));
        return c;
    }

    /**
     * A player puts his own block in place of the first cell of floor just laid and says «стой»: the wool stands, and nothing of
     * the way back takes it up (the owner, 12.12).
     */
    @GameTest(template = "way_wide", timeoutTicks = 900)
    public static void aBlockThePlayerPutInPlaceOfTheFloorIsLeftStanding(GameTestHelper h) {
        CompanionEntity c = islands(h, true);
        h.assertTrue(c.startWork("break_block", "minecraft:lapis_ore", 1).success(), "Break order not accepted");
        BlockPos first = new BlockPos(SPAN_FROM, FLOOR, LANE_Z);
        boolean[] seen = {false};
        h.onEachTick(() -> {
            if (seen[0] || c.getTemporaryBridgeCount() < 1) return;
            seen[0] = true;
            h.setBlock(first, Blocks.DIRT);
            CompanionPlayerBuilds.get(h.getLevel().getServer()).record(c.getOwnerId(), h.getLevel(), h.absolutePos(first), Blocks.DIRT.defaultBlockState());
            c.setFollowing(false);
        });
        h.succeedWhen(() -> {
            h.assertTrue(seen[0], "The bridge was never begun: " + report(c));
            h.assertTrue(CompanionPlayerBuilds.get(h.getLevel().getServer()).placedNatural(c.getOwnerId(), h.getLevel())
                    .test(h.absolutePos(first)), "The player's same-kind block was not recorded as his");
            h.assertTrue(!c.hasActiveWorkOrder() && !c.isRecoveringBridge() && c.getTemporaryBridgeCount() == 0,
                    "The way back never ended: " + report(c));
            h.assertTrue(h.getBlockState(first).is(Blocks.DIRT), "The player's dirt was taken up: " + h.getBlockState(first));
            // The block the player replaced is his: the soil of that one cell went with it, and the rest is untouched.
            h.assertTrue(count(c, Items.DIRT) == 31, "Soil lost with the wool: " + report(c));
        });
    }

    /**
     * A player puts his own block into a free cell of the span before the floor goes there: it is walked over, never laid, and the
     * way back leaves it as it is (the owner, 12.12).
     */
    @GameTest(template = "way_wide", timeoutTicks = 1200)
    public static void aBlockThePlayerPutInAFreeCellOfTheSpanIsWalkedOver(GameTestHelper h) {
        CompanionEntity c = islands(h, true);
        BlockPos theirs = new BlockPos(SPAN_FROM + 7, FLOOR, LANE_Z);
        boolean[] seen = {false};
        h.onEachTick(() -> {
            if (seen[0] || c.getTemporaryBridgeCount() < 1) return;
            seen[0] = true;
            h.setBlock(theirs, Blocks.RED_WOOL);
        });
        h.assertTrue(c.startWork("break_block", "minecraft:lapis_ore", 1).success(), "Break order not accepted");
        h.succeedWhen(() -> {
            h.assertTrue(seen[0], "The bridge was never begun: " + report(c));
            h.assertTrue(!c.hasActiveWorkOrder() && !c.isRecoveringBridge() && c.getTemporaryBridgeCount() == 0,
                    "The way back never ended: " + report(c));
            h.assertTrue(h.getBlockState(theirs).is(Blocks.RED_WOOL), "The player's wool was taken up: " + h.getBlockState(theirs));
            h.assertTrue(count(c, Items.LAPIS_LAZULI) >= 1, "The ore was not taken: " + report(c));
            h.assertTrue(count(c, Items.DIRT) == 32, "Soil lost with the wool: " + report(c));
        });
    }

    /**
     * The whole work over an empty span: the ore is taken, every cell of his floor is taken back, the span is empty again and all
     * thirty-two blocks of soil are in his bag — no block of his is left lying at the bottom of the gap (the owner, 12.12: ten
     * blocks of soil stayed below after the way back).
     */
    @GameTest(template = "way_wide", timeoutTicks = 1800)
    public static void everyBlockOfSoilComesBackAndTheSpanIsEmpty(GameTestHelper h) {
        CompanionEntity c = islands(h, true);
        boolean[] started = {false}, bridged = {false};
        h.onEachTick(() -> {
            if (c.hasActiveWorkOrder()) started[0] = true;
            bridged[0] |= c.getTemporaryBridgeCount() > 0;
        });
        h.assertTrue(c.startWork("break_block", "minecraft:lapis_ore", 1).success(), "Break order not accepted");
        h.succeedWhen(() -> {
            h.assertTrue(started[0], "The order never ran: " + report(c));
            h.assertTrue(!c.hasActiveWorkOrder() && !c.isRecoveringBridge() && c.getTemporaryBridgeCount() == 0,
                    "The bridge is still working: " + report(c));
            h.assertTrue(bridged[0], "No floor was laid across the gap: " + report(c));
            h.assertTrue(count(c, Items.LAPIS_LAZULI) >= 1, "The ore was not taken: " + report(c));
            for (int x = SPAN_FROM; x <= SPAN_TO; x++)
                h.assertTrue(h.getBlockState(new BlockPos(x, FLOOR, LANE_Z)).isAir(), "A cell of his floor is left standing at x=" + x);
            h.assertTrue(lying(h) == 0, "Blocks of his floor are left lying in the gap: " + lying(h));
            h.assertTrue(count(c, Items.DIRT) == 32, "Soil not all back: " + report(c));
        });
    }

    /** The same order with «Строить себе путь» on: the ore across the gap is mined over a floor of his own. */
    @GameTest(template = "way_wide", timeoutTicks = 1800)
    public static void anOreAcrossAGapIsMinedOverAFloorOfHisOwn(GameTestHelper h) {
        CompanionEntity c = islands(h, true);
        boolean[] bridged = {false};
        h.onEachTick(() -> bridged[0] |= c.getTemporaryBridgeCount() > 0);
        h.assertTrue(c.startWork("mine_ore", "minecraft:lapis_ore", 1).success(), "Ore order not accepted");
        h.succeedWhen(() -> {
            h.assertTrue(!c.hasActiveWorkOrder() && !c.isRecoveringBridge() && c.getTemporaryBridgeCount() == 0,
                    "The bridge is still working: " + report(c));
            h.assertTrue(bridged[0], "No floor was laid across the gap: " + report(c));
            h.assertTrue(h.getBlockState(new BlockPos(ORE_X, FEET, LANE_Z)).isAir(), "The ore is still there");
            h.assertTrue(count(c, Items.LAPIS_LAZULI) >= 1, "No lapis in the bag: " + report(c));
            h.assertTrue(count(c, Items.DIRT) == 32, "Soil not all back: " + report(c));
        });
    }

    /** The same order with «Строить себе путь» off: no floor is laid, the ore is left standing and the order says it did not get it. */
    @GameTest(template = "way_wide", timeoutTicks = 900)
    public static void theSameOreIsLeftStandingWithoutTheWaySwitch(GameTestHelper h) {
        CompanionEntity c = islands(h, false);
        boolean[] started = {false}, bridged = {false};
        h.onEachTick(() -> {
            if (c.hasActiveWorkOrder()) started[0] = true;
            bridged[0] |= c.getTemporaryBridgeCount() > 0;
        });
        h.assertTrue(c.startWork("mine_ore", "minecraft:lapis_ore", 1).success(), "Ore order not accepted");
        h.succeedWhen(() -> {
            h.assertTrue(started[0], "The order never ran: " + report(c));
            h.assertTrue(!c.hasActiveWorkOrder(), "The order is still running: " + report(c));
            h.assertTrue(!bridged[0], "A floor was laid with the switch off: " + report(c));
            h.assertTrue(h.getBlockState(new BlockPos(ORE_X, FEET, LANE_Z)).is(Blocks.LAPIS_ORE), "The ore was taken anyway");
            h.assertTrue(count(c, Items.LAPIS_LAZULI) == 0 && !c.didLastTaskSucceed(), "The order claimed the ore: " + c.getLastTaskResult());
            h.assertTrue(count(c, Items.DIRT) == 32, "Soil spent with the switch off: " + report(c));
        });
    }

    /**
     * A drop thirty blocks below the platform, no walk to it: his own stair down is laid of the soil he carries, he takes the drop,
     * climbs back to the platform and every cell of the stair comes back into his bag (the owner, 12.12: a leaf thirty below the
     * platform was «no way to it», no stair was begun).
     */
    @GameTest(template = "way_high", timeoutTicks = 4000)
    public static void aDropBelowThePlatformIsFetchedByAStairAndTheSoilComesBack(GameTestHelper h) {
        CompanionEntity c = platform(h, true);
        ItemEntity drop = leafBelow(h);
        c.claimDrops(java.util.List.of(drop));
        boolean[] stepped = {false};
        h.onEachTick(() -> stepped[0] |= c.getTemporaryDescentCount() > 0);
        h.succeedWhen(() -> {
            h.assertTrue(!c.isRecoveringDescent() && c.getTemporaryDescentCount() == 0,
                    "The stair is still working: " + report(c));
            h.assertTrue(stepped[0], "No stair was laid down: " + report(c));
            h.assertTrue(count(c, Items.OAK_LEAVES) == 1, "The drop was not taken: " + report(c));
            h.assertTrue(c.blockPosition().getY() >= h.absolutePos(new BlockPos(0, 35, 0)).getY(), "He did not come back up: " + c.position());
            h.assertTrue(count(c, Items.DIRT) == 32, "Soil not all back: " + report(c));
            h.assertTrue(!drop.isAlive(), "The drop is still lying below");
        });
    }

    /**
     * A drop lying at the far edge of its cell: the stair reaches the same level, but the body must still reach the item
     * itself — the last step leans toward it, the leaf is picked, and every cell of the stair comes back (Oleg, review 411).
     */
    @GameTest(template = "way_high", timeoutTicks = 4000)
    public static void aDropAtTheFarEdgeOfItsCellIsStillFetchedAndTheStairReturns(GameTestHelper h) {
        CompanionEntity c = platform(h, true);
        ItemEntity drop = leafBelow(h);
        drop.setPos(drop.blockPosition().getX() + 0.01D, drop.getY(), drop.getZ());
        drop.setDeltaMovement(0, 0, 0);
        c.claimDrops(java.util.List.of(drop));
        boolean[] stepped = {false};
        h.onEachTick(() -> stepped[0] |= c.getTemporaryDescentCount() > 0);
        h.succeedWhen(() -> {
            h.assertTrue(!c.isRecoveringDescent() && c.getTemporaryDescentCount() == 0,
                    "The stair is still working: " + report(c));
            h.assertTrue(stepped[0], "No stair was laid down: " + report(c));
            h.assertTrue(count(c, Items.OAK_LEAVES) == 1, "The drop at the far edge was not taken: " + report(c));
            h.assertTrue(c.blockPosition().getY() >= h.absolutePos(new BlockPos(0, 35, 0)).getY(), "He did not come back up: " + c.position());
            h.assertTrue(count(c, Items.DIRT) == 32, "Soil not all back: " + report(c));
            h.assertTrue(!drop.isAlive(), "The drop is still lying below");
        });
    }

    /** Live, 01.01: leading the player to a portal he went thirty steps down for a fallen thing. He leads on; told to pick it up where he left it, he goes. */
    @GameTest(template = "way_high", timeoutTicks = 2400, skyAccess = true)
    public static void leadingThePlayerHeLaysNoStairDownToADrop(GameTestHelper h) {
        ItemEntity[] drop = {null};
        long[] walk = {0}, order = {0};
        CompanionEntity c = led(h, 14, 1, drop, walk);
        BlockPos[] leftAt = {null};
        boolean[] asked = {false}, owed = {false};
        h.onEachTick(() -> {
            if (asked[0]) return;
            h.assertTrue(c.getTemporaryDescentCount() == 0, "A stair at tick " + h.getTick() + ": " + report(c));
            // The drops he has not given up are in his state, each by its offset from him: this one, 26 below.
            boolean owes = c.watchDetail().matches("(?s).*loot=\\S*,-2\\d\\.\\d,.*");
            owed[0] |= owes;
            if (leftAt[0] == null && owed[0] && !owes) leftAt[0] = c.blockPosition();
        });
        h.runAtTickTime(210, () -> {
            h.assertTrue(leftAt[0] != null && drop[0].isAlive() && !c.hasActiveWorkOrder() && done(c, walk[0]), "Did not lead to the end: " + report(c));
            asked[0] = true;
            c.teleportTo(leftAt[0].getX() + .5, leftAt[0].getY(), leftAt[0].getZ() + .5);
            CompanionActionResult told = CompanionEvents.executeAction(ownerOf(h, c), "pick_up", "minecraft:oak_leaves", 1);
            h.assertTrue(told.success(), "Not told to pick it up: " + told.message());
            order[0] = c.activeWorkId();
        });
        h.succeedWhen(() -> h.assertTrue(asked[0] && count(c, Items.OAK_LEAVES) == 1 && done(c, order[0]), "Did not fetch it when told: " + report(c)));
    }

    /** The walk is over before the drop seen on it has come to rest (review #862): no stair down on his own after it either. */
    @GameTest(template = "way_high", timeoutTicks = 500, skyAccess = true)
    public static void theWalkOverHeGoesForNoDropSeenOnIt(GameTestHelper h) {
        ItemEntity[] drop = {null};
        long[] walk = {0};
        CompanionEntity c = led(h, 2, 3, drop, walk);
        h.onEachTick(() -> h.assertTrue(c.getTemporaryDescentCount() == 0, "A stair at tick " + h.getTick() + ": " + report(c)));
        h.runAtTickTime(400, () -> h.succeedIf(() -> h.assertTrue(drop[0].isAlive() && !c.hasActiveWorkOrder() && done(c, walk[0]), "Still at something: " + report(c))));
    }

    /** Left lying on the walk, it is left over a reload of the world too (review #861), till he is told to pick it up. */
    @GameTest(template = "way_high", timeoutTicks = 2400, skyAccess = true)
    public static void reloadedHeStillLeavesTheDropOfTheWalk(GameTestHelper h) { reloadedAfterTheWalk(h, 140); }

    /** The same with the reload right after the walk, before the drop was weighed at all. */
    @GameTest(template = "way_high", timeoutTicks = 2400, skyAccess = true)
    public static void reloadedRightAfterTheWalkHeLeavesItsDropToo(GameTestHelper h) { reloadedAfterTheWalk(h, 36); }

    private static void reloadedAfterTheWalk(GameTestHelper h, int at) {
        ItemEntity[] drop = {null};
        long[] walk = {0}, order = {0};
        CompanionEntity[] active = {led(h, 2, 3, drop, walk)};
        h.onEachTick(() -> h.assertTrue(order[0] != 0 || active[0].getTemporaryDescentCount() == 0, "A stair at tick " + h.getTick() + ": " + report(active[0])));
        h.runAtTickTime(at, () -> {
            h.assertTrue(done(active[0], walk[0]) && !active[0].hasActiveWorkOrder(), "SETUP: the walk is not over: " + report(active[0]));
            active[0] = reloaded(h, active[0]);
            active[0].setPickUpNearby(true, 32); // the client sends it again
        });
        h.runAtTickTime(500, () -> {
            CompanionActionResult told = CompanionEvents.executeAction(ownerOf(h, active[0]), "pick_up", "minecraft:oak_leaves", 1);
            h.assertTrue(told.success(), "Not told to pick it up: " + told.message());
            order[0] = active[0].activeWorkId();
        });
        h.succeedWhen(() -> h.assertTrue(order[0] != 0 && count(active[0], Items.OAK_LEAVES) == 1 && done(active[0], order[0]), "Did not fetch it when told: " + report(active[0])));
    }

    private static CompanionEntity reloaded(GameTestHelper h, CompanionEntity c) {
        CompoundTag saved = new CompoundTag();
        c.saveWithoutId(saved);
        c.discard();
        CompanionEntity replacement = AICompanionMod.COMPANION.get().create(h.getLevel());
        h.assertTrue(replacement != null, "Could not restore the companion");
        replacement.load(saved);
        replacement.setPos(c.getX(), c.getY(), c.getZ());
        h.assertTrue(h.getLevel().addFreshEntity(replacement) && !replacement.isRemoved(), "Reloaded companion was rejected");
        return replacement;
    }

    /** He leads that many blocks along the platform away from a leaf lying 26 below its edge, his to pick up from that tick of the walk. */
    private static CompanionEntity led(GameTestHelper h, int blocks, int seenAt, ItemEntity[] drop, long[] walk) {
        CompanionEntity c = platform(h, true);
        box(h, 0, 34, 10, 9, 34, 20, Blocks.STONE);
        drop[0] = leafBelow(h);
        box(h, 18, 5, 11, 26, 8, 19, Blocks.STONE);
        drop[0].teleportTo(drop[0].getX(), drop[0].getY() + 4, drop[0].getZ());
        c.setPickUpNearby(true, 32);
        // Away from the drop, along the platform: the batch may have turned the scene round.
        BlockPos from = h.absolutePos(new BlockPos(20, 35, 15)), to = h.absolutePos(new BlockPos(3, 35, 15));
        String way = net.minecraft.core.Direction.getNearest(to.getX() - from.getX(), 0, to.getZ() - from.getZ()).getName();
        CompanionActionResult started = CompanionEvents.executeAction(ownerOf(h, c), "walk_heading", way, blocks);
        h.assertTrue(started.success(), "No walk: " + started.message());
        walk[0] = c.activeWorkId();
        h.runAtTickTime(seenAt, () -> c.claimDrops(java.util.List.of(drop[0])));
        return c;
    }

    private static boolean done(CompanionEntity c, long order) {
        CompanionActionResult result = c.workResult(order);
        return result != null && result.status() == CompanionActionResult.Status.SUCCESS;
    }

    private static net.minecraft.server.level.ServerPlayer ownerOf(GameTestHelper h, CompanionEntity c) {
        return (net.minecraft.server.level.ServerPlayer) h.getLevel().getPlayerByUUID(c.getOwnerId());
    }

    /** The same drop with «Строить себе путь» off: no stair, and the drop is given up honestly as before. */
    @GameTest(template = "way_high", timeoutTicks = 900)
    public static void theSameDropIsNotDescendedToWithoutTheWaySwitch(GameTestHelper h) {
        CompanionEntity c = platform(h, false);
        ItemEntity drop = leafBelow(h);
        c.claimDrops(java.util.List.of(drop));
        boolean[] stepped = {false}, owed = {false};
        h.onEachTick(() -> {
            stepped[0] |= c.getTemporaryDescentCount() > 0;
            owed[0] |= c.hasPendingLoot();
        });
        h.succeedWhen(() -> {
            // The drop must have been his to pick up and then given up: before that the scene has not asked for a way at all.
            h.assertTrue(owed[0] && !c.hasPendingLoot() && !c.isRecoveringDescent() && c.getTemporaryDescentCount() == 0,
                    "The drop is still waiting: " + report(c));
            h.assertTrue(!stepped[0], "A stair was laid with the switch off: " + report(c));
            h.assertTrue(drop.isAlive() && count(c, Items.OAK_LEAVES) == 0, "The drop went into the bag with no stair: " + report(c));
            h.assertTrue(count(c, Items.DIRT) == 32, "Soil spent with the switch off: " + report(c));
        });
    }


    /** A shulker box and gravel come before the soil in the bag: the bridge skips both and lays dirt, never losing a shulker's contents. */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void aShulkerAndGravelAreNotBridgeMaterial(GameTestHelper h) {
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), 1, 1, 1);
        c.setItem(0, new ItemStack(Items.SHULKER_BOX));
        c.setItem(1, new ItemStack(Items.GRAVEL));
        c.setItem(2, new ItemStack(Items.DIRT, 4));
        h.assertTrue(dev.aicompanion.entity.CompanionReach.bridgeMaterial(c).is(Items.DIRT),
                "A shulker box or gravel before dirt was taken for the bridge: " + dev.aicompanion.entity.CompanionReach.bridgeMaterial(c));
        h.assertTrue(!dev.aicompanion.entity.CompanionReach.placeable(new ItemStack(Items.SHULKER_BOX)), "A shulker box was bridge material");
        h.assertTrue(!dev.aicompanion.entity.CompanionReach.placeable(new ItemStack(Items.GRAVEL)), "Gravel was bridge material");
        CompanionEntity bare = h.spawn(AICompanionMod.COMPANION.get(), 2, 1, 1);
        bare.setItem(0, new ItemStack(Items.COBBLESTONE));
        h.assertTrue(dev.aicompanion.entity.CompanionReach.bridgeMaterial(bare).isEmpty(),
                "Cobblestone without a pickaxe was taken for a bridge he cannot take back");
        bare.setItem(1, new ItemStack(Items.DIRT, 2));
        h.assertTrue(dev.aicompanion.entity.CompanionReach.bridgeMaterial(bare).is(Items.DIRT),
                "Dirt after unbreakable cobblestone was not chosen for the bridge");
        h.succeed();
    }

    /** Saved mid-descent, the stair remembers its home: after a reload he climbs back instead of breaking the cell under him. */
    @GameTest(template = "way_high", timeoutTicks = 4000)
    public static void aDescentReloadedMidwayClimbsHomeWithoutFalling(GameTestHelper h) {
        CompanionEntity c = platform(h, true);
        ItemEntity drop = leafBelow(h);
        c.claimDrops(java.util.List.of(drop));
        CompanionEntity[] active = {c};
        boolean[] reloaded = {false};
        h.onEachTick(() -> {
            if (reloaded[0] || active[0].getTemporaryDescentCount() < 3 || active[0].isRecoveringDescent()) return;
            reloaded[0] = true;
            CompoundTag saved = new CompoundTag();
            active[0].saveWithoutId(saved);
            active[0].discard();
            CompanionEntity replacement = AICompanionMod.COMPANION.get().create(h.getLevel());
            h.assertTrue(replacement != null, "Could not restore the companion");
            replacement.load(saved);
            replacement.setPos(active[0].getX(), active[0].getY(), active[0].getZ());
            h.assertTrue(h.getLevel().addFreshEntity(replacement) && !replacement.isRemoved(), "Reloaded companion was rejected");
            active[0] = replacement;
        });
        h.succeedWhen(() -> {
            h.assertTrue(reloaded[0], "The descent never reached a reload: " + report(active[0]));
            h.assertTrue(!active[0].isRecoveringDescent() && active[0].getTemporaryDescentCount() == 0,
                    "After reload the stair is still working: " + report(active[0]));
            int platformY = h.absolutePos(new BlockPos(0, 35, 0)).getY();
            h.assertTrue(active[0].blockPosition().getY() >= platformY, "After reload he did not climb home: " + active[0].position());
        });
    }

    /** A stair cell replaced by the player's same-kind block is left standing when the stair comes back. */
    @GameTest(template = "way_high", timeoutTicks = 4000)
    public static void aPlayerBlockOnTheStairIsLeftStanding(GameTestHelper h) {
        CompanionEntity c = platform(h, true);
        ItemEntity drop = leafBelow(h);
        c.claimDrops(java.util.List.of(drop));
        BlockPos[] replaced = {null};
        h.onEachTick(() -> {
            if (replaced[0] != null || c.getTemporaryDescentCount() < 2) return;
            BlockPos cell = c.temporaryDescentCells().stream().filter(pos -> pos.getY() < c.blockPosition().getY()).findFirst().orElse(null);
            if (cell == null) return;
            replaced[0] = cell.immutable();
            h.getLevel().setBlockAndUpdate(cell, Blocks.DIRT.defaultBlockState());
            CompanionPlayerBuilds.get(h.getLevel().getServer()).record(c.getOwnerId(), h.getLevel(), cell, Blocks.DIRT.defaultBlockState());
        });
        h.succeedWhen(() -> {
            h.assertTrue(replaced[0] != null, "No stair cell was replaced: " + report(c));
            h.assertTrue(!c.isRecoveringDescent() && c.getTemporaryDescentCount() == 0, "The stair is still working: " + report(c));
            h.assertTrue(h.getLevel().getBlockState(replaced[0]).is(Blocks.DIRT), "The player's dirt on the stair was taken up");
            h.assertTrue(count(c, Items.OAK_LEAVES) == 1, "The drop was not taken: " + report(c));
        });
    }

    /**
     * A bridge saved by an older build kept one list for his own floor and every solid cell he merely walked over. With no block
     * type in that old record those cells cannot prove they are his: after load they count only as walked, and the player's wool is
     * left standing.
     */
    @GameTest(template = "way_wide", timeoutTicks = 600)
    public static void anOldBridgePlacedSaveLeavesAPlayersBlockStanding(GameTestHelper h) {
        CompanionEntity c = islands(h, true);
        BlockPos wool = new BlockPos(SPAN_FROM + 1, FLOOR, LANE_Z);
        h.setBlock(wool, Blocks.RED_WOOL);
        CompoundTag tag = new CompoundTag();
        c.saveWithoutId(tag);
        tag.remove("BridgeLaid");
        tag.remove("BridgeDealt");
        // The save stores world coordinates: the plan starts and ends on the banks at his own feet height.
        BlockPos start = h.absolutePos(new BlockPos(SPAN_FROM - 1, FEET, LANE_Z));
        BlockPos end = h.absolutePos(new BlockPos(SPAN_TO + 1, FEET, LANE_Z));
        tag.putLong("BridgeStart", start.asLong());
        tag.putLong("BridgeEnd", end.asLong());
        var cells = new net.minecraft.nbt.ListTag();
        for (int x = SPAN_FROM; x <= SPAN_TO; x++) cells.add(net.minecraft.nbt.LongTag.valueOf(h.absolutePos(new BlockPos(x, FLOOR, LANE_Z)).asLong()));
        tag.put("BridgeCells", cells);
        var placed = new net.minecraft.nbt.ListTag();
        placed.add(net.minecraft.nbt.LongTag.valueOf(h.absolutePos(new BlockPos(SPAN_FROM, FLOOR, LANE_Z)).asLong()));
        placed.add(net.minecraft.nbt.LongTag.valueOf(h.absolutePos(wool).asLong()));
        tag.put("BridgePlaced", placed);
        double x = c.getX(), y = c.getY(), z = c.getZ();
        c.discard();
        CompanionEntity replacement = AICompanionMod.COMPANION.get().create(h.getLevel());
        h.assertTrue(replacement != null, "Could not restore the companion");
        replacement.load(tag);
        replacement.setPos(x, y, z);
        h.assertTrue(h.getLevel().addFreshEntity(replacement) && !replacement.isRemoved(), "Reloaded companion was rejected");
        h.succeedWhen(() -> {
            h.assertTrue(!replacement.isRecoveringBridge() && replacement.getTemporaryBridgeCount() == 0,
                    "The old bridge is still working: " + report(replacement));
            h.assertTrue(h.getBlockState(wool).is(Blocks.RED_WOOL),
                    "The old BridgePlaced took the player's wool: " + h.getBlockState(wool));
        });
    }

    /**
     * A stair saved by an older build knew only `DescentCells`, with no block type. On load those cells cannot prove they are still
     * his: they are left standing, so a player's wool put in a stair cell is not taken.
     */
    @GameTest(template = "way_high", timeoutTicks = 1200)
    public static void anOldDescentCellsSaveLeavesAPlayersBlockStanding(GameTestHelper h) {
        CompanionEntity c = platform(h, true);
        BlockPos wool = new BlockPos(22, 32, 15);
        h.setBlock(wool, Blocks.RED_WOOL);
        CompoundTag tag = new CompoundTag();
        c.saveWithoutId(tag);
        tag.remove("DescentBlocks");
        tag.remove("DescentHome");
        tag.remove("DescentDimension");
        var cells = new net.minecraft.nbt.ListTag();
        cells.add(net.minecraft.nbt.LongTag.valueOf(h.absolutePos(wool).asLong()));
        tag.put("DescentCells", cells);
        double x = c.getX(), y = c.getY(), z = c.getZ();
        c.discard();
        CompanionEntity replacement = AICompanionMod.COMPANION.get().create(h.getLevel());
        h.assertTrue(replacement != null, "Could not restore the companion");
        replacement.setPos(x, y, z);
        replacement.load(tag);
        h.assertTrue(h.getLevel().addFreshEntity(replacement) && !replacement.isRemoved(), "Reloaded companion was rejected");
        h.succeedWhen(() -> {
            h.assertTrue(!replacement.isRecoveringDescent() && replacement.getTemporaryDescentCount() == 0,
                    "The old stair is still working: " + report(replacement));
            h.assertTrue(h.getBlockState(wool).is(Blocks.RED_WOOL),
                    "An old DescentCells entry took the player's wool: " + h.getBlockState(wool));
        });
    }

    /** A bridge saved in its new record keeps its own block type: after load the floor is taken back and the soil returns to the bag. */
    @GameTest(template = "way_wide", timeoutTicks = 2400)
    public static void aBridgeReloadedMidwayStillReturnsItsSoilToTheBag(GameTestHelper h) {
        CompanionEntity c = islands(h, true);
        h.assertTrue(c.startWork("break_block", "minecraft:lapis_ore", 1).success(), "Break order not accepted");
        CompanionEntity[] active = {c};
        boolean[] reloaded = {false};
        h.onEachTick(() -> {
            if (reloaded[0] || active[0].isRecoveringBridge() || active[0].getTemporaryBridgeCount() < 2) return;
            reloaded[0] = true;
            CompoundTag saved = new CompoundTag();
            active[0].saveWithoutId(saved);
            double x = active[0].getX(), y = active[0].getY(), z = active[0].getZ();
            active[0].discard();
            CompanionEntity replacement = AICompanionMod.COMPANION.get().create(h.getLevel());
            h.assertTrue(replacement != null, "Could not restore the companion");
            replacement.load(saved);
            replacement.setPos(x, y, z);
            h.assertTrue(h.getLevel().addFreshEntity(replacement) && !replacement.isRemoved(), "Reloaded companion was rejected");
            active[0] = replacement;
        });
        h.succeedWhen(() -> {
            h.assertTrue(reloaded[0], "The bridge never reached a reload: " + report(active[0]));
            h.assertTrue(!active[0].isRecoveringBridge() && active[0].getTemporaryBridgeCount() == 0,
                    "The reloaded bridge is still working: " + report(active[0]));
            for (int x = SPAN_FROM; x <= SPAN_TO; x++)
                h.assertTrue(h.getBlockState(new BlockPos(x, FLOOR, LANE_Z)).isAir(), "A cell of the floor is still standing at x=" + x);
            h.assertTrue(count(active[0], Items.DIRT) == 32, "The reloaded floor did not return the soil: " + report(active[0]));
        });
    }

    /** Move the bridge part of a saved companion to the Nether test spot, keeping every other saved field as it was. */
    private static void shiftBridge(CompoundTag tag, int dx, int dy, int dz) {
        for (String key : java.util.List.of("BridgeStart", "BridgeEnd")) {
            if (tag.contains(key)) tag.putLong(key, BlockPos.of(tag.getLong(key)).offset(dx, dy, dz).asLong());
        }
        for (String key : java.util.List.of("BridgeCells", "BridgeDealt")) {
            var old = tag.getList(key, net.minecraft.nbt.Tag.TAG_LONG);
            var moved = new net.minecraft.nbt.ListTag();
            for (int index = 0; index < old.size(); index++)
                moved.add(net.minecraft.nbt.LongTag.valueOf(BlockPos.of(((net.minecraft.nbt.LongTag) old.get(index)).getAsLong()).offset(dx, dy, dz).asLong()));
            tag.put(key, moved);
        }
        var own = tag.getList("BridgeLaid", net.minecraft.nbt.Tag.TAG_COMPOUND);
        for (int index = 0; index < own.size(); index++) {
            CompoundTag one = (CompoundTag) own.get(index);
            one.putLong("Pos", BlockPos.of(one.getLong("Pos")).offset(dx, dy, dz).asLong());
        }
    }

    /**
     * A bridge saved in the overworld must not take a same-kind block standing in the Nether at the same coordinates: the record
     * keeps its dimension, and a companion loaded in another world leaves that floor standing.
     */
    @GameTest(template = "way_wide", timeoutTicks = 2400)
    public static void aBridgeSavedInAnotherDimensionLeavesTheBlockStanding(GameTestHelper h) {
        CompanionEntity c = islands(h, true);
        h.assertTrue(c.startWork("break_block", "minecraft:lapis_ore", 1).success(), "Break order not accepted");
        CompanionEntity[] active = {c};
        ServerLevel[] nether = {null};
        BlockPos[] cell = {null};
        boolean[] moved = {false};
        h.onEachTick(() -> {
            if (moved[0] || active[0].isRecoveringBridge() || active[0].getTemporaryBridgeCount() < 2) return;
            moved[0] = true;
            CompoundTag saved = new CompoundTag();
            active[0].saveWithoutId(saved);
            BlockPos first = active[0].temporaryBridgeCells().get(0);
            cell[0] = new BlockPos(3000, 40, 3000);
            shiftBridge(saved, cell[0].getX() - first.getX(), cell[0].getY() - first.getY(), cell[0].getZ() - first.getZ());
            nether[0] = h.getLevel().getServer().getLevel(Level.NETHER);
            h.assertTrue(nether[0] != null, "No Nether to test with");
            ChunkPos chunk = new ChunkPos(cell[0]);
            nether[0].setChunkForced(chunk.x, chunk.z, true);
            nether[0].getChunk(chunk.x, chunk.z);
            nether[0].setBlockAndUpdate(cell[0], Blocks.DIRT.defaultBlockState());
            double x = cell[0].getX() + .5, y = cell[0].getY() + 1, z = cell[0].getZ() + .5;
            active[0].discard();
            CompanionEntity replacement = AICompanionMod.COMPANION.get().create(nether[0]);
            h.assertTrue(replacement != null, "Could not restore the companion");
            replacement.load(saved);
            replacement.setPos(x, y, z);
            h.assertTrue(nether[0].addFreshEntity(replacement) && !replacement.isRemoved(), "Reloaded companion was rejected");
            active[0] = replacement;
        });
        h.succeedWhen(() -> {
            h.assertTrue(moved[0], "The bridge never reached a reload: " + report(active[0]));
            h.assertTrue(!active[0].isRecoveringBridge() && active[0].getTemporaryBridgeCount() == 0,
                    "A bridge saved in another dimension was restored: " + report(active[0]));
            h.assertTrue(nether[0].getBlockState(cell[0]).is(Blocks.DIRT),
                    "The bridge saved in the overworld took the Nether's dirt: " + nether[0].getBlockState(cell[0]));
            // Left forced, the chunk keeps the Nether awake for every scene after this one.
            active[0].discard();
            ChunkPos chunk = new ChunkPos(cell[0]);
            nether[0].setChunkForced(chunk.x, chunk.z, false);
        });
    }

    /**
     * A big plain with a ten-wide gap: the ore across it is far enough that the search for a stand outlasts one tick. The order
     * must keep choosing while the way is WAIT — never end itself because this tick returned no ore.
     */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 2400)
    public static void anOreOrderDoesNotEndWhileItsWayIsStillBeingSearched(GameTestHelper h) {
        int gapFrom = 60, gapTo = 69, oreX = 70, line = 64;
        for (int x = 0; x < 128; x++) for (int z = 0; z < 128; z++) {
            boolean gap = x >= gapFrom && x <= gapTo;
            if (gap) {
                // The world under the template is not empty: clear the gap below the walking level too, so it is no 2-deep step.
                for (int y = -3; y <= 1; y++) h.setBlock(new BlockPos(x, y, z), Blocks.AIR);
            } else {
                h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
                h.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
            }
        }
        h.setBlock(new BlockPos(oreX, 2, line), Blocks.LAPIS_ORE);
        CompanionEntity c = bind(h, h.spawn(AICompanionMod.COMPANION.get(), gapFrom - 4, 2, line), 32);
        c.setBuildWay(true);
        boolean[] bridged = {false};
        h.onEachTick(() -> bridged[0] |= c.getTemporaryBridgeCount() > 0);
        h.assertTrue(c.startWork("mine_ore", "minecraft:lapis_ore", 1).success(), "Ore order not accepted: " + c.getLastTaskResult());
        h.succeedWhen(() -> {
            h.assertTrue(!c.hasActiveWorkOrder(), "The ore order is still going: " + report(c));
            h.assertTrue(bridged[0], "No bridge was built across the void gap: " + report(c));
            h.assertTrue(c.oreWaitAnswers() > 0, "The search never answered WAIT for the ore: " + report(c));
            h.assertTrue(h.getBlockState(new BlockPos(oreX, 2, line)).isAir(), "The ore across the gap was not mined: " + report(c));
            h.assertTrue(count(c, Items.LAPIS_LAZULI) >= 1, "No lapis in the bag: " + report(c));
            h.assertTrue(count(c, Items.DIRT) == 32, "The bridge soil did not come back: " + report(c));
        });
    }

    /** A bridge cleanup warning waits for its own order result and is attached to it, never to a later order. */
    @GameTest(template = "way_wide", timeoutTicks = 3000)
    public static void aBridgeCleanupWarningWaitsForItsOrderResult(GameTestHelper h) {
        CompanionEntity c = islands(h, true);
        h.assertTrue(c.startWork("break_block", "minecraft:lapis_ore", 1).success(), "Break order not accepted");
        long id = c.activeWorkId();
        boolean[] sent = {false};
        h.onEachTick(() -> {
            if (sent[0] || c.isWorking() || !c.isRecoveringBridge()) return;
            sent[0] = true;
            // A lone pillar far from the floor: its cleanup cannot reach the bridge and times out with the warning.
            h.setBlock(new BlockPos(2, 20, 12), Blocks.STONE);
            BlockPos pad = h.absolutePos(new BlockPos(2, 20, 12));
            c.teleportTo(pad.getX() + .5, pad.getY() + 1.0, pad.getZ() + .5);
            c.setDeltaMovement(0, 0, 0);
        });
        h.succeedWhen(() -> {
            h.assertTrue(sent[0], "No bridge cleanup to wait for: " + report(c));
            h.assertTrue(!c.isRecoveringBridge() && c.getTemporaryBridgeCount() == 0, "The bridge is still recovering: " + report(c));
            CompanionActionResult result = c.workResult(id);
            h.assertTrue(result != null, "The order result is missing: " + c.getLastTaskResult());
            h.assertTrue(result.message().contains("Мост оставил на месте"), "The warning is not in the order result: " + result.message());
        });
    }

    /** «Охраняй» mid-stair: the stair comes back at once and climbs him home, not left standing until another order. */
    @GameTest(template = "way_high", timeoutTicks = 1600)
    public static void protectingCleansTheStairAndReturnsTheSoil(GameTestHelper h) {
        CompanionEntity c = platform(h, true);
        c.claimDrops(java.util.List.of(leafBelow(h)));
        boolean[] protecting = {false}, direct = {false};
        h.onEachTick(() -> {
            if (!protecting[0] && c.getTemporaryDescentCount() >= 2 && !c.isRecoveringDescent()) {
                protecting[0] = true;
                c.setProtecting(true);
                direct[0] = c.isRecoveringDescent();
            }
        });
        h.succeedWhen(() -> {
            h.assertTrue(protecting[0], "No stair was laid before protecting: " + report(c));
            h.assertTrue(direct[0], "setProtecting did not start the stair cleanup at once: " + report(c));
            h.assertTrue(!c.isRecoveringDescent() && c.getTemporaryDescentCount() == 0,
                    "The stair still stands while he protects: " + report(c));
            h.assertTrue(count(c, Items.DIRT) == 32, "The stair soil did not come back: " + report(c));
            h.assertTrue(c.blockPosition().getY() >= h.absolutePos(new BlockPos(0, 35, 0)).getY(),
                    "He did not climb home while protecting: " + c.position());
        });
    }

    /**
     * The torch a player puts on a future step of the stair is left standing: the cell is checked again before the soil is laid,
     * and that step keeps its block in the bag (the owner, review 411).
     */
    @GameTest(template = "way_high", timeoutTicks = 4000)
    public static void aTorchOnAFutureStepIsLeftStandingAndCostsNoSoil(GameTestHelper h) {
        CompanionEntity c = platform(h, true);
        c.claimDrops(java.util.List.of(leafBelow(h)));
        boolean[] put = {false};
        BlockPos[] torch = new BlockPos[1];
        h.onEachTick(() -> {
            if (put[0] || c.isRecoveringDescent() || c.getTemporaryDescentCount() < 1) return;
            var laid = new java.util.HashSet<>(c.temporaryDescentCells());
            var plan = c.temporaryDescentPlanCells();
            int start = plan.size() / 2;
            for (int k = 0; k < plan.size(); k++) {
                BlockPos cell = plan.get((start + k) % plan.size());
                if (laid.contains(cell) || !h.getLevel().getBlockState(cell).isAir()) continue;
                if (h.getLevel().getBlockState(cell.below()).isAir())
                    h.getLevel().setBlockAndUpdate(cell.below(), Blocks.STONE.defaultBlockState());
                h.getLevel().setBlockAndUpdate(cell, Blocks.TORCH.defaultBlockState());
                torch[0] = cell;
                put[0] = true;
                break;
            }
        });
        h.succeedWhen(() -> {
            h.assertTrue(put[0], "No future step was found for the torch: " + report(c));
            h.assertTrue(h.getLevel().getBlockState(torch[0]).is(Blocks.TORCH), "The torch on a future step was replaced: " + h.getLevel().getBlockState(torch[0]));
            h.assertTrue(!c.isRecoveringDescent() && c.getTemporaryDescentCount() == 0, "The stair is still working: " + report(c));
            h.assertTrue(count(c, Items.DIRT) == 32, "The soil of the torch cell was spent: " + report(c));
        });
    }

    /** A ready stone step in the middle of the stair is followed on the way home as well, never jumped over (the review, 411). */
    @GameTest(template = "way_high", timeoutTicks = 4000)
    public static void aReadyStoneStepInTheStairIsWalkedBackHome(GameTestHelper h) {
        CompanionEntity c = platform(h, true);
        c.claimDrops(java.util.List.of(leafBelow(h)));
        boolean[] put = {false};
        h.onEachTick(() -> {
            if (put[0] || c.isRecoveringDescent() || c.getTemporaryDescentCount() < 1) return;
            var laid = new java.util.HashSet<>(c.temporaryDescentCells());
            var plan = c.temporaryDescentPlanCells();
            int start = plan.size() / 2;
            for (int k = 0; k < plan.size(); k++) {
                BlockPos cell = plan.get((start + k) % plan.size());
                if (laid.contains(cell) || !h.getLevel().getBlockState(cell).isAir()) continue;
                h.getLevel().setBlockAndUpdate(cell, Blocks.STONE.defaultBlockState());
                put[0] = true;
                break;
            }
        });
        h.succeedWhen(() -> {
            h.assertTrue(put[0], "No ready stone step was put in the stair: " + report(c));
            h.assertTrue(count(c, Items.OAK_LEAVES) == 1, "The drop was not taken: " + report(c));
            h.assertTrue(!c.isRecoveringDescent() && c.getTemporaryDescentCount() == 0, "The stair is still working: " + report(c));
            h.assertTrue(count(c, Items.DIRT) == 32, "Soil not all back: " + report(c));
            h.assertTrue(c.blockPosition().getY() >= h.absolutePos(new BlockPos(0, 35, 0)).getY(), "He did not come home: " + c.position());
        });
    }

    /** A fight six cells from the stair edge: the stair waits, he comes back to it by a path, picks the drop and returns all soil. */
    @GameTest(template = "way_high", timeoutTicks = 8000)
    public static void aFoeFarFromTheStairDoesNotCallItBack(GameTestHelper h) {
        CompanionEntity c = platform(h, true);
        ItemEntity drop = leafBelow(h);
        c.claimDrops(java.util.List.of(drop));
        boolean[] spawned = {false}, everRecoveredWhileFoe = {false}, foughtFar = {false};
        Zombie[] foe = new Zombie[1];
        h.onEachTick(() -> {
            if (!spawned[0]) {
                if (c.getTemporaryDescentCount() < 5 || c.isRecoveringDescent()) return;
                Zombie z = h.spawn(EntityType.ZOMBIE, 14, 35, 15);
                z.setTarget(c);
                c.setTarget(z);
                BlockPos stand = h.absolutePos(new BlockPos(16, 35, 15));
                c.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
                foe[0] = z;
                spawned[0] = true;
                return;
            }
            if (foe[0] != null && foe[0].isAlive()) {
                c.setTarget(foe[0]);
                if (c.isRecoveringDescent()) everRecoveredWhileFoe[0] = true;
                BlockPos edge = h.absolutePos(new BlockPos(21, 35, 15));
                if (c.distanceToSqr(foe[0]) < 16 && Math.abs(foe[0].blockPosition().getX() - edge.getX()) >= 5) foughtFar[0] = true;
            }
        });
        h.succeedWhen(() -> {
            h.assertTrue(spawned[0], "No five steps before the foe: " + report(c));
            h.assertTrue(foughtFar[0], "The fight was not away from the edge: " + report(c));
            h.assertTrue(!everRecoveredWhileFoe[0], "Cleanup started while the foe lived: " + report(c));
            h.assertTrue(foe[0] == null || !foe[0].isAlive(), "The foe is still alive: " + report(c));
            h.assertTrue(count(c, Items.OAK_LEAVES) == 1, "The drop was not taken after the fight: " + report(c)
                    + " drop=" + drop.isAlive() + "@" + h.relativePos(drop.blockPosition()) + " pending=" + c.hasPendingLoot());
            h.assertTrue(count(c, Items.DIRT) == 32, "Soil not all back after the fight: " + report(c));
            h.assertTrue(!c.isRecoveringDescent() && c.getTemporaryDescentCount() == 0, "The stair is still working: " + report(c));
        });
    }

    /** «За мной» during the same fight: the stair still waits for the fight and comes home with every soil block. */
    @GameTest(template = "way_high", timeoutTicks = 12000)
    public static void followingMidFightStillReturnsTheWholeStair(GameTestHelper h) {
        CompanionEntity c = platform(h, true);
        ItemEntity drop = leafBelow(h);
        c.claimDrops(java.util.List.of(drop));
        boolean[] spawned = {false}, followed = {false}, early = {false};
        int[] atFollow = {-1};
        Zombie[] foe = new Zombie[1];
        h.onEachTick(() -> {
            if (!spawned[0]) {
                if (c.getTemporaryDescentCount() < 5 || c.isRecoveringDescent()) return;
                Zombie z = h.spawn(EntityType.ZOMBIE, 14, 35, 15);
                z.setTarget(c); c.setTarget(z); foe[0] = z; spawned[0] = true;
                BlockPos stand = h.absolutePos(new BlockPos(16, 35, 15));
                c.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
                return;
            }
            if (foe[0] != null && foe[0].isAlive()) {
                if (followed[0] && c.getTemporaryDescentCount() < atFollow[0]) early[0] = true;
                if (!followed[0] && c.distanceToSqr(foe[0]) < 16 && Math.abs(c.getY() - foe[0].getY()) < 1.5) {
                    followed[0] = true;
                    atFollow[0] = c.getTemporaryDescentCount();
                    c.setFollowing(true);
                }
                c.setTarget(foe[0]);
            }
        });
        h.succeedWhen(() -> {
            h.assertTrue(followed[0], "«За мной» was never said during the fight: " + report(c));
            h.assertTrue(!early[0], "Cleanup took stair blocks while the foe lived: " + report(c));
            // «За мной» may send him after the player with the drop left lying; the stair's soil must still all return.
            h.assertTrue(count(c, Items.OAK_LEAVES) == 1 || drop.isAlive(), "The drop vanished: " + report(c));
            h.assertTrue(count(c, Items.DIRT) == 32, "Soil not all back: " + report(c));
            h.assertTrue(!c.isRecoveringDescent() && c.getTemporaryDescentCount() == 0, "The stair is still working: " + report(c));
        });
    }

    /** A living drop lifted off the ground for a moment keeps the stair: no early cleanup, first-try return, the player's block stays. */
    @GameTest(template = "way_high", timeoutTicks = 8000)
    public static void aBrieflyLiftedDropDoesNotBringTheStairBackEarly(GameTestHelper h) {
        CompanionEntity c = platform(h, true);
        ItemEntity drop = leafBelow(h);
        drop.setDeltaMovement(0, 0, 0);
        c.claimDrops(java.util.List.of(drop));
        BlockPos[] replaced = {null};
        boolean[] lifted = {false}, early = {false};
        h.onEachTick(() -> {
            if (replaced[0] == null && c.getTemporaryDescentCount() >= 2) {
                BlockPos cell = c.temporaryDescentCells().stream().filter(pos -> pos.getY() < c.blockPosition().getY()).findFirst().orElse(null);
                if (cell != null) {
                    replaced[0] = cell.immutable();
                    h.getLevel().setBlockAndUpdate(cell, Blocks.DIRT.defaultBlockState());
                    CompanionPlayerBuilds.get(h.getLevel().getServer()).record(c.getOwnerId(), h.getLevel(), cell, Blocks.DIRT.defaultBlockState());
                }
            }
            if (!lifted[0] && c.getTemporaryDescentCount() >= 27 && !c.isRecoveringDescent()) {
                drop.move(MoverType.SELF, new Vec3(0, 0.15, 0));
                lifted[0] = true;
            }
            if (lifted[0] && drop.isAlive() && c.isRecoveringDescent()) early[0] = true;
        });
        h.succeedWhen(() -> {
            h.assertTrue(replaced[0] != null, "No stair cell was replaced: " + report(c));
            h.assertTrue(lifted[0], "The drop was never lifted: " + report(c));
            h.assertTrue(!early[0], "The stair came back while the living drop was only lifted: " + report(c));
            h.assertTrue(count(c, Items.OAK_LEAVES) == 1, "The drop was not taken: " + report(c));
            h.assertTrue(!c.isRecoveringDescent() && c.getTemporaryDescentCount() == 0, "The stair is still working: " + report(c));
            h.assertTrue(h.getLevel().getBlockState(replaced[0]).is(Blocks.DIRT), "The player's block on the stair was taken up");
            h.assertTrue(count(c, Items.DIRT) >= 31, "Soil not all back: " + report(c));
        });
    }

    /** An ore in a cave ceiling four blocks above the floor is still taken with a plain walk (the review, 411). */
    @GameTest(template = "way_high", timeoutTicks = 1200)
    public static void anOreFourBlocksAboveTheFloorIsStillTaken(GameTestHelper h) {
        box(h, 0, 0, 0, 20, 0, 20, Blocks.BEDROCK);
        box(h, 0, 1, 0, 20, 1, 20, Blocks.STONE);
        BlockPos ore = new BlockPos(10, 6, 10);
        h.setBlock(ore, Blocks.LAPIS_ORE);
        CompanionEntity c = bind(h, h.spawn(AICompanionMod.COMPANION.get(), 10, 2, 10), 32);
        c.setBuildWay(false);
        h.assertTrue(c.startWork("mine_ore", "minecraft:lapis_ore", 1).success(), "Ore order not accepted: " + c.getLastTaskResult());
        h.succeedWhen(() -> {
            h.assertTrue(!c.hasActiveWorkOrder(), "The order did not end: " + report(c));
            h.assertTrue(h.getBlockState(ore).isAir(), "The ore four above the floor was not mined: " + c.getLastTaskResult());
            h.assertTrue(count(c, Items.LAPIS_LAZULI) >= 1, "No lapis in the bag: " + report(c));
        });
    }

    /** An enemy on top while he climbs home with the drop in his bag: the way back pauses, then still returns every block. */
    @GameTest(template = "way_high", timeoutTicks = 12000)
    public static void anEnemyOnTopWhileHeClimbsStillReturnsTheWholeStair(GameTestHelper h) {
        CompanionEntity c = platform(h, true);
        c.claimDrops(java.util.List.of(leafBelow(h)));
        boolean[] spawned = {false};
        Zombie[] foe = new Zombie[1];
        h.onEachTick(() -> {
            if (!spawned[0]) {
                if (count(c, Items.OAK_LEAVES) < 1 || !c.isRecoveringDescent()
                        || c.getTemporaryDescentCount() < 1 || c.getTemporaryDescentCount() > 5) return;
                Zombie z = h.spawn(EntityType.ZOMBIE, 15, 35, 15);
                z.setTarget(c); c.setTarget(z); foe[0] = z; spawned[0] = true;
                BlockPos stand = h.absolutePos(new BlockPos(17, 35, 15));
                c.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
                return;
            }
            if (foe[0] != null && foe[0].isAlive()) c.setTarget(foe[0]);
        });
        h.succeedWhen(() -> {
            h.assertTrue(spawned[0], "No enemy appeared while he climbed: " + report(c));
            h.assertTrue(foe[0] == null || !foe[0].isAlive(), "The enemy on top is still alive: " + report(c));
            h.assertTrue(count(c, Items.DIRT) == 32, "Soil not all back after the fight on top: " + report(c));
            h.assertTrue(!c.isRecoveringDescent() && c.getTemporaryDescentCount() == 0, "The stair still hangs: " + report(c));
        });
    }

    /** A ready stone step plus a fight on top: cleanup still walks down past the stone and returns every own block. */
    @GameTest(template = "way_high", timeoutTicks = 12000)
    public static void aReadyStoneStepAndAFoeOnTopStillReturnTheWholeStair(GameTestHelper h) {
        CompanionEntity c = platform(h, true);
        c.claimDrops(java.util.List.of(leafBelow(h)));
        boolean[] stone = {false}, spawned = {false};
        Zombie[] foe = new Zombie[1];
        h.onEachTick(() -> {
            if (!stone[0] && !c.isRecoveringDescent() && c.getTemporaryDescentCount() >= 1) {
                var laid = new java.util.HashSet<>(c.temporaryDescentCells());
                int stoneY = h.absolutePos(new BlockPos(0, 32, 0)).getY();
                BlockPos put = c.temporaryDescentPlanCells().stream()
                        .filter(cell -> cell.above().getY() == stoneY && !laid.contains(cell)
                                && h.getLevel().getBlockState(cell).isAir()).findFirst().orElse(null);
                if (put != null) {
                    h.getLevel().setBlockAndUpdate(put, Blocks.STONE.defaultBlockState());
                    stone[0] = true;
                }
            }
            if (!spawned[0]) {
                if (count(c, Items.OAK_LEAVES) < 1 || !c.isRecoveringDescent()
                        || c.getTemporaryDescentCount() < 1 || c.getTemporaryDescentCount() > 5) return;
                Zombie z = h.spawn(EntityType.ZOMBIE, 15, 35, 15);
                z.setTarget(c); c.setTarget(z); foe[0] = z; spawned[0] = true;
                BlockPos stand = h.absolutePos(new BlockPos(17, 35, 15));
                c.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
                return;
            }
            if (foe[0] != null && foe[0].isAlive()) c.setTarget(foe[0]);
        });
        h.succeedWhen(() -> {
            h.assertTrue(stone[0], "No ready stone step appeared: " + report(c));
            h.assertTrue(spawned[0], "No enemy appeared while he climbed: " + report(c));
            h.assertTrue(foe[0] == null || !foe[0].isAlive(), "The enemy on top is still alive: " + report(c));
            h.assertTrue(count(c, Items.DIRT) == 32, "Soil not all back past the stone: " + report(c));
            h.assertTrue(!c.isRecoveringDescent() && c.getTemporaryDescentCount() == 0, "The stair still hangs: " + report(c));
        });
    }

    /** An enemy on the near bank after the ore is in his bag: the way back starts from the far end and returns every block. */
    @GameTest(template = "way_wide", timeoutTicks = 6000)
    public static void anEnemyOnTheNearBankStillReturnsTheWholeBridge(GameTestHelper h) {
        CompanionEntity c = islands(h, true);
        h.assertTrue(c.startWork("break_block", "minecraft:lapis_ore", 1).success(), "Break order not accepted");
        boolean[] spawned = {false};
        Zombie[] foe = new Zombie[1];
        h.onEachTick(() -> {
            if (!spawned[0]) {
                if (count(c, Items.LAPIS_LAZULI) < 1 || !c.isRecoveringBridge() || c.getTemporaryBridgeCount() < 5) return;
                Zombie z = h.spawn(EntityType.ZOMBIE, 9, FEET, LANE_Z + 4);
                z.setTarget(c); c.setTarget(z); foe[0] = z; spawned[0] = true;
                BlockPos stand = h.absolutePos(new BlockPos(8, FEET, LANE_Z + 4));
                c.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
                return;
            }
            if (foe[0] != null && foe[0].isAlive()) c.setTarget(foe[0]);
        });
        h.succeedWhen(() -> {
            h.assertTrue(spawned[0], "No enemy appeared on the near bank: " + report(c));
            h.assertTrue(foe[0] == null || !foe[0].isAlive(), "The enemy on the bank is still alive: " + report(c));
            h.assertTrue(count(c, Items.DIRT) == 32, "Bridge soil not all back after the fight: " + report(c));
            h.assertTrue(!c.isRecoveringBridge() && c.getTemporaryBridgeCount() == 0, "The bridge still hangs: " + report(c));
        });
    }

    /** Two drops far below that he will not walk to do not hold the stair: it goes and the order answer comes. */
    @GameTest(template = "way_high", timeoutTicks = 6000)
    public static void twoDropsHeWillNotFetchDoNotHoldTheStair(GameTestHelper h) {
        CompanionEntity c = platform(h, true);
        ItemEntity leaf = leafBelow(h);
        ItemEntity first = new ItemEntity(h.getLevel(), leaf.getX(), leaf.getY() - 12, leaf.getZ(), new ItemStack(Items.COBBLESTONE));
        ItemEntity second = new ItemEntity(h.getLevel(), leaf.getX(), leaf.getY() - 13, leaf.getZ(), new ItemStack(Items.COBBLESTONE));
        for (ItemEntity extra : java.util.List.of(first, second)) {
            extra.setNoGravity(true);
            extra.setUnlimitedLifetime();
            extra.setDeltaMovement(0, 0, 0);
            h.getLevel().addFreshEntity(extra);
        }
        c.claimDrops(java.util.List.of(leaf, first, second));
        c.setItem(1, new ItemStack(Items.DIRT, 0));
        h.setBlock(new BlockPos(19, 35, 15), Blocks.LAPIS_ORE);
        h.assertTrue(c.startWork("break_block", "minecraft:lapis_ore", 1).success(), "Break order not accepted");
        long id = c.activeWorkId();
        h.succeedWhen(() -> {
            h.assertTrue(count(c, Items.OAK_LEAVES) == 1, "The drop was not taken: " + report(c));
            h.assertTrue(!c.isRecoveringDescent() && c.getTemporaryDescentCount() == 0, "The stair is held by useless drops: " + report(c));
            CompanionActionResult result = c.workResult(id);
            h.assertTrue(result != null, "The order answer did not come: " + c.getLastTaskResult());
            h.assertTrue(count(c, Items.DIRT) == 32, "Soil not all back: " + report(c));
        });
    }

    /**
     * A stone platform thirty above the stone floor, Oleg on it one block from the edge, the same thirty-two blocks of soil, and a
     * leaf lying on the floor just under the edge, claimed as his own drop.
     */
    private static CompanionEntity platform(GameTestHelper h, boolean buildWay) {
        box(h, 0, 0, 0, 40, 0, 40, Blocks.BEDROCK);
        box(h, 0, 1, 0, 40, 4, 40, Blocks.STONE);
        box(h, 10, 34, 10, 21, 34, 20, Blocks.STONE);
        CompanionEntity c = bind(h, h.spawn(AICompanionMod.COMPANION.get(), 20, 35, 15), 32);
        c.setBuildWay(buildWay);
        ItemEntity leaf = new ItemEntity(h.getLevel(), h.absolutePos(new BlockPos(22, 5, 15)).getX() + .5D,
                h.absolutePos(new BlockPos(22, 5, 15)).getY() + .2D, h.absolutePos(new BlockPos(22, 5, 15)).getZ() + .5D,
                new ItemStack(Items.OAK_LEAVES));
        leaf.setUnlimitedLifetime();
        leaf.setDeltaMovement(0, 0, 0);
        h.getLevel().addFreshEntity(leaf);
        return c;
    }

    /** The leaf lying on the floor under the platform edge, put there by {@link #platform}. */
    private static ItemEntity leafBelow(GameTestHelper h) {
        BlockPos low = h.absolutePos(new BlockPos(22, 5, 15));
        var found = h.getLevel().getEntitiesOfClass(ItemEntity.class,
                new AABB(low.getX(), low.getY(), low.getZ(), low.getX() + 1, low.getY() + 2, low.getZ() + 1));
        h.assertTrue(!found.isEmpty(), "SETUP: the leaf is not lying under the platform edge");
        return found.getFirst();
    }

    /** Item entities lying in the span, at any height below the walking level: the blocks of his floor that fell into the gap. */
    private static int lying(GameTestHelper h) {
        BlockPos low = h.absolutePos(new BlockPos(SPAN_FROM, 1, LANE_Z - 1));
        BlockPos high = h.absolutePos(new BlockPos(SPAN_TO + 1, FLOOR, LANE_Z + 2));
        return h.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(low.getX(), low.getY(), low.getZ(),
                high.getX(), high.getY(), high.getZ())).size();
    }

    private static String report(CompanionEntity c) {
        return c.getLastTaskResult() + " | bridge=" + c.getTemporaryBridgeCount() + "/" + c.isRecoveringBridge()
                + " stair=" + c.getTemporaryDescentCount() + "/" + c.isRecoveringDescent() + " | bag: " + c.getStoredItemsSummary()
                + " | act=" + c.getActivityForAi() + " at=" + c.blockPosition() + " tgt=" + c.getTarget() + " hp=" + c.getHealth();
    }

    private static int count(CompanionEntity c, Item item) {
        int count = 0;
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(item)) count += c.getItem(slot).getCount();
        for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND}) if (c.getItemBySlot(slot).is(item)) count += c.getItemBySlot(slot).getCount();
        return count;
    }

    private static void box(GameTestHelper h, int x1, int y1, int z1, int x2, int y2, int z2, Block block) {
        for (int x = x1; x <= x2; x++) for (int y = y1; y <= y2; y++) for (int z = z1; z <= z2; z++) h.setBlock(new BlockPos(x, y, z), block);
    }
}
