package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Ticket 272: a pit he dug by the water, and a rescue that never gave up. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionOwnPitTests {
    /**
     * The owner's pit by the water, copied from the world (game 26.12, 22:45: corner 2988,58,2977): he stood in its corner for good,
     * «Возвращаюсь к верстаку» and «не получилось выбраться» in turn. Back from the stone he mined he now comes out and makes the bow.
     */
    @GameTest(template = "marathon_pit_by_the_water", timeoutTicks = 600, batch = "own_pit")
    public static void outOfThePitByTheWaterToTheBench(GameTestHelper h) { pit(h, true, false); }

    /** The same pit turned half round: another corner to be caught in. */
    @GameTest(template = "marathon_pit_by_the_water", timeoutTicks = 600, rotationSteps = 2, batch = "own_pit_turned")
    public static void outOfThePitTurnedAround(GameTestHelper h) { pit(h, true, false); }

    /** The water has run into the pit: he is afloat under the step, and comes out all the same. */
    @GameTest(template = "marathon_pit_by_the_water", timeoutTicks = 600, batch = "own_pit")
    public static void outOfThePitFilledByTheWaterToTheBench(GameTestHelper h) { pit(h, false, false); }

    @GameTest(template = "marathon_pit_by_the_water", timeoutTicks = 1200, batch = "own_pit")
    public static void outOfThePitUnderALowRoof(GameTestHelper h) { pit(h, true, true); }

    private static void pit(GameTestHelper h, boolean dry, boolean roof) {
        BlockPos found = null;
        for (BlockPos pos : BlockPos.betweenClosed(0, 0, 0, 15, 12, 15))
            if (h.getBlockState(pos).is(Blocks.CRAFTING_TABLE)) found = pos.immutable();
        h.assertTrue(found != null, "No bench in the template");
        BlockPos bench = found;
        // From the template's own cells to the test's.
        BlockPos shift = bench.subtract(new BlockPos(11, 7, 8));
        // In the game this water lay still beside the dry cell; set down as a structure it would run into it.
        if (dry) h.getLevel().getFluidTicks().clearArea(net.minecraft.world.level.levelgen.structure.BoundingBox.fromCorners(
                h.absolutePos(shift), h.absolutePos(shift.offset(15, 11, 15))));
        if (roof) h.setBlock(shift.offset(7, 5, 8), Blocks.STONE);
        var from = h.absoluteVec(new net.minecraft.world.phys.Vec3(7.508, 2, 8.586).add(shift.getX(), shift.getY(), shift.getZ()));
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), shift.offset(7, 2, 8));
        c.teleportTo(from.x, from.y, from.z);
        own(h, c, h.absoluteVec(new net.minecraft.world.phys.Vec3(13.5, 8, 12.5).add(shift.getX(), shift.getY(), shift.getZ())));
        c.setSearchRadius(16); c.setLifestyle(false, false); c.setFollowing(false);
        c.rememberPlaced(h.absolutePos(bench));
        ItemStack[] bag = {new ItemStack(Items.STONE_PICKAXE), new ItemStack(Items.COBBLESTONE, 64), new ItemStack(Items.ACACIA_LOG, 17),
                new ItemStack(Items.CRAFTING_TABLE), new ItemStack(Items.STICK, 3), new ItemStack(Items.STRING, 6), new ItemStack(Items.DIRT, 13)};
        for (int slot = 0; slot < bag.length; slot++) c.setItem(slot, bag[slot]);
        h.runAfterDelay(5, () -> h.assertTrue(c.startWork("bench_craft", "minecraft:bow", 1).success(), "Craft order not accepted: " + c.getLastTaskResult()));
        h.succeedWhen(() -> {
            h.assertTrue(h.getTick() > 5 && bow(c), "No bow: " + c.getLastTaskResult() + " at " + h.relativePos(c.blockPosition()).subtract(shift).toShortString());
            // Out on his own legs to the bench that stands there: a new one set down in the pit is no way out of it.
            h.assertTrue(has(c, Items.CRAFTING_TABLE), "Set down his own bench instead of getting out: " + c.getLastTaskResult());
        });
    }

    /** The way to the bench is found, but his legs never take it (knocked back every tick, as by the current in the pit). */
    @GameTest(template = "tall_tree", timeoutTicks = 2400, batch = "own_pit_held")
    public static void heldShortOfTheBenchHeSetsDownHisOwn(GameTestHelper h) { held(h, true); }

    @GameTest(template = "tall_tree", timeoutTicks = 2400, batch = "own_pit_held_bare")
    public static void heldShortOfTheBenchWithNoneOfHisOwnTheOrderEnds(GameTestHelper h) { held(h, false); }

    /** The bench he knows of is walled in: no way to it at all, and his own is in the bag. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400, batch = "own_pit_walled")
    public static void theBenchWalledInHeSetsDownHisOwnAndTakesItBack(GameTestHelper h) {
        floor(h);
        BlockPos bench = new BlockPos(22, 6, 16);
        for (BlockPos pos : BlockPos.betweenClosed(bench.offset(-1, 0, -1), bench.offset(1, 1, 1))) h.setBlock(pos, Blocks.BEDROCK);
        h.setBlock(bench, Blocks.CRAFTING_TABLE);
        craftsAt(h, bench, new net.minecraft.world.phys.Vec3(16.5, 6, 20.5), true, false);
    }

    private static void floor(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 5, z), Blocks.BEDROCK);
    }

    private static void held(GameTestHelper h, boolean ownBench) {
        floor(h);
        BlockPos bench = new BlockPos(16, 6, 11);
        h.setBlock(bench, Blocks.CRAFTING_TABLE);
        craftsAt(h, bench, new net.minecraft.world.phys.Vec3(20.5, 6, 20.5), ownBench, true);
    }

    private static void craftsAt(GameTestHelper h, BlockPos bench, net.minecraft.world.phys.Vec3 player, boolean ownBench, boolean held) {
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), 16, 6, 16);
        own(h, c, h.absoluteVec(player));
        c.setFollowing(false); c.setLifestyle(false, false); c.rememberPlaced(h.absolutePos(bench));
        c.setItem(0, new ItemStack(Items.STICK, 3));
        c.setItem(1, new ItemStack(Items.STRING, 3));
        if (ownBench) c.setItem(2, new ItemStack(Items.CRAFTING_TABLE));
        var at = h.absoluteVec(new net.minecraft.world.phys.Vec3(16.5, 6, 16.5));
        h.runAfterDelay(5, () -> h.assertTrue(c.startWork("bench_craft", "minecraft:bow", 1).success(), "Craft order not accepted: " + c.getLastTaskResult()));
        if (held) h.onEachTick(() -> c.teleportTo(at.x, at.y, at.z));
        h.succeedWhen(() -> {
            h.assertTrue(h.getTick() > 10 && !c.isWorking(), "Still at it after " + h.getTick() + " ticks: " + c.getLastTaskResult());
            h.assertTrue(bow(c) == ownBench, "Unexpected end: " + c.getLastTaskResult());
            h.assertTrue(has(c, Items.CRAFTING_TABLE) == ownBench, "Left his own bench behind: " + c.getLastTaskResult());
            h.assertTrue(ownBench || c.getLastTaskResult().contains("Не смог добраться до верстака"), "Ended for another reason: " + c.getLastTaskResult());
        });
    }

    private static void own(GameTestHelper h, CompanionEntity c, net.minecraft.world.phys.Vec3 stand) {
        var owner = h.makeMockServerPlayerInLevel();
        owner.teleportTo(stand.x, stand.y, stand.z);
        owner.setInvulnerable(true);
        c.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
    }

    private static boolean bow(CompanionEntity c) { return has(c, Items.BOW) || c.getMainHandItem().is(Items.BOW); }

    private static boolean has(CompanionEntity c, net.minecraft.world.item.Item item) {
        return java.util.stream.IntStream.range(0, c.getContainerSize()).anyMatch(slot -> c.getItem(slot).is(item));
    }
}
