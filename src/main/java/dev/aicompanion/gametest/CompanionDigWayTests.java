package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.WallTorchBlock;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Ticket 13 (dig on the way): a wall of natural ground across the way is dug through when walking round it takes at least twice
 * as long as the way through, and never otherwise; what is built by hand is never touched. Two arenas of 32 by 32: «wall» (a wall
 * one block thick at x 15, y 6..8, across the whole arena but a gap, Oleg at x 8, z 2 and the player across it at x 24) and «corridor»
 * (a tunnel at z 2 in stone, plugged at x 15..: no way round at all).
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionDigWayTests {
    private static CompanionEntity base(GameTestHelper h) { return base(h, 8, 24); }

    /** Oleg at x {@code from}, the player at x {@code to}, both at z 2; he follows. */
    private static CompanionEntity base(GameTestHelper h, int from, int to) {
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), from, 6, 2);
        var owner = h.makeMockServerPlayerInLevel();
        c.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        BlockPos stand = h.absolutePos(new BlockPos(to, 6, 2));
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

    /** The wall of {@code block} at x 15 (y 6..8, z 1..30) with a gap at {@code gapZ}; the arena's edge walls (z 0 and 31) are stone. */
    private static CompanionEntity wall(GameTestHelper h, Block block, int gapZ) {
        edges(h);
        box(h, 15, 6, 1, 15, 8, 30, block);
        box(h, 15, 6, gapZ, 15, 8, gapZ, Blocks.AIR);
        return base(h);
    }

    private static void edges(GameTestHelper h) {
        ground(h);
        box(h, 0, 6, 0, 31, 9, 0, Blocks.STONE);
        box(h, 0, 6, 31, 31, 9, 31, Blocks.STONE);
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

    /** The wall is two blocks of dirt to dig, the way round some 60: he digs through it, by hand, and is across long before the walk round. */
    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void twoBlocksOfDirtAreDugThroughInsteadOfTheLongWayRound(GameTestHelper h) {
        CompanionEntity c = wall(h, Blocks.DIRT, 30);
        boolean[] told = {false};
        h.onEachTick(() -> told[0] |= c.getActivityForAi().contains("пробивает проход"));
        h.succeedWhen(() -> {
            across(h, c);
            h.assertTrue(broken(h) > 0, "Nothing was dug");
            h.assertTrue(told[0], "The activity never said «пробивает проход»");
            h.assertTrue(!c.getActivityForAi().contains("пробивает проход"), "The activity still says «пробивает проход» after the wall");
        });
    }

    /** A hill with the way round less than twice as long as the way through: walked round, not a block broken. */
    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void aWayRoundLessThanTwiceAsLongIsWalked(GameTestHelper h) {
        CompanionEntity c = wall(h, Blocks.DIRT, 6);
        noneBroken(h);
        h.succeedWhen(() -> across(h, c));
    }

    /**
     * «Обход вдвое» on a longer way: from x 2 to x 29 (27 blocks), the gap at z 24. Through the wall some 165 ticks (the walk and the
     * dirt), round it some 260: dearer than the way through and its digging counted twice, but not twice the way through. Walked round.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void aLongWayRoundUnderTwiceTheWayThroughIsWalked(GameTestHelper h) {
        edges(h);
        box(h, 15, 6, 1, 15, 8, 30, Blocks.DIRT);
        box(h, 15, 6, 24, 15, 8, 24, Blocks.AIR);
        CompanionEntity c = base(h, 2, 29);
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

    /** The same wall with a pickaxe in the bag: dug through, and the pickaxe back in the bag afterwards. */
    @GameTest(template = "tall_tree", timeoutTicks = 450)
    public static void stoneIsDugWithAPickaxe(GameTestHelper h) {
        CompanionEntity c = wall(h, Blocks.STONE, 30);
        c.setItem(0, new ItemStack(Items.STONE_PICKAXE));
        h.succeedWhen(() -> {
            across(h, c);
            h.assertTrue(broken(h) > 0, "Nothing was dug");
            h.assertTrue(!c.getMainHandItem().is(Items.STONE_PICKAXE), "The pickaxe is still in his hand after the wall");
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

    /** Beds and glass in front of every stretch of the wall: their zone of three blocks is not dug either, the way round is walked. */
    @GameTest(template = "tall_tree", timeoutTicks = 900)
    public static void aWallByBedsAndGlassIsNotDug(GameTestHelper h) {
        CompanionEntity c = wall(h, Blocks.DIRT, 30);
        for (int z = 4; z <= 28; z += 12) h.setBlock(new BlockPos(14, 8, z), Blocks.GLASS);
        for (int z = 10; z <= 22; z += 12) {
            var foot = Blocks.RED_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.EAST);
            h.setBlock(new BlockPos(13, 6, z), foot);
            h.setBlock(new BlockPos(14, 6, z), foot.setValue(BedBlock.PART, BedPart.HEAD));
        }
        noneBroken(h);
        h.succeedWhen(() -> across(h, c));
    }

    /** A chest the player set down by the wall makes a home of the place (CompanionPlayerBuilds): what lies there is his, none of it is dug. */
    @GameTest(template = "tall_tree", timeoutTicks = 900)
    public static void aWallByThePlayersHomeIsNotDug(GameTestHelper h) {
        CompanionEntity c = wall(h, Blocks.DIRT, 30);
        h.setBlock(new BlockPos(12, 6, 10), Blocks.CHEST);
        var player = (net.minecraft.server.level.ServerPlayer) h.getLevel().getPlayerByUUID(c.getOwnerId());
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.level.BlockEvent.EntityPlaceEvent(
                net.neoforged.neoforge.common.util.BlockSnapshot.create(h.getLevel().dimension(), h.getLevel(), h.absolutePos(new BlockPos(12, 6, 10))),
                Blocks.STONE.defaultBlockState(), player));
        noneBroken(h);
        h.succeedWhen(() -> across(h, c));
    }

    /** A torch and a ladder on the wall by his line: the blocks that hold them stay, and so do they; he digs elsewhere or walks round. */
    @GameTest(template = "tall_tree", timeoutTicks = 700)
    public static void aTorchAndALadderOnTheWallStay(GameTestHelper h) {
        CompanionEntity c = wall(h, Blocks.DIRT, 30);
        h.setBlock(new BlockPos(14, 7, 2), Blocks.WALL_TORCH.defaultBlockState().setValue(WallTorchBlock.FACING, Direction.WEST));
        h.setBlock(new BlockPos(14, 6, 3), Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.WEST));
        h.setBlock(new BlockPos(14, 7, 3), Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.WEST));
        h.onEachTick(() -> {
            h.assertTrue(h.getBlockState(new BlockPos(14, 7, 2)).is(Blocks.WALL_TORCH), "The torch is gone");
            h.assertTrue(h.getBlockState(new BlockPos(14, 6, 3)).is(Blocks.LADDER) && h.getBlockState(new BlockPos(14, 7, 3)).is(Blocks.LADDER), "The ladder is gone");
        });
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

    /** Lava beside the plug: the same, the plug stays whole by it. */
    @GameTest(template = "tall_tree", timeoutTicks = 300)
    public static void aBlockByLavaIsNotOpened(GameTestHelper h) {
        CompanionEntity c = corridor(h, Blocks.STONE, 2);
        h.setBlock(new BlockPos(16, 6, 3), Blocks.LAVA);
        c.setItem(0, new ItemStack(Items.IRON_PICKAXE));
        h.runAtTickTime(250, () -> {
            h.assertTrue(plug(h, 16, 1) == 2, "Blocks by the lava left: " + plug(h, 16, 1) + " of 2");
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

    /**
     * A fight while he follows: a zombie he keeps as his target behind the dirt wall, the player across it as well. The chase and the
     * follow walk round; not a block is broken while the fight goes on.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 300)
    public static void aFightWhileFollowingBreaksNothing(GameTestHelper h) {
        CompanionEntity c = wall(h, Blocks.DIRT, 30);
        var zombie = h.spawn(EntityType.ZOMBIE, 24, 6, 4);
        zombie.setNoAi(true);
        zombie.setInvulnerable(true);
        zombie.setPersistenceRequired();
        h.onEachTick(() -> { if (c.getTarget() == null) c.setTarget(zombie); });
        noneBroken(h);
        h.runAtTickTime(250, () -> {
            h.assertTrue(c.isFollowing(), "He no longer follows");
            h.succeed();
        });
    }

    /**
     * Called off in the middle of a swing («стой»): he stops, the block he was breaking stays, no cracks and no swinging are left, and
     * what he carries is whole.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void cancelledInTheMiddleOfTheDiggingHeStops(GameTestHelper h) {
        CompanionEntity c = wall(h, Blocks.DIRT, 30);
        c.setItem(0, new ItemStack(Items.APPLE, 5));
        int[] stopped = {-1, 0};
        h.onEachTick(() -> {
            if (stopped[0] < 0 && c.isMiningAnimation()) { c.setFollowing(false); stopped[0] = broken(h); stopped[1] = (int) h.getTick(); }
        });
        h.succeedWhen(() -> {
            h.assertTrue(stopped[0] >= 0 && h.getTick() > stopped[1] + 40, "The digging never began, or not long enough ago");
            h.assertTrue(broken(h) == stopped[0], "Went on digging: " + broken(h) + " broken, " + stopped[0] + " at the call-off");
            h.assertTrue(!c.isMiningAnimation(), "Still swinging after the call-off");
            h.assertTrue(count(c, Items.APPLE) == 5, "Apples left: " + count(c, Items.APPLE));
        });
    }

    /** A bag with no room: the dirt he digs out of the way stays on the ground, and he is across. */
    @GameTest(template = "tall_tree", timeoutTicks = 450)
    public static void withAFullBagTheDugDirtLiesThere(GameTestHelper h) {
        CompanionEntity c = wall(h, Blocks.DIRT, 30);
        for (int slot = 0; slot < c.getContainerSize(); slot++) c.setItem(slot, new ItemStack(Items.STONE_BRICKS, 64));
        h.succeedWhen(() -> {
            across(h, c);
            h.assertTrue(broken(h) > 0, "Nothing was dug");
            h.assertTrue(count(c, Items.DIRT) == 0, "Dirt in the full bag: " + count(c, Items.DIRT));
            int lying = 0;
            for (ItemEntity item : h.getLevel().getEntitiesOfClass(ItemEntity.class, new net.minecraft.world.phys.AABB(h.absolutePos(new BlockPos(0, 2, 0))).expandTowards(32, 10, 32)))
                if (item.getItem().is(Items.DIRT)) lying += item.getItem().getCount();
            h.assertTrue(lying > 0, "No dug dirt lies on the ground");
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

    /**
     * Pickaxes of two tiers: a stone one with two uses left and a fresh wooden one, a wall of stone (x 15) backed by iron ore (x 16), he
     * at x 11 and the player at x 20 (he follows from eight blocks on). The stone pickaxe, the faster, would go on the stone and break,
     * and the wooden one cannot take iron: the way through is not taken, nothing is broken, he walks round.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 900)
    public static void pickaxesThatCannotTakeTheOreDoNotPayForIt(GameTestHelper h) {
        edges(h);
        box(h, 15, 6, 1, 15, 8, 30, Blocks.STONE);
        box(h, 16, 6, 1, 16, 8, 30, Blocks.IRON_ORE);
        box(h, 15, 6, 30, 16, 8, 30, Blocks.AIR);
        CompanionEntity c = base(h, 11, 20);
        c.setItem(0, worn(Items.STONE_PICKAXE, Items.STONE_PICKAXE.getDefaultInstance().getMaxDamage() - 2));
        c.setItem(1, new ItemStack(Items.WOODEN_PICKAXE));
        h.onEachTick(() -> {
            for (int z = 1; z < 30; z++) for (int x = 15; x <= 16; x++) for (int y = 6; y <= 7; y++)
                h.assertTrue(!h.getBlockState(new BlockPos(x, y, z)).isAir(), "A block of the wall was broken at " + x + "," + y + "," + z);
        });
        h.succeedWhen(() -> h.assertTrue(beyond(h, c, 16) && c.distanceToSqr(owner(h, c)) <= 64, "Not across: at " + c.blockPosition().toShortString()
                + "; «" + c.getLastTaskResult() + "» «" + c.autonomyLine() + "»"));
    }

    /** A pickaxe with 5% left, nothing to make another of, and a way round (three times as long): walked round, the stone stays. */
    @GameTest(template = "tall_tree", timeoutTicks = 900)
    public static void theLastTenthOfAPickaxeKeepsTheWalkRound(GameTestHelper h) {
        CompanionEntity c = wall(h, Blocks.STONE, 30);
        c.setItem(0, worn(Items.IRON_PICKAXE, 238));
        noneBroken(h);
        h.succeedWhen(() -> across(h, c));
    }

    /** The same with planks for a wooden pickaxe (three, and two for the sticks) and a crafting table in the bag: the pickaxe is dug with to the end. */
    @GameTest(template = "tall_tree", timeoutTicks = 450)
    public static void withPlanksToMakeAnotherThePickaxeIsUsedUp(GameTestHelper h) {
        CompanionEntity c = wall(h, Blocks.STONE, 30);
        c.setItem(0, worn(Items.IRON_PICKAXE, 238));
        c.setItem(1, new ItemStack(Items.OAK_PLANKS, 5));
        c.setItem(2, new ItemStack(Items.CRAFTING_TABLE));
        h.succeedWhen(() -> {
            across(h, c);
            h.assertTrue(broken(h) > 0, "Nothing was dug");
        });
    }

    /** Four planks are no pickaxe (two more for the sticks), and no bench: the last tenth is kept, the way round walked. */
    @GameTest(template = "tall_tree", timeoutTicks = 900)
    public static void fourPlanksMakeNoPickaxeAndTheLastTenthIsKept(GameTestHelper h) {
        CompanionEntity c = wall(h, Blocks.STONE, 30);
        c.setItem(0, worn(Items.IRON_PICKAXE, 238));
        c.setItem(1, new ItemStack(Items.OAK_PLANKS, 4));
        noneBroken(h);
        h.succeedWhen(() -> across(h, c));
    }

    /**
     * A goal beyond one search (the range lowered to 16, the player 27 blocks off) with a short ridge of dirt across the line near him: the
     * legs of the far way are walked ones (none ends inside a tunnel or at the ridge's face), and he gets there.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 700)
    public static void aFarGoalPastARidgeIsReached(GameTestHelper h) {
        edges(h);
        box(h, 5, 6, 1, 5, 8, 9, Blocks.DIRT);
        CompanionEntity c = base(h, 2, 29);
        c.getAttribute(Attributes.FOLLOW_RANGE).setBaseValue(16);
        h.succeedWhen(() -> across(h, c));
    }

    /**
     * Review 2 (1): what the player set down is not natural ground, whatever it is made of. A wall of dirt he placed himself (dirt makes no
     * site, no home): not a block of it is broken, the way round is walked.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 900)
    public static void aDirtWallThePlayerSetDownStaysWhole(GameTestHelper h) {
        CompanionEntity c = wall(h, Blocks.DIRT, 30);
        var player = (net.minecraft.server.level.ServerPlayer) h.getLevel().getPlayerByUUID(c.getOwnerId());
        for (int z = 1; z <= 29; z++) for (int y = 6; y <= 8; y++)
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.level.BlockEvent.EntityPlaceEvent(
                    net.neoforged.neoforge.common.util.BlockSnapshot.create(h.getLevel().dimension(), h.getLevel(), h.absolutePos(new BlockPos(15, y, z))),
                    Blocks.DIRT.defaultBlockState(), player));
        noneBroken(h);
        h.succeedWhen(() -> across(h, c));
    }

    /**
     * Review 2 (2): with «правильный инструмент» off the walk takes no pickaxe, so the stone is not offered: no tunnel the walk would stop
     * at and the search offer again. A pickaxe in the bag, a wall of stone: walked round within the time, not a block broken.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 900)
    public static void withTheRightToolSwitchedOffTheStoneIsWalkedRound(GameTestHelper h) {
        CompanionEntity c = wall(h, Blocks.STONE, 30);
        c.setRightToolForBlock(false);
        c.setItem(0, new ItemStack(Items.STONE_PICKAXE));
        noneBroken(h);
        h.succeedWhen(() -> across(h, c));
    }

    /** Review 2 (7): the only pickaxe is the one he is giving to the player across the wall: it pays for no stone, he walks round with it. */
    @GameTest(template = "tall_tree", timeoutTicks = 900)
    public static void thePickaxeHeIsGivingTheOwnerPaysForNoStone(GameTestHelper h) {
        CompanionEntity c = wall(h, Blocks.STONE, 30);
        c.setFollowing(false);
        c.setItem(0, new ItemStack(Items.IRON_PICKAXE));
        h.assertTrue(c.startWork("give_items", "minecraft:iron_pickaxe", 1).success(), "Hand-over not accepted: " + c.getLastTaskResult());
        noneBroken(h);
        h.succeedWhen(() -> across(h, c));
    }

    /** Review 2 (7): the planks he is giving to the player make no pickaxe of his: with the last tenth of his pickaxe to keep, he walks round. */
    @GameTest(template = "tall_tree", timeoutTicks = 900)
    public static void planksHeIsGivingTheOwnerMakeNoPickaxeOfHis(GameTestHelper h) {
        CompanionEntity c = wall(h, Blocks.STONE, 30);
        c.setFollowing(false);
        c.setItem(0, worn(Items.IRON_PICKAXE, 238));
        c.setItem(1, new ItemStack(Items.OAK_PLANKS, 5));
        c.setItem(2, new ItemStack(Items.CRAFTING_TABLE));
        h.assertTrue(c.startWork("give_items", "minecraft:oak_planks", 5).success(), "Hand-over not accepted: " + c.getLastTaskResult());
        noneBroken(h);
        h.succeedWhen(() -> across(h, c));
    }

    /** Review 2 (nit): no way at all (a corridor plugged with stone, the whole region searched) and the last tenth of the pickaxe is dug into. */
    @GameTest(template = "tall_tree", timeoutTicks = 450)
    public static void withNoWayAtAllTheLastTenthIsDugInto(GameTestHelper h) {
        CompanionEntity c = corridor(h, Blocks.STONE, 2, true);
        c.setItem(0, worn(Items.IRON_PICKAXE, 238));
        h.succeedWhen(() -> {
            across(h, c);
            h.assertTrue(plug(h, 15, 2) == 0, "Stone left in the plug: " + plug(h, 15, 2) + " of 4");
        });
    }

    /** Review 2: called off in the middle of the digging, the pickaxe goes back into the bag and the activity no longer says he is digging. */
    @GameTest(template = "tall_tree", timeoutTicks = 450)
    public static void afterTheCallOffThePickaxeIsAwayAndTheActivityClear(GameTestHelper h) {
        CompanionEntity c = wall(h, Blocks.STONE, 30);
        c.setItem(0, new ItemStack(Items.IRON_PICKAXE));
        int[] stopped = {-1};
        h.onEachTick(() -> {
            if (stopped[0] < 0 && c.isMiningAnimation()) { c.setFollowing(false); stopped[0] = (int) h.getTick(); }
        });
        h.succeedWhen(() -> {
            h.assertTrue(stopped[0] >= 0 && h.getTick() > stopped[0] + 40, "The digging never began, or not long enough ago");
            h.assertTrue(!c.getMainHandItem().is(Items.IRON_PICKAXE), "The pickaxe is still in his hand");
            h.assertTrue(!c.getActivityForAi().contains("пробивает проход"), "The activity still says he is digging: " + c.getActivityForAi());
        });
    }

    /**
     * Review 2 (3, 4): the player walks on while he follows him round a long detour, nothing to dig (a wall of bedrock): every step of the
     * player is a new goal, and the search that digs of each is begun anew; none holds the walk back, and he is across.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 900)
    public static void followingAWalkingPlayerRoundALongDetourIsNotHeldBack(GameTestHelper h) {
        CompanionEntity c = wall(h, Blocks.BEDROCK, 30);
        var owner = owner(h, c);
        var from = h.absoluteVec(new net.minecraft.world.phys.Vec3(24.5, 6, 2.5));
        var to = h.absoluteVec(new net.minecraft.world.phys.Vec3(24.5, 6, 12.5));
        h.onEachTick(() -> {
            double t = Math.min(1, h.getTick() / 170.0);
            owner.teleportTo(from.x + (to.x - from.x) * t, from.y, from.z + (to.z - from.z) * t);
            owner.setOnGround(true);
        });
        h.succeedWhen(() -> across(h, c));
    }

    /** A wall of {@code thick} stone from x 15, y 6..8, with a gap at z 30 all through it; he at x 12, the player at x 26 (the way round is 70 blocks, the way through 3 cells). */
    private static CompanionEntity thickWall(GameTestHelper h, int thick) {
        edges(h);
        box(h, 15, 6, 1, 14 + thick, 8, 30, Blocks.STONE);
        box(h, 15, 6, 30, 14 + thick, 8, 30, Blocks.AIR);
        return base(h, 12, 26);
    }

    /** How far he is from the line of the tunnel (z 2) in blocks, whichever way the arena is turned in the world. */
    private static double lateral(GameTestHelper h, CompanionEntity c) {
        BlockPos o = h.absolutePos(new BlockPos(0, 6, 2)), n = h.absolutePos(new BlockPos(1, 6, 2));
        int ax = n.getX() - o.getX(), az = n.getZ() - o.getZ();
        return Math.abs((c.getX() - o.getX() - .5) * -az + (c.getZ() - o.getZ() - .5) * ax);
    }

    /** Whether the tunnel through the thick wall (near z 2) is dug at x {@code x}: both blocks of a cell of it. */
    private static boolean dugAt(GameTestHelper h, int x) {
        for (int z = 1; z <= 5; z++) if (h.getBlockState(new BlockPos(x, 6, z)).isAir() && h.getBlockState(new BlockPos(x, 7, z)).isAir()) return true;
        return false;
    }

    /**
     * Review 3 (2): a wall of three stone with a pickaxe in the bag and the walk round leaving sideways, some 60 blocks: the search that
     * digs is waited for a few ticks, not left behind by the walker (he used to be out of reach of its tunnel when it ended). Dug through
     * at z 2, and he never goes round (never more than four blocks off the line).
     */
    @GameTest(template = "tall_tree", timeoutTicks = 700)
    public static void aThickWallIsDugThroughNotWalkedRound(GameTestHelper h) {
        CompanionEntity c = thickWall(h, 3);
        c.setItem(0, new ItemStack(Items.DIAMOND_PICKAXE));
        h.onEachTick(() -> h.assertTrue(lateral(h, c) <= 4, "Walked round: " + Math.round(lateral(h, c)) + " blocks off the line"));
        h.succeedWhen(() -> {
            across(h, c);
            for (int x = 15; x <= 17; x++) h.assertTrue(dugAt(h, x), "Not dug at x " + x);
        });
    }

    /**
     * Review 3 (1): a block set down near him while he is in his tunnel makes the route searched again from inside it; the walk round that
     * search finds (some 70 blocks) must not take the tunnel from him: the pickaxe stays out, he never leaves the line, and is through.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 900)
    public static void aBlockPlacedInTheTunnelDoesNotTakeTheTunnelFromHim(GameTestHelper h) {
        CompanionEntity c = thickWall(h, 3);
        c.setItem(0, new ItemStack(Items.DIAMOND_PICKAXE));
        long[] placed = {-1};
        h.onEachTick(() -> {
            // What he digs is swept away: the pickup of it would break the follow off (and put the pickaxe away) whatever the route does.
            h.getLevel().getEntitiesOfClass(ItemEntity.class, new net.minecraft.world.phys.AABB(h.absolutePos(new BlockPos(16, 6, 16))).inflate(40)).forEach(net.minecraft.world.entity.Entity::discard);
            if (placed[0] < 0 && dugAt(h, 15) && !dugAt(h, 16)) { placed[0] = h.getTick(); h.setBlock(new BlockPos(13, 6, 5), Blocks.COBBLESTONE); }
            if (placed[0] >= 0) {
                h.assertTrue(lateral(h, c) <= 4, "Walked round: " + Math.round(lateral(h, c)) + " blocks off the line");
                if (!dugAt(h, 17)) h.assertTrue(c.getMainHandItem().is(Items.DIAMOND_PICKAXE), "The pickaxe is away in the tunnel: " + c.getMainHandItem());
            }
        });
        h.succeedWhen(() -> {
            h.assertTrue(placed[0] >= 0, "Never was in the tunnel");
            across(h, c);
            h.assertTrue(dugAt(h, 17), "The tunnel was not finished");
        });
    }

    /**
     * Review 3 (4): the way into the last tenth of a pickaxe (nothing else leads) and the pickaxe breaks in it: refused, and no more tries at
     * the same way: with no pickaxe left he says there is no way (the same way offered over and over would keep him trying it).
     */
    @GameTest(template = "tall_tree", timeoutTicks = 500)
    public static void aPickaxeThatBreaksInTheReserveTunnelIsNotTriedAgain(GameTestHelper h) {
        CompanionEntity c = corridor(h, Blocks.STONE, 3, true);
        c.setItem(0, worn(Items.IRON_PICKAXE, 238));
        long[] state = {0, 0};
        h.onEachTick(() -> {
            if (state[0] == 0 && c.isMiningAnimation()) {
                for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(Items.IRON_PICKAXE)) c.getItem(slot).setDamageValue(249);
                if (c.getMainHandItem().is(Items.IRON_PICKAXE)) c.getMainHandItem().setDamageValue(249);
                state[0] = 1;
            }
            if (state[0] == 1 && count(c, Items.IRON_PICKAXE) == 0 && !c.getMainHandItem().is(Items.IRON_PICKAXE)) { state[0] = 2; state[1] = h.getTick(); }
            // Well within the 80 ticks the way into the reserve would be remembered for: it is not offered again, he says there is no way.
            if (state[0] == 2 && h.getTick() == state[1] + 40) {
                h.assertTrue(c.autonomyLine().contains("Не могу пройти к тебе"), "Not told there is no way 40 ticks after the pickaxe broke: " + c.autonomyLine());
                h.succeed();
            }
        });
    }

    /**
     * Review 3 (nit 7): a torch on the floor of the cell under a head block hangs from nothing: the column (the torch cell, a stone head over
     * it) is dug, the torches stand, and the plug is passed.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 450)
    public static void aTorchOnTheFloorUnderAHeadBlockDoesNotHoldTheColumn(GameTestHelper h) {
        CompanionEntity c = corridor(h, Blocks.STONE, 2, true);
        for (int x = 15; x <= 16; x++) h.setBlock(new BlockPos(x, 6, 2), Blocks.TORCH);
        c.setItem(0, new ItemStack(Items.IRON_PICKAXE));
        h.succeedWhen(() -> {
            across(h, c);
            for (int x = 15; x <= 16; x++) {
                h.assertTrue(h.getBlockState(new BlockPos(x, 7, 2)).isAir(), "The head block stands at x " + x);
                h.assertTrue(h.getBlockState(new BlockPos(x, 6, 2)).is(Blocks.TORCH), "The torch is gone at x " + x);
            }
        });
    }

    /** Past the wall and within the 8 blocks at which following starts again (after a pickup on the way he may stop there). */
    private static void across(GameTestHelper h, CompanionEntity c) {
        h.assertTrue(c.distanceToSqr(owner(h, c)) <= 64 && beyond(h, c, 15), "Not across: at " + c.blockPosition().toShortString()
                + ", " + Math.round(Math.sqrt(c.distanceToSqr(owner(h, c)))) + " from the player; «" + c.getLastTaskResult() + "»");
    }

    /** He is past the column at x {@code wallX}, on the player's side (along the arena's x, which the test may have turned in the world). */
    private static boolean beyond(GameTestHelper h, CompanionEntity c, int wallX) {
        BlockPos wall = h.absolutePos(new BlockPos(wallX, 6, 2)), next = h.absolutePos(new BlockPos(wallX + 1, 6, 2));
        double ax = next.getX() - wall.getX(), az = next.getZ() - wall.getZ();
        return (c.getX() - wall.getX() - .5) * ax + (c.getZ() - wall.getZ() - .5) * az > .5;
    }

    private static void noneBroken(GameTestHelper h) {
        h.onEachTick(() -> h.assertTrue(broken(h) == 0, "A block of the wall was broken: " + broken(h)));
    }

    private static net.minecraft.server.level.ServerPlayer owner(GameTestHelper h, CompanionEntity c) {
        return h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
    }

    /** Blocks missing from the wall (x 15, y 6..7, z 1..30) in the wall arena, but where it has its gap (the top row is air there; he digs no higher than his head). */
    private static int broken(GameTestHelper h) {
        int n = 0;
        for (int z = 1; z <= 30; z++) {
            if (h.getBlockState(new BlockPos(15, 8, z)).isAir()) continue;
            for (int y = 6; y <= 7; y++) if (h.getBlockState(new BlockPos(15, y, z)).isAir()) n++;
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
