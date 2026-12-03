package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Ticket 13 (dig on the way): a wall of natural ground across the way is dug through when walking round it takes at least twice
 * as long, and never otherwise; what is built by hand is never touched. Two arenas of 32 by 32: «wall» (a wall at x 15..16, y 6..8
 * across the whole arena but a gap, Oleg at z 2 and the player across it) and «corridor» (a tunnel at z 2 in stone, plugged at x 15..16:
 * no way round at all).
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionDigWayTests {
    private static CompanionEntity base(GameTestHelper h) {
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), 8, 6, 2);
        var owner = h.makeMockServerPlayerInLevel();
        c.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        BlockPos stand = h.absolutePos(new BlockPos(24, 6, 2));
        owner.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        owner.setOnGround(true);
        c.setFollowing(true);
        return c;
    }

    private static void ground(GameTestHelper h) {
        box(h, 0, 0, 0, 31, 14, 31, Blocks.AIR);
        box(h, 0, 0, 0, 31, 1, 31, Blocks.BEDROCK);
        box(h, 0, 2, 0, 31, 5, 31, Blocks.STONE);
    }

    /** The wall of {@code block} at x 15..16 (y 6..8, z 1..30) with a gap at {@code gapZ}; the arena's edge walls (z 0 and 31) are stone. */
    private static CompanionEntity wall(GameTestHelper h, Block block, int gapZ) {
        ground(h);
        box(h, 0, 6, 0, 31, 9, 0, Blocks.STONE);
        box(h, 0, 6, 31, 31, 9, 31, Blocks.STONE);
        box(h, 15, 6, 1, 16, 8, 30, block);
        box(h, 15, 6, gapZ, 16, 8, gapZ, Blocks.AIR);
        return base(h);
    }

    /**
     * A lane at z 2 between walls of bedrock (z 1 and 3, y 6..8: nothing to dig but the plug; open to the sky, or the old rescue from a
     * cave would cut stairs up), the plug of {@code block} two high for {@code thick} blocks from x 15: no way round and none over.
     */
    private static CompanionEntity corridor(GameTestHelper h, Block block, int thick) { return corridor(h, block, thick, false); }

    /** {@code roof}: a bedrock roof at y 8 as well (a tunnel in a mountain, no stepping up over the plug when its head row is dug). */
    private static CompanionEntity corridor(GameTestHelper h, Block block, int thick, boolean roof) {
        ground(h);
        if (roof) box(h, 0, 8, 2, 31, 8, 2, Blocks.BEDROCK);
        box(h, 0, 6, 1, 31, 8, 1, Blocks.BEDROCK);
        box(h, 0, 6, 3, 31, 8, 3, Blocks.BEDROCK);
        box(h, 15, 6, 2, 14 + thick, 7, 2, block);
        return base(h);
    }

    private static ItemStack worn(net.minecraft.world.item.Item item, int damage) {
        ItemStack stack = new ItemStack(item);
        stack.setDamageValue(damage);
        return stack;
    }

    /** The wall is two blocks of dirt, the way round some 75: he digs through it, by hand, and is across long before the walk round. */
    @GameTest(template = "tall_tree", timeoutTicks = 450)
    public static void twoBlocksOfDirtAreDugThroughInsteadOfTheLongWayRound(GameTestHelper h) {
        CompanionEntity c = wall(h, Blocks.DIRT, 30);
        boolean[] told = {false};
        h.onEachTick(() -> told[0] |= c.getLastTaskResult().contains("Пробиваю проход"));
        h.succeedWhen(() -> {
            across(h, c);
            h.assertTrue(broken(h) > 0, "Nothing was dug");
            h.assertTrue(told[0], "The status line never said «Пробиваю проход»");
        });
    }

    /** A hill with the way round less than twice as long as the way through: walked round, not a block broken. */
    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void aWayRoundLessThanTwiceAsLongIsWalked(GameTestHelper h) {
        CompanionEntity c = wall(h, Blocks.DIRT, 6);
        noneBroken(h);
        h.succeedWhen(() -> across(h, c));
    }

    /** The switch «Пробивать проход» off: the same wall as the first, the way round walked, not a block broken. */
    @GameTest(template = "tall_tree", timeoutTicks = 700)
    public static void switchedOffTheWallIsWalkedRound(GameTestHelper h) {
        CompanionEntity c = wall(h, Blocks.DIRT, 30);
        c.setDigThrough(false);

        noneBroken(h);
        h.succeedWhen(() -> across(h, c));
    }

    /** A wall of stone and no pickaxe: the stone stays, the way round is walked. */
    @GameTest(template = "tall_tree", timeoutTicks = 700)
    public static void stoneIsNotDugWithoutAPickaxe(GameTestHelper h) {
        CompanionEntity c = wall(h, Blocks.STONE, 30);
        noneBroken(h);
        h.succeedWhen(() -> across(h, c));
    }

    /** The same wall with a pickaxe in the bag: dug through. */
    @GameTest(template = "tall_tree", timeoutTicks = 450)
    public static void stoneIsDugWithAPickaxe(GameTestHelper h) {
        CompanionEntity c = wall(h, Blocks.STONE, 30);
        c.setItem(0, new ItemStack(Items.STONE_PICKAXE));
        h.succeedWhen(() -> {
            across(h, c);
            h.assertTrue(broken(h) > 0, "Nothing was dug");
        });
    }

    /** Coal ore on the line of the only way: dug, and the coal is in the bag. */
    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void oreOnTheLineGoesIntoTheBag(GameTestHelper h) {
        CompanionEntity c = corridor(h, Blocks.STONE, 2, true);
        h.setBlock(new BlockPos(15, 6, 2), Blocks.COAL_ORE);
        h.setBlock(new BlockPos(15, 7, 2), Blocks.COAL_ORE);
        c.setItem(0, new ItemStack(Items.STONE_PICKAXE));
        h.succeedWhen(() -> {
            across(h, c);
            h.assertTrue(count(c, Items.COAL) >= 2, "Coal in the bag: " + count(c, Items.COAL));
        });
    }

    /** A dirt wall with a door in front of every stretch of it: within three blocks of a door nothing is dug, the way round is walked. */
    @GameTest(template = "tall_tree", timeoutTicks = 900)
    public static void aWallByDoorsIsNotDug(GameTestHelper h) {
        CompanionEntity c = wall(h, Blocks.DIRT, 30);
        for (int z = 4; z <= 28; z += 6) {
            h.setBlock(new BlockPos(14, 6, z), Blocks.OAK_DOOR.defaultBlockState());
            h.setBlock(new BlockPos(14, 7, z), Blocks.OAK_DOOR.defaultBlockState().setValue(net.minecraft.world.level.block.DoorBlock.HALF, net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER));
        }
        noneBroken(h);
        h.succeedWhen(() -> across(h, c));
    }

    /** A chest and a stair of steps in the stone beside the line: dug through, and both stand. */
    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void aChestAndStepsBesideTheLineStand(GameTestHelper h) {
        CompanionEntity c = corridor(h, Blocks.STONE, 2, true);
        h.setBlock(new BlockPos(15, 6, 3), Blocks.CHEST);
        h.setBlock(new BlockPos(16, 6, 3), Blocks.COBBLESTONE_STAIRS);
        h.setBlock(new BlockPos(16, 7, 1), Blocks.OAK_STAIRS);
        c.setItem(0, new ItemStack(Items.STONE_PICKAXE));
        h.succeedWhen(() -> {
            across(h, c);
            h.assertTrue(h.getBlockState(new BlockPos(15, 6, 2)).isAir(), "The plug stands");
            h.assertTrue(h.getBlockState(new BlockPos(15, 6, 3)).is(Blocks.CHEST), "The chest is gone");
            h.assertTrue(h.getBlockState(new BlockPos(16, 6, 3)).is(Blocks.COBBLESTONE_STAIRS) && h.getBlockState(new BlockPos(16, 7, 1)).is(Blocks.OAK_STAIRS), "A step is gone");
        });
    }

    /** Water beside the plug: breaking it would let the water in; not a block of the plug is touched. */
    @GameTest(template = "tall_tree", timeoutTicks = 300)
    public static void aBlockByWaterIsNotOpened(GameTestHelper h) {
        CompanionEntity c = corridor(h, Blocks.STONE, 2);
        h.setBlock(new BlockPos(16, 6, 3), Blocks.WATER);
        c.setItem(0, new ItemStack(Items.IRON_PICKAXE));
        h.runAtTickTime(250, () -> {
            h.assertTrue(plug(h, 16, 1) == 2, "Blocks by the water left: " + plug(h, 16, 1) + " of 2");
            h.assertTrue(h.getBlockState(new BlockPos(16, 6, 3)).is(Blocks.WATER), "The water is gone");
            h.succeed();
        });
    }

    /** Gravel over the plug: dug under, it comes down on him; not a block of the plug is touched. */
    @GameTest(template = "tall_tree", timeoutTicks = 300)
    public static void gravelOverHisHeadIsNotUndermined(GameTestHelper h) {
        CompanionEntity c = corridor(h, Blocks.STONE, 2);
        h.setBlock(new BlockPos(15, 8, 2), Blocks.GRAVEL);
        h.setBlock(new BlockPos(16, 8, 2), Blocks.GRAVEL);
        c.setItem(0, new ItemStack(Items.IRON_PICKAXE));
        h.runAtTickTime(250, () -> {
            h.assertTrue(h.getBlockState(new BlockPos(15, 7, 2)).is(Blocks.STONE) && h.getBlockState(new BlockPos(16, 7, 2)).is(Blocks.STONE), "A head block under the gravel was dug");
            h.assertTrue(h.getBlockState(new BlockPos(15, 8, 2)).is(Blocks.GRAVEL) && h.getBlockState(new BlockPos(16, 8, 2)).is(Blocks.GRAVEL), "The gravel is gone");
            h.succeed();
        });
    }

    /** The chase of a mob behind a dirt wall: a fight is no reason to dig, not a block broken. */
    @GameTest(template = "tall_tree", timeoutTicks = 300)
    public static void aChaseInAFightBreaksNothing(GameTestHelper h) {
        CompanionEntity c = wall(h, Blocks.DIRT, 30);
        c.setFollowing(false);
        var zombie = h.spawn(EntityType.ZOMBIE, 24, 6, 2);
        zombie.setNoAi(true);
        zombie.setPersistenceRequired();
        c.setTarget(zombie);
        noneBroken(h);
        h.runAtTickTime(250, h::succeed);
    }

    /** Called off in the middle of the digging («стой»): he stops, no more is broken, and what he carries is whole. */
    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void cancelledInTheMiddleOfTheDiggingHeStops(GameTestHelper h) {
        CompanionEntity c = wall(h, Blocks.DIRT, 30);
        c.setItem(0, new ItemStack(Items.APPLE, 5));
        int[] stopped = {-1};
        h.onEachTick(() -> {
            if (stopped[0] < 0 && broken(h) > 0) { c.setFollowing(false); stopped[0] = broken(h); }
        });
        h.runAtTickTime(250, () -> {
            h.assertTrue(stopped[0] > 0, "The digging never began");
            h.assertTrue(broken(h) <= stopped[0] + 1, "Went on digging: " + broken(h) + " broken, " + stopped[0] + " at the call-off");
            h.assertTrue(count(c, Items.APPLE) == 5, "Apples left: " + count(c, Items.APPLE));
            h.succeed();
        });
    }

    /** A pickaxe with 3 uses left for a plug of 10 blocks and no way round: the stone stays, and he says there is no way. */
    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void aPickaxeThatWillNotLastLeavesTheStone(GameTestHelper h) {
        CompanionEntity c = corridor(h, Blocks.STONE, 5);
        c.setItem(0, worn(Items.WOODEN_PICKAXE, 56));
        h.runAtTickTime(300, () -> {
            h.assertTrue(plug(h, 16, 4) == 8, "Stone left beyond the first column: " + plug(h, 16, 4) + " of 8");
            h.assertTrue(c.autonomyLine().contains("Не могу пройти к тебе"), "Not told there is no way: " + c.autonomyLine());
            h.succeed();
        });
    }

    /** A pickaxe with 5% left, nothing to make another of, and a way round (three times as long): walked round, the stone stays. */
    @GameTest(template = "tall_tree", timeoutTicks = 900)
    public static void theLastTenthOfAPickaxeKeepsTheWalkRound(GameTestHelper h) {
        CompanionEntity c = wall(h, Blocks.STONE, 30);
        c.setItem(0, worn(Items.IRON_PICKAXE, 238));
        noneBroken(h);
        h.succeedWhen(() -> across(h, c));
    }

    /** The same with planks in the bag: another can be made, so the pickaxe is dug with to the end. */
    @GameTest(template = "tall_tree", timeoutTicks = 450)
    public static void withPlanksToMakeAnotherThePickaxeIsUsedUp(GameTestHelper h) {
        CompanionEntity c = wall(h, Blocks.STONE, 30);
        c.setItem(0, worn(Items.IRON_PICKAXE, 238));
        c.setItem(1, new ItemStack(Items.OAK_PLANKS, 4));
        h.succeedWhen(() -> {
            across(h, c);
            h.assertTrue(broken(h) > 0, "Nothing was dug");
        });
    }

    private static void across(GameTestHelper h, CompanionEntity c) {
        h.assertTrue(c.distanceToSqr(owner(h, c)) <= 49, "Not across: at " + h.relativePos(c.blockPosition()).toShortString());
    }

    private static void noneBroken(GameTestHelper h) {
        h.onEachTick(() -> h.assertTrue(broken(h) == 0, "A block of the wall was broken: " + broken(h)));
    }

    private static net.minecraft.server.level.ServerPlayer owner(GameTestHelper h, CompanionEntity c) {
        return h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
    }

    /** Blocks missing from the wall (x 15..16, y 6..7, z 1..30) in the wall arena, but where it has its gap (the top row is air there; he digs no higher than his head). */
    private static int broken(GameTestHelper h) {
        int n = 0;
        for (int z = 1; z <= 30; z++) {
            if (h.getBlockState(new BlockPos(15, 8, z)).isAir()) continue;
            for (int x = 15; x <= 16; x++) for (int y = 6; y <= 7; y++) if (h.getBlockState(new BlockPos(x, y, z)).isAir()) { n++; }
        }
        return n;
    }

    /**
     * Blocks of the corridor's plug (from x {@code from} for {@code thick}, y 6..7, z 2) still standing. The first column is left out of
     * the tests where no way can be dug: with no way at all the old rescue («Расчищаю небольшой проход») may cut a block or two there.
     */
    private static int plug(GameTestHelper h, int from, int thick) {
        int n = 0;
        for (int x = from; x < from + thick; x++) for (int y = 6; y <= 7; y++) if (!h.getBlockState(new BlockPos(x, y, 2)).isAir()) n++;
        return n;
    }

    private static int count(CompanionEntity c, net.minecraft.world.item.Item item) {
        int n = 0;
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(item)) n += c.getItem(slot).getCount();
        return n;
    }

    private static void box(GameTestHelper h, int x1, int y1, int z1, int x2, int y2, int z2, Block block) {
        for (int x = x1; x <= x2; x++) for (int y = y1; y <= y2; y++) for (int z = z1; z <= z2; z++) h.setBlock(new BlockPos(x, y, z), block);
    }
}
