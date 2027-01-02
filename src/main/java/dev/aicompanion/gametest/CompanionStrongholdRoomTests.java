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
        s.start();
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
    private static void portal(GameTestHelper h, boolean open) {
        for (int i = -1; i <= 1; i++) {
            h.setBlock(new BlockPos(9, 1, 8 + i), Blocks.END_PORTAL_FRAME); h.setBlock(new BlockPos(13, 1, 8 + i), Blocks.END_PORTAL_FRAME);
            h.setBlock(new BlockPos(11 + i, 1, 6), Blocks.END_PORTAL_FRAME); h.setBlock(new BlockPos(11 + i, 1, 10), Blocks.END_PORTAL_FRAME);
            if (open) for (int x = 10; x <= 12; x++) h.setBlock(new BlockPos(x, 1, 8 + i), Blocks.END_PORTAL);
        }
    }
}
