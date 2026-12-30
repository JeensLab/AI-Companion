package dev.aicompanion.entity;

import net.minecraft.core.NonNullList;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.ShapedRecipe;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Plans against a detached bag. No ingredients or world blocks change until the entire craft is possible. The bag may
 * carry one more cell than the inventory has (the 3×3 grid): a chain's planks sit there, and what is left in it is the
 * caller's to place or store.
 */
public final class CompanionCrafting {
    private static final int MAX_SEARCH = 8000;
    private final ServerLevel level;
    /** The items being made, outermost first: a chain that comes back to one of them knows which one it came back to. */
    private final java.util.LinkedHashSet<Item> active = new java.util.LinkedHashSet<>();
    private final List<String> steps = new ArrayList<>();
    private int searches;
    private boolean needsTable;
    private boolean inventoryFull;
    /** The stack the bag had no cell for: what the player has to make room for. */
    private Item blockedItem;
    /** The thing the chain ran out of at its deepest step: what the player has to bring. */
    private Item missingItem;
    /** He stands at a stonecutter: its recipes are tried first (stairs one for one, not six for four). */
    private final boolean cutterNearby;
    private boolean usedCutter;
    /** Planks the order's chain asks for by name (an oak fence, the boat of a chest boat): «any planks» take any other wood first. */
    private final Set<Item> named = new HashSet<>();
    /** The one ingredient allowed, when the caller has chosen it; null for any. */
    private Item only;

    CompanionCrafting(ServerLevel level, boolean cutterNearby) { this.level = level; this.cutterNearby = cutterNearby; }

    /**
     * The recipes by what they make, in the game's order. Read once for the recipes as they are loaded, not once a plan (#149): the board of one chalet
     * takes some sixty plans. {@code of} is those very recipes: a datapack reload, or a mod that swaps them, brings another collection.
     */
    private record Recipes(java.util.Collection<?> of, java.util.Map<Item, List<net.minecraft.world.item.crafting.RecipeHolder<CraftingRecipe>>> crafting,
                           java.util.Map<Item, List<net.minecraft.world.item.crafting.RecipeHolder<net.minecraft.world.item.crafting.StonecutterRecipe>>> cutting) { }
    private static volatile Recipes loaded;

    private static Recipes recipes(ServerLevel level) {
        var now = level.getRecipeManager().getOrderedRecipes();
        Recipes known = loaded;
        if (known == null || known.of != now) loaded = known = new Recipes(now, byResult(level, RecipeType.CRAFTING), byResult(level, RecipeType.STONECUTTING));
        return known;
    }

    private static <I extends net.minecraft.world.item.crafting.RecipeInput, T extends net.minecraft.world.item.crafting.Recipe<I>> java.util.Map<Item, List<net.minecraft.world.item.crafting.RecipeHolder<T>>> byResult(ServerLevel level, RecipeType<T> type) {
        var index = new java.util.HashMap<Item, List<net.minecraft.world.item.crafting.RecipeHolder<T>>>();
        for (var holder : level.getRecipeManager().getAllRecipesFor(type))
            index.computeIfAbsent(holder.value().getResultItem(level.registryAccess()).getItem(), made -> new ArrayList<>()).add(holder);
        return index;
    }

    /** The crafting recipes that make the item. */
    static List<net.minecraft.world.item.crafting.RecipeHolder<CraftingRecipe>> craftingFor(ServerLevel level, Item item) {
        return recipes(level).crafting.getOrDefault(item, List.of());
    }

    /** cutter: some step was cut at the stonecutter, so the gesture and the sound are made there. needsBench: the chain makes something at the 3×3 grid, a bench set down or one at hand. */
    public record Plan(boolean success, String message, NonNullList<ItemStack> inventory, boolean placeTable,
                       boolean shortage, boolean cutter, Item missingItem, boolean needsBench) {
        /** The short forms are for a plan that failed: a successful one states needsBench itself, so a forgotten value cannot pass as "no bench". */
        public Plan(boolean success, String message, NonNullList<ItemStack> inventory, boolean placeTable,
                    boolean shortage, boolean cutter, Item missingItem) {
            this(success, message, inventory, placeTable, shortage, cutter, missingItem, failed(success));
        }

        private static boolean failed(boolean success) {
            if (success) throw new IllegalArgumentException("A successful plan has to say whether it needs a bench");
            return false;
        }

        public Plan(boolean success, String message, NonNullList<ItemStack> inventory, boolean placeTable) {
            this(success, message, inventory, placeTable, false, false, null);
        }

        public Plan(boolean success, String message, NonNullList<ItemStack> inventory, boolean placeTable, boolean shortage) {
            this(success, message, inventory, placeTable, shortage, false, null);
        }

        public Plan(boolean success, String message, NonNullList<ItemStack> inventory, boolean placeTable, boolean shortage, boolean cutter) {
            this(success, message, inventory, placeTable, shortage, cutter, null);
        }
    }

    public static Plan plan(ServerLevel level, List<ItemStack> inventory, String requestedId, int count, boolean tableNearby) {
        return plan(level, inventory, requestedId, count, tableNearby, false);
    }

    public static Plan plan(ServerLevel level, List<ItemStack> inventory, String requestedId, int count, boolean tableNearby, boolean cutterNearby) {
        ResourceLocation id = ResourceLocation.tryParse(requestedId);
        Item target = id == null ? null : BuiltInRegistries.ITEM.getOptional(id).orElse(null);
        NonNullList<ItemStack> bag = copy(inventory);
        if (target == null || target == Items.AIR) return new Plan(false, "Неизвестный предмет: " + requestedId + ".", bag, false);
        if (count < 1 || count > 64) return new Plan(false, "За раз можно сделать от 1 до 64 предметов.", bag, false);
        // A bench made and set down before the chain: its cell is free again for the planks and the product, while a full bag
        // has no second cell to spare for a bench made after them.
        boolean benchFirst = !tableNearby && needsBench(level, target) && !(cutterNearby && cuttable(level, target));
        Plan plan = plan(level, inventory, target, count, tableNearby, cutterNearby, benchFirst, null);
        if (!benchFirst || !plan.shortage()) return plan;
        // Short with the bench first: it may have eaten planks of the one wood the chain saws of (slabs), so once more with it last.
        Plan benchLast = plan(level, inventory, target, count, tableNearby, cutterNearby, false, null);
        return benchLast.success() ? benchLast : plan;
    }

    /**
     * Planks out of this very log. The recipe takes any log of its wood, the first in the bag first, and that one may be set aside
     * as the raw material of a smelt (#675: the raw oak log was sawn in place of the spare stripped one).
     */
    static Plan saw(ServerLevel level, List<ItemStack> inventory, Item log, Item planks, int count) {
        return plan(level, inventory, planks, count, true, false, false, log);
    }

    private static Plan plan(ServerLevel level, List<ItemStack> inventory, Item target, int count, boolean tableNearby,
                             boolean cutterNearby, boolean benchFirst, Item only) {
        NonNullList<ItemStack> bag = copy(inventory);
        CompanionCrafting planner = new CompanionCrafting(level, cutterNearby);
        int before = count(bag, target);
        planner.named.addAll(planner.namedPlanks(target));
        planner.only = only;
        // Two half stacks of one thing take two cells: merging them is what a player does before crafting, and it gives the
        // chain the one cell it needs when the bag is otherwise full (the owner's five-step plan, 163 things carried).
        CompanionBag.mergePartialStacks(bag);
        if (benchFirst && !planner.craftBench(bag))
            return new Plan(false, planner.failureMessage(target, true), copy(inventory), false, planner.shortage(), false, planner.missingItem);
        if (!planner.ensure(bag, target, before + count))
            return new Plan(false, planner.failureMessage(target, false), copy(inventory), false, planner.shortage(), false, planner.missingItem);
        int made = count(bag, target) - before;
        boolean placeTable = benchFirst || !tableNearby && planner.needsTable;
        if (!benchFirst && placeTable && (!planner.ensure(bag, Items.CRAFTING_TABLE, 1) || !take(bag, Items.CRAFTING_TABLE)))
            return new Plan(false, planner.failureMessage(target, true), copy(inventory), false, planner.shortage(), false, planner.missingItem);
        // The same step in a row (four stairs cut one by one) is said once with the counts added; a cut step says where it was cut.
        String chain = String.join("; ", merged(planner.steps));
        return new Plan(true, (planner.usedCutter ? "Нарезал на камнерезе " : "Скрафтил ") + made + " «" + target.getDescription().getString() + "»."
                + (chain.isEmpty() ? "" : " Цепочка: " + chain + "."), bag, placeTable, false, planner.usedCutter, null, benchFirst || planner.needsTable);
    }

    /** The planks the item's chain names, however deep: every ingredient that takes one item only is followed. */
    Set<Item> namedPlanks(Item target) {
        Set<Item> planks = new HashSet<>(), seen = new HashSet<>();
        java.util.Deque<Item> queue = new java.util.ArrayDeque<>(List.of(target));
        while (!queue.isEmpty())
            for (var holder : craftingFor(level, queue.poll()))
                for (Ingredient ingredient : holder.value().getIngredients()) {
                    if (ingredient.getItems().length != 1) continue;
                    Item only = ingredient.getItems()[0].getItem();
                    if (ingredient.getItems()[0].is(ItemTags.PLANKS)) planks.add(only);
                    else if (seen.add(only)) queue.add(only);
                }
        return planks;
    }

    /** A bench made and taken out of the bag before the chain: the cell it was made in is free again for what follows. */
    private boolean craftBench(NonNullList<ItemStack> bag) {
        return ensure(bag, Items.CRAFTING_TABLE, 1) && take(bag, Items.CRAFTING_TABLE);
    }

    static boolean hasRecipe(ServerLevel level, Item item) {
        return !craftingFor(level, item).isEmpty();
    }

    /** The requested item's own recipes all need the 3×3 grid, so a bench has to be made before its chain, not after it. */
    public static boolean needsBench(ServerLevel level, Item target) {
        var made = craftingFor(level, target);
        return !made.isEmpty() && made.stream().noneMatch(holder -> holder.value().canCraftInDimensions(2, 2));
    }

    /** Whether the stonecutter has a recipe for the item: it is cut, not crafted, so no bench is made before its chain. */
    private static boolean cuttable(ServerLevel level, Item target) {
        return recipes(level).cutting.containsKey(target);
    }

    /**
     * Everything the chain for an item is made of, the item itself too — what a hand must not take out of the bag while
     * the plan reads the bag (the torch chain's coal, the chest chain's logs and planks). The scan is bounded: a chain
     * that loops over more than a bagful of kinds has no single stack to spare anyway.
     */
    public static Set<Item> chainMaterials(ServerLevel level, Item target) { return chainMaterials(level, target, 64); }

    static Set<Item> chainMaterials(ServerLevel level, Item target, int most) {
        Set<Item> materials = new HashSet<>();
        java.util.Deque<Item> queue = new java.util.ArrayDeque<>();
        materials.add(target); queue.add(target);
        while (!queue.isEmpty() && materials.size() < most) {
            Item item = queue.poll();
            for (var holder : craftingFor(level, item))
                for (Ingredient ingredient : holder.value().getIngredients())
                    for (ItemStack option : ingredient.getItems())
                        if (materials.add(option.getItem())) queue.add(option.getItem());
        }
        return materials;
    }

    /**
     * What an order refused for want of material lacks, and whether the bag with what its chain would bring makes it. AnyKind: for a log, whether
     * a log of another kind brought in its place makes it too (a ladder; not an oak door or a crimson one), so that «брёвен» is honest.
     */
    public record Lack(Item item, boolean made, boolean anyKind) { }

    /**
     * What the order lacks with the bag as it is now, asked of the planner itself: with no bench by, planned with one first, so the bench it would
     * make does not stand for the order's own material; an order that lacks only the bench lacks what the bench is made of. Made: the order plans
     * on the bag with the haul its chain says it brings for that lack (a log of another kind or a stone the order does not take leaves it short).
     * Null when nothing is lacked (with a bench by, an order that plans is not short of material: it was given up for another reason) or the
     * bag's room, not a material, is in the way. Four plans at most, once for an order given up, never a tick.
     */
    public static Lack lack(CompanionEntity c, String requestedId, int count, java.util.function.Function<Item, List<ItemStack>> haul) {
        if (!(c.level() instanceof ServerLevel level)) return null;
        List<ItemStack> bag = new CompanionBag(c).carriedForPlan();
        boolean table = true;
        Plan own = plan(level, bag, requestedId, count, table);
        if (own.success()) {
            if (c.hasCraftingTableNearby() || c.hasKnownCraftingTableWithin(16) || c.placement.seesCraftingTableWithin(16)) return null;
            // No bench by: the order is judged as it would really be made, the bench first, in every plan below.
            table = false;
            own = plan(level, bag, requestedId, count, table);
        }
        if (own.success() || !own.shortage() || own.missingItem() == null) return null;
        Item missing = own.missingItem();
        List<ItemStack> extra = haul.apply(missing);
        // A chain that brings none of it has no count to say: the other plans are spared.
        if (extra.stream().noneMatch(stack -> stack.is(missing))) return new Lack(missing, false, false);
        List<ItemStack> brought = new ArrayList<>(bag);
        brought.addAll(extra);
        if (!plan(level, brought, requestedId, count, table).success()) return new Lack(missing, false, false);
        if (!missing.builtInRegistryHolder().is(ItemTags.LOGS)) return new Lack(missing, true, false);
        Item other = missing == Items.OAK_LOG ? Items.BIRCH_LOG : Items.OAK_LOG;
        List<ItemStack> swapped = new ArrayList<>(bag);
        for (ItemStack stack : extra) swapped.add(stack.is(missing) ? new ItemStack(other, stack.getCount()) : stack);
        return new Lack(missing, true, plan(level, swapped, requestedId, count, table).success());
    }

    /**
     * What the player hears when the craft did not happen: the thing that was in the way, in plain words — the cell the bag
     * had none of, or the material the chain ran out of — never a «chain» that says nothing about what to bring or free.
     */
    private String failureMessage(Item target, boolean bench) {
        String name = "«" + target.getDescription().getString() + "»";
        String need = bench ? ": для него нужен верстак, а " : ": ";
        if (searches > MAX_SEARCH)
            return "Не могу сделать " + name + ": цепочка рецептов слишком сложная. Попроси сначала сделать промежуточные материалы; сумка не изменена.";
        if (inventoryFull && blockedItem != null)
            return "Не могу сделать " + name + need + "в сумке нет места, чтобы положить «" + blockedItem.getDescription().getString()
                    + "» — нужна одна свободная ячейка. Освободи ячейку или сложи вещи в сундук; материалы сохранены.";
        if (missingItem != null)
            return "Не могу сделать " + name + need + "не хватает «" + missingItem.getDescription().getString() + "». Материалы сохранены.";
        return "Не могу сделать " + name + need + "в сумке не хватает подходящих материалов. Материалы сохранены.";
    }

    /** False when the bag itself was too full; true when materials (or a chain too long) were missing. */
    private boolean shortage() { return !inventoryFull && searches <= MAX_SEARCH; }

    private boolean ensure(NonNullList<ItemStack> bag, Item target, int wanted) {
        if (count(bag, target) >= wanted) return true;
        if (++searches > MAX_SEARCH || active.size() >= 12) return false;
        // A chain that comes back to an item on its way lacks that item (a torch: the coal, not the coal block it would come
        // from); one that comes back to the item asked for lacks what it went through (a coal block: the coal).
        if (!active.add(target)) {
            if (missingItem == null) missingItem = target == active.getFirst() ? active.getLast() : target;
            return false;
        }
        // This search keeps its own lack apart from what the chain lacked before it: a way that failed is no answer once
        // another way got the item (sticks from bamboo after the planks fell short).
        Item lackBefore = missingItem, mainLack = null;
        missingItem = null;
        ResourceLocation name = BuiltInRegistries.ITEM.getKey(target);
        try {
            while (count(bag, target) < wanted) {
                int before = count(bag, target);
                boolean crafted = cutterNearby && cut(bag, target);
                if (!crafted) for (var holder : craftingFor(level, target)) {
                    CraftingRecipe recipe = holder.value();
                    NonNullList<ItemStack> trial = copy(bag);
                    int checkpoint = steps.size();
                    boolean previousTable = needsTable, previousCutter = usedCutter;
                    List<Ingredient> ingredients = recipe.getIngredients();
                    if (ingredients.isEmpty() || ingredients.size() > 9) continue;
                    ItemStack[] grid = new ItemStack[ingredients.size()];
                    java.util.Arrays.fill(grid, ItemStack.EMPTY);
                    Item lackSoFar = missingItem;
                    missingItem = null;
                    if (allocate(recipe, ingredients, 0, grid, trial) && count(trial, target) > before) {
                        replace(bag, trial);
                        needsTable |= !recipe.canCraftInDimensions(2, 2);
                        missingItem = lackSoFar;
                        crafted = true;
                        break;
                    }
                    // The recipe named after the item (sticks from planks, not from bamboo) is the one a player goes by: what
                    // it lacked is the answer, whichever recipe the search happened to try first.
                    if (mainLack == null && holder.id().equals(name)) mainLack = missingItem;
                    if (lackSoFar != null) missingItem = lackSoFar;
                    rollback(checkpoint, previousTable, previousCutter);
                    if (searches > MAX_SEARCH) break;
                }
                if (!crafted) {
                    // The deepest thing the chain could not get: what the player has to bring.
                    Item lack = mainLack != null ? mainLack : missingItem != null ? missingItem : target;
                    missingItem = lackBefore != null ? lackBefore : lack;
                    return false;
                }
            }
            missingItem = lackBefore;
            return true;
        } finally {
            active.remove(target);
        }
    }

    private boolean allocate(CraftingRecipe recipe, List<Ingredient> ingredients, int index,
                             ItemStack[] grid, NonNullList<ItemStack> bag) {
        if (++searches > MAX_SEARCH) return false;
        if (index == ingredients.size()) {
            int width = recipe instanceof ShapedRecipe shaped ? shaped.getWidth() : ingredients.size();
            int height = recipe instanceof ShapedRecipe shaped ? shaped.getHeight() : 1;
            if (width > 3 && !(recipe instanceof ShapedRecipe)) { width = 3; height = (ingredients.size() + 2) / 3; }
            List<ItemStack> items = new ArrayList<>(List.of(grid));
            while (items.size() < width * height) items.add(ItemStack.EMPTY);
            CraftingInput input = CraftingInput.of(width, height, items);
            if (!recipe.matches(input, level)) return false;
            ItemStack output = recipe.assemble(input, level.registryAccess());
            if (output.isEmpty()) return false;
            if (!store(bag, output.copy())) { inventoryFull = true; if (blockedItem == null) blockedItem = output.getItem(); return false; }
            for (ItemStack remainder : recipe.getRemainingItems(input)) {
                if (!remainder.isEmpty() && !store(bag, remainder.copy())) { inventoryFull = true; if (blockedItem == null) blockedItem = remainder.getItem(); return false; }
            }
            steps.add(output.getCount() + " " + output.getHoverName().getString());
            return true;
        }
        Ingredient ingredient = ingredients.get(index);
        if (ingredient.isEmpty()) return allocate(recipe, ingredients, index + 1, grid, bag);

        // Preserve components of actual inventory stacks; prefer existing materials over crafting replacements.
        List<ItemStack> choices = new ArrayList<>();
        for (ItemStack stack : bag) if (!stack.isEmpty() && ingredient.test(stack)
                && choices.stream().noneMatch(choice -> ItemStack.isSameItemSameComponents(choice, stack))) {
            choices.add(stack.copyWithCount(1));
        }
        for (ItemStack option : ingredient.getItems()) if (choices.stream().noneMatch(choice -> choice.is(option.getItem()))) {
            choices.add(option.copyWithCount(1));
        }
        // Carried first; where the order names a wood: other wood carried, then other planks sawn of a carried log, then the named ones.
        java.util.Map<Item, Integer> order = new java.util.HashMap<>();
        for (ItemStack choice : choices) order.computeIfAbsent(choice.getItem(), item -> count(bag, item) > 0 ? named.contains(item) ? 2 : 0
                : !named.isEmpty() && choice.is(ItemTags.PLANKS) && !named.contains(item) && sawable(bag, item) ? 1 : 3);
        choices.sort(Comparator.comparingInt(choice -> order.get(choice.getItem())));
        if (only != null) choices.removeIf(choice -> !choice.is(only));
        Item lackBefore = missingItem;
        for (ItemStack choice : choices) {
            NonNullList<ItemStack> trial = copy(bag);
            int checkpoint = steps.size();
            boolean previousTable = needsTable, previousCutter = usedCutter;
            if (ensure(trial, choice.getItem(), 1)) {
                // A kind that fell short is no answer once another kind was got (oak planks lacking, spruce ones made).
                missingItem = lackBefore;
                ItemStack actual = takeMatching(trial, ingredient, choice.getItem());
                if (!actual.isEmpty()) {
                    grid[index] = actual;
                    if (allocate(recipe, ingredients, index + 1, grid, trial)) {
                        replace(bag, trial);
                        return true;
                    }
                }
            }
            grid[index] = ItemStack.EMPTY;
            rollback(checkpoint, previousTable, previousCutter);
            if (searches > MAX_SEARCH) break;
        }
        return false;
    }

    /** Whether the bag holds what one of the item's recipes starts from (a log, for planks). */
    private boolean sawable(List<ItemStack> bag, Item item) {
        return craftingFor(level, item).stream().anyMatch(holder -> holder.value().getIngredients().stream()
                .anyMatch(ingredient -> bag.stream().anyMatch(stack -> !stack.isEmpty() && ingredient.test(stack))));
    }

    /** «1 X на камнерезе» four times over reads as «4 X на камнерезе»: the same step in a row is said once with the counts added. */
    private static List<String> merged(List<String> steps) {
        List<String> result = new ArrayList<>();
        for (String step : steps) {
            int last = result.size() - 1, space = step.indexOf(' ');
            String what = step.substring(space + 1);
            if (last >= 0 && result.get(last).substring(result.get(last).indexOf(' ') + 1).equals(what) && space > 0) {
                String previous = result.get(last);
                result.set(last, (Integer.parseInt(previous.substring(0, previous.indexOf(' '))) + Integer.parseInt(step.substring(0, space))) + " " + what);
            } else result.add(step);
        }
        return result;
    }

    /** At the stonecutter: one block in, the recipe's count out. Never costs more than the bench, often less (stairs). */
    private boolean cut(NonNullList<ItemStack> bag, Item target) {
        for (var holder : recipes(level).cutting.getOrDefault(target, List.of())) {
            ItemStack output = holder.value().getResultItem(level.registryAccess());
            Ingredient ingredient = holder.value().getIngredients().getFirst();
            for (ItemStack option : ingredient.getItems()) {
                NonNullList<ItemStack> trial = copy(bag);
                int checkpoint = steps.size();
                boolean previousTable = needsTable, previousCutter = usedCutter;
                if (ensure(trial, option.getItem(), 1) && !takeMatching(trial, ingredient, option.getItem()).isEmpty()) {
                    if (store(trial, output.copy())) {
                        replace(bag, trial);
                        usedCutter = true;
                        steps.add(output.getCount() + " " + output.getHoverName().getString() + " на камнерезе");
                        return true;
                    }
                    inventoryFull = true; if (blockedItem == null) blockedItem = output.getItem();
                }
                rollback(checkpoint, previousTable, previousCutter);
                if (searches > MAX_SEARCH) return false;
            }
        }
        return false;
    }

    private void rollback(int checkpoint, boolean previousTable, boolean previousCutter) {
        while (steps.size() > checkpoint) steps.removeLast();
        needsTable = previousTable; usedCutter = previousCutter;
    }

    private static ItemStack takeMatching(List<ItemStack> bag, Ingredient ingredient, Item item) {
        for (ItemStack stack : bag) if (plain(stack, item) && ingredient.test(stack)) return stack.split(1);
        return ItemStack.EMPTY;
    }

    private static boolean take(List<ItemStack> bag, Item item) {
        for (ItemStack stack : bag) if (plain(stack, item)) { stack.shrink(1); return true; }
        return false;
    }

    private static int count(List<ItemStack> bag, Item item) {
        return bag.stream().filter(stack -> plain(stack, item)).mapToInt(ItemStack::getCount).sum();
    }

    /**
     * One of the item the craft may spend: an enchanted or named bow is not made into a dispenser, as the game's recipe book does not take it.
     * A worn one is: that is what players put into dispensers.
     */
    private static boolean plain(ItemStack stack, Item item) {
        return !stack.isEmpty() && stack.is(item) && !stack.isEnchanted() && !stack.has(net.minecraft.core.component.DataComponents.CUSTOM_NAME);
    }

    private static boolean store(List<ItemStack> bag, ItemStack offered) {
        for (ItemStack stack : bag) if (!stack.isEmpty() && ItemStack.isSameItemSameComponents(stack, offered)) {
            int moved = Math.min(offered.getCount(), stack.getMaxStackSize() - stack.getCount());
            if (moved > 0) { stack.grow(moved); offered.shrink(moved); }
            if (offered.isEmpty()) return true;
        }
        for (int slot = 0; slot < bag.size(); slot++) if (bag.get(slot).isEmpty()) {
            int moved = Math.min(offered.getCount(), offered.getMaxStackSize());
            bag.set(slot, offered.copyWithCount(moved));
            offered.shrink(moved);
            if (offered.isEmpty()) return true;
        }
        return offered.isEmpty();
    }

    private static NonNullList<ItemStack> copy(List<ItemStack> inventory) {
        NonNullList<ItemStack> result = NonNullList.withSize(inventory.size(), ItemStack.EMPTY);
        replace(result, inventory);
        return result;
    }

    private static void replace(List<ItemStack> destination, List<ItemStack> source) {
        for (int slot = 0; slot < source.size(); slot++) destination.set(slot, source.get(slot).copy());
    }
}
