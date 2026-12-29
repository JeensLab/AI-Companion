package dev.aicompanion.entity;

import static dev.aicompanion.entity.CompanionObtain.*;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;

/**
 * The recipes of a chain: the block a recipe of one makes, the cheapest way through an ingredient, the smelt and the compost,
 * and the stone, portal and Nether shortcuts. Split from the planner so both stay within the size budget.
 */
final class CompanionObtainRecipes {
    private CompanionObtainRecipes() { }

    /**
     * The block a recipe of one block makes this item of, or null: a storage block of the item's own material — a lapis block
     * for nine lapis, an iron block for nine ingots, a wool block for four string. The game's own shapeless recipe of a single
     * block, never a list of names, and the same table the one search asks (CompanionPickable.storage).
     */
    static CompanionObtain.Storage storage(CompanionObtain planner, Item item) {
        List<CompanionPickable.Source> blocks = CompanionPickable.storage(planner.level, item);
        if (blocks.isEmpty()) return null;
        CompanionPickable.Source source = blocks.getFirst();
        return new CompanionObtain.Storage(source.block().asItem(), source.yield());
    }

    /**
     * Granite, tuff, cobbled deepslate…: dug where a face of it shows planner.about him, else made of what he carries; never of quartz fetched
     * from the Nether for it (the player 17.11: no player goes there for granite), and none in sight is said.
     */
    static boolean stone(CompanionObtain planner, Item item, String key, int count, int depth) {
        // The pickaxe is no link of the stone's chain (deepslate tiles are four crafts deep): its own chain counts from the top.
        if (planner.picked(item)) return planner.gather(item, key, count, 0);
        boolean wasHome = planner.home;
        planner.home = true;
        try {
            if (CompanionObtainRecipes.craft(planner, item, count, depth)) return true;
        } finally {
            planner.home = wasHome;
        }
        planner.absent.add(name(item));
        // Short enough to be said whole with the longest name (cobbled deepslate).
        return planner.refuse(ABSENT + " «" + name(item) + "»: отведи меня к склону или в пещеру, где он есть.");
    }

    /**
     * Quartz, netherrack and basalt come from the Nether only, so from the overworld by the portal (what lies planner.about him there is the player's:
     * a portal's surround, a fireplace, never a source, CompanionPicking); in the Nether on the errand they are dug there, and with the player
     * in the Nether it is any gathering.
     */
    static boolean viaPortal(CompanionObtain planner, Item item) {
        if (item != Items.QUARTZ && item != Items.NETHERRACK && item != Items.BASALT) return false;
        if (planner.level.dimension() == Level.NETHER) return planner.trip != null && planner.trip.away();
        return planner.level.dimension() == Level.OVERWORLD;
    }

    /** The steps of the Nether trip for the item: a pickaxe made at home first (none can be made there), then the digging itself. */
    static boolean nether(CompanionObtain planner, Item item, int count, int depth) {
        boolean away = planner.level.dimension() == Level.NETHER;
        if (planner.home) return false;
        if (!away && (planner.trip == null || planner.trip.portal() == null)) { planner.errandRefusal = CompanionErrand.NO_PORTAL; return planner.refuse(CompanionErrand.NO_PORTAL); }
        if (!away && !planner.trip.chunks()) { planner.errandRefusal = CompanionErrand.CHUNKS_OFF; return planner.refuse(CompanionErrand.CHUNKS_OFF); }
        if (!planner.hasPickaxe()) {
            if (away) return planner.refuse("Кирки нет, а в Незере её не сделать.");
            if (!planner.need("minecraft:wooden_pickaxe", 1, depth + 1)) return false;
        }
        planner.viaNether = true;
        return item == Items.QUARTZ ? planner.addSplit("mine_ore", "minecraft:quartz_ore", ceil(count, perOre(CompanionOre.Kind.QUARTZ)), CompanionWork.MAX_ORE)
                : planner.addSplit("gather_block", key(item), count, 64);
    }

    /** Of the recipes that make it, the cheapest: blue dye of the lapis he carries or the cornflower at hand rather than of a mine. */
    static boolean craft(CompanionObtain planner, Item item, int count, int depth) {
        String before = planner.why;
        List<net.minecraft.world.item.crafting.CraftingRecipe> recipes = new ArrayList<>();
        for (var holder : CompanionCrafting.craftingFor(planner.level, item)) if (!holder.value().isSpecial()) recipes.add(holder.value());
        net.minecraft.world.item.crafting.CraftingRecipe best = recipes.size() == 1 ? recipes.getFirst() : null;
        int bestCost = Integer.MAX_VALUE;
        if (best == null) for (var recipe : recipes) {
            var saved = planner.save();
            boolean hadBench = planner.bench;
            int start = planner.cost();
            if (CompanionObtainRecipes.craft(planner, recipe, item, count, depth) && planner.cost() - start < bestCost) { bestCost = planner.cost() - start; best = recipe; }
            planner.restore(saved);
            planner.bench = hadBench;
        }
        if (best == null) return false;
        var saved = planner.save();
        boolean hadBench = planner.bench;
        if (CompanionObtainRecipes.craft(planner, best, item, count, depth)) { planner.why = before; return true; }
        planner.restore(saved);
        planner.bench = hadBench;
        return false;
    }

    /** The steps of one recipe; on false the caller puts the plan back as it was. */
    static boolean craft(CompanionObtain planner, net.minecraft.world.item.crafting.CraftingRecipe recipe, Item item, int count, int depth) {
        int crafts = ceil(count, recipe.getResultItem(planner.level.registryAccess()).getCount());
        Map<String, Integer> needed = new LinkedHashMap<>();
        for (Ingredient ingredient : recipe.getIngredients()) {
            if (ingredient.isEmpty()) continue;
            String option = CompanionObtainRecipes.cheapest(planner, ingredient, crafts, depth);
            if (option == null) return false;
            needed.merge(option, crafts, Integer::sum);
        }
        // A 3x3 recipe and no bench: one more log for it (craft_item sets one down), or the four planks of it the bag holds over the
        // recipe's own — no tree is cut for a bench the bag makes (BEDCR: planks and wool for a bed, and he went for wood).
        boolean large = recipe instanceof net.minecraft.world.item.crafting.ShapedRecipe shaped ? shaped.getWidth() > 2 || shaped.getHeight() > 2
                : recipe.getIngredients().stream().filter(ingredient -> !ingredient.isEmpty()).count() > 4;
        // What any wood serves (planks, logs, slabs, sticks) is taken last: it must not eat what only one wood serves (an oak door).
        // An item whose own chain names a wood (the boat of a chest boat) goes before one that takes any planks (the chest).
        for (var entry : needed.entrySet().stream().sorted(java.util.Comparator.comparing((Map.Entry<String, Integer> e) -> !planner.namesWood(e.getKey()))).map(Map.Entry::copyOf).toList()) {
            if (entry.getKey().equals(PLANKS) || entry.getKey().equals(LOGS) || entry.getKey().equals(CompanionWoodKeys.SLABS) || entry.getKey().equals("minecraft:stick")) continue;
            if (!planner.need(entry.getKey(), entry.getValue(), depth + 1)) return false;
            needed.remove(entry.getKey());
        }
        // Slabs take three planks of one wood: theirs are taken before the bench is counted and before «any planks».
        Integer slabs = needed.remove(CompanionWoodKeys.SLABS);
        if (slabs != null && !planner.need(CompanionWoodKeys.SLABS, slabs, depth + 1)) return false;
        if (large && !planner.bench) {
            boolean planks = CompanionWoodKeys.have(planner.bag, PLANKS) >= needed.getOrDefault(PLANKS, 0) + 4;
            needed.merge(planks ? PLANKS : LOGS, planks ? 4 : 1, Integer::sum);
        }
        for (var entry : needed.entrySet()) if (!planner.need(entry.getKey(), entry.getValue(), depth + 1)) return false;
        if (large) planner.bench = true;
        return planner.addSplit("craft_item", BuiltInRegistries.ITEM.getKey(item).toString(), count, 64);
    }

    /** Of the items an ingredient takes, the one already carried, else the one with the shortest chain; null if none can be got. */
    static String cheapest(CompanionObtain planner, Ingredient ingredient, int count, int depth) {
        if (ingredient == null) return null;
        // A recipe that names one stripped block (a hanging sign) takes no other log: that block, not the family of logs.
        ItemStack[] named = ingredient.getItems();
        if (named.length == 1 && CompanionChores.unstripped(named[0].getItem()) != null) return CompanionObtainRecipes.cheapest(planner, List.of(BuiltInRegistries.ITEM.getKey(named[0].getItem()).toString()), count, depth);
        return CompanionObtainRecipes.cheapest(planner, CompanionWoodKeys.options(named, CompanionObtain::key), count, depth);
    }

    static String cheapest(CompanionObtain planner, List<String> options, int count, int depth) {
        for (String option : options) if (CompanionWoodKeys.have(planner.bag, option) >= count) return option;
        String best = null;
        int bestCost = Integer.MAX_VALUE;
        // Only six are tried, so what a skill takes straight from the world goes first: white wool among the sixteen a dyeing takes.
        List<String> ordered = options.stream().sorted(java.util.Comparator.comparing((String option) -> !planner.direct(option))).toList();
        for (String option : ordered.subList(0, Math.min(ordered.size(), 6))) {
            var saved = planner.save();
            int before = planner.cost();
            if (planner.need(option, count, depth + 1) && planner.cost() - before < bestCost) { bestCost = planner.cost() - before; best = option; }
            planner.restore(saved);
        }
        return best;
    }

    /** Everything any furnace recipe turns into the item: an iron ingot comes from raw iron as well as from the ore block. */
    static List<String> smeltingInputs(CompanionObtain planner, Item item) {
        List<String> options = new ArrayList<>();
        for (var holder : planner.level.getRecipeManager().getAllRecipesFor(RecipeType.SMELTING)) {
            var recipe = holder.value();
            if (!recipe.getResultItem(planner.level.registryAccess()).is(item)) continue;
            // Only what stacks: nuggets come of an ingot, not of his pickaxe or armour melted down.
            for (String key : CompanionWoodKeys.options(java.util.Arrays.stream(recipe.getIngredients().getFirst().getItems()).filter(ItemStack::isStackable).toArray(ItemStack[]::new), CompanionObtain::key)) if (!options.contains(key)) options.add(key);
        }
        // What he carries first, then raw materials before blocks (the ore block itself is not what a pickaxe gives).
        options.sort(java.util.Comparator.comparing((String key) -> !key.contains("raw_")));
        return options;
    }

    /**
     * Bone meal of a composter (compost_meal): the plant scrap of his bag (flowers, leaves, the saplings and seeds above his
     * reserve), and where that is not enough on average, the flower planner.about him that fills the most. Scrap only: the food, the
     * harvest and the cane he carries are the player's. A composter of his own unless one stands by. False with nothing to compost.
     */
    static boolean composted(CompanionObtain planner, int count, int depth) {
        double scrap = CompanionComposting.scrapLayers(planner.carried);
        // ponytail: the scrap is counted as he carries it now, not less what this plan takes of it elsewhere (a flower for a dye);
        // and a composter left part full by the last try is not known here. Either way the chain plans the rest again.
        if (scrap < LAYERS * count) {
            double missing = LAYERS * count * SPARE - scrap;
            Item best = null;
            int bestPieces = Integer.MAX_VALUE;
            for (Item plant : BuiltInRegistries.ITEM) {
                ItemStack one = new ItemStack(plant);
                // What a hand picks only: no leaves or grass are shorn for the composter.
                if (!CompanionComposting.scrap(one) || CompanionPickable.sources(planner.level, plant).isEmpty() || CompanionPickable.shorn(planner.level, plant)) continue;
                int pieces = (int) Math.ceil(missing / net.minecraft.world.level.block.ComposterBlock.getValue(one));
                if (pieces < bestPieces && planner.picked(plant)) { best = plant; bestPieces = pieces; }
            }
            if (best != null) planner.addSplit("gather_block", key(best), bestPieces, 64);
            // None to pick: the little he carries still goes into a composter that stands by; none is built for it.
            else if (scrap <= 0 || !planner.about(Items.COMPOSTER)) return false;
        }
        // His own composter the work makes itself, of any wood (in game 12.11: planned as a recipe it came to oak slabs among dark
        // oaks, and the craft refused): seven slabs are two logs, a bench for them one more.
        // Planks and slabs he carries make it as well: wood is got only if the bag does not.
        if (!planner.about(Items.COMPOSTER) && planner.bag.getOrDefault("minecraft:composter", 0) == 0 && !CompanionCrafting.plan(planner.level, planner.carried, "minecraft:composter", 1, planner.bench).success()
                && !planner.need(LOGS, planner.bench ? 2 : 3, depth + 1)) return false;
        return planner.addSplit("compost_meal", "scrap", count, 64);
    }

    /** Whether he carries a tool with Silk Touch that takes one of the blocks giving the item as it stands (silk is never made). */
    static boolean carriesSilk(CompanionObtain planner, Item item) {
        java.util.List<CompanionPickable.Source> all = new java.util.ArrayList<>(CompanionPickable.sources(planner.level, item));
        all.addAll(CompanionPickable.identity(planner.level, item));
        for (ItemStack stack : planner.carried) {
            if (stack.isEmpty() || !planner.his.test(stack) || net.minecraft.world.item.enchantment.EnchantmentHelper.getItemEnchantmentLevel(
                    planner.level.registryAccess().holderOrThrow(net.minecraft.world.item.enchantment.Enchantments.SILK_TOUCH), stack) <= 0) continue;
            for (CompanionPickable.Source source : all) {
                var state = source.block().defaultBlockState();
                if (!state.requiresCorrectToolForDrops() || stack.isCorrectToolForDrops(state)) return true;
            }
        }
        return false;
    }

    /** What only Silk Touch gives and he has no tool for; ice is said to be lost without it, since breaking it looks like a way. */
    static String noSilk(CompanionObtain planner, Item item) {
        // Ice keeps to one short sentence: over a hundred characters a part of a larger order is heard as «не справился».
        return ice(item) ? "Для «" + planner.name(item) + "» нужно «Шёлковое касание»: без него лёд растает или пропадёт."
                : "Для «" + planner.name(item) + "» нужен инструмент с «Шёлковым касанием»: в сумке такого нет.";
    }

    /** Nothing about him gives it: ice by its own words, where it lies and what brings it. */
    static String nowhere(CompanionObtain planner, Item item) {
        if (!ice(item)) return CompanionObtain.ABSENT + ", где взять «" + planner.name(item) + "»: отведи меня туда, где это есть.";
        // Packed and blue ice by their names: ordinary ice may well lie before him.
        return "Рядом не вижу " + (item == net.minecraft.world.item.Items.ICE ? "льда" : "«" + planner.name(item) + "»") + (carriesSilk(planner, item) ? ": отведи меня к замёрзшей воде или в снежные горы."
                : ", а без «Шёлкового касания» его и не взять: растает или пропадёт.");
    }

    private static boolean ice(Item item) {
        return item instanceof net.minecraft.world.item.BlockItem block && block.getBlock().defaultBlockState().is(net.minecraft.tags.BlockTags.ICE);
    }
}
