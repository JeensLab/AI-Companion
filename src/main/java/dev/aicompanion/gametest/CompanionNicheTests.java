package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionShaftPlan;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

import static dev.aicompanion.gametest.CompanionMineArena.CENTER;
import static dev.aicompanion.gametest.CompanionMineArena.GROUND;
import static dev.aicompanion.gametest.CompanionMineArena.SIZE;
import static dev.aicompanion.gametest.CompanionMineArena.count;
import static dev.aicompanion.gametest.CompanionMineArena.mountain;
import static dev.aicompanion.gametest.CompanionMineArena.rel;
import static dev.aicompanion.gametest.CompanionMineArena.report;

/**
 * Ticket 170 (series seed 314159, mobs): on the one-wide stairs of the mine there was no free cell for a bench or a furnace, and the iron
 * pickaxe stopped the goal at «Не нашёл безопасное место для Furnace». Now he cuts a niche in the side wall with a pickaxe, as a player
 * does, and sets the block in it; where the wall may not be cut (water behind it) or he has no pickaxe for stone, the refusal stays.
 * Arena as in the other mine tests; stand k of the stairs is (24, 22-k, 24-k).
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionNicheTests {
    private static final int STAIRS = 8, WORN_IN_THE_RUN = 242;

    private CompanionNicheTests() { }

    /** Stone, planks for a bench, raw iron and coal in the bag, a pickaxe in hand: the furnace is made at a bench set in one niche and set down in another. */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = 2400)
    public static void aBenchAndAFurnaceGoIntoNichesCutInTheWallsOfAOneWideStair(GameTestHelper h) {
        niches(h, false);
    }

    /** The same with a floor torch in the very cell he stands in (the furnace at 307 62 -5, series seed 314159): a torch on his own floor holds up no wall block. */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = 2400)
    public static void aFloorTorchInHisOwnCellDoesNotStopTheNiche(GameTestHelper h) {
        niches(h, true);
    }

    private static void niches(GameTestHelper h, boolean torch) {
        List<BlockPos> stairs = stairs(h);
        CompanionEntity c = rig(h, stairs, true);
        BlockPos at = stairs.get(STAIRS);
        if (torch) h.getLevel().setBlock(at, Blocks.TORCH.defaultBlockState(), 2 | 16);
        long stone = loose(h, c, Items.COBBLESTONE) + count(c, Items.COBBLESTONE);
        h.assertTrue(c.startWork("smelt_items", "minecraft:raw_iron", 1).success(), "Smelting not accepted: " + c.getLastTaskResult());
        long id = c.activeWorkId();
        String[] ended = {null};
        h.onEachTick(() -> { if (ended[0] == null && c.activeWorkId() != id) ended[0] = c.getLastTaskResult(); });
        h.succeedWhen(() -> {
            h.assertTrue(blocks(h, Blocks.CRAFTING_TABLE) == 1 && blocks(h, Blocks.FURNACE) == 1, "Bench " + blocks(h, Blocks.CRAFTING_TABLE) + ", furnace " + blocks(h, Blocks.FURNACE) + ", the order ended with: " + ended[0] + " | " + report(c));
            for (BlockPos stand : stairs.subList(1, stairs.size())) h.assertTrue(CompanionShaftPlan.columnOpen(h.getLevel(), stand), "A step is shut at " + rel(h, stand).toShortString() + " | " + report(c));
            // The rock cut for the niches (two blocks each) is in the bag or lies on the ground, the furnace took eight of the stone.
            h.assertTrue(count(c, Items.COBBLESTONE) + loose(h, c, Items.COBBLESTONE) >= stone - 8 + 4, "Stone lost: " + count(c, Items.COBBLESTONE) + " in the bag | " + report(c));
            h.assertTrue(c.blockPosition().distManhattan(at) <= 3, "He left the stairs: " + c.blockPosition().toShortString());
            h.assertTrue(!c.mineSite().dug().isEmpty(), "The niche is not in the record as his own air, a later step would judge it a cave | " + report(c));
        });
    }

    /**
     * Game 31.12, 13:47: three diamonds and a bench in the bag at the foot of his stairs, and «craft a diamond pickaxe» was refused for want of
     * a cell for the bench: a craft made from the bag cut no niche, so he climbed to the surface for it.
     */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = 2400)
    public static void aCraftFromTheBagCutsANicheForItsBench(GameTestHelper h) {
        List<BlockPos> stairs = stairs(h);
        CompanionEntity c = rig(h, stairs, true);
        BlockPos at = stairs.get(STAIRS);
        ItemStack[] bag = {new ItemStack(Items.STONE_PICKAXE), new ItemStack(Items.DIAMOND, 3), new ItemStack(Items.STICK, 2), new ItemStack(Items.CRAFTING_TABLE)};
        for (int slot = 0; slot < c.getContainerSize(); slot++) c.setItem(slot, slot < bag.length ? bag[slot] : ItemStack.EMPTY);
        var player = ownOwner(h, c);
        // The light over the mountain just built is settled by then: under an open sky no niche is cut.
        h.runAtTickTime(20, () -> {
            var ordered = dev.aicompanion.entity.CompanionEvents.executeAction(player, "craft_item", "minecraft:diamond_pickaxe", 1);
            h.assertTrue(ordered.success(), "Refused: " + ordered.message());
        });
        h.succeedWhen(() -> {
            h.assertTrue(count(c, Items.DIAMOND_PICKAXE) + (c.getMainHandItem().is(Items.DIAMOND_PICKAXE) ? 1 : 0) > 0, "No pickaxe: " + c.getLastTaskResult() + " | " + report(c));
            h.assertTrue(c.blockPosition().distManhattan(at) <= 3, "He left the stairs: " + c.blockPosition().toShortString());
            for (BlockPos stand : stairs.subList(1, stairs.size())) h.assertTrue(CompanionShaftPlan.columnOpen(h.getLevel(), stand), "A step is shut at " + rel(h, stand).toShortString() + " | " + report(c));
        });
    }

    /** A player of its own: the mock players of the rig share one name, and an order by it goes to whichever companion that name has. */
    private static net.minecraft.server.level.ServerPlayer ownOwner(GameTestHelper h, CompanionEntity c) {
        var cookie = net.minecraft.server.network.CommonListenerCookie.createInitial(new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "test-mock-player"), false);
        var player = new net.minecraft.server.level.ServerPlayer(h.getLevel().getServer(), h.getLevel(), cookie.gameProfile(), cookie.clientInformation());
        var connection = new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND);
        new io.netty.channel.embedded.EmbeddedChannel(connection);
        h.getLevel().getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
        player.teleportTo(c.getX(), c.getY(), c.getZ());
        c.setOwnerId(player.getUUID());
        player.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        dev.aicompanion.entity.CompanionEvents.getOwnedCompanion(player);
        return player;
    }

    /** Water behind both walls: nothing is cut, the bench is refused as before, and the planks are kept. */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = 2400)
    public static void noNicheIsCutWhereWaterLiesBehindTheWall(GameTestHelper h) {
        refused(h, true, true, (c, stairs) -> { });
    }

    /** No pickaxe: rock is not taken by hand, so the walls stay and the refusal stays. */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = 2400)
    public static void noNicheIsCutInStoneWithBareHands(GameTestHelper h) {
        refused(h, false, false, (c, stairs) -> { });
    }

    /** The «Пробивать проход» switch is off: he cuts no wall for a block either. */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = 2400)
    public static void noNicheIsCutWithTheDigThroughSwitchOff(GameTestHelper h) {
        refused(h, true, false, (c, stairs) -> c.setDigThrough(false));
    }

    /** A corridor far from the mine on record (a wall of a base, the Nether): its wall is no niche. */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = 2400)
    public static void noNicheIsCutInAWallFarFromTheMineOnRecord(GameTestHelper h) {
        refused(h, true, false, (c, stairs) -> {
            c.mineSite().clear();
            c.mineSite().start(h.absolutePos(new BlockPos(CENTER - 18, GROUND + 1, CENTER + 18)), Direction.NORTH);
        });
    }

    /** No room in the bag for the stone of the niche: it is not cut (the rock would lie in the niche and the cell would be refused). */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = 2400)
    public static void noNicheIsCutWithAFullBag(GameTestHelper h) {
        refused(h, true, false, (c, stairs) -> {
            c.setItem(1, new ItemStack(Items.COBBLESTONE, 64));
            for (int slot = 5; slot < c.getContainerSize(); slot++) c.setItem(slot, new ItemStack(Items.DIRT, 64));
        });
    }

    /**
     * Expedition, no stone pickaxe (an iron one with wear to spare, stone, sticks, planks in the bag), the steps above him lit by floor torches so
     * that no cell is free for a bench: the pickaxe is made at once at a bench set in a niche cut in the wall, before any step is dug deeper.
     */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = 2400)
    public static void aBenchForAStonePickaxeInAnExpeditionGoesIntoANiche(GameTestHelper h) {
        expedition(h, 0);
    }

    /** The same with eight blocks left in the iron pickaxe, as in the run (307 60 -4, 242 of 250): the niche takes two of them, the stone pickaxe then spares the rest. */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = 2400)
    public static void aNearlyWornIronPickaxeStillCutsTheNicheForAStoneOne(GameTestHelper h) {
        expedition(h, WORN_IN_THE_RUN);
    }

    /** Worn down to what the diamonds themselves take: no niche is cut with it, and not a point of its wear is spent. */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = 600)
    public static void anIronPickaxeAtItsReserveIsNotWornForAnExpeditionNiche(GameTestHelper h) {
        expedition(h, new ItemStack(Items.IRON_PICKAXE).getMaxDamage() - 5);
    }

    private static void expedition(GameTestHelper h, int ironWear) {
        List<BlockPos> stairs = stairs(h);
        CompanionEntity c = rig(h, stairs, false);
        BlockPos at = stairs.get(STAIRS);
        ItemStack iron = new ItemStack(Items.IRON_PICKAXE);
        iron.setDamageValue(ironWear);
        ItemStack[] bag = {iron, new ItemStack(Items.COBBLESTONE, 64), new ItemStack(Items.OAK_PLANKS, 4), new ItemStack(Items.STICK, 8), new ItemStack(Items.TORCH, 16), new ItemStack(Items.BREAD, 8)};
        for (int slot = 0; slot < c.getContainerSize(); slot++) c.setItem(slot, slot < bag.length ? bag[slot] : ItemStack.EMPTY);
        for (BlockPos step : stairs.subList(STAIRS - 3, STAIRS)) h.getLevel().setBlock(step, Blocks.TORCH.defaultBlockState(), 2 | 16);
        List<BlockPos> walls = List.of(at.east(), at.east().above(), at.west(), at.west().above());
        h.assertTrue(c.startWork("dig_for_diamonds", "", 1).success(), "Diamond mine not accepted: " + c.getLastTaskResult());
        h.onEachTick(() -> {
            if (ironWear > WORN_IN_THE_RUN) {
                for (BlockPos wall : walls) h.assertTrue(!h.getLevel().getBlockState(wall).isAir(), "The wall was cut with the iron pickaxe at its reserve | " + report(c));
                h.assertTrue(ironDamage(c) == ironWear, "The reserve of the iron pickaxe was worn: " + ironDamage(c) + " | " + report(c));
                if (h.getTick() > 300) h.succeed();
                return;
            }
            if (count(c, Items.STONE_PICKAXE) == 0) {
                h.assertTrue(c.mineSite().stands().size() <= STAIRS, "He dug deeper before the pickaxe was made, at " + c.mineSite().stands().size() + " stands | " + report(c));
                return;
            }
            h.assertTrue(c.mineSite().stands().size() <= STAIRS, "The pickaxe was made only after digging deeper | " + report(c));
            h.assertTrue(walls.stream().anyMatch(wall -> !h.getLevel().getBlockState(wall).is(Blocks.STONE)), "No niche was cut beside the stand | " + report(c));
            h.assertTrue(ironDamage(c) <= ironWear + 2, "The niche wore the iron pickaxe by more than its two blocks: " + ironDamage(c) + " | " + report(c));
            for (BlockPos stand : stairs.subList(1, stairs.size())) h.assertTrue(CompanionShaftPlan.columnOpen(h.getLevel(), stand), "A step is shut at " + rel(h, stand).toShortString() + " | " + report(c));
            h.succeed();
        });
    }

    private static void refused(GameTestHelper h, boolean pickaxe, boolean water, java.util.function.BiConsumer<CompanionEntity, List<BlockPos>> tweak) {
        List<BlockPos> stairs = stairs(h);
        BlockPos at = stairs.get(STAIRS);
        if (water) for (Direction side : new Direction[]{Direction.EAST, Direction.WEST}) for (int up = 0; up <= 1; up++)
            h.getLevel().setBlock(at.relative(side, 2).above(up), Blocks.WATER.defaultBlockState(), 2 | 16);
        CompanionEntity c = rig(h, stairs, pickaxe);
        tweak.accept(c, stairs);
        List<BlockPos> walls = List.of(at.east(), at.east().above(), at.west(), at.west().above());
        h.assertTrue(c.startWork("smelt_items", "minecraft:raw_iron", 1).success(), "Smelting not accepted: " + c.getLastTaskResult());
        long id = c.activeWorkId();
        h.onEachTick(() -> {
            for (BlockPos wall : walls) h.assertTrue(!h.getLevel().getBlockState(wall).isAir(), "The wall was cut at " + rel(h, wall).toShortString() + " | " + report(c));
            h.assertTrue(blocks(h, Blocks.CRAFTING_TABLE) == 0 && blocks(h, Blocks.FURNACE) == 0, "A block was set down | " + report(c));
            // The tick the order ends: its own word, before the autonomy of the rig takes up the leftover planks.
            if (c.activeWorkId() == id) return;
            h.assertTrue(!c.didLastTaskSucceed() && c.getLastTaskResult().contains("место"), "The refusal is not the honest one: " + report(c));
            h.assertTrue(count(c, Items.OAK_PLANKS) == 4 && count(c, Items.RAW_IRON) == 1, "Materials lost | " + report(c));
            h.succeed();
        });
    }

    /** The stairs dug and recorded as in the other mine tests, empty of stones; the rock around them is not touched. */
    private static List<BlockPos> stairs(GameTestHelper h) {
        mountain(h);
        BlockPos entrance = h.absolutePos(new BlockPos(CENTER, GROUND + 1, CENTER));
        List<BlockPos> stairs = CompanionShaftPlan.stands(entrance, Direction.NORTH, STAIRS);
        for (BlockPos stand : stairs) for (BlockPos cell : CompanionShaftPlan.column(stand)) h.getLevel().setBlock(cell, Blocks.AIR.defaultBlockState(), 2 | 16);
        return stairs;
    }

    /** At the foot of the stairs, a bag of nothing but what the furnace needs: sixteen stone, four planks, one raw iron, a coal; a stone pickaxe in hand and in the bag, or none. */
    private static CompanionEntity rig(GameTestHelper h, List<BlockPos> stairs, boolean pickaxe) {
        CompanionEntity c = CompanionMineArena.rig(h);
        for (int slot = 0; slot < c.getContainerSize(); slot++) c.setItem(slot, ItemStack.EMPTY);
        if (!pickaxe) c.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        ItemStack[] bag = {pickaxe ? new ItemStack(Items.STONE_PICKAXE) : ItemStack.EMPTY, new ItemStack(Items.COBBLESTONE, 16), new ItemStack(Items.OAK_PLANKS, 4), new ItemStack(Items.RAW_IRON), new ItemStack(Items.COAL)};
        for (int slot = 0; slot < bag.length; slot++) c.setItem(slot, bag[slot]);
        c.mineSite().start(stairs.get(0), Direction.NORTH);
        for (BlockPos stand : stairs.subList(1, stairs.size())) c.mineSite().reached(stand);
        // The own mine of the goal: the autonomy remembers the surface as its workplace and keeps the way back, so no step of the stairs takes a block.
        c.autonomy().setEnabled(true);
        BlockPos at = stairs.get(STAIRS);
        c.teleportTo(at.getX() + .5, at.getY(), at.getZ() + .5);
        return c;
    }

    /** The wear of the iron pickaxe wherever he has it (bag or hands). */
    private static int ironDamage(CompanionEntity c) {
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(Items.IRON_PICKAXE)) return c.getItem(slot).getDamageValue();
        return c.getMainHandItem().is(Items.IRON_PICKAXE) ? c.getMainHandItem().getDamageValue() : -1;
    }

    private static int blocks(GameTestHelper h, Block block) {
        int found = 0;
        for (int x = 1; x < SIZE - 1; x++) for (int z = 1; z < SIZE - 1; z++) for (int y = 1; y <= GROUND + 1; y++) if (h.getBlockState(new BlockPos(x, y, z)).is(block)) found++;
        return found;
    }

    /** Items of the kind lying in the world, not yet picked up. */
    private static int loose(GameTestHelper h, CompanionEntity c, net.minecraft.world.item.Item item) {
        int found = 0;
        for (ItemEntity entity : h.getLevel().getEntitiesOfClass(ItemEntity.class, c.getBoundingBox().inflate(8))) if (entity.getItem().is(item)) found += entity.getItem().getCount();
        return found;
    }
}
