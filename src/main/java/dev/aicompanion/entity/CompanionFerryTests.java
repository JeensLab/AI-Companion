package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionLocalCommands;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** «Плывём» to his own «Плывём или обходим?»: a boat of his own, across on the course of the road, and the road goes on (ticket 282). */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionFerryTests {
    private CompanionFerryTests() { }

    /** Unless a scene says otherwise: he walks east from x=20, water from WEST to EAST, the walk asked for ends at START + BLOCKS. */
    private static final int START = 20, LINE = 64, WEST = 40, EAST = 79, BLOCKS = 75;

    /** With logs and a bench in the bag he makes the boat, waits for the player, rows east, takes the boat back and walks on. */
    @GameTest(template = "large_search", timeoutTicks = 4000, skyAccess = true)
    public static void swimAnsweredWithWoodHeMakesABoatAndTheRoadGoesOn(GameTestHelper h) {
        Scene s = new Scene(h);
        s.oleg.setItem(0, new ItemStack(Items.OAK_LOG, 3));
        s.oleg.setItem(1, new ItemStack(Items.CRAFTING_TABLE));
        // A boat with a chest is no boat of two seats: it is not waited for.
        s.player.getInventory().add(new ItemStack(Items.OAK_CHEST_BOAT));
        h.succeedWhen(() -> {
            if (!s.asked) s.answer();
            h.assertTrue(s.rowed, "Not rowing yet: " + s.state());
            s.crossedAndWalkedOn(Items.OAK_BOAT);
        });
    }

    /** A boat in the bag and the player looking north: the course is that of the road, not of the player's eyes. */
    @GameTest(template = "large_search", timeoutTicks = 4000, skyAccess = true)
    public static void swimAnsweredHeRowsOnTheRoadsCourseNotThePlayersLook(GameTestHelper h) {
        Scene s = new Scene(h);
        s.oleg.setItem(0, new ItemStack(Items.BIRCH_BOAT));
        s.look = 180;
        h.succeedWhen(() -> {
            if (!s.asked) s.answer();
            h.assertTrue(s.rowed, "Not rowing yet: " + s.state());
            s.crossedAndWalkedOn(Items.BIRCH_BOAT);
        });
    }

    /** «Стоп» on the way and «продолжай»: at the water he asks aloud, though no order of the queue waits for the end of this walk. */
    @GameTest(template = "large_search", timeoutTicks = 1200, skyAccess = true)
    public static void theWalkTakenUpAgainAsksAloudAtTheWater(GameTestHelper h) {
        Scene s = new Scene(h);
        boolean[] on = {false};
        h.succeedWhen(() -> {
            if (!on[0]) {
                h.assertTrue(s.x() > START + 4, "Not on the way: " + s.state());
                h.assertTrue(CompanionEvents.executeAction(s.player, "stop", "", 1).success(), "«Стоп» refused");
                CompanionActionResult again = CompanionEvents.executeAction(s.player, "goal_resume", "", 1);
                h.assertTrue(again.success(), "«Продолжай» refused: " + again.message());
                on[0] = true;
                h.fail("going on");
            }
            h.assertTrue(s.heard.stream().filter(line -> line.contains("большая вода")).count() == 1, "Not asked aloud once: " + s.heard + " " + s.state());
        });
    }

    /** The shore is a slope six blocks high and he asks from up there: the water is looked for down below, and he goes down to it. */
    @GameTest(template = "large_search", timeoutTicks = 4000, skyAccess = true)
    public static void swimAnsweredOnASlopeOverTheWaterHeGoesDownAndCrosses(GameTestHelper h) {
        Scene s = new Scene(h, 40, 70, 109, "east", 80);
        s.hill(6);
        // The craft of a boat answers «плывём» without its recipe chain and the whole bag.
        String said = dev.aicompanion.client.CompanionDialogue.summarize(java.util.List.of(new dev.aicompanion.client.PlannedAction("row_boat", 0, 1, "ride:forward")),
                "Скрафтил 1 «Лодка из тёмного дуба». Цепочка: 4 Доски из тёмного дуба; 1 Лодка из тёмного дуба. В сумке: 39 Булыжник, 30 Стейк.");
        h.assertTrue(said.equals("Скрафтил 1 «Лодка из тёмного дуба»."), "Read out: " + said);
        s.oleg.setItem(0, new ItemStack(Items.OAK_BOAT));
        h.succeedWhen(() -> {
            if (!s.asked) {
                h.assertTrue(s.closed(), "Still walking: " + s.state());
                // Where the walk stops on a slope is a matter of its last step: the question counts from its top here.
                var at = h.absoluteVec(new net.minecraft.world.phys.Vec3(63.5, s.ground(63), LINE + .5));
                s.oleg.teleportTo(at.x, at.y, at.z);
                s.oleg.work.course.water.asked("east", 57, 1, 0, 0);
                h.assertFalse(CompanionBoatRoute.launches(s.oleg, h.getLevel(), new net.minecraft.world.phys.Vec3(1, 0, 0)).isEmpty(), "No water seen from the slope: " + s.state());
                s.answer();
            }
            s.crossedAndWalkedOn(Items.OAK_BOAT);
        });
    }

    /**
     * «Плывём» said well back from the water (ticket 306): near enough to answer his question, too far to see a bank from. He goes
     * back to the shore and crosses.
     */
    @GameTest(template = "large_search", timeoutTicks = 4000, skyAccess = true)
    public static void swimAnsweredWellBackFromTheWaterHeReturnsToTheShore(GameTestHelper h) { wellBack(h, false); }

    /** «Стоп» on that way back, a loaded save and «продолжай»: still back to the shore and across. */
    @GameTest(template = "large_search", timeoutTicks = 4000, skyAccess = true)
    public static void stopOnTheWayBackToTheShoreAndGoOn(GameTestHelper h) { wellBack(h, true); }

    private static void wellBack(GameTestHelper h, boolean stop) {
        Scene s = new Scene(h, 40, 70, 109, "east", 80);
        s.oleg.setItem(0, new ItemStack(Items.OAK_BOAT));
        double[] back = {0};
        boolean[] stopped = {!stop};
        h.succeedWhen(() -> {
            if (!s.asked) {
                h.assertTrue(s.closed(), "Still walking: " + s.state());
                back[0] = s.x() - 34;
                var at = h.absoluteVec(new net.minecraft.world.phys.Vec3(back[0], 3, LINE + .5));
                s.oleg.teleportTo(at.x, at.y, at.z);
                s.put(back[0] - 3, LINE);
                s.answer();
            }
            if (!stopped[0]) {
                h.assertTrue(s.x() > back[0] + 6, "Not on the way back: " + s.state());
                h.assertTrue(s.oleg.getVehicle() == null && s.x() < back[0] + 25, "Too late to stop: " + s.state());
                h.assertTrue(CompanionEvents.executeAction(s.player, "stop", "", 1).success(), "«Стоп» refused");
                s.oleg.readAdditionalSaveData(s.oleg.saveWithoutId(new net.minecraft.nbt.CompoundTag()));
                CompanionActionResult on = CompanionEvents.executeAction(s.player, "goal_resume", "", 1);
                h.assertTrue(on.success(), "«Продолжай» refused: " + on.message());
                stopped[0] = true;
                h.fail("going on");
            }
            s.crossedAndWalkedOn(Items.OAK_BOAT);
        });
    }

    /** «Стоп» in the middle of the water stops the boat; a loaded save and «продолжай» take it over to the end of the road. */
    @GameTest(template = "large_search", timeoutTicks = 4000, skyAccess = true)
    public static void stopOnTheWaterStopsAndGoOnFinishesTheRoad(GameTestHelper h) { stopOnTheWater(h, false); }

    /** With a long goal on hold «продолжай» still takes up the crossing broken off, whose boat work is a later one than the walk. */
    @GameTest(template = "large_search", timeoutTicks = 4000, skyAccess = true)
    public static void goOnTakesTheCrossingBeforeAGoal(GameTestHelper h) { stopOnTheWater(h, true); }

    private static void stopOnTheWater(GameTestHelper h, boolean goal) {
        Scene s = new Scene(h);
        s.oleg.setItem(0, new ItemStack(Items.OAK_BOAT));
        long[] stopped = {0};
        double[] at = {0};
        h.succeedWhen(() -> {
            if (!s.asked) {
                h.assertTrue(s.closed(), "Still walking: " + s.state());
                if (goal) {
                    h.assertTrue(CompanionEvents.executeAction(s.player, "pursue_goal", "defeat_ender_dragon", 0).success(), "No goal");
                    CompanionEvents.executeAction(s.player, "stop", "", 1);
                }
                s.answer();
            }
            if (stopped[0] == 0) {
                h.assertTrue(s.oleg.getVehicle() != null && s.x() > WEST + 10, "Not on the water: " + s.state());
                h.assertTrue(CompanionEvents.executeAction(s.player, "stop", "", 1).success(), "«Стоп» refused");
                stopped[0] = h.getTick();
                at[0] = s.x();
                h.fail("stopped");
            }
            if (stopped[0] > 0) {
                h.assertTrue(h.getTick() >= stopped[0] + 100, "Standing");
                h.assertTrue(Math.abs(s.x() - at[0]) < 3 && !s.oleg.hasActiveWorkOrder(), "«Стоп» did not stop him: " + s.state());
                var saved = s.oleg.saveWithoutId(new net.minecraft.nbt.CompoundTag());
                s.oleg.readAdditionalSaveData(saved);
                CompanionActionResult on = CompanionEvents.executeAction(s.player, "goal_resume", "", 1);
                h.assertTrue(on.success(), "«Продолжай» refused: " + on.message());
                stopped[0] = -1;
                h.fail("going on");
            }
            s.crossedAndWalkedOn(Items.OAK_BOAT);
        });
    }

    /** Another order after the question takes it off: «плывём» is then the plain boat order, and no walk follows it. */
    @GameTest(template = "large_search", timeoutTicks = 2400, skyAccess = true)
    public static void anOrderInBetweenTakesTheQuestionOff(GameTestHelper h) {
        Scene s = new Scene(h);
        s.oleg.setItem(0, new ItemStack(Items.OAK_LOG, 3));
        s.oleg.setItem(1, new ItemStack(Items.CRAFTING_TABLE));
        h.succeedWhen(() -> {
            h.assertTrue(s.closed(), "Still walking: " + s.state());
            h.assertTrue(CompanionEvents.executeAction(s.player, "come", "", 1).success(), "«Иди сюда» refused");
            CompanionEvents.executeAction(s.player, "row_boat", "ride:forward", 1);
            h.assertTrue(s.oleg.carriedCount("minecraft:oak_log") == 3, "He made a boat for a question taken off: " + s.state());
        });
    }

    /** Water wider than one look for a bank reaches: across it all the same. */
    @GameTest(template = "large_search", timeoutTicks = 4000, skyAccess = true)
    public static void swimAnsweredHeRowsAcrossAHundredBlocks(GameTestHelper h) {
        Scene s = new Scene(h, 10, 16, 117, "east", 112);
        s.oleg.setItem(0, new ItemStack(Items.OAK_BOAT));
        h.succeedWhen(() -> {
            if (!s.asked) s.answer();
            s.crossedAndWalkedOn(Items.OAK_BOAT);
        });
    }

    /** The player does not take the second seat: he does not row off without him. */
    @GameTest(template = "large_search", timeoutTicks = 2400, skyAccess = true)
    public static void theFerryDoesNotLeaveWithoutThePlayer(GameTestHelper h) {
        Scene s = new Scene(h);
        s.stays = true;
        s.oleg.setItem(0, new ItemStack(Items.OAK_BOAT));
        long[] since = {0};
        h.succeedWhen(() -> {
            if (!s.asked) s.answer();
            if (since[0] == 0) {
                h.assertTrue(s.oleg.getVehicle() instanceof Boat, "Not in the boat yet: " + s.state());
                since[0] = h.getTick();
            }
            h.assertTrue(h.getTick() >= since[0] + 300, "Waiting");
            h.assertTrue(s.oleg.getVehicle() instanceof Boat && s.x() < WEST + 6, "Did not wait for the player: " + s.state());
        });
    }

    /** «К крепости»: the water on the way of his eye is rowed over, and the walk goes on to the place. */
    @GameTest(template = "large_search", timeoutTicks = 6000, skyAccess = true)
    public static void swimAnsweredOnTheWayToTheStrongholdTheWalkGoesOn(GameTestHelper h) {
        Scene s = new Scene(h, START, WEST, EAST, "stronghold", 80);
        s.oleg.setItem(0, new ItemStack(Items.OAK_BOAT));
        h.succeedWhen(() -> {
            if (!s.asked) s.answer();
            h.assertTrue(s.rowed, "Not rowing yet: " + s.state());
            h.assertTrue(!s.oleg.hasActiveWorkOrder() && s.oleg.getLastTaskResult().contains("под нами"), "Not over the place: " + s.state());
            h.assertTrue(Math.abs(s.x() - (START + 80)) <= 8, "Not over the place: " + s.state());
        });
    }

    /** Two wide waters: after the first crossing he says the second question aloud. */
    @GameTest(template = "large_search", timeoutTicks = 4000, skyAccess = true)
    public static void theSecondWaterIsAskedAboutAloud(GameTestHelper h) {
        Scene s = new Scene(h, 6, 10, 44, "east", 112);
        for (int x = 63; x <= 101; x++) for (int z = 1; z < 127; z++) for (int y = 1; y <= 2; y++) h.setBlock(new BlockPos(x, y, z), Blocks.WATER);
        s.oleg.setItem(0, new ItemStack(Items.OAK_BOAT));
        h.succeedWhen(() -> {
            if (!s.asked) s.answer();
            h.assertTrue(s.rowed && s.heard.stream().anyMatch(line -> line.contains("Плывём")), "Not asked aloud: " + s.state() + s.heard);
        });
    }

    /** A rock in the water near the shore is not the other bank. */
    @GameTest(template = "large_search", timeoutTicks = 4000, skyAccess = true)
    public static void theFerryPassesAnIsletNearTheShore(GameTestHelper h) { islet(h, 57, 59, 67, 69); }

    /** Nor is an island aside of the course, at the corner of which there is no getting out. */
    @GameTest(template = "large_search", timeoutTicks = 4000, skyAccess = true)
    public static void theFerryPassesAnIslandAside(GameTestHelper h) { islet(h, 56, 66, 73, 79); }

    private static void islet(GameTestHelper h, int x0, int x1, int z0, int z1) {
        Scene s = new Scene(h, START, WEST, 90, "east", 85);
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) h.setBlock(new BlockPos(x, 2, z), Blocks.STONE);
        s.oleg.setItem(0, new ItemStack(Items.OAK_BOAT));
        h.succeedWhen(() -> {
            if (!s.asked) s.answer();
            s.crossedAndWalkedOn(Items.OAK_BOAT);
        });
    }

    /** A loaded save with both in the boat: the client's «продолжай» there is a helm order, and it takes them on. */
    @GameTest(template = "large_search", timeoutTicks = 4000, skyAccess = true)
    public static void aSaveLoadedOnTheWaterGoesOnAtTheHelmWord(GameTestHelper h) {
        Scene s = new Scene(h);
        s.oleg.setItem(0, new ItemStack(Items.OAK_BOAT));
        s.look = 180;
        boolean[] loaded = {false};
        h.succeedWhen(() -> {
            if (!s.asked) s.answer();
            if (!loaded[0]) {
                h.assertTrue(s.player.getVehicle() instanceof Boat && s.x() > WEST + 10, "Not on the water: " + s.state());
                s.oleg.readAdditionalSaveData(s.oleg.saveWithoutId(new net.minecraft.nbt.CompoundTag()));
                // Aboard with him at the oars the client makes «продолжай» a helm order (CompanionHeadingCommands.resumesRowing).
                CompanionActionResult on = CompanionEvents.executeAction(s.player, "row_turn", "resume", 1);
                h.assertTrue(on.success(), "«Продолжай» refused: " + on.message());
                loaded[0] = true;
                h.fail("going on");
            }
            s.crossedAndWalkedOn(Items.OAK_BOAT);
        });
    }

    /** An order refused on the water, «занят», does not take the road away. */
    @GameTest(template = "large_search", timeoutTicks = 4000, skyAccess = true)
    public static void anOrderRefusedOnTheWaterKeepsTheRoad(GameTestHelper h) {
        Scene s = new Scene(h);
        s.oleg.setItem(0, new ItemStack(Items.OAK_BOAT));
        s.oleg.setItem(2, new ItemStack(Items.COOKED_BEEF, 5));
        boolean[] asked = {false};
        h.succeedWhen(() -> {
            if (!s.asked) s.answer();
            if (!asked[0]) {
                h.assertTrue(s.player.getVehicle() instanceof Boat && s.x() > WEST + 10, "Not on the water: " + s.state());
                h.assertTrue(!CompanionEvents.executeAction(s.player, "give_items", "minecraft:cooked_beef", 1).success(), "Not refused");
                asked[0] = true;
                h.fail("asked");
            }
            s.crossedAndWalkedOn(Items.OAK_BOAT);
        });
    }

    /** The player in a boat of his own as he answers: he is asked out, and the course is still the road's. */
    @GameTest(template = "large_search", timeoutTicks = 4000, skyAccess = true)
    public static void swimAnsweredFromThePlayersOwnBoatKeepsTheCourse(GameTestHelper h) {
        Scene s = new Scene(h);
        s.look = 180;
        s.stays = true;
        long[] sat = {0};
        h.succeedWhen(() -> {
            if (sat[0] == 0) {
                h.assertTrue(s.closed(), "Still walking: " + s.state());
                s.player.startRiding(h.spawn(net.minecraft.world.entity.EntityType.BOAT, new net.minecraft.world.phys.Vec3(WEST + 1.5, 3, LINE + .5)));
                sat[0] = h.getTick();
                s.answer();
            }
            if (sat[0] > 0 && h.getTick() >= sat[0] + 40) {
                sat[0] = -1;
                s.player.stopRiding();
                s.put(WEST - 3, LINE);
                s.stays = false;
            }
            h.assertTrue(sat[0] < 0 && s.x() >= START + BLOCKS - 4 && !s.oleg.hasActiveWorkOrder(), "Not at the end of the road: " + s.state());
        });
    }

    /** «Стоп» before the player sits, then «плывём» once more, not «продолжай»: the same road. */
    @GameTest(template = "large_search", timeoutTicks = 4000, skyAccess = true)
    public static void swimAgainAfterStopTakesTheSameRoad(GameTestHelper h) {
        Scene s = new Scene(h);
        s.oleg.setItem(0, new ItemStack(Items.OAK_BOAT));
        s.look = 180;
        s.stays = true;
        long[] stopped = {0};
        h.succeedWhen(() -> {
            if (!s.asked) s.answer();
            if (stopped[0] == 0) {
                h.assertTrue(s.oleg.getVehicle() instanceof Boat, "Not in the boat yet: " + s.state());
                h.assertTrue(CompanionEvents.executeAction(s.player, "stop", "", 1).success(), "«Стоп» refused");
                stopped[0] = h.getTick();
                h.fail("stopped");
            }
            if (stopped[0] > 0 && h.getTick() >= stopped[0] + 100) {
                stopped[0] = -1;
                s.stays = false;
                CompanionActionResult again = CompanionEvents.executeAction(s.player, "row_boat", "ride:forward", 1);
                h.assertTrue(again.success(), "«Плывём» refused: " + again.message());
            }
            h.assertTrue(stopped[0] < 0, "Standing");
            s.crossedAndWalkedOn(Items.OAK_BOAT);
        });
    }

    /** A far shore two blocks high: he says so; «причали» brings them back, and the road is still his. */
    @GameTest(template = "large_search", timeoutTicks = 5000, skyAccess = true)
    public static void aShoreTooHighIsSaidAndTheRoadKept(GameTestHelper h) {
        Scene s = new Scene(h);
        for (int x = EAST + 1; x < 127; x++) for (int z = 1; z < 127; z++) for (int y = 3; y <= 4; y++) h.setBlock(new BlockPos(x, y, z), Blocks.STONE);
        s.oleg.setItem(0, new ItemStack(Items.OAK_BOAT));
        int[] step = {0};
        h.succeedWhen(() -> {
            if (!s.asked) s.answer();
            if (step[0] == 0) {
                h.assertTrue(s.heard.stream().anyMatch(line -> line.contains("дорогу не забуду")), "Said nothing of the road: " + s.state() + s.heard);
                CompanionActionResult dock = CompanionEvents.executeAction(s.player, "row_turn", "dock", 1);
                h.assertTrue(dock.success(), "«Причали» refused: " + dock.message());
                step[0] = 1;
                h.fail("docking");
            }
            h.assertTrue(!s.oleg.hasActiveWorkOrder() && !s.oleg.isPassenger(), "Still docking: " + s.state());
            CompanionActionResult on = CompanionEvents.executeAction(s.player, "goal_resume", "", 1);
            h.assertTrue(on.success() && s.oleg.hasActiveWorkOrder(), "The road is forgotten: " + on.message());
        });
    }

    /** The player jumps out a few blocks short of the far shore: he says the road is kept, and «продолжай» takes it up. */
    @GameTest(template = "large_search", timeoutTicks = 4000, skyAccess = true)
    public static void theRoadIsKeptWhenThePlayerJumpsOutShort(GameTestHelper h) {
        Scene s = new Scene(h);
        s.oleg.setItem(0, new ItemStack(Items.OAK_BOAT));
        int[] step = {0};
        h.succeedWhen(() -> {
            if (!s.asked) s.answer();
            if (step[0] == 0) {
                h.assertTrue(s.player.getVehicle() instanceof Boat && s.x() > EAST - 12, "Not near the far shore: " + s.state());
                s.player.stopRiding();
                s.put(EAST + 3, LINE);
                s.stays = true;
                step[0] = 1;
                h.fail("out");
            }
            if (step[0] == 1) {
                h.assertTrue(s.heard.stream().anyMatch(line -> line.contains("«продолжай»")) && !s.oleg.hasActiveWorkOrder(), "Said nothing: " + s.state() + s.heard);
                step[0] = 2;
                h.fail("said");
            }
            if (step[0] == 2) {
                CompanionActionResult on = CompanionEvents.executeAction(s.player, "goal_resume", "", 1);
                h.assertTrue(on.success(), "«Продолжай» refused: " + on.message());
                s.stays = false;
                step[0] = 3;
                h.fail("going on");
            }
            h.assertTrue(s.x() >= START + BLOCKS - 4 && !s.oleg.hasActiveWorkOrder(), "Not at the end of the road: " + s.state());
        });
    }

    /** A stone floor two thick, a strip of water two deep across the whole arena, he and the player on the west bank. */
    static final class Scene {
        final GameTestHelper test;
        final CompanionEntity oleg;
        final ServerPlayer player;
        boolean asked, rowed, stays, follows;
        private final int west, east, start, blocks;
        float look = -90;
        /** What he has said aloud. */
        final java.util.List<String> heard = new java.util.ArrayList<>();
        private int line, rise;
        private final long walk;

        Scene(GameTestHelper h) { this(h, START, WEST, EAST, "east", BLOCKS); }

        /** {@code item}: where he leads, {@code blocks} from {@code start}; to the stronghold, a place so far east. */
        Scene(GameTestHelper h, int start, int west, int east, String item, int blocks) {
            test = h; this.start = start; this.west = west; this.east = east; this.blocks = blocks;
            for (int x = 0; x < 128; x++) for (int z = 0; z < 128; z++) {
                boolean border = x == 0 || x == 127 || z == 0 || z == 127;
                h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
                for (int y = 1; y <= 2; y++)
                    h.setBlock(new BlockPos(x, y, z), border ? Blocks.BEDROCK : x >= west && x <= east ? Blocks.WATER : Blocks.STONE);
                if (border) for (int y = 3; y <= 5; y++) h.setBlock(new BlockPos(x, y, z), Blocks.BEDROCK);
            }
            oleg = h.spawn(AICompanionMod.COMPANION.get(), start, 3, LINE);
            player = h.makeMockServerPlayerInLevel();
            put(start - 3, LINE);
            oleg.setOwnerId(player.getUUID());
            player.getPersistentData().putUUID("aicompanion:canonical_companion", oleg.getUUID());
            CompanionEvents.getOwnedCompanion(player);
            oleg.setSearchRadius(60);
            boolean stronghold = "stronghold".equals(item);
            if (stronghold) {
                oleg.work.course.under.place = h.absolutePos(new BlockPos(start + blocks, 0, LINE));
                // The arena is too short for 192: after the crossing he would head past its wall (as CompanionEyeCourseTests set it).
                CompanionCourse.secondThrow = 40;
            }
            h.onEachTick(this::play);
            // The eyes are given before the walk begins.
            if (stronghold) oleg.setItem(1, new ItemStack(Items.ENDER_EYE, 20));
            h.assertTrue(CompanionEvents.executeAction(player, "walk_heading", item, stronghold ? 0 : blocks).success(), "Walk not accepted");
            walk = oleg.activeWorkId();
        }

        double x() { return oleg.getX() - test.absolutePos(BlockPos.ZERO).getX(); }

        String state() {
            return oleg.blockPosition().subtract(test.absolutePos(BlockPos.ZERO)).toShortString() + " riding " + oleg.getVehicle()
                    + " «" + oleg.getLastTaskResult() + "»";
        }

        /** The walk has come to the water and asked. */
        boolean closed() {
            var result = oleg.workResult(walk);
            return result != null && result.message().contains("Плывём") && !oleg.hasActiveWorkOrder();
        }

        /** The player's «плывём», given the way the local command gives it. */
        void answer() {
            test.assertTrue(closed(), "Still walking: " + state());
            for (String word : new String[]{"Плывём", "Плыви"})
                test.assertTrue("companion work row_boat 1 ride:forward".equals(CompanionLocalCommands.route(word, "Олег")), "Not the boat order: " + word);
            CompanionActionResult again = CompanionEvents.executeAction(player, "row_boat", "ride:forward", 1);
            test.assertTrue(again.success(), "«Плывём» refused: " + again.message());
            asked = true;
            test.fail("answered");
        }

        void crossedAndWalkedOn(Item boat) {
            test.assertTrue(x() >= start + blocks - 4 && !oleg.hasActiveWorkOrder(), "Not at the end of the road: " + state());
            test.assertTrue(oleg.carriedCount(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(boat).toString()) == 1,
                    "The boat is not back in the bag: " + oleg.getStoredItemsSummary());
            test.assertTrue(test.getLevel().getEntitiesOfClass(Boat.class, oleg.getBoundingBox().inflate(128)).isEmpty(), "A boat left behind");
        }

        /** The west bank rises to so many blocks over the water, a block a step from the edge; the two of them stand on it. */
        void hill(int blocks) {
            rise = blocks;
            for (int x = 1; x < west; x++) for (int z = 1; z < 127; z++) for (int y = 3; y < ground(x); y++) test.setBlock(new BlockPos(x, y, z), Blocks.STONE);
            var at = test.absoluteVec(new net.minecraft.world.phys.Vec3(start + .5, ground(start), LINE + .5));
            oleg.teleportTo(at.x, at.y, at.z);
            put(start - 3, LINE);
        }

        double ground(double x) { return 3 + Math.clamp(west - 1 - (int) Math.floor(x), 0, rise); }

        private void put(double x, double z) {
            var at = test.absoluteVec(new net.minecraft.world.phys.Vec3(x + .5, ground(x), z + .5));
            player.teleportTo(at.x, at.y, at.z);
        }

        /** The player: keeps behind him on land, takes the second seat when asked to, gets out when he says they have arrived. */
        private void play() {
            player.setYRot(look);
            player.setYHeadRot(look);
            if (oleg.autonomyLineSerial() != line) { line = oleg.autonomyLineSerial(); heard.add(oleg.autonomyLine()); }
            String status = oleg.getLastTaskResult();
            if (player.getVehicle() instanceof Boat seat) {
                rowed |= seat.getX() - test.absolutePos(BlockPos.ZERO).getX() > west + 8;
                if (status.startsWith("Приплыли.")) {
                    player.stopRiding();
                    put(x() + 2, oleg.getZ() - test.absolutePos(BlockPos.ZERO).getZ() + 2);
                }
            } else if (stays) {
                return;
            } else if (oleg.getVehicle() instanceof Boat seat) {
                if (status.startsWith("Жду тебя на втором месте")) player.startRiding(seat);
            } else if (x() < west - 1 || x() > east + 2 || follows && oleg.onGround() && !oleg.isInWater()) put(x() - 3, oleg.getZ() - test.absolutePos(BlockPos.ZERO).getZ() - .5);
        }
    }
}
