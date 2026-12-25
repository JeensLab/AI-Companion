package dev.aicompanion.entity;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.Blocks;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * «Всё» of one named thing (issue 52). A craft of it uses the bag only and never goes to gather: a stack at a time, a few
 * ticks apart, a smaller one where a stack is not made, ten stacks at most.
 */
final class CompanionWholeStock {
    /** A take's or a hand-over's requestedCount for «всё»: whatever there is of the thing. */
    static final int EVERY = Integer.MAX_VALUE;
    private static final int MOST = dev.aicompanion.client.CompanionPlanCodec.MAX_CRAFT;
    /** Ticks between two stacks: each is planned in a tick of its own. */
    private static final int PACE = 4;

    final CompanionWork w;
    /** The order the two numbers below belong to. */
    private long task = -1;
    private int made, stack;
    /** The planks carried make sticks and the like: when they run out, nothing else is turned into them (logs stay logs). */
    private boolean carriedOnly;

    CompanionWholeStock(CompanionWork w) { this.w = w; }

    /** The actions for which count 0 on the server means «всё» of the item. */
    static boolean takesAction(String action) {
        return "bench_craft".equals(action) || "cutter_craft".equals(action) || "give_items".equals(action) || "take_items".equals(action);
    }

    /** A craft of «всё» is under way: its stacks are one deed, told when it ends. */
    boolean running() {
        return w.job == CompanionWork.Job.CRAFT && w.phase == CompanionWork.Phase.CRAFT && w.requestedCount == CompanionWork.ALL_CARRIED;
    }

    void craft() {
        if (!(w.owner.level() instanceof ServerLevel level)) return;
        boolean fresh = task != w.taskId;
        if (fresh) {
            task = w.taskId; made = 0; stack = 64;
            Set<Item> direct = onlyMaterial(level);
            CompanionCrafting.Plan one = plan(level, 1);
            carriedOnly = direct != null && one.success() && !spends(one, direct);
        }
        int size = Math.min(stack, MOST - made);
        CompanionCrafting.Plan plan = plan(level, size);
        boolean others = carriedOnly && plan.success() && spends(plan, onlyMaterial(level));
        if (!plan.success() || others) {
            if (size > 1) { stack = size / 2; w.cooldown = PACE; }
            else if (made == 0) w.finish(false, plan.message());
            else end(others ? " — остальное в сумке не трогал." : plan.shortage() ? ranOut() : ". " + plan.message());
            return;
        }
        Item item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(w.requestedItem));
        int before = w.items.countCarried(item);
        CompanionActionResult result = w.owner.forPlayer.making(() -> w.owner.placement.craftFromBag(w.requestedItem, size, false, plan));
        if (!result.success()) {
            if (made == 0) w.finish(false, result.message());
            else end(". " + result.message());
            return;
        }
        made += w.items.countCarried(item) - before;
        if (made >= MOST) end(". За раз больше " + MOST + " не делаю.");
        else w.cooldown = PACE;
    }

    private CompanionCrafting.Plan plan(ServerLevel level, int size) {
        return CompanionCrafting.plan(level, w.owner.companionInventory, w.requestedItem, size,
                w.owner.hasCraftingTableNearby(), w.owner.placement.inReach(Blocks.STONECUTTER) != null);
    }

    /**
     * What the item is made of, when every recipe at the grid fills it with one material (planks, sticks, chests); null for a
     * thing of several (a sword), whose second material is made as it runs out.
     */
    private Set<Item> onlyMaterial(ServerLevel level) {
        Item target = BuiltInRegistries.ITEM.get(ResourceLocation.parse(w.requestedItem));
        Set<Item> direct = new HashSet<>();
        for (var holder : level.getRecipeManager().getAllRecipesFor(RecipeType.CRAFTING)) {
            if (!holder.value().getResultItem(level.registryAccess()).is(target)) continue;
            Set<Item> first = null;
            for (Ingredient ingredient : holder.value().getIngredients()) {
                if (ingredient.isEmpty()) continue;
                Set<Item> options = new HashSet<>();
                for (ItemStack option : ingredient.getItems()) options.add(option.getItem());
                if (first != null && !first.equals(options)) return null;
                first = options;
                direct.addAll(options);
            }
        }
        for (var holder : level.getRecipeManager().getAllRecipesFor(RecipeType.STONECUTTING))
            if (holder.value().getResultItem(level.registryAccess()).is(target))
                for (ItemStack option : holder.value().getIngredients().getFirst().getItems()) direct.add(option.getItem());
        return direct;
    }

    /** Whether the plan takes from the bag anything but {@code direct}. */
    private boolean spends(CompanionCrafting.Plan plan, Set<Item> direct) {
        return w.owner.companionInventory.stream().filter(stack -> !stack.isEmpty() && !direct.contains(stack.getItem()))
                .anyMatch(stack -> count(plan.inventory(), stack.getItem()) < count(w.owner.companionInventory, stack.getItem()));
    }

    private static int count(List<ItemStack> bag, Item item) {
        return bag.stream().filter(stack -> stack.is(item)).mapToInt(ItemStack::getCount).sum();
    }

    /** What a craft that ran out says: planks of one step are of one wood, so the logs still carried are of others. */
    private String ranOut() {
        int logs = BuiltInRegistries.ITEM.get(ResourceLocation.parse(w.requestedItem)).getDefaultInstance().is(ItemTags.PLANKS)
                ? w.owner.companionInventory.stream().filter(stack -> stack.is(ItemTags.LOGS)).mapToInt(ItemStack::getCount).sum() : 0;
        return logs > 0 ? " — брёвна других пород не трогал: " + logs + "." : " — из сумки больше не выходит.";
    }

    private void end(String tail) {
        String report = "Скрафтил всего " + made + " «" + CompanionWork.itemName(w.requestedItem) + "»" + tail;
        w.finish(CompanionActionResult.ok(report + " В сумке: " + w.owner.getStoredItemsSummary() + ".")
                .withEvidence(new CompanionActionResult.Evidence(w.taskId, "craft_item", w.requestedItem, made, w.owner.getUUID(), null, null)));
    }
}
