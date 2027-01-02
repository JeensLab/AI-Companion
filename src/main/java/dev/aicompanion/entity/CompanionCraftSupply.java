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
import java.util.function.Supplier;

/**
 * What a craft the bag cannot make takes from the chests, and what is still short of it: the craft's own planner asked about
 * a bag with the chests' stacks in it (never a second planner). Asked once for an order, never a tick; and since a full store
 * room costs tens of milliseconds, the server thread only copies the bag and the chests, and the planning runs off it.
 */
public final class CompanionCraftSupply {
    private CompanionCraftSupply() { }

    /**
     * The take_items steps to run before the craft: only what the plan spends beyond the bag, from the chests round him and of
     * his home. None with the switch about the player's chests off; a deed of his own takes from his own chests only.
     */
    public static List<PlannedAction> takes(CompanionEntity c, String item, int count, boolean forPlayer) {
        return takesLater(c, item, count, forPlayer).get();
    }

    /** The same in two halves: the world is read here, on the server thread; the answer counts from the copies alone, on any thread. */
    public static Supplier<List<PlannedAction>> takesLater(CompanionEntity c, String item, int count, boolean forPlayer) {
        if (!(c.level() instanceof ServerLevel level) || !c.autonomy.storesInPlayersChests()) return List::of;
        // The order the craft would turn away takes nothing: the thing is made already.
        if (forPlayer && c.owed(item) >= count || !forPlayer && count == 1 && c.alreadyMade(item) != null) return List::of;
        List<ItemStack> bag = bag(c), stock = stock(c, level);
        boolean bench = bench(c), cutter = cutter(c);
        return () -> takes(level, bag, stock, item, count, bench, cutter);
    }

    private static List<PlannedAction> takes(ServerLevel level, List<ItemStack> bag, List<ItemStack> stock, String item, int count, boolean bench, boolean cutter) {
        if (stock.isEmpty() || CompanionCrafting.plan(level, bag, item, count, bench, cutter).success()) return List.of();
        Map<Item, Integer> stored = takable(stock);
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
        beyondBag(level, bag, stock, item, count, bench, cutter).forEach((needed, amount) ->
                take(takes, needed, Math.min(amount, stored.getOrDefault(needed, 0))));
        return takes;
    }

    /** What of the chests' stacks may be asked for, by item. */
    private static Map<Item, Integer> takable(List<ItemStack> stock) {
        Set<Item> kept = new LinkedHashSet<>();
        // A take goes by the id: of a thing with an enchanted or named one in a chest nothing is asked for.
        for (ItemStack stack : stock) if (stack.isEnchanted() || stack.has(net.minecraft.core.component.DataComponents.CUSTOM_NAME)) kept.add(stack.getItem());
        stock.removeIf(stack -> kept.contains(stack.getItem()));
        Map<Item, Integer> stored = new LinkedHashMap<>();
        for (ItemStack stack : stock) stored.merge(stack.getItem(), stack.getCount(), Integer::sum);
        return stored;
    }

    private static void take(List<PlannedAction> takes, Item item, int amount) {
        for (int left = amount; left > 0; left -= 64)
            takes.add(new PlannedAction("take_items", 0, Math.min(left, 64), BuiltInRegistries.ITEM.getKey(item).toString()));
    }

    /**
     * The take_items that bring from the same chests what a wood or stone step of a craft's own chain would go for (a pickaxe's
     * planks are not in the order's plan), no more than its count; for an ore step with no pickaxe in the bag, what its first one
     * is made of: the mining makes it from the bag and else looks for a tree. None for any other step, or with the switch off.
     */
    public static Supplier<List<PlannedAction>> instead(CompanionEntity c, PlannedAction gather) {
        boolean wood = "gather_wood".equals(gather.type()), ore = "mine_ore".equals(gather.type());
        if (!wood && !ore && !"gather_stone".equals(gather.type()) || !(c.level() instanceof ServerLevel level) || !c.autonomy.storesInPlayersChests()) return List::of;
        if (ore) {
            List<ItemStack> bag = bag(c);
            if (bag.stream().anyMatch(stack -> stack.is(ItemTags.PICKAXES))) return List::of;
            List<ItemStack> stock = stock(c, level);
            boolean bench = bench(c), cutter = cutter(c);
            return () -> takes(level, bag, stock, "minecraft:wooden_pickaxe", 1, bench, cutter);
        }
        List<PlannedAction> takes = new ArrayList<>();
        int left = gather.count();
        for (var entry : takable(stock(c, level)).entrySet()) {
            boolean serves = !wood ? entry.getKey() == Items.COBBLESTONE
                    : gather.item().isEmpty() ? new ItemStack(entry.getKey()).is(ItemTags.LOGS)
                    : gather.item().equals(BuiltInRegistries.ITEM.getKey(entry.getKey()).toString());
            int amount = serves ? Math.min(left, entry.getValue()) : 0;
            take(takes, entry.getKey(), amount);
            left -= amount;
        }
        return () -> takes;
    }

    /** «брёвна — 2», «Уголь — 16»: what the bag lacks for the order, through every craft on the way. Empty when the bag makes it. */
    public static Supplier<List<String>> lackingLater(CompanionEntity c, String item, int count) {
        if (!(c.level() instanceof ServerLevel level)) return List::of;
        List<ItemStack> bag = bag(c);
        boolean near = bench(c), cutter = cutter(c);
        return () -> lacking(level, bag, item, count, near, cutter);
    }

    private static List<String> lacking(ServerLevel level, List<ItemStack> bag, String item, int count, boolean near, boolean cutter) {
        List<String> parts = new ArrayList<>();
        // As CompanionCrafting.lack: with no bench by, an order short of its own material is judged as if one stood there.
        boolean bench = near || !CompanionCrafting.plan(level, bag, item, count, true, cutter).success();
        Map<Item, Integer> lacked = beyondBag(level, bag, List.of(), item, count, bench, cutter);
        lacked.forEach((needed, amount) -> {
            String name = "«" + new ItemStack(needed).getHoverName().getString() + "»";
            // Logs any wood serves are said as logs, not as the kind the planner happened to try.
            if (new ItemStack(needed).is(ItemTags.LOGS)) {
                List<ItemStack> swapped = new ArrayList<>(bag);
                lacked.forEach((other, more) -> swapped.add(new ItemStack(other != needed ? other : needed == Items.OAK_LOG ? Items.BIRCH_LOG : Items.OAK_LOG, more)));
                if (CompanionCrafting.plan(level, swapped, item, count, bench, cutter).success()) name = "брёвна";
            }
            parts.add(name + " — " + amount);
        });
        return parts;
    }

    /** Copies: the bag itself goes on changing while the answer is counted. */
    private static List<ItemStack> bag(CompanionEntity c) {
        List<ItemStack> bag = new ArrayList<>();
        for (ItemStack stack : new CompanionBag(c).carriedForPlan()) bag.add(stack.copy());
        return bag;
    }

    private static boolean bench(CompanionEntity c) {
        return c.hasCraftingTableNearby() || c.hasKnownCraftingTableWithin(16) || c.placement.seesCraftingTableWithin(16);
    }

    private static boolean cutter(CompanionEntity c) { return c.placement.inReach(Blocks.STONECUTTER) != null; }

    /**
     * What the order spends of each thing beyond what the bag holds, with the stock at hand: each thing still lacked is stood
     * in for by plenty of it until the plan goes through. Empty when the bag makes it, or for a failure that is no shortage.
     */
    private static Map<Item, Integer> beyondBag(ServerLevel level, List<ItemStack> bag, List<ItemStack> stock, String item, int count, boolean bench, boolean cutter) {
        List<ItemStack> all = new ArrayList<>(bag);
        all.addAll(stock);
        var plan = CompanionCrafting.plan(level, all, item, count, bench, cutter);
        Set<Item> stoodIn = new LinkedHashSet<>();
        while (!plan.success() && plan.shortage() && plan.missingItem() != null && stoodIn.size() < 8 && stoodIn.add(plan.missingItem())) {
            for (int stack = 0; stack < 12; stack++) all.add(new ItemStack(plan.missingItem(), plan.missingItem().getDefaultMaxStackSize()));
            plan = CompanionCrafting.plan(level, all, item, count, bench, cutter);
        }
        if (!plan.success()) return Map.of();
        Map<Item, Integer> spent = new LinkedHashMap<>();
        for (ItemStack stack : all) if (!stack.isEmpty()) spent.merge(stack.getItem(), stack.getCount(), Integer::sum);
        for (ItemStack stack : plan.inventory()) if (!stack.isEmpty()) spent.merge(stack.getItem(), -stack.getCount(), Integer::sum);
        for (ItemStack stack : bag) if (!stack.isEmpty()) spent.computeIfPresent(stack.getItem(), (key, left) -> left - stack.getCount());
        spent.values().removeIf(left -> left <= 0);
        if (!stock.isEmpty()) trim(level, bag, spent, item, count, bench, cutter);
        return spent;
    }

    /**
     * The planner takes a ready thing from the bag it is given before it saws its own log, and cannot tell the chest's from his:
     * each thing is cut down to the least the order still goes through with.
     */
    private static void trim(ServerLevel level, List<ItemStack> bag, Map<Item, Integer> spent, String item, int count, boolean bench, boolean cutter) {
        for (var entry : spent.entrySet()) {
            int low = 0, high = entry.getValue();
            // One less first: a thing nothing of his stands in for costs one plan, not a search.
            for (int probe = high - 1; low < high; probe = (low + high) / 2) {
                entry.setValue(probe);
                List<ItemStack> with = new ArrayList<>(bag);
                spent.forEach((kind, amount) -> stacks(with, kind, amount));
                if (CompanionCrafting.plan(level, with, item, count, bench, cutter).success()) high = probe;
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
