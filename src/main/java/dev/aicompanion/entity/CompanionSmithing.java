package dev.aicompanion.entity;

import dev.aicompanion.CompanionFailures;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SmithingRecipeInput;
import net.minecraft.world.item.crafting.SmithingTransformRecipe;
import net.minecraft.world.level.block.Blocks;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * Gear made better at a smithing table, as a player does it and only on an order: «улучши броню до незерита», «сделай незеритовый
 * нагрудник». The game's own recipe makes the thing, so the enchantments, the name, the trim and the wear stay; an ingot and a
 * template are spent on each. The table is one a few steps away, or his own made from his bag. What is made better stays where it
 * was worn or held; a piece out of the bag is put on when it is better than what he wears.
 */
public final class CompanionSmithing {
    /** The order; and the same work for a craft_item whose only recipe is the smithing table's. */
    public static final String ACTION = "upgrade_gear", CRAFT = "smith_craft";
    /** What an order may name besides a kind (CompanionGrinding.KINDS) and an item's ID. */
    public static final String ARMOR = "armor", ALL = "all";
    private static final String TEMPLATE = "шаблон улучшения до незерита";
    private static final String OFF = "Улучшение на кузнечном столе у меня выключено в настройках.";
    static final String NO_TABLE = "Рядом нет кузнечного стола, а сделать его не из чего: нужны два железных слитка и четыре доски.";

    private final CompanionWork w;
    private String kind = "", action = ACTION;
    private int count;
    /** For the player: only a thing out of the bag, never what he has on. */
    private boolean forPlayer;
    private BlockPos table;
    private boolean ownTried;
    /** The player's switch, sent by the client (CompanionPreferences). */
    private boolean on = true;

    /** Made with the work, before its owner is set: the owner is read when used. */
    CompanionSmithing(CompanionWork w) { this.w = w; }

    /** A thing of his and the recipe that makes it better. */
    private record Upgrade(CompanionGrinding.Held held, SmithingTransformRecipe recipe) { }

    /** The things to make better now, and what the rest of them lacks: the material and how many. */
    private record Plan(List<Upgrade> now, List<Upgrade> rest, Map<String, Integer> lacking) { }

    public static boolean accepts(String item) {
        return ARMOR.equals(item) || ALL.equals(item) || CompanionGrinding.KINDS.contains(item) || item.matches("[a-z0-9_.-]+:[a-z0-9/._-]+");
    }

    private static List<SmithingTransformRecipe> recipes(ServerLevel level) {
        return level.getRecipeManager().getAllRecipesFor(RecipeType.SMITHING).stream().map(RecipeHolder::value)
                .filter(SmithingTransformRecipe.class::isInstance).map(SmithingTransformRecipe.class::cast).toList();
    }

    private static Item made(ServerLevel level, SmithingTransformRecipe recipe) { return recipe.getResultItem(level.registryAccess()).getItem(); }

    private static String id(Item item) { return BuiltInRegistries.ITEM.getKey(item).toString(); }

    /** A smithing table makes this item, and no bench does. */
    static boolean makes(CompanionEntity c, String item) {
        return c.level() instanceof ServerLevel level && recipes(level).stream().anyMatch(recipe -> id(made(level, recipe)).equals(item))
                && level.getRecipeManager().getAllRecipesFor(RecipeType.CRAFTING).stream()
                .noneMatch(recipe -> id(recipe.value().getResultItem(level.registryAccess()).getItem()).equals(item));
    }

    /** The order names this thing: by its kind, by itself, or by what it becomes. */
    private boolean named(ServerLevel level, ItemStack stack, SmithingTransformRecipe recipe) {
        return switch (kind) {
            case ALL -> true;
            case ARMOR -> stack.getItem() instanceof ArmorItem;
            default -> CompanionGrinding.matches(w.owner, stack, kind) || id(made(level, recipe)).equals(kind);
        };
    }

    public static void setOn(CompanionEntity companion, boolean on) { companion.work.smithing.on = on; }

    private Plan plan(ServerLevel level) {
        CompanionEntity c = w.owner;
        List<Upgrade> fit = new ArrayList<>();
        for (CompanionGrinding.Held held : CompanionGrinding.things(c, CompanionGrinding.ANY)) {
            if (held.stack().getCount() != 1 || forPlayer && held.worn() != null || !forPlayer && held.worn() == null && c.carriedForPlayer(held.stack())) continue;
            recipes(level).stream().filter(recipe -> recipe.isBaseIngredient(held.stack()) && named(level, held.stack(), recipe))
                    // Of several recipes the one whose material he has.
                    .min(Comparator.comparingInt(recipe -> has(recipe::isAdditionIngredient) ? 0 : 1)).ifPresent(recipe -> fit.add(new Upgrade(held, recipe)));
        }
        // What he wears first, the piece that guards more before the rest: the material may not do for all.
        fit.sort(Comparator.<Upgrade>comparingInt(one -> one.held.worn() != null ? 0 : 1)
                .thenComparingInt(one -> one.held.stack().getItem() instanceof ArmorItem armor ? -armor.getDefense() : 0));
        List<ItemStack> bag = c.companionInventory.stream().map(ItemStack::copy).toList();
        List<Upgrade> now = new ArrayList<>(), rest = new ArrayList<>();
        Map<String, Integer> lacking = new LinkedHashMap<>();
        for (Upgrade one : fit.subList(0, Math.min(count, fit.size()))) {
            ItemStack template = find(bag, one.recipe::isTemplateIngredient), addition = find(bag, one.recipe::isAdditionIngredient);
            if (!template.isEmpty() && !addition.isEmpty()) { template.shrink(1); addition.shrink(1); now.add(one); continue; }
            rest.add(one);
            // One short thing does not hide the other: both are counted for each piece left.
            if (addition.isEmpty()) lacking.merge(name(one.recipe::isAdditionIngredient), 1, Integer::sum); else addition.shrink(1);
            if (template.isEmpty()) lacking.merge(name(one.recipe::isTemplateIngredient), 1, Integer::sum); else template.shrink(1);
        }
        return new Plan(now, rest, lacking);
    }

    private boolean has(Predicate<ItemStack> wanted) { return !find(w.owner.companionInventory, wanted).isEmpty(); }

    private static ItemStack find(List<ItemStack> bag, Predicate<ItemStack> wanted) {
        return bag.stream().filter(stack -> !stack.isEmpty() && wanted.test(stack)).findFirst().orElse(ItemStack.EMPTY);
    }

    /** The first item of the game an ingredient takes, in the player's words. */
    private static String name(Predicate<ItemStack> ingredient) {
        Item item = BuiltInRegistries.ITEM.stream().filter(one -> ingredient.test(new ItemStack(one))).findFirst().orElse(Items.AIR);
        // The game names every template alike, «Кузнечный шаблон»; a dedicated server speaks English.
        return item == Items.NETHERITE_UPGRADE_SMITHING_TEMPLATE ? TEMPLATE : item == Items.NETHERITE_INGOT ? "незеритовый слиток" : lower(CompanionGrinding.words(item).name());
    }

    private static String lower(String name) {
        String bare = name.replaceAll("^«|»$", "");
        return bare.isEmpty() ? bare : Character.toLowerCase(bare.charAt(0)) + bare.substring(1);
    }

    private static String list(Map<String, Integer> lacking) {
        return lacking.entrySet().stream().map(one -> one.getKey() + (one.getValue() > 1 ? " — " + one.getValue() : "")).collect(java.util.stream.Collectors.joining(", "));
    }

    /** null when the work may start, else why not: what is missing is named whole, not one thing at a time. */
    CompanionActionResult begin(String action, String kind, int count) {
        CompanionEntity c = w.owner;
        this.action = action; this.kind = kind; table = null; ownTried = false;
        this.count = ARMOR.equals(kind) || ALL.equals(kind) ? Integer.MAX_VALUE : Math.max(1, count);
        forPlayer = CRAFT.equals(action) && c.forPlayer.ordered(kind);
        if (!(c.level() instanceof ServerLevel level)) return CompanionActionResult.failed(CompanionFailures.NEEDS_LOADED_WORLD);
        if (!on) return CompanionActionResult.failed(OFF);
        Plan plan = plan(level);
        if (plan.now.isEmpty()) return CompanionActionResult.failed(plan.rest.isEmpty() ? nothing(level) : lacks(plan.lacking));
        table = c.placement.nearest(Blocks.SMITHING_TABLE, CompanionToolSense.BENCH_WALK);
        if (table == null && !carries() && !CompanionCrafting.plan(level, c.companionInventory, "minecraft:smithing_table", 1, true).success())
            return CompanionActionResult.failed(NO_TABLE);
        return null;
    }

    private static String lacks(Map<String, Integer> lacking) {
        return "Для кузнечного стола не хватает: " + list(lacking) + "."
                + (lacking.containsKey(TEMPLATE) ? " Шаблон лежит в сундуках бастионов в Незере." : "") + " Положи мне в сумку — улучшу.";
    }

    /** None of his things fits the order: it is that good already, or the thing it is made of is not with him. */
    private String nothing(ServerLevel level) {
        List<SmithingTransformRecipe> all = recipes(level);
        ItemStack good = CompanionGrinding.things(w.owner, CompanionGrinding.ANY).stream().map(CompanionGrinding.Held::stack)
                .filter(stack -> all.stream().anyMatch(recipe -> stack.is(made(level, recipe)) && named(level, stack, recipe))).findFirst().orElse(ItemStack.EMPTY);
        if (!forPlayer && !good.isEmpty()) return "Уже улучшено: " + lower(CompanionGrinding.words(good.getItem()).name()) + " у меня есть.";
        SmithingTransformRecipe wanted = all.stream().filter(recipe -> id(made(level, recipe)).equals(kind)).findFirst().orElse(null);
        if (wanted == null) return "Улучшать нечего: до незерита на кузнечном столе улучшаются только алмазные вещи, а таких у меня в сумке и на мне нет.";
        Map<String, Integer> lacking = new LinkedHashMap<>();
        lacking.put(name(wanted::isBaseIngredient), 1);
        if (!has(wanted::isAdditionIngredient)) lacking.put(name(wanted::isAdditionIngredient), 1);
        if (!has(wanted::isTemplateIngredient)) lacking.put(name(wanted::isTemplateIngredient), 1);
        return lacks(lacking);
    }

    String jobName() { return "улучшение на кузнечном столе: " + label(kind); }

    /** «броня», «нагрудник», «незеритовый меч»: the order's thing in the task list. */
    public static String label(String kind) { return ARMOR.equals(kind) ? "броня" : ALL.equals(kind) ? "всё снаряжение" : CompanionGrinding.label(kind); }

    void tick(ServerLevel level) {
        // Switched off on the way: nothing is spent or set down any more; a table of his already standing stays, as after «стоп».
        if (!on) { w.finish(false, OFF); return; }
        CompanionEntity c = w.owner;
        BlockPos here = c.placement.inReach(Blocks.SMITHING_TABLE);
        if (here != null) { smith(level, here); return; }
        if (table != null && !level.getBlockState(table).is(Blocks.SMITHING_TABLE)) table = c.placement.nearest(Blocks.SMITHING_TABLE, CompanionToolSense.BENCH_WALK);
        if (table == null) {
            if (ownTried) w.finish(false, NO_TABLE); else own(level);
            return;
        }
        // In the air no way is searched, as to a grindstone.
        if (!c.onGround() && !c.isInWater()) return;
        if (!table.equals(w.heading)) { w.heading = table; w.resetApproach(); }
        c.movementIntent(table);
        if (w.approach(level, table, 2.8D)) { c.workStatus("Иду к кузнечному столу на " + table.toShortString() + "."); return; }
        w.finish(false, "Не смог подойти к кузнечному столу на " + table.toShortString() + ".");
    }

    /** His own table, from the bag only (the order counted on it): made at a bench, set down beside him and left standing. */
    private void own(ServerLevel level) {
        CompanionEntity c = w.owner;
        if (!carries()) {
            if (w.crafting.approachCraftingTable(false)) return;
            if (!c.craftFromBag("minecraft:smithing_table", 1).success()) { ownTried = true; w.finish(false, NO_TABLE); return; }
        }
        ownTried = true;
        BlockPos at = c.placement.findPlacementPosition(level, Blocks.SMITHING_TABLE, c.blockPosition(), pos -> true);
        ItemStack item = find(c.companionInventory, stack -> stack.is(Items.SMITHING_TABLE));
        if (at == null || item.isEmpty()) { w.finish(false, "Кузнечный стол у меня есть, а поставить его рядом некуда."); return; }
        var block = Blocks.SMITHING_TABLE.defaultBlockState();
        level.setBlock(at, block, 3);
        c.animateAction(1, at, item);
        c.rememberPlaced(at);
        item.shrink(1);
        c.refreshInventorySummary();
        level.playSound(null, at, block.getSoundType().getPlaceSound(), SoundSource.BLOCKS, .7F, 1F);
        dev.aicompanion.CompanionDiagnostics.event(c.diagnostics.trace(), "block_placed", "entity", c.getUUID(), "block", "minecraft:smithing_table", "position", at, "reason", "smithing");
        table = at;
        c.workStatus("Поставил свой кузнечный стол.");
    }

    private boolean carries() { return has(stack -> stack.is(Items.SMITHING_TABLE)); }

    /** At the table: all the order names and the bag has the material for, in one go; nothing is spent on what is not made. */
    private void smith(ServerLevel level, BlockPos at) {
        CompanionEntity c = w.owner;
        Plan plan = plan(level);
        if (plan.now.isEmpty()) { w.finish(false, plan.rest.isEmpty() ? nothing(level) : lacks(plan.lacking)); return; }
        List<ItemStack> before = c.companionInventory.stream().map(ItemStack::copy).toList();
        List<String> names = new ArrayList<>();
        ItemStack shown = ItemStack.EMPTY;
        boolean enchanted = false;
        for (Upgrade one : plan.now) {
            ItemStack template = find(c.companionInventory, one.recipe::isTemplateIngredient), addition = find(c.companionInventory, one.recipe::isAdditionIngredient);
            ItemStack better = one.recipe.assemble(new SmithingRecipeInput(template, one.held.stack(), addition), level.registryAccess());
            if (better.isEmpty()) continue;
            template.shrink(1); addition.shrink(1);
            one.held.put(c, better);
            enchanted |= better.isEnchanted();
            names.add(lower(CompanionGrinding.words(better.getItem()).name()));
            shown = better;
            c.madeAt.put(id(better.getItem()), level.getGameTime());
            if (!forPlayer && one.held.worn() == null) wear(better);
        }
        if (names.isEmpty()) { w.finish(false, "Кузнечный стол эту вещь не взял. Материалы у меня."); return; }
        c.forPlayer.making(() -> { c.forPlayer.crafted(kind, before, c.companionInventory); return CompanionActionResult.ok(""); });
        level.levelEvent(1044, at, 0);
        c.animateAction(1, at, shown);
        c.refreshInventorySummary();
        String message = "Улучшил на кузнечном столе. Теперь " + (forPlayer ? "готово: " : "у меня ") + String.join(", ", names) + "." + (enchanted ? " Чары на месте." : "")
                + (plan.rest.isEmpty() ? "" : " На остальное не хватило: " + list(plan.lacking) + ".");
        dev.aicompanion.CompanionDiagnostics.event(c.diagnostics.trace(), "gear_upgraded", "entity", c.getUUID(), "kind", kind, "made", names, "table", at);
        w.finish(CompanionActionResult.ok(message).withEvidence(new CompanionActionResult.Evidence(w.taskId, CRAFT.equals(action) ? "craft_item" : ACTION, kind, names.size(), c.getUUID(), null, null)));
    }

    /** A piece of armor out of the bag goes on him when it is better than the one he wears. */
    private void wear(ItemStack better) {
        if (!(better.getItem() instanceof ArmorItem armor)) return;
        EquipmentSlot slot = armor.getEquipmentSlot();
        if (w.owner.equipment.betterThanWorn(better, slot)) w.owner.equipment.equipItem(id(better.getItem()), slot.getName());
    }
}
