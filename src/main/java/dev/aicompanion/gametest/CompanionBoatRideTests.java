package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.entity.CompanionBoatSeats;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.entity.CompanionOrderSight;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Riding with the player (idea 5949G «Лодки», #105): the player gets into a boat, he comes and takes the other seat; the player
 * steps ashore, he steps out onto land too. A boat without the player is not his to sit in.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionBoatRideTests {
    private CompanionBoatRideTests() { }

    /**
     * The player sits in a boat two blocks off a bank a block high, he stands on the bank six off it: following, he comes and gets in
     * behind the player, who steers; told to stay, or with the switch off, he stays where he is.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 300)
    public static void followingHeGetsIntoThePlayersBoatButNotToldToStayOrSwitchedOff(GameTestHelper h) {
        Lane go = new Lane(h, 2, 9.5), stay = new Lane(h, 10, 9.5), off = new Lane(h, 18, 9.5);
        go.player.startRiding(go.boat);
        stay.player.startRiding(stay.boat);
        off.player.startRiding(off.boat);
        stay.oleg.setFollowing(false);
        off.oleg.setBoatRide(false);
        h.runAtTickTime(200, () -> {
            h.assertTrue(go.oleg.getVehicle() == go.boat, "Following, he did not get in: riding " + go.oleg.getVehicle() + " at " + go.oleg.position());
            h.assertTrue(go.boat.getFirstPassenger() == go.player, "The player does not steer: " + go.boat.getPassengers());
            h.assertTrue(!stay.oleg.isPassenger(), "Told to stay, he got in");
            h.assertTrue(!off.oleg.isPassenger(), "Switched off, he got in");
            h.succeed();
        });
    }

    /**
     * Both in the boat, he looking along it: the player steps onto the bank a block high beside it, and he steps out onto the bank
     * too, not onto the boat's top nor into the water, also with the switch turned off on the way; the player drops into open
     * water, and he steps out into the water beside the boat.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 200)
    public static void thePlayerOutHeStepsOutOntoTheBankOrIntoTheWaterNotOntoTheBoat(GameTestHelper h) {
        Lane bank = new Lane(h, 2, 10.8), off = new Lane(h, 10, 10.8), open = new Lane(h, 18, 5.5);
        Lane[] lanes = {bank, off, open};
        Vec3[] out = new Vec3[3];
        for (Lane lane : lanes) lane.player.startRiding(lane.boat);
        // By the bank he gets in himself; out on open water he is put in (he would swim there first).
        open.oleg.startRiding(open.boat);
        boolean[] left = {false};
        h.onEachTick(() -> {
            if (!left[0]) {
                if (!java.util.Arrays.stream(lanes).allMatch(lane -> lane.oleg.getVehicle() == lane.boat)) return;
                left[0] = true;
                off.oleg.setBoatRide(false);
                bank.ashore(h, 15.5);
                off.ashore(h, 15.5);
                open.player.stopRiding();
                var water = h.absoluteVec(new Vec3(2.5, 2, 20.5));
                open.player.teleportTo(water.x, water.y, water.z);
                return;
            }
            for (int i = 0; i < 3; i++) {
                if (out[i] == null && !lanes[i].oleg.isPassenger()) out[i] = lanes[i].oleg.position().subtract(h.absoluteVec(Vec3.ZERO));
            }
        });
        h.succeedWhen(() -> {
            h.assertTrue(left[0], "He did not get in by the bank: " + bank.oleg.getVehicle() + ", " + off.oleg.getVehicle());
            for (int i = 0; i < 2; i++) {
                h.assertTrue(out[i] != null, "Lane " + i + ": he stayed in the boat");
                h.assertTrue(out[i].x >= 12 && Math.abs(out[i].y - 4) < .01, "Lane " + i + ": he stepped out into the water or onto the boat: at " + out[i]);
            }
            h.assertTrue(out[2] != null, "Open water: he stayed in the boat");
            h.assertTrue(Math.abs(out[2].y - 2) < .01, "Open water: he stepped out onto the boat, not into the water: at " + out[2]);
        });
    }

    /**
     * A canal two blocks wide, as narrow as a boat goes, between walls two high, dry floor beyond them a step off the boat: the player
     * leaves along the water, and he steps out into the canal, not over a wall he could not climb (review 09.11).
     */
    @GameTest(template = "tall_tree", timeoutTicks = 100)
    public static void inACanalHeStepsOutIntoTheWaterNotThroughTheWall(GameTestHelper h) {
        Lane lane = new Lane(h, 2, 5.5);
        for (int x = 0; x < 12; x++) for (int y = 1; y <= 4; y++) for (int z : new int[] {1, 2, 5, 6}) {
            boolean wall = z == 2 || z == 5;
            h.setBlock(new BlockPos(x, y, z), wall || y <= 2 ? Blocks.STONE : Blocks.AIR);
        }
        // Off the middle towards one wall: the floor beyond it is well within a step of the boat.
        var middle = h.absoluteVec(new Vec3(5.5, 2.52, 3.9));
        lane.boat.setPos(middle.x, middle.y, middle.z);
        lane.player.startRiding(lane.boat);
        lane.oleg.startRiding(lane.boat);
        Vec3[] out = {null};
        h.onEachTick(() -> { if (out[0] == null && h.getTick() > 5 && !lane.oleg.isPassenger()) out[0] = lane.oleg.position().subtract(h.absoluteVec(Vec3.ZERO)); });
        h.runAtTickTime(5, () -> {
            lane.player.stopRiding();
            var along = h.absoluteVec(new Vec3(10.5, 2, 4.5));
            lane.player.teleportTo(along.x, along.y, along.z);
        });
        h.succeedWhen(() -> {
            h.assertTrue(out[0] != null, "He stayed in the boat");
            h.assertTrue(out[0].z > 3 && out[0].z < 5 && Math.abs(out[0].y - 2) < .01, "He stepped out over the wall or onto the boat: at " + out[0]);
        });
    }

    /** The player in a chest boat, its one seat theirs: he does not get in, and says so once, not over and over. */
    @GameTest(template = "tall_tree", timeoutTicks = 200)
    public static void inAChestBoatThereIsNoSeatForHimAndHeSaysSoOnce(GameTestHelper h) {
        Lane lane = new Lane(h, 2, 9.5, EntityType.CHEST_BOAT);
        lane.player.startRiding(lane.boat);
        int[] said = {0}, serial = {lane.oleg.autonomyLineSerial()};
        h.onEachTick(() -> {
            if (lane.oleg.autonomyLineSerial() == serial[0]) return;
            serial[0] = lane.oleg.autonomyLineSerial();
            if ("Места в лодке нет — поплыву рядом.".equals(lane.oleg.autonomyLine())) said[0]++;
        });
        h.runAtTickTime(150, () -> {
            h.assertTrue(!lane.oleg.isPassenger(), "He got into a chest boat");
            h.assertTrue(said[0] == 1, "Said there is no seat " + said[0] + " times");
            h.succeed();
        });
    }

    /**
     * A boat without the player does not take him: the game seats a mob an empty boat bumps into by this call (Boat.tick), and he
     * would be out of it again in the same tick, set down beside it. Switched off, it takes him, as before.
     */
    @GameTest(template = "tall_tree")
    public static void anEmptyBoatDoesNotTakeHim(GameTestHelper h) {
        Lane lane = new Lane(h, 2, 9.5);
        h.assertTrue(!lane.oleg.startRiding(lane.boat), "The empty boat took him");
        lane.oleg.setBoatRide(false);
        h.assertTrue(lane.oleg.startRiding(lane.boat), "Switched off, the empty boat did not take him");
        h.succeed();
    }

    /** The player rows, he sits behind: told to sail, he says whose the oars are and keeps his seat; the places changed, he rows. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 200, batch = "boat_company_oars")
    public static void toldToSailWhileThePlayerRowsHeKeepsHisSeat(GameTestHelper h) {
        var scene = new CompanionBoatCrossingTests.Crossing(h, true, false);
        Boat boat = h.spawn(EntityType.BOAT, new Vec3(15.5, 2.75, 10.5));
        h.assertTrue(scene.player.startRiding(boat) && scene.oleg.startRiding(boat), "Could not seat them both");
        StringBuilder replies = new StringBuilder();
        h.runAtTickTime(10, () -> {
            for (String phrase : new String[] {"Поплыли!", "Плыви на север", "Плыви вдоль берега"}) {
                var action = CompanionLocalCommands.action(CompanionLocalCommands.route(phrase, "Олег"));
                String reply = CompanionEvents.executeAction(scene.player, action.type(), action.item(), action.count()).message();
                if (!reply.startsWith("Ты сейчас за вёслами.")) replies.append(phrase).append(" -> ").append(reply).append("; ");
            }
        });
        h.runAtTickTime(40, () -> {
            h.assertTrue(scene.oleg.getVehicle() == boat && scene.oleg.isFollowing(), "He left his seat: " + scene.state() + "; " + replies);
            h.assertTrue(replies.isEmpty(), "Wrong answer: " + replies);
            h.assertTrue(CompanionEvents.executeAction(scene.player, "row_turn", "swap", 1).success(), "They could not change places");
            scene.order("Поплыли!");
            h.assertTrue(boat.getControllingPassenger() == scene.oleg, "He is not at the oars: " + scene.state());
            h.succeed();
        });
    }

    /** At the oars of the player's own boat after they changed places, he takes them ashore and leaves the boat: it is not his to pack. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 500, batch = "boat_company_players_boat")
    public static void thePlayersBoatHeRowedStaysOnTheWater(GameTestHelper h) {
        var scene = new CompanionBoatCrossingTests.Crossing(h, true, false);
        Boat boat = h.spawn(EntityType.BOAT, new Vec3(12.5, 2.75, 10.5));
        h.assertTrue(scene.player.startRiding(boat) && scene.oleg.startRiding(boat), "Could not seat them both");
        h.assertTrue(CompanionEvents.executeAction(scene.player, "row_turn", "swap", 1).success(), "They could not change places");
        long id = scene.order("Поплыли!");
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(CompanionBoatSeats.waitingForReady(scene.oleg, scene.player), scene.state()))
                .thenExecute(() -> {
                    h.assertTrue(scene.ready(true).success(), "Could not confirm the ride");
                    scene.dock();
                })
                .thenWaitUntil(() -> h.assertTrue(scene.oleg.autonomyLine().contains("Приплыли"), scene.state()))
                .thenExecute(scene.player::stopRiding)
                .thenWaitUntil(() -> {
                    var result = scene.oleg.workResult(id);
                    h.assertTrue(result != null && result.success(), scene.state() + " / " + result);
                })
                .thenExecute(() -> h.assertTrue(boat.isAlive() && scene.oleg.countItem(Items.OAK_BOAT) == 0, "He packed the player's boat"))
                .thenSucceed();
    }

    /** At the oars, and the player never got in: called after them, he gets out once they are off, as he does from a ride they left. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 500, batch = "boat_company_called_off")
    public static void calledOffBeforeThePlayerGotInHeLeavesTheBoat(GameTestHelper h) {
        var scene = new CompanionBoatCrossingTests.Crossing(h, true, false);
        scene.coast(false);
        Boat boat = h.spawn(EntityType.BOAT, new Vec3(8.5, 2.75, 10.5));
        scene.order("Садись за вёсла");
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(boat.getControllingPassenger() == scene.oleg, scene.state()))
                .thenExecute(() -> {
                    CompanionEvents.executeAction(scene.player, "follow", "", 1);
                    walk(h, scene.player, 21.5);
                })
                .thenWaitUntil(() -> h.assertTrue(!scene.oleg.isPassenger() && scene.oleg.isFollowing()
                        && scene.oleg.distanceTo(scene.player) < 5 && boat.isAlive(), scene.state()))
                .thenSucceed();
    }

    /** Asked into the back seat, he waits while the player is about; the player gone far off, he goes after them, on guard as he was told. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 700, batch = "boat_company_back_seat")
    public static void inTheBackSeatHeDoesNotWaitForAPlayerGoneFarOff(GameTestHelper h) {
        var scene = new CompanionBoatCrossingTests.Crossing(h, true, false);
        scene.coast(false);
        Boat boat = h.spawn(EntityType.BOAT, new Vec3(8.5, 2.75, 10.5));
        long id = scene.order("Ты запрыгивай в лодку пассажиром, я буду рулить");
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(scene.oleg.workResult(id) != null && scene.oleg.getVehicle() == boat, scene.state()))
                .thenExecute(() -> {
                    CompanionEvents.executeAction(scene.player, "protect", "", 1);
                    walk(h, scene.player, 24.5);
                })
                .thenIdle(40)
                .thenExecute(() -> {
                    h.assertTrue(scene.oleg.getVehicle() == boat, "He got out with the player still about: " + scene.state());
                    walk(h, scene.player, 36.5);
                })
                .thenWaitUntil(() -> h.assertTrue(!scene.oleg.isPassenger() && scene.oleg.isProtecting()
                        && scene.oleg.distanceTo(scene.player) < 5, scene.state()))
                .thenSucceed();
    }

    /** The raft is out of his own bag: the player gets out and walks off without «причаль», and he takes it along. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 600, batch = "boat_company_walked_off")
    public static void thePlayerWalksOffAndHeTakesHisOwnRaftAlong(GameTestHelper h) {
        var scene = new CompanionBoatCrossingTests.Crossing(h, true, false);
        scene.order("Садись за вёсла");
        Boat[] raft = {null};
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(scene.oleg.getVehicle() instanceof Boat && scene.oleg.autonomyLine().contains("Садись вторым"), scene.state()))
                .thenExecute(() -> {
                    raft[0] = (Boat) scene.oleg.getVehicle();
                    h.assertTrue(scene.player.startRiding(raft[0]), "The player could not get in");
                })
                .thenWaitUntil(() -> h.assertTrue(CompanionBoatSeats.waitingForReady(scene.oleg, scene.player), scene.state()))
                .thenExecute(() -> {
                    scene.player.stopRiding();
                    walk(h, scene.player, scene.relative(raft[0]).z < 10.5 ? 18.5 : 3.5);
                })
                .thenWaitUntil(() -> withHisRaft(h, scene, raft[0]))
                .thenSucceed();
    }

    /** Stopped afloat on his own way over and called back, or sent to work: he gets out into the water and takes his raft along. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 900, batch = "boat_company_called_back")
    public static void calledBackFromTheWaterHeTakesHisOwnRaftAlong(GameTestHelper h) { calledBack(h, "follow"); }

    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 900, batch = "boat_company_ordered_back")
    public static void orderedOutOfItOnTheWaterHeTakesHisOwnRaftAlong(GameTestHelper h) { calledBack(h, "come"); }

    private static void calledBack(GameTestHelper h, String order) {
        var scene = new CompanionBoatCrossingTests.Crossing(h, true, false);
        scene.player.setYRot(-90);
        scene.order("Переплыви сам на лодке");
        Boat[] raft = {null};
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(scene.oleg.getVehicle() instanceof Boat && scene.relative(scene.oleg).x >= 13, scene.state()))
                .thenExecute(() -> {
                    raft[0] = (Boat) scene.oleg.getVehicle();
                    CompanionEvents.executeAction(scene.player, "stop", "", 1);
                })
                .thenIdle(5)
                .thenExecute(() -> CompanionEvents.executeAction(scene.player, order, "", 1))
                .thenWaitUntil(() -> withHisRaft(h, scene, raft[0]))
                .thenSucceed();
    }

    /** Stopped before he has put off from the bank, he steps back onto it, takes his raft out of the water and stays there as told. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 500, batch = "boat_company_stopped")
    public static void stoppedByTheBankHeTakesHisOwnRaftOutOfTheWater(GameTestHelper h) {
        var scene = new CompanionBoatCrossingTests.Crossing(h, true, false);
        scene.order("Олег, переплыви сам на лодке на восток.");
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(scene.oleg.getVehicle() instanceof Boat, scene.state()))
                .thenExecute(() -> {
                    CompanionEvents.executeAction(scene.player, "stop", "", 1);
                    h.assertTrue(!scene.oleg.isPassenger(), "He did not step out onto the bank: " + scene.state());
                })
                .thenWaitUntil(() -> h.assertTrue(scene.oleg.countItem(Items.BAMBOO_RAFT) == 1 && !scene.oleg.isFollowing(), scene.state()))
                .thenSucceed();
    }

    /** Over with the player, who gets out and calls him on while he is breaking his raft: he takes it along and comes. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 1000, batch = "boat_company_called_on")
    public static void calledOnWhileHeBreaksHisRaftHeTakesItAlong(GameTestHelper h) {
        var scene = new CompanionBoatCrossingTests.Crossing(h, true, false);
        scene.player.setYRot(-90);
        scene.order("Давай переплывём на лодке");
        Boat[] raft = {null};
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(scene.oleg.getVehicle() instanceof Boat && scene.oleg.autonomyLine().contains("Садись вторым"), scene.state()))
                .thenExecute(() -> {
                    raft[0] = (Boat) scene.oleg.getVehicle();
                    h.assertTrue(scene.player.startRiding(raft[0]), "The player could not get in");
                })
                .thenWaitUntil(() -> h.assertTrue(CompanionBoatSeats.waitingForReady(scene.oleg, scene.player), scene.state()))
                .thenExecute(() -> h.assertTrue(scene.ready(true).success(), "Could not confirm the crossing"))
                .thenWaitUntil(() -> h.assertTrue(scene.oleg.autonomyLine().startsWith("Мы у цели."), scene.state()))
                .thenExecute(scene::dock)
                .thenWaitUntil(() -> h.assertTrue(scene.oleg.autonomyLine().contains("Приплыли"), scene.state()))
                .thenExecute(scene.player::stopRiding)
                .thenWaitUntil(() -> h.assertTrue("На берегу. Забираю лодку.".equals(scene.oleg.getLastTaskResult()), scene.state()))
                .thenExecute(() -> {
                    h.assertTrue(raft[0].isAlive(), "The raft was broken before the order");
                    CompanionEvents.executeAction(scene.player, "follow", "", 1);
                })
                .thenWaitUntil(() -> withHisRaft(h, scene, raft[0]))
                .thenSucceed();
    }

    /** Stopped on the far bank with his raft broken and not yet in his bag: he picks it up and stays there as told. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 900, batch = "boat_company_stopped_picking")
    public static void stoppedWithHisRaftBrokenHePicksItUp(GameTestHelper h) {
        var scene = new CompanionBoatCrossingTests.Crossing(h, true, false);
        scene.order("Олег, переплыви сам на лодке на восток.");
        Boat[] raft = {null};
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(scene.oleg.getVehicle() instanceof Boat, scene.state()))
                .thenExecute(() -> raft[0] = (Boat) scene.oleg.getVehicle())
                .thenWaitUntil(() -> h.assertTrue(raft[0].isRemoved(), scene.state()))
                .thenExecute(() -> {
                    h.assertTrue(scene.oleg.countItem(Items.BAMBOO_RAFT) == 0, "The raft was in his bag before the order");
                    CompanionEvents.executeAction(scene.player, "stop", "", 1);
                })
                .thenWaitUntil(() -> h.assertTrue(scene.oleg.countItem(Items.BAMBOO_RAFT) == 1 && !scene.oleg.isFollowing(), scene.state()))
                .thenSucceed();
    }

    /** A cow got into the free seat on the way over: he still breaks his raft on the far bank and takes it along. */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 650, batch = "boat_company_cow")
    public static void aCowInTheFreeSeatDoesNotCostHimHisRaft(GameTestHelper h) {
        var scene = new CompanionBoatCrossingTests.Crossing(h, true, false);
        long id = scene.order("Олег, переплыви сам на лодке на восток.");
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(scene.oleg.getVehicle() instanceof Boat && scene.relative(scene.oleg).x >= 13, scene.state()))
                .thenExecute(() -> h.assertTrue(h.spawn(EntityType.COW, new Vec3(15.5, 3, 10.5)).startRiding(scene.oleg.getVehicle()), "The cow did not get in"))
                .thenWaitUntil(() -> h.assertTrue(scene.oleg.workResult(id) != null, scene.state()))
                .thenExecute(() -> h.assertTrue(scene.oleg.workResult(id).success() && scene.oleg.countItem(Items.BAMBOO_RAFT) == 1,
                        scene.oleg.workResult(id).message()))
                .thenSucceed();
    }

    /** Along the near bank to z. */
    private static void walk(GameTestHelper h, ServerPlayer player, double z) {
        var at = h.absoluteVec(new Vec3(3.5, 4, z));
        player.teleportTo(at.x, at.y, at.z);
    }

    private static void withHisRaft(GameTestHelper h, CompanionBoatCrossingTests.Crossing scene, Boat raft) {
        h.assertTrue(raft.isRemoved() && scene.oleg.countItem(Items.BAMBOO_RAFT) == 1, "His raft is not in his bag: " + scene.state());
        h.assertTrue(!scene.oleg.isPassenger() && scene.oleg.distanceTo(scene.player) < 5, "He is not by the player: " + scene.state());
    }

    /** The switch lives in the save with him; an old save has it on. */
    @GameTest(template = "empty")
    public static void theBoatRideSwitchIsSavedAndAnOldSaveHasItOn(GameTestHelper h) {
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), 4, 1, 4);
        h.assertTrue(c.boatRide(), "The switch is not on by default");
        c.setBoatRide(false);
        CompanionEntity other = h.spawn(AICompanionMod.COMPANION.get(), 8, 1, 8);
        other.load(c.saveWithoutId(new net.minecraft.nbt.CompoundTag()));
        h.assertTrue(!other.boatRide(), "The switch was not saved");
        CompanionEntity third = h.spawn(AICompanionMod.COMPANION.get(), 12, 1, 12);
        third.setBoatRide(false);
        third.load(new net.minecraft.nbt.CompoundTag());
        h.assertTrue(third.boatRide(), "An old save loaded with the switch off");
        h.succeed();
    }

    /**
     * «Мир глазами Олега»: the player sees through his eyes while his own body looks east, over the nearest boat. «Садись за вёсла» is about the
     * boat in the picture, and «плыви вон туда» about where the picture looks, south.
     */
    @GameTest(template = "large_search", skyAccess = true, timeoutTicks = 600, batch = "boat_his_view")
    public static void throughHisEyesHeTakesTheBoatAndTheCourseInHisView(GameTestHelper h) {
        var scene = new CompanionBoatCrossingTests.Crossing(h, true, false);
        scene.coast(false);
        Boat near = h.spawn(EntityType.BOAT, new Vec3(8.5, 2.75, 10.5)), seen = h.spawn(EntityType.BOAT, new Vec3(8.5, 2.75, 15.5));
        near.setYRot(-90);
        seen.setYRot(-90);
        scene.player.setYRot(-90);
        scene.oleg.lookAt(EntityAnchorArgument.Anchor.EYES, seen.getBoundingBox().getCenter());
        var order = CompanionEvents.executeAction(scene.player, "row_boat", "ride:board", 1, CompanionOrderSight.of(scene.oleg).slot());
        h.assertTrue(order.success(), order.message());
        h.startSequence()
                .thenWaitUntil(() -> {
                    h.assertTrue(near.getControllingPassenger() == null, "He took the boat nearest to the player, not the one in his view");
                    h.assertTrue(seen.getControllingPassenger() == scene.oleg, scene.state());
                })
                .thenExecute(() -> h.assertTrue(scene.player.startRiding(seen), "The player could not board"))
                .thenWaitUntil(() -> h.assertTrue(dev.aicompanion.entity.CompanionBoatSeats.waitingForReady(scene.oleg, scene.player), scene.state()))
                .thenExecute(() -> {
                    scene.player.setYRot(-90);
                    var sky = dev.aicompanion.entity.CompanionBoatCrossing.retarget(scene.player, "ride:landmark", new CompanionOrderSight(scene.oleg.getEyePosition(), 0, -90).slot());
                    h.assertTrue(sky != null && !sky.success() && sky.message().contains("посередине экрана"), "Over his view of the sky the player is told to aim: " + sky);
                    var aimed = dev.aicompanion.entity.CompanionBoatCrossing.retarget(scene.player, "ride:sight", new CompanionOrderSight(scene.oleg.getEyePosition(), 0, 0).slot());
                    h.assertTrue(aimed != null && aimed.success(), "The course in his view was refused");
                })
                .thenWaitUntil(() -> h.assertTrue(scene.relative(seen).z >= 28 && Math.abs(scene.relative(seen).x - 8.5) < 1.5
                        && scene.player.getVehicle() == seen, "The boat did not steer where his view looks: " + scene.relative(seen)))
                .thenSucceed();
    }

    /**
     * A strip of water and bank five blocks wide along x from z0, walled off from the next: water two deep (x 0..11, its top at
     * y 3), a stone bank a block over it beyond (x 12..23, its top at 4), the most common shore. A boat floats at boatX (as high
     * as a boat floats), the bank's edge at 12; his player stands beside it in the water, not in it yet; he stands on the bank at
     * x 16.5.
     */
    private static final class Lane {
        final CompanionEntity oleg;
        final ServerPlayer player;
        final Boat boat;
        final int z0;

        Lane(GameTestHelper h, int z0, double boatX) { this(h, z0, boatX, EntityType.BOAT); }

        Lane(GameTestHelper h, int z0, double boatX, EntityType<? extends Boat> type) {
            this.z0 = z0;
            for (int x = 0; x < 24; x++) for (int z = z0 - 1; z <= z0 + 5; z++) for (int y = 0; y <= 8; y++) {
                boolean wall = z == z0 - 1 || z == z0 + 5;
                var block = y == 0 ? Blocks.STONE : wall ? (y <= 4 ? Blocks.STONE : Blocks.AIR)
                        : x < 12 ? (y <= 2 ? Blocks.WATER : Blocks.AIR) : y <= 3 ? Blocks.STONE : Blocks.AIR;
                h.setBlock(new BlockPos(x, y, z), block);
            }
            oleg = h.spawn(AICompanionMod.COMPANION.get(), new Vec3(16.5, 4, z0 + 2.5));
            boat = h.spawn(type, new Vec3(boatX, 2.52, z0 + 2.5));
            player = h.makeMockServerPlayerInLevel();
            var at = h.absoluteVec(new Vec3(boatX, 2, z0 + 1.2));
            player.teleportTo(at.x, at.y, at.z);
            oleg.setOwnerId(player.getUUID());
            player.getPersistentData().putUUID("aicompanion:canonical_companion", oleg.getUUID());
            CompanionEvents.getOwnedCompanion(player);
        }

        /** The player out of the boat onto the bank at x. */
        void ashore(GameTestHelper h, double x) {
            player.stopRiding();
            var at = h.absoluteVec(new Vec3(x, 4, z0 + 2.5));
            player.teleportTo(at.x, at.y, at.z);
        }
    }
}
