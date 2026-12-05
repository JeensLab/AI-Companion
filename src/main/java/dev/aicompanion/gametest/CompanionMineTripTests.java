package dev.aicompanion.gametest;

import dev.aicompanion.client.CompanionPlanRunner;
import dev.aicompanion.client.CompanionServerPlanPort;
import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.entity.CompanionActionResult;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionMineBranches;
import dev.aicompanion.entity.CompanionMineSite;
import dev.aicompanion.entity.CompanionShaftPlan;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

import static dev.aicompanion.gametest.CompanionMineArena.CENTER;
import static dev.aicompanion.gametest.CompanionMineArena.DIAMOND_FEET;
import static dev.aicompanion.gametest.CompanionMineArena.GROUND;
import static dev.aicompanion.gametest.CompanionMineArena.count;
import static dev.aicompanion.gametest.CompanionMineArena.ended;
import static dev.aicompanion.gametest.CompanionMineArena.mountain;
import static dev.aicompanion.gametest.CompanionMineArena.report;
import static dev.aicompanion.gametest.CompanionMineArena.rig;

/**
 * A trip for ore (task 103, ticket 03): the norm and each reason to go home end it, and its report names all the ore it brings and why it went home.
 * The floor of the branch tests: stairs of 20 steps north to a foot at Y -58, where every trip of these works its floor.
 */
@GameTestHolder(dev.aicompanion.AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionMineTripTests {
    private static final int STEPS = 20, SPARE_PICKAXES = 4, TIMEOUT = 9000, COAL_AT = 3, IRON_AT = 6, FAR_ORE_AT = 14, FLOODED_AT = 4, HOME_CORNER = 10, BELOW = 4, KEEP_RING = 48, MOVED_BASE = 8, NEAR = 12;

    private CompanionMineTripTests() { }

    /** The norm of the order ends the trip; the coal taken on the way before the iron is in the report, the ordered iron first. */
    @GameTest(batch = "mine_trip", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void theNormEndsTheTripAndTheReportNamesTheOreOnTheWay(GameTestHelper h) {
        CompanionEntity c = floorMine(h);
        BlockPos branch = c.mineSite().foot().relative(Direction.NORTH, CompanionShaftPlan.branchAt(0));
        h.getLevel().setBlock(branch.relative(Direction.WEST, COAL_AT).above().north(), Blocks.COAL_ORE.defaultBlockState(), 2 | 16);
        h.getLevel().setBlock(branch.relative(Direction.WEST, IRON_AT).south(), Blocks.IRON_ORE.defaultBlockState(), 2 | 16);
        long id = start(h, c, "iron", 1);
        h.succeedWhen(() -> {
            CompanionActionResult result = ended(h, c, id);
            h.assertTrue(result.success() && count(c, Items.RAW_IRON) == 1, "The trip did not end with its iron | " + report(c));
            h.assertTrue(result.message().contains("Добыл за поход: железа 1, ещё угля 1") && result.message().contains("набрал, сколько нужно (1)"), "Report: " + result.message());
        });
    }

    /** A game day from the start of the trip sends him home, with that reason. */
    @GameTest(batch = "mine_trip", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aGameDayEndsTheTrip(GameTestHelper h) {
        CompanionEntity c = floorMine(h);
        long id = start(h, c, "iron", 4);
        h.onEachTick(() -> { if (c.expeditionStage().equals("BRANCH")) c.expireExpeditionStep(); });
        h.succeedWhen(() -> wentHome(h, c, id, "Прошёл игровой день"));
    }

    /** Health at half sends him home. */
    @GameTest(batch = "mine_trip", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void halfHealthEndsTheTrip(GameTestHelper h) {
        CompanionEntity c = floorMine(h);
        c.setHealth(c.getMaxHealth() / 2 - 1);
        long id = start(h, c, "iron", 4);
        h.succeedWhen(() -> wentHome(h, c, id, "Здоровья осталось половина"));
    }

    /** Hungry with no food in the bag sends him home. */
    @GameTest(batch = "mine_trip", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void noFoodEndsTheTrip(GameTestHelper h) {
        CompanionEntity c = floorMine(h);
        clear(c, stack -> stack.is(Items.BREAD));
        long id = start(h, c, "iron", 4);
        h.succeedWhen(() -> wentHome(h, c, id, "Голоден, а еды нет"));
    }

    /** Out of torches with nothing to make them of, in the dark: home, not up for light and back down. */
    @GameTest(batch = "mine_trip", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void noTorchesEndTheTrip(GameTestHelper h) {
        CompanionEntity c = floorMine(h);
        clear(c, stack -> stack.is(Items.TORCH));
        long id = start(h, c, "iron", 4);
        h.succeedWhen(() -> wentHome(h, c, id, "Факелы кончились"));
    }

    /** The last pickaxe nearly worn out and none to make: home with it. */
    @GameTest(batch = "mine_trip", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void theLastPickaxeEndsTheTrip(GameTestHelper h) {
        CompanionEntity c = floorMine(h);
        clear(c, stack -> stack.is(Items.STONE_PICKAXE) || stack.is(Items.IRON_PICKAXE));
        ItemStack worn = new ItemStack(Items.STONE_PICKAXE);
        worn.setDamageValue(worn.getMaxDamage() - 3);
        c.setItemSlot(EquipmentSlot.MAINHAND, worn);
        long id = start(h, c, "iron", 4);
        h.succeedWhen(() -> wentHome(h, c, id, "Кирки на исходе"));
    }

    /** A bag with no room for the ordered ore sends him home with what he has. */
    @GameTest(batch = "mine_trip", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aFullBagEndsTheTrip(GameTestHelper h) {
        CompanionEntity c = floorMine(h);
        h.getLevel().setBlock(c.mineSite().foot().relative(Direction.NORTH, CompanionShaftPlan.branchAt(0)).relative(Direction.WEST, IRON_AT).south(), Blocks.IRON_ORE.defaultBlockState(), 2 | 16);
        clear(c, stack -> stack.is(Items.COBBLESTONE));
        c.setItem(4, new ItemStack(Items.COBBLESTONE, 64));
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).isEmpty()) c.setItem(slot, new ItemStack(Items.STRING, 64));
        long id = start(h, c, "iron", 4);
        h.succeedWhen(() -> wentHome(h, c, id, "Сумка полна"));
    }

    /**
     * Stone pickaxes only and an order for diamonds: the diamond deep in the first branch is seen, left whole, remembered and said in the report. The
     * next trip with an iron pickaxe from the entrance goes to it first: it is gone before the floor opens one cell more. The memory is in the save.
     */
    @GameTest(batch = "mine_trip", template = "marathon_cave", timeoutTicks = 3 * TIMEOUT)
    public static void oreWithNoPickaxeForItIsRememberedAndTakenFirstNextTime(GameTestHelper h) {
        CompanionEntity c = floorMine(h);
        clear(c, stack -> stack.is(Items.IRON_PICKAXE));
        BlockPos diamond = c.mineSite().foot().relative(Direction.NORTH, CompanionShaftPlan.branchAt(0)).relative(Direction.WEST, FAR_ORE_AT).south();
        h.getLevel().setBlock(diamond, Blocks.DIAMOND_ORE.defaultBlockState(), 2 | 16);
        long first = start(h, c, "diamond", 1);
        long[] second = {-1};
        int[] opened = {-1};
        h.onEachTick(() -> {
            if (second[0] >= 0) {
                if (!h.getLevel().getBlockState(diamond).is(Blocks.DIAMOND_ORE))
                    h.assertTrue(c.mineSite().opened() == opened[0], "The floor opened " + (c.mineSite().opened() - opened[0]) + " cells before the remembered diamond | " + report(c));
                return;
            }
            if (c.isWorking()) {
                if (c.mineSite().rememberedOre().contains(diamond)) c.expireExpeditionStep();
                return;
            }
            CompanionActionResult result = ended(h, c, first);
            h.assertTrue(h.getLevel().getBlockState(diamond).is(Blocks.DIAMOND_ORE) && c.mineSite().rememberedOre().equals(List.of(diamond)), "The diamond is not whole and remembered | " + report(c));
            h.assertTrue(result.message().contains("Видел, но взять нечем: алмазная руда — 1 (нужна железная кирка)"), "Report: " + result.message());
            CompoundTag tag = new CompoundTag();
            c.mineSite().save(tag);
            CompanionMineSite loaded = new CompanionMineSite();
            loaded.load(tag);
            h.assertTrue(loaded.rememberedOre().equals(List.of(diamond)), "The memory is not in the save: " + loaded.rememberedOre());
            c.setItem(1, new ItemStack(Items.IRON_PICKAXE));
            BlockPos entrance = c.mineSite().entrance();
            c.teleportTo(entrance.getX() + 0.5, entrance.getY(), entrance.getZ() + 0.5);
            opened[0] = c.mineSite().opened();
            second[0] = start(h, c, "diamond", 1);
        });
        h.succeedWhen(() -> {
            h.assertTrue(second[0] >= 0 && count(c, Items.DIAMOND) >= 1 && !h.getLevel().getBlockState(diamond).is(Blocks.DIAMOND_ORE), "No remembered diamond yet | " + report(c));
            h.assertTrue(c.mineSite().rememberedOre().isEmpty(), "The diamond taken is still remembered: " + c.mineSite().rememberedOre());
        });
    }

    /**
     * «Добудь 2 железа» and a give after it, as one plan, with one iron beside the foot of his stairs (the owner 04.12): what the ore order does not
     * take is fetched by a trip to the floor, he comes up his stairs, and only then the plan goes on and gives both to the player at the entrance.
     */
    @GameTest(batch = "mine_trip", template = "marathon_cave", timeoutTicks = 2 * TIMEOUT)
    public static void aPlanShortOfTheOreInSightFetchesTheRestFromTheMineThenGoesOn(GameTestHelper h) {
        CompanionEntity c = floorMine(h);
        BlockPos foot = c.mineSite().foot();
        h.getLevel().setBlock(foot.east(), Blocks.IRON_ORE.defaultBlockState(), 2 | 16);
        h.getLevel().setBlock(foot.relative(Direction.NORTH, CompanionShaftPlan.branchAt(0)).relative(Direction.WEST, IRON_AT).south(), Blocks.IRON_ORE.defaultBlockState(), 2 | 16);
        var player = (net.minecraft.server.level.ServerPlayer) h.getLevel().getPlayerByUUID(c.getOwnerId());
        BlockPos entrance = c.mineSite().entrance();
        player.teleportTo(entrance.getX() + 2.5, entrance.getY(), entrance.getZ() + 2.5);
        var plan = List.of(new PlannedAction("mine_ore", 0, 2, "minecraft:iron_ore"), new PlannedAction("give_items", 0, 2, "minecraft:raw_iron"));
        var outcome = CompanionPlanRunner.run(plan, new CompanionServerPlanPort(h.getLevel().getServer(), c.getOwnerId(), "gametest-ore-rest", () -> false));
        h.succeedWhen(() -> {
            h.assertTrue(outcome.isDone(), "The plan goes on | " + report(c));
            String said = outcome.join().report();
            int given = 0;
            for (int i = 0; i < player.getInventory().getContainerSize(); i++) if (player.getInventory().getItem(i).is(Items.RAW_IRON)) given += player.getInventory().getItem(i).getCount();
            for (var drop : h.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, player.getBoundingBox().inflate(8))) if (drop.getItem().is(Items.RAW_IRON)) given += drop.getItem().getCount();
            h.assertTrue(said.contains("иду за остальными") && given == 2, "Given " + given + " | plan: " + said + " | " + report(c));
        });
    }

    /**
     * Two trips one after the other (spec A7): the first ends at the iron in the first branch; the second starts on the surface by the entrance, walks
     * down the same stairs and goes on with that branch to its end before the next one. No new entrance, no new stairs.
     */
    @GameTest(batch = "mine_trip", template = "marathon_cave", timeoutTicks = 2 * TIMEOUT)
    public static void aSecondTripGoesOnWithTheSameStairsAndBranch(GameTestHelper h) {
        CompanionEntity c = floorMine(h);
        BlockPos entrance = c.mineSite().entrance(), foot = c.mineSite().foot();
        List<BlockPos> stairs = List.copyOf(c.mineSite().stands());
        h.getLevel().setBlock(foot.relative(Direction.NORTH, CompanionShaftPlan.branchAt(0)).relative(Direction.WEST, IRON_AT).south(), Blocks.IRON_ORE.defaultBlockState(), 2 | 16);
        h.getLevel().setBlock(foot.relative(Direction.NORTH, CompanionShaftPlan.branchAt(1)).relative(Direction.EAST, IRON_AT).south(), Blocks.IRON_ORE.defaultBlockState(), 2 | 16);
        long first = start(h, c, "iron", 1);
        long[] second = {-1};
        int[] firstBranch = {-1};
        h.onEachTick(() -> {
            if (second[0] >= 0 || c.isWorking()) return;
            h.assertTrue(ended(h, c, first).success() && !c.mineSite().tunnels().isEmpty(), "The first trip did not end with its iron | " + report(c));
            firstBranch[0] = CompanionMineBranches.length(c.mineSite().tunnels().get(0).branches().get(0));
            c.teleportTo(entrance.getX() + 2.5, entrance.getY(), entrance.getZ() + 0.5);
            second[0] = start(h, c, "iron", 1);
        });
        h.succeedWhen(() -> {
            h.assertTrue(second[0] >= 0 && !c.isWorking() && ended(h, c, second[0]).success() && count(c, Items.RAW_IRON) >= 2, "The second trip has not brought its iron | " + report(c));
            h.assertTrue(c.mineSite().entrance().equals(entrance) && c.mineSite().stands().equals(stairs), "Another mine: entrance " + c.mineSite().entrance().toShortString() + ", stands " + c.mineSite().stands().size());
            List<CompanionMineSite.Tunnel> tunnels = c.mineSite().tunnels();
            h.assertTrue(tunnels.size() == 1 && tunnels.get(0).direction() == Direction.NORTH && tunnels.get(0).branches().size() >= 2 && firstBranch[0] < CompanionShaftPlan.BRANCH_CELLS
                    && CompanionMineBranches.length(tunnels.get(0).branches().get(0)) == CompanionShaftPlan.BRANCH_CELLS, "The first branch (" + firstBranch[0] + " after the first trip) was not gone on with: " + tunnels);
        });
    }

    /**
     * The entrance of his mine and its first step are filled in (spec 12, A9): a big cave-in, from the surface his stairs lead nowhere, so the record is
     * forgotten and a new mine is begun beside it, not on the old entrance.
     */
    @GameTest(batch = "mine_trip", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aFilledInEntranceIsForgottenAndANewMineBegunBesideIt(GameTestHelper h) { brokenMine(h, false, "iron", 0, mine -> { }); }

    /** The same for stairs flooded a few steps down: the way to the floor is gone. */
    @GameTest(batch = "mine_trip", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void floodedStairsAreForgottenAndANewMineBegunBesideThem(GameTestHelper h) { brokenMine(h, true, "iron", 0, mine -> { }); }

    /** The order found him under the entrance and out of the sky (below it in a cut): the stairs are judged once he comes up to the entrance. */
    @GameTest(batch = "mine_trip", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void stairsFloodedWhileHeWasBelowTheEntranceAreForgottenAtIt(GameTestHelper h) { brokenMine(h, true, "iron", BELOW, mine -> { }); }

    /**
     * A trip for any ore to a mine forgotten works the first floor of the new one, not the floor the old stairs went down to: the new mine has no stairs,
     * and the first floor in this arena is the surface itself.
     */
    @GameTest(batch = "mine_trip", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aTripForAnyOreToAForgottenMineWorksTheFirstFloorOfTheNewOne(GameTestHelper h) {
        brokenMine(h, true, "any", 0, mine -> h.assertTrue(!mine.tunnels().isEmpty() && mine.stands().size() <= 1, "Not at work on the first floor of the new mine: stands " + mine.stands().size() + ", tunnels " + mine.tunnels()));
    }

    private static void brokenMine(GameTestHelper h, boolean flooded, String ore, int below, java.util.function.Consumer<CompanionMineSite> then) {
        CompanionEntity c = floorMine(h);
        BlockPos entrance = c.mineSite().entrance();
        List<BlockPos> stairs = List.copyOf(c.mineSite().stands());
        if (flooded) h.getLevel().setBlock(stairs.get(FLOODED_AT), Blocks.WATER.defaultBlockState(), 3);
        else for (BlockPos stand : List.of(entrance, stairs.getFirst())) for (BlockPos cell : CompanionShaftPlan.column(stand)) h.getLevel().setBlock(cell, Blocks.DIRT.defaultBlockState(), 2 | 16);
        // Below: a cut east of the entrance, its floor BELOW blocks down, stepping up to the surface away from the entrance.
        for (int k = 0; k <= below; k++) for (int up = 0; up < 3; up++) h.getLevel().setBlock(entrance.offset(3 + k, k - below + up, 0), Blocks.AIR.defaultBlockState(), 2 | 16);
        c.teleportTo(entrance.getX() + 3.5, entrance.getY() - below, entrance.getZ() + 0.5);
        start(h, c, ore, 1);
        h.succeedWhen(() -> {
            CompanionMineSite mine = c.mineSite();
            h.assertTrue(mine.exists() && !mine.entrance().equals(entrance), "Still the old mine, he at " + c.blockPosition().toShortString() + ", its entrance " + entrance.toShortString() + ", stands " + mine.stands().size() + " | " + report(c));
            int away = Math.max(Math.abs(mine.entrance().getX() - entrance.getX()), Math.abs(mine.entrance().getZ() - entrance.getZ()));
            h.assertTrue(away >= CompanionShaftPlan.NEW_MINE_AWAY, "The new mine is on the old one: " + away + " blocks off, at " + mine.entrance().toShortString() + ", he at " + c.blockPosition().toShortString() + " | " + report(c));
            h.assertTrue(stairs.stream().allMatch(stand -> mine.dug().contains(stand)) && mine.stands().stream().noneMatch(stairs::contains), "The air of the old mine is not his own: " + mine.dug().size() + " cells kept");
            // The way down of the new mine keeps out of the old one (its straight run, as the entrance search foresees it).
            for (int k = 0; k <= STEPS; k += 4) {
                BlockPos ahead = mine.entrance().relative(mine.stairDirection(), k);
                for (BlockPos old : stairs) h.assertTrue(Math.max(Math.abs(ahead.getX() - old.getX()), Math.abs(ahead.getZ() - old.getZ())) >= CompanionShaftPlan.NEW_MINE_AWAY,
                        "The new stairs " + mine.stairDirection() + " from " + mine.entrance().toShortString() + " run into the old ones at " + old.toShortString());
            }
            then.accept(mine);
        });
    }

    /**
     * A few cells of soil in the second step (a small cave-in) and a trapdoor the player put over the stairs are no reason to forget the mine: a dig
     * for diamonds keeps its entrance and goes down to the old foot, digging the stairs on from where the check of the record cut them (an order for
     * iron would work the surface of this arena, its first floor, once they are cut).
     */
    @GameTest(batch = "mine_trip", template = "marathon_cave", timeoutTicks = 2 * TIMEOUT)
    public static void aSmallCaveInIsDugOutAndTheMineKept(GameTestHelper h) {
        CompanionEntity c = floorMine(h);
        for (BlockPos cell : CompanionShaftPlan.column(c.mineSite().stands().get(1))) h.getLevel().setBlock(cell, Blocks.DIRT.defaultBlockState(), 2 | 16);
        keptMine(h, c, "a small cave-in");
    }

    @GameTest(batch = "mine_trip", template = "marathon_cave", timeoutTicks = 2 * TIMEOUT)
    public static void aTrapdoorOverTheStairsIsNoCaveIn(GameTestHelper h) {
        CompanionEntity c = floorMine(h);
        h.getLevel().setBlock(c.mineSite().stands().getFirst(), Blocks.OAK_TRAPDOOR.defaultBlockState().setValue(net.minecraft.world.level.block.TrapDoorBlock.HALF, net.minecraft.world.level.block.state.properties.Half.TOP), 2 | 16);
        keptMine(h, c, "a trapdoor");
    }

    /** Level stands of a base moved along a corridor two cells high ({@link CompanionMineSite#rebase}): the rock over them is no cave-in. */
    @GameTest(batch = "mine_trip", template = "marathon_cave", timeoutTicks = 2 * TIMEOUT)
    public static void theLevelStandsOfAMovedBaseAreNoCaveIn(GameTestHelper h) {
        CompanionEntity c = floorMine(h);
        BlockPos foot = c.mineSite().foot();
        for (int k = 1; k <= MOVED_BASE; k++) for (int up = 0; up < 2; up++) h.getLevel().setBlock(foot.relative(Direction.WEST, k).above(up), Blocks.AIR.defaultBlockState(), 2 | 16);
        h.assertTrue(c.mineSite().rebase(MOVED_BASE, Direction.WEST) && c.mineSite().stands().size() == STEPS + MOVED_BASE, "The base was not moved: " + c.mineSite().stands().size());
        keptMine(h, c, "a moved base");
    }

    private static void keptMine(GameTestHelper h, CompanionEntity c, String what) {
        BlockPos entrance = c.mineSite().entrance();
        List<BlockPos> stairs = List.copyOf(c.mineSite().stands());
        c.teleportTo(entrance.getX() + 3.5, entrance.getY(), entrance.getZ() + 0.5);
        start(h, c, "", 1);
        h.onEachTick(() -> h.assertTrue(c.mineSite().entrance().equals(entrance), "The mine was forgotten for " + what + ": now at " + c.mineSite().entrance().toShortString()));
        h.succeedWhen(() -> h.assertTrue(c.getBlockY() <= stairs.getLast().getY() + 1, "Not down to the old foot yet: at " + c.blockPosition().toShortString() + ", stands " + c.mineSite().stands().size() + " | " + report(c)));
    }

    /**
     * The search for an entrance in the ring round the home that finds no spot stops at {@link CompanionShaftPlan#HOME_FAR} with each column it looks
     * round at full cost: here every column is good ground, and every way down runs into a mine forgotten all round. The time is in the log.
     */
    @GameTest(batch = "mine_trip", template = "marathon_cave")
    public static void aSearchRoundTheHomeWithNoSpotStaysCheap(GameTestHelper h) {
        mountain(h, false);
        BlockPos home = h.absolutePos(new BlockPos(CENTER, GROUND + 1, CENTER));
        List<BlockPos> ring = new java.util.ArrayList<>();
        for (int k = -KEEP_RING; k <= KEEP_RING; k += 4) ring.addAll(List.of(home.offset(k, 0, -KEEP_RING), home.offset(k, 0, KEEP_RING), home.offset(-KEEP_RING, 0, k), home.offset(KEEP_RING, 0, k)));
        java.util.Set<Long> keep = CompanionShaftPlan.keepOut(ring);
        long[] nanos = new long[2];
        CompanionShaftPlan.Entrance found = null;
        for (int run = 0; run < nanos.length; run++) {
            long at = System.nanoTime();
            found = CompanionShaftPlan.chooseEntrance(h.getLevel(), home, CompanionShaftPlan.HOME_NEAR, CompanionShaftPlan.HOME_FAR, keep);
            nanos[run] = System.nanoTime() - at;
        }
        dev.aicompanion.AICompanionMod.LOGGER.info("entrance search with no spot: {} ms cold, {} ms warm", nanos[0] / 1_000_000.0, nanos[1] / 1_000_000.0);
        h.assertTrue(found == null, "A spot was found: " + found);
        h.assertTrue(nanos[1] < 50_000_000L, "The search with no spot took " + nanos[1] / 1_000_000.0 + " ms");
        h.succeed();
    }

    /** By a river with no home the search round him goes on past the columns by the water: a spot 8 to 12 blocks off it is found (as in #256). */
    @GameTest(batch = "mine_trip", template = "marathon_cave")
    public static void byARiverWithNoHomeASpotPastTheWaterIsFound(GameTestHelper h) {
        mountain(h, false);
        BlockPos here = h.absolutePos(new BlockPos(CENTER, GROUND + 1, CENTER));
        for (int z = 0; z < CompanionMineArena.SIZE; z++) h.getLevel().setBlock(h.absolutePos(new BlockPos(CENTER, GROUND, z)), Blocks.WATER.defaultBlockState(), 2 | 16);
        CompanionShaftPlan.Entrance found = CompanionShaftPlan.chooseEntrance(h.getLevel(), here, 0, NEAR, java.util.Set.of());
        int off = found == null ? -1 : Math.abs(found.feet().getX() - here.getX());
        h.assertTrue(found != null && off >= CompanionShaftPlan.HOME_NEAR && off <= NEAR, "No spot past the river: " + found);
        h.succeed();
    }

    /**
     * With a home (spec 12) a new mine begins 8 to 24 blocks off it, though the order found him far from it: not where he stood, as with no home, and
     * not right by the house.
     */
    @GameTest(batch = "mine_trip", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aNewMineBeginsInTheRingRoundTheHome(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = rig(h, HOME_CORNER + CompanionShaftPlan.HOME_FAR, GROUND + 1, HOME_CORNER + CompanionShaftPlan.HOME_FAR);
        var player = (net.minecraft.server.level.ServerPlayer) h.getLevel().getPlayerByUUID(c.getOwnerId());
        BlockPos home = h.absolutePos(new BlockPos(HOME_CORNER, GROUND + 1, HOME_CORNER)), here = c.blockPosition();
        player.teleportTo(home.getX() + 0.5, home.getY(), home.getZ() + 0.5);
        h.assertTrue(dev.aicompanion.entity.CompanionEvents.executeAction(player, "set_home", "", 1).success(), "Home not taken");
        start(h, c, "iron", 1);
        h.succeedWhen(() -> {
            h.assertTrue(c.mineSite().exists(), "No mine yet | " + report(c));
            BlockPos at = c.mineSite().entrance();
            int fromHome = Math.max(Math.abs(at.getX() - home.getX()), Math.abs(at.getZ() - home.getZ())), fromHim = Math.max(Math.abs(at.getX() - here.getX()), Math.abs(at.getZ() - here.getZ()));
            h.assertTrue(fromHome >= CompanionShaftPlan.HOME_NEAR && fromHome <= CompanionShaftPlan.HOME_FAR && fromHim > CompanionShaftPlan.HOME_NEAR,
                    "The entrance is " + fromHome + " off the home and " + fromHim + " off where he stood");
        });
    }

    private static long start(GameTestHelper h, CompanionEntity c, String ore, int count) {
        h.assertTrue(c.startWork("dig_for_diamonds", ore, count).success(), "Trip not accepted: " + c.getLastTaskResult());
        return c.activeWorkId();
    }

    private static void wentHome(GameTestHelper h, CompanionEntity c, long id, String why) {
        CompanionActionResult result = ended(h, c, id);
        h.assertTrue(result.message().contains("Ушёл из шахты: ") && result.message().contains(why), "Not home for «" + why + "»: " + result.message());
    }

    private static void clear(CompanionEntity c, java.util.function.Predicate<ItemStack> which) {
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (which.test(c.getItem(slot))) c.setItem(slot, ItemStack.EMPTY);
        if (which.test(c.getItemBySlot(EquipmentSlot.MAINHAND))) c.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
    }

    /** As in {@link CompanionMineBranchTests}: stairs of {@link #STEPS} steps north to a foot at Y -58, he at the foot with spare stone pickaxes. */
    private static CompanionEntity floorMine(GameTestHelper h) {
        mountain(h, false);
        BlockPos foot = h.absolutePos(new BlockPos(CENTER, DIAMOND_FEET, CENTER));
        BlockPos entrance = foot.relative(Direction.SOUTH, STEPS).above(STEPS);
        List<BlockPos> stairs = CompanionShaftPlan.stands(entrance, Direction.NORTH, STEPS);
        for (BlockPos stand : stairs) for (BlockPos cell : CompanionShaftPlan.column(stand)) h.getLevel().setBlock(cell, Blocks.AIR.defaultBlockState(), 2 | 16);
        CompanionEntity c = rig(h, CENTER, DIAMOND_FEET, CENTER);
        c.mineSite().start(entrance, Direction.NORTH);
        for (BlockPos stand : stairs.subList(1, stairs.size())) c.mineSite().reached(stand);
        for (int slot = 6; slot < 6 + SPARE_PICKAXES; slot++) c.setItem(slot, new ItemStack(Items.STONE_PICKAXE));
        return c;
    }
}
