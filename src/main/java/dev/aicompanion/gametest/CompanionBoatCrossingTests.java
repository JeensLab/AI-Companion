package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionServerPlanPort;
import dev.aicompanion.entity.CompanionActionResult;
import dev.aicompanion.entity.CompanionBoatCrossing;
import dev.aicompanion.entity.CompanionBoatSeats;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.entity.CompanionMarkerBoard;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.NetherPortalBlock;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer;
import net.minecraft.world.level.levelgen.structure.structures.BuriedTreasurePieces;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionBoatCrossingTests {
    private CompanionBoatCrossingTests() { }

    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 650, batch = "boat_crossing_bank")
    public static void rowsAroundAnObstacleAndReturnsTheSameBoat(GameTestHelper h) {
        var scene = new Crossing(h, true, true);
        long workId = scene.order("Олег, переплыви сам на лодке на восток.");
        Boat[] seat = {null};
        boolean[] paddled = {false}, turned = {false}, landed = {false};
        h.onEachTick(() -> {
            if (scene.oleg.getVehicle() instanceof Boat boat) {
                seat[0] = boat;
                var relative = scene.relative(boat);
                paddled[0] |= boat.getPaddleState(0) && boat.getPaddleState(1);
                turned[0] |= relative.x > 11 && relative.x < 17 && Math.abs(relative.z - 10.5) > 1.5;
            } else if (seat[0] != null && scene.relative(scene.oleg).x >= 26 && scene.oleg.onGround()) {
                landed[0] = true;
            }
        });
        h.succeedWhen(() -> {
            var result = scene.oleg.workResult(workId);
            h.assertTrue(result != null && result.success(), scene.state() + " / " + result);
            h.assertTrue(paddled[0] && turned[0] && landed[0], "Never saw paddling, a turn, or a dry landing");
            h.assertTrue(seat[0].isRemoved() && scene.oleg.countItem(Items.BAMBOO_RAFT) == 1, "The original raft did not return exactly once");
            h.assertTrue(scene.oleg.isFollowing() && !scene.oleg.isPassenger(), "Following did not resume");
        });
    }

    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 650, batch = "boat_crossing_look_right")
    public static void startsToTheRightOfThePlayersLook(GameTestHelper h) {
        var scene = new Crossing(h, true, false);
        scene.player.setYRot(-90);
        long id = scene.order("Олег, переплыви сам на лодке правее.");
        Vec3[] landed = {null};
        h.onEachTick(() -> {
            Vec3 pos = scene.relative(scene.oleg);
            if (landed[0] == null && !scene.oleg.isPassenger() && pos.x >= 26 && scene.oleg.onGround()) landed[0] = pos;
        });
        h.succeedWhen(() -> {
            var result = scene.oleg.workResult(id);
            h.assertTrue(result != null && result.success(), scene.state() + " / " + result);
            h.assertTrue(landed[0] != null && landed[0].z >= 13.5, "Landed straight ahead or to the left: " + landed[0]);
        });
    }

    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 650, batch = "boat_crossing_stop")
    public static void stopsAfloatAndUsesSameBoatOnTheNextCommand(GameTestHelper h) {
        var scene = new Crossing(h, true, false);
        scene.player.setYRot(-90);
        long first = scene.order("Переплыви сам на лодке");
        scene.player.setYRot(90);
        Boat[] seat = {null};
        Vec3[] stopped = {null};
        long[] second = {0};
        h.startSequence()
                .thenWaitUntil(() -> {
                    h.assertTrue(scene.oleg.getVehicle() instanceof Boat && scene.relative(scene.oleg).x >= 15, scene.state());
                })
                .thenExecute(() -> {
                    seat[0] = (Boat) scene.oleg.getVehicle();
                    var stop = CompanionEvents.executeAction(scene.player, "stop", "", 1);
                    stopped[0] = seat[0].position();
                    h.assertTrue(stop.success() && scene.oleg.workResult(first).status() == CompanionActionResult.Status.CANCELLED, stop.message());
                })
                .thenIdle(20)
                .thenExecute(() -> {
                    h.assertTrue(scene.oleg.getVehicle() == seat[0] && seat[0].position().distanceToSqr(stopped[0]) < .1
                            && !seat[0].getPaddleState(0), "Stopped boat moved or Oleg went into the water");
                    h.assertTrue(scene.oleg.countItem(Items.BAMBOO_RAFT) == 0, "Stop created a second raft item");
                    second[0] = scene.order("Переплыви сам на лодке на восток");
                    h.assertTrue(scene.oleg.getVehicle() == seat[0], "Did not reuse the original raft");
                })
                .thenWaitUntil(() -> {
                    var result = scene.oleg.workResult(second[0]);
                    h.assertTrue(result != null && result.success() && scene.oleg.countItem(Items.BAMBOO_RAFT) == 1, scene.state() + " / " + result);
                })
                .thenSucceed();
    }

    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 650, batch = "boat_crossing_left")
    public static void takesALeftCorrectionRelativeToTheCourse(GameTestHelper h) {
        steer(h, "Олег, чуть левее!", "left", -1, 2.6);
    }

    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 650, batch = "boat_crossing_right")
    public static void takesASharpRightCorrectionRelativeToTheCourse(GameTestHelper h) {
        steer(h, "Греби сильно на право.", "hard_right", 1, 4.5);
    }

    private static void steer(GameTestHelper h, String phrase, String side, int sign, double minShift) {
        var scene = new Crossing(h, true, false);
        // Look away from the route: a correction is relative to the boat's course, never the player's current view.
        scene.player.setYRot(90);
        String command = CompanionLocalCommands.route(phrase, "Олег");
        h.assertTrue(("companion work row_turn 1 " + side).equals(command)
                && !CompanionLocalCommands.cancelsPlans(command), "The correction is not immediate local work: " + command);
        var action = CompanionLocalCommands.action(command);
        var refused = CompanionEvents.executeAction(scene.player, action.type(), action.item(), action.count());
        h.assertTrue(!refused.success() && !scene.oleg.hasActiveWorkOrder(), "A bare correction started a crossing");
        long id = scene.order("Переплыви сам на лодке на восток");
        Boat[] seat = {null};
        Vec3[] start = {null}, landed = {null};
        h.onEachTick(() -> {
            Vec3 position = scene.relative(scene.oleg);
            if (start[0] == null && scene.oleg.getVehicle() instanceof Boat boat && position.x >= 14) {
                seat[0] = boat;
                start[0] = position;
                var answer = CompanionEvents.executeAction(scene.player, action.type(), action.item(), action.count());
                h.assertTrue(answer.success() && scene.oleg.activeWorkId() == id && scene.oleg.getVehicle() == boat, answer.message());
            } else if (start[0] != null && landed[0] == null && !scene.oleg.isPassenger() && position.x >= 26 && scene.oleg.onGround()) {
                landed[0] = position;
            }
        });
        h.succeedWhen(() -> {
            var result = scene.oleg.workResult(id);
            h.assertTrue(result != null && result.success(), scene.state() + " / " + result);
            h.assertTrue(landed[0] != null && sign * (landed[0].z - start[0].z) >= minShift,
                    "Landed on the wrong side of the original course: " + start[0] + " -> " + landed[0]);
            h.assertTrue(seat[0].isRemoved() && scene.oleg.countItem(Items.BAMBOO_RAFT) == 1, "The original boat did not return once");
        });
    }

    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 650, batch = "boat_crossing_turn_blocked")
    public static void keepsTheCourseIfThereIsNoSafeBankOnTheRequestedSide(GameTestHelper h) {
        var scene = new Crossing(h, true, false);
        for (int x = 7; x <= 25; x++) for (int y = 1; y <= 5; y++) for (int z : new int[]{8, 13})
            h.setBlock(new BlockPos(x, y, z), Blocks.STONE);
        long id = scene.order("Переплыви сам на лодке на восток");
        boolean[] requested = {false}, explained = {false};
        h.onEachTick(() -> {
            if (!requested[0] && scene.oleg.isPassenger() && scene.relative(scene.oleg).x >= 14) {
                requested[0] = true;
                var result = CompanionEvents.executeAction(scene.player, "row_turn", "left", 1);
                h.assertTrue(result.success(), result.message());
            }
            explained[0] |= scene.oleg.autonomyLine().contains("Продолжаю прежним курсом.");
        });
        h.succeedWhen(() -> {
            var result = scene.oleg.workResult(id);
            h.assertTrue(result != null && result.success() && requested[0] && explained[0], scene.state() + " / " + result);
            h.assertTrue(scene.oleg.countItem(Items.BAMBOO_RAFT) == 1, "The original course did not recover the raft");
        });
    }

    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 750, batch = "boat_crossing_landmark")
    public static void headsForThePointedLandmarkAcrossTheWater(GameTestHelper h) {
        var scene = new Crossing(h, true, false);
        scene.mountain(10);
        // A dry island is in the direction of the mountain. The order is for the shore near the mountain itself.
        for (int x = 12; x <= 13; x++) for (int z = 10; z <= 11; z++) for (int y = 1; y <= 3; y++)
            h.setBlock(new BlockPos(x, y, z), Blocks.STONE);
        scene.player.setXRot(-90);
        var missing = CompanionEvents.executeAction(scene.player, CompanionBoatCrossing.ACTION, "landmark", 1);
        h.assertTrue(!missing.success() && missing.message().contains("прицел") && scene.oleg.countItem(Items.BAMBOO_RAFT) == 1, missing.message());
        scene.lookAt(new Vec3(28.5, 8, 10.5));
        long id = scene.order("Олег, переплыви сам на лодке к той горе");
        Vec3[] landed = {null};
        boolean[] sailing = {false};
        h.onEachTick(() -> {
            sailing[0] |= scene.oleg.isPassenger();
            if (sailing[0] && landed[0] == null && !scene.oleg.isPassenger() && scene.oleg.onGround())
                landed[0] = scene.relative(scene.oleg);
        });
        h.succeedWhen(() -> {
            var result = scene.oleg.workResult(id);
            h.assertTrue(result != null && result.success(), scene.state() + " / " + result);
            h.assertTrue(landed[0] != null && landed[0].x >= 26, "Landed at the nearby island instead of the mountain: " + landed[0]);
        });
    }

    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 750, batch = "boat_crossing_landmark_turn")
    public static void canPointOutADifferentLandmarkWhileHeRows(GameTestHelper h) {
        var scene = new Crossing(h, true, false);
        scene.mountain(15);
        long id = scene.order("Переплыви сам на лодке на восток");
        String command = CompanionLocalCommands.route("К тому склону!", "Олег");
        h.assertTrue("companion work row_turn 1 landmark".equals(command), "Not a local correction: " + command);
        var action = CompanionLocalCommands.action(command);
        Vec3[] landed = {null};
        boolean[] issued = {false};
        h.onEachTick(() -> {
            Vec3 pos = scene.relative(scene.oleg);
            if (!issued[0] && scene.oleg.isPassenger() && pos.x >= 14) {
                issued[0] = true;
                scene.lookAt(new Vec3(28.5, 8, 15.5));
                var answer = CompanionEvents.executeAction(scene.player, action.type(), action.item(), action.count());
                h.assertTrue(answer.success() && scene.oleg.activeWorkId() == id, answer.message());
            } else if (issued[0] && landed[0] == null && !scene.oleg.isPassenger() && pos.x >= 26 && scene.oleg.onGround()) {
                landed[0] = pos;
            }
        });
        h.succeedWhen(() -> {
            var result = scene.oleg.workResult(id);
            h.assertTrue(result != null && result.success(), scene.state() + " / " + result);
            h.assertTrue(landed[0] != null && landed[0].z >= 14.5, "Landed away from the new landmark: " + landed[0]);
        });
    }

    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 800, batch = "boat_crossing_coast")
    public static void followsTheShoreWithRoomBetweenTheBoatAndLand(GameTestHelper h) {
        var scene = new Crossing(h, true, false);
        scene.coast(false);
        scene.player.setYRot(0);
        long id = scene.order("Олег, плыви сам вдоль берега.");
        int[] samples = {0};
        Vec3[] landing = {null};
        h.onEachTick(() -> {
            Vec3 position = scene.relative(scene.oleg);
            if (scene.oleg.isPassenger() && position.z >= 15 && position.z <= 28) {
                samples[0]++;
                h.assertTrue(position.x >= 15.7 && position.x <= 17.7, "Lost the ten-block cruising distance from the coast at " + position);
            } else if (!scene.oleg.isPassenger() && position.z >= 30 && scene.oleg.onGround() && landing[0] == null) {
                landing[0] = position;
            }
        });
        h.succeedWhen(() -> {
            var result = scene.oleg.workResult(id);
            h.assertTrue(result != null && result.success(), scene.state() + " / " + result);
            h.assertTrue(samples[0] > 15 && landing[0] != null && scene.oleg.countItem(Items.BAMBOO_RAFT) == 1,
                    "Did not cruise along the bank and recover the boat");
        });
    }

    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 1200, batch = "boat_coast_custom_setback")
    public static void changesTheCoastalSetbackDuringTheSameRide(GameTestHelper h) {
        var scene = new Crossing(h, true, false);
        scene.coast(false);
        scene.player.setYRot(0);
        Boat boat = h.spawn(EntityType.BOAT, new Vec3(8.5, 2.75, 13.5));
        h.assertTrue(!CompanionBoatCrossing.validOrder("ride:coast:1", 1, "near_player", "auto")
                && !CompanionBoatCrossing.validOrder("ride:coast:25", 1, "near_player", "auto"), "Unsafe or unbounded setback passed validation");
        h.assertTrue("companion work row_boat 1 ride:coast:5".equals(CompanionLocalCommands.route("Плыви на отступе 5 блоков", "Олег")),
                "The numeric setback did not become a boat order");
        long id = scene.order("Плыви вдоль берега в пяти блоках");
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(boat.getControllingPassenger() == scene.oleg, scene.state()))
                .thenExecute(() -> h.assertTrue(scene.player.startRiding(boat), "The player could not board"))
                .thenWaitUntil(() -> h.assertTrue(CompanionBoatSeats.waitingForReady(scene.oleg, scene.player), scene.state()))
                .thenExecute(() -> h.assertTrue(scene.ready(true).success(), "The coastal ride did not start"))
                .thenWaitUntil(() -> h.assertTrue(scene.relative(boat).z > 19 && nearSetback(scene, boat, 5), scene.state()))
                .thenExecute(() -> {
                    scene.player.setYRot(180);
                    scene.changeCourse("Держись в двадцати блоках от берега", "coast:20");
                })
                .thenWaitUntil(() -> h.assertTrue(scene.relative(boat).z > 22 && nearSetback(scene, boat, 20), scene.state()))
                .thenExecuteFor(14, () -> h.assertTrue(nearSetback(scene, boat, 20), "The twenty-block contour was not held: " + scene.relative(boat)))
                .thenExecute(() -> scene.changeCourse("Плыви вдоль берега", "coast"))
                .thenWaitUntil(() -> h.assertTrue(nearSetback(scene, boat, 10) && scene.player.getVehicle() == boat
                        && scene.oleg.activeWorkId() == id, "The default setback did not resume on the same ride: " + scene.state()))
                .thenSucceed();
    }

    private static boolean nearSetback(Crossing scene, Boat boat, int distance) {
        // The straight bank ends at x=7. Water routes track block centers.
        return boat.getPaddleState(0) && Math.abs(scene.relative(boat).x - 6.5 - distance) < 1.2;
    }

    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 1150, batch = "boat_coast_open_gap")
    public static void regainsTheCoastFromTheMiddleOfAWideMouth(GameTestHelper h) {
        var scene = new Crossing(h, true, false);
        scene.coast(false);
        for (int x = 7; x <= 69; x++) for (int z = 1; z <= 62; z++) {
            h.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
            for (int y = 1; y <= 3; y++) h.setBlock(new BlockPos(x, y, z), y <= 2 ? Blocks.WATER : Blocks.AIR);
        }
        Boat boat = h.spawn(EntityType.BOAT, new Vec3(38.5, 2.75, 22.5));
        boat.getPersistentData().putUUID("aicompanion:crossing_boat", scene.oleg.getUUID());
        h.assertTrue(scene.oleg.startRiding(boat, true), "Could not set up the existing helm");
        scene.player.setYRot(0);
        long id = scene.order("Садись за вёсла");
        h.startSequence()
                .thenExecute(() -> h.assertTrue(scene.player.startRiding(boat), "The player could not board"))
                .thenWaitUntil(() -> h.assertTrue(CompanionBoatSeats.waitingForReady(scene.oleg, scene.player), scene.state()))
                .thenExecute(() -> scene.changeCourse("Плыви вдоль берега", "coast"))
                .thenWaitUntil(() -> h.assertTrue(nearSetback(scene, boat, 10) && scene.relative(boat).z > 25
                        && scene.player.getVehicle() == boat && scene.oleg.activeWorkId() == id, scene.state()))
                .thenSucceed();
    }

    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 1150, batch = "boat_coast_avoids_river")
    public static void crossesTheMouthWithoutEnteringTheRiverOnRequest(GameTestHelper h) {
        var scene = new Crossing(h, true, false);
        scene.coast(false);
        scene.riverBiome(new BlockPos(6, 1, 3), new BlockPos(54, 5, 54), "ocean");
        scene.riverBiome(new BlockPos(6, 1, 26), new BlockPos(22, 5, 32), "river");
        Boat boat = h.spawn(EntityType.BOAT, new Vec3(8.5, 2.75, 10.5));
        scene.player.setYRot(0);
        long id = scene.order("Плыви вдоль берега");
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(boat.getControllingPassenger() == scene.oleg, scene.state()))
                .thenExecute(() -> h.assertTrue(scene.player.startRiding(boat), "The player could not board"))
                .thenWaitUntil(() -> h.assertTrue(CompanionBoatSeats.waitingForReady(scene.oleg, scene.player), scene.state()))
                .thenExecute(() -> h.assertTrue(scene.ready(true).success(), "The coastal ride did not start"))
                .thenWaitUntil(() -> h.assertTrue(nearSetback(scene, boat, 10) && scene.relative(boat).z >= 16, scene.state()))
                .thenExecute(() -> {
                    scene.changeCourse("В реки не заплывай", "coast_ocean");
                    h.onEachTick(() -> h.assertTrue(!h.getLevel().getBiome(boat.blockPosition()).is(BiomeTags.IS_RIVER),
                            "The coastal ride entered the river: " + scene.relative(boat)));
                })
                .thenWaitUntil(() -> h.assertTrue(scene.relative(boat).z > 37 && nearSetback(scene, boat, 10)
                        && scene.player.getVehicle() == boat && scene.oleg.activeWorkId() == id, scene.state()))
                .thenSucceed();
    }

    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 900, batch = "boat_crossing_coast_turn")
    public static void redirectsAnActiveCrossingAlongTheCoast(GameTestHelper h) {
        var scene = new Crossing(h, true, false);
        scene.coast(false);
        h.assertTrue(CompanionBoatCrossing.retarget(scene.player, "coast", "auto") == null, "Without a crossing, the command must be queued normally");
        long id = scene.order("Переплыви сам на лодке на восток");
        scene.player.setYRot(0);
        boolean[] redirected = {false};
        Vec3[] landed = {null};
        h.onEachTick(() -> {
            Vec3 at = scene.relative(scene.oleg);
            if (!redirected[0] && scene.oleg.isPassenger() && at.x >= 14) {
                redirected[0] = true;
                var answer = CompanionBoatCrossing.retarget(scene.player, "coast", "auto");
                h.assertTrue(answer != null && answer.success() && scene.oleg.activeWorkId() == id, "The original work did not accept the change");
            }
            if (redirected[0] && !scene.oleg.isPassenger() && scene.oleg.onGround() && at.z >= 30 && landed[0] == null) landed[0] = at;
        });
        h.succeedWhen(() -> {
            var result = scene.oleg.workResult(id);
            h.assertTrue(result != null && result.success() && landed[0] != null && landed[0].x < 7, scene.state() + " / " + result);
        });
    }

    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 1200, batch = "boat_crossing_island")
    public static void roundsThePointedIslandBeforeLanding(GameTestHelper h) {
        var scene = new Crossing(h, true, false);
        scene.coast(true);
        scene.lookAt(new Vec3(31.5, 5.5, 31.5));
        long id = scene.order("Давай оплыви сам этот остров.");
        boolean[] sides = new boolean[4];
        h.onEachTick(() -> {
            if (!scene.oleg.isPassenger()) return;
            Vec3 at = scene.relative(scene.oleg);
            sides[0] |= at.x < 20.5 && at.z >= 28 && at.z <= 34;
            sides[1] |= at.x > 43.5 && at.z >= 28 && at.z <= 34;
            sides[2] |= at.z < 19.5 && at.x >= 29 && at.x <= 35;
            sides[3] |= at.z > 42.5 && at.x >= 29 && at.x <= 35;
        });
        h.succeedWhen(() -> {
            var result = scene.oleg.workResult(id);
            h.assertTrue(result != null && result.success(), scene.state() + " / " + result);
            h.assertTrue(sides[0] && sides[1] && sides[2] && sides[3] && scene.oleg.countItem(Items.BAMBOO_RAFT) == 1,
                    "Did not sail past all four sides: " + java.util.Arrays.toString(sides));
        });
    }

    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 1000, batch = "boat_passenger_borrowed")
    public static void drivesTheExistingBoatWithThePlayerInTheRearSeat(GameTestHelper h) {
        var scene = new Crossing(h, true, false);
        scene.coast(false);
        scene.oleg.setItem(0, ItemStack.EMPTY);
        scene.player.setYRot(0);
        Boat boat = h.spawn(EntityType.BOAT, new Vec3(8.5, 2.75, 10.5));
        long id = scene.order("Всё норм брат покатай меня на лодке вдоль берега поплыли");
        Vec3[] beforeBoarding = {null};
        Vec3[] atDock = {null};
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(scene.oleg.getVehicle() == boat && scene.oleg.autonomyLine().contains("Садись вторым"), scene.state()))
                .thenExecute(() -> beforeBoarding[0] = boat.position())
                .thenIdle(15)
                .thenExecute(() -> {
                    h.assertTrue(boat.position().subtract(beforeBoarding[0]).horizontalDistanceSqr() < .01, "Started before the player boarded");
                    h.assertTrue(!scene.ready(true).success(), "Readiness was accepted from the shore");
                    h.assertTrue(scene.player.startRiding(boat), "The player could not take the free seat");
                    h.assertTrue(boat.getPassengers().equals(java.util.List.of(scene.oleg, scene.player))
                            && boat.getControllingPassenger() == scene.oleg, "Vanilla promoted the player to the front seat");
                })
                .thenWaitUntil(() -> h.assertTrue(CompanionBoatSeats.waitingForReady(scene.oleg, scene.player)
                        && scene.oleg.autonomyLine().startsWith("Готов?"), scene.state()))
                .thenExecute(() -> h.assertTrue(scene.ready(false).success(), "Could not ask Oleg to wait"))
                .thenIdle(18)
                .thenExecute(() -> {
                    h.assertTrue(!boat.getPaddleState(0) && boat.position().subtract(beforeBoarding[0]).horizontalDistanceSqr() < .01,
                            "Moved before the passenger confirmed");
                    h.assertTrue(scene.ready(true).success(), "Could not confirm the ride");
                })
                .thenWaitUntil(() -> h.assertTrue(scene.relative(boat).z >= 17 && boat.getPaddleState(0)
                        && scene.player.getVehicle() == boat && scene.oleg.activeWorkId() == id, scene.state()))
                .thenWaitUntil(() -> h.assertTrue(scene.relative(boat).z >= 37 && scene.relative(boat).x >= 15.7 && boat.getPaddleState(0)
                        && !scene.oleg.autonomyLine().contains("Приплыли"), "The boat docked after its first section: " + scene.state()))
                .thenExecute(() -> scene.dock())
                .thenWaitUntil(() -> h.assertTrue(scene.player.getVehicle() == boat && scene.oleg.autonomyLine().contains("Приплыли"), scene.state()))
                .thenExecute(() -> {
                    atDock[0] = boat.position();
                    String command = CompanionLocalCommands.route("Я не просил причаливать, плыви вдоль берега", "Олег");
                    h.assertTrue("companion work row_boat 1 ride:coast".equals(command), "The request did not keep passenger mode");
                    var answer = CompanionBoatCrossing.retarget(scene.player, CompanionLocalCommands.action(command).item(), "auto");
                    h.assertTrue(answer != null && answer.success(), "Could not leave the dock with the player still aboard");
                })
                .thenWaitUntil(() -> h.assertTrue(scene.oleg.activeWorkId() == id && boat.getPaddleState(0)
                        && boat.position().subtract(atDock[0]).horizontalDistanceSqr() > 1, "The boat did not leave the dock"))
                .thenExecute(() -> scene.dock())
                .thenWaitUntil(() -> h.assertTrue(scene.player.getVehicle() == boat && scene.oleg.autonomyLine().contains("Приплыли"), scene.state()))
                .thenExecute(() -> {
                    h.assertTrue(scene.relative(boat).z >= 30 && !boat.getPaddleState(0) && boat.isAlive(), "The boat did not stop safely at the destination");
                    scene.player.stopRiding();
                })
                .thenWaitUntil(() -> {
                    var result = scene.oleg.workResult(id);
                    h.assertTrue(result != null && result.success() && boat.isAlive() && !scene.oleg.isPassenger(), scene.state());
                    h.assertTrue(scene.oleg.countItem(Items.OAK_BOAT) == 0, "The borrowed boat was packed away");
                })
                .thenSucceed();
    }

    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 900, batch = "boat_passenger_own")
    public static void usesHisOwnRaftAndWaitsForThePlayerToGetOutBeforePackingIt(GameTestHelper h) {
        var scene = new Crossing(h, true, false);
        scene.player.setYRot(-90);
        long id = scene.order("Давай переплывём на лодке");
        Boat[] boat = {null};
        boolean[] triedPickup = {false};
        h.onEachTick(() -> {
            if (boat[0] == null || !boat[0].isRemoved()) return;
            for (ItemEntity item : h.getLevel().getEntitiesOfClass(ItemEntity.class, boat[0].getBoundingBox().inflate(2),
                    drop -> drop.getItem().is(Items.BAMBOO_RAFT))) {
                triedPickup[0] = true;
                item.setNoPickUpDelay();
                item.playerTouch(scene.player);
            }
        });
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(scene.oleg.getVehicle() instanceof Boat && scene.oleg.autonomyLine().contains("Садись вторым"), scene.state()))
                .thenExecute(() -> {
                    boat[0] = (Boat) scene.oleg.getVehicle();
                    h.assertTrue(scene.player.startRiding(boat[0]) && boat[0].getControllingPassenger() == scene.oleg, "The player took the helm");
                })
                .thenWaitUntil(() -> h.assertTrue(CompanionBoatSeats.waitingForReady(scene.oleg, scene.player), scene.state()))
                .thenExecute(() -> h.assertTrue(scene.ready(true).success(), "Could not confirm the crossing"))
                .thenWaitUntil(() -> h.assertTrue(scene.oleg.autonomyLine().startsWith("Мы у цели."), scene.state()))
                .thenIdle(12)
                .thenExecute(() -> {
                    h.assertTrue(scene.relative(boat[0]).x >= 20 && scene.relative(boat[0]).x < 24
                            && scene.player.getVehicle() == boat[0] && !boat[0].getPaddleState(0)
                            && scene.oleg.activeWorkId() == id, "Unexpected place or state when waiting off shore: " + scene.relative(boat[0]) + " / " + scene.state());
                    scene.dock();
                })
                .thenWaitUntil(() -> h.assertTrue(scene.oleg.autonomyLine().contains("Приплыли"), scene.state()))
                .thenIdle(10)
                .thenExecute(() -> {
                    h.assertTrue(boat[0].isAlive() && scene.player.getVehicle() == boat[0] && scene.oleg.workResult(id) == null
                            && scene.oleg.countItem(Items.BAMBOO_RAFT) == 0, "The boat was recovered before the player got out");
                    scene.player.stopRiding();
                })
                .thenWaitUntil(() -> {
                    var result = scene.oleg.workResult(id);
                    h.assertTrue(result != null && result.success(), scene.state() + " / " + result);
                    h.assertTrue(triedPickup[0] && scene.player.getInventory().countItem(Items.BAMBOO_RAFT) == 0
                            && boat[0].isRemoved() && scene.oleg.countItem(Items.BAMBOO_RAFT) == 1,
                            "The passenger picked up the raft or the raft did not return exactly once");
                })
                .thenSucceed();
    }

    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 500, batch = "boat_passenger_edge")
    public static void boardsAnExistingBoatAtTheWaterline(GameTestHelper h) {
        var scene = new Crossing(h, true, false);
        scene.coast(false);
        scene.oleg.setItem(0, ItemStack.EMPTY);
        scene.player.setYRot(0);
        // The hull fits where it floats, but centering it in the same block would hit the bank.
        Boat boat = h.spawn(EntityType.BOAT, new Vec3(7.78, 2.75, 10.5));
        String order = "Плыви вдоль берега";
        long id = scene.order(order);
        var action = CompanionLocalCommands.action(CompanionLocalCommands.route(order, "Олег"));
        h.assertTrue(CompanionServerPlanPort.limitSeconds(action) == 0, "The plan would time out an active cruise");
        Vec3[] stopped = {null};
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(boat.getControllingPassenger() == scene.oleg, scene.state()))
                .thenExecute(() -> h.assertTrue(scene.player.startRiding(boat), "The rear seat is unavailable"))
                .thenWaitUntil(() -> h.assertTrue(CompanionBoatSeats.waitingForReady(scene.oleg, scene.player), scene.state()))
                .thenExecute(() -> h.assertTrue(scene.ready(true).success(), "Could not confirm the ride"))
                .thenWaitUntil(() -> h.assertTrue(scene.relative(boat).z > 17 && scene.relative(boat).x > 9
                        && boat.getControllingPassenger() == scene.oleg && scene.oleg.activeWorkId() == id, scene.state()))
                .thenExecute(() -> {
                    var stop = CompanionLocalCommands.action(CompanionLocalCommands.route("Стоп", "Олег"));
                    var result = CompanionEvents.executeAction(scene.player, stop.type(), stop.item(), stop.count());
                    h.assertTrue(result.success() && scene.oleg.workResult(id).status() == CompanionActionResult.Status.CANCELLED, result.message());
                    stopped[0] = boat.position();
                })
                .thenIdle(20)
                .thenExecute(() -> h.assertTrue(!boat.getPaddleState(0) && boat.position().subtract(stopped[0]).horizontalDistanceSqr() < .01
                        && scene.oleg.getVehicle() == boat && scene.player.getVehicle() == boat, "Stop did not hold the boat on the water"))
                .thenSucceed();
    }

    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 800, batch = "boat_pause_and_dock")
    public static void resumesTheSameRideAndCanDockAfterPausing(GameTestHelper h) {
        var scene = new Crossing(h, true, false);
        scene.coast(false);
        Boat boat = h.spawn(EntityType.BOAT, new Vec3(8.5, 2.75, 10.5));
        scene.player.setYRot(0);
        long id = scene.order("Плыви вдоль берега");
        Vec3[] atPause = {null};
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(boat.getControllingPassenger() == scene.oleg, scene.state()))
                .thenExecute(() -> h.assertTrue(scene.player.startRiding(boat), "The player could not board"))
                .thenWaitUntil(() -> h.assertTrue(CompanionBoatSeats.waitingForReady(scene.oleg, scene.player), scene.state()))
                .thenExecute(() -> h.assertTrue(scene.ready(true).success(), "The ride did not start"))
                .thenWaitUntil(() -> h.assertTrue(scene.relative(boat).z > 20 && boat.getPaddleState(0), scene.state()))
                .thenExecute(() -> {
                    var result = CompanionEvents.executeAction(scene.player, "row_turn", "pause", 1);
                    h.assertTrue(result.success() && scene.oleg.activeWorkId() == id, result.message());
                    atPause[0] = boat.position();
                })
                .thenExecuteFor(80, () -> h.assertTrue(!boat.getPaddleState(0) && boat.position().subtract(atPause[0]).horizontalDistanceSqr() < .01
                        && scene.oleg.activeWorkId() == id && scene.player.getVehicle() == boat, scene.state()))
                .thenExecute(() -> {
                    var result = CompanionEvents.executeAction(scene.player, "row_turn", "resume", 1);
                    h.assertTrue(result.success(), result.message());
                })
                .thenWaitUntil(() -> h.assertTrue(boat.getZ() > atPause[0].z + 5 && boat.getPaddleState(0) && scene.oleg.activeWorkId() == id, scene.state()))
                .thenExecute(() -> {
                    var result = CompanionEvents.executeAction(scene.player, "row_turn", "pause", 1);
                    h.assertTrue(result.success(), result.message());
                    scene.dock();
                })
                .thenWaitUntil(() -> h.assertTrue(scene.oleg.autonomyLine().startsWith("Приплыли")
                        && !boat.getPaddleState(0) && scene.player.getVehicle() == boat && scene.oleg.activeWorkId() == id, scene.state()))
                .thenSucceed();
    }

    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 500, batch = "boat_passenger_gift")
    public static void placesTheBoatReceivedAfterTheRideRequest(GameTestHelper h) {
        var scene = new Crossing(h, true, false);
        scene.coast(false);
        scene.oleg.setItem(0, ItemStack.EMPTY);
        scene.player.setYRot(0);
        h.assertTrue("companion work row_boat 1 ride:coast".equals(
                CompanionLocalCommands.route("Олег видишь лодку можешь меня вдоль брега покатать", "Олег")), "The conversational request went to chat");
        h.assertTrue("companion work row_boat 1 ride:coast".equals(
                CompanionLocalCommands.route("Прокати на лодке вдоль берега", "Олег")), "The omitted pronoun lost the ride");
        for (String dialogue : java.util.List.of("Не покатай меня на лодке вдоль берега", "Я вчера сказал покатай меня на лодке",
                "Покатай меня на лодке и потом принеси дрова", "Лодка же в метре от тебя")) {
            String local = CompanionLocalCommands.route(dialogue, "Олег");
            h.assertTrue(local == null || !local.startsWith("companion work row_boat "), "Dialogue started a ride: " + dialogue);
        }
        h.assertTrue("companion work row_boat 1 ride:island".equals(
                CompanionLocalCommands.route("Олег видишь лодку поплыли на ней в доль острова", "Олег")), "The island request went to chat");
        long id = scene.order("Всё норм, брат, покатай меня на лодке вдоль берега, поплыли!");
        h.startSequence()
                .thenIdle(20)
                .thenExecute(() -> {
                    h.assertTrue(scene.oleg.activeWorkId() == id && !scene.oleg.isPassenger(), "The request ended before a boat arrived");
                    scene.oleg.setItem(3, new ItemStack(Items.OAK_BOAT));
                })
                .thenWaitUntil(() -> h.assertTrue(scene.oleg.getVehicle() instanceof Boat boat
                        && boat.getControllingPassenger() == scene.oleg && scene.oleg.countItem(Items.OAK_BOAT) == 0
                        && scene.oleg.autonomyLine().contains("Садись вторым"), scene.state()))
                .thenExecute(() -> h.assertTrue(scene.player.startRiding(scene.oleg.getVehicle()), "The rear seat is unavailable"))
                .thenWaitUntil(() -> h.assertTrue(CompanionBoatSeats.waitingForReady(scene.oleg, scene.player), scene.state()))
                .thenExecute(() -> h.assertTrue(scene.ready(true).success(), "Could not confirm the ride"))
                .thenWaitUntil(() -> h.assertTrue(scene.relative(scene.oleg).z > 17 && scene.oleg.activeWorkId() == id, scene.state()))
                .thenSucceed();
    }

    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 650, batch = "boat_passenger_choose_course")
    public static void boardsOnRequestAndWaitsForAHeadingBeforeLeaving(GameTestHelper h) {
        var scene = new Crossing(h, true, false);
        scene.coast(false);
        scene.oleg.setItem(0, ItemStack.EMPTY);
        Boat boat = h.spawn(EntityType.BOAT, new Vec3(8.5, 2.75, 10.5));
        for (var phrase : java.util.Map.of("Поплыли вдоль берега, брат", "coast", "Плыви вон туда", "sight",
                "Плыви к той горе", "landmark", "Оплыви этот остров", "island", "Погнали на лодке", "board",
                "Садись в лодку, я за тобой", "board", "Сесть за вёсла", "board", "Грести", "forward",
                "Плыть налодке", "forward", "Переплыть на лодке", "look").entrySet()) {
            String command = CompanionLocalCommands.route(phrase.getKey(), "Олег");
            h.assertTrue(("companion work row_boat 1 ride:" + phrase.getValue()).equals(command), "Wrong course for " + phrase.getKey() + ": " + command);
        }
        long id = scene.order("Ты садись за весла");
        Vec3[] start = {null};
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(boat.getControllingPassenger() == scene.oleg
                        && scene.oleg.autonomyLine().contains("Садись вторым"), scene.state()))
                .thenExecute(() -> {
                    start[0] = boat.position();
                    scene.changeCourse("Садись в лодку за весла", "board");
                    h.assertTrue(scene.player.startRiding(boat), "Could not join Oleg");
                })
                .thenWaitUntil(() -> h.assertTrue(scene.oleg.autonomyLine().startsWith("Готов?"), scene.state()))
                .thenIdle(30)
                .thenExecute(() -> {
                    h.assertTrue(!boat.getPaddleState(0) && boat.position().subtract(start[0]).horizontalDistanceSqr() < .01, "Boarding chose a course");
                    scene.player.setYRot(-90);
                    scene.changeCourse("Плыви прямо, пока я не скажу стоп", "straight");
                })
                .thenWaitUntil(() -> h.assertTrue(scene.relative(boat).x >= 34 && Math.abs(scene.relative(boat).z - 10.5) < .6
                        && boat.getPaddleState(0) && scene.oleg.activeWorkId() == id, scene.state()))
                .thenExecute(() -> scene.changeCourse("Плыви на юг", "south"))
                .thenWaitUntil(() -> h.assertTrue(scene.relative(boat).x >= 33 && scene.relative(boat).z >= 18
                        && scene.player.getVehicle() == boat && scene.oleg.activeWorkId() == id, scene.state()))
                .thenExecute(() -> scene.changeCourse("Поплыли назад", "back"))
                .thenWaitUntil(() -> h.assertTrue(scene.relative(boat).x >= 33 && scene.relative(boat).z <= 14,
                        "The boat did not retrace the turn: " + scene.state()))
                .thenWaitUntil(() -> h.assertTrue(scene.relative(boat).x < 24 && Math.abs(scene.relative(boat).z - 10.5) < 1
                        && scene.player.getVehicle() == boat && scene.oleg.activeWorkId() == id, scene.state()))
                .thenSucceed();
    }

    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 550, batch = "boat_passenger_beached")
    public static void boardsAndRowsOffTheSandAtTheWaterline(GameTestHelper h) {
        var scene = new Crossing(h, true, false);
        scene.coast(false);
        scene.oleg.setItem(0, ItemStack.EMPTY);
        for (int z = 3; z <= 54; z++) {
            h.setBlock(new BlockPos(5, 3, z), Blocks.AIR);
            h.setBlock(new BlockPos(6, 3, z), Blocks.AIR);
        }
        Boat boat = h.spawn(EntityType.BOAT, new Vec3(6.14, 3, 10.5));
        long id = scene.order("Садись за вёсла");
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(boat.getControllingPassenger() == scene.oleg
                        && scene.relative(boat).x < 6.3 && boat.onGround(), scene.state()))
                .thenExecute(() -> h.assertTrue(scene.player.startRiding(boat), "Could not join the beached boat"))
                .thenWaitUntil(() -> h.assertTrue(CompanionBoatSeats.waitingForReady(scene.oleg, scene.player), scene.state()))
                .thenExecute(() -> scene.changeCourse("Плыви на восток", "east"))
                .thenWaitUntil(() -> h.assertTrue(scene.relative(boat).x >= 14 && boat.getPaddleState(0)
                        && scene.player.getVehicle() == boat && scene.oleg.activeWorkId() == id, scene.state()))
                .thenSucceed();
    }

    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 500, batch = "boat_passenger_descends_to_bank")
    public static void walksDownTheLastBlockToLaunchTheBoat(GameTestHelper h) {
        var scene = new Crossing(h, true, false);
        scene.coast(false);
        for (int z = 3; z < 43; z++) h.setBlock(new BlockPos(6, 3, z), Blocks.AIR);
        scene.player.setYRot(0);
        long id = scene.order("Плыви вдоль берега");
        Vec3[] waiting = {null};
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(scene.oleg.activeWorkId() == id && scene.oleg.getVehicle() instanceof Boat seat
                        && seat.getControllingPassenger() == scene.oleg && scene.oleg.countItem(Items.BAMBOO_RAFT) == 0, scene.state()))
                .thenExecute(() -> waiting[0] = scene.oleg.getVehicle().position())
                .thenIdle(30)
                .thenExecute(() -> h.assertTrue(scene.oleg.getVehicle() instanceof Boat seat && !seat.getPaddleState(0)
                        && seat.position().subtract(waiting[0]).horizontalDistanceSqr() < .01, "Oleg left without the passenger"))
                .thenSucceed();
    }

    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 500, batch = "boat_passenger_changes_driver")
    public static void waitsForThePlayerToFreeTheDriverSeat(GameTestHelper h) {
        var scene = new Crossing(h, true, false);
        scene.coast(false);
        scene.oleg.setItem(0, ItemStack.EMPTY);
        Boat boat = h.spawn(EntityType.BOAT, new Vec3(8.5, 2.75, 10.5));
        h.assertTrue(scene.player.startRiding(boat), "Could not prepare the player's boat");
        h.assertTrue(scene.oleg.startRiding(boat), "Oleg did not start in the passenger seat");
        scene.player.setYRot(0);
        long id = scene.order("Провези меня на лодке вдоль берега");
        h.startSequence()
                .thenIdle(20)
                .thenExecute(() -> {
                    h.assertTrue(boat.getControllingPassenger() == scene.player && scene.oleg.activeWorkId() == id
                            && scene.oleg.autonomyLine().startsWith("Выйди из лодки"), scene.state());
                    scene.player.stopRiding();
                })
                .thenWaitUntil(() -> h.assertTrue(boat.getControllingPassenger() == scene.oleg
                        && scene.oleg.activeWorkId() == id, scene.state()))
                .thenSucceed();
    }

    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 400, batch = "boat_crossing_reload")
    public static void loadingDoesNotResumeAnInterruptedCrossing(GameTestHelper h) {
        var scene = new Crossing(h, true, false);
        scene.order("Переплыви сам на лодке на восток");
        CompoundTag[] saved = {null};
        Boat[] restored = {null};
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(scene.oleg.isPassenger() && scene.relative(scene.oleg).x > 15, scene.state()))
                .thenExecute(() -> {
                    var seat = (Boat) scene.oleg.getVehicle();
                    saved[0] = new CompoundTag();
                    h.assertTrue(seat.save(saved[0]), "Could not save the boat with its rider");
                    scene.oleg.discard();
                    seat.discard();
                })
                .thenIdle(1)
                .thenExecute(() -> {
                    restored[0] = (Boat) EntityType.loadEntityRecursive(saved[0], h.getLevel(), entity -> entity);
                    h.assertTrue(restored[0] != null && restored[0].getFirstPassenger() instanceof CompanionEntity, "The saved raft lost Oleg");
                    h.getLevel().addFreshEntityWithPassengers(restored[0]);
                })
                .thenIdle(20)
                .thenExecute(() -> {
                    var rider = (CompanionEntity) restored[0].getFirstPassenger();
                    h.assertTrue(rider != null && !rider.hasActiveWorkOrder() && !rider.isFollowing(), "The interrupted work resumed");
                    h.assertTrue(rider.countItem(Items.BAMBOO_RAFT) == 0 && !restored[0].getPaddleState(0)
                            && scene.relative(restored[0]).x < 19, "The save duplicated or started moving the raft");
                })
                .thenSucceed();
    }

    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 300, batch = "boat_crossing_refusal")
    public static void leavesTheBoatInTheBagWithoutASafeBank(GameTestHelper h) {
        var scene = new Crossing(h, false, false);
        var noBoat = CompanionEvents.executeAction(scene.player, CompanionBoatCrossing.ACTION, "east", 1);
        h.assertTrue(!noBoat.success() && noBoat.message().contains("В сумке нет лодки"), noBoat.message());
        scene.oleg.setBoatCrossing(false);
        scene.oleg.setItem(0, new ItemStack(Items.BAMBOO_RAFT));
        var turnedOff = CompanionEvents.executeAction(scene.player, CompanionBoatCrossing.ACTION, "east", 1);
        h.assertTrue(!turnedOff.success() && turnedOff.message().contains("выключена"), turnedOff.message());
        scene.oleg.setBoatCrossing(true);
        long id = scene.order("Переплыви сам на лодке на восток");
        h.succeedWhen(() -> {
            var result = scene.oleg.workResult(id);
            h.assertTrue(result != null && !result.success() && result.message().contains("безопасной переправы"), scene.state() + " / " + result);
            h.assertTrue(!scene.oleg.isPassenger() && scene.oleg.countItem(Items.BAMBOO_RAFT) == 1, "An unsafe crossing used a raft");
        });
    }

    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 850, batch = "boat_channel")
    public static void reachesOpenWaterThroughABentChannel(GameTestHelper h) {
        var scene = new Crossing(h, true, false);
        scene.coast(false);
        for (int x = 7; x <= 55; x++) for (int z = 3; z <= 35; z++) {
            boolean channel = x <= 16 && z >= 8 && z <= 13 || x >= 11 && x <= 16 && z >= 8 && z <= 30
                    || x >= 11 && z >= 25 && z <= 30 || x >= 30 && z >= 25;
            if (!channel) for (int y = 1; y <= 3; y++) h.setBlock(new BlockPos(x, y, z), Blocks.STONE);
        }
        for (var phrase : java.util.Map.of("Плыви по этому проливу до моря", "sea", "Плыви по проливу", "channel", "Плыви по реке", "river",
                "Выплыви на большую воду", "open_water", "Плыви к озеру", "lake", "Плыви вот туда", "sight",
                "Куда я смотрю", "sight", "Плыви немного назад", "short_back").entrySet()) {
            String routed = CompanionLocalCommands.route(phrase.getKey(), "Олег");
            h.assertTrue(("companion work row_boat 1 ride:" + phrase.getValue()).equals(routed), "Wrong course for " + phrase.getKey() + ": " + routed);
        }
        Boat boat = h.spawn(EntityType.BOAT, new Vec3(8.5, 2.75, 10.5));
        scene.player.setYRot(-90);
        scene.oleg.setItem(0, ItemStack.EMPTY);
        long id = scene.order("Садись за вёсла");
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(boat.getControllingPassenger() == scene.oleg, scene.state()))
                .thenExecute(() -> h.assertTrue(scene.player.startRiding(boat), "Could not board at the inlet"))
                .thenWaitUntil(() -> h.assertTrue(CompanionBoatSeats.waitingForReady(scene.oleg, scene.player), scene.state()))
                .thenExecute(() -> scene.changeCourse("Выплыви на большую воду", "open_water"))
                .thenWaitUntil(() -> h.assertTrue(scene.relative(boat).z > 20 && scene.relative(boat).x > 11,
                        "The boat did not round the first bend: " + scene.state()))
                .thenWaitUntil(() -> h.assertTrue(scene.oleg.autonomyLine().contains("Вышли на открытую воду"),
                        "It did not reach the wide water: " + scene.state()))
                .thenExecute(() -> h.assertTrue(boat.getPassengers().equals(java.util.List.of(scene.oleg, scene.player))
                        && !boat.getPaddleState(0) && scene.oleg.activeWorkId() == id,
                        "Reached the basin but did not wait aboard"))
                .thenSucceed();
    }

    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 500, batch = "boat_reboard_destroy")
    public static void keepsDriverOnReboardingAndFollowsWhenTheBoatBreaks(GameTestHelper h) {
        var scene = new Crossing(h, true, false);
        scene.coast(false);
        scene.oleg.setItem(0, ItemStack.EMPTY);
        scene.player.setYRot(-90);
        Boat boat = h.spawn(EntityType.BOAT, new Vec3(8.5, 2.75, 10.5));
        long id = scene.order("Садись за вёсла");
        Vec3[] stoppedAt = {null};
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(boat.getControllingPassenger() == scene.oleg, scene.state()))
                .thenExecute(() -> h.assertTrue(scene.player.startRiding(boat), "The player could not board"))
                .thenWaitUntil(() -> h.assertTrue(CompanionBoatSeats.waitingForReady(scene.oleg, scene.player), scene.state()))
                .thenExecute(() -> scene.changeCourse("Плыви прямо", "straight"))
                .thenWaitUntil(() -> h.assertTrue(scene.relative(boat).x > 10 && boat.getPaddleState(0), scene.state()))
                .thenExecute(scene.player::stopRiding)
                .thenIdle(4)
                .thenExecute(() -> stoppedAt[0] = boat.position())
                .thenIdle(65)
                .thenExecute(() -> {
                    h.assertTrue(boat.getControllingPassenger() == scene.oleg && scene.oleg.activeWorkId() == id
                            && boat.position().subtract(stoppedAt[0]).horizontalDistanceSqr() < .01, "Oleg left the seat or continued alone");
                    h.assertTrue(scene.player.startRiding(boat), "The player could not reboard");
                    h.assertTrue(boat.getPassengers().equals(java.util.List.of(scene.oleg, scene.player)), "Reboarding switched the helm");
                })
                .thenWaitUntil(() -> h.assertTrue(CompanionBoatSeats.waitingForReady(scene.oleg, scene.player), "Did not ask if the player was ready again"))
                .thenIdle(12)
                .thenExecute(() -> {
                    h.assertTrue(!boat.getPaddleState(0), "Departed without the passenger's confirmation");
                    scene.player.stopRiding();
                    var shore = h.absoluteVec(new Vec3(3.5, 4, 10.5));
                    scene.player.teleportTo(shore.x, shore.y, shore.z);
                    boat.hurt(h.getLevel().damageSources().playerAttack(scene.player), 5);
                    h.assertTrue(boat.isRemoved(), "The hit did not break the boat");
                })
                .thenWaitUntil(() -> {
                    var result = scene.oleg.workResult(id);
                    h.assertTrue(!scene.oleg.isPassenger() && scene.oleg.isFollowing() && result != null
                            && result.message().contains("Лодку разбили") && scene.relative(scene.oleg).x < 8,
                            "Did not follow the player after the boat broke: " + scene.state());
                })
                .thenSucceed();
    }

    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 350, batch = "boat_leave")
    public static void leavesAnIntactBoatWhenThePlayerWalksAway(GameTestHelper h) {
        var scene = new Crossing(h, true, false);
        scene.coast(false);
        Boat boat = h.spawn(EntityType.BOAT, new Vec3(8.5, 2.75, 10.5));
        long id = scene.order("Садись за вёсла");
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(boat.getControllingPassenger() == scene.oleg, scene.state()))
                .thenExecute(() -> h.assertTrue(scene.player.startRiding(boat), "Could not join Oleg"))
                .thenWaitUntil(() -> h.assertTrue(CompanionBoatSeats.waitingForReady(scene.oleg, scene.player), scene.state()))
                .thenExecute(scene.player::stopRiding)
                .thenIdle(15)
                .thenExecute(() -> {
                    h.assertTrue(scene.oleg.getVehicle() == boat, "He got out before the player walked away");
                    var shore = h.absoluteVec(new Vec3(2.5, 4, 5.5));
                    scene.player.teleportTo(shore.x, shore.y, shore.z);
                })
                .thenWaitUntil(() -> h.assertTrue(scene.oleg.isFollowing() && !scene.oleg.isPassenger() && boat.isAlive()
                        && scene.oleg.workResult(id) != null && scene.relative(scene.oleg).x < 6, scene.state()))
                .thenSucceed();
    }

    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 250, batch = "boat_swap")
    public static void changesTheHelmOnRequest(GameTestHelper h) {
        var scene = new Crossing(h, true, false);
        scene.coast(false);
        Boat boat = h.spawn(EntityType.BOAT, new Vec3(8.5, 2.75, 10.5));
        scene.order("Сядь в лодку");
        String command = CompanionLocalCommands.route("Поменяемся местами", "Олег");
        h.assertTrue("companion work row_turn 1 swap".equals(command), "The seat request went to chat");
        var action = CompanionLocalCommands.action(command);
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(boat.getControllingPassenger() == scene.oleg, scene.state()))
                .thenExecute(() -> {
                    h.assertTrue(scene.player.startRiding(boat), "Could not take the rear seat");
                    var result = CompanionEvents.executeAction(scene.player, action.type(), action.item(), action.count());
                    h.assertTrue(result.success() && boat.getControllingPassenger() == scene.player, "Could not hand the helm to the player");
                    scene.player.stopRiding();
                })
                .thenIdle(65)
                .thenExecute(() -> {
                    h.assertTrue(scene.oleg.getVehicle() == boat && scene.player.startRiding(boat)
                            && boat.getControllingPassenger() == scene.player, "The player lost the helm on reboarding");
                    var result = CompanionEvents.executeAction(scene.player, action.type(), action.item(), action.count());
                    h.assertTrue(result.success() && boat.getControllingPassenger() == scene.oleg, "Could not give the helm back to Oleg");
                })
                .thenSucceed();
    }

    @GameTest(template = "empty")
    public static void decodesOnlyASingleValidBoatOrderFromTheModel(GameTestHelper h) {
        var valid = dev.aicompanion.client.CompanionPlanCodec.parsePlan(com.google.gson.JsonParser.parseString(
                "[{\"action\":\"row_boat\",\"item\":\"ride:passenger\"}]"));
        h.assertTrue(valid.size() == 1 && valid.getFirst().count() == 1 && valid.getFirst().item().equals("ride:passenger"),
                "A differently phrased request cannot be handed from the model to the game");
        for (String plan : java.util.List.of(
                "[{\"action\":\"row_boat\",\"item\":\"ride:unknown\"}]",
                "[{\"action\":\"row_boat\",\"item\":\"ride:board\",\"count\":2}]",
                "[{\"action\":\"row_boat\",\"item\":\"ride:board\",\"location\":\"home\"}]",
                "[{\"action\":\"row_boat\",\"item\":\"ride:board\"},{\"action\":\"follow\"}]")) {
            try {
                dev.aicompanion.client.CompanionPlanCodec.parsePlan(com.google.gson.JsonParser.parseString(plan));
                h.fail("Accepted invalid boat plan: " + plan);
            } catch (IllegalStateException expected) { }
        }
        for (String phrase : java.util.List.of("Ты не садись в лодку", "Я сказал: садись в лодку за вёсла", "Садись за вёсла и потом принеси дрова")) {
            String route = CompanionLocalCommands.route(phrase, "Олег");
            h.assertTrue(route == null || !route.contains("row_boat"), "Started an unrequested boat ride: " + phrase);
        }
        h.succeed();
    }

    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 400, batch = "boat_requested_passenger")
    public static void joinsThePlayerAsRequestedPassenger(GameTestHelper h) {
        var scene = new Crossing(h, true, false);
        scene.coast(false);
        Boat boat = h.spawn(EntityType.BOAT, new Vec3(8.5, 2.75, 10.5));
        h.assertTrue(scene.player.startRiding(boat), "The player could not take the helm");
        long id = scene.order("Ты запрыгивай в лодку пассажиром, я буду рулить");
        h.startSequence()
                .thenWaitUntil(() -> {
                    var result = scene.oleg.workResult(id);
                    h.assertTrue(result != null && result.status() == CompanionActionResult.Status.SUCCESS
                            && boat.getPassengers().equals(java.util.List.of(scene.player, scene.oleg))
                            && boat.getControllingPassenger() == scene.player
                            && !boat.getPaddleState(0), scene.state());
                })
                .thenSucceed();
    }

    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 650, batch = "boat_loose_item")
    public static void retrievesAnActualDroppedBoatBeforeBoarding(GameTestHelper h) {
        var scene = new Crossing(h, true, false);
        scene.coast(false);
        scene.oleg.setItem(0, ItemStack.EMPTY);
        ItemEntity dropped = h.spawnItem(Items.OAK_BOAT, 2, 4, 16);
        long id = scene.order("Ты садись за вёсла");
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(scene.oleg.getVehicle() instanceof Boat boat
                        && boat.getControllingPassenger() == scene.oleg && !dropped.isAlive()
                        && scene.oleg.countItem(Items.OAK_BOAT) == 0
                        && scene.oleg.activeWorkId() == id, "The dropped item did not become a usable boat: " + scene.state()))
                .thenSucceed();
    }

    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 650, batch = "boat_marked_water")
    public static void marksAimedWaterAndRowsToItWithoutStoppingInOpenWater(GameTestHelper h) {
        var scene = new Crossing(h, true, false);
        scene.coast(false);
        scene.oleg.setMarkersEnabled(true);
        scene.oleg.setItem(0, ItemStack.EMPTY);
        scene.lookAt(new Vec3(45.5, 2.86, 10.5));
        String save = CompanionLocalCommands.route("Поставь метку «дальний причал» по прицелу", "Олег");
        h.assertTrue("companion place point дальний причал".equals(save), "The mark command was not recognized: " + save);
        var marker = CompanionMarkerBoard.addPointed(scene.player, "дальний причал", "auto");
        h.assertTrue(marker.place() != null && marker.place().x() - h.absolutePos(BlockPos.ZERO).getX() >= 38,
                "The marker was saved at the player rather than at the aiming point: " + marker.message());
        Boat boat = h.spawn(EntityType.BOAT, new Vec3(8.5, 2.75, 10.5));
        long id = scene.order("Поплыли, брат");
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(boat.getControllingPassenger() == scene.oleg, scene.state()))
                .thenExecute(() -> h.assertTrue(scene.player.startRiding(boat), "The player could not board"))
                .thenWaitUntil(() -> h.assertTrue(CompanionBoatSeats.waitingForReady(scene.oleg, scene.player), scene.state()))
                .thenExecute(() -> scene.changeCourse("Плыви к метке «дальний причал»", "marker:дальний причал"))
                .thenWaitUntil(() -> h.assertTrue(scene.relative(boat).x >= 17 && boat.getPaddleState(0), scene.state()))
                .thenExecuteFor(48, () -> h.assertTrue(boat.getDeltaMovement().horizontalDistance() > .20,
                        "The boat stopped between sections: " + scene.relative(boat)))
                .thenWaitUntil(() -> h.assertTrue(scene.oleg.autonomyLine().contains("Мы у метки «дальний причал»")
                        && scene.oleg.activeWorkId() == id && scene.player.getVehicle() == boat && !boat.getPaddleState(0), scene.state()))
                .thenSucceed();
    }

    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 450, batch = "boat_player_view")
    public static void steersTowardThePlayersViewAtTheTimeOfTheOrder(GameTestHelper h) {
        var scene = new Crossing(h, true, false);
        scene.coast(false);
        Boat boat = h.spawn(EntityType.BOAT, new Vec3(8.5, 2.75, 10.5));
        boat.setYRot(-90);
        scene.player.setYRot(-90);
        scene.order("Садись за вёсла");
        String order = CompanionLocalCommands.route("Поплыли туда", "Олег");
        h.assertTrue("companion work row_boat 1 ride:sight".equals(order), "The player's pointing command went to chat: " + order);
        h.assertTrue(!CompanionBoatCrossing.validOrder("ride:sight:NaN", 1, "near_player", "auto"), "Accepted a non-finite direction");
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(boat.getControllingPassenger() == scene.oleg, scene.state()))
                .thenExecute(() -> h.assertTrue(scene.player.startRiding(boat), "The player could not board"))
                .thenWaitUntil(() -> h.assertTrue(CompanionBoatSeats.waitingForReady(scene.oleg, scene.player), scene.state()))
                .thenExecute(() -> {
                    scene.player.setYRot(-90);
                    var aimed = CompanionBoatCrossing.retarget(scene.player, CompanionLocalCommands.action(order).item() + ":0", "auto");
                    h.assertTrue(aimed != null && aimed.success(), "Could not use the captured view direction");
                })
                .thenWaitUntil(() -> h.assertTrue(scene.relative(boat).z >= 23 && Math.abs(scene.relative(boat).x - 8.5) < 1.5
                        && scene.player.getVehicle() == boat && boat.getPaddleState(0), "The boat did not steer toward the captured view: " + scene.relative(boat)))
                .thenSucceed();
    }

    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 850, batch = "boat_coast_narrow_pass")
    public static void continuesAlongTheCoastThroughANarrowPassage(GameTestHelper h) {
        var scene = new Crossing(h, true, false);
        scene.coast(false);
        scene.oleg.setItem(0, ItemStack.EMPTY);
        for (int x = 15; x <= 55; x++) for (int z = 28; z <= 43; z++) for (int y = 1; y <= 3; y++)
            h.setBlock(new BlockPos(x, y, z), Blocks.STONE);
        scene.player.setYRot(0);
        Boat boat = h.spawn(EntityType.BOAT, new Vec3(8.5, 2.75, 10.5));
        long id = scene.order("Плыви вдоль берега");
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(boat.getControllingPassenger() == scene.oleg, scene.state()))
                .thenExecute(() -> h.assertTrue(scene.player.startRiding(boat), "The player could not board"))
                .thenWaitUntil(() -> h.assertTrue(CompanionBoatSeats.waitingForReady(scene.oleg, scene.player), scene.state()))
                .thenExecute(() -> h.assertTrue(scene.ready(true).success(), "Ready did not start the coastal trip"))
                .thenWaitUntil(() -> h.assertTrue(scene.relative(boat).z >= 34 && scene.relative(boat).x < 15,
                        "The boat did not enter the navigable passage: " + scene.relative(boat) + " / " + scene.oleg.autonomyLine()))
                .thenWaitUntil(() -> h.assertTrue(scene.relative(boat).z >= 46 && scene.player.getVehicle() == boat
                        && scene.oleg.activeWorkId() == id && boat.getPaddleState(0), scene.state()))
                .thenSucceed();
    }

    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 650, batch = "boat_two_block_passage")
    public static void rowsThroughATwoBlockPassageBetweenOffsetBanks(GameTestHelper h) {
        var scene = new Crossing(h, true, false);
        scene.coast(false);
        scene.oleg.setItem(0, ItemStack.EMPTY);
        for (int z = 16; z <= 30; z++) for (int x = 7; x <= 55; x++) {
            int left = z < 24 ? 8 : 9;
            int right = z < 20 ? 12 : z < 24 ? 11 : 10;
            if (x < left || x > right) for (int y = 1; y <= 3; y++)
                h.setBlock(new BlockPos(x, y, z), Blocks.STONE);
        }
        Boat boat = h.spawn(EntityType.BOAT, new Vec3(9.5, 2.75, 10.5));
        boat.setYRot(0);
        scene.player.setYRot(0);
        long id = scene.order("Садись за вёсла");
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(boat.getControllingPassenger() == scene.oleg, scene.state()))
                .thenExecute(() -> h.assertTrue(scene.player.startRiding(boat), "The player could not board"))
                .thenWaitUntil(() -> h.assertTrue(CompanionBoatSeats.waitingForReady(scene.oleg, scene.player), scene.state()))
                .thenExecute(() -> scene.changeCourse("Плыви по этому проливу", "channel"))
                .thenWaitUntil(() -> h.assertTrue(scene.relative(boat).z >= 34 && scene.oleg.activeWorkId() == id
                        && scene.player.getVehicle() == boat && boat.getPaddleState(0),
                        "The boat did not cross the constriction: " + scene.relative(boat) + " / " + scene.oleg.autonomyLine()))
                .thenSucceed();
    }

    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 850, batch = "river_dock_village")
    public static void docksNearTheFirstVisibleVillageOnRequest(GameTestHelper h) {
        checkRiverDock(h, false, "Плыви по реке, когда увидишь деревню, рядом с ней причаль", "river_village", "деревню");
    }

    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 850, batch = "river_dock_portal")
    public static void docksNearTheFirstVisiblePortalOnRequest(GameTestHelper h) {
        checkRiverDock(h, true, "Когда увидишь портал, рядом с ним причаль", "river_portal", "портал");
    }

    private static void checkRiverDock(GameTestHelper h, boolean portal, String phrase, String aim, String landmark) {
        var scene = new Crossing(h, true, false);
        scene.coast(false);
        Boat boat = h.spawn(EntityType.BOAT, new Vec3(11.5, 2.75, 10.5));
        boat.setYRot(0);
        scene.player.setYRot(0);
        long id = scene.order("Садись за вёсла");
        boolean[] spotted = {false};
        float[] yaw = {0};
        int side = portal ? -1 : 1;
        h.onEachTick(() -> spotted[0] |= scene.oleg.autonomyLine().startsWith("Вижу " + landmark));
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(boat.getControllingPassenger() == scene.oleg, scene.state()))
                .thenExecute(() -> h.assertTrue(scene.player.startRiding(boat), "The player could not board"))
                .thenWaitUntil(() -> h.assertTrue(CompanionBoatSeats.waitingForReady(scene.oleg, scene.player), scene.state()))
                .thenExecute(() -> scene.changeCourse(phrase, aim))
                .thenWaitUntil(() -> h.assertTrue(scene.relative(boat).z >= 15 && boat.getPaddleState(0), scene.state()))
                .thenExecute(() -> {
                    yaw[0] = boat.getYRot();
                    var result = CompanionEvents.executeAction(scene.player, "row_turn", portal ? "left" : "right", 1);
                    h.assertTrue(result.success() && result.message().contains("Цель прежняя"), result.message());
                })
                .thenWaitUntil(() -> h.assertTrue(boat.getPaddleState(0)
                        && side * net.minecraft.util.Mth.wrapDegrees(boat.getYRot() - yaw[0]) >= 9, "The boat did not steer to the requested side"))
                .thenExecute(() -> {
                    if (portal) scene.riverPortal(32);
                    else scene.riverVillage(32);
                })
                .thenWaitUntil(() -> h.assertTrue(spotted[0] && scene.oleg.autonomyLine().startsWith("Приплыли")
                        && scene.player.getVehicle() == boat && scene.oleg.activeWorkId() == id && !boat.getPaddleState(0)
                        && scene.relative(boat).subtract(new Vec3(6.5, 0, 32.5)).horizontalDistance() <= 16,
                        "The boat did not dock beside the landmark: " + scene.relative(boat) + " / " + scene.oleg.autonomyLine()))
                .thenSucceed();
    }

    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 850, batch = "river_observe")
    public static void reportsVisiblePortalsAndKeepsRowing(GameTestHelper h) {
        var scene = new Crossing(h, true, false);
        scene.coast(false);
        scene.riverPortal(32);
        Boat boat = h.spawn(EntityType.BOAT, new Vec3(11.5, 2.75, 10.5));
        boat.setYRot(0);
        scene.player.setYRot(0);
        long id = scene.order("Плыви по реке");
        Vec3[] observation = {null};
        h.onEachTick(() -> {
            if (observation[0] == null && scene.oleg.autonomyLine().startsWith("Вижу портал")) observation[0] = scene.relative(boat);
        });
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(boat.getControllingPassenger() == scene.oleg, scene.state()))
                .thenExecute(() -> h.assertTrue(scene.player.startRiding(boat), "The player could not board"))
                .thenWaitUntil(() -> h.assertTrue(CompanionBoatSeats.waitingForReady(scene.oleg, scene.player), scene.state()))
                .thenExecute(() -> h.assertTrue(scene.ready(true).success(), "The river trip did not start"))
                .thenWaitUntil(() -> h.assertTrue(observation[0] != null && scene.player.getVehicle() == boat && scene.oleg.activeWorkId() == id
                        && scene.relative(boat).subtract(observation[0]).horizontalDistance() >= 5 && boat.getPaddleState(0), scene.state()))
                .thenSucceed();
    }

    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 850, batch = "river_stop_at_sea")
    public static void stopsAfloatAtTheSeaOnRequest(GameTestHelper h) {
        var scene = new Crossing(h, true, false);
        scene.coast(false);
        scene.riverBiome(new BlockPos(6, 1, 3), new BlockPos(54, 5, 31), "river");
        scene.riverBiome(new BlockPos(6, 1, 32), new BlockPos(54, 5, 54), "ocean");
        Boat boat = h.spawn(EntityType.BOAT, new Vec3(11.5, 2.75, 10.5));
        boat.setYRot(0);
        scene.player.setYRot(0);
        for (String phrase : java.util.List.of("Плыви по реке и остановись, когда доплывёшь до моря",
                "Плыви до моря и там остановись", "Олег, остановись, когда доедешь до моря")) {
            String command = CompanionLocalCommands.route(phrase, "Олег");
            h.assertTrue("companion work row_boat 1 ride:sea".equals(command), "A conditional stop became an immediate stop: " + command);
        }
        long id = scene.order("Когда доплывёшь до моря, остановись");
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(boat.getControllingPassenger() == scene.oleg, scene.state()))
                .thenExecute(() -> h.assertTrue(scene.player.startRiding(boat), "The player could not board"))
                .thenWaitUntil(() -> h.assertTrue(CompanionBoatSeats.waitingForReady(scene.oleg, scene.player), scene.state()))
                .thenExecute(() -> h.assertTrue(scene.ready(true).success(), "The river trip did not start"))
                .thenWaitUntil(() -> h.assertTrue(h.getLevel().getBiome(boat.blockPosition()).is(BiomeTags.IS_OCEAN)
                        && scene.oleg.autonomyLine().startsWith("Вышли в море")
                        && scene.player.getVehicle() == boat && scene.oleg.activeWorkId() == id && !boat.getPaddleState(0), scene.state()))
                .thenExecuteFor(15, () -> h.assertTrue(boat.getDeltaMovement().horizontalDistance() < .03, "The boat kept rowing at sea"))
                .thenSucceed();
    }

    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 1000, batch = "boat_coast_bay_exit")
    public static void keepsTheShoreOnTheSameSideAroundABay(GameTestHelper h) {
        var scene = new Crossing(h, true, false);
        scene.coast(false);
        scene.oleg.setItem(0, ItemStack.EMPTY);
        for (int x = 7; x <= 55; x++) for (int z = 3; z <= 55; z++) {
            boolean land = x <= 6 + Math.max(0, z - 23) * 2 / 3 || x >= 39 && z < 27 || x <= 40 && z >= 47;
            if (land) for (int y = 1; y <= 3; y++) h.setBlock(new BlockPos(x, y, z), Blocks.STONE);
        }
        scene.player.setYRot(0);
        Boat boat = h.spawn(EntityType.BOAT, new Vec3(8.5, 2.75, 10.5));
        long id = scene.order("Плыви вдоль берега");
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(boat.getControllingPassenger() == scene.oleg, scene.state()))
                .thenExecute(() -> h.assertTrue(scene.player.startRiding(boat), "The player could not board"))
                .thenWaitUntil(() -> h.assertTrue(CompanionBoatSeats.waitingForReady(scene.oleg, scene.player), scene.state()))
                .thenExecute(() -> h.assertTrue(scene.ready(true).success(), "Ready did not start the coastal trip"))
                .thenWaitUntil(() -> h.assertTrue(scene.relative(boat).z >= 28, scene.state()))
                .thenExecute(() -> h.onEachTick(() -> {
                    Vec3 at = scene.relative(boat);
                    h.assertTrue(at.x >= 30 || at.z >= 21, "The boat doubled back through the bay: " + at);
                }))
                .thenWaitUntil(() -> h.assertTrue(scene.relative(boat).x >= 38 && scene.relative(boat).z >= 27
                        && scene.player.getVehicle() == boat && scene.oleg.activeWorkId() == id, scene.state()))
                .thenSucceed();
    }

    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 550, batch = "boat_diagonal_course")
    public static void rowsStraightAcrossOpenWaterToADiagonalMarker(GameTestHelper h) {
        var scene = new Crossing(h, true, false);
        scene.coast(false);
        scene.oleg.setMarkersEnabled(true);
        Boat boat = h.spawn(EntityType.BOAT, new Vec3(8.5, 2.75, 10.5));
        var start = new Vec3(8.5, 0, 10.5);
        var destination = new BlockPos(46, 2, 37);
        var markers = dev.aicompanion.entity.CompanionMarkers.get(h.getLevel().getServer());
        var added = markers.add(scene.player.getUUID(), "залив", h.getLevel().dimension(), h.absolutePos(destination), h.getLevel().getGameTime());
        h.assertTrue(!added.refused(), added.refusal());
        scene.lookAt(Vec3.atCenterOf(destination));
        long id = scene.order("Садись за вёсла");
        Vec3 heading = Vec3.atCenterOf(destination).subtract(start).multiply(1, 0, 1).normalize();
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(boat.getControllingPassenger() == scene.oleg, scene.state()))
                .thenExecute(() -> h.assertTrue(scene.player.startRiding(boat), "The player could not board"))
                .thenWaitUntil(() -> h.assertTrue(CompanionBoatSeats.waitingForReady(scene.oleg, scene.player), scene.state()))
                .thenExecute(() -> {
                    scene.changeCourse("Плыви к метке залив", "marker:залив");
                    h.onEachTick(() -> {
                        Vec3 offset = scene.relative(boat).subtract(start);
                        double along = offset.dot(heading);
                        if (along > 5 && along < 43) {
                            double across = Math.abs(offset.x * heading.z - offset.z * heading.x);
                            h.assertTrue(across < 1.4, "The boat took a staircase across open water: " + scene.relative(boat));
                        }
                    });
                })
                .thenWaitUntil(() -> h.assertTrue(scene.oleg.autonomyLine().contains("Мы у метки «залив»")
                        && scene.oleg.activeWorkId() == id && scene.player.getVehicle() == boat, scene.state()))
                .thenSucceed();
    }

    static final class Crossing {
        final GameTestHelper test;
        final CompanionEntity oleg;
        final ServerPlayer player;

        Crossing(GameTestHelper test, boolean bank, boolean obstacle) {
            this.test = test;
            for (int x = 1; x <= 31; x++) for (int z = 2; z <= 19; z++) for (int y = 0; y <= 5; y++) {
                boolean wall = z == 2 || z == 19 || x == 31;
                boolean dry = x < 7 || bank && x >= 26;
                boolean rock = obstacle && x >= 13 && x <= 14 && z >= 9 && z <= 11;
                var block = y == 0 || (wall || rock) || dry && y <= 3 ? Blocks.STONE
                        : !dry && y <= 2 ? Blocks.WATER : Blocks.AIR;
                test.setBlock(new BlockPos(x, y, z), block);
            }
            oleg = test.spawn(AICompanionMod.COMPANION.get(), new Vec3(4.5, 4, 10.5));
            if (bank) oleg.setItem(0, new ItemStack(Items.BAMBOO_RAFT));
            player = test.makeMockServerPlayerInLevel();
            var at = test.absoluteVec(new Vec3(3.5, 4, 10.5));
            player.teleportTo(at.x, at.y, at.z);
            oleg.setOwnerId(player.getUUID());
            player.getPersistentData().putUUID("aicompanion:canonical_companion", oleg.getUUID());
            CompanionEvents.getOwnedCompanion(player);
        }

        void coast(boolean island) {
            int size = island ? 65 : 57;
            for (int x = 1; x <= size; x++) for (int z = 1; z <= size; z++) for (int y = 0; y <= 7; y++) {
                boolean edge = x <= 6 || x >= size - 1 || z <= 2 || z >= size - 1;
                boolean onIsland = island && x >= 29 && x <= 34 && z >= 28 && z <= 33;
                boolean summit = onIsland && x >= 30 && x <= 33 && z >= 29 && z <= 32;
                var block = y == 0 || (edge || onIsland) && y <= 3 || summit && y <= 6 ? Blocks.STONE
                        : !edge && !onIsland && y <= 2 ? Blocks.WATER : Blocks.AIR;
                test.setBlock(new BlockPos(x, y, z), block);
            }
        }

        void riverPortal(int z) {
            for (int along = z - 1; along <= z + 2; along++) for (int y = 4; y <= 8; y++) {
                boolean frame = y == 4 || y == 8 || along == z - 1 || along == z + 2;
                test.setBlock(new BlockPos(6, y, along), frame ? Blocks.OBSIDIAN : Blocks.AIR);
            }
            for (int along = z; along <= z + 1; along++) for (int y = 5; y <= 7; y++)
                test.setBlock(new BlockPos(6, y, along), Blocks.NETHER_PORTAL.defaultBlockState().setValue(NetherPortalBlock.AXIS, Direction.Axis.Z));
        }

        void riverVillage(int z) {
            var level = test.getLevel();
            var structure = level.registryAccess().registryOrThrow(Registries.STRUCTURE).getOrThrow(BuiltinStructures.VILLAGE_PLAINS);
            var pieces = new java.util.ArrayList<net.minecraft.world.level.levelgen.structure.StructurePiece>();
            var chunk = level.getChunkAt(test.absolutePos(new BlockPos(6, 4, z)));
            for (int y = 4; y <= 7; y++) for (int along = z; along <= z + 3; along++) {
                var cell = new BlockPos(6, y, along);
                test.setBlock(cell, Blocks.OAK_PLANKS);
                BlockPos at = test.absolutePos(cell);
                pieces.add(new BuriedTreasurePieces.BuriedTreasurePiece(at));
                level.getChunkAt(at).addReferenceForStructure(structure, chunk.getPos().toLong());
            }
            chunk.setStartForStructure(structure, new StructureStart(structure, chunk.getPos(), 0, new PiecesContainer(pieces)));
        }

        void riverBiome(BlockPos from, BlockPos to, String biome) {
            BlockPos start = test.absolutePos(from), end = test.absolutePos(to);
            var server = test.getLevel().getServer();
            var source = server.createCommandSourceStack().withLevel(test.getLevel()).withPermission(4).withSuppressedOutput();
            server.getCommands().performPrefixedCommand(source, "fillbiome " + start.toShortString().replace(",", "") + " "
                    + end.toShortString().replace(",", "") + " minecraft:" + biome);
        }

        void mountain(int z) {
            for (int x = 28; x <= 30; x++) for (int dx = z; dx <= z + 1; dx++) for (int y = 4; y <= 9; y++)
                test.setBlock(new BlockPos(x, y, dx), Blocks.STONE);
        }

        void lookAt(Vec3 local) {
            Vec3 delta = test.absoluteVec(local).subtract(player.getEyePosition());
            player.setYRot((float) Math.toDegrees(Math.atan2(-delta.x, delta.z)));
            player.setXRot((float) Math.toDegrees(Math.atan2(-delta.y, delta.horizontalDistance())));
        }

        long order(String text) {
            String command = CompanionLocalCommands.route(text, "Олег");
            test.assertTrue(command != null && command.startsWith("companion work row_boat "), "Not a local rowing command: " + command);
            var action = CompanionLocalCommands.action(command);
            var result = CompanionEvents.executeAction(player, action.type(), action.item(), action.count());
            test.assertTrue(result.status() == CompanionActionResult.Status.ACCEPTED, result.message());
            return oleg.activeWorkId();
        }

        Vec3 relative(Entity entity) { return entity.position().subtract(test.absoluteVec(Vec3.ZERO)); }

        void dock() {
            String command = CompanionLocalCommands.route("Причали к берегу", "Олег");
            test.assertTrue("companion work row_turn 1 dock".equals(command), "The docking order went to chat");
            var action = CompanionLocalCommands.action(command);
            var result = CompanionEvents.executeAction(player, action.type(), action.item(), action.count());
            test.assertTrue(result.success(), result.message());
        }

        void changeCourse(String text, String expected) {
            String command = CompanionLocalCommands.route(text, "Олег");
            test.assertTrue(("companion work row_boat 1 ride:" + expected).equals(command), "Wrong course: " + command);
            var result = CompanionBoatCrossing.retarget(player, CompanionLocalCommands.action(command).item(), "auto");
            test.assertTrue(result != null && result.success(), "The ride did not accept the course change");
        }

        CompanionActionResult ready(boolean ready) {
            return CompanionEvents.executeAction(player, "row_turn", ready ? "ready" : "wait_passenger", 1);
        }

        String state() { return "At " + relative(oleg) + ", vehicle " + oleg.getVehicle() + ", result " + oleg.getLastTaskResult(); }
    }
}
