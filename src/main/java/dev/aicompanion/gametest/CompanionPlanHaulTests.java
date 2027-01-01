package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionDialogue;
import dev.aicompanion.client.CompanionPlanRunner;
import dev.aicompanion.client.CompanionPlanRunner.Attempt;
import dev.aicompanion.client.CompanionPlanRunner.Expansion;
import dev.aicompanion.client.CompanionPlanRunner.State;
import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.entity.CompanionActionResult;
import dev.aicompanion.entity.CompanionCrafting;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/** What a chain's steps bring to the bag and the shortage line a refused craft leaves behind. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionPlanHaulTests {
    private static final State IDLE = new State(false, -1);
    private static final String TORCH = "minecraft:torch", COAL = "minecraft:coal";
    private static final String TORCH_REFUSAL = "Не могу сделать «Факел»: не хватает «Уголь». Материалы сохранены.";
    private static final String NO_CHAIN = "Не умею добывать этот предмет.";

    /** A smelt of charcoal brings the coal the craft lacked, and its count is what the line says. */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void lackLineCountsWhatTheChainBrings(GameTestHelper h) {
        String coal = CompanionDialogue.itemName(COAL);
        var charcoal = List.of(new PlannedAction("smelt_items", 0, 4, "minecraft:charcoal"),
                new PlannedAction("craft_item", 0, 16, TORCH), new PlannedAction("verify_item", 0, 16, TORCH));
        String report = report(new CompanionCrafting.Lack(Items.COAL, true, false), charcoal, Map.of());
        h.assertTrue(report.contains("План остановлен: Не хватает «" + coal + "»: нужно ещё 4. "), report);
        // Coal already in the bag is said beside the count of the chain.
        String carried = report(new CompanionCrafting.Lack(Items.COAL, true, false), charcoal, Map.of(COAL, 5));
        h.assertTrue(carried.contains("План остановлен: Не хватает «" + coal + "»: нужно ещё 4, у меня 5. "), carried);
        h.succeed();
    }

    /** A chain with no counted step for the lacked item names it alone; stone and any-kind wood use their own words. */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void lackLineNamesTheItemAloneOrByFamily(GameTestHelper h) {
        var nothing = List.of(new PlannedAction("craft_item", 0, 16, TORCH), new PlannedAction("verify_item", 0, 16, TORCH));
        String coal = report(new CompanionCrafting.Lack(Items.COAL, true, false), nothing, Map.of());
        h.assertTrue(coal.contains("План остановлен: Не хватает «" + CompanionDialogue.itemName(COAL) + "»."), coal);
        String uncounted = report(new CompanionCrafting.Lack(Items.COAL, false, false), List.of(new PlannedAction("smelt_items", 0, 4, "minecraft:charcoal")), Map.of());
        h.assertTrue(uncounted.contains("План остановлен: Не хватает «" + CompanionDialogue.itemName(COAL) + "»."), uncounted);
        String stone = report(new CompanionCrafting.Lack(Items.COBBLESTONE, true, false),
                List.of(new PlannedAction("gather_stone", 0, 6)), Map.of());
        h.assertTrue(stone.contains("План остановлен: Не хватает булыжника: нужно ещё 6. "), stone);
        String logs = report(new CompanionCrafting.Lack(Items.OAK_LOG, true, true),
                List.of(new PlannedAction("gather_wood", 0, 4, "minecraft:oak_log")), Map.of());
        h.assertTrue(logs.contains("План остановлен: Не хватает брёвен: нужно ещё 4. "), logs);
        h.succeed();
    }

    /** Runs one torch craft that turns into «get it» and is refused, with the given lack and a fresh chain. */
    private static String report(CompanionCrafting.Lack lack, List<PlannedAction> fresh, Map<String, Integer> bag) {
        var plan = List.of(new PlannedAction("craft_item", 0, 16, TORCH));
        return CompanionPlanRunner.run(plan, new HaulPort(lack, fresh, bag)).join().report();
    }

    /** The craft is refused for shortage once; the obtain is refused first, then planned afresh with the given chain. */
    private static final class HaulPort implements CompanionPlanRunner.Port {
        private final CompanionCrafting.Lack lack;
        private final List<PlannedAction> fresh;
        private final Map<String, Integer> bag;
        private boolean refused, freshAsked;
        HaulPort(CompanionCrafting.Lack lack, List<PlannedAction> fresh, Map<String, Integer> bag) {
            this.lack = lack;
            this.fresh = fresh;
            this.bag = bag;
        }
        @Override public String trace() { return "gametest-haul"; }
        @Override public boolean cancelled() { return false; }
        @Override public CompletableFuture<State> state(PlannedAction action) { return CompletableFuture.completedFuture(IDLE); }
        @Override public CompletableFuture<Void> pause(int seconds) { return CompletableFuture.completedFuture(null); }
        @Override public CompletableFuture<Integer> carried(String item) { return CompletableFuture.completedFuture(bag.getOrDefault(item, 0)); }
        @Override public CompletableFuture<CompanionCrafting.Lack> craftLack(String requested, int count, List<PlannedAction> chain) {
            return CompletableFuture.completedFuture(lack);
        }
        @Override public CompletableFuture<Expansion> expand(PlannedAction action) {
            if (!freshAsked) {
                freshAsked = true;
                return CompletableFuture.completedFuture(new Expansion(List.of(), NO_CHAIN));
            }
            return CompletableFuture.completedFuture(new Expansion(fresh, null));
        }
        @Override public CompletableFuture<Attempt> run(PlannedAction action) {
            if (action.type().equals("craft_item") && !refused) {
                refused = true;
                return CompletableFuture.completedFuture(new Attempt(CompanionActionResult.shortage(TORCH_REFUSAL), false));
            }
            return CompletableFuture.completedFuture(new Attempt(CompanionActionResult.ok("Готово."), true));
        }
    }
}
