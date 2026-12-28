package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.gametest.CompanionSingleRouteTests;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/** Ticket 36: a walk dropped by an outside travel().reset() is told once in the journal (route_outcome), not lost. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionTravelResetTests {
    /** A caller that alternates walk and reset every tick is told once; a different goal is a different walk. */
    @GameTest(template = "empty")
    public static void resetOfAFarWalkTellsAbandonedOncePerGoal(GameTestHelper h) {
        CompanionEntity c = floor(h);
        h.runAfterDelay(5, () -> {
            int before = CompanionSingleRouteTests.routeEvents(c).size();
            BlockPos a = c.blockPosition().offset(20, 0, 0);
            for (int i = 0; i < 4; i++) { c.travel().toward(a, 2); c.travel().reset(); c.travel().reset(); }
            List<String> told = CompanionSingleRouteTests.routeEvents(c);
            told = told.subList(before, told.size());
            h.assertTrue(told.size() == 1 && told.getFirst().contains("\"outcome\":\"ABANDONED\"") && told.getFirst().contains("\"reason\":\"reset\""), "Events: " + told);
            c.travel().toward(c.blockPosition().offset(20, 0, 10), 2);
            c.travel().reset();
            told = CompanionSingleRouteTests.routeEvents(c);
            told = told.subList(before, told.size());
            h.assertTrue(told.size() == 2 && told.getLast().contains("\"outcome\":\"ABANDONED\""), "Events: " + told);
            h.succeed();
        });
    }

    /** «Иди ко мне» ends with «Я рядом.»: that is one NEAR, never an ABANDONED. */
    @GameTest(template = "empty", timeoutTicks = 600)
    public static void comeToAStandingPlayerEndsWithOneNear(GameTestHelper h) {
        CompanionEntity c = floor(h);
        var player = owned(h, c, 20, 1, 16);
        int before = CompanionSingleRouteTests.routeEvents(c).size();
        h.assertTrue(c.startWork("come", "", 1).success(), "Come order not accepted");
        h.succeedWhen(() -> {
            h.assertTrue(!c.isWorking(), "Still coming: " + c.getLastTaskResult());
            List<String> told = CompanionSingleRouteTests.routeEvents(c);
            told = told.subList(before, told.size());
            h.assertTrue(told.size() == 1 && told.getFirst().contains("\"outcome\":\"NEAR\"") && told.getFirst().contains("\"reason\":\"arrived\""), "Events: " + told);
        });
    }

    /** An order cancelled in the middle of its far walk tells the walk at once, with the order's own activity. */
    @GameTest(template = "empty", timeoutTicks = 600)
    public static void orderCancelledMidWalkTellsAbandonedWithItsActivity(GameTestHelper h) {
        CompanionEntity c = floor(h);
        var player = owned(h, c, 28, 1, 16);
        h.assertTrue(CompanionEvents.executeAction(player, "remember_place", "дом2", 1).success(), "Place not remembered");
        int before = CompanionSingleRouteTests.routeEvents(c).size();
        h.assertTrue(CompanionEvents.executeAction(player, "go_to_place", "дому2", 1).success(), "Place walk not accepted");
        h.runAfterDelay(10, () -> {
            h.assertTrue(c.isWorking(), "The order ended before the cancel: " + c.getLastTaskResult());
            c.work.cancel();
            h.runAfterDelay(10, () -> {
                List<String> told = CompanionSingleRouteTests.routeEvents(c);
                told = told.subList(before, told.size());
                h.assertTrue(told.size() == 1 && told.getFirst().contains("\"outcome\":\"ABANDONED\"") && told.getFirst().contains("\"activity\":\"PLACE\""), "Events: " + told);
                h.succeed();
            });
        });
    }

    /** Following ends within the goal's stop distance: the walk arrived (NEAR), it was not abandoned. */
    @GameTest(template = "empty", timeoutTicks = 600)
    public static void endOfFollowingAStandingPlayerIsNotAbandoned(GameTestHelper h) {
        CompanionEntity c = floor(h);
        var player = owned(h, c, 26, 1, 16);
        int before = CompanionSingleRouteTests.routeEvents(c).size();
        c.setFollowing(true);
        h.succeedWhen(() -> {
            h.assertTrue(c.distanceToSqr(player) <= 16, "Still walking up");
            h.assertTrue(h.getTick() > 100, "Settling");
            List<String> told = CompanionSingleRouteTests.routeEvents(c);
            told = told.subList(before, told.size());
            h.assertTrue(!told.isEmpty() && told.stream().noneMatch(line -> line.contains("ABANDONED")), "Events: " + told);
        });
    }

    @GameTest(template = "empty")
    public static void resetAfterArrivalAddsNothing(GameTestHelper h) {
        CompanionEntity c = floor(h);
        h.runAfterDelay(5, () -> {
            int before = CompanionSingleRouteTests.routeEvents(c).size();
            c.travel().toward(c.blockPosition().offset(1, 0, 0), 3);
            c.travel().reset();
            List<String> told = CompanionSingleRouteTests.routeEvents(c).subList(before, CompanionSingleRouteTests.routeEvents(c).size());
            h.assertTrue(told.size() == 1 && told.getFirst().contains("\"outcome\":\"NEAR\""), "Events: " + told);
            h.succeed();
        });
    }

    @GameTest(template = "empty")
    public static void resetAtTheGoalCountsAsArrived(GameTestHelper h) {
        CompanionEntity c = floor(h);
        h.runAfterDelay(5, () -> {
            int before = CompanionSingleRouteTests.routeEvents(c).size();
            BlockPos goal = c.blockPosition().offset(20, 0, 0);
            c.travel().toward(goal, 2);
            c.teleportTo(goal.getX() + .5, goal.getY(), goal.getZ() + .5);
            c.travel().reset();
            List<String> told = CompanionSingleRouteTests.routeEvents(c).subList(before, CompanionSingleRouteTests.routeEvents(c).size());
            h.assertTrue(told.size() == 1 && told.getFirst().contains("\"outcome\":\"NEAR\""), "Events: " + told);
            var event = com.google.gson.JsonParser.parseString(told.getFirst()).getAsJsonObject();
            for (String key : List.of("walkSearchUs", "digSearchUs", "partialPathUs"))
                h.assertTrue(event.has(key) && event.get(key).getAsLong() >= 0, "Missing phase: " + key);
            h.succeed();
        });
    }

    private static net.minecraft.server.level.ServerPlayer owned(GameTestHelper h, CompanionEntity c, int x, int y, int z) {
        var player = h.makeMockServerPlayerInLevel();
        BlockPos at = h.absolutePos(new BlockPos(x, y, z));
        player.teleportTo(at.getX() + .5, at.getY(), at.getZ() + .5);
        c.setOwnerId(player.getUUID());
        player.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(player);
        return player;
    }

    /** PARA8: polling a partial path on every tick must not recheck every earlier cell against the targets. */
    @GameTest(template = "empty", batch = "partial_route")
    public static void partialRoutesOnlyCheckNewCells(GameTestHelper h) {
        CompanionEntity c = floor(h);
        h.runAfterDelay(5, () -> {
            BlockPos start = c.blockPosition();
            var eval = new CompanionNodeEvaluator();
            eval.prepare(new net.minecraft.world.level.PathNavigationRegion(h.getLevel(), start.offset(-32, -8, -32), start.offset(32, 8, 32)), c);
            var goals = new java.util.LinkedHashSet<BlockPos>() {
                int scans;
                @Override public java.util.Iterator<BlockPos> iterator() { scans++; return super.iterator(); }
            };
            // No floor at this height: the best partial path ends on the ground under the nearer goal.
            goals.add(start.offset(10, 6, 0));
            goals.add(start.offset(16, 6, 0));
            long now = h.getLevel().getGameTime();
            var search = CompanionSearch.create(eval, c, goals, 0, 24, now, 0, null);
            h.assertTrue(search != null, "No start for the search");
            search.budget = 80;
            var nav = (CompanionNavigation)c.getNavigation();
            var before = nav.meter();
            goals.scans = 0;
            for (int i = 0; i < 8; i++) {
                search.advance(10, now + i);
                var path = nav.partial(search);
                h.assertTrue(path != null && !path.canReach(), "No partial path or an airborne goal was reached");
                h.assertTrue(path.getEndNode().x >= start.getX() + 9, "Lost the nearest cell at slice " + i);
            }
            var spent = nav.meter().since(before);
            h.assertTrue(spent.partialNanos() == spent.nanos() && spent.walkNanos() == 0 && spent.digNanos() == 0, "Partial path charged twice");
            var path = search.from(c.position());
            h.assertTrue(path != null && path.getEndNode().asBlockPos().equals(start.east(10)), "Wrong final approach");
            h.assertTrue(goals.scans <= search.expanded() + 8, "Target scans: " + goals.scans + " for " + search.expanded() + " cells");
            h.succeed();
        });
    }

    /**
     * Ticket 151: the player teleported back beside the way he has walked. The leg to the player's old place was walked to its end,
     * off a ledge three blocks high, and from below he dug his way out: now he turns back where he is.
     */
    @GameTest(template = "marathon_far", batch = "tp_ledge", timeoutTicks = 300)
    public static void thePlayerTeleportedBackIsNotFollowedOffTheLedge(GameTestHelper h) { teleportedBack(h, 21, 14); }

    /** The same with the player teleported off to the side. */
    @GameTest(template = "marathon_far", batch = "tp_ledge", timeoutTicks = 300)
    public static void thePlayerTeleportedAsideIsNotFollowedOffTheLedge(GameTestHelper h) { teleportedBack(h, 13, 17); }

    /** A few blocks off, up onto the ledge from the ground below: six across and three up. */
    @GameTest(template = "marathon_far", batch = "tp_ledge", timeoutTicks = 300)
    public static void aShortTeleportOntoTheLedgeIsSeen(GameTestHelper h) { teleportedBack(h, 24, 22); }

    /** On foot, a teleport of three to six blocks is seen: along, aside, up and down. */
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void teleportsOfAFewBlocksAreSeen(GameTestHelper h) {
        var moves = new net.minecraft.world.phys.Vec3[]{
                new net.minecraft.world.phys.Vec3(3, 0, 0), new net.minecraft.world.phys.Vec3(0, 0, 4),
                new net.minecraft.world.phys.Vec3(-5, 0, 0), new net.minecraft.world.phys.Vec3(0, 0, -6),
                new net.minecraft.world.phys.Vec3(2, 3, 2), new net.minecraft.world.phys.Vec3(1, 3, 0),
                new net.minecraft.world.phys.Vec3(0, -3, 3)};
        CompanionEntity c = floor(h);
        var player = owned(h, c, 16, 1, 16);
        h.runAfterDelay(5, () -> {
            c.setNoAi(true);
            c.travel().follow(player.blockPosition(), 2, false);
        });
        h.onEachTick(() -> {
            int t = (int) h.getTick() - 10;
            if (t < 0 || t % 2 != 0) return;
            // A look standing, a look after the jump.
            int look = t / 2, i = look / 2;
            if (i >= moves.length) return;
            boolean jump = look % 2 == 1;
            if (jump) player.setPos(player.position().add(moves[i]));
            c.travel().jumped = false;
            c.travel().watch(player);
            if (look > 0) h.assertTrue(c.travel().jumped == jump, (jump ? "Not seen: " : "Seen while standing before ") + moves[i]);
            if (jump && i == moves.length - 1) h.succeed();
        });
    }

    /** The fastest a player moves: sprinting, flying, gliding, a boat on ice, a long fall, each with its packets bunched once. */
    @GameTest(template = "empty", timeoutTicks = 400)
    public static void theFastestMovementIsNotTakenForTeleport(GameTestHelper h) {
        CompanionEntity c = floor(h);
        var player = owned(h, c, 16, 1, 16);
        h.runAfterDelay(5, () -> {
            c.setNoAi(true);
            c.travel().follow(player.blockPosition(), 2, false);
        });
        var boat = new net.minecraft.world.entity.vehicle.Boat[1];
        var start = new net.minecraft.world.phys.Vec3[1];
        h.onEachTick(() -> {
            int t = (int) h.getTick() - 10;
            if (t < 0 || t % 2 != 0) return;
            // Twenty looks a manner; the first of each only takes him up where he stands.
            int look = t / 2, manner = look / 20, step = look % 20;
            if (manner > 4) { h.succeed(); return; }
            if (start[0] == null) start[0] = player.position();
            if (step == 0) {
                player.stopRiding();
                player.setSprinting(manner == 0);
                player.getAbilities().flying = manner == 1;
                player.setPos(manner == 4 ? start[0].add(0, 150, 0) : start[0]);
                if (manner == 3) {
                    boat[0] = h.spawn(net.minecraft.world.entity.EntityType.BOAT, 16, 1, 16);
                    player.startRiding(boat[0], true);
                }
            } else {
                // Ticks of movement in this look: four at once on the tenth.
                int ticks = step == 10 ? 4 : 2;
                double way = step % 2 == 0 ? -1 : 1;
                var move = switch (manner) {
                    case 0 -> new net.minecraft.world.phys.Vec3(.36 * ticks * way, 0, 0);
                    case 1 -> new net.minecraft.world.phys.Vec3(1.09 * ticks * way, 0, 0);
                    case 2 -> new net.minecraft.world.phys.Vec3(1.7 * ticks * way, -.5 * ticks, 0);
                    case 3 -> new net.minecraft.world.phys.Vec3(3.64 * ticks * way, 0, 0);
                    // The game's fall: speed (speed + .08) * .98 each tick, about 40 ticks of it by here.
                    default -> new net.minecraft.world.phys.Vec3(0, -ticks * 3.92 * (1 - Math.pow(.98, 2 * step)), 0);
                };
                // A rider is put back to his boat every tick: the boat goes, and he with it.
                if (manner == 3) boat[0].setPos(boat[0].position().add(move));
                player.setPos(player.position().add(move));
            }
            // The glide is set at every look: the player's own tick may drop it.
            if (manner == 2) player.startFallFlying();
            c.travel().jumped = false;
            c.travel().watch(player);
            if (step > 0) h.assertFalse(c.travel().jumped, "Taken for teleported: manner " + manner + " look " + step);
        });
    }

    /** A teleport late in a walk that got nowhere: the new place is walked to with the whole of its patience. */
    @GameTest(template = "empty", timeoutTicks = 800)
    public static void aTeleportStartsThePatienceAnew(GameTestHelper h) {
        CompanionEntity c = floor(h);
        var player = owned(h, c, 20, 1, 16);
        h.runAfterDelay(5, () -> {
            // Held where he is: no step nearer for the whole half minute.
            c.setNoAi(true);
            c.travel().follow(player.blockPosition(), 2, false);
        });
        h.onEachTick(() -> {
            int t = (int) h.getTick() - 10;
            if (t < 0 || t % 2 != 0) return;
            if (t == 620) player.setPos(player.position().add(0, 0, 5));
            c.travel().watch(player);
            if (t < 620) return;
            var step = c.travel().follow(player.blockPosition(), 2, false);
            h.assertTrue(c.travel().teleports == 1, "The teleport was not seen");
            h.assertTrue(step != CompanionTravel.Step.FAILED, "The old walk's patience ran on after the teleport");
            h.succeed();
        });
    }

    /** His chunk stands still longer than the walk's patience: the time he did not tick is not held against it, his own still is. */
    @GameTest(template = "empty", batch = "travel_frozen", timeoutTicks = 1600)
    public static void timeHeDidNotTickIsNotHeldAgainstTheWalk(GameTestHelper h) {
        CompanionEntity c = floor(h);
        BlockPos[] home = new BlockPos[1];
        int[] ticked = new int[1];
        // Loaded but not ticking: a ticket of distance 0, far from every test.
        var away = new net.minecraft.world.level.ChunkPos(h.absolutePos(BlockPos.ZERO).offset(20000, 0, 20000));
        h.runAfterDelay(5, () -> {
            // Held where he is: no step nearer, so only the patience decides.
            c.setNoAi(true);
            home[0] = c.blockPosition();
            c.travel().toward(home[0].offset(12, 0, 0), 2);
            h.getLevel().getChunkSource().addRegionTicket(net.minecraft.server.level.TicketType.FORCED, away, 0, away);
            h.getLevel().getChunk(away.x, away.z);
            c.setPos(away.getMiddleBlockX(), home[0].getY(), away.getMiddleBlockZ());
            ticked[0] = c.tickCount;
        });
        h.runAfterDelay(705, () -> {
            h.assertTrue(!c.isRemoved() && c.tickCount - ticked[0] < 5, "Unloaded or went on ticking: " + (c.tickCount - ticked[0]));
            c.setPos(home[0].getX() + .5, home[0].getY(), home[0].getZ() + .5);
        });
        // Walked every tick again, as an order does: not given up at once, and given up half a minute of his own ticks later.
        h.onEachTick(() -> {
            int t = (int) h.getTick() - 710;
            if (t < 0 || c.travel().toward(home[0].offset(12, 0, 0), 2) != CompanionTravel.Step.FAILED) {
                h.assertTrue(t < 700, "The patience no longer runs out: he ticked " + (c.tickCount - ticked[0]) + ", goal " + c.travel().goal());
                return;
            }
            h.assertTrue(t > 500, "Given up for the time he did not tick: after " + t);
            h.getLevel().getChunkSource().removeRegionTicket(net.minecraft.server.level.TicketType.FORCED, away, 0, away);
            h.succeed();
        });
    }

    /**
     * Ticket 151, the other side: he climbs a ladder six blocks while the player walks on above. The player is far from where he was
     * when Oleg left the ground, and has only walked: no leg is dropped for it.
     */
    @GameTest(template = "marathon_far", batch = "tp_ladder", timeoutTicks = 400)
    public static void thePlayerWalkingOnWhileOlegClimbsIsNotTakenForTeleported(GameTestHelper h) {
        for (int x = 0; x <= 40; x++) for (int z = 0; z <= 40; z++) for (int y = 0; y <= 14; y++)
            h.setBlock(new BlockPos(x, y, z), x == 0 || x == 40 || z == 0 || z == 40 ? Blocks.BARRIER
                    : y == 0 ? Blocks.BEDROCK : y <= (z < 20 ? 2 : 8) ? Blocks.STONE : Blocks.AIR);
        for (int y = 3; y <= 8; y++) h.setBlock(new BlockPos(20, y, 19), Blocks.LADDER.defaultBlockState()
                .setValue(net.minecraft.world.level.block.LadderBlock.FACING, net.minecraft.core.Direction.NORTH));
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), 20, 3, 14);
        var player = owned(h, c, 20, 9, 24);
        c.setFollowing(false);
        double[] x = {20.5, .2};
        h.onEachTick(() -> {
            int t = (int) h.getTick() - 10;
            if (t < 0) return;
            if (t == 0) c.setFollowing(true);
            if (x[0] > 34 || x[0] < 6) x[1] = -x[1];
            x[0] += x[1];
            var at = h.absoluteVec(new net.minecraft.world.phys.Vec3(x[0], 9, 24.5));
            player.teleportTo(at.x, at.y, at.z);
            h.assertTrue(c.travel().teleports == 0, "A walking player taken for teleported " + t + " ticks into the following");
            if (c.getY() < h.absolutePos(new BlockPos(0, 9, 0)).getY() - .1 || c.distanceTo(player) > 6) return;
            h.succeed();
        });
    }

    /** A player in sprint-flight, far off: he keeps coming nearer, and no leg is dropped for it. */
    @GameTest(template = "marathon_far", batch = "tp_fast", timeoutTicks = 400)
    public static void thePlayerMovingFastAndSteadilyIsNotTakenForTeleported(GameTestHelper h) {
        for (int x = 0; x <= 60; x++) for (int z = 0; z <= 120; z++) for (int y = 0; y <= 6; y++)
            h.setBlock(new BlockPos(x, y, z), x == 0 || x == 60 || z == 0 || z == 120 ? Blocks.BARRIER : y == 0 ? Blocks.STONE : Blocks.AIR);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), 30, 1, 8);
        var player = owned(h, c, 30, 1, 100);
        c.setFollowing(false);
        c.setSearchRadius(64);
        player.getAbilities().flying = true;
        double[] x = {30.5, 1.09}, apart = {0};
        CompanionNavigation.Meter[] from = {null};
        h.onEachTick(() -> {
            int t = (int) h.getTick() - 10;
            if (t < 0) return;
            if (t == 0) { c.setFollowing(true); apart[0] = c.distanceTo(player); from[0] = CompanionNavigation.meterOf(c); }
            if (x[0] > 45 || x[0] < 15) x[1] = -x[1];
            x[0] += x[1];
            var at = h.absoluteVec(new net.minecraft.world.phys.Vec3(x[0], 1, 100.5));
            player.teleportTo(at.x, at.y, at.z);
            h.assertTrue(c.travel().teleports == 0, "A steadily moving player taken for teleported " + t + " ticks into the following");
            if (t < 200) return;
            long nodes = CompanionNavigation.meterOf(c).since(from[0]).nodes();
            System.out.println("TP151FAST apart=" + apart[0] + " now=" + c.distanceTo(player) + " nodes=" + nodes);
            h.assertTrue(c.distanceTo(player) < apart[0] - 30, "He does not come nearer: " + c.distanceTo(player) + " blocks, " + apart[0] + " at the start");
            h.succeed();
        });
    }

    private static void teleportedBack(GameTestHelper h, int x, int z) {
        // Ground with its top at y 8 up to z 23, three blocks lower from there on; barriers round it.
        for (int i = 0; i <= 40; i++) for (int j = 0; j <= 40; j++) for (int y = 0; y <= 14; y++)
            h.setBlock(new BlockPos(i, y, j), i == 0 || i == 40 || j == 0 || j == 40 ? Blocks.BARRIER
                    : y == 0 ? Blocks.BEDROCK : y <= (j < 24 ? 8 : 5) ? Blocks.DIRT : Blocks.AIR);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), 20, 9, 14);
        var player = owned(h, c, 20, 6, 27);
        c.setFollowing(false);
        c.setSearchRadius(64);
        h.onEachTick(() -> {
            int t = (int) h.getTick() - 10;
            if (t < 0) return;
            if (t == 0) c.setFollowing(true);
            if (t == 22) {
                BlockPos at = h.absolutePos(new BlockPos(x, 9, z));
                h.assertTrue(c.getZ() < h.absolutePos(new BlockPos(0, 0, 23)).getZ() && c.distanceTo(player) > 4, "Not on the way to the ledge: nothing is shown");
                player.teleportTo(at.getX() + .5, at.getY(), at.getZ() + .5);
            }
            if (t < 22) return;
            h.assertTrue(c.getY() > h.absolutePos(new BlockPos(0, 8, 0)).getY(), "He walked off the ledge to where the player was, " + (t - 22) + " ticks after the teleport");
            if (t < 100) return;
            h.assertTrue(c.distanceTo(player) < 6, "Not by the player: " + c.distanceTo(player) + " blocks");
            h.succeed();
        });
    }

    private static CompanionEntity floor(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), 4, 1, 16);
        c.setFollowing(false);
        c.setLifestyle(false, false);
        return c;
    }
}
