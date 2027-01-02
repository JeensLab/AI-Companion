package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.entity.CompanionFacts;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Ticket 465: the dragon's goal taken in the portal room does not send him up for what is made above (game 02.01: from the open portal he
 * climbed for the way out, failed and stood). With a frame in sight, the portal open or eyes for every empty one, nothing is left to get ready.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionStrongholdRoomTests {
    private static final String BATCH = "stronghold_room";

    @AfterBatch(batch = BATCH) public static void after(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }

    @GameTest(template = "tall_tree", batch = BATCH, timeoutTicks = 600)
    public static void atTheOpenPortalHeStays(GameTestHelper h) {
        var s = deep(h);
        s.c().setItem(12, ItemStack.EMPTY);
        portal(h, true);
        s.start();
        stays(h, s, "открыть портал и войти в Край");
    }

    /** No diamond gear, no armour, no food: the goal taken there asks for none of it. The bow stays: without one he still goes for it (#931). */
    @GameTest(template = "tall_tree", batch = BATCH, timeoutTicks = 600)
    public static void withNoDiamondGearNorFoodHeStaysToo(GameTestHelper h) {
        var s = deep(h);
        for (int slot = 0; slot < s.c().getContainerSize(); slot++) if (slot != 7 && slot != 8 && slot != 20 && slot != 12) s.c().setItem(slot, ItemStack.EMPTY);
        for (var slot : new net.minecraft.world.entity.EquipmentSlot[]{net.minecraft.world.entity.EquipmentSlot.HEAD, net.minecraft.world.entity.EquipmentSlot.CHEST,
                net.minecraft.world.entity.EquipmentSlot.LEGS, net.minecraft.world.entity.EquipmentSlot.FEET, net.minecraft.world.entity.EquipmentSlot.MAINHAND}) s.c().setItemSlot(slot, ItemStack.EMPTY);
        s.c().setItem(0, new ItemStack(Items.STONE_PICKAXE));
        portal(h, true);
        s.start();
        stays(h, s, "открыть портал и войти в Край");
    }

    @GameTest(template = "tall_tree", batch = BATCH, timeoutTicks = 600)
    public static void atEmptyFramesWithThePlayersTwelveEyesHeStays(GameTestHelper h) {
        var s = deep(h);
        s.c().setItem(12, ItemStack.EMPTY);
        s.p().getInventory().add(new ItemStack(Items.ENDER_EYE, 12));
        portal(h, false);
        s.start();
        stays(h, s, "открыть портал и войти в Край");
        h.runAtTickTime(150, () -> h.assertTrue(s.c().autonomyLine().contains("вставь очи"), "Said: " + s.c().autonomyLine()));
    }

    /** Neither eyes for the frames nor armour: what is made above is still to be made. */
    @GameTest(template = "tall_tree", batch = BATCH, timeoutTicks = 1200)
    public static void atEmptyFramesShortOfEyesHeGoesUpAsBefore(GameTestHelper h) {
        var s = deep(h);
        s.c().setItem(12, ItemStack.EMPTY);
        s.c().setItemSlot(net.minecraft.world.entity.EquipmentSlot.CHEST, ItemStack.EMPTY);
        portal(h, false);
        s.start();
        climbs(h, s);
    }

    @GameTest(template = "tall_tree", batch = BATCH, timeoutTicks = 1200)
    public static void aPortalBehindAWallDoesNotKeepHimDown(GameTestHelper h) {
        var s = deep(h);
        for (int z = 2; z <= 14; z++) for (int y = 1; y <= 3; y++) h.setBlock(new BlockPos(7, y, z), Blocks.STONE);
        portal(h, true);
        s.start();
        climbs(h, s);
    }

    @GameTest(template = "tall_tree", batch = BATCH, timeoutTicks = 600)
    public static void stopAndGoOnAtThePortalLeadNowhere(GameTestHelper h) {
        var s = deep(h);
        s.start();
        s.order("stop");
        portal(h, true);
        h.runAtTickTime(20, () -> s.order("goal_resume"));
        stays(h, s, "открыть портал и войти в Край");
    }

    /** A goal already taken, as in a saved game: it looks round before the way up. */
    @GameTest(template = "tall_tree", batch = BATCH, timeoutTicks = 600)
    public static void aGoalAlreadyTakenDoesNotClimbFromThePortal(GameTestHelper h) {
        var s = deep(h);
        // Taken with the player away, no look is made for it: the first one is the one before the way up.
        stand(h, s.p(), 2.5, 1, 90.5);
        s.start();
        stand(h, s.p(), 2.5, 8.5);
        portal(h, true);
        stays(h, s, "открыть портал и войти в Край");
    }

    @GameTest(template = "tall_tree", batch = BATCH, timeoutTicks = 600)
    public static void comeHereAndGoOnDoNotClimbEither(GameTestHelper h) {
        var s = deep(h);
        s.start();
        s.order("come");
        portal(h, true);
        h.runAtTickTime(60, () -> s.order("goal_resume"));
        stays(h, s, "открыть портал и войти в Край");
    }

    @GameTest(template = "tall_tree", batch = BATCH, timeoutTicks = 1200)
    public static void farFromAnyPortalHeGoesUpAsBefore(GameTestHelper h) {
        var s = deep(h);
        s.start();
        climbs(h, s);
    }

    @GameTest(template = "tall_tree", batch = BATCH, timeoutTicks = 1200)
    public static void aPortalOfTheNetherIsNoStronghold(GameTestHelper h) {
        var s = deep(h);
        for (int z = 11; z <= 12; z++) for (int y = 1; y <= 3; y++) h.setBlock(new BlockPos(10, y, z), Blocks.NETHER_PORTAL);
        s.start();
        climbs(h, s);
    }

    /** Shut in with bedrock the way up fails: what is said of it names the way, not diamonds nobody asked for. */
    @GameTest(template = "tall_tree", batch = BATCH, timeoutTicks = 2400)
    public static void aWayUpThatFailsSaysNothingOfDiamonds(GameTestHelper h) {
        var s = deep(h);
        for (int x = 0; x <= 8; x++) for (int z = 5; z <= 11; z++) for (int y = 1; y <= 4; y++)
            if (x == 0 || x == 8 || z == 5 || z == 11 || y == 4) h.setBlock(new BlockPos(x, y, z), Blocks.BEDROCK);
        s.start();
        h.succeedWhen(() -> {
            h.assertTrue(s.state().equals("BLOCKED"), "Not given up yet: " + s.told());
            String why = s.goal().reason();
            h.assertTrue(why.startsWith("не выбраться наверх") && !why.contains("Алмазов"), "Reason: " + why);
        });
    }

    /**
     * The game of 02.01 on the stuck world: the goal had come to the stronghold and set out, and a try for the bow's arrows was kept with it.
     * The open portal two blocks up, three bows, not one arrow: «стоп», «победи дракона».
     */
    @GameTest(template = "tall_tree", batch = BATCH, timeoutTicks = 600)
    public static void aTryForArrowsKeptFromTheRoadDoesNotTakeHimFromThePortal(GameTestHelper h) {
        var s = keptTry(h);
        portal(h, true, 0, 3, 0);
        s.start();
        stays(h, s, "открыть портал и войти в Край");
    }

    /** The same game: the player is at the open portal and he is not by him. «Продолжай»: he comes to the player and does not go up. */
    @GameTest(template = "tall_tree", batch = BATCH, timeoutTicks = 600)
    public static void withThePlayerAtTheOpenPortalHeComesToHimAndNotUp(GameTestHelper h) {
        var s = keptTry(h);
        // The whole way to the player is under the roof, as in a stronghold.
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 4, z), Blocks.STONE);
        for (int z = 0; z <= 20; z++) for (int y = 1; y <= 3; y++) h.setBlock(new BlockPos(7, y, z), Blocks.STONE);
        portal(h, true, 14, 1, 17);
        var far = h.absolutePos(new BlockPos(30, 1, 30));
        s.p().teleportTo(h.getLevel(), far.getX() + .5, far.getY(), far.getZ() + .5, 0, 0);
        h.assertTrue(s.c().distanceTo(s.p()) > 32, "The player is beside him");
        int y = s.c().blockPosition().getY();
        s.order("goal_resume");
        h.onEachTick(() -> {
            h.assertTrue(s.c().blockPosition().getY() < y + 2, "Off up to " + h.relativePos(s.c().blockPosition()) + ": " + s.told());
            if (h.getTick() > 400 && s.c().distanceTo(s.p()) < 10) h.succeed();
        });
    }

    /**
     * The room of the game of 02.01, block for block along its way in: the two of them on the floor behind the iron bars of the doorway, the
     * portal two blocks up behind the steps, open. The goal is new: «победи дракона» keeps him there, and no eyes are asked for.
     */
    @GameTest(template = "tall_tree", batch = BATCH, timeoutTicks = 600)
    public static void behindTheBarsUnderTheStepsHeStaysAndAsksForNoEyes(GameTestHelper h) {
        var s = deep(h);
        s.c().setItem(12, ItemStack.EMPTY);
        room(h, 0, 0);
        stand(h, s.p(), 2.1375, 8.3);
        stand(h, s.c(), 1.65, 9.5);
        s.start();
        stays(h, s, "открыть портал и войти в Край");
        h.runAtTickTime(150, () -> {
            String said = s.c().autonomyLine();
            h.assertTrue(said.contains("Портал открыт") && !said.contains("вставь очи"), "Said: " + said);
        });
    }

    /** The same room, the player behind the bars and he away down a passage: «продолжай» of a goal that never came to the stronghold. */
    @GameTest(template = "tall_tree", batch = BATCH, timeoutTicks = 600)
    public static void withThePlayerBehindTheBarsAndHimAwayHeComesToHim(GameTestHelper h) {
        var s = deep(h);
        s.c().setItem(12, ItemStack.EMPTY);
        s.start();
        s.order("stop");
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 4, z), Blocks.STONE);
        for (int z = 0; z <= 20; z++) for (int y = 1; y <= 3; y++) h.setBlock(new BlockPos(7, y, z), Blocks.STONE);
        room(h, 17, 20);
        stand(h, s.p(), 2.1375 + 17, 8.3 + 20);
        stand(h, s.c(), .5, .5);
        h.assertTrue(s.c().distanceTo(s.p()) > 32, "The player is beside him");
        int y = s.c().blockPosition().getY();
        s.order("goal_resume");
        h.onEachTick(() -> {
            h.assertTrue(s.c().blockPosition().getY() < y + 2, "Off up to " + h.relativePos(s.c().blockPosition()) + ": " + s.told());
            if (h.getTick() > 400 && s.c().distanceTo(s.p()) < 10) h.succeed();
        });
    }

    /**
     * After leaving the world and coming back the goal is what its record holds: the stronghold and the try for arrows among it. He sees no
     * frame from where he is; «стоп», «победи дракона» — the try is dropped all the same and he does not go up.
     */
    @GameTest(template = "tall_tree", batch = BATCH, timeoutTicks = 600)
    public static void aTryForArrowsReadBackFromTheWorldDoesNotSendHimUp(GameTestHelper h) {
        var s = keptTry(h);
        s.reload();
        s.start();
        stays(h, s, "открыть портал и войти в Край");
    }

    /** He stands twenty over the player, beside him as the crow flies: the ring is past his own box and in the player's sight. */
    @GameTest(template = "tall_tree", batch = BATCH, timeoutTicks = 600)
    public static void twentyOverThePlayerAtThePortalHeKnowsItByThePlayer(GameTestHelper h) {
        var s = deep(h);
        for (int x = 2; x <= 6; x++) for (int z = 6; z <= 10; z++) h.setBlock(new BlockPos(x, 20, z), Blocks.STONE);
        portal(h, true);
        stand(h, s.c(), 4.5, 20, 8.5);
        s.start();
        h.succeedWhen(() -> h.assertTrue(h.getTick() > 20 && s.state().equals("TOGETHER") && s.mark("открыть портал и войти в Край").equals("CURRENT"), s.told()));
    }

    @GameTest(template = "tall_tree", batch = BATCH, timeoutTicks = 600)
    public static void goOnTwiceAtTheOpenPortalDoesNotLeadUp(GameTestHelper h) { goOnAtTheOpenPortal(h, false); }

    @GameTest(template = "tall_tree", batch = BATCH, timeoutTicks = 600)
    public static void goOnAfterTheWorldIsReadBackAtTheOpenPortalDoesNotLeadUp(GameTestHelper h) { goOnAtTheOpenPortal(h, true); }

    /** No arrow at the open portal: he asks for them and offers no way up, and «продолжай» to those words takes him nowhere. */
    private static void goOnAtTheOpenPortal(GameTestHelper h, boolean readBack) {
        var s = deep(h);
        for (int slot : new int[]{8, 20}) s.c().setItem(slot, ItemStack.EMPTY);
        portal(h, true);
        s.start();
        int y = s.c().blockPosition().getY();
        h.runAtTickTime(60, () -> {
            String said = s.c().autonomyLine();
            h.assertTrue(said.contains("дай стрел") && !said.contains("поищу"), "Said: " + said);
            if (readBack) s.reload();
            s.order("goal_resume");
        });
        h.runAtTickTime(160, () -> s.order("goal_resume"));
        h.onEachTick(() -> {
            h.assertTrue(s.c().blockPosition().getY() < y + 2, "Off up to " + h.relativePos(s.c().blockPosition()) + ": " + s.told());
            if (h.getTick() < 400) return;
            h.assertTrue(s.state().equals("TOGETHER"), s.told());
            h.succeed();
        });
    }

    /** The goal knows the stronghold and an open portal lies behind a wall: it is not spoken of as open. */
    @GameTest(template = "tall_tree", batch = BATCH, timeoutTicks = 600)
    public static void anOpenPortalNobodySeesIsNotCalledOpen(GameTestHelper h) {
        var s = deep(h);
        s.start();
        s.order("stop");
        for (String kept : new String[]{"set_out", "trip:stronghold", "eyes"}) s.restore(kept);
        for (int z = 0; z < 32; z++) for (int y = 1; y <= 3; y++) h.setBlock(new BlockPos(7, y, z), Blocks.STONE);
        portal(h, true);
        s.order("goal_resume");
        h.runAtTickTime(150, () -> {
            String said = s.c().autonomyLine();
            h.assertTrue(said.contains("Дальше вместе") && !said.contains("Портал открыт"), "Said: " + said);
            h.succeed();
        });
    }

    /** Farther off than he walks to a portal from, he promises no walk behind the player. */
    @GameTest(template = "tall_tree", batch = BATCH, timeoutTicks = 600)
    public static void farFromThePlayerHeDoesNotPromiseToFollowHimIn(GameTestHelper h) {
        var s = deep(h);
        s.start();
        s.order("stop");
        for (String kept : new String[]{"set_out", "trip:stronghold", "eyes"}) s.restore(kept);
        portal(h, true);
        stand(h, s.p(), 2.5, 1, 90.5);
        s.order("goal_resume");
        h.succeedWhen(() -> {
            String said = s.c().autonomyLine();
            h.assertTrue(said.contains("далеко") && !said.contains("а я за тобой"), "Said: " + said);
        });
    }

    /** Between two steps a look that found no ring waits five seconds; a word of the player's looks at once. */
    @GameTest(template = "tall_tree", batch = BATCH, timeoutTicks = 600)
    public static void aLookThatFoundNoPortalIsNotMadeAgainAtOnce(GameTestHelper h) {
        var s = deep(h);
        for (int z = 0; z < 32; z++) for (int y = 1; y <= 3; y++) h.setBlock(new BlockPos(7, y, z), Blocks.STONE);
        portal(h, true);
        h.assertTrue(look(s, false) == -1, "Seen through the wall");
        for (int y = 1; y <= 3; y++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(7, y, z), Blocks.AIR);
        h.assertTrue(look(s, false) == -1, "Looked again at once");
        h.assertTrue(look(s, true) == 0, "Not seen at a word of the player's");
        h.succeed();
    }

    private static int look(CompanionDragonGoalTests.Scene s, boolean asked) {
        try {
            var method = dev.aicompanion.entity.CompanionEndPortal.class.getDeclaredMethod("emptySeen", dev.aicompanion.entity.CompanionEntity.class, boolean.class);
            method.setAccessible(true);
            return (int) method.invoke(null, s.c(), asked);
        } catch (ReflectiveOperationException error) { throw new AssertionError(error); }
    }

    private static void stand(GameTestHelper h, net.minecraft.world.entity.Entity who, double x, double z) { stand(h, who, x, 1, z); }

    private static void stand(GameTestHelper h, net.minecraft.world.entity.Entity who, double x, double y, double z) {
        var at = net.minecraft.world.phys.Vec3.atLowerCornerOf(h.absolutePos(BlockPos.ZERO)).add(x, y, z);
        who.teleportTo(at.x, at.y, at.z);
    }

    /** The portal room moved so far east and south: the bars at x 2, the steps from x 6, the ring at x 10..14 with its frames at y 3. */
    private static void room(GameTestHelper h, int east, int south) {
        var bars = Blocks.IRON_BARS.defaultBlockState().setValue(net.minecraft.world.level.block.IronBarsBlock.NORTH, true).setValue(net.minecraft.world.level.block.IronBarsBlock.SOUTH, true);
        var stair = Blocks.STONE_BRICK_STAIRS.defaultBlockState().setValue(net.minecraft.world.level.block.StairBlock.FACING, Direction.EAST);
        for (int y = 1; y <= 3; y++) {
            for (int z = 6; z <= 11; z++) h.setBlock(new BlockPos(2 + east, y, z + south), z == 9 && y < 3 ? Blocks.AIR.defaultBlockState() : z >= 8 && z <= 10 ? bars : Blocks.STONE_BRICKS.defaultBlockState());
            for (int x = 5 + y; x <= 9; x++) for (int z = 8; z <= 10; z++)
                h.setBlock(new BlockPos(x + east, y, z + south), x == 8 && y == 3 ? stair : Blocks.STONE_BRICKS.defaultBlockState());
        }
        portal(h, true, 1 + east, 3, 1 + south);
    }

    /** Down in his mine, stopped, with what the stuck world kept of the goal. */
    private static CompanionDragonGoalTests.Scene keptTry(GameTestHelper h) {
        var s = deep(h);
        for (int slot : new int[]{8, 12, 20}) s.c().setItem(slot, ItemStack.EMPTY);
        s.start();
        s.order("stop");
        for (String kept : new String[]{"set_out", "trip:stronghold", "bow_again", "eyes"}) s.restore(kept);
        return s;
    }

    /** Neither climbs nor mines: for ten seconds no higher than a hop beside the player, and at the end he waits at the step of {@code mark}. */
    private static void stays(GameTestHelper h, CompanionDragonGoalTests.Scene s, String mark) {
        int y = s.c().blockPosition().getY();
        h.onEachTick(() -> {
            h.assertTrue(s.c().blockPosition().getY() < y + 2, "Off on his own to " + h.relativePos(s.c().blockPosition()) + ": " + s.told());
            if (h.getTick() < 200) return;
            h.assertTrue(s.state().equals("TOGETHER") && (mark == null || s.mark(mark).equals("CURRENT")), "Not waiting there: " + s.told());
            h.succeed();
        });
    }

    private static void climbs(GameTestHelper h, CompanionDragonGoalTests.Scene s) {
        int y = s.c().blockPosition().getY();
        h.succeedWhen(() -> h.assertTrue(s.c().blockPosition().getY() >= y + 2, "Still at " + h.relativePos(s.c().blockPosition()) + ": " + s.told()));
    }

    /** Under a stone roof, below the entrance of his own mine, geared but for the stock of cobblestone that is made up above. */
    private static CompanionDragonGoalTests.Scene deep(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        var s = CompanionDragonGoalTests.in(h, h.getLevel(), h.absolutePos(BlockPos.ZERO));
        for (int x = 0; x <= 16; x++) for (int z = 2; z <= 14; z++) h.setBlock(new BlockPos(x, 4, z), Blocks.STONE);
        s.c().mineSite().start(s.c().blockPosition().above(8), Direction.EAST);
        s.kit(); s.c().setItem(2, new ItemStack(Items.COBBLESTONE, 55)); s.c().setItem(12, new ItemStack(Items.ENDER_EYE, 12));
        h.assertTrue(CompanionFacts.of(s.c()).belowMine(), "The scene is not down in a mine");
        return s;
    }

    /** The ring of the End's twelve frames east of him, its portal open or not. */
    private static void portal(GameTestHelper h, boolean open) { portal(h, open, 0, 1, 0); }

    /** Moved east and south by so much, its frames at height {@code y} on stone. */
    private static void portal(GameTestHelper h, boolean open, int east, int y, int south) {
        for (int i = -1; i <= 1; i++) {
            for (BlockPos frame : new BlockPos[]{new BlockPos(9, y, 8 + i), new BlockPos(13, y, 8 + i), new BlockPos(11 + i, y, 6), new BlockPos(11 + i, y, 10)}) {
                for (int below = 1; below < y; below++) h.setBlock(frame.offset(east, below - y, south), Blocks.STONE_BRICKS);
                h.setBlock(frame.offset(east, 0, south), Blocks.END_PORTAL_FRAME);
            }
            if (open) for (int x = 10; x <= 12; x++) h.setBlock(new BlockPos(x + east, y, 8 + i + south), Blocks.END_PORTAL);
        }
    }
}
