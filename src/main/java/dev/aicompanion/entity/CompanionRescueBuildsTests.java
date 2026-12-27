package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.HashMap;
import java.util.Map;

/**
 * The self-rescue by the player's home (ticket 191, 39): with no way to the player it dug the floor under itself, the walls and the roof of his
 * base. Arena of 32 by 32: rock up to y 10, its surface walked at 11; Oleg at x 8, the player ten blocks or more east of him, a chest the player set down
 * on the rock makes a home of the place (CompanionPlayerBuilds).
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionRescueBuildsTests {
    private static final int GROUND = 11, WATCH = 700, OUT = 1600;

    private CompanionRescueBuildsTests() { }

    /** A closed room of stone the player laid himself, he outside at the same height. */
    @GameTest(template = "tall_tree", timeoutTicks = WATCH + 100, skyAccess = true)
    public static void aRoomOfThePlayersStoneStaysWhole(GameTestHelper h) {
        rock(h);
        room(h, 6, 10, 13, 17, Blocks.STONE.defaultBlockState());
        CompanionEntity c = oleg(h, new BlockPos(8, GROUND, 15), new BlockPos(18, GROUND, 15));
        for (BlockPos cell : BlockPos.betweenClosed(6, GROUND - 1, 13, 10, GROUND + 3, 17)) if (h.getBlockState(cell).is(Blocks.STONE)) places(h, c, cell);
        nothingDug(h, c);
    }

    /** Walled in by the player's stone in a cell of one block, he far off and higher: a real pit, but nothing in it to dig. He waits, unhurt. */
    @GameTest(template = "tall_tree", timeoutTicks = WATCH + 100, skyAccess = true)
    public static void walledInByThePlayersStoneHeWaits(GameTestHelper h) {
        rock(h);
        room(h, 7, 9, 14, 16, Blocks.STONE.defaultBlockState());
        h.setBlock(new BlockPos(28, GROUND + 3, 15), Blocks.BEDROCK);
        CompanionEntity c = oleg(h, new BlockPos(8, GROUND, 15), new BlockPos(28, GROUND + 4, 15));
        for (BlockPos cell : BlockPos.betweenClosed(7, GROUND - 1, 14, 9, GROUND + 3, 16)) if (h.getBlockState(cell).is(Blocks.STONE)) places(h, c, cell);
        nothingDug(h, c);
    }

    /** A hut of leaves the player set (they never wither), from before the mod kept a record of his blocks. */
    @GameTest(template = "tall_tree", timeoutTicks = WATCH + 100, skyAccess = true)
    public static void aHutOfThePlayersLeavesStaysWhole(GameTestHelper h) {
        rock(h);
        room(h, 6, 10, 13, 17, Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true));
        nothingDug(h, oleg(h, new BlockPos(8, GROUND, 15), new BlockPos(18, GROUND, 15)));
    }

    /** A cellar cut into the rock under the home, he in it, the player in another one at the same height behind eight blocks of rock. */
    @GameTest(template = "tall_tree", timeoutTicks = WATCH + 100, skyAccess = true)
    public static void theRockOfADugInBaseStaysWhole(GameTestHelper h) {
        rock(h);
        cellar(h);
        box(h, 19, 5, 14, 21, 7, 16, Blocks.AIR);
        CompanionEntity c = oleg(h, new BlockPos(8, 5, 15), new BlockPos(20, 5, 15));
        home(h, c);
        nothingDug(h, c);
    }

    /** The same cellar, the player up on the rock: a room with his things in it is no pit, and no steps are cut out of it. */
    @GameTest(template = "tall_tree", timeoutTicks = WATCH + 100, skyAccess = true)
    public static void noStepsAreCutOutOfTheCellarOfTheHome(GameTestHelper h) {
        rock(h);
        cellar(h);
        h.setBlock(new BlockPos(6, 5, 17), Blocks.CRAFTING_TABLE);
        CompanionEntity c = oleg(h, new BlockPos(8, 5, 15), new BlockPos(20, GROUND, 15));
        home(h, c);
        nothingDug(h, c);
    }

    /** A passage of the home a block wide, its iron door shut before him, the player a floor higher: rock on three sides of him, and no pit all the same. */
    @GameTest(template = "tall_tree", timeoutTicks = WATCH + 100, skyAccess = true)
    public static void behindTheIronDoorOfTheHomeHeWaits(GameTestHelper h) {
        rock(h);
        box(h, 5, 5, 15, 12, 6, 15, Blocks.AIR);
        BlockState door = Blocks.IRON_DOOR.defaultBlockState().setValue(net.minecraft.world.level.block.DoorBlock.FACING, net.minecraft.core.Direction.EAST);
        h.setBlock(new BlockPos(9, 5, 15), door);
        h.setBlock(new BlockPos(9, 6, 15), door.setValue(net.minecraft.world.level.block.DoorBlock.HALF, net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER));
        CompanionEntity c = oleg(h, new BlockPos(8, 5, 15), new BlockPos(18, GROUND, 15));
        home(h, c);
        nothingDug(h, c);
    }

    /** The player in a deep cell under his cellar: its roof of earth, the floor under Oleg's feet, is not dug down to him. */
    @GameTest(template = "tall_tree", timeoutTicks = WATCH + 100, skyAccess = true)
    public static void theEarthOverThePlayersCellarStays(GameTestHelper h) {
        rock(h);
        box(h, 6, 8, 14, 20, 9, 16, Blocks.AIR);
        box(h, 6, 10, 14, 20, 10, 16, Blocks.DIRT);
        box(h, 17, 2, 14, 19, 4, 16, Blocks.AIR);
        CompanionEntity c = oleg(h, new BlockPos(8, GROUND, 15), new BlockPos(18, 2, 15));
        home(h, c);
        nothingDug(h, c);
    }

    /** A natural hole a block wide and four deep, ten blocks from the chest: he digs his way out of it as anywhere. */
    @GameTest(template = "tall_tree", timeoutTicks = OUT, skyAccess = true)
    public static void outOfAPitByTheHomeHeStillDigs(GameTestHelper h) {
        rock(h);
        box(h, 8, 7, 15, 8, 10, 15, Blocks.AIR);
        getsOut(h, oleg(h, new BlockPos(8, 7, 15), new BlockPos(18, GROUND, 15)));
    }

    /** The same three by three: no wall at his sides where he stands, and nothing in his bag to stack up. */
    @GameTest(template = "tall_tree", timeoutTicks = OUT, skyAccess = true)
    public static void outOfAWidePitByTheHomeHeStillDigs(GameTestHelper h) {
        rock(h);
        box(h, 7, 7, 14, 9, 10, 16, Blocks.AIR);
        getsOut(h, oleg(h, new BlockPos(8, 7, 15), new BlockPos(18, GROUND, 15)));
    }

    /** Nine deep, the home up on a tower: its bottom lies under the land of the home, the way up goes into it. */
    @GameTest(template = "tall_tree", timeoutTicks = OUT, skyAccess = true)
    public static void outOfAPitDeeperThanTheLandOfTheHome(GameTestHelper h) {
        rock(h);
        box(h, 7, 2, 14, 9, 10, 16, Blocks.AIR);
        CompanionEntity c = oleg(h, new BlockPos(8, 2, 15), new BlockPos(18, GROUND, 15));
        BlockPos chest = new BlockPos(18, 19, 18);
        h.setBlock(chest, Blocks.CHEST);
        places(h, c, chest);
        var sites = CompanionPicking.sites(c, h.getLevel());
        h.assertTrue(!sites.test(h.absolutePos(new BlockPos(8, 2, 15))) && sites.test(h.absolutePos(new BlockPos(8, 5, 15))), "The scene: the land of the home does not begin over his head");
        getsOut(h, c, chest);
    }

    /** The bottom of a ravine too wide to be walked through, the home on its edge: the player nine higher, he cuts his way up its side. */
    @GameTest(template = "tall_tree", timeoutTicks = OUT, skyAccess = true)
    public static void outOfAWideRavineByTheHomeHeStillDigs(GameTestHelper h) {
        rock(h);
        box(h, 0, 2, 0, 16, 10, 31, Blocks.AIR);
        getsOut(h, oleg(h, new BlockPos(12, 2, 15), new BlockPos(20, GROUND, 15)));
    }

    /** Cut short on a step inside the wall, no sky over him and the pit half behind him: he goes on with the next rescue. */
    @GameTest(template = "tall_tree", timeoutTicks = OUT, skyAccess = true)
    public static void cutShortOnTheWayOutHeGoesOn(GameTestHelper h) {
        rock(h);
        box(h, 7, 4, 14, 9, 10, 16, Blocks.AIR);
        CompanionEntity c = oleg(h, new BlockPos(8, 4, 15), new BlockPos(18, GROUND, 15));
        boolean[] cut = {false};
        h.onEachTick(() -> {
            BlockPos at = c.blockPosition();
            if (cut[0] || !c.onGround() || !c.recovery.active() || h.relativePos(at).getY() < 6 || CompanionExpeditionRecord.underSky(h.getLevel(), at)) return;
            cut[0] = true;
            c.recovery.cancel();
        });
        h.runAtTickTime(OUT - 5, () -> h.fail("Out of time, cut short " + cut[0] + ": " + state(h, c)));
        home(h, c);
        getsOut(h, c, CHEST);
    }

    /** And with rain water a block deep on its bottom. */
    @GameTest(template = "tall_tree", timeoutTicks = OUT, skyAccess = true)
    public static void outOfAWetPitByTheHomeHeStillDigs(GameTestHelper h) {
        rock(h);
        box(h, 7, 8, 14, 9, 10, 16, Blocks.AIR);
        box(h, 7, 7, 14, 9, 7, 16, Blocks.WATER);
        getsOut(h, oleg(h, new BlockPos(8, 7, 15), new BlockPos(18, GROUND, 15)));
    }

    /** On a column of earth he raised himself by the chest, the player below: his own blocks are taken down under him. */
    @GameTest(template = "tall_tree", timeoutTicks = OUT, skyAccess = true)
    public static void hisOwnColumnByTheHomeIsStillDugDown(GameTestHelper h) {
        rock(h);
        box(h, 8, GROUND, 15, 8, GROUND + 5, 15, Blocks.DIRT);
        CompanionEntity c = oleg(h, new BlockPos(8, GROUND + 6, 15), new BlockPos(18, GROUND, 15));
        for (int y = GROUND; y <= GROUND + 5; y++) c.rememberPlaced(h.absolutePos(new BlockPos(8, y, 15)));
        home(h, c);
        float health = c.getHealth();
        h.succeedWhen(() -> h.assertTrue(c.onGround() && h.relativePos(c.blockPosition()).getY() == GROUND && c.getHealth() == health, "Still on his column: " + state(h, c)));
    }

    private static void getsOut(GameTestHelper h, CompanionEntity c) {
        home(h, c);
        getsOut(h, c, CHEST);
    }

    /** Out on the rock, unhurt, with the chest standing. */
    private static void getsOut(GameTestHelper h, CompanionEntity c, BlockPos chest) {
        float health = c.getHealth();
        h.succeedWhen(() -> {
            h.assertTrue(c.onGround() && h.relativePos(c.blockPosition()).getY() >= GROUND, "Still in the pit: " + state(h, c));
            h.assertTrue(c.getHealth() == health && h.getBlockState(chest).is(Blocks.CHEST), "Hurt, or the chest is gone: " + state(h, c));
        });
    }

    /** Not a block round the two of them changes and he is unhurt; there was a rescue, and the player was told once that there is no way. */
    private static void nothingDug(GameTestHelper h, CompanionEntity c) {
        Map<BlockPos, BlockState> before = new HashMap<>();
        for (BlockPos cell : BlockPos.betweenClosed(2, 1, 8, 24, GROUND + 5, 22)) before.put(cell.immutable(), h.getBlockState(cell));
        float health = c.getHealth();
        int[] told = {0}, serial = {c.autonomyLineSerial()};
        h.onEachTick(() -> {
            // Once the scene has ended he is taken out of the world, still within that tick.
            if (h.getTick() >= WATCH) return;
            if (c.autonomyLineSerial() != serial[0]) {
                serial[0] = c.autonomyLineSerial();
                if (c.autonomyLine().equals(CompanionLava.NO_WAY)) told[0]++;
            }
            h.assertTrue(c.isAlive() && c.getHealth() == health, "Hurt: " + state(h, c));
            if (h.getTick() % 10 == 0) before.forEach((cell, was) -> h.assertTrue(h.getBlockState(cell).equals(was),
                    was + " at " + cell.toShortString() + " became " + h.getBlockState(cell) + ": " + state(h, c)));
        });
        h.runAtTickTime(WATCH, () -> {
            h.assertTrue(c.recovery.begun() > 0, "The scene: no rescue ever began: " + state(h, c));
            h.assertTrue(told[0] == 1, "Told the player " + told[0] + " times that there is no way: " + state(h, c));
            System.out.println("RESCUE_BUILDS rescues=" + c.recovery.begun() + " " + state(h, c));
            h.succeed();
        });
    }

    private static String state(GameTestHelper h, CompanionEntity c) {
        return "at " + h.relativePos(c.blockPosition()).toShortString() + ", rescues " + c.recovery.begun() + ", health " + c.getHealth() + ", tick " + h.getTick() + ", " + c.getActivityForAi();
    }

    private static final BlockPos CHEST = new BlockPos(18, GROUND, 18);

    private static void home(GameTestHelper h, CompanionEntity c) {
        h.setBlock(CHEST, Blocks.CHEST);
        places(h, c, CHEST);
        h.assertTrue(CompanionPicking.sites(c, h.getLevel()).test(h.absolutePos(new BlockPos(8, 5, 15))), "The scene: the chest makes no home");
    }

    private static void places(GameTestHelper h, CompanionEntity c, BlockPos cell) {
        NeoForge.EVENT_BUS.post(new BlockEvent.EntityPlaceEvent(BlockSnapshot.create(h.getLevel().dimension(), h.getLevel(), h.absolutePos(cell)), Blocks.AIR.defaultBlockState(), c.getOwnerPlayer()));
    }

    private static CompanionEntity oleg(GameTestHelper h, BlockPos at, BlockPos player) {
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), at);
        ServerPlayer owner = h.makeMockServerPlayerInLevel();
        c.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        BlockPos stand = h.absolutePos(player);
        owner.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        owner.setOnGround(true);
        c.setItem(0, new ItemStack(Items.IRON_PICKAXE));
        c.setFollowing(true);
        return c;
    }

    private static void rock(GameTestHelper h) {
        box(h, 0, 0, 0, 31, 0, 31, Blocks.BEDROCK);
        box(h, 0, 1, 0, 31, GROUND - 1, 31, Blocks.STONE);
        box(h, 0, GROUND, 0, 31, 24, 31, Blocks.AIR);
    }

    private static void cellar(GameTestHelper h) { box(h, 6, 5, 13, 10, 7, 17, Blocks.AIR); }

    /** Walls three high and a roof over them, on the rock. */
    private static void room(GameTestHelper h, int x1, int x2, int z1, int z2, BlockState state) {
        for (BlockPos cell : BlockPos.betweenClosed(x1, GROUND, z1, x2, GROUND + 3, z2)) {
            boolean wall = cell.getX() == x1 || cell.getX() == x2 || cell.getZ() == z1 || cell.getZ() == z2 || cell.getY() == GROUND + 3;
            if (wall) h.setBlock(cell, state);
        }
    }

    private static void box(GameTestHelper h, int x1, int y1, int z1, int x2, int y2, int z2, Block block) {
        for (BlockPos cell : BlockPos.betweenClosed(x1, y1, z1, x2, y2, z2)) h.setBlock(cell, block);
    }
}
