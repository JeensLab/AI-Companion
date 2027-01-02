package dev.aicompanion.gametest;

import dev.aicompanion.entity.CompanionActionResult;
import dev.aicompanion.entity.CompanionEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import static dev.aicompanion.gametest.CompanionMineArena.CENTER;
import static dev.aicompanion.gametest.CompanionMineArena.GROUND;
import static dev.aicompanion.gametest.CompanionMineArena.TIMEOUT;
import static dev.aicompanion.gametest.CompanionMineArena.count;
import static dev.aicompanion.gametest.CompanionMineArena.ended;
import static dev.aicompanion.gametest.CompanionMineArena.mountain;
import static dev.aicompanion.gametest.CompanionMineArena.report;
import static dev.aicompanion.gametest.CompanionMineArena.rig;

/**
 * Runs void-3 and come of seed 7 (07.11): Oleg stands in a pit or a basin walled on every side, the player waits higher up, and the walk to
 * him has no way at all; the hand-over and «ко мне» ended «Не могу к тебе пройти» where a player digs steps up out of the hole. Arena as in
 * the other mine tests; the pit is three by three and nine deep, its walls of andesite up to the turf and a ledge of it over his head (the self-rescue
 * cuts only stone, soil and deepslate, and jumps blocks up under his feet only while there is room to jump), the player stands on the surface ten blocks off its edge.
 */
@GameTestHolder(dev.aicompanion.AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionClimbToPlayerTests {
    private static final int PIT_DEPTH = 9, ROOF_HEIGHT = 5, PLAYER_EAST = 11, SHALLOW = 3, DEEP = 3, FOLLOW_RANGE_SHORT = 8, FOLLOW_RANGE_PIT = 6,
            RAVINE_WEST = 12, RAVINE_EAST = 4, RAVINE_DEPTH = 5, PLAYER_FAR = 20, FOLLOW_RANGE_RAVINE = 10, PLATEAU = 4, PLATEAU_HEIGHT = 6, PLAYER_BELOW_EAST = 14, RIM_HOLE = 9;

    private CompanionClimbToPlayerTests() { }

    /** The diamond is thrown at the player's feet, on the surface, after the stairs out of the pit. */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT, skyAccess = true)
    public static void cutsStairsUpToThePlayerWhenNoWayLeadsOutOfTheCanyon(GameTestHelper h) {
        CompanionEntity c = pit(h);
        c.setItem(6, new ItemStack(Items.DIAMOND));
        h.assertTrue(c.startWork("give_items", "minecraft:diamond", 1).success(), "Hand-over not accepted: " + c.getLastTaskResult());
        long id = c.activeWorkId();
        h.succeedWhen(() -> {
            CompanionActionResult result = ended(h, c, id);
            h.assertTrue(result.success() && count(c, Items.DIAMOND) == 0, "He said «" + result.message() + "» in the pit | " + report(c));
            h.assertTrue(c.getBlockY() >= h.absolutePos(new BlockPos(0, GROUND + 1, 0)).getY(), "He threw it from below the surface at " + c.blockPosition().toShortString() + " | " + report(c));
        });
    }

    /**
     * The same hand-over with the player out of the range where «no way» can be told (seed 7, lava: ninety-seven blocks off the pit): the search
     * does not see him, so the failed walk is «застрял», not «no way», and the stairs must be cut all the same, the climb not ended by a «walk is possible» that is only the distance.
     */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT, skyAccess = true)
    public static void cutsStairsUpToThePlayerFromAPitWhenTheWalkFails(GameTestHelper h) {
        CompanionEntity c = pit(h);
        c.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.FOLLOW_RANGE).setBaseValue(FOLLOW_RANGE_SHORT);
        c.setItem(6, new ItemStack(Items.DIAMOND));
        h.assertTrue(c.startWork("give_items", "minecraft:diamond", 1).success(), "Hand-over not accepted: " + c.getLastTaskResult());
        long id = c.activeWorkId();
        h.succeedWhen(() -> {
            CompanionActionResult result = ended(h, c, id);
            h.assertTrue(result.success() && count(c, Items.DIAMOND) == 0, "He said «" + result.message() + "» in the pit | " + report(c));
            h.assertTrue(c.getBlockY() >= h.absolutePos(new BlockPos(0, GROUND + 1, 0)).getY(), "He threw it from below the surface at " + c.blockPosition().toShortString() + " | " + report(c));
        });
    }

    /** «Ко мне» from the same pit ends beside the player. */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT, skyAccess = true)
    public static void comesToThePlayerOutOfAPitWhenNoWayLeads(GameTestHelper h) {
        CompanionEntity c = pit(h);
        h.assertTrue(c.startWork("come", "", 1).success(), "«Ко мне» not accepted: " + c.getLastTaskResult());
        long id = c.activeWorkId();
        h.succeedWhen(() -> {
            CompanionActionResult result = ended(h, c, id);
            h.assertTrue(result.success(), "He said «" + result.message() + "» in the pit | " + report(c));
            h.assertTrue(c.getBlockY() >= h.absolutePos(new BlockPos(0, GROUND + 1, 0)).getY(), "He came from below the surface at " + c.blockPosition().toShortString() + " | " + report(c));
        });
    }

    /**
     * The real «ко мне» of run come (seed 7): the mouth of his own mine, a hole three deep with its lip all round, and the player at the same height
     * as the floor, in a dip of his own beyond the lip with a step down to it. The self-rescue has nothing to climb to (the player is not higher)
     * and cannot cut the andesite; the stairs go up onto the lip, and the walk goes on from there.
     */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT, skyAccess = true)
    public static void climbsOutOfAPitToAPlayerAtHisOwnHeight(GameTestHelper h) {
        mountain(h, false);
        for (int x = CENTER - 3; x <= CENTER + 3; x++) for (int z = CENTER - 3; z <= CENTER + 3; z++) for (int y = GROUND - SHALLOW; y <= GROUND; y++) {
            BlockPos wall = new BlockPos(x, y, z);
            if (h.getBlockState(wall).is(Blocks.STONE) || h.getBlockState(wall).is(Blocks.DIRT) || h.getBlockState(wall).is(Blocks.GRASS_BLOCK)) h.setBlock(wall, Blocks.ANDESITE);
        }
        for (int x = CENTER - 1; x <= CENTER + 1; x++) for (int z = CENTER - 1; z <= CENTER + 1; z++) for (int y = GROUND - SHALLOW + 1; y <= GROUND; y++) h.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        int dip = CENTER + PLAYER_EAST;
        for (int x = dip - 1; x <= dip + 1; x++) for (int z = CENTER - 1; z <= CENTER + 1; z++) for (int y = GROUND - SHALLOW + 1; y <= GROUND; y++) h.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        for (int z = CENTER - 1; z <= CENTER + 1; z++) h.setBlock(new BlockPos(dip - 2, GROUND, z), Blocks.AIR);
        CompanionEntity c = rig(h);
        c.setFollowing(false);
        BlockPos floor = h.absolutePos(new BlockPos(CENTER, GROUND - SHALLOW + 1, CENTER)), owner = h.absolutePos(new BlockPos(dip, GROUND - SHALLOW + 1, CENTER));
        c.teleportTo(floor.getX() + .5, floor.getY(), floor.getZ() + .5);
        h.getLevel().getPlayerByUUID(c.getOwnerId()).teleportTo(owner.getX() + .5, owner.getY(), owner.getZ() + .5);
        h.assertTrue(c.startWork("come", "", 1).success(), "«Ко мне» not accepted: " + c.getLastTaskResult());
        long id = c.activeWorkId();
        h.succeedWhen(() -> {
            CompanionActionResult result = ended(h, c, id);
            h.assertTrue(result.success(), "He said «" + result.message() + "» in the hole | " + report(c));
            h.assertTrue(c.distanceToSqr(h.getLevel().getPlayerByUUID(c.getOwnerId())) <= 9, "He is not beside the player at " + c.blockPosition().toShortString() + " | " + report(c));
        });
    }

    /**
     * Run restart of seed 7 (16.11): with the diamond he came up his stairs into a narrow hole five deep under the sky, and the player stood
     * sixty blocks off at the entrance, a block lower than his feet. The stairs were cut only for a player no lower, so the hand-over ended
     * «Не смог к тебе подойти» five times and the goal «не получилось отдать алмазы». A hole three deep in andesite, the player in a dip of his
     * own a block lower beyond its lip, with steps down to it (two drops of two in a row are one fall of four, more than he takes), out of the
     * range where «no way» can be told: the stairs go up out of the hole, and the walk goes on from there.
     */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT, skyAccess = true)
    public static void climbsOutOfAPitToAPlayerLowerThanHim(GameTestHelper h) {
        mountain(h, false);
        for (int x = CENTER - 3; x <= CENTER + 3; x++) for (int z = CENTER - 3; z <= CENTER + 3; z++) for (int y = GROUND - DEEP; y <= GROUND; y++) {
            BlockPos wall = new BlockPos(x, y, z);
            if (h.getBlockState(wall).is(Blocks.STONE) || h.getBlockState(wall).is(Blocks.DIRT) || h.getBlockState(wall).is(Blocks.GRASS_BLOCK)) h.setBlock(wall, Blocks.ANDESITE);
        }
        for (int x = CENTER - 1; x <= CENTER + 1; x++) for (int z = CENTER - 1; z <= CENTER + 1; z++) for (int y = GROUND - DEEP + 1; y <= GROUND; y++) h.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        int dip = CENTER + PLAYER_EAST;
        for (int x = dip - 1; x <= dip + 1; x++) for (int z = CENTER - 1; z <= CENTER + 1; z++) for (int y = GROUND - DEEP; y <= GROUND; y++) h.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        for (int z = CENTER - 1; z <= CENTER + 1; z++) for (int y = GROUND - 1; y <= GROUND; y++) h.setBlock(new BlockPos(dip - 2, y, z), Blocks.AIR);
        for (int z = CENTER - 1; z <= CENTER + 1; z++) h.setBlock(new BlockPos(dip - 3, GROUND, z), Blocks.AIR);
        CompanionEntity c = rig(h);
        c.setFollowing(false);
        c.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.FOLLOW_RANGE).setBaseValue(FOLLOW_RANGE_PIT);
        BlockPos floor = h.absolutePos(new BlockPos(CENTER, GROUND - DEEP + 1, CENTER)), owner = h.absolutePos(new BlockPos(dip, GROUND - DEEP, CENTER));
        c.teleportTo(floor.getX() + .5, floor.getY(), floor.getZ() + .5);
        h.getLevel().getPlayerByUUID(c.getOwnerId()).teleportTo(owner.getX() + .5, owner.getY(), owner.getZ() + .5);
        c.setItem(6, new ItemStack(Items.DIAMOND));
        h.assertTrue(c.startWork("give_items", "minecraft:diamond", 1).success(), "Hand-over not accepted: " + c.getLastTaskResult());
        long id = c.activeWorkId();
        h.succeedWhen(() -> {
            CompanionActionResult result = ended(h, c, id);
            h.assertTrue(result.success() && count(c, Items.DIAMOND) == 0, "He said «" + result.message() + "» in the hole | " + report(c));
        });
    }

    /**
     * Run water of seed 7 (21.11): with the diamond he stood on the floor of a ravine six wide and fifteen long, walled on every side, the player
     * seventy-seven blocks off and a block lower. No climb began (the pit was looked for only six cells round him), and the hand-over ended
     * «Не смог к тебе подойти» five times. The same ravine in andesite, he a cell off its east end, the player in a valley a block lower beyond a
     * ramp, out of the range where «no way» can be told.
     */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT, skyAccess = true)
    public static void climbsOutOfARavineToAFarPlayerLowerThanHim(GameTestHelper h) {
        mountain(h, false);
        for (int x = CENTER - RAVINE_WEST - 3; x <= CENTER + RAVINE_EAST + 3; x++) for (int z = CENTER - 5; z <= CENTER + 6; z++) for (int y = GROUND - RAVINE_DEPTH - 1; y <= GROUND; y++) {
            BlockPos wall = new BlockPos(x, y, z);
            if (h.getBlockState(wall).is(Blocks.STONE) || h.getBlockState(wall).is(Blocks.DIRT) || h.getBlockState(wall).is(Blocks.GRASS_BLOCK)) h.setBlock(wall, Blocks.ANDESITE);
        }
        for (int x = CENTER - RAVINE_WEST; x <= CENTER + RAVINE_EAST; x++) for (int z = CENTER - 2; z <= CENTER + 3; z++) for (int y = GROUND - RAVINE_DEPTH + 1; y <= GROUND; y++) h.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        int ramp = CENTER + RAVINE_EAST + 4, valley = ramp + RAVINE_DEPTH + 1;
        for (int i = 0; i <= RAVINE_DEPTH; i++) for (int z = CENTER - 1; z <= CENTER + 1; z++) for (int y = GROUND - i; y <= GROUND; y++) h.setBlock(new BlockPos(ramp + i, y, z), Blocks.AIR);
        for (int x = valley; x < CENTER * 2 - 1; x++) for (int z = 1; z < CENTER * 2 - 1; z++) for (int y = GROUND - RAVINE_DEPTH; y <= GROUND; y++) h.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        CompanionEntity c = rig(h);
        c.setFollowing(false);
        c.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.FOLLOW_RANGE).setBaseValue(FOLLOW_RANGE_RAVINE);
        BlockPos floor = h.absolutePos(new BlockPos(CENTER + RAVINE_EAST - 1, GROUND - RAVINE_DEPTH + 1, CENTER)), owner = h.absolutePos(new BlockPos(CENTER + PLAYER_FAR, GROUND - RAVINE_DEPTH, CENTER));
        c.teleportTo(floor.getX() + .5, floor.getY(), floor.getZ() + .5);
        h.getLevel().getPlayerByUUID(c.getOwnerId()).teleportTo(owner.getX() + .5, owner.getY(), owner.getZ() + .5);
        c.setItem(6, new ItemStack(Items.DIAMOND));
        h.assertTrue(c.startWork("give_items", "minecraft:diamond", 1).success(), "Hand-over not accepted: " + c.getLastTaskResult());
        long id = c.activeWorkId();
        h.succeedWhen(() -> {
            CompanionActionResult result = ended(h, c, id);
            h.assertTrue(result.success() && count(c, Items.DIAMOND) == 0, "He said «" + result.message() + "» in the ravine | " + report(c));
        });
    }

    /**
     * Review of the ravine: a place he cannot walk off is no pit when a drop leads off it. On a plateau of andesite nine by nine and six high, the
     * player on the ground east of it, a climb «out of the pit» stepped level towards him and laid a bridge of cobblestone into the air.
     */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT, skyAccess = true)
    public static void laysNoBridgeOffAPlateauToAPlayerBelow(GameTestHelper h) {
        mountain(h, false);
        for (int x = CENTER - PLATEAU; x <= CENTER + PLATEAU; x++) for (int z = CENTER - PLATEAU; z <= CENTER + PLATEAU; z++) for (int y = GROUND + 1; y <= GROUND + PLATEAU_HEIGHT; y++) h.setBlock(new BlockPos(x, y, z), Blocks.ANDESITE);
        CompanionEntity c = rig(h);
        c.setFollowing(false);
        BlockPos top = h.absolutePos(new BlockPos(CENTER, GROUND + PLATEAU_HEIGHT + 1, CENTER)), owner = h.absolutePos(new BlockPos(CENTER + PLAYER_BELOW_EAST, GROUND + 1, CENTER));
        c.teleportTo(top.getX() + .5, top.getY(), top.getZ() + .5);
        h.getLevel().getPlayerByUUID(c.getOwnerId()).teleportTo(owner.getX() + .5, owner.getY(), owner.getZ() + .5);
        c.setItem(6, new ItemStack(Items.DIAMOND));
        h.assertTrue(c.startWork("give_items", "minecraft:diamond", 1).success(), "Hand-over not accepted: " + c.getLastTaskResult());
        long id = c.activeWorkId();
        h.succeedWhen(() -> {
            CompanionActionResult result = ended(h, c, id);
            for (int x = CENTER + PLATEAU + 1; x < CENTER + PLAYER_BELOW_EAST; x++) for (int z = CENTER - 1; z <= CENTER + 1; z++) for (int y = GROUND + 2; y <= GROUND + PLATEAU_HEIGHT + 2; y++)
                h.assertTrue(h.getBlockState(new BlockPos(x, y, z)).isAir(), "A block laid in the air at " + x + "," + y + "," + z + " off the plateau; he said «" + result.message() + "» | " + report(c));
        });
    }

    /**
     * Review of the climb: cutting up to a player on the rim, a step east cut the block he stands on out from under him.
     * A hole nine deep in andesite with a roof over its lower part (no jumping and pillaring out), the player on the grass two blocks off its lip: the column of blocks under his feet is left whole, and the climb still gets out.
     */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT, skyAccess = true)
    public static void leavesTheBlockThePlayerStandsOnWhenCuttingUpToHim(GameTestHelper h) {
        CompanionEntity c = rimHole(h, 3, 0);
        BlockPos owner = h.absolutePos(new BlockPos(CENTER + 3, GROUND + 1, CENTER));
        long id = c.activeWorkId();
        h.onEachTick(() -> {
            for (int y = 1; y <= RIM_HOLE - 3; y++)
                h.assertTrue(!h.getLevel().getBlockState(owner.below(y)).isAir(), "The column under the player was dug out at " + owner.below(y).toShortString() + " | " + report(c));
        });
        h.succeedWhen(() -> {
            CompanionActionResult result = ended(h, c, id);
            h.assertTrue(result.success() && count(c, Items.DIAMOND) == 0, "He said «" + result.message() + "» in the hole | " + report(c));
        });
    }

    /** The same with the player in the air (a jump, a fall) over the rim: the blocks he will land on are as safe as the ones he stands on. */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT, skyAccess = true)
    public static void leavesTheGroundUnderAPlayerInTheAirWhenCuttingUpToHim(GameTestHelper h) {
        CompanionEntity c = rimHole(h, 3, 3);
        BlockPos ground = h.absolutePos(new BlockPos(CENTER + 3, GROUND, CENTER));
        long id = c.activeWorkId();
        h.onEachTick(() -> {
            for (int y = 0; y <= RIM_HOLE - 3; y++)
                h.assertTrue(!h.getLevel().getBlockState(ground.below(y)).isAir(), "The ground under the player in the air was dug out at " + ground.below(y).toShortString() + " | " + report(c));
        });
        h.succeedWhen(() -> ended(h, c, id));
    }

    /**
     * A player who walks onto the line of the stairs while they are being cut keeps his floor: the cells of the step under way were free when it
     * was planned. The player waits far off on the rim; as soon as the stairs have cut into the wall he steps onto the grass over the cell
     * just cut, where the rest of its step is still to be cut, and every block of the column under him stays.
     */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT, skyAccess = true)
    public static void leavesTheFloorOfAPlayerWhoWalksOntoTheLineOfTheStairs(GameTestHelper h) {
        CompanionEntity c = rimHole(h, 8, 0);
        long id = c.activeWorkId();
        var player = h.getLevel().getPlayerByUUID(c.getOwnerId());
        java.util.List<BlockPos> watched = new java.util.ArrayList<>();
        h.onEachTick(() -> {
            if (watched.isEmpty()) {
                int frontX = Integer.MIN_VALUE, frontZ = CENTER;
                for (int x = CENTER + 2; x <= CENTER + 8; x++) for (int z = CENTER - 4; z <= CENTER + 4; z++) for (int y = GROUND - RIM_HOLE + 1; y < GROUND; y++)
                    if (h.getBlockState(new BlockPos(x, y, z)).isAir() && x > frontX) { frontX = x; frontZ = z; }
                if (frontX == Integer.MIN_VALUE) return;
                BlockPos on = h.absolutePos(new BlockPos(frontX, GROUND + 1, frontZ));
                player.teleportTo(on.getX() + .5, on.getY(), on.getZ() + .5);
                for (int y = GROUND - RIM_HOLE + 1; y <= GROUND; y++) {
                    BlockPos cell = new BlockPos(frontX, y, frontZ);
                    if (!h.getBlockState(cell).isAir()) watched.add(cell);
                }
                return;
            }
            for (BlockPos cell : watched) h.assertTrue(!h.getBlockState(cell).isAir(), "A block of the column under the player who stepped onto the line was dug out at " + cell.toShortString() + " | " + report(c));
        });
        h.succeedWhen(() -> {
            StringBuilder dbg = new StringBuilder();
            for (int x = CENTER - 4; x <= CENTER + 9; x++) { for (int y = GROUND - RIM_HOLE + 1; y <= GROUND; y++) dbg.append(h.getBlockState(new BlockPos(x, y, CENTER)).isAir() ? '_' : '#'); dbg.append('/'); }
            h.assertTrue(!watched.isEmpty(), "The stairs never came near the rim " + dbg + " he at " + h.relativePos(c.blockPosition()).toShortString() + " player at " + h.relativePos(player.blockPosition()).toShortString() + " | " + report(c));
            ended(h, c, id);
        });
    }

    /**
     * Oleg on the floor of a hole nine deep in andesite with a roof over its lower part (no jumping and pillaring out), the player on the grass
     * {@code east} blocks off its middle and {@code lift} blocks above it, a diamond to give.
     */
    private static CompanionEntity rimHole(GameTestHelper h, int east, int lift) {
        mountain(h, false);
        for (int x = CENTER - 3; x <= CENTER + 9; x++) for (int z = CENTER - 4; z <= CENTER + 4; z++) for (int y = GROUND - RIM_HOLE; y < GROUND; y++) {
            BlockPos wall = new BlockPos(x, y, z);
            if (h.getBlockState(wall).is(Blocks.STONE) || h.getBlockState(wall).is(Blocks.DIRT)) h.setBlock(wall, Blocks.ANDESITE);
        }
        for (int x = CENTER - 1; x <= CENTER + 1; x++) for (int z = CENTER - 1; z <= CENTER + 1; z++) for (int y = GROUND - RIM_HOLE + 1; y <= GROUND; y++) h.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        for (int x = CENTER - 1; x <= CENTER + 1; x++) for (int z = CENTER - 1; z <= CENTER + 1; z++) h.setBlock(new BlockPos(x, GROUND - RIM_HOLE + 1 + ROOF_HEIGHT, z), Blocks.ANDESITE);
        CompanionEntity c = rig(h);
        c.setFollowing(false);
        BlockPos floor = h.absolutePos(new BlockPos(CENTER, GROUND - RIM_HOLE + 1, CENTER)), owner = h.absolutePos(new BlockPos(CENTER + east, GROUND + 1 + lift, CENTER));
        c.teleportTo(floor.getX() + .5, floor.getY(), floor.getZ() + .5);
        h.getLevel().getPlayerByUUID(c.getOwnerId()).teleportTo(owner.getX() + .5, owner.getY(), owner.getZ() + .5);
        c.setItem(6, new ItemStack(Items.DIAMOND));
        h.assertTrue(c.startWork("give_items", "minecraft:diamond", 1).success(), "Hand-over not accepted: " + c.getLastTaskResult());
        return c;
    }

    /**
     * Run void of seed 7 (01.12): with the diamond he stood in his own tunnel seven under the player, and the tunnel ran on into caves and a
     * mineshaft of hundreds of cells; no way led to the player, yet a roofed place that big read as open ground, no stairs were cut, and the
     * hand-over ended «Не могу к тебе пройти» until the goal gave up. A closed hall of thirty by twenty under the turf with a chest at its far west
     * end (a dungeon's), he at its east end, the player on the turf above and east of him: the stairs come up and the diamond is handed over.
     */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT, skyAccess = true)
    public static void cutsStairsUpToThePlayerOutOfALargeClosedCave(GameTestHelper h) {
        mountain(h, false);
        int floorY = GROUND - 11;
        for (int x = 4; x <= 33; x++) for (int z = 4; z <= 23; z++) for (int y = floorY; y <= floorY + 1; y++) h.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        h.setBlock(new BlockPos(4, floorY, 14), Blocks.CHEST);
        CompanionEntity c = rig(h);
        c.setFollowing(false);
        BlockPos in = h.absolutePos(new BlockPos(33, floorY, 14)), owner = h.absolutePos(new BlockPos(39, GROUND + 1, 14));
        c.teleportTo(in.getX() + .5, in.getY(), in.getZ() + .5);
        h.getLevel().getPlayerByUUID(c.getOwnerId()).teleportTo(owner.getX() + .5, owner.getY(), owner.getZ() + .5);
        c.setItem(6, new ItemStack(Items.DIAMOND));
        h.assertTrue(c.startWork("give_items", "minecraft:diamond", 1).success(), "Hand-over not accepted: " + c.getLastTaskResult());
        long id = c.activeWorkId();
        h.succeedWhen(() -> {
            CompanionActionResult result = ended(h, c, id);
            h.assertTrue(result.success() && count(c, Items.DIAMOND) == 0, "He said «" + result.message() + "» in the cave | " + report(c));
        });
    }

    /**
     * Review of the climb: a pocket sealed in a cliff face is no pit. A cell of three by three by three at the top of a mass of andesite nine
     * high, the player on the ground at its foot, lower than he is: no stairs out through the face and no bridge of cobblestone over the air, the hand-over ends
     * with «не могу пройти».
     */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT, skyAccess = true)
    public static void cutsNoStairsOutOfARoofedPocketToAPlayerBelow(GameTestHelper h) {
        mountain(h, false);
        for (int x = CENTER - 4; x <= CENTER + 4; x++) for (int z = CENTER - 4; z <= CENTER + 4; z++) for (int y = GROUND + 1; y <= GROUND + 9; y++) h.setBlock(new BlockPos(x, y, z), Blocks.ANDESITE);
        for (int x = CENTER - 1; x <= CENTER + 1; x++) for (int z = CENTER - 1; z <= CENTER + 1; z++) for (int y = GROUND + 4; y <= GROUND + 6; y++) h.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        CompanionEntity c = rig(h);
        c.setFollowing(false);
        c.setDigThrough(false); // pins the old self-rescue: the digging of a passage on the way is CompanionDigWayTests
        BlockPos in = h.absolutePos(new BlockPos(CENTER, GROUND + 4, CENTER)), owner = h.absolutePos(new BlockPos(CENTER + 7, GROUND + 1, CENTER));
        c.teleportTo(in.getX() + .5, in.getY(), in.getZ() + .5);
        h.getLevel().getPlayerByUUID(c.getOwnerId()).teleportTo(owner.getX() + .5, owner.getY(), owner.getZ() + .5);
        c.setItem(6, new ItemStack(Items.DIAMOND));
        h.assertTrue(c.startWork("give_items", "minecraft:diamond", 1).success(), "Hand-over not accepted: " + c.getLastTaskResult());
        long id = c.activeWorkId();
        h.succeedWhen(() -> {
            CompanionActionResult result = ended(h, c, id);
            h.assertTrue(!result.success(), "He gave it from a sealed pocket: «" + result.message() + "» | " + report(c));
            for (int x = CENTER - 6; x <= CENTER + 10; x++) for (int z = CENTER - 6; z <= CENTER + 6; z++) for (int y = GROUND + 1; y <= GROUND + 12; y++) {
                boolean mass = Math.abs(x - CENTER) <= 4 && Math.abs(z - CENTER) <= 4 && y <= GROUND + 9, pocket = Math.abs(x - CENTER) <= 1 && Math.abs(z - CENTER) <= 1 && y >= GROUND + 4 && y <= GROUND + 6;
                if (pocket) continue;
                h.assertTrue(mass != h.getBlockState(new BlockPos(x, y, z)).isAir(), "The cliff was cut or built on at " + x + "," + y + "," + z + "; he said «" + result.message() + "» | " + report(c));
            }
        });
    }

    /**
     * Review of the climb: two sealed chambers in the mountain, he in one, the player in the other at his own height with four blocks of rock
     * between: no stairs are cut through the rock to him, and nothing round the chambers is dug.
     */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT, skyAccess = true)
    public static void digsNoWallToAPlayerAtHisOwnHeightBehindRock(GameTestHelper h) {
        mountain(h, false);
        int floorY = GROUND - 8;
        // Andesite all round: the self-rescue cuts only stone, soil and deepslate, so what is dug here is dug by the stairs.
        for (int x = CENTER - 5; x <= CENTER + 10; x++) for (int z = CENTER - 3; z <= CENTER + 3; z++) for (int y = floorY - 1; y < GROUND; y++) h.setBlock(new BlockPos(x, y, z), Blocks.ANDESITE);
        for (int x = CENTER - 3; x <= CENTER; x++) for (int z = CENTER - 1; z <= CENTER + 1; z++) for (int y = floorY; y <= floorY + 2; y++) h.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        for (int x = CENTER + 5; x <= CENTER + 8; x++) for (int z = CENTER - 1; z <= CENTER + 1; z++) for (int y = floorY; y <= floorY + 2; y++) h.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        CompanionEntity c = rig(h);
        c.setFollowing(false);
        c.setDigThrough(false); // pins the old self-rescue: the digging of a passage on the way is CompanionDigWayTests
        BlockPos in = h.absolutePos(new BlockPos(CENTER - 1, floorY, CENTER)), owner = h.absolutePos(new BlockPos(CENTER + 6, floorY, CENTER));
        c.teleportTo(in.getX() + .5, in.getY(), in.getZ() + .5);
        h.getLevel().getPlayerByUUID(c.getOwnerId()).teleportTo(owner.getX() + .5, owner.getY(), owner.getZ() + .5);
        c.setItem(6, new ItemStack(Items.DIAMOND));
        h.assertTrue(c.startWork("give_items", "minecraft:diamond", 1).success(), "Hand-over not accepted: " + c.getLastTaskResult());
        long id = c.activeWorkId();
        h.succeedWhen(() -> {
            CompanionActionResult result = ended(h, c, id);
            h.assertTrue(!result.success(), "He gave it through the rock: «" + result.message() + "» | " + report(c));
            for (int x = CENTER - 5; x <= CENTER + 10; x++) for (int z = CENTER - 3; z <= CENTER + 3; z++) for (int y = floorY - 1; y <= GROUND + 1; y++) {
                boolean chamber = Math.abs(z - CENTER) <= 1 && y >= floorY && y <= floorY + 2 && (x >= CENTER - 3 && x <= CENTER || x >= CENTER + 5 && x <= CENTER + 8);
                if (y >= GROUND + 1 || chamber) continue;
                h.assertTrue(!h.getBlockState(new BlockPos(x, y, z)).isAir(), "Rock was dug at " + x + "," + y + "," + z + "; he said «" + result.message() + "» | " + report(c));
            }
        });
    }

    /**
     * Review of the climb: the gift is held back by number, not by kind. He has two stone pickaxes (one in the hand, one in the bag) and no other
     * tool, and is asked for one: he digs with the other, and the one is thrown.
     */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT, skyAccess = true)
    public static void digsWithTheSecondPickaxeWhenGivingOneOfTwo(GameTestHelper h) {
        CompanionEntity c = pit(h);
        c.setItem(1, ItemStack.EMPTY);
        h.assertTrue(c.startWork("give_items", "minecraft:stone_pickaxe", 1).success(), "Hand-over not accepted: " + c.getLastTaskResult());
        long id = c.activeWorkId();
        h.succeedWhen(() -> {
            CompanionActionResult result = ended(h, c, id);
            h.assertTrue(result.success() && thrown(h, c, Items.STONE_PICKAXE) >= 1, "He said «" + result.message() + "» | " + report(c));
        });
    }

    /** A pickaxe asked for is not worn down on the way: with no other he has nothing to cut with, and says so. */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT, skyAccess = true)
    public static void doesNotDigWithThePickaxeHeIsGiving(GameTestHelper h) {
        CompanionEntity c = pit(h);
        for (int slot = 0; slot < 6; slot++) c.setItem(slot, ItemStack.EMPTY);
        c.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        c.setItem(0, new ItemStack(Items.DIAMOND_PICKAXE));
        c.setItem(1, new ItemStack(Items.COBBLESTONE, 16));
        h.assertTrue(c.startWork("give_items", "minecraft:diamond_pickaxe", 1).success(), "Hand-over not accepted: " + c.getLastTaskResult());
        long id = c.activeWorkId();
        h.succeedWhen(() -> {
            CompanionActionResult result = ended(h, c, id);
            h.assertTrue(!result.success() && result.message().contains("нечем копать"), "He said «" + result.message() + "» | " + report(c));
            for (int slot = 0; slot < c.getContainerSize(); slot++)
                h.assertTrue(!c.getItem(slot).is(Items.DIAMOND_PICKAXE) || c.getItem(slot).getDamageValue() == 0, "The pickaxe he was giving is worn | " + report(c));
        });
    }

    /** Ticket 459, the same root out of a pit: no pickaxe, but cobblestone and logs in the bag. He makes one and cuts the stairs. */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT, skyAccess = true)
    public static void makesAPickaxeForTheStairsOutOfAPit(GameTestHelper h) {
        CompanionEntity c = withMaterials(h);
        h.assertTrue(c.startWork("come", "", 1).success(), "«Ко мне» not accepted: " + c.getLastTaskResult());
        long id = c.activeWorkId();
        h.succeedWhen(() -> {
            CompanionActionResult result = ended(h, c, id);
            h.assertTrue(result.success(), "He said «" + result.message() + "» in the pit | " + report(c));
            h.assertTrue(c.getBlockY() >= h.absolutePos(new BlockPos(0, GROUND + 1, 0)).getY(), "He came from below the surface | " + report(c));
            oneBenchInTheBag(h, c);
        });
    }

    /** «Стой» with the bench standing in the pit, then «ко мне» again: his own bench is no house, he takes it back and climbs out. */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT, skyAccess = true)
    public static void comesOutOfThePitAfterAStopWithHisBenchStanding(GameTestHelper h) {
        CompanionEntity c = withMaterials(h);
        h.assertTrue(c.startWork("come", "", 1).success(), "«Ко мне» not accepted: " + c.getLastTaskResult());
        long[] id = {c.activeWorkId()};
        int[] stopped = {-1};
        h.onEachTick(() -> {
            if (stopped[0] < 0 && benches(h) > 0) {
                var player = (net.minecraft.server.level.ServerPlayer) h.getLevel().getPlayerByUUID(c.getOwnerId());
                dev.aicompanion.entity.CompanionEvents.executeAction(player, "stop", "", 1);
                stopped[0] = (int) h.getTick();
            } else if (stopped[0] >= 0 && h.getTick() == stopped[0] + 40) {
                c.startWork("come", "", 1);
                id[0] = c.activeWorkId();
            }
        });
        h.succeedWhen(() -> {
            h.assertTrue(stopped[0] >= 0 && h.getTick() > stopped[0] + 40, "Not stopped with a bench standing yet");
            CompanionActionResult result = ended(h, c, id[0]);
            h.assertTrue(result.success(), "He said «" + result.message() + "» | " + report(c));
            h.assertTrue(c.getBlockY() >= h.absolutePos(new BlockPos(0, GROUND + 1, 0)).getY(), "He came from below the surface | " + report(c));
            oneBenchInTheBag(h, c);
        });
    }

    /** The world saved and loaded with the bench standing: it is still known as his, «ко мне» takes it back and climbs out. */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT, skyAccess = true)
    public static void comesOutOfThePitAfterALoadWithHisBenchStanding(GameTestHelper h) {
        CompanionEntity[] c = {withMaterials(h)};
        h.assertTrue(c[0].startWork("come", "", 1).success(), "«Ко мне» not accepted: " + c[0].getLastTaskResult());
        long[] id = {c[0].activeWorkId()};
        boolean[] loaded = {false};
        h.onEachTick(() -> {
            if (loaded[0] || benches(h) == 0) return;
            loaded[0] = true;
            var tag = c[0].saveWithoutId(new net.minecraft.nbt.CompoundTag());
            c[0].discard();
            var next = dev.aicompanion.AICompanionMod.COMPANION.get().create(h.getLevel());
            next.load(tag);
            h.getLevel().addFreshEntity(next);
            h.getLevel().getPlayerByUUID(next.getOwnerId()).getPersistentData().putUUID("aicompanion:canonical_companion", next.getUUID());
            c[0] = next;
            next.startWork("come", "", 1);
            id[0] = next.activeWorkId();
        });
        h.succeedWhen(() -> {
            h.assertTrue(loaded[0], "No bench standing yet");
            CompanionActionResult result = ended(h, c[0], id[0]);
            h.assertTrue(result.success(), "He said «" + result.message() + "» | " + report(c[0]));
            h.assertTrue(c[0].getBlockY() >= h.absolutePos(new BlockPos(0, GROUND + 1, 0)).getY(), "He came from below the surface | " + report(c[0]));
            oneBenchInTheBag(h, c[0]);
        });
    }

    /** The stone he is bringing is not made into a pickaxe. */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT, skyAccess = true)
    public static void makesNoPickaxeOfTheStoneHeIsBringing(GameTestHelper h) {
        CompanionEntity c = withMaterials(h);
        h.assertTrue(c.startWork("give_items", "minecraft:cobblestone", 32).success(), "Hand-over not accepted: " + c.getLastTaskResult());
        long id = c.activeWorkId();
        h.succeedWhen(() -> {
            CompanionActionResult result = ended(h, c, id);
            h.assertTrue(!result.success(), "He said «" + result.message() + "» | " + report(c));
            h.assertTrue(count(c, Items.COBBLESTONE) == 32 && count(c, Items.STONE_PICKAXE) == 0, "Spent: " + report(c));
        });
    }

    /** Asked for every stone pickaxe, the new one is his to give too: one is made, not one after another. */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT, skyAccess = true)
    public static void makesOnePickaxeOnlyWhenTheNewOneIsAskedForToo(GameTestHelper h) {
        CompanionEntity c = withMaterials(h);
        c.setItem(2, new ItemStack(Items.STONE_PICKAXE));
        h.assertTrue(c.startWork("give_items", "minecraft:stone_pickaxe", 16).success(), "Hand-over not accepted: " + c.getLastTaskResult());
        long id = c.activeWorkId();
        h.succeedWhen(() -> {
            CompanionActionResult result = ended(h, c, id);
            h.assertTrue(count(c, Items.STONE_PICKAXE) == 2, "He said «" + result.message() + "» | " + report(c));
        });
    }

    /** In the pit with cobblestone and logs and no pickaxe. */
    private static CompanionEntity withMaterials(GameTestHelper h) {
        CompanionEntity c = pit(h);
        for (int slot = 0; slot < 6; slot++) c.setItem(slot, ItemStack.EMPTY);
        c.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        c.setItem(0, new ItemStack(Items.COBBLESTONE, 32));
        c.setItem(1, new ItemStack(Items.OAK_LOG, 4));
        return c;
    }

    private static int benches(GameTestHelper h) {
        int n = 0;
        for (int x = CENTER - 4; x <= CENTER + PLAYER_EAST + 2; x++) for (int z = CENTER - 4; z <= CENTER + 4; z++) for (int y = GROUND - PIT_DEPTH; y <= GROUND + 3; y++)
            if (h.getBlockState(new BlockPos(x, y, z)).is(Blocks.CRAFTING_TABLE)) n++;
        return n;
    }

    private static void oneBenchInTheBag(GameTestHelper h, CompanionEntity c) {
        h.assertTrue(benches(h) == 0 && count(c, Items.CRAFTING_TABLE) == 1, benches(h) + " benches standing | " + report(c));
    }

    /** The stone held back mid-column falls where it was cut when the order is stopped, and no more is held. */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT, skyAccess = true)
    public static void letsTheHeldStoneFallWhenTheOrderIsStopped(GameTestHelper h) {
        CompanionEntity c = pit(h);
        c.setItem(4, new ItemStack(Items.COBBLESTONE, 8));
        c.setItem(5, ItemStack.EMPTY);
        c.setItem(6, new ItemStack(Items.DIAMOND));
        h.assertTrue(c.startWork("give_items", "minecraft:diamond", 1).success(), "Hand-over not accepted: " + c.getLastTaskResult());
        int[] held = {0, 0, 0}; // the stone held when he was stopped, the cobblestone in his bag then, the tick
        h.onEachTick(() -> {
            if (held[0] > 0) return;
            var tag = new net.minecraft.nbt.CompoundTag();
            c.saveWithoutId(tag);
            if (!tag.contains(dev.aicompanion.entity.CompanionMineSite.HELD_KEY)) return;
            for (var entry : tag.getList(dev.aicompanion.entity.CompanionMineSite.HELD_KEY, 10))
                for (var drop : ((net.minecraft.nbt.CompoundTag) entry).getList("Drops", 10)) held[0] += ((net.minecraft.nbt.CompoundTag) drop).getInt("Count");
            held[1] = count(c, Items.ANDESITE);
            held[2] = (int) h.getTick();
            c.setFollowing(false);
        });
        h.succeedWhen(() -> {
            h.assertTrue(held[0] > 0 && h.getTick() > held[2] + 60, "No stone was held back, or not yet long enough | " + report(c));
            var tag = new net.minecraft.nbt.CompoundTag();
            c.saveWithoutId(tag);
            h.assertTrue(!tag.contains(dev.aicompanion.entity.CompanionMineSite.HELD_KEY), "The stone is still held after the order was stopped | " + report(c));
            int lying = 0;
            for (var item : h.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, c.getBoundingBox().inflate(12))) if (item.getItem().is(Items.ANDESITE)) lying += item.getItem().getCount();
            h.assertTrue(lying == held[0], held[0] + " stones were held, " + lying + " lie where they were cut; bag " + held[1] + " then, " + count(c, Items.ANDESITE) + " now | " + report(c));
            h.assertTrue(count(c, Items.ANDESITE) == held[1], "He picked the stone up again after the stop: " + held[1] + " in the bag then, " + count(c, Items.ANDESITE) + " now | " + report(c));
        });
    }

    /** An ore the pickaxe in the bag cannot take shuts that side of the stairs, not the whole climb: he is in a well one block wide whose east wall is diamond ore (the first step east is in it), and he has only a stone pickaxe. */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT, skyAccess = true)
    public static void goesRoundAnOreHeCannotMine(GameTestHelper h) {
        CompanionEntity c = pit(h);
        // A well one block wide: every first step goes into the wall, and the east one into diamond ore.
        for (int x = CENTER - 1; x <= CENTER + 1; x++) for (int z = CENTER - 1; z <= CENTER + 1; z++) for (int y = GROUND - PIT_DEPTH + 1; y <= GROUND; y++)
            if (x != CENTER || z != CENTER) h.setBlock(new BlockPos(x, y, z), x == CENTER + 1 && z == CENTER && y < GROUND ? Blocks.DIAMOND_ORE : Blocks.ANDESITE);
        c.setItem(1, ItemStack.EMPTY);
        c.setItem(6, new ItemStack(Items.DIAMOND));
        h.assertTrue(c.startWork("give_items", "minecraft:diamond", 1).success(), "Hand-over not accepted: " + c.getLastTaskResult());
        long id = c.activeWorkId();
        h.succeedWhen(() -> {
            CompanionActionResult result = ended(h, c, id);
            h.assertTrue(result.success() && count(c, Items.DIAMOND) == 0, "He said «" + result.message() + "» at the ore | " + report(c));
        });
    }

    /** In the open there is no pit: the player on a pillar of eight blocks on level ground (too high to jump up to) gets no stairs and no bridge of cobblestone. */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT, skyAccess = true)
    public static void cutsNoStairsToAPlayerOnAPillarInTheOpen(GameTestHelper h) {
        mountain(h, false);
        for (int y = GROUND + 1; y <= GROUND + 8; y++) h.setBlock(new BlockPos(CENTER + 6, y, CENTER), Blocks.ANDESITE);
        noStairsInTheOpen(h, new BlockPos(CENTER + 6, GROUND + 9, CENTER));
    }

    /**
     * The same where blocks change all the time (pistons at work, somebody digging; with other scenes beside this one it was their work): each change
     * makes old what the searches found, and «no way» was not told in the three seconds after which the self-rescue piles cobblestone up to the player.
     */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT, skyAccess = true)
    public static void laysNothingUpToAPlayerOnAPillarWhereBlocksChangeAllTheTime(GameTestHelper h) {
        h.onEachTick(() -> h.setBlock(new BlockPos(2, GROUND + 1, 2), h.getTick() % 2 == 0 ? Blocks.STONE : Blocks.AIR));
        cutsNoStairsToAPlayerOnAPillarInTheOpen(h);
    }

    /** The same with the player in the air over the ground: nothing is laid up to him. */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT, skyAccess = true)
    public static void cutsNoStairsToAFlyingPlayerInTheOpen(GameTestHelper h) {
        mountain(h, false);
        noStairsInTheOpen(h, new BlockPos(CENTER + 4, GROUND + 12, CENTER));
    }

    /** Oleg on level ground, the player at {@code spot} out of reach above: the hand-over ends with no block laid in the air round him. */
    private static void noStairsInTheOpen(GameTestHelper h, BlockPos spot) {
        CompanionEntity c = rig(h);
        c.setFollowing(false);
        // The world clock runs on through a shard, so the test may fall at night: a bag of torches then lights the open ground round him, and a torch is a block laid.
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(Items.TORCH)) c.setItem(slot, ItemStack.EMPTY);
        BlockPos at = h.absolutePos(spot);
        h.getLevel().getPlayerByUUID(c.getOwnerId()).teleportTo(at.getX() + .5, at.getY(), at.getZ() + .5);
        c.setItem(6, new ItemStack(Items.DIAMOND));
        h.assertTrue(c.startWork("give_items", "minecraft:diamond", 1).success(), "Hand-over not accepted: " + c.getLastTaskResult());
        long id = c.activeWorkId();
        h.succeedWhen(() -> {
            CompanionActionResult result = ended(h, c, id);
            for (int x = CENTER - 3; x <= CENTER + 8; x++) for (int z = CENTER - 3; z <= CENTER + 3; z++) for (int y = GROUND + 1; y <= GROUND + 13; y++) {
                boolean pillar = x == CENTER + 6 && z == CENTER && y <= GROUND + 8 && spot.getY() == GROUND + 9;
                h.assertTrue(pillar || h.getBlockState(new BlockPos(x, y, z)).isAir(), "A block laid in the open at " + x + "," + y + "," + z + "; he said «" + result.message() + "» | " + report(c));
            }
        });
    }

    /**
     * Review of the climb (round 3): a room of a player's making is no pit. Oleg in a room of andesite under a roof of slabs (the light goes through
     * a slab, a body does not), the player outside at the same height behind the wall: no wall is dug, no floor is laid. The player set the room
     * down himself, as the game tells it: with «Пробивать проход» on, his building is no natural ground to dig a way through (ticket 13).
     */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT, skyAccess = true)
    public static void digsNothingOutOfARoomWithASlabRoofToAPlayerBesideIt(GameTestHelper h) {
        mountain(h, false);
        java.util.List<BlockPos> room = new java.util.ArrayList<>();
        for (int x = CENTER - 2; x <= CENTER + 2; x++) for (int z = CENTER - 2; z <= CENTER + 2; z++) {
            boolean wall = Math.abs(x - CENTER) == 2 || Math.abs(z - CENTER) == 2;
            for (int y = GROUND + 1; y <= GROUND + 3; y++) if (wall) { h.setBlock(new BlockPos(x, y, z), Blocks.ANDESITE); room.add(new BlockPos(x, y, z)); }
            h.setBlock(new BlockPos(x, GROUND + 4, z), Blocks.OAK_SLAB);
            room.add(new BlockPos(x, GROUND + 4, z));
        }
        CompanionEntity c = rig(h);
        c.setFollowing(false);
        var player = (net.minecraft.server.level.ServerPlayer) h.getLevel().getPlayerByUUID(c.getOwnerId());
        for (BlockPos cell : room) net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.level.BlockEvent.EntityPlaceEvent(
                net.neoforged.neoforge.common.util.BlockSnapshot.create(h.getLevel().dimension(), h.getLevel(), h.absolutePos(cell)), Blocks.ANDESITE.defaultBlockState(), player));
        c.setItem(4, ItemStack.EMPTY);
        c.setItem(5, ItemStack.EMPTY);
        givesNothingAndChangesNothing(h, c, new BlockPos(CENTER, GROUND + 1, CENTER), new BlockPos(CENTER + 5, GROUND + 1, CENTER), new BlockPos(CENTER - 6, GROUND - 9, CENTER - 6), new BlockPos(CENTER + 10, GROUND + 6, CENTER + 6));
    }

    /**
     * Review of the climb (round 3): a cave under a skylight is no pit. Two chambers in the rock at one height, he in one under a hole of one block
     * to the surface, the player in the other behind four blocks of rock: the sky over him is no wall round him, and nothing is dug.
     */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT, skyAccess = true)
    public static void digsNothingInACaveWithASkylightToAPlayerBehindRock(GameTestHelper h) {
        mountain(h, false);
        int floorY = GROUND - 5;
        for (int x = CENTER - 5; x <= CENTER + 10; x++) for (int z = CENTER - 3; z <= CENTER + 3; z++) for (int y = floorY - 1; y < GROUND; y++) h.setBlock(new BlockPos(x, y, z), Blocks.ANDESITE);
        for (int x = CENTER - 3; x <= CENTER; x++) for (int z = CENTER - 1; z <= CENTER + 1; z++) for (int y = floorY; y <= floorY + 2; y++) h.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        for (int x = CENTER + 5; x <= CENTER + 8; x++) for (int z = CENTER - 1; z <= CENTER + 1; z++) for (int y = floorY; y <= floorY + 2; y++) h.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        for (int y = floorY + 3; y <= GROUND; y++) h.setBlock(new BlockPos(CENTER - 2, y, CENTER), Blocks.AIR);
        CompanionEntity c = rig(h);
        c.setFollowing(false);
        c.setDigThrough(false); // pins the old self-rescue: the digging of a passage on the way is CompanionDigWayTests
        c.setItem(4, ItemStack.EMPTY);
        c.setItem(5, ItemStack.EMPTY);
        givesNothingAndChangesNothing(h, c, new BlockPos(CENTER - 2, floorY, CENTER), new BlockPos(CENTER + 6, floorY, CENTER), new BlockPos(CENTER - 6, GROUND - 9, CENTER - 6), new BlockPos(CENTER + 10, GROUND + 1, CENTER + 6));
    }

    /** Oleg at {@code in}, the player at {@code owner}, a diamond to give: the hand-over fails, and not one block of the box from {@code min} to {@code max} is changed (a torch lit in the dark is no dig). */
    private static void givesNothingAndChangesNothing(GameTestHelper h, CompanionEntity c, BlockPos in, BlockPos owner, BlockPos min, BlockPos max) {
        BlockPos inside = h.absolutePos(in), outside = h.absolutePos(owner);
        c.teleportTo(inside.getX() + .5, inside.getY(), inside.getZ() + .5);
        h.getLevel().getPlayerByUUID(c.getOwnerId()).teleportTo(outside.getX() + .5, outside.getY(), outside.getZ() + .5);
        c.setItem(6, new ItemStack(Items.DIAMOND));
        java.util.Map<BlockPos, net.minecraft.world.level.block.state.BlockState> before = new java.util.HashMap<>();
        for (int x = min.getX(); x <= max.getX(); x++) for (int z = min.getZ(); z <= max.getZ(); z++) for (int y = min.getY(); y <= max.getY(); y++) {
            BlockPos cell = new BlockPos(x, y, z);
            before.put(cell, h.getBlockState(cell));
        }
        h.assertTrue(c.startWork("give_items", "minecraft:diamond", 1).success(), "Hand-over not accepted: " + c.getLastTaskResult());
        long id = c.activeWorkId();
        h.succeedWhen(() -> {
            CompanionActionResult result = ended(h, c, id);
            h.assertTrue(!result.success(), "He gave it from where he was shut in: «" + result.message() + "» | " + report(c));
            before.forEach((cell, state) -> h.assertTrue(h.getBlockState(cell).equals(state) || h.getBlockState(cell).is(Blocks.TORCH) || h.getBlockState(cell).is(Blocks.WALL_TORCH),
                    "A block was dug or laid at " + cell.toShortString() + " (" + state + " became " + h.getBlockState(cell) + "); he said «" + result.message() + "» | " + report(c)));
        });
    }

    /** The rock under the turf is andesite from the depth of the chambers up: the self-rescue digs only stone, soil and deepslate, so what is dug is dug by the stairs. */
    private static void andesite(GameTestHelper h) {
        for (int x = CENTER - 12; x <= CENTER + 14; x++) for (int z = CENTER - 8; z <= CENTER + 8; z++) for (int y = GROUND - 9; y < GROUND; y++) h.setBlock(new BlockPos(x, y, z), Blocks.ANDESITE);
    }

    /**
     * Review of the climb: what a player built stands over natural ground too. Oleg in a closed chamber of the rock beside and six blocks under a hut
     * whose floor is plain turf (seven by seven outside, walls and roof of planks, no door), the player in it: stairs cut east and up from the chamber would
     * come out in the middle of the room, and none is cut up through the floor (a step with a building close by is shut, so the staircase stays under the
     * rock or comes up outside). The hand-over ends with «не могу пройти», and not a block of the hut or its floor is changed.
     */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT, skyAccess = true)
    public static void cutsNoStairsUpThroughTheFloorOfAHutToAPlayerInIt(GameTestHelper h) {
        mountain(h, false);
        andesite(h);
        int floorY = GROUND - 6;
        for (int x = CENTER - 6; x <= CENTER - 4; x++) for (int z = CENTER - 1; z <= CENTER + 1; z++) for (int y = floorY; y <= floorY + 2; y++) h.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        for (int x = CENTER - 3; x <= CENTER + 3; x++) for (int z = CENTER - 3; z <= CENTER + 3; z++) {
            boolean wall = Math.abs(x - CENTER) == 3 || Math.abs(z - CENTER) == 3;
            for (int y = GROUND + 1; y <= GROUND + 3; y++) if (wall) h.setBlock(new BlockPos(x, y, z), Blocks.OAK_PLANKS);
            h.setBlock(new BlockPos(x, GROUND + 4, z), Blocks.OAK_PLANKS);
        }
        CompanionEntity c = rig(h);
        c.setFollowing(false);
        givesNothingAndChangesNothing(h, c, new BlockPos(CENTER - 5, floorY, CENTER), new BlockPos(CENTER + 1, GROUND + 1, CENTER),
                new BlockPos(CENTER - 3, GROUND, CENTER - 3), new BlockPos(CENTER + 3, GROUND + 5, CENTER + 3));
    }

    /**
     * Review of the climb: a chest in the chamber he is shut in makes it a place of a player's making wherever he stands in it. A chamber of eight by three
     * seven blocks under the turf, the chest at its west end, he at the east end, the player on the turf above and east of him: nothing is cut, not a block of it changes.
     */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT, skyAccess = true)
    public static void cutsNoStairsOutOfAChamberWithAChestToAPlayerAbove(GameTestHelper h) {
        mountain(h, false);
        andesite(h);
        int floorY = GROUND - 6;
        for (int x = CENTER - 5; x <= CENTER + 2; x++) for (int z = CENTER - 1; z <= CENTER + 1; z++) for (int y = floorY; y <= floorY + 2; y++) h.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        h.setBlock(new BlockPos(CENTER - 5, floorY, CENTER), Blocks.CHEST);
        h.setBlock(new BlockPos(CENTER - 5, floorY + 1, CENTER - 1), Blocks.OAK_PLANKS);
        CompanionEntity c = rig(h);
        c.setFollowing(false);
        givesNothingAndChangesNothing(h, c, new BlockPos(CENTER + 2, floorY, CENTER), new BlockPos(CENTER + 8, GROUND + 1, CENTER), new BlockPos(CENTER - 6, GROUND - 9, CENTER - 6), new BlockPos(CENTER + 10, GROUND + 1, CENTER + 6));
    }

    /**
     * Review of the climb: what he is handing over is not what he lays under the steps. Water in the first cells of the stairs, twenty cobblestones to
     * give and dirt in the bag: the water is shut in with dirt, every cobblestone goes to the player.
     */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT, skyAccess = true)
    public static void sealsWithDirtAndGivesAllTheCobblestone(GameTestHelper h) {
        CompanionEntity c = pit(h);
        c.setItem(4, new ItemStack(Items.COBBLESTONE, 20));
        c.setItem(5, new ItemStack(Items.DIRT, 64));
        for (int z = CENTER - 1; z <= CENTER + 1; z++) for (int y = GROUND - PIT_DEPTH + 1; y < GROUND - PIT_DEPTH + 4; y++) h.setBlock(new BlockPos(CENTER + 2, y, z), Blocks.WATER);
        h.assertTrue(c.startWork("give_items", "minecraft:cobblestone", 20).success(), "Hand-over not accepted: " + c.getLastTaskResult());
        long id = c.activeWorkId();
        h.succeedWhen(() -> {
            CompanionActionResult result = ended(h, c, id);
            h.assertTrue(result.success() && thrown(h, c, Items.COBBLESTONE) >= 20, "He gave " + thrown(h, c, Items.COBBLESTONE) + " of 20 cobblestones, said «" + result.message() + "» | " + report(c));
            for (int z = CENTER - 1; z <= CENTER + 1; z++) for (int y = GROUND - PIT_DEPTH + 1; y < GROUND - PIT_DEPTH + 4; y++)
                h.assertTrue(!h.getBlockState(new BlockPos(CENTER + 2, y, z)).is(Blocks.COBBLESTONE), "Cobblestone he was giving was laid at " + y + "," + z + " | " + report(c));
        });
    }

    /**
     * Review of the climb: with no block to lay, a side that needs a floor is given up like any other, and the climb goes on from the wall. The pit
     * of three by three, nothing in the bag but the pickaxes, the player in the air straight over it (he stays in its middle): every step up from the middle lies
     * over the pit's own air, and only the rock cut at its wall gives him blocks for a floor.
     */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT, skyAccess = true)
    public static void climbsOutOfAWidePitWithNoBlockToLayAFloor(GameTestHelper h) {
        CompanionEntity c = pit(h);
        c.setItem(4, ItemStack.EMPTY);
        c.setItem(5, ItemStack.EMPTY);
        BlockPos above = h.absolutePos(new BlockPos(CENTER, GROUND + 1, CENTER));
        h.getLevel().getPlayerByUUID(c.getOwnerId()).teleportTo(above.getX() + .5, above.getY(), above.getZ() + .5);
        c.setItem(6, new ItemStack(Items.DIAMOND));
        h.assertTrue(c.startWork("give_items", "minecraft:diamond", 1).success(), "Hand-over not accepted: " + c.getLastTaskResult());
        long id = c.activeWorkId();
        h.succeedWhen(() -> {
            CompanionActionResult result = ended(h, c, id);
            h.assertTrue(result.success() && count(c, Items.DIAMOND) == 0, "He said «" + result.message() + "» in the pit | " + report(c));
        });
    }

    /**
     * Review of the climb: a block a player puts into the cell of the step under way shuts that side. A well one block wide; when the first
     * cell of the east step is cut, planks are set in the cell over it, and they stay (a block of a player's close by shuts every side of the well, so the order ends).
     */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT, skyAccess = true)
    public static void leavesABlockPutIntoTheCellOfTheStepUnderWay(GameTestHelper h) {
        CompanionEntity c = pit(h);
        for (int x = CENTER - 1; x <= CENTER + 1; x++) for (int z = CENTER - 1; z <= CENTER + 1; z++) for (int y = GROUND - PIT_DEPTH + 1; y <= GROUND; y++)
            if (x != CENTER || z != CENTER) h.setBlock(new BlockPos(x, y, z), Blocks.ANDESITE);
        c.setItem(6, new ItemStack(Items.DIAMOND));
        h.assertTrue(c.startWork("give_items", "minecraft:diamond", 1).success(), "Hand-over not accepted: " + c.getLastTaskResult());
        long id = c.activeWorkId();
        BlockPos[] over = {null};
        h.onEachTick(() -> {
            // The self-rescue may have pillared him up first: the first cell cut in the east wall, wherever it is, and the planks go into the cell over it.
            for (int y = GROUND - PIT_DEPTH + 2; over[0] == null && y < GROUND - 1; y++) {
                if (h.getBlockState(new BlockPos(CENTER + 1, y, CENTER)).isAir() && h.getBlockState(new BlockPos(CENTER + 1, y + 1, CENTER)).is(Blocks.ANDESITE)) {
                    over[0] = new BlockPos(CENTER + 1, y + 1, CENTER);
                    h.setBlock(over[0], Blocks.OAK_PLANKS);
                }
            }
            h.assertTrue(over[0] == null || h.getBlockState(over[0]).is(Blocks.OAK_PLANKS), "The planks put into the cell of the step were cut | " + report(c));
        });
        h.succeedWhen(() -> {
            h.assertTrue(over[0] != null, "The east step was never cut | " + report(c));
            ended(h, c, id);
        });
    }

    /** What reached the player of an item: in his bag, or lying thrown at his feet. */
    private static int thrown(GameTestHelper h, CompanionEntity c, net.minecraft.world.item.Item item) {
        var player = h.getLevel().getPlayerByUUID(c.getOwnerId());
        int count = player.getInventory().countItem(item);
        for (var entity : h.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, player.getBoundingBox().inflate(16))) if (entity.getItem().is(item)) count += entity.getItem().getCount();
        return count;
    }

    /** Oleg on the floor of a pit cut into the middle of the mountain, the owner on the surface east of it; the bag of the other mine tests holds the pickaxes and the stone. */
    private static CompanionEntity pit(GameTestHelper h) {
        mountain(h, false);
        for (int x = CENTER - 3; x <= CENTER + PLAYER_EAST + 1; x++) for (int z = CENTER - 4; z <= CENTER + 4; z++) for (int y = GROUND - PIT_DEPTH; y < GROUND; y++) {
            BlockPos wall = new BlockPos(x, y, z);
            if (h.getBlockState(wall).is(Blocks.STONE) || h.getBlockState(wall).is(Blocks.DIRT)) h.setBlock(wall, Blocks.ANDESITE);
        }
        for (int x = CENTER - 1; x <= CENTER + 1; x++) for (int z = CENTER - 1; z <= CENTER + 1; z++) for (int y = GROUND - PIT_DEPTH + 1; y <= GROUND; y++) h.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        for (int x = CENTER - 1; x <= CENTER + 1; x++) for (int z = CENTER - 1; z <= CENTER + 1; z++) h.setBlock(new BlockPos(x, GROUND - PIT_DEPTH + 1 + ROOF_HEIGHT, z), Blocks.ANDESITE);
        CompanionEntity c = rig(h);
        c.setFollowing(false);
        BlockPos floor = h.absolutePos(new BlockPos(CENTER, GROUND - PIT_DEPTH + 1, CENTER)), owner = h.absolutePos(new BlockPos(CENTER + PLAYER_EAST, GROUND + 1, CENTER));
        c.teleportTo(floor.getX() + .5, floor.getY(), floor.getZ() + .5);
        h.getLevel().getPlayerByUUID(c.getOwnerId()).teleportTo(owner.getX() + .5, owner.getY(), owner.getZ() + .5);
        return c;
    }
}
