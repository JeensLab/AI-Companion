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

    /** «Стоп» in the middle of the water stops the boat; a loaded save and «продолжай» take it over to the end of the road. */
    @GameTest(template = "large_search", timeoutTicks = 4000, skyAccess = true)
    public static void stopOnTheWaterStopsAndGoOnFinishesTheRoad(GameTestHelper h) {
        Scene s = new Scene(h);
        s.oleg.setItem(0, new ItemStack(Items.OAK_BOAT));
        long[] stopped = {0};
        double[] at = {0};
        h.succeedWhen(() -> {
            if (!s.asked) s.answer();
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
            h.assertTrue(CompanionEvents.executeAction(s.player, "follow", "", 1).success(), "«За мной» refused");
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

    /** A stone floor two thick, a strip of water two deep across the whole arena, he and the player on the west bank. */
    private static final class Scene {
        final GameTestHelper test;
        final CompanionEntity oleg;
        final ServerPlayer player;
        boolean asked, rowed, stays;
        private final int west, east, start, blocks;
        float look = -90;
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
            if (stronghold) oleg.work.course.under.place = h.absolutePos(new BlockPos(start + blocks, 0, LINE));
            h.onEachTick(this::play);
            // The eyes are given before the walk begins.
            if (stronghold) oleg.setItem(1, new ItemStack(Items.ENDER_EYE, 8));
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

        private void put(double x, double z) {
            var at = test.absoluteVec(new net.minecraft.world.phys.Vec3(x + .5, 3, z + .5));
            player.teleportTo(at.x, at.y, at.z);
        }

        /** The player: keeps behind him on land, takes the second seat when asked to, gets out when he says they have arrived. */
        private void play() {
            player.setYRot(look);
            player.setYHeadRot(look);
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
            } else if (x() < west - 1 || x() > east + 2) put(x() - 3, oleg.getZ() - test.absolutePos(BlockPos.ZERO).getZ() - .5);
        }
    }
}
