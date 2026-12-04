package dev.aicompanion.gametest;

import com.google.gson.JsonParser;
import dev.aicompanion.client.CompanionPlanCodec;
import dev.aicompanion.client.CompanionWorkCommands;
import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.entity.CompanionActionResult;
import dev.aicompanion.entity.CompanionAgenda;
import dev.aicompanion.entity.CompanionAgendaData;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.entity.CompanionPlaybooks;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

import static dev.aicompanion.gametest.CompanionDiamondGoalTests.Rig;
import static dev.aicompanion.gametest.CompanionDiamondGoalTests.bind;
import static dev.aicompanion.gametest.CompanionDiamondGoalTests.goal;
import static dev.aicompanion.gametest.CompanionDiamondGoalTests.report;
import static dev.aicompanion.gametest.CompanionDiamondGoalTests.state;
import static dev.aicompanion.gametest.CompanionDiamondGoalTests.supplies;
import static dev.aicompanion.gametest.CompanionMineArena.CENTER;
import static dev.aicompanion.gametest.CompanionMineArena.GROUND;
import static dev.aicompanion.gametest.CompanionMineArena.carveMine;
import static dev.aicompanion.gametest.CompanionMineArena.count;

/**
 * A trip to the mine as the player's goal (task 103, ticket 03): «сходи в шахту», «домой» down in the mine with the hand-over of every ore and a
 * reload on the way, an order for ore he does not see turned into a trip, and a goal's iron step with no iron in sight going down for it.
 */
@GameTestHolder(dev.aicompanion.AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionMineTripGoalTests {
    private static final int TIMEOUT = 12000, IRON = 5, COAL = 7;

    private CompanionMineTripGoalTests() { }

    @AfterBatch(batch = "mine_trip_goal") public static void after(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }

    /**
     * «Сходи в шахту» from the foot of his stairs; «домой» once he works the floor: the trip is over, he climbs and hands every ore he carries to the
     * player (raw iron and coal he had), and the goal ends saying so. The companion is reloaded during the hand-over and the goals saved and loaded:
     * nothing is given twice.
     */
    @GameTest(template = "marathon_cave", batch = "mine_trip_goal", timeoutTicks = TIMEOUT)
    public static void homeDownInTheMineEndsTheTripAndHandsOverEveryOreOnce(GameTestHelper h) {
        calledUpFromTheMine(h, "go_to_place", "дом", "ты позвал домой.", true);
    }

    /** «Стоп» down in the mine ends the trip the same way: he climbs and hands over, and the goal is not left held for «продолжай». */
    @GameTest(template = "marathon_cave", batch = "mine_trip_goal", timeoutTicks = TIMEOUT)
    public static void stopDownInTheMineEndsTheTripAndHandsOver(GameTestHelper h) {
        calledUpFromTheMine(h, "stop", "", "ты сказал «стоп».", false);
    }

    private static void calledUpFromTheMine(GameTestHelper h, String action, String item, String why, boolean reload) {
        CompanionDiamondGoalTests.mountain(h, false);
        CompanionEntity first = h.spawn(dev.aicompanion.AICompanionMod.COMPANION.get(), CENTER, GROUND + 1, CENTER);
        first.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        List<ItemStack> bag = new ArrayList<>(List.of(supplies(64, 4)));
        bag.add(new ItemStack(Items.RAW_IRON, IRON));
        bag.add(new ItemStack(Items.COAL, COAL));
        for (int slot = 0; slot < bag.size(); slot++) first.setItem(slot, bag.get(slot));
        Rig r = bind(h, first, 3);
        List<BlockPos> stairs = carveMine(h, first, 0);
        BlockPos foot = stairs.getLast();
        first.teleportTo(foot.getX() + 0.5, foot.getY(), foot.getZ() + 0.5);
        BlockPos entrance = stairs.getFirst();
        r.p().teleportTo(entrance.getX() + 2.5, entrance.getY(), entrance.getZ() + 2.5);
        CompanionActionResult accepted = CompanionEvents.executeAction(r.p(), "pursue_goal", "mine_trip", 1);
        h.assertTrue(accepted.status() == CompanionActionResult.Status.ACCEPTED && accepted.message().contains("Пошёл в шахту за рудой"), "Trip not taken: " + accepted.message());
        boolean[] called = {false}, reloaded = {false};
        h.onEachTick(() -> {
            CompanionEntity c = CompanionEvents.getOwnedCompanion(r.p());
            if (c == null) return;
            if (!called[0] && c.expeditionStage().equals("BRANCH")) {
                called[0] = true;
                CompanionActionResult home = CompanionEvents.executeAction(r.p(), action, item, 1);
                h.assertTrue(home.success() && (!reload || home.message().contains("поднимусь из шахты")), "«" + action + "» was not the end of the trip: " + home.message());
                h.assertTrue(goal(h, r).tripReport().contains(why), "The trip is not over: " + goal(h, r).tripReport());
            }
            if (reload && called[0] && !reloaded[0] && CompanionAgenda.running(r.p().getUUID())) {
                reloaded[0] = true;
                var access = h.getLevel().registryAccess();
                var loaded = CompanionAgendaData.load(CompanionAgendaData.get(h.getLevel().getServer()).save(new CompoundTag(), access), access).active(r.p().getUUID());
                h.assertTrue(loaded != null && loaded.tripReport().equals(goal(h, r).tripReport()), "The trip's end is not in the save: " + (loaded == null ? "no goal" : loaded.tripReport()));
                CompoundTag saved = new CompoundTag();
                c.saveWithoutId(saved);
                c.discard();
                CompanionEntity again = dev.aicompanion.AICompanionMod.COMPANION.get().create(h.getLevel());
                again.load(saved);
                h.assertTrue(h.getLevel().addFreshEntity(again), "Reloaded companion rejected");
            }
        });
        h.succeedWhen(() -> {
            CompanionEntity c = CompanionEvents.getOwnedCompanion(r.p());
            h.assertTrue(state(h, r) == CompanionAgenda.State.COMPLETED, "Goal not done | " + report(h, r));
            h.assertTrue(reloaded[0] == reload && given(h, r, Items.RAW_IRON) == IRON && given(h, r, Items.COAL) == COAL && count(c, Items.RAW_IRON) == 0 && count(c, Items.COAL) == 0,
                    "Given iron " + given(h, r, Items.RAW_IRON) + ", coal " + given(h, r, Items.COAL) + " (reloaded " + reloaded[0] + ") | " + report(h, r));
            String said = goal(h, r).tripReport();
            h.assertTrue(said.contains("Отдал тебе: угля " + COAL + " и железа " + IRON + ".") && said.contains("Ушёл из шахты: " + why), "End: " + said);
        });
    }

    /**
     * The trip's day runs out while he works the floor: the mine step is not cut from outside but ends by its own way, the day said as the reason,
     * climbs, and every ore goes to the player.
     */
    @GameTest(template = "marathon_cave", batch = "mine_trip_goal", timeoutTicks = TIMEOUT)
    public static void theDayOverDownInTheMineEndsTheTripByItsOwnWayUp(GameTestHelper h) {
        CompanionDiamondGoalTests.mountain(h, false);
        CompanionEntity c = h.spawn(dev.aicompanion.AICompanionMod.COMPANION.get(), CENTER, GROUND + 1, CENTER);
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        List<ItemStack> bag = new ArrayList<>(List.of(supplies(64, 4)));
        bag.add(new ItemStack(Items.RAW_IRON, IRON));
        for (int slot = 0; slot < bag.size(); slot++) c.setItem(slot, bag.get(slot));
        Rig r = bind(h, c, 3);
        List<BlockPos> stairs = carveMine(h, c, 0);
        BlockPos foot = stairs.getLast(), entrance = stairs.getFirst();
        c.teleportTo(foot.getX() + 0.5, foot.getY(), foot.getZ() + 0.5);
        r.p().teleportTo(entrance.getX() + 2.5, entrance.getY(), entrance.getZ() + 2.5);
        h.assertTrue(CompanionEvents.executeAction(r.p(), "pursue_goal", "mine_trip", 1).status() == CompanionActionResult.Status.ACCEPTED, "Trip not taken");
        long[] work = {0};
        CompanionActionResult[] ended = {null};
        h.onEachTick(() -> {
            if (work[0] == 0 && c.expeditionStage().equals("BRANCH")) {
                work[0] = c.activeWorkId();
                goal(h, r).ageTrip(dev.aicompanion.entity.CompanionShaftPlan.FLOOR_TICKS);
            }
            if (work[0] != 0 && ended[0] == null && c.workResult(work[0]) != null) ended[0] = c.workResult(work[0]);
        });
        h.succeedWhen(() -> {
            h.assertTrue(ended[0] != null && ended[0].status() != CompanionActionResult.Status.CANCELLED && ended[0].message().contains("Прошёл игровой день"),
                    "The mine step did not end by its own day: " + (ended[0] == null ? "still on" : ended[0].status() + " " + ended[0].message()));
            h.assertTrue(state(h, r) == CompanionAgenda.State.COMPLETED && given(h, r, Items.RAW_IRON) >= IRON && count(c, Items.RAW_IRON) == 0,
                    "Given iron " + given(h, r, Items.RAW_IRON) + " | " + report(h, r));
            h.assertTrue(goal(h, r).tripReport().contains("Ушёл из шахты: Прошёл игровой день"), "End: " + goal(h, r).tripReport());
        });
    }

    /** «Добудь железо» with no iron in sight (A3): not «пусто» but the goal of a trip to the mine for it, with the count said. */
    @GameTest(template = "marathon_cave", batch = "mine_trip_goal", timeoutTicks = 1200)
    public static void anOrderForOreHeDoesNotSeeBecomesATripToTheMine(GameTestHelper h) {
        CompanionDiamondGoalTests.mountain(h, false);
        CompanionEntity c = h.spawn(dev.aicompanion.AICompanionMod.COMPANION.get(), CENTER, GROUND + 1, CENTER);
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        Rig r = bind(h, c, 3);
        CompanionActionResult started = CompanionEvents.executeAction(r.p(), "mine_ore", "minecraft:iron_ore", 3);
        h.assertTrue(started.success(), "Ore order not accepted: " + started.message());
        long id = c.activeWorkId();
        h.succeedWhen(() -> {
            CompanionActionResult result = c.workResult(id);
            h.assertTrue(result != null, "The ore order goes on | " + c.getLastTaskResult());
            h.assertTrue(result.status() == CompanionActionResult.Status.ACCEPTED && result.message().contains("Не вижу рядом руды") && result.message().contains("Пошёл в шахту за железом"), "Result: " + result.message());
            CompanionAgendaData.Goal goal = goal(h, r);
            h.assertTrue(goal != null && goal.playbook().equals("mine:iron") && goal.tier() == 3, "No trip goal: " + (goal == null ? "none" : goal.playbook() + " " + goal.tier()));
            CompanionAgenda.cancel(r.p(), c);
        });
    }

    /** A gear_up goal whose iron is nowhere in sight goes down the mine for it on a trip, instead of the same empty search again. */
    @GameTest(template = "marathon_cave", batch = "mine_trip_goal", timeoutTicks = 2400)
    public static void aGoalsIronStepWithNoIronInSightGoesDownTheMine(GameTestHelper h) {
        Rig r = CompanionDiamondGoalTests.rig(h, false, supplies(64, 4));
        CompanionActionResult accepted = CompanionEvents.executeAction(r.p(), "pursue_goal", "gear_up", 1);
        h.assertTrue(accepted.status() == CompanionActionResult.Status.ACCEPTED, "Goal not accepted: " + accepted.message());
        h.succeedWhen(() -> {
            h.assertTrue(!r.c().expeditionStage().isEmpty(), "No trip down for iron | " + report(h, r));
            CompanionAgenda.cancel(r.p(), r.c());
        });
    }

    /** «Домой» while the trip is held («за мной» first): it does not end the trip, it is the ordinary walk home; the goal stays held. */
    @GameTest(template = "marathon_cave", batch = "mine_trip_goal", timeoutTicks = 200)
    public static void homeWhileTheTripIsHeldDoesNotEndIt(GameTestHelper h) {
        CompanionDiamondGoalTests.mountain(h, false);
        CompanionEntity c = h.spawn(dev.aicompanion.AICompanionMod.COMPANION.get(), CENTER, GROUND + 1, CENTER);
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        Rig r = bind(h, c, 3);
        BlockPos foot = carveMine(h, c, 0).getLast();
        c.teleportTo(foot.getX() + 0.5, foot.getY(), foot.getZ() + 0.5);
        h.assertTrue(CompanionEvents.executeAction(r.p(), "pursue_goal", "mine_trip", 1).status() == CompanionActionResult.Status.ACCEPTED, "Trip not taken");
        CompanionEvents.executeAction(r.p(), "follow", "", 1);
        h.assertTrue(state(h, r) == CompanionAgenda.State.HELD, "Not held: " + state(h, r));
        CompanionActionResult home = CompanionEvents.executeAction(r.p(), "go_to_place", "дом", 1);
        h.assertTrue(!home.message().contains("поднимусь из шахты") && goal(h, r).tripReport().isEmpty() && state(h, r) == CompanionAgenda.State.HELD,
                "«Домой» ended a held trip: " + home.message() + " | " + goal(h, r).tripReport());
        CompanionAgenda.cancel(r.p(), c);
        h.succeed();
    }

    /** A gear_up goal with no iron in sight and the mine switched off: no trip down, and its iron step stops as a failure, not after every attempt. */
    @GameTest(template = "marathon_cave", batch = "mine_trip_goal", timeoutTicks = 2400)
    public static void aGoalsIronStepWithTheMineOffDoesNotGoDown(GameTestHelper h) {
        Rig r = CompanionDiamondGoalTests.rig(h, false, supplies(64, 4));
        r.c().setDiamondMine(false);
        CompanionActionResult accepted = CompanionEvents.executeAction(r.p(), "pursue_goal", "gear_up", 1);
        h.assertTrue(accepted.status() == CompanionActionResult.Status.ACCEPTED, "Goal not accepted: " + accepted.message());
        h.onEachTick(() -> h.assertTrue(r.c().expeditionStage().isEmpty(), "Went down the mine with it off | " + report(h, r)));
        h.succeedWhen(() -> {
            h.assertTrue(state(h, r) == CompanionAgenda.State.BLOCKED && !goal(h, r).reason().contains("попытки исчерпаны"), "Goal: " + state(h, r) + " | " + report(h, r));
            r.c().setDiamondMine(true);
        });
    }

    /** «Сходи в шахту» is the trip for any ore; its id is in the catalog the model may name; a trip for one ore takes 8 when none is said, emeralds have none. */
    @GameTest(template = "empty", batch = "mine_trip_goal")
    public static void theTripIsAPhraseAGoalAndACatalogEntry(GameTestHelper h) {
        PlannedAction trip = CompanionWorkCommands.parse("Олег, сходи в шахту", "Олег");
        h.assertTrue(trip != null && trip.type().equals("pursue_goal") && trip.item().equals("mine_trip"), "Phrase: " + trip);
        var plan = CompanionPlanCodec.parsePlan(JsonParser.parseString("[{\"action\":\"pursue_goal\",\"item\":\"mine_trip\"}]"));
        h.assertTrue(plan.size() == 1 && plan.getFirst().item().equals("mine_trip"), "Model plan: " + plan);
        h.assertTrue(CompanionPlaybooks.of("mine_trip", 1).tier() == 64 && CompanionPlaybooks.of("mine:iron", 0).tier() == 8
                && CompanionPlaybooks.of("mine:emerald", 3) == null && CompanionPlaybooks.of("mine:stone", 3) == null, "Catalog");
        h.succeed();
    }

    /** What the player got of the item: in his inventory, and dropped for him at his feet. */
    private static int given(GameTestHelper h, Rig r, Item item) {
        int given = 0;
        for (int i = 0; i < r.p().getInventory().getContainerSize(); i++) if (r.p().getInventory().getItem(i).is(item)) given += r.p().getInventory().getItem(i).getCount();
        for (ItemEntity drop : h.getLevel().getEntitiesOfClass(ItemEntity.class, r.p().getBoundingBox().inflate(8)))
            if (drop.getItem().is(item) && drop.getPersistentData().getBoolean("aicompanion:gift")) given += drop.getItem().getCount();
        return given;
    }
}
