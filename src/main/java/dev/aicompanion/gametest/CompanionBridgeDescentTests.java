package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.entity.CompanionMarkers;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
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
        CompanionMarkers.get(h.getLevel().getServer()).add(c.getOwnerId(), "дом",
                h.getLevel().dimension(), h.absolutePos(new BlockPos(12, FEET, LANE_Z)), h.getLevel().getGameTime());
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
            h.setBlock(first, Blocks.RED_WOOL);
            c.setFollowing(false);
        });
        h.succeedWhen(() -> {
            h.assertTrue(seen[0], "The bridge was never begun: " + report(c));
            h.assertTrue(!c.hasActiveWorkOrder() && !c.isRecoveringBridge() && c.getTemporaryBridgeCount() == 0,
                    "The way back never ended: " + report(c));
            h.assertTrue(h.getBlockState(first).is(Blocks.RED_WOOL), "The player's wool was taken up: " + h.getBlockState(first));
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
            if (c.hasActiveWorkOrder() || c.isRecoveringBridge() || c.getTemporaryBridgeCount() > 0) return;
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
            if (c.hasActiveWorkOrder() || c.isRecoveringBridge() || c.getTemporaryBridgeCount() > 0) return;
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
            if (c.hasActiveWorkOrder()) return;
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
            if (c.isRecoveringDescent() || c.getTemporaryDescentCount() > 0) return;
            h.assertTrue(stepped[0], "No stair was laid down: " + report(c));
            h.assertTrue(count(c, Items.OAK_LEAVES) == 1, "The drop was not taken: " + report(c));
            h.assertTrue(c.blockPosition().getY() >= h.absolutePos(new BlockPos(0, 35, 0)).getY(), "He did not come back up: " + c.position());
            h.assertTrue(count(c, Items.DIRT) == 32, "Soil not all back: " + report(c));
            h.assertTrue(!drop.isAlive(), "The drop is still lying below");
        });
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
            if (!owed[0] || c.hasPendingLoot() || c.isRecoveringDescent() || c.getTemporaryDescentCount() > 0) return;
            h.assertTrue(!stepped[0], "A stair was laid with the switch off: " + report(c));
            h.assertTrue(drop.isAlive() && count(c, Items.OAK_LEAVES) == 0, "The drop went into the bag with no stair: " + report(c));
            h.assertTrue(count(c, Items.DIRT) == 32, "Soil spent with the switch off: " + report(c));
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
                + " stair=" + c.getTemporaryDescentCount() + "/" + c.isRecoveringDescent() + " | bag: " + c.getStoredItemsSummary();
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
