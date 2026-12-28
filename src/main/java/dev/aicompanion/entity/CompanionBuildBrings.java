package dev.aicompanion.entity;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Which materials of one building the player is to bring. The answer takes a plan of the recipes for every kind (some sixty for a chalet), and the
 * board of a building asks twice a second, so the last answer is kept with all it was made of and given again while that is the same.
 */
final class CompanionBuildBrings {
    /** The board of a building: while he builds, digs or chops the bag changes all the time, and a second later is soon enough. */
    static final int BOARD = 20;
    /** Answers planned, for the test of what a board costs. */
    int planned;

    private record Answer(ServerLevel level, Object recipes, boolean glass, boolean table, List<ItemStack> bag, Set<String> exhausted, Map<Item, Integer> needs, Set<Item> missing, long time, Set<Item> items) { }
    private Answer last;

    /** {@code wait}: how many ticks an answer still serves after the bag changed; other missing kinds or a gathering that failed do not wait. */
    Set<Item> of(ServerLevel level, CompanionEntity owner, CompanionHouseMaterials materials, Map<Item, Integer> needs, int wait) {
        var recipes = level.getRecipeManager().getOrderedRecipes();
        boolean table = owner.hasCraftingTableNearby(), glass = owner.work.buildPlans.makesGlass;
        var exhausted = materials.exhausted();
        var missing = needs.entrySet().stream().filter(need -> need.getValue() > CompanionBuildSummary.carried(owner, need.getKey())).map(Map.Entry::getKey).collect(Collectors.toSet());
        if (last != null && last.level == level && last.recipes == recipes && last.glass == glass && last.exhausted.equals(exhausted) && last.missing.equals(missing)
                && (level.getGameTime() - last.time < wait || last.table == table && last.needs.equals(needs) && ItemStack.listMatches(last.bag, owner.companionInventory)))
            return last.items;
        planned++;
        last = new Answer(level, recipes, glass, table, owner.companionInventory.stream().map(ItemStack::copy).toList(), exhausted, Map.copyOf(needs), missing, level.getGameTime(),
                Set.copyOf(materials.plan(level, needs).lacking().keySet()));
        return last.items;
    }
}
