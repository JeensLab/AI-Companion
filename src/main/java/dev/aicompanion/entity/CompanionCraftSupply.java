package dev.aicompanion.entity;

import dev.aicompanion.client.PlannedAction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What a craft the bag cannot make takes from the chests, and what is still short of it: the craft's own planner asked about
 * a bag with the chests' stacks in it (never a second planner). Asked once for an order, never a tick.
 */
public final class CompanionCraftSupply {
    private CompanionCraftSupply() { }

    /**
     * The take_items steps to run before the craft: only what the plan spends beyond the bag, from the chests round him and of
     * his home. None with the switch about the player's chests off; a deed of his own takes from his own chests only.
     */
    public static List<PlannedAction> takes(CompanionEntity c, String item, int count, boolean forPlayer) {
        if (!(c.level() instanceof ServerLevel level) || !c.autonomy.storesInPlayersChests()) return List.of();
        // The order the craft would turn away takes nothing: the thing is made already.
        if (forPlayer && c.owed(item) >= count || !forPlayer && count == 1 && c.alreadyMade(item) != null) return List.of();
        List<ItemStack> bag = new CompanionBag(c).carriedForPlan();
        if (CompanionCrafting.plan(level, bag, item, count, bench(c), cutter(c)).success()) return List.of();
        Map<Item, Integer> stored = new LinkedHashMap<>();
        Set<Item> kept = new LinkedHashSet<>();
        List<ItemStack> stock = stock(c, level);
        // A take goes by the id: of a thing with an enchanted or named one in a chest nothing is asked for.
        for (ItemStack stack : stock) if (stack.isEnchanted() || stack.has(net.minecraft.core.component.DataComponents.CUSTOM_NAME)) kept.add(stack.getItem());
        stock.removeIf(stack -> kept.contains(stack.getItem()));
        for (ItemStack stack : stock) stored.merge(stack.getItem(), stack.getCount(), Integer::sum);
        // The planner copies its bag at every step of its search: it sees only what the order is made of, in as few stacks as can
        // be, and no more of a thing than the largest order spends (64 crafts of 9).
        var made = BuiltInRegistries.ITEM.getOptional(net.minecraft.resources.ResourceLocation.tryParse(item)).orElse(Items.AIR);
        Set<Item> chain = CompanionCrafting.chainMaterials(level, made, Integer.MAX_VALUE);
        stock.clear();
        stored.forEach((kind, total) -> {
            if (chain.contains(kind)) stacks(stock, kind, Math.min(total, 64 * 9));
        });
        if (stock.isEmpty()) return List.of();
        List<PlannedAction> takes = new ArrayList<>();
        beyondBag(c, level, bag, stock, item, count, bench(c)).forEach((needed, amount) -> {
            for (int left = Math.min(amount, stored.getOrDefault(needed, 0)); left > 0; left -= 64)
                takes.add(new PlannedAction("take_items", 0, Math.min(left, 64), BuiltInRegistries.ITEM.getKey(needed).toString()));
        });
        return takes;
    }

    /** «брёвна — 2», «Уголь — 16»: what the bag lacks for the order, through every craft on the way. Empty when the bag makes it. */
    public static List<String> lacking(CompanionEntity c, String item, int count) {
        if (!(c.level() instanceof ServerLevel level)) return List.of();
        List<ItemStack> bag = new CompanionBag(c).carriedForPlan();
        List<String> parts = new ArrayList<>();
        // As CompanionCrafting.lack: with no bench by, an order short of its own material is judged as if one stood there.
        boolean bench = bench(c) || !CompanionCrafting.plan(level, bag, item, count, true, cutter(c)).success();
        Map<Item, Integer> lacked = beyondBag(c, level, bag, List.of(), item, count, bench);
        lacked.forEach((needed, amount) -> {
            String name = "«" + new ItemStack(needed).getHoverName().getString() + "»";
            // Logs any wood serves are said as logs, not as the kind the planner happened to try.
            if (new ItemStack(needed).is(ItemTags.LOGS)) {
                List<ItemStack> swapped = new ArrayList<>(bag);
                lacked.forEach((other, more) -> swapped.add(new ItemStack(other != needed ? other : needed == Items.OAK_LOG ? Items.BIRCH_LOG : Items.OAK_LOG, more)));
                if (CompanionCrafting.plan(level, swapped, item, count, bench, cutter(c)).success()) name = "брёвна";
            }
            parts.add(name + " — " + amount);
        });
        return parts;
    }

    private static boolean bench(CompanionEntity c) {
        return c.hasCraftingTableNearby() || c.hasKnownCraftingTableWithin(16) || c.placement.seesCraftingTableWithin(16);
    }

    private static boolean cutter(CompanionEntity c) { return c.placement.inReach(Blocks.STONECUTTER) != null; }

    /**
     * What the order spends of each thing beyond what the bag holds, with the stock at hand: each thing still lacked is stood
     * in for by plenty of it until the plan goes through. Empty when the bag makes it, or for a failure that is no shortage.
     */
    private static Map<Item, Integer> beyondBag(CompanionEntity c, ServerLevel level, List<ItemStack> bag, List<ItemStack> stock, String item, int count, boolean bench) {
        List<ItemStack> all = new ArrayList<>(bag);
        all.addAll(stock);
        var plan = CompanionCrafting.plan(level, all, item, count, bench, cutter(c));
        Set<Item> stoodIn = new LinkedHashSet<>();
        while (!plan.success() && plan.shortage() && plan.missingItem() != null && stoodIn.size() < 8 && stoodIn.add(plan.missingItem())) {
            for (int stack = 0; stack < 12; stack++) all.add(new ItemStack(plan.missingItem(), plan.missingItem().getDefaultMaxStackSize()));
            plan = CompanionCrafting.plan(level, all, item, count, bench, cutter(c));
        }
        if (!plan.success()) return Map.of();
        Map<Item, Integer> spent = new LinkedHashMap<>();
        for (ItemStack stack : all) if (!stack.isEmpty()) spent.merge(stack.getItem(), stack.getCount(), Integer::sum);
        for (ItemStack stack : plan.inventory()) if (!stack.isEmpty()) spent.merge(stack.getItem(), -stack.getCount(), Integer::sum);
        for (ItemStack stack : bag) if (!stack.isEmpty()) spent.computeIfPresent(stack.getItem(), (key, left) -> left - stack.getCount());
        spent.values().removeIf(left -> left <= 0);
        if (!stock.isEmpty()) trim(c, level, bag, spent, item, count, bench);
        return spent;
    }

    /**
     * The planner takes a ready thing from the bag it is given before it saws its own log, and cannot tell the chest's from his:
     * each thing is cut down to the least the order still goes through with.
     */
    private static void trim(CompanionEntity c, ServerLevel level, List<ItemStack> bag, Map<Item, Integer> spent, String item, int count, boolean bench) {
        for (var entry : spent.entrySet()) {
            int low = 0, high = entry.getValue();
            // One less first: a thing nothing of his stands in for costs one plan, not a search.
            for (int probe = high - 1; low < high; probe = (low + high) / 2) {
                entry.setValue(probe);
                List<ItemStack> with = new ArrayList<>(bag);
                spent.forEach((kind, amount) -> stacks(with, kind, amount));
                if (CompanionCrafting.plan(level, with, item, count, bench, cutter(c)).success()) high = probe;
                else low = probe + 1;
            }
            entry.setValue(high);
        }
        spent.values().removeIf(left -> left == 0);
    }

    private static void stacks(List<ItemStack> into, Item item, int amount) {
        int most = item.getDefaultMaxStackSize();
        for (int left = amount; left > 0; left -= most) into.add(new ItemStack(item, Math.min(left, most)));
    }

    /** The stacks of the chests a take order would open: round him, and of the home he knows. */
    private static List<ItemStack> stock(CompanionEntity c, ServerLevel level) {
        Set<BlockPos> chests = new LinkedHashSet<>(c.work.chests.blockEntitiesNear(level));
        var home = c.places.home();
        if (home != null) chests.addAll(c.work.chests.blockEntitiesNear(level, home.pos(), CompanionHomeTrip.HOME_RADIUS));
        // A double chest is seen from both its halves: each stack once.
        Set<ItemStack> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        List<ItemStack> stock = new ArrayList<>();
        for (BlockPos pos : chests) {
            if (c.ownPlacesOnly() && (!c.placedByMe(pos) || !c.leashAllows(pos))) continue;
            Container chest = CompanionContainers.chestAt(level, pos);
            if (chest == null) continue;
            for (int slot = 0; slot < chest.getContainerSize(); slot++) {
                ItemStack stack = chest.getItem(slot);
                if (!stack.isEmpty() && seen.add(stack)) stock.add(stack.copy());
            }
        }
        return stock;
    }
}
