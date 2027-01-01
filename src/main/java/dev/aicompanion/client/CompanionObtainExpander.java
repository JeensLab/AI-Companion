package dev.aicompanion.client;

import dev.aicompanion.entity.CompanionBeds;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionGroupLookup;
import dev.aicompanion.entity.CompanionLeaves;
import dev.aicompanion.entity.CompanionLookAround;
import dev.aicompanion.entity.CompanionObtain;
import dev.aicompanion.entity.CompanionWork;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Turns an obtain_item into the steps that get the item, resolving leaves, beds and groups against the companion and the world. */
final class CompanionObtainExpander {
    /** The resolved item and what the resolution learned: why it cannot be got, or the count and the leaf-order flags. */
    private record Target(String item, String refusal, int asked, boolean leaf, boolean byTheBag) { }

    private CompanionObtainExpander() { }

    static CompanionPlanRunner.Expansion expand(CompanionEntity companion, PlannedAction action, boolean newOnly, boolean ownBuilds, Set<String> barren) {
        companion.breaksPlanks(PlannedAction.STANDING.equals(action.slot()));
        if ("obtain_item".equals(action.type()) && action.count() == CompanionWork.ALL_VISIBLE) return visible(companion, action);

        ServerLevel level = (ServerLevel) companion.level();
        Target target = target(companion, level, action);
        if (target.item() == null) return new CompanionPlanRunner.Expansion(List.of(), target.refusal());

        String item = target.item();
        // A bag of several kinds meets the leaf order as one count: the check counts them all, and no tree is cut for it.
        if (target.byTheBag() && CompanionLeaves.isFamily(item))
            return new CompanionPlanRunner.Expansion(List.of(new PlannedAction("verify_item", 0, target.asked(), CompanionLeaves.FAMILY)), null);

        boolean newOnlyOrder = newOnly && !target.leaf() && !"minecraft:obsidian".equals(action.item());
        // A leaf order short of its count takes only the part the bag lacks — the leaves of every kind he carries count
        // toward it — and is checked as one count of leaves, not as the species of the tree he came at.
        String check = item;
        int need = target.asked();
        if (target.leaf() && !target.byTheBag()) {
            need = target.asked() - CompanionLeaves.carried(companion) + companion.carriedCount(item);
            check = CompanionLeaves.FAMILY;
        }

        var plan = companion.obtainPlan(item, need, newOnlyOrder, ownBuilds, barren);
        if (plan.refused()) return new CompanionPlanRunner.Expansion(List.of(), CompanionLookAround.told(companion, item, plan.refusal()));
        return new CompanionPlanRunner.Expansion(steps(companion, level, target.asked(), item, check, plan), null);
    }

    /** «Все такие блоки»: only the blocks that stand, of every member of the kind, with no craft ahead of them. */
    private static CompanionPlanRunner.Expansion visible(CompanionEntity companion, PlannedAction action) {
        var counts = CompanionGroupLookup.visibleCounts(companion, action.item());
        counts.entrySet().removeIf(entry -> entry.getValue() <= 0);
        if (counts.isEmpty()) return new CompanionPlanRunner.Expansion(List.of(), CompanionGroupLookup.noneVisible(companion));

        List<PlannedAction> all = new ArrayList<>();
        for (var entry : counts.entrySet()) {
            // A step gathers at most a stack: more that stands is taken in several.
            for (int left = entry.getValue(); left > 0; left -= 64)
                all.add(new PlannedAction("gather_block", 0, Math.min(64, left), entry.getKey()));
            all.add(new PlannedAction("verify_item", 0, entry.getValue(), entry.getKey()));
        }
        return new CompanionPlanRunner.Expansion(List.copyOf(all), null);
    }

    /**
     * Resolves the item the order really names: a bag that meets the order answers for it whatever tree stands by;
     * «Листва» is the leaf block of a tree he can really gather from (CompanionLeaves); «Кровать» of no colour is the
     * bed the bag makes or holds; a tag is its member that stands.
     */
    private static Target target(CompanionEntity companion, ServerLevel level, PlannedAction action) {
        int asked = action.count();
        boolean family = CompanionLeaves.isFamily(action.item());

        // A leaf order is leaves of any kind, whatever species the order named: the bag that meets it answers, else the
        // species named when its leaves can be come at, else the leaves of any other tree or hedge about (any #minecraft:leaves).
        boolean leaf = family || CompanionLeaves.isLeaf(action.item());
        String item = leaf ? CompanionLeaves.inBag(companion, asked) : action.item();
        boolean byTheBag = item != null;
        if (item == null) item = leaf ? CompanionLeaves.leafTarget(companion, level, action.item(), Math.max(1, asked - CompanionLeaves.carried(companion)))
                : CompanionLeaves.resolve(companion, level, action.item());

        // A species the order named that no other tree or hedge about answers is left to the chain: it says what it sees
        // («Рядом не вижу …»), as it did before the leaves of any kind were tried.
        if (item == null) item = CompanionLeaves.resolve(companion, level, action.item());

        // Nothing to take and not enough carried: the reason and the count he holds — never a flat refusal that hides the part he did bring.
        if (item == null) return new Target(null, CompanionLeaves.refusal(companion, level, asked), asked, leaf, byTheBag);

        // «Кровать» of no colour is the bed the bag makes or holds, rather than a sheep sought for white wool.
        item = CompanionBeds.forBag(companion, item, asked);
        if (item != null && item.startsWith("#")) {
            String member = CompanionGroupLookup.memberOf(companion, item, Math.max(1, asked));
            if (member == null) return new Target(null, "Не понял, какой предмет нужен.", asked, leaf, byTheBag);
            item = member;
        }
        return new Target(item, null, asked, leaf, byTheBag);
    }

    /** The chain's steps with the soil to dig first and the bag check last. */
    private static List<PlannedAction> steps(CompanionEntity companion, ServerLevel level, int asked, String item, String check, CompanionObtain.Plan plan) {
        List<PlannedAction> steps = new ArrayList<>();
        // A crown above every stand cell is climbed on soil he digs himself: the dirt for the column comes first, and
        // «дай земли» is left for a world with no soil about him. Sized for the leaves the order will come at, not only
        // the first: a stair that serves part of a crown still needs the soil for the far leaves.
        int soil = CompanionLeaves.isLeaf(item)
                ? CompanionLeaves.soilToDig(companion, level, item, Math.max(1, asked - CompanionLeaves.carried(companion))) : 0;
        // No gather left in the chain (the bag meets the order): the soil for a column is not dug for nothing.
        if (soil > 0 && !plan.steps().isEmpty()) steps.add(new PlannedAction("gather_dirt", 0, soil, ""));

        for (var step : plan.steps()) steps.add(new PlannedAction(step.type(), 0, step.count(), step.item()));
        steps.add(new PlannedAction("verify_item", 0, asked, check));
        return List.copyOf(steps);
    }
}
