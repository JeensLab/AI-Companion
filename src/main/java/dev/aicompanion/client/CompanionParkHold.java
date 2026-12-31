package dev.aicompanion.client;

import dev.aicompanion.entity.CompanionFurnaceBatches.Summary;
import dev.aicompanion.entity.CompanionGame;
import dev.aicompanion.entity.CompanionOre;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

import java.util.ArrayDeque;
import java.util.Collection;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Function;

/**
 * Decides whether a queued request has to wait for a parked furnace batch. Only item ids are compared: it needs no
 * world, so it is safe under the queue lock. A held request is skipped, not reordered, until the batch is collected.
 */
public final class CompanionParkHold {
    /**
     * A parked batch as the rule sees it: the raw item in the furnace and what comes out. {@code further}: a later round of «всё»,
     * which holds only what would take its raw material: not what gathers more of it, not «отдай всё» and «сложи всё». {@code inBag}:
     * how many of the product he carries.
     */
    public record Parked(String input, String output, boolean further, int inBag) {
        public Parked(String input, String output) { this(input, output, false, 0); }
    }

    private static final Set<String> ITEM_BOUND = Set.of("give_items", "store_items", "craft_item", "verify_item", "obtain_item", "place_block", CompanionSampleOrder.ACTION);
    /** Steps that may craft the item, so they wait for a product its recipe takes too. */
    static final Set<String> RECIPE_BOUND = Set.of("craft_item", "obtain_item", CompanionSampleOrder.ACTION);
    /** Steps that take or check exactly their count of an item. */
    private static final Set<String> COUNTED = Set.of("give_items", "verify_item");
    private static final Set<String> GENERIC = Set.of("", "all", "resources");
    /** Steps that only bring more of a raw material, never take it. */
    private static final Set<String> PRODUCERS = Set.of("hunt_animals", "mine_ore", "gather_wood", "gather_stone", "gather_loose");
    private static final Set<String> STONE = Set.of("stone", "cobblestone", "blackstone", "cobbled_deepslate");
    private static final Set<String> LOG_SUFFIXES = Set.of("_log", "_stem", "_wood", "_hyphae");
    private static final int MAX_RECIPE_ITEMS = 64;
    private static final Function<String, Set<String>> NO_INGREDIENTS = item -> Set.of();
    private CompanionParkHold() { }

    /**
     * His batches that can hold a request. An orphan is nobody's business here. A furnace in another dimension holds nothing either:
     * he cannot get to it, and the wait would have no end.
     */
    public static List<Parked> of(Collection<Summary> batches) {
        return batches.stream().filter(batch -> !batch.orphan() && batch.here())
                .map(batch -> new Parked(batch.input(), batch.output(), batch.further(), batch.inBag())).toList();
    }

    public static boolean held(List<PlannedAction> steps, Collection<Parked> parked) { return held(steps, parked, NO_INGREDIENTS); }

    /**
     * {@code ingredients} maps a normalized item id (lowercase, no {@code minecraft:} prefix) to the normalized ids its recipe
     * consumes; the rule follows them transitively, so a craft or obtain request that needs a parked product waits for it.
     * The server supplies it from the recipe data; the rule itself touches no world.
     */
    public static boolean held(List<PlannedAction> steps, Collection<Parked> parked, Function<String, Set<String>> ingredients) {
        if (steps.isEmpty() || parked.isEmpty()) return false;
        PlannedAction first = steps.getFirst();
        return parked.stream().anyMatch(batch -> depends(first, batch, ingredients));
    }

    private static boolean depends(PlannedAction step, Parked batch, Function<String, Set<String>> ingredients) {
        String type = step.type(), item = id(step.item());
        if (batch.further()) {
            // Its product: a number the bag has is handed over at once, more or «всё» (0) waits for the rounds.
            if (COUNTED.contains(type) && named(item, id(batch.output()))) return step.count() < 1 || step.count() > batch.inBag();
            // Other steps need the product only while the bag has none. A store takes all of it whatever its number, so it waits.
            if (batch.inBag() > 0 && !"store_items".equals(type)) batch = new Parked(batch.input(), "", true, 0);
        }
        if (ITEM_BOUND.contains(type)) return GENERIC.contains(item) && !batch.further() || touches(item, batch) || RECIPE_BOUND.contains(type) && needs(item, batch, ingredients);
        if (batch.further() && PRODUCERS.contains(type)) return false;
        return switch (type) {
            case "smelt_items" -> item.equals(id(batch.input())) || item.equals(id(batch.output()))
                    || id(CompanionGame.ANY_MEAT).equals(item) && CompanionGame.Kind.of(batch.input()) != null;
            case "hunt_animals" -> produces(batch, huntProducts(item));
            case "mine_ore" -> {
                CompanionOre.Kind ore = CompanionOre.Kind.of(step.item());
                yield ore != null && produces(batch, Set.of(id(ore.drop)));
            }
            case "gather_wood" -> touches("logs", batch);
            // An iron golem's blocks are crafted of ingots: a parked iron smelt is collected first, not fresh ore dug (review).
            case "build_golem" -> "iron".equals(step.item()) && produces(batch, Set.of(id("minecraft:iron_ingot"), id("minecraft:iron_block")));
            case "gather_stone" -> touches("stone", batch);
            case "gather_loose" -> touches(item, batch);
            case "survey_terrain", "recall_landmark", "guide_landmark", "recall_death", "guide_death", "find_cave_exit", "row_boat", "gather_dirt", "set_home", "follow", "wait", "come", "enter_room", "walk_heading", "protect", "stop_protect", "wander", "stop", "enter_portal", "collect_smelt", "campfire_song",
                 "take_items", "sort_chests", "build_house", "build_portal", "open_end_portal", "build_cobble_gen", "give_wood", "equip_item", "unequip_item", "hunt_mobs",
                 // Actions that never need a furnace product, so they do not wait for a parked batch: a place to walk to or a word
                 // to save, a crop taken by hand, a grindstone or a composter, a rod cast, the goal bookkeeping.
                 "harvest_crops", "drink_potion", "farm_crops", "use_bone_meal", "pick_up", "break_block", "build_pen", "breed_animals", "scout_traders", "trade_items", "pursue_goal", "autonomy",
                 // The block or the place the player has pointed at, a bucket of water.
                 CompanionBlockOrder.ACTION, CompanionFoundationOrder.ACTION, "fill_bucket", "brew_potions",
                 "goal_status", "goal_cancel", "goal_defer", "goal_resume",
                 "repair_item", "disenchant_item", "upgrade_gear", "compost_items", "go_to_place", "remember_place", "fish", "sleep", "eat_food", "drop_items",
                 "tame_cat", "cat_status", "find_cat", "sit_cat", "follow_cat", "tame_dog", "dog_status", "find_dog", "sit_dog", "follow_dog",
                 "tame_parrot", "parrot_status", "find_parrot", "sit_parrot", "follow_parrot", "tame_horse", "ride_horse", "dismount_horse", "pet_location" -> false;
            default -> true;
        };
    }

    /** The batch's input or output is what the request names; the aliases "logs" and "stone" name a whole group the plan codec allows. */
    private static boolean touches(String item, Parked batch) { return named(item, id(batch.input())) || named(item, id(batch.output())); }

    private static boolean named(String item, String product) {
        // A further round may name no product: a step without an item matches none.
        if (product.isEmpty()) return false;
        if (item.equals(product)) return true;
        return switch (item) {
            case "logs" -> LOG_SUFFIXES.stream().anyMatch(product::endsWith);
            case "stone" -> STONE.contains(product);
            case "iron" -> product.equals("minecraft:iron_ingot") || product.equals("minecraft:raw_iron");
            default -> false;
        };
    }

    private static boolean needs(String item, Parked batch, Function<String, Set<String>> ingredients) {
        Set<String> seen = new HashSet<>(); Deque<String> pending = new ArrayDeque<>(List.of(item));
        while (!pending.isEmpty() && seen.size() < MAX_RECIPE_ITEMS) {
            String current = pending.poll();
            if (!seen.add(current)) continue;
            for (String ingredient : ingredients.apply(current)) {
                String needed = id(ingredient);
                if (needed.isEmpty()) continue;
                if (touches(needed, batch)) return true;
                pending.add(needed);
            }
        }
        return false;
    }

    private static boolean produces(Parked batch, Set<String> products) {
        return products.contains(id(batch.input())) || products.contains(id(batch.output()));
    }

    /** What the named game drops (the meat, plus the hide, feathers or wool); «any» game drops every kind. */
    private static Set<String> huntProducts(String item) {
        CompanionGame.Kind kind = CompanionGame.Kind.of(item);
        if (kind == null) return Set.of(id(Items.BEEF), id(Items.PORKCHOP), id(Items.MUTTON), id(Items.CHICKEN), id(Items.RABBIT),
                id(Items.LEATHER), id(Items.FEATHER), id(Items.RABBIT_HIDE), id(Items.WHITE_WOOL));
        Item extra = switch (kind) {
            case COW -> Items.LEATHER; case CHICKEN -> Items.FEATHER; case RABBIT -> Items.RABBIT_HIDE; case SHEEP -> Items.WHITE_WOOL;
            case PIG -> kind.meat;
        };
        return Set.copyOf(List.of(id(kind.meat), id(extra)));
    }

    private static String id(Item item) { return id(BuiltInRegistries.ITEM.getKey(item).toString()); }
    static String id(String raw) {
        return raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT).replaceFirst("^minecraft:", "");
    }
}
