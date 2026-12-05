package dev.aicompanion.gametest;

import dev.aicompanion.client.CompanionPlanRunner;
import dev.aicompanion.client.CompanionServerPlanPort;
import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.entity.CompanionActionResult;
import dev.aicompanion.entity.CompanionEntity;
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
    private static final int STEPS = 20, SPARE_PICKAXES = 4, TIMEOUT = 9000, COAL_AT = 3, IRON_AT = 6, FAR_ORE_AT = 14;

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
