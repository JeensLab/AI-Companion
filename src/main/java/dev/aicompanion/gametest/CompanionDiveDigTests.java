package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.CompanionDiagnostics;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.nio.file.Files;
import java.util.List;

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
                // By the water, as a player who asks again stands: he dives only for stone close by.
                BlockPos by = h.absolutePos(new BlockPos(13, 5, 16));
                c.teleportTo(by.getX() + .5, by.getY(), by.getZ() + .5);
                h.assertTrue(c.startWork("gather_stone", "", 1).success(), "Second order not accepted");
            }
        });
        h.succeedWhen(() -> {
            h.assertTrue(again[0], "Not stopped yet");
            done(h, c);
            h.assertTrue(c.didLastTaskSucceed() && count(c, Items.COBBLESTONE) >= 1 && watch.health >= c.getMaxHealth(), report(c));
        });
    }

    /** A bed all of stone: what breaks leaves a one-block hole with its drop at the bottom, and he dives for it. */
    @GameTest(template = "tall_tree", timeoutTicks = 3000)
    public static void stonesOfTheBedItselfComeToHisBag(GameTestHelper h) { bed(h, Blocks.STONE, "gather_stone", "", 4, Items.COBBLESTONE); }

    @GameTest(template = "tall_tree", timeoutTicks = 3000)
    public static void sandOfTheBedItselfComesToHisBag(GameTestHelper h) { bed(h, Blocks.SAND, "gather_loose", "minecraft:sand", 4, Items.SAND); }

    @GameTest(template = "tall_tree", timeoutTicks = 3000)
    public static void gravelOfTheBedItselfComesToHisBag(GameTestHelper h) { bed(h, Blocks.GRAVEL, "gather_loose", "minecraft:gravel", 4, Items.GRAVEL); }

    @GameTest(template = "tall_tree", timeoutTicks = 3000)
    public static void clayOfTheBedItselfComesToHisBag(GameTestHelper h) { bed(h, Blocks.CLAY, "gather_block", "minecraft:clay_ball", 8, Items.CLAY_BALL); }

    /** Ore level with the bed: its raw iron lies in the hole it left. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void oreLevelWithTheBedComesToHisBag(GameTestHelper h) {
        CompanionEntity c = pool(h, 5);
        box(h, 12, 1, 12, 20, 1, 20, Blocks.TUFF);
        h.setBlock(new BlockPos(16, 1, 16), Blocks.IRON_ORE);
        collects(h, c, "mine_ore", "minecraft:iron_ore", 1, Items.RAW_IRON);
    }

    private static void bed(GameTestHelper h, Block bed, String action, String item, int wanted, Item got) {
        CompanionEntity c = pool(h, 5);
        box(h, 12, 1, 12, 20, 1, 20, bed);
        collects(h, c, action, item, wanted, got);
    }

    private static void collects(GameTestHelper h, CompanionEntity c, String action, String item, int wanted, Item got) {
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        var watch = new Watch(h, c);
        h.runAfterDelay(10, () -> h.assertTrue(c.startWork(action, item, wanted).success(), "Order not accepted"));
        h.succeedWhen(() -> {
            h.assertTrue(count(c, got) >= wanted, report(c));
            done(h, c);
            h.assertTrue(watch.under && watch.health >= c.getMaxHealth() && watch.air > 0, "Hurt: health " + watch.health + ", air " + watch.air);
        });
    }

    /** Seven blocks of water, a wooden pickaxe: the way down is breath too, and it is counted before he goes, not on the way. */
    @GameTest(template = "tall_tree", timeoutTicks = 4000)
    public static void fourStonesSevenBlocksDown(GameTestHelper h) { deep(h, 7, Items.WOODEN_PICKAXE); }

    @GameTest(template = "tall_tree", timeoutTicks = 4000)
    public static void fourStonesTenBlocksDown(GameTestHelper h) { deep(h, 10, Items.STONE_PICKAXE); }

    private static void deep(GameTestHelper h, int depth, Item tool) {
        CompanionEntity c = pool(h, depth);
        box(h, 15, 1, 15, 16, 1, 16, Blocks.STONE);
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(tool));
        var watch = new Watch(h, c);
        h.runAfterDelay(10, () -> h.assertTrue(c.startWork("gather_stone", "", 4).success(), "Stone order not accepted"));
        h.succeedWhen(() -> {
            h.assertTrue(count(c, Items.COBBLESTONE) >= 4, report(c));
            done(h, c);
            h.assertTrue(watch.health >= c.getMaxHealth() && watch.air > 0, "Drowned: health " + watch.health + ", air " + watch.air);
        });
    }

    /** A step on the bed: the place nearest in a straight line is not the place the way ends at. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void aStoneOnAStepOfTheBedIsReached(GameTestHelper h) {
        CompanionEntity c = pool(h, 9);
        box(h, 16, 1, 12, 20, 2, 20, Blocks.BEDROCK);
        h.setBlock(new BlockPos(16, 2, 16), Blocks.STONE);
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.WOODEN_PICKAXE));
        var watch = new Watch(h, c);
        h.runAfterDelay(10, () -> h.assertTrue(c.startWork("gather_stone", "", 1).success(), "Stone order not accepted"));
        h.succeedWhen(() -> {
            h.assertTrue(count(c, Items.COBBLESTONE) >= 1, report(c));
            done(h, c);
            h.assertTrue(watch.health >= c.getMaxHealth(), "Hurt: " + watch.health);
        });
    }

    /** Fish hanging over the stones stand on nothing: the stones are not written off for them. */
    @GameTest(template = "tall_tree", timeoutTicks = 3000)
    public static void fishOverTheStonesDoNotSpoilThem(GameTestHelper h) {
        CompanionEntity c = pool(h, 4);
        box(h, 15, 1, 15, 16, 1, 16, Blocks.STONE);
        for (int x = 15; x <= 16; x++) for (int z = 15; z <= 16; z++) {
            var cod = h.spawn(net.minecraft.world.entity.EntityType.COD, new BlockPos(x, 2, z));
            cod.setNoAi(true);
            cod.setPersistenceRequired();
        }
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        var watch = new Watch(h, c);
        h.runAfterDelay(10, () -> h.assertTrue(c.startWork("gather_stone", "", 4).success(), "Stone order not accepted"));
        h.succeedWhen(() -> {
            h.assertTrue(count(c, Items.COBBLESTONE) >= 4, report(c));
            done(h, c);
            h.assertTrue(watch.health >= c.getMaxHealth(), "Hurt: " + watch.health);
        });
    }

    /** The bed is the ceiling of a dry room: stone in it is left, and the room stays dry. */
    @GameTest(template = "tall_tree", timeoutTicks = 1500)
    public static void stoneOverARoomUnderThePondIsLeft(GameTestHelper h) { room(h, 3, Blocks.STONE, "gather_stone", "", Items.STONE_PICKAXE); }

    @GameTest(template = "tall_tree", timeoutTicks = 1500)
    public static void oreOverARoomUnderThePondIsLeft(GameTestHelper h) { room(h, 3, Blocks.IRON_ORE, "mine_ore", "minecraft:iron_ore", Items.STONE_PICKAXE); }

    @GameTest(template = "tall_tree", timeoutTicks = 1500)
    public static void clayOverARoomUnderOneBlockOfWaterIsLeft(GameTestHelper h) { room(h, 1, Blocks.CLAY, "gather_block", "minecraft:clay_ball", Items.STONE_PICKAXE); }

    private static void room(GameTestHelper h, int water, Block block, String action, String item, Item tool) {
        CompanionEntity c = pool(h, 4 + water);
        box(h, 12, 1, 12, 20, 4, 20, Blocks.BEDROCK);
        box(h, 14, 1, 14, 18, 3, 18, Blocks.AIR);
        BlockPos target = new BlockPos(16, 4, 16);
        h.setBlock(target, block);
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(tool));
        h.runAfterDelay(10, () -> c.startWork(action, item, 1));
        h.runAfterDelay(20, () -> h.succeedWhen(() -> {
            done(h, c);
            h.assertTrue(h.getBlockState(target).is(block), "Broken: " + c.getLastTaskResult());
            for (int x = 14; x <= 18; x++) for (int z = 14; z <= 18; z++)
                h.assertTrue(h.getBlockState(new BlockPos(x, 1, z)).getFluidState().isEmpty(), "The room is flooded");
        }));
    }

    /**
     * The drop is carried off where he cannot get at it (a sealed pocket under the bed): after half a minute of diving for it the
     * next stone of that bed is not broken, and the reason is said.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 3000)
    public static void aDropOutOfReachEndsTheDigUnderWater(GameTestHelper h) {
        CompanionEntity c = pool(h, 7);
        box(h, 12, 1, 12, 20, 3, 20, Blocks.BEDROCK);
        BlockPos first = new BlockPos(16, 4, 16), second = new BlockPos(16, 4, 15), pocket = new BlockPos(18, 2, 16);
        h.setBlock(first, Blocks.STONE);
        h.setBlock(second, Blocks.STONE);
        h.setBlock(pocket, Blocks.WATER);
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        var watch = new Watch(h, c);
        Vec3 away = Vec3.atBottomCenterOf(h.absolutePos(pocket));
        h.onEachTick(() -> {
            for (ItemEntity item : h.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(h.absolutePos(first)).inflate(4)))
                if (item.getItem().is(Items.COBBLESTONE) && item.getY() > away.y + 1) item.teleportTo(away.x, away.y + .2, away.z);
        });
        h.runAfterDelay(10, () -> h.assertTrue(c.startWork("gather_stone", "", 2).success(), "Stone order not accepted"));
        h.runAfterDelay(30, () -> h.succeedWhen(() -> {
            done(h, c);
            int left = (h.getBlockState(first).is(Blocks.STONE) ? 1 : 0) + (h.getBlockState(second).is(Blocks.STONE) ? 1 : 0);
            h.assertTrue(left == 1 && count(c, Items.COBBLESTONE) == 0, "Stones left " + left + ": " + report(c));
            h.assertTrue(!c.didLastTaskSucceed() && c.getLastTaskResult().contains("Выпавшее со дна не достал"), c.getLastTaskResult());
            h.assertTrue(watch.health >= c.getMaxHealth(), "Hurt: " + watch.health);
        }));
    }

    /** Stone under three blocks of soil at his feet and a pond with a stone bed eighteen blocks off: stairs, as before, no dive. */
    @GameTest(template = "tall_tree", timeoutTicks = 3000)
    public static void aFarPondDoesNotBeatTheStairs(GameTestHelper h) {
        CompanionEntity c = pool(h, 9);
        box(h, 0, 1, 0, 31, 6, 31, Blocks.STONE);
        box(h, 0, 7, 0, 31, 9, 31, Blocks.DIRT);
        box(h, 24, 6, 12, 30, 9, 20, Blocks.WATER);
        c.setSearchRadius(32);
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.WOODEN_PICKAXE));
        var watch = new Watch(h, c);
        h.runAfterDelay(10, () -> h.assertTrue(c.startWork("gather_stone", "", 4).success(), "Stone order not accepted"));
        h.succeedWhen(() -> {
            h.assertTrue(count(c, Items.COBBLESTONE) >= 4, report(c));
            h.assertTrue(!watch.under, "Dived");
        });
    }

    /** Carried off to the bank in the middle of a dive (a fight, a current): he makes his way over again. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void carriedOffMidDiveHeGoesBack(GameTestHelper h) {
        CompanionEntity c = pool(h, 5);
        BlockPos stone = new BlockPos(16, 1, 16);
        h.setBlock(stone, Blocks.STONE);
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.WOODEN_PICKAXE));
        var watch = new Watch(h, c, stone);
        boolean[] carried = {false};
        h.onEachTick(() -> {
            if (carried[0] || watch.firstUnder == 0) return;
            carried[0] = true;
            BlockPos bank = h.absolutePos(new BlockPos(11, 6, 13));
            c.teleportTo(bank.getX() + .5, bank.getY(), bank.getZ() + .5);
        });
        h.runAfterDelay(10, () -> h.assertTrue(c.startWork("gather_stone", "", 1).success(), "Stone order not accepted"));
        h.succeedWhen(() -> {
            h.assertTrue(carried[0] && count(c, Items.COBBLESTONE) >= 1, report(c));
            done(h, c);
            h.assertTrue(watch.health >= c.getMaxHealth(), "Hurt: " + watch.health);
        });
    }

    /** A drowned in the pool: the fight breaks the dive off, the stones still come up and the water takes nothing from him. */
    @GameTest(template = "tall_tree", timeoutTicks = 3000)
    public static void aDrownedInThePoolDoesNotEndTheDig(GameTestHelper h) {
        CompanionEntity c = pool(h, 5);
        box(h, 15, 1, 15, 16, 1, 16, Blocks.STONE);
        h.spawn(net.minecraft.world.entity.EntityType.DROWNED, new BlockPos(14, 2, 15)).setPersistenceRequired();
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        c.setItem(0, new ItemStack(Items.STONE_SWORD));
        var watch = new Watch(h, c);
        h.runAfterDelay(10, () -> h.assertTrue(c.startWork("gather_stone", "", 4).success(), "Stone order not accepted"));
        h.succeedWhen(() -> {
            h.assertTrue(count(c, Items.COBBLESTONE) >= 4, report(c));
            done(h, c);
            h.assertTrue(c.isAlive() && watch.air > 0, "Drowned: air " + watch.air);
        });
    }

    /** Dry ground: the pool filled in. A spring behind ore with air under it is plugged and the ore taken, as on main. */
    @GameTest(template = "tall_tree", timeoutTicks = 1500)
    public static void aSpringBehindOreOverAirIsPlugged(GameTestHelper h) {
        CompanionEntity c = pool(h, 4);
        box(h, 12, 1, 12, 20, 4, 20, Blocks.STONE_BRICKS);
        for (BlockPos wall : new BlockPos[]{new BlockPos(14, 5, 16), new BlockPos(14, 7, 16), new BlockPos(15, 6, 16), new BlockPos(14, 6, 15), new BlockPos(14, 6, 17)})
            h.setBlock(wall, Blocks.STONE_BRICKS);
        h.setBlock(new BlockPos(14, 6, 16), Blocks.WATER);
        h.setBlock(new BlockPos(13, 6, 16), Blocks.IRON_ORE);
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        c.setItem(0, new ItemStack(Items.COBBLESTONE, 8));
        h.runAfterDelay(10, () -> h.assertTrue(c.startWork("mine_ore", "minecraft:iron_ore", 1).success(), "Ore order not accepted"));
        h.succeedWhen(() -> {
            done(h, c);
            h.assertTrue(c.didLastTaskSucceed() && count(c, Items.RAW_IRON) == 1, report(c));
            h.assertTrue(count(c, Items.COBBLESTONE) == 7, "No plug: " + count(c, Items.COBBLESTONE));
        });
    }

    /** Ore with an open face by a waterfall: falling water runs down past it and not into its cell, so it is taken. */
    @GameTest(template = "tall_tree", timeoutTicks = 1500)
    public static void oreBesideAWaterfallIsMined(GameTestHelper h) {
        CompanionEntity c = pool(h, 4);
        box(h, 12, 1, 12, 20, 4, 20, Blocks.STONE_BRICKS);
        box(h, 14, 1, 16, 14, 4, 16, Blocks.AIR);
        for (int y = 5; y <= 8; y++) for (BlockPos wall : new BlockPos[]{new BlockPos(15, y, 16), new BlockPos(14, y, 15), new BlockPos(14, y, 17)})
            h.setBlock(wall, Blocks.STONE_BRICKS);
        h.setBlock(new BlockPos(13, 8, 16), Blocks.STONE_BRICKS);
        h.setBlock(new BlockPos(13, 5, 16), Blocks.STONE_BRICKS);
        BlockPos ore = new BlockPos(13, 6, 16);
        h.setBlock(ore, Blocks.IRON_ORE);
        h.setBlock(new BlockPos(14, 8, 16), Blocks.WATER);
        fallen(h, c, ore);
    }

    private static void fallen(GameTestHelper h, CompanionEntity c, BlockPos ore) {
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        h.runAfterDelay(80, () -> h.assertTrue(c.startWork("mine_ore", "minecraft:iron_ore", 1).success(), "Ore order not accepted"));
        h.runAfterDelay(100, () -> h.succeedWhen(() -> {
            done(h, c);
            h.assertTrue(!h.getBlockState(ore).is(Blocks.IRON_ORE), "Left: " + c.getLastTaskResult());
        }));
    }

    /** A flooded room two high, a roof over it: no dive is to be had there, but he stands in it and the ore is in his reach. */
    @GameTest(template = "tall_tree", timeoutTicks = 1500)
    public static void oreInReachInAFloodedRoomIsMined(GameTestHelper h) {
        CompanionEntity c = pool(h, 4);
        box(h, 12, 3, 12, 20, 4, 20, Blocks.STONE_BRICKS);
        h.setBlock(new BlockPos(16, 1, 16), Blocks.IRON_ORE);
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        h.runAfterDelay(5, () -> {
            BlockPos in = h.absolutePos(new BlockPos(15, 1, 16));
            c.teleportTo(in.getX() + .5, in.getY(), in.getZ() + .5);
        });
        h.runAfterDelay(10, () -> h.assertTrue(c.startWork("mine_ore", "minecraft:iron_ore", 1).success(), "Ore order not accepted"));
        h.succeedWhen(() -> {
            done(h, c);
            h.assertTrue(c.didLastTaskSucceed() && count(c, Items.RAW_IRON) == 1, report(c));
        });
    }

    /** Put out on the bank right beside the place on the bed: «over it» there is not in the water, the way is searched again. */
    @GameTest(template = "tall_tree", timeoutTicks = 1500)
    public static void putOutBesideThePlaceHeGoesBack(GameTestHelper h) {
        CompanionEntity c = pool(h, 5);
        // Bedrock, not bricks: stone beside crafted blocks is left alone.
        box(h, 10, 1, 10, 22, 5, 22, Blocks.BEDROCK);
        box(h, 12, 1, 12, 12, 5, 20, Blocks.WATER);
        BlockPos stone = new BlockPos(12, 1, 16);
        h.setBlock(stone, Blocks.STONE);
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.WOODEN_PICKAXE));
        var watch = new Watch(h, c, stone);
        boolean[] carried = {false};
        h.onEachTick(() -> {
            if (carried[0] || watch.firstUnder == 0) return;
            carried[0] = true;
            BlockPos bank = h.absolutePos(new BlockPos(11, 6, 16));
            c.teleportTo(bank.getX() + .5, bank.getY(), c.getZ());
        });
        h.runAfterDelay(10, () -> h.assertTrue(c.startWork("gather_stone", "", 1).success(), "Stone order not accepted"));
        h.succeedWhen(() -> {
            h.assertTrue(carried[0], "Never on the bed: " + report(c) + " " + c.position().subtract(h.absolutePos(BlockPos.ZERO).getCenter()));
            done(h, c);
            h.assertTrue(c.didLastTaskSucceed() && count(c, Items.COBBLESTONE) >= 1 && watch.health >= c.getMaxHealth(), report(c));
        });
    }

    /** A fight longer than the patience for a drop, while it lies on the bed: the patience is for diving after it, not for the fight. */
    @GameTest(template = "tall_tree", timeoutTicks = 4000)
    public static void aLongFightDoesNotLoseTheDrop(GameTestHelper h) {
        CompanionEntity c = pool(h, 5);
        box(h, 12, 1, 12, 20, 1, 20, Blocks.STONE);
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        var watch = new Watch(h, c);
        var foe = h.spawn(net.minecraft.world.entity.EntityType.HUSK, new BlockPos(4, 6, 4));
        foe.setNoAi(true);
        foe.setInvulnerable(true);
        foe.setPersistenceRequired();
        long[] began = {0};
        boolean[] lay = {false};
        h.onEachTick(() -> {
            if (began[0] == 0 && c.getLastTaskResult().startsWith("Ныряю за выпавшим")) began[0] = h.getTick();
            if (began[0] == 0 || foe.isRemoved()) return;
            if (h.getTick() > began[0] + 700) {
                lay[0] = !h.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(h.absolutePos(new BlockPos(16, 2, 16))).inflate(7),
                        item -> item.getItem().is(Items.COBBLESTONE)).isEmpty(); foe.discard(); c.setTarget(null); return; }
            foe.teleportTo(c.getX() + 1, c.getY(), c.getZ());
            c.setTarget(foe);
        });
        h.runAfterDelay(10, () -> h.assertTrue(c.startWork("gather_stone", "", 2).success(), "Stone order not accepted"));
        h.succeedWhen(() -> {
            h.assertTrue(began[0] > 0 && foe.isRemoved(), "No fight yet " + began[0] + ": " + report(c));
            h.assertTrue(lay[0], "The drop did not wait out the fight");
            done(h, c);
            h.assertTrue(c.didLastTaskSucceed() && count(c, Items.COBBLESTONE) >= 2 && watch.air > 0, report(c));
        });
    }

    /**
     * While he dives after a drop his status is the dive's, not «Подбираю добытые вещи.» and the dive's again each tick: the journal has
     * one line for each time he went down after one. The last status of a tick is all a player sees, so only the journal shows the other.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 3000)
    public static void aDiveAfterADropIsOneLineOfTheJournal(GameTestHelper h) {
        CompanionEntity c = pool(h, 5);
        box(h, 12, 1, 12, 20, 1, 20, Blocks.STONE);
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        int[] ticks = {0}, dives = {0}, lines = {-1};
        boolean[] diving = {false};
        h.onEachTick(() -> {
            boolean now = c.getLastTaskResult().startsWith(DIVES);
            if (now) ticks[0]++;
            if (now && !diving[0]) dives[0]++;
            diving[0] = now;
        });
        h.runAfterDelay(10, () -> h.assertTrue(c.startWork("gather_stone", "", 2).success(), "Stone order not accepted"));
        h.succeedWhen(() -> {
            done(h, c);
            if (lines[0] < 0) lines[0] = diveLines(c);
            h.assertTrue(ticks[0] >= dives[0] + 5, "Too short a dive to tell: " + ticks[0] + " ticks, " + dives[0] + " dives, " + report(c));
            h.assertTrue(lines[0] >= 1 && lines[0] <= dives[0], lines[0] + " lines of the journal for " + dives[0] + " dives, " + ticks[0] + " ticks");
        });
    }

    private static final String DIVES = "Ныряю за выпавшим";

    /** The journal's work_status lines of this companion about a dive after a drop. */
    private static int diveLines(CompanionEntity c) {
        CompanionDiagnostics.flush();
        var directory = FMLPaths.GAMEDIR.get().resolve("logs").resolve("aicompanion");
        int lines = 0;
        for (String name : List.of("companion-1.jsonl", "companion-latest.jsonl")) {
            try {
                for (String line : Files.readAllLines(directory.resolve(name))) {
                    if (line.contains("\"work_status\"") && line.contains(c.getUUID().toString()) && line.contains("\"message\":\"" + DIVES)) lines++;
                }
            } catch (java.io.IOException ignored) { }
        }
        return lines;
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
