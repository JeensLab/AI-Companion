package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Digging on the bed of a pool, like a player with Shift held: stone, ore, sand and clay under water (ticket 76). */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionDiveDigTests {
    private CompanionDiveDigTests() { }

    /** What the watch saw: the lowest health and air, the blows' places, whether he filled his lungs again. */
    private static final class Watch {
        float health = 100;
        int air = 300, broken, fromTheBed;
        boolean refilled, under;
        long firstUnder, firstBroken;

        Watch(GameTestHelper h, CompanionEntity c, BlockPos... targets) {
            boolean[] gone = new boolean[targets.length];
            h.onEachTick(() -> {
                health = Math.min(health, c.getHealth());
                air = Math.min(air, c.getAirSupply());
                if (air < 200 && c.getAirSupply() >= c.getMaxAirSupply()) refilled = true;
                boolean bed = c.isEyeInFluid(FluidTags.WATER) && c.onGround();
                under |= c.isEyeInFluid(FluidTags.WATER);
                if (bed && firstUnder == 0) firstUnder = h.getTick();
                for (int i = 0; i < targets.length; i++) {
                    if (gone[i] || !h.getBlockState(targets[i]).is(Blocks.WATER)) continue;
                    gone[i] = true;
                    broken++;
                    if (firstBroken == 0) firstBroken = h.getTick();
                    if (bed) fromTheBed++;
                }
            });
        }
    }

    /**
     * «Добудь 4 камня» on the bed under three blocks of water with a wooden pickaxe: over a hundred ticks of swings a stone, so one
     * breath is not enough for all four. Each breaks while he stands on the bed (five times slower than on land, not twenty-five), he
     * goes up to breathe and comes back, and nothing is lost to the water.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 3000)
    public static void fourStonesUnderThreeBlocksOfWater(GameTestHelper h) {
        CompanionEntity c = pool(h, 4);
        // One patch: the search keeps one face a 3x3x3 cell and finds the rest as neighbours of the mined, so stones set apart may never be.
        BlockPos[] stones = {new BlockPos(15, 1, 15), new BlockPos(16, 1, 15), new BlockPos(15, 1, 16), new BlockPos(16, 1, 16)};
        for (BlockPos stone : stones) h.setBlock(stone, Blocks.STONE);
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.WOODEN_PICKAXE));
        var watch = new Watch(h, c, stones);
        h.runAfterDelay(10, () -> h.assertTrue(c.startWork("gather_stone", "", 4).success(), "Stone order not accepted"));
        h.succeedWhen(() -> {
            done(h, c);
            h.assertTrue(c.didLastTaskSucceed() && count(c, Items.COBBLESTONE) >= 4, report(c));
            h.assertTrue(watch.broken >= 4 && watch.fromTheBed == watch.broken, "Not from the bed: " + watch.fromTheBed + " of " + watch.broken);
            h.assertTrue(watch.firstBroken - watch.firstUnder >= 100, "Dry-land speed under water: " + (watch.firstBroken - watch.firstUnder) + " ticks");
            h.assertTrue(watch.health >= c.getMaxHealth() && watch.air > 0, "Drowned: health " + watch.health + ", air " + watch.air);
            h.assertTrue(watch.refilled, "One breath for four stones? lowest air " + watch.air);
        });
    }

    /** Iron on the bed, seen from the bank: dug from the bed, the raw iron in his bag, no plug spent on the pool's own water. */
    @GameTest(template = "tall_tree", timeoutTicks = 1500)
    public static void oreOnTheBedIsMined(GameTestHelper h) {
        CompanionEntity c = pool(h, 4);
        BlockPos ore = new BlockPos(16, 1, 16);
        h.setBlock(ore, Blocks.IRON_ORE);
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        c.setItem(0, new ItemStack(Items.COBBLESTONE, 8));
        var watch = new Watch(h, c, ore);
        h.runAfterDelay(10, () -> h.assertTrue(c.startWork("mine_ore", "minecraft:iron_ore", 1).success(), "Ore order not accepted"));
        h.succeedWhen(() -> {
            done(h, c);
            h.assertTrue(c.didLastTaskSucceed() && count(c, Items.RAW_IRON) == 1, report(c));
            h.assertTrue(watch.fromTheBed == 1, "Not from the bed: " + watch.fromTheBed);
            h.assertTrue(count(c, Items.COBBLESTONE) == 8, "A plug went into the pool: " + count(c, Items.COBBLESTONE));
            h.assertTrue(watch.health >= c.getMaxHealth(), "Hurt: " + watch.health);
        });
    }

    /** Sand on the bed under three blocks of water, the only sand about: dug up and in his bag. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void sandOnTheBedIsDug(GameTestHelper h) {
        CompanionEntity c = pool(h, 4);
        for (BlockPos sand : new BlockPos[]{new BlockPos(16, 1, 16), new BlockPos(17, 1, 16)}) h.setBlock(sand, Blocks.SAND);
        var watch = new Watch(h, c);
        h.runAfterDelay(10, () -> h.assertTrue(c.startWork("gather_loose", "minecraft:sand", 2).success(), "Sand order not accepted"));
        h.succeedWhen(() -> {
            done(h, c);
            h.assertTrue(count(c, Items.SAND) >= 2, report(c));
            h.assertTrue(watch.health >= c.getMaxHealth() && watch.under, "Hurt or never under: " + watch.health);
        });
    }

    /** A clay block on the bed gives its four balls: dived for, as what grows there is. */
    @GameTest(template = "tall_tree", timeoutTicks = 1500)
    public static void clayOnTheBedIsDug(GameTestHelper h) {
        CompanionEntity c = pool(h, 4);
        BlockPos clay = new BlockPos(16, 1, 16);
        h.setBlock(clay, Blocks.CLAY);
        var watch = new Watch(h, c, clay);
        h.runAfterDelay(10, () -> h.assertTrue(c.startWork("gather_block", "minecraft:clay_ball", 4).success(), "Clay order not accepted"));
        h.succeedWhen(() -> {
            done(h, c);
            h.assertTrue(count(c, Items.CLAY_BALL) == 4, report(c));
            h.assertTrue(watch.fromTheBed == 1 && watch.health >= c.getMaxHealth(), "Not from the bed or hurt: " + watch.fromTheBed + " " + watch.health);
        });
    }

    /** Thirteen blocks of water over the stone: no breath takes him down and back with a block dug. Said in words; he stays dry and whole. */
    @GameTest(template = "tall_tree", timeoutTicks = 1500)
    public static void stoneTooDeepIsRefusedInWords(GameTestHelper h) {
        CompanionEntity c = pool(h, 14);
        BlockPos stone = new BlockPos(16, 1, 16);
        h.setBlock(stone, Blocks.STONE);
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        refused(h, c, stone, "слишком глубоко");
    }

    /** Stone in a flooded hole under a roof of rock: no way up from there, so he does not go and says why. */
    @GameTest(template = "tall_tree", timeoutTicks = 1500)
    public static void stoneUnderAFloodedRoofIsRefusedInWords(GameTestHelper h) {
        CompanionEntity c = pool(h, 4);
        box(h, 12, 4, 12, 20, 4, 20, Blocks.STONE_BRICKS);
        BlockPos stone = new BlockPos(16, 1, 16);
        h.setBlock(stone, Blocks.STONE);
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        refused(h, c, stone, "свод");
    }

    private static void refused(GameTestHelper h, CompanionEntity c, BlockPos stone, String why) {
        var watch = new Watch(h, c);
        h.runAfterDelay(10, () -> h.assertTrue(c.startWork("gather_stone", "", 1).success(), "Stone order not accepted"));
        h.succeedWhen(() -> {
            h.assertTrue(h.getTick() > 12 && !c.isGatheringTask() && !c.isWorking(), "Still working: " + c.getLastTaskResult());
            h.assertTrue(!c.didLastTaskSucceed() && c.getLastTaskResult().contains(why), c.getLastTaskResult());
            h.assertTrue(h.getBlockState(stone).is(Blocks.STONE) && watch.health >= c.getMaxHealth(), "Dug or hurt: " + watch.health);
        });
    }

    /**
     * «Стоп» while he is on the bed: the work ends and the water lifts him, he does not stay down. The same order again («продолжай»)
     * takes him back down and the stone is dug.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void stopOnTheBedLiftsHimAndTheOrderGoesOnAfter(GameTestHelper h) {
        CompanionEntity c = pool(h, 4);
        BlockPos stone = new BlockPos(16, 1, 16);
        h.setBlock(stone, Blocks.STONE);
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.WOODEN_PICKAXE));
        var watch = new Watch(h, c, stone);
        long[] stopped = {0};
        boolean[] again = {false};
        h.runAfterDelay(10, () -> h.assertTrue(c.startWork("gather_stone", "", 1).success(), "Stone order not accepted"));
        h.onEachTick(() -> {
            if (stopped[0] == 0 && watch.firstUnder > 0 && h.getTick() > watch.firstUnder + 20) {
                ServerPlayer owner = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
                h.assertTrue(CompanionEvents.executeAction(owner, "stop", "", 1).success(), "Stop not accepted");
                stopped[0] = h.getTick();
            } else if (stopped[0] > 0 && !again[0] && h.getTick() > stopped[0] + 100) {
                h.assertTrue(!c.isEyeInFluid(FluidTags.WATER) && h.getBlockState(stone).is(Blocks.STONE), "Still down after the stop");
                again[0] = true;
                h.assertTrue(c.startWork("gather_stone", "", 1).success(), "Second order not accepted");
            }
        });
        h.succeedWhen(() -> {
            h.assertTrue(again[0], "Not stopped yet");
            done(h, c);
            h.assertTrue(c.didLastTaskSucceed() && count(c, Items.COBBLESTONE) >= 1 && watch.health >= c.getMaxHealth(), report(c));
        });
    }

    /** A pool nine by nine, {@code depth} blocks of water over a bedrock bed, in ground of stone bricks; Oleg and the player on the bank. */
    private static CompanionEntity pool(GameTestHelper h, int depth) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) {
            boolean water = x >= 12 && x <= 20 && z >= 12 && z <= 20;
            h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
            for (int y = 1; y <= depth; y++) h.setBlock(new BlockPos(x, y, z), water ? Blocks.WATER : Blocks.STONE_BRICKS);
            for (int y = depth + 1; y <= depth + 4; y++) h.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        }
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), 11, depth + 1, 16);
        ServerPlayer owner = h.makeMockServerPlayerInLevel();
        BlockPos at = h.absolutePos(new BlockPos(6, depth + 1, 16));
        owner.teleportTo(at.getX() + .5, at.getY(), at.getZ() + .5);
        owner.setInvulnerable(true);
        c.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        c.setSearchRadius(16);
        c.setLifestyle(false, false);
        return c;
    }

    private static void box(GameTestHelper h, int x1, int y1, int z1, int x2, int y2, int z2, Block block) {
        for (int x = x1; x <= x2; x++) for (int y = y1; y <= y2; y++) for (int z = z1; z <= z2; z++) h.setBlock(new BlockPos(x, y, z), block);
    }

    private static void done(GameTestHelper h, CompanionEntity c) {
        h.assertTrue(h.getTick() > 12 && !c.isGatheringTask() && !c.isWorking(), "Still working: " + c.getLastTaskResult());
    }

    private static String report(CompanionEntity c) { return c.getLastTaskResult() + " | bag: " + c.getStoredItemsSummary() + " | air " + c.getAirSupply(); }

    private static int count(CompanionEntity c, Item item) {
        int count = 0;
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(item)) count += c.getItem(slot).getCount();
        for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND}) if (c.getItemBySlot(slot).is(item)) count += c.getItemBySlot(slot).getCount();
        return count;
    }
}
