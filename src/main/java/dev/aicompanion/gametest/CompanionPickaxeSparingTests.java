package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** A diamond pickaxe is not worn on rock a stone one takes (ticket 273): in the mine, and in a stone order with both. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionPickaxeSparingTests {
    private static final int GROUND = 21, DEPTH = 6, TIMEOUT = 9000, NO_ROOM_WEAR = 8, ABOVE_THE_ORE = 8;

    /** The stone pickaxes are gone, stone, sticks and a bench are in the bag: a new stone one is made where he stands. */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void mineMakesAStonePickaxeBeforeTheDiamondOneDigsRock(GameTestHelper h) {
        CompanionEntity c = CompanionDiamondGoalTests.rig(h, true, new ItemStack(Items.DIAMOND_PICKAXE), new ItemStack(Items.COBBLESTONE, 16),
                new ItemStack(Items.STICK, 8), new ItemStack(Items.CRAFTING_TABLE), new ItemStack(Items.TORCH, 16), new ItemStack(Items.BREAD, 8)).c();
        c.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        h.assertTrue(c.startWork("dig_for_diamonds", "", 1).success(), "Diamond mine not accepted: " + c.getLastTaskResult());
        h.onEachTick(() -> h.assertTrue(wear(c, Items.DIAMOND_PICKAXE) <= 0, "The diamond pickaxe dug rock: " + wear(c, Items.DIAMOND_PICKAXE)));
        h.succeedWhen(() -> {
            h.assertTrue(h.relativePos(c.blockPosition()).getY() <= GROUND - DEPTH, "Not deep enough yet: " + c.getLastTaskResult());
            h.assertTrue(wear(c, Items.STONE_PICKAXE) > 0, "No stone pickaxe made: " + c.getStoredItemsSummary());
        });
    }

    /** «Добудь камень» with all three pickaxes: the stone one does it. */
    @GameTest(template = "tall_tree", timeoutTicks = 1200)
    public static void stoneOrderDigsWithTheStonePickaxe(GameTestHelper h) {
        CompanionEntity c = wall(h, new ItemStack(Items.STONE_PICKAXE), new ItemStack(Items.IRON_PICKAXE));
        h.succeedWhen(() -> {
            mined(h, c);
            h.assertTrue(wear(c, Items.DIAMOND_PICKAXE) == 0 && wear(c, Items.IRON_PICKAXE) == 0 && wear(c, Items.STONE_PICKAXE) > 0,
                    "Wear: diamond " + wear(c, Items.DIAMOND_PICKAXE) + ", iron " + wear(c, Items.IRON_PICKAXE) + ", stone " + wear(c, Items.STONE_PICKAXE));
        });
    }

    /** Deep in his stairs, one block wide: the stone pickaxes are gone, stone, sticks and a bench are with him: a new one is made down there. */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void mineMakesAStonePickaxeDeepInHisStairs(GameTestHelper h) {
        CompanionMineArena.mountain(h);
        CompanionEntity c = CompanionMineArena.rig(h);
        var stairs = CompanionMineArena.carveMine(h, c, 0);
        BlockPos foot = stairs.get(stairs.size() - 1);
        deepBag(c);
        c.teleportTo(foot.getX() + .5, foot.getY(), foot.getZ() + .5);
        h.assertTrue(c.startWork("dig_for_diamonds", "", 1).success(), "Diamond mine not accepted: " + c.getLastTaskResult());
        h.succeedWhen(() -> {
            h.assertTrue(wear(c, Items.STONE_PICKAXE) > 0, "No stone pickaxe made: " + c.getStoredItemsSummary() + " | " + c.getLastTaskResult());
            h.assertTrue(CompanionMineArena.rel(h, c.blockPosition()).getY() < GROUND - DEPTH, "Made after a climb, at " + CompanionMineArena.rel(h, c.blockPosition()).toShortString());
        });
    }

    /** The way up his whole stairs is walked: no stop for a pickaxe there, though there is the stuff for one. */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void climbUpWholeStairsMakesNoPickaxe(GameTestHelper h) {
        CompanionMineArena.mountain(h);
        CompanionEntity c = CompanionMineArena.rig(h);
        var stairs = CompanionMineArena.carveMine(h, c, 0);
        BlockPos foot = stairs.get(stairs.size() - 1);
        deepBag(c);
        c.teleportTo(foot.getX() + .5, foot.getY(), foot.getZ() + .5);
        h.assertTrue(c.startWork("dig_for_diamonds", "surface", 1).success(), "Climb not accepted: " + c.getLastTaskResult());
        h.onEachTick(() -> h.assertTrue(wear(c, Items.STONE_PICKAXE) < 0, "A pickaxe made on whole stairs: " + c.getStoredItemsSummary()));
        h.succeedWhen(() -> {
            h.assertTrue(!c.isWorking() && !c.isGatheringTask(), "Still climbing: " + c.getLastTaskResult());
            h.assertTrue(CompanionMineArena.rel(h, c.blockPosition()).getY() >= GROUND, "Not up: " + CompanionMineArena.rel(h, c.blockPosition()).toShortString());
        });
    }

    /**
     * Live run 26.12: the goal crafted the diamond pickaxe underground, the bench stayed there, and the next step of the mine walked off
     * without it: with no wood no stone pickaxe could be made again, and 900 blocks went with the diamond one. The kit's bench is taken along.
     */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void mineTakesTheKitBenchAlongFromUnderground(GameTestHelper h) {
        CompanionMineArena.mountain(h);
        CompanionEntity c = CompanionMineArena.rig(h);
        var stairs = CompanionMineArena.carveMine(h, c, 0);
        // Above the diamonds: ore takes the diamond one anyway.
        BlockPos foot = stairs.get(stairs.size() - 1 - ABOVE_THE_ORE), bench = foot.east();
        deepBag(c);
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(Items.CRAFTING_TABLE)) c.setItem(slot, ItemStack.EMPTY);
        h.getLevel().setBlock(bench, Blocks.CRAFTING_TABLE.defaultBlockState(), 3);
        c.mineSite().kitBench(bench);
        c.teleportTo(foot.getX() + .5, foot.getY(), foot.getZ() + .5);
        h.assertTrue(c.startWork("dig_for_diamonds", "", 1).success(), "Diamond mine not accepted: " + c.getLastTaskResult());
        // The one-wide stand may have no cell for the bench: a block or two of the diamond one there, not the whole mine.
        h.onEachTick(() -> h.assertTrue(wear(c, Items.DIAMOND_PICKAXE) <= NO_ROOM_WEAR, "The diamond pickaxe dug on: " + wear(c, Items.DIAMOND_PICKAXE)));
        h.succeedWhen(() -> h.assertTrue(wear(c, Items.STONE_PICKAXE) > 0, "No stone pickaxe made: " + c.getStoredItemsSummary() + " | " + c.getLastTaskResult()));
    }

    /** The bench a long goal sets down to craft is its kit's, whichever goal it is: the mine of that goal takes it along. */
    @GameTest(template = "marathon_cave", timeoutTicks = 1200)
    public static void benchOfAStepOfTheDragonGoalIsTheKits(GameTestHelper h) {
        CompanionMineArena.mountain(h);
        CompanionEntity c = CompanionMineArena.rig(h);
        for (int slot = 0; slot < c.getContainerSize(); slot++) c.setItem(slot, ItemStack.EMPTY);
        c.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        c.setItem(0, new ItemStack(Items.OAK_LOG, 16));
        c.setItem(1, new ItemStack(Items.BREAD, 16));
        var owner = (net.minecraft.server.level.ServerPlayer) h.getLevel().getPlayerByUUID(c.getOwnerId());
        h.assertTrue(CompanionEvents.executeAction(owner, "pursue_goal", "defeat_ender_dragon", 1).success(), "No dragon goal");
        h.succeedWhen(() -> h.assertTrue(!c.mineSite().kitBenches().isEmpty(), "No bench of the kit recorded: " + c.getLastTaskResult()));
    }

    /** The dragon goal has obsidian ahead and the diamond pickaxe only the wear for it: rock goes to the iron one, even into what is kept for ore. */
    @GameTest(template = "marathon_cave", batch = "mine_core", timeoutTicks = 1200)
    public static void theWearForTheObsidianAheadIsNotSpentOnRock(GameTestHelper h) { obsidianAhead(h, true); }

    /** The same with no other pickaxe: he digs on with the diamond one. */
    @GameTest(template = "marathon_cave", batch = "mine_core", timeoutTicks = 1200)
    public static void withNothingElseTheDiamondOneDigsOnBeforeTheObsidian(GameTestHelper h) { obsidianAhead(h, false); }

    /** The wear left to the diamond pickaxe (the ten of a portal and a spare) and to the iron one (under the spare kept for ore). */
    private static final int KEPT_WEAR = 70, WORN_IRON = 30, DUG = 5;

    private static void obsidianAhead(GameTestHelper h, boolean iron) {
        CompanionMineArena.mountain(h, false);
        CompanionEntity c = CompanionMineArena.rig(h);
        for (int slot = 0; slot < c.getContainerSize(); slot++) c.setItem(slot, ItemStack.EMPTY);
        c.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        ItemStack diamond = new ItemStack(Items.DIAMOND_PICKAXE), spare = new ItemStack(Items.IRON_PICKAXE);
        diamond.setDamageValue(diamond.getMaxDamage() - KEPT_WEAR);
        spare.setDamageValue(spare.getMaxDamage() - WORN_IRON);
        c.setItem(0, diamond);
        c.setItem(1, new ItemStack(Items.TORCH, 64));
        c.setItem(2, new ItemStack(Items.BREAD, 16));
        if (iron) c.setItem(3, spare);
        var stairs = CompanionMineArena.carveMine(h, c, 0);
        BlockPos foot = stairs.get(stairs.size() - 1);
        c.teleportTo(foot.getX() + .5, foot.getY(), foot.getZ() + .5);
        var owner = (net.minecraft.server.level.ServerPlayer) h.getLevel().getPlayerByUUID(c.getOwnerId());
        int diamondBefore = diamond.getDamageValue(), ironBefore = spare.getDamageValue();
        boolean[] started = {false};
        h.onEachTick(() -> {
            if (iron) h.assertTrue(wear(c, Items.DIAMOND_PICKAXE) == diamondBefore, "The wear for the obsidian went on rock: " + wear(c, Items.DIAMOND_PICKAXE));
        });
        h.succeedWhen(() -> {
            if (!started[0]) {
                h.assertTrue(c.onGround(), "He has not landed yet");
                h.assertTrue(CompanionEvents.executeAction(owner, "pursue_goal", "defeat_ender_dragon", 1).success(), "No dragon goal");
                h.assertTrue(c.startWork("dig_for_diamonds", "", 1).success(), "Diamond mine not accepted: " + c.getLastTaskResult());
                started[0] = true;
            }
            int now = wear(c, iron ? Items.IRON_PICKAXE : Items.DIAMOND_PICKAXE), before = iron ? ironBefore : diamondBefore;
            h.assertTrue(now >= before + DUG, "Not dug yet: " + now + " | " + c.getLastTaskResult());
        });
    }

    /** The way out he cuts is rock too: the stone pickaxe cuts it, not the diamond one. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void stepsOutOfTheRavineAreCutWithTheStonePickaxe(GameTestHelper h) {
        CompanionEntity c = ravine(h, new ItemStack(Items.DIAMOND_PICKAXE), new ItemStack(Items.STONE_PICKAXE));
        h.succeedWhen(() -> {
            h.assertTrue(c.getY() >= h.absolutePos(new BlockPos(0, 9, 0)).getY() - .01, "Still down at " + h.relativePos(c.blockPosition()));
            h.assertTrue(wear(c, Items.DIAMOND_PICKAXE) == 0 && wear(c, Items.STONE_PICKAXE) != 0,
                    "Wear: diamond " + wear(c, Items.DIAMOND_PICKAXE) + ", stone " + wear(c, Items.STONE_PICKAXE));
        });
    }

    /** No stone pickaxe on the way out, but stone, sticks and a bench: one is made before the diamond one goes on the rock. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void stonePickaxeIsMadeForTheWayOutOfTheRavine(GameTestHelper h) {
        CompanionEntity c = ravine(h, new ItemStack(Items.DIAMOND_PICKAXE), new ItemStack(Items.COBBLESTONE, 8), new ItemStack(Items.STICK, 4),
                new ItemStack(Items.CRAFTING_TABLE));
        h.succeedWhen(() -> {
            h.assertTrue(c.getY() >= h.absolutePos(new BlockPos(0, 9, 0)).getY() - .01, "Still down at " + h.relativePos(c.blockPosition()));
            h.assertTrue(wear(c, Items.DIAMOND_PICKAXE) == 0 && wear(c, Items.STONE_PICKAXE) > 0,
                    "Wear: diamond " + wear(c, Items.DIAMOND_PICKAXE) + " / " + c.getStoredItemsSummary());
        });
    }

    /** One choice of the tool a block: the stone pickaxe stays in his hand while he cuts, it is not put back and taken every tick. */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void stepsAreCutWithoutSwappingThePickaxeEveryTick(GameTestHelper h) {
        CompanionEntity c = ravine(h, new ItemStack(Items.DIAMOND_PICKAXE), new ItemStack(Items.STONE_PICKAXE));
        ItemStack[] held = {ItemStack.EMPTY};
        int[] taken = {0};
        h.onEachTick(() -> {
            ItemStack now = c.getMainHandItem();
            if (now.is(Items.STONE_PICKAXE) && now != held[0]) taken[0]++;
            held[0] = now;
        });
        h.succeedWhen(() -> {
            h.assertTrue(c.getY() >= h.absolutePos(new BlockPos(0, 9, 0)).getY() - .01, "Still down at " + h.relativePos(c.blockPosition()));
            h.assertTrue(taken[0] > 0 && taken[0] < 60, "The stone pickaxe was taken in hand " + taken[0] + " times");
        });
    }

    /** A full bag: the bench set down for a stone pickaxe would stay down here, so none is made and the diamond one cuts the way. */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void noBenchIsLeftDownWithAFullBag(GameTestHelper h) {
        CompanionEntity c = ravine(h, new ItemStack(Items.DIAMOND_PICKAXE), new ItemStack(Items.COBBLESTONE, 8), new ItemStack(Items.STICK, 4),
                new ItemStack(Items.CRAFTING_TABLE));
        for (int slot = 4; slot < c.getContainerSize(); slot++) c.setItem(slot, new ItemStack(Items.COAL, 64));
        h.succeedWhen(() -> {
            h.assertTrue(c.getY() >= h.absolutePos(new BlockPos(0, 9, 0)).getY() - .01, "Still down at " + h.relativePos(c.blockPosition()));
            int benches = 0;
            for (int x = 0; x < 32; x++) for (int y = 1; y <= 10; y++) for (int z = 0; z < 32; z++)
                if (h.getBlockState(new BlockPos(x, y, z)).is(Blocks.CRAFTING_TABLE)) benches++;
            h.assertTrue(benches == 0 && wear(c, Items.STONE_PICKAXE) == -1, "Benches left " + benches + " / " + c.getStoredItemsSummary());
        });
    }

    /**
     * A rescue in the middle of a stone order: nothing of the order's stone goes into a pickaxe. The rescue is started by hand, the
     * way the entity's goal would, with a way up to cut through rock the order does not count.
     */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void stoneOrderStoneIsNotSpentOnTheWayOut(GameTestHelper h) {
        CompanionEntity c = ravine(h, new ItemStack(Items.DIAMOND_PICKAXE), new ItemStack(Items.COBBLESTONE, 8), new ItemStack(Items.STICK, 4),
                new ItemStack(Items.CRAFTING_TABLE));
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) for (int y = 1; y <= 8; y++)
            if (h.getBlockState(new BlockPos(x, y, z)).is(Blocks.STONE)) h.setBlock(new BlockPos(x, y, z), Blocks.END_STONE);
        for (int z = 9; z <= 28; z++) for (int x = 15; x <= 17; x += 2) h.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
        c.setFollowing(false);
        h.assertTrue(c.startWork("gather_stone", "", 20).success(), "Stone order refused: " + c.getLastTaskResult());
        Object recovery = field(CompanionEntity.class, c, "recovery");
        h.runAfterDelay(2, () -> {
            call(recovery, "begin");
            set(recovery, "destination", h.absolutePos(new BlockPos(10, 9, 16)));
        });
        boolean[] cut = {false};
        h.onEachTick(() -> {
            if (h.getTick() <= 2 || cut[0]) return;
            h.assertTrue(c.isWorking(), "The order ended before the way out was cut: " + c.getLastTaskResult());
            call(recovery, "tick");
            h.assertTrue(wear(c, Items.STONE_PICKAXE) == -1, "A stone pickaxe was made of the order's stone");
            for (BlockPos pos : BlockPos.betweenClosed(12, 1, 8, 20, 8, 28))
                if (pos.getX() != 15 && pos.getX() != 16 && pos.getX() != 17 && h.getBlockState(pos).isAir()) cut[0] = true;
        });
        h.succeedWhen(() -> h.assertTrue(cut[0], "No rock cut yet"));
    }

    private static Object field(Class<?> type, Object of, String name) {
        try {
            var field = type.getDeclaredField(name);
            field.setAccessible(true);
            return field.get(of);
        } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }

    private static void set(Object of, String name, Object value) {
        try {
            var field = of.getClass().getDeclaredField(name);
            field.setAccessible(true);
            field.set(of, value);
        } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }

    private static void call(Object of, String name) {
        try {
            var method = of.getClass().getDeclaredMethod(name);
            method.setAccessible(true);
            method.invoke(of);
        } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }

    /** At the bottom of a stone ravine eight deep, following a player who stands on its edge. */
    private static CompanionEntity ravine(GameTestHelper h, ItemStack... bag) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) {
            h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
            boolean trench = x >= 15 && x <= 17 && z >= 8 && z <= 28;
            for (int y = 1; y <= 8; y++) if (!trench) h.setBlock(new BlockPos(x, y, z), Blocks.STONE);
        }
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), 16, 1, 16);
        var p = h.makeMockServerPlayerInLevel();
        var edge = h.absolutePos(new BlockPos(10, 9, 16));
        p.teleportTo(edge.getX() + .5, edge.getY(), edge.getZ() + .5);
        c.setOwnerId(p.getUUID());
        p.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(p);
        c.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        for (int slot = 0; slot < bag.length; slot++) c.setItem(slot, bag[slot]);
        c.setFollowing(true);
        return c;
    }

    private static void deepBag(CompanionEntity c) {
        for (int slot = 0; slot < c.getContainerSize(); slot++) c.setItem(slot, ItemStack.EMPTY);
        c.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        ItemStack[] bag = {new ItemStack(Items.DIAMOND_PICKAXE), new ItemStack(Items.COBBLESTONE, 16), new ItemStack(Items.STICK, 8),
                new ItemStack(Items.CRAFTING_TABLE), new ItemStack(Items.TORCH, 16), new ItemStack(Items.BREAD, 8)};
        for (int slot = 0; slot < bag.length; slot++) c.setItem(slot, bag[slot]);
    }

    private static CompanionEntity wall(GameTestHelper h, ItemStack... bag) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        for (int x = 20; x <= 22; x++) for (int z = 14; z <= 18; z++) for (int y = 1; y <= 3; y++) h.setBlock(new BlockPos(x, y, z), Blocks.STONE);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), 16, 1, 16);
        var p = h.makeMockServerPlayerInLevel();
        p.teleportTo(c.getX() - 3, c.getY(), c.getZ() - 3);
        c.setOwnerId(p.getUUID());
        p.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(p);
        c.setFollowing(false);
        c.setLifestyle(false, true);
        c.setSearchRadius(16);
        h.setBlock(new BlockPos(14, 1, 16), Blocks.CRAFTING_TABLE);
        c.rememberPlaced(h.absolutePos(new BlockPos(14, 1, 16)));
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.DIAMOND_PICKAXE));
        for (int slot = 0; slot < bag.length; slot++) c.setItem(slot, bag[slot]);
        h.assertTrue(c.startWork("gather_stone", "", 4).success(), "Stone order refused: " + c.getLastTaskResult());
        return c;
    }

    private static void mined(GameTestHelper h, CompanionEntity c) {
        h.assertTrue(!c.isWorking() && !c.isGatheringTask() && c.didLastTaskSucceed(), "Still working: " + c.getLastTaskResult());
    }

    /** Damage of the pickaxe in hand or bag; -1: he has none. */
    private static int wear(CompanionEntity c, Item item) {
        if (c.getMainHandItem().is(item)) return c.getMainHandItem().getDamageValue();
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(item)) return c.getItem(slot).getDamageValue();
        return -1;
    }
}
