package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionHeadingCommands;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionParkLink;
import dev.aicompanion.client.PlannedAction;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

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
        // He may swim along the wall looking for a way; the player keeps at his heels till he gives up.
        h.onEachTick(() -> {
            if (step[0] != 1 || !s.oleg.isInWater() || !s.oleg.hasActiveWorkOrder()) return;
            var at = s.oleg.position();
            s.player.teleportTo(at.x - 3, at.y + 1, at.z);
        });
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

    /** «Плывём», and no bank to put the boat down from: he offers the way round again, and «обходим» takes the road on by land. */
    @GameTest(template = "large_search", timeoutTicks = 5000, skyAccess = true)
    public static void aSwimThatFailsOffersTheWayRound(GameTestHelper h) {
        var s = lake(h);
        s.oleg.setItem(0, new ItemStack(Items.OAK_BOAT));
        int[] step = {0};
        h.succeedWhen(() -> {
            if (step[0] == 0) {
                h.assertTrue(s.closed(), "Still walking: " + s.state());
                // A wall along the whole near shore: the water is right there, and no boat gets to it.
                var at = h.absoluteVec(new net.minecraft.world.phys.Vec3(WEST - 3.5, 3, LINE + .5));
                s.oleg.teleportTo(at.x, at.y, at.z);
                s.player.teleportTo(at.x - 1.5, at.y, at.z);
                for (int z = 1; z <= SOUTH; z++) for (int y = 3; y <= 6; y++) h.setBlock(new BlockPos(WEST - 1, y, z), Blocks.BEDROCK);
                CompanionActionResult swim = CompanionEvents.executeAction(s.player, "row_boat", "ride:forward", 1);
                h.assertTrue(swim.success(), "«Плывём» refused: " + swim.message());
                step[0] = 1;
                h.fail("looking for a bank");
            }
            if (step[0] == 1) {
                h.assertTrue(!s.oleg.hasActiveWorkOrder() && s.heard.stream().anyMatch(line -> line.contains("«обходим»") && line.contains("«продолжай»")),
                        "The way round is not offered: " + s.state() + s.heard);
                round(h, s, false);
                step[0] = 2;
                h.fail("going round");
            }
            h.assertTrue(!s.oleg.isPassenger(), "Rowing after all: " + s.state());
            walkedOn(h, s);
        });
    }

    /** A question that names no way round: «обходим» is refused in words, and «плывём» still answers it. */
    @GameTest(template = "large_search", timeoutTicks = 4000, skyAccess = true)
    public static void noWayRoundNamedAndThePlayerStillSwims(GameTestHelper h) {
        var s = lake(h);
        s.oleg.setItem(0, new ItemStack(Items.OAK_BOAT));
        boolean[] done = {false};
        h.succeedWhen(() -> {
            if (!done[0]) {
                h.assertTrue(s.closed(), "Still walking: " + s.state());
                s.oleg.work.course.water.asked("east", BLOCKS, 1, 0, 0);
                CompanionActionResult round = CompanionEvents.executeAction(s.player, "walk_heading", "round", 0);
                h.assertTrue(!round.success() && round.message().contains("обойти негде"), "Not refused: " + round.message());
                CompanionActionResult swim = CompanionEvents.executeAction(s.player, "row_boat", "ride:forward", 1);
                h.assertTrue(swim.success(), "«Плывём» refused: " + swim.message());
                s.follows = false;
                done[0] = true;
                h.fail("swimming");
            }
            h.assertTrue(s.rowed, "Not rowing yet: " + s.state());
            s.crossedAndWalkedOn(Items.OAK_BOAT);
        });
    }

    /** A creek into the lake across the way aside is crossed, as on any walk. */
    @GameTest(template = "large_search", timeoutTicks = 5000, skyAccess = true)
    public static void theWayRoundCrossesACreek(GameTestHelper h) { across(h, 26, 3); }

    @GameTest(template = "large_search", timeoutTicks = 5000, skyAccess = true)
    public static void theWayRoundCrossesARiver(GameTestHelper h) { across(h, 11, 8); }

    @GameTest(template = "large_search", timeoutTicks = 5000, skyAccess = true)
    public static void theWayRoundCrossesAWiderRiver(GameTestHelper h) { across(h, 22, 12); }

    private static void across(GameTestHelper h, int from, int width) {
        var s = lake(h);
        water(h, 1, WEST - 1, LINE + from, LINE + from + width - 1);
        answeredAndWalkedOn(h, s);
    }

    /** A bay thirty-five blocks inland. */
    @GameTest(template = "large_search", timeoutTicks = 5000, skyAccess = true)
    public static void theWayRoundCrossesABay(GameTestHelper h) {
        var s = new CompanionFerryTests.Scene(h, 40, 60, 95, "east", BLOCKS);
        s.follows = true;
        water(h, 60, 95, SOUTH + 1, 126, Blocks.STONE);
        water(h, 25, 59, LINE + 16, LINE + 28);
        boolean[] answered = {false};
        h.succeedWhen(() -> {
            if (!answered[0]) { round(h, s); answered[0] = true; h.fail("answered"); }
            h.assertTrue(s.x() >= 40 + BLOCKS - 4 && !s.oleg.hasActiveWorkOrder(), "Not at the end of the road: " + s.state() + " z=" + z(h, s));
        });
    }

    /** Water wider than a crossing across the way aside is an honest end. */
    @GameTest(template = "large_search", timeoutTicks = 6000, skyAccess = true)
    public static void wideWaterAcrossEndsTheWayRound(GameTestHelper h) {
        var s = lake(h);
        water(h, 1, WEST - 1, LINE + 10, LINE + 49);
        boolean[] answered = {false};
        h.succeedWhen(() -> {
            if (!answered[0]) { round(h, s); answered[0] = true; h.fail("answered"); }
            String said = s.oleg.getLastTaskResult();
            h.assertTrue(!s.oleg.hasActiveWorkOrder() && said.contains("Обойти не вышло") && said.contains("Плывём?"), "Not given up: " + s.state());
        });
    }

    /** «Плывём» on the way round, given as the client gives it: through the queue, where the walk round is a task. */
    @GameTest(template = "large_search", timeoutTicks = 6000, skyAccess = true)
    public static void swimOnTheWayRoundThroughTheQueue(GameTestHelper h) {
        var s = lake(h);
        s.oleg.setItem(0, new ItemStack(Items.OAK_BOAT));
        var link = new CompanionParkLink();
        link.bind(h.getLevel().getServer(), s.player.getUUID());
        int[] step = {0};
        h.succeedWhen(() -> {
            if (step[0] == 0) {
                h.assertTrue(s.closed(), "Still walking: " + s.state());
                link.submit(List.of(new PlannedAction("walk_heading", 0, 0, "round")), "round", () -> false);
                step[0] = 1;
                h.fail("round queued");
            }
            if (step[0] == 1) {
                h.assertTrue(z(h, s) > LINE + 25 && CompanionBoatSeats.onWayRound(s.oleg), "Not on the way round: " + s.state());
                String command = CompanionLocalCommands.route("Плывём", "Олег");
                // CompanionChatScreen.refusedAway: what drops the plans before the order is queued.
                if (CompanionLocalCommands.cancelsPlans(command) || CompanionHeadingCommands.leavesTheRound(command, s.oleg)) link.cancelAll(false, false, false);
                link.submit(List.of(new PlannedAction("row_boat", 0, 1, "ride:forward")), "swim", () -> false);
                s.follows = false;
                step[0] = 2;
                h.fail("swim queued");
            }
            h.assertTrue(s.rowed, "Not rowing: " + s.state() + " z=" + z(h, s));
            s.crossedAndWalkedOn(Items.OAK_BOAT);
            roadDone(h, s);
        });
    }

    /** No boat and no wood: «плывём» on the way round, with no queue to drop, has him swim the road at once. */
    @GameTest(template = "large_search", timeoutTicks = 5000, skyAccess = true)
    public static void swimOnTheWayRoundWithNoBoatSwimsTheRoad(GameTestHelper h) {
        var s = lake(h);
        boolean[] swims = {false, false};
        h.onEachTick(() -> {
            if (!swims[0]) return;
            swims[1] |= s.oleg.isInWater();
            // The player swims along at his heels.
            var at = s.oleg.position();
            s.player.teleportTo(at.x - 3, at.y + 1, at.z);
        });
        h.succeedWhen(() -> {
            if (!swims[0]) {
                if (!s.asked) { round(h, s); s.asked = true; h.fail("answered"); }
                h.assertTrue(z(h, s) > LINE + 25, "Not on the way round: " + s.state());
                CompanionActionResult swim = CompanionEvents.executeAction(s.player, "row_boat", "ride:forward", 1);
                h.assertTrue(swim.success(), "«Плывём» refused: " + swim.message());
                s.follows = false;
                s.stays = true;
                swims[0] = true;
                h.fail("swimming");
            }
            walkedOn(h, s);
            h.assertTrue(swims[1], "Never in the water");
            roadDone(h, s);
        });
    }

    /** The second wide water within half an hour names no way round, and there is one all the same. */
    @GameTest(template = "large_search", timeoutTicks = 6000, skyAccess = true)
    public static void theSecondWaterHasAWayRoundToo(GameTestHelper h) {
        var s = new CompanionFerryTests.Scene(h, 6, 10, 44, "east", 112);
        water(h, 63, 101, 1, SOUTH);
        s.oleg.setItem(0, new ItemStack(Items.OAK_BOAT));
        boolean[] answered = {false};
        h.succeedWhen(() -> {
            if (!s.asked) s.answer();
            if (!answered[0]) {
                h.assertTrue(s.rowed && !s.oleg.hasActiveWorkOrder() && s.oleg.getLastTaskResult().contains("только через большую воду"), "No second water: " + s.state());
                CompanionActionResult on = CompanionEvents.executeAction(s.player, "walk_heading", "round", 0);
                h.assertTrue(on.success(), "«Обходим» refused: " + on.message());
                s.follows = true;
                answered[0] = true;
                h.fail("round");
            }
            h.assertTrue(s.x() >= 6 + 112 - 4 && !s.oleg.hasActiveWorkOrder(), "Not at the end of the road: " + s.state() + " z=" + z(h, s));
        });
    }

    /** A player left by the water: on the way aside he is waited for as on any walk. */
    @GameTest(template = "large_search", timeoutTicks = 6000, skyAccess = true)
    public static void heWaitsForThePlayerOnTheWayAside(GameTestHelper h) {
        var s = lake(h);
        long[] since = {0};
        h.succeedWhen(() -> {
            if (since[0] == 0) {
                round(h, s);
                s.follows = false;
                s.stays = true;
                // Between him and the water: by the course he is ahead, by the way aside he is left behind.
                var by = h.absoluteVec(new net.minecraft.world.phys.Vec3(38.5, 3, LINE + .5));
                s.player.teleportTo(by.x, by.y, by.z);
                since[0] = h.getTick();
                h.fail("answered");
            }
            if (since[0] > 0) {
                h.assertTrue(h.getTick() >= since[0] + 400, "Waiting");
                h.assertTrue(z(h, s) < LINE + 40 && s.oleg.hasActiveWorkOrder(), "Walked off from the player: " + s.state());
                s.follows = true;
                s.stays = false;
                since[0] = -1;
                h.fail("coming");
            }
            walkedOn(h, s);
        });
    }

    /** Answered from forty blocks back from where he asked: the water is not past till the walk is past it. */
    @GameTest(template = "large_search", timeoutTicks = 6000, skyAccess = true)
    public static void answeredFromFarBackHeStillGoesRound(GameTestHelper h) {
        var s = new CompanionFerryTests.Scene(h, 50, 70, 105, "east", 70);
        s.follows = true;
        water(h, 70, 105, LINE + 41, 126, Blocks.STONE);
        int[] step = {0};
        long[] since = {0};
        h.succeedWhen(() -> {
            if (step[0] == 0) {
                h.assertTrue(s.closed(), "Still walking: " + s.state());
                s.follows = false;
                s.stays = true;
                var at = h.absoluteVec(new net.minecraft.world.phys.Vec3(18.5, 3, LINE + .5));
                s.player.teleportTo(at.x, at.y, at.z);
                since[0] = h.getTick();
                step[0] = 1;
                h.fail("walked back");
            }
            if (step[0] == 1) {
                h.assertTrue(h.getTick() >= since[0] + 600, "Following the player back");
                CompanionActionResult on = CompanionEvents.executeAction(s.player, "walk_heading", "round", 0);
                h.assertTrue(on.success(), "«Обходим» refused: " + on.message() + " " + s.state());
                s.follows = true;
                s.stays = false;
                step[0] = 2;
                h.fail("round");
            }
            h.assertTrue(!s.oleg.hasActiveWorkOrder(), "Walking: " + s.state());
            h.assertTrue(s.x() >= 108, "Stopped short: " + s.state() + " z=" + z(h, s));
        });
    }

    /** Answered twenty blocks from where he asked: the closing is off all the same, and the way back is walked. */
    @GameTest(template = "large_search", timeoutTicks = 6000, skyAccess = true)
    public static void theClosingIsGoneAfterAnAnswerFromAway(GameTestHelper h) {
        var s = lake(h);
        int[] step = {0};
        long[] since = {0};
        h.succeedWhen(() -> {
            if (step[0] == 0) {
                h.assertTrue(s.closed(), "Still walking: " + s.state());
                s.follows = false;
                s.stays = true;
                var at = h.absoluteVec(new net.minecraft.world.phys.Vec3(35.5, 3, LINE - 21.5));
                s.player.teleportTo(at.x, at.y, at.z);
                since[0] = h.getTick();
                step[0] = 1;
                h.fail("walked off");
            }
            if (step[0] == 1) {
                h.assertTrue(h.getTick() >= since[0] + 400, "Following the player");
                round(h, s, false);
                s.follows = true;
                s.stays = false;
                step[0] = 2;
                h.fail("round");
            }
            if (step[0] == 2) {
                walkedOn(h, s);
                CompanionActionResult back = CompanionEvents.executeAction(s.player, "walk_heading", "west", 80);
                h.assertTrue(back.success(), "West refused: " + back.message());
                step[0] = 3;
            }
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
                for (String yes : new String[]{"Обходим", "обойдём", "В обход!", "давай обойдём", "Олег, обходим.", "ну тогда пошли в обход", "да, обходим", "обходим, Олег"})
                    h.assertTrue("companion work walk_heading 0 round".equals(CompanionHeadingCommands.roundAnswer(yes, "Олег", s.oleg)), "Not read: " + yes);
                for (String no : new String[]{"не обходим", "обходим?", "обойдём потом", "потом обойдём", "обойдёмся", "обойдём 2 раза", "Боря, обходим",
                        "обходим и поедим", "мы обходим деревню", "не в обход", "обходим, не плывём", "обходим, Боря"})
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

    private static void water(GameTestHelper h, int x0, int x1, int z0, int z1) { water(h, x0, x1, z0, z1, Blocks.WATER); }

    private static void water(GameTestHelper h, int x0, int x1, int z0, int z1, net.minecraft.world.level.block.Block block) {
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) for (int y = 1; y <= 2; y++) h.setBlock(new BlockPos(x, y, z), block);
    }

    private static void answeredAndWalkedOn(GameTestHelper h, CompanionFerryTests.Scene s) {
        boolean[] answered = {false};
        h.succeedWhen(() -> {
            if (!answered[0]) { round(h, s); answered[0] = true; h.fail("answered"); }
            walkedOn(h, s);
        });
    }

    /** The road walked to its end: nothing left of the question, and no «Дорогу помню» was said on the way. */
    private static void roadDone(GameTestHelper h, CompanionFerryTests.Scene s) {
        h.assertTrue(!CompanionBoatSeats.asksAboutWater(s.oleg) && !CompanionBoatSeats.onWayRound(s.oleg), "The question outlived the road");
        h.assertTrue(s.heard.stream().noneMatch(line -> line.contains("Дорогу помню")), "Said of a road not broken off: " + s.heard);
    }

    private static void round(GameTestHelper h, CompanionFerryTests.Scene s) { round(h, s, true); }

    private static void round(GameTestHelper h, CompanionFerryTests.Scene s, boolean atOnce) {
        if (atOnce) h.assertTrue(s.closed(), "Still walking: " + s.state());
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
