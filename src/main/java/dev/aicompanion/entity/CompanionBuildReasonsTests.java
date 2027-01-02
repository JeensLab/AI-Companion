package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionBuildReasonsTests {
    @GameTest(template = "empty")
    public static void everyReasonCodeHasItsExactLine(GameTestHelper h) {
        h.assertTrue("no_material".equals(CompanionBuildReasons.noMaterial(false)), "no_material differs");
        h.assertTrue("no_material(cannot_get)".equals(CompanionBuildReasons.noMaterial(true)), "cannot_get differs");
        h.assertTrue("held_by_gate(gate=2)".equals(CompanionBuildReasons.heldByGate(2)), "held_by_gate differs");
        h.assertTrue("held_by_door".equals(CompanionBuildReasons.heldByDoor()), "held_by_door differs");
        h.assertTrue("occupied(above_an_occupied_cell)".equals(CompanionBuildReasons.occupied(null)), "occupied above differs");
        h.assertTrue("occupied(minecraft:zombie@1,0,2)".equals(CompanionBuildReasons.occupied("minecraft:zombie@1,0,2")), "occupied who differs");
        h.assertTrue("not_free(0,0,0 minecraft:stone diggable)".equals(CompanionBuildReasons.notFree("0,0,0 minecraft:stone diggable")), "not_free differs");
        h.assertTrue("unsupported".equals(CompanionBuildReasons.unsupported()), "unsupported differs");
        h.assertTrue("placeable_now".equals(CompanionBuildReasons.placeableNow()), "placeable_now differs");
        Map<String, Integer> rejected = new LinkedHashMap<>();
        rejected.put("fluid", 3);
        h.assertTrue("no_stand_cell(rejected={fluid=3})".equals(CompanionBuildReasons.noStandCell(rejected)), "no_stand_cell differs");
        h.assertTrue("route_ok(feet=4)".equals(CompanionBuildReasons.routeOk(4)), "route_ok differs");
        h.assertTrue("route_partial(feet=2)".equals(CompanionBuildReasons.route("partial", 2)), "route suffix differs");
        h.assertTrue("route_unchecked(feet=1)".equals(CompanionBuildReasons.route(CompanionBuildReasons.ROUTE_UNCHECKED, 1)), "route_unchecked differs");
        h.assertTrue("route_partial(feet=2) scaffold_limit".equals(CompanionBuildReasons.withScaffoldLimit(CompanionBuildReasons.route("partial", 2))), "scaffold_limit differs");
        h.assertTrue("route_partial(feet=2) column_unchecked".equals(CompanionBuildReasons.withColumnUnchecked(CompanionBuildReasons.route("partial", 2))), "column_unchecked differs");
        h.assertTrue("column_available".equals(CompanionBuildReasons.columnAvailable()), "column_available differs");
        h.assertTrue("column_none".equals(CompanionBuildReasons.columnNone()), "column_none differs");
        h.assertTrue("column_none(foot_route_busy)".equals(CompanionBuildReasons.columnNoneFoot("busy")), "column foot route differs");
        Map<String, Integer> counts = new LinkedHashMap<>();
        counts.put("no_floor", 2);
        h.assertTrue("column_available(counts={no_floor=2} best=[0,0,0 option(levels=1); 1,0,0 cell_taken;])".equals(
                        CompanionBuildReasons.column("column_available", counts, List.of("0,0,0 option(levels=1)", "1,0,0 cell_taken"))),
                "the column line differs");
        h.assertTrue(CompanionBuildReasons.routeIsOk(CompanionBuildReasons.ROUTE_FOUND) && !CompanionBuildReasons.routeIsOk("partial"), "routeIsOk is wrong");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void theCheckAndListBudgetsKeepTheirLimits(GameTestHelper h) {
        var two = new CompanionBuildReasons.Budget(2);
        h.assertTrue(two.take() && two.take() && !two.take() && !two.take() && two.used() == 4, "The check budget is off");
        var none = new CompanionBuildReasons.Budget(0);
        h.assertTrue(!none.take(), "A zero budget allowed a check");
        var steps = java.util.stream.IntStream.range(0, 50).boxed().toList();
        h.assertTrue(CompanionBuildReasons.upTo(steps, 40).size() == 40 && CompanionBuildReasons.upTo(steps, 40).getLast() == 39, "The 40-step limit is off");
        h.assertTrue(CompanionBuildReasons.upTo(steps, 100).size() == 50, "A limit past the list cut it");
        h.succeed();
    }
}
