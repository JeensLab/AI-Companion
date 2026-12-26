package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionHeadingCommands;
import dev.aicompanion.client.CompanionLocalCommands;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** «Обходим» to his own «Плывём или обходим?»: round by the side he named, and the road goes on (ticket 282). */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionRoundTests {
    private CompanionRoundTests() { }

    /** A lake across the way east from x=40 to 75, ending 44 blocks south of the line: round it is longer than it is wide. */
    private static final int START = 20, LINE = 64, WEST = 40, EAST = 75, SOUTH = LINE + 44, BLOCKS = 75;

    /** A save loaded with the question live: «обходим» still answers it; he walks round by land and on to the end of the road. */
    @GameTest(template = "large_search", timeoutTicks = 4000, skyAccess = true)
    public static void roundAnsweredAfterALoadHeWalksRoundAndOn(GameTestHelper h) {
        var s = lake(h);
        int[] step = {0};
        boolean[] swam = {false};
        h.onEachTick(() -> swam[0] |= s.oleg.isInWater());
        h.succeedWhen(() -> {
            if (step[0] == 0) {
                h.assertTrue(s.closed(), "Still walking: " + s.state());
                h.assertTrue(s.oleg.getLastTaskResult().contains("на юг") && s.oleg.getLastTaskResult().contains("обходим"), "No way round named: " + s.state());
                s.oleg.readAdditionalSaveData(s.oleg.saveWithoutId(new net.minecraft.nbt.CompoundTag()));
                step[0] = 1;
                h.fail("loaded");
            }
            if (step[0] == 1) {
                round(h, s);
                step[0] = 2;
                h.fail("answered");
            }
            walkedOn(h, s);
            h.assertTrue(!swam[0], "He swam what he said he would walk round");
        });
    }

    /** «Стоп» on the way aside stops him; a loaded save and «продолжай» take the same way round, with no second question. */
    @GameTest(template = "large_search", timeoutTicks = 4000, skyAccess = true)
    public static void stopOnTheWayAsideAndGoOn(GameTestHelper h) { stopAndGoOn(h, false); }

    /** The same once he is past the corner, walking beside the water on the line moved aside. */
    @GameTest(template = "large_search", timeoutTicks = 4000, skyAccess = true)
    public static void stopBesideTheWaterAndGoOn(GameTestHelper h) { stopAndGoOn(h, true); }

    private static void stopAndGoOn(GameTestHelper h, boolean beside) {
        var s = lake(h);
        long[] stopped = {0};
        double[] at = {0};
        boolean[] swam = {false};
        h.onEachTick(() -> swam[0] |= s.oleg.isInWater());
        h.succeedWhen(() -> {
            if (!s.asked) { round(h, s); s.asked = true; h.fail("answered"); }
            if (stopped[0] == 0) {
                h.assertTrue(beside ? s.x() > WEST + 16 && z(h, s) > LINE + 30 : z(h, s) > LINE + 20, "Not there yet: " + s.state());
                h.assertTrue(CompanionEvents.executeAction(s.player, "stop", "", 1).success(), "«Стоп» refused");
                stopped[0] = h.getTick();
                // The player stands too: he would follow one who kept stepping back behind him.
                s.follows = false;
                s.stays = true;
                at[0] = beside ? s.x() : z(h, s);
                h.fail("stopped");
            }
            if (stopped[0] > 0) {
                h.assertTrue(h.getTick() >= stopped[0] + 100, "Standing");
                h.assertTrue(Math.abs((beside ? s.x() : z(h, s)) - at[0]) < 5 && !s.oleg.hasActiveWorkOrder(), "«Стоп» did not stop him: " + s.state());
                s.oleg.readAdditionalSaveData(s.oleg.saveWithoutId(new net.minecraft.nbt.CompoundTag()));
                // Beside the water he is still on his way round: «обходим» is read again there; before the corner «продолжай» will do.
                String again = CompanionHeadingCommands.roundAnswer("Обходим", "Олег", s.oleg);
                h.assertTrue(again != null, "The way round is forgotten: " + s.state());
                CompanionActionResult on = CompanionEvents.executeAction(s.player, beside ? "walk_heading" : "goal_resume", beside ? "round" : "", 1);
                h.assertTrue(on.success(), "«Продолжай» refused: " + on.message());
                stopped[0] = -1;
                s.follows = true;
                s.stays = false;
                h.fail("going on");
            }
            walkedOn(h, s);
            h.assertTrue(!swam[0] && !s.oleg.getLastTaskResult().contains("Плывём"), "Not the way round: " + s.state());
        });
    }

    /** A wall across the whole way aside, water and land: he says the way round failed and offers the swim alone, which takes the road on. */
    @GameTest(template = "large_search", timeoutTicks = 6000, skyAccess = true)
    public static void aWayRoundThatFailsOffersTheSwim(GameTestHelper h) {
        var s = lake(h);
        for (int x = 1; x < 127; x++) for (int y = 1; y <= 6; y++) h.setBlock(new BlockPos(x, y, LINE + 20), Blocks.BEDROCK);
        s.oleg.setItem(0, new ItemStack(Items.OAK_BOAT));
        int[] step = {0};
        h.succeedWhen(() -> {
            if (step[0] == 0) { round(h, s); step[0] = 1; h.fail("answered"); }
            if (step[0] == 1) {
                String said = s.oleg.getLastTaskResult();
                h.assertTrue(!s.oleg.hasActiveWorkOrder() && said.contains("Обойти не вышло"), "Not given up: " + s.state());
                h.assertTrue(said.contains("Плывём?") && !said.contains("обходим"), "Not the swim alone: " + said);
                CompanionActionResult swim = CompanionEvents.executeAction(s.player, "row_boat", "ride:forward", 1);
                h.assertTrue(swim.success(), "«Плывём» refused: " + swim.message());
                // From here the player of the ferry scenes: at his heels on the far shore he would take the boat's item himself.
                s.follows = false;
                step[0] = 2;
                h.fail("rowing");
            }
            h.assertTrue(s.rowed, "Not rowing yet: " + s.state());
            s.crossedAndWalkedOn(Items.OAK_BOAT);
        });
    }

    /** The second water names no way round: «обходим» is refused in words, and «плывём» still answers the question. */
    @GameTest(template = "large_search", timeoutTicks = 4000, skyAccess = true)
    public static void noWayRoundNamedAndThePlayerStillSwims(GameTestHelper h) {
        var s = new CompanionFerryTests.Scene(h, 6, 10, 44, "east", 112);
        for (int x = 63; x <= 101; x++) for (int z = 1; z < 127; z++) for (int y = 1; y <= 2; y++) h.setBlock(new BlockPos(x, y, z), Blocks.WATER);
        s.oleg.setItem(0, new ItemStack(Items.OAK_BOAT));
        boolean[] done = {false};
        h.succeedWhen(() -> {
            if (!s.asked) s.answer();
            if (!done[0]) {
                h.assertTrue(s.rowed && !s.oleg.hasActiveWorkOrder() && s.oleg.getLastTaskResult().contains("Плывём"), "No second question: " + s.state());
                CompanionActionResult round = CompanionEvents.executeAction(s.player, "walk_heading", "round", 0);
                h.assertTrue(!round.success() && round.message().contains("обойти негде"), "Not refused: " + round.message());
                CompanionActionResult swim = CompanionEvents.executeAction(s.player, "row_boat", "ride:forward", 1);
                h.assertTrue(swim.success() && swim.message() != null, "«Плывём» refused: " + swim.message());
                done[0] = true;
                h.fail("swimming");
            }
            h.assertTrue(s.x() > 105 && !s.oleg.hasActiveWorkOrder(), "Not over the second water: " + s.state());
        });
    }

    /** «Обходим» is an order only while the question lives, and only as the whole of the phrase. */
    @GameTest(template = "large_search", timeoutTicks = 2400, skyAccess = true)
    public static void roundIsReadOnlyAsAnAnswer(GameTestHelper h) {
        var s = lake(h);
        h.assertTrue(CompanionHeadingCommands.roundAnswer("Обходим", "Олег", s.oleg) == null, "Read with no question");
        h.assertTrue(CompanionLocalCommands.route("Обходим", "Олег") == null, "Not the model's without a question");
        int[] step = {0};
        h.succeedWhen(() -> {
            if (step[0] == 0) {
                h.assertTrue(s.closed() && CompanionBoatSeats.asksAboutWater(s.oleg), "Not asked yet: " + s.state());
                for (String yes : new String[]{"Обходим", "обойдём", "В обход!", "давай обойдём", "Олег, обходим.", "ну тогда пошли в обход"})
                    h.assertTrue("companion work walk_heading 0 round".equals(CompanionHeadingCommands.roundAnswer(yes, "Олег", s.oleg)), "Not read: " + yes);
                for (String no : new String[]{"не обходим", "обходим?", "обойдём потом", "потом обойдём", "обойдёмся", "обойдём 2 раза", "Боря, обходим",
                        "обходим и поедим", "мы обходим деревню", "не в обход", "обходим, не плывём"})
                    h.assertTrue(CompanionHeadingCommands.roundAnswer(no, "Олег", s.oleg) == null, "Read as an order: " + no);
                h.assertTrue(CompanionEvents.executeAction(s.player, "come", "", 1).success(), "«Иди сюда» refused");
                step[0] = 1;
                h.fail("another order");
            }
            h.assertTrue(!CompanionBoatSeats.asksAboutWater(s.oleg), "The question outlived another order");
        });
    }

    private static CompanionFerryTests.Scene lake(GameTestHelper h) {
        var s = new CompanionFerryTests.Scene(h, START, WEST, EAST, "east", BLOCKS);
        s.follows = true;
        for (int x = WEST; x <= EAST; x++) for (int z = SOUTH + 1; z < 127; z++) for (int y = 1; y <= 2; y++) h.setBlock(new BlockPos(x, y, z), Blocks.STONE);
        return s;
    }

    private static void round(GameTestHelper h, CompanionFerryTests.Scene s) {
        h.assertTrue(s.closed(), "Still walking: " + s.state());
        String command = CompanionHeadingCommands.roundAnswer("Обходим", "Олег", s.oleg);
        h.assertTrue("companion work walk_heading 0 round".equals(command), "Not the way round: " + command + " " + s.state());
        CompanionActionResult result = CompanionEvents.executeAction(s.player, "walk_heading", "round", 0);
        h.assertTrue(result.success(), "«Обходим» refused: " + result.message());
    }

    private static double z(GameTestHelper h, CompanionFerryTests.Scene s) { return s.oleg.getZ() - h.absolutePos(BlockPos.ZERO).getZ(); }

    private static void walkedOn(GameTestHelper h, CompanionFerryTests.Scene s) {
        h.assertTrue(s.x() >= START + BLOCKS - 4 && !s.oleg.hasActiveWorkOrder(), "Not at the end of the road: " + s.state() + " z=" + z(h, s));
    }
}
