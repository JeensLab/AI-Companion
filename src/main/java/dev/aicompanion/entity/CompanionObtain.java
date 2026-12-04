package dev.aicompanion.entity;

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

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * «Добудь предмет» like a player thinks it through (the player 22.10: one general «добыть» instead of code for every item): from the
 * game's own data — what a block drops, what an animal drops, what a furnace makes, what a recipe needs — down to the skills Oleg
 * already has (wood, stone, soil, ore, hunting, furnace, crafting). The result is an ordinary list of those steps, run and checked
 * one by one; nothing is handed out, everything is mined, hunted, smelted and crafted for real.
 *
 * Wood is one family (any logs, any planks: the recipes take them all), so is crafting stone; planks and sticks are made by the
 * craft that needs them. Sand, gravel and flint are dug (flint out of gravel), so glass and a flint and steel follow from their
 * recipes. What a block gives when it is simply broken (sugar cane, flowers, clay: CompanionPickable) is found and picked, what a
 * monster drops (string, bones, gunpowder: CompanionMobDrops) is fought for when one is about. A ripe field about him is reaped
 * (wheat, carrots, potatoes, beetroot; none ripe is said, nothing is sown and waited for), and bone meal comes out of a composter,
 * of the scrap in his bag and the plants he picks for it, before any skeleton is fought. What a tool in hand gets (CompanionChores)
 * is got so: wool shorn off a sheep with shears he has, milk of a cow into his bucket, the eggs that lie about the hens, a log
 * of his stripped with an axe, the combs and the honey of a full hive over a campfire, a fish scooped into his bucket of water,
 * lava and powder snow into an empty one. What only the Nether has (quartz, netherrack, basalt) is fetched there through a lit portal
 * (CompanionErrand): the preparation at home, nether_go, the digging at the exit portal, nether_back, and the rest of the chain at home.
 * What none of the skills can get
 * (a nether star, a ghast's tear…) is said before anything starts.
 */
public final class CompanionObtain {
    /** One step of the chain: an allowlisted action, its item and count. */
    public record Step(String type, String item, int count) { }
    /**
     * What the world gives the plan about the Nether: the lit portal he can walk to from here (null: none within reach), and whether he is
     * in the Nether on the errand now, and whether chunk loading would hold him there (CompanionChunks: his own switch and the player's).
     * A null trip is a plan that knows nothing of it: no portal, no errand.
     */
    public record Trip(BlockPos portal, boolean away, boolean chunks) {
        public Trip(BlockPos portal, boolean away) { this(portal, away, true); }
    }
    /** The chain, or why there is none. */
    public record Plan(List<Step> steps, String refusal) {
        public boolean refused() { return refusal != null; }
    }

    static final int MAX_STEPS = 16;
    private static final int MAX_DEPTH = 6;
    private static final String FLINT = "minecraft:flint";
    private static final int FLINT_STEP = 8;
    private static final String LOGS = "#logs", PLANKS = "#planks", STONE = "#stone";

    private final ServerLevel level;
    private final List<ItemStack> carried;
    /** A bench stands within his reach: a 3x3 recipe needs no log for a new one. */
    private boolean bench;
    private final Map<String, Integer> bag = new HashMap<>();
    private final List<Step> steps = new ArrayList<>();
    private final Set<String> active = new HashSet<>();
    private String why;
    /**
     * Whether the world about him has the item for the taking: a block that gives it, a ripe crop of it, a composter standing by.
     * Null when the world about him is not known: nothing is picked or reaped then.
     */
    private final java.util.function.Predicate<Item> grows;
    private final Map<Item, Boolean> grown = new HashMap<>();
    /** Whether a monster that drops the item is about him now; null when the world about him is not known: none is hunted then. */
    private final java.util.function.Predicate<Item> roams;
    private final Map<Item, Boolean> roamed = new HashMap<>();
    private final Trip trip;
    /** Whether a stack he carries is his to use now: what he carries for the player (a sort) is not. */
    private final java.util.function.Predicate<ItemStack> his;
    /** What the world about him really gives of an item by the one reach answer (CompanionReach); null where it is not about blocks. */
    private final java.util.function.Function<Item, CompanionReach.Available> reachable;
    /** Why no block of an item is come at: its distance, «5 блоков вверх и 3 вбок» (the refusal names the real reason). */
    private final java.util.function.Function<Item, String> whyNot;
    /**
     * What of the item lies on the ground about him as far as it is his to take: how many his hand reaches, and whether any lie
     * further off in his sight. Null when the ground about him is not known: only what he carries counts then.
     */
    private final java.util.function.Function<Item, CompanionObsidian.Loose> loose;
    private final Map<Item, CompanionObsidian.Loose> loosened = new HashMap<>();
    /** The distance of the nearest block of the item that he sees but no way reaches: said in the refusal, never an ore's name. */
    private String near;
    /** The name of the item that distance is of: a refusal that names a distance names the block it saw. */
    private String nearItem;
    /** The item the player asked for, by its name: a chain's refusal names it, not the ore or the log it fell back to. */
    private String ordered;
    /** A step of the chain is Nether-only and is fetched through the portal; and why the trip cannot be made (no portal, no chunk loading: said instead of any other refusal). */
    private boolean viaNether;
    private String errandRefusal;
    /** Stone dug by name is being made of what he carries: nothing is fetched from the Nether for it. */
    private boolean home;
    /** He carries a sword or an axe for a fight. */
    private final boolean blade;
    /** What he would pick and does not see about him: named when the plan is refused. */
    private final Set<String> absent = new java.util.LinkedHashSet<>();
    private static final String ABSENT = "Рядом не вижу";
    private static final String BONE_MEAL = "minecraft:bone_meal";
    /** Layers of a composter that make one bone meal, and how much more is gathered than the average needs: each piece fills by chance. */
    private static final int LAYERS = 7;
    private static final double SPARE = 1.25;

    private CompanionObtain(ServerLevel level, List<ItemStack> carried, boolean bench, java.util.function.Predicate<Item> grows, java.util.function.Predicate<Item> roams, Trip trip,
                            java.util.function.Predicate<ItemStack> his, java.util.function.Function<Item, CompanionReach.Available> reachable,
                            java.util.function.Function<Item, String> whyNot, java.util.function.Function<Item, CompanionObsidian.Loose> loose) {
        this.level = level; this.carried = carried; this.bench = bench; this.grows = grows; this.roams = roams; this.trip = trip; this.his = his;
        this.reachable = reachable; this.whyNot = whyNot; this.loose = loose;
        blade = carried.stream().anyMatch(stack -> stack.is(ItemTags.SWORDS) || stack.is(ItemTags.AXES));
        for (ItemStack stack : carried) if (!stack.isEmpty()) bag.merge(key(stack.getItem()), stack.getCount(), Integer::sum);
    }

    public static Plan plan(ServerLevel level, List<ItemStack> carried, boolean benchNearby, String requested, int count) {
        return plan(level, carried, benchNearby, requested, count, null);
    }

    /** {@code grows}: whether a block that gives the item is within his reach now, so of the flowers a dye takes the one that grows here is picked. */
    public static Plan plan(ServerLevel level, List<ItemStack> carried, boolean benchNearby, String requested, int count, java.util.function.Predicate<Item> grows) {
        return plan(level, carried, benchNearby, requested, count, grows, null);
    }

    /** {@code roams}: whether a monster that drops the item is within his reach now. */
    public static Plan plan(ServerLevel level, List<ItemStack> carried, boolean benchNearby, String requested, int count, java.util.function.Predicate<Item> grows,
                            java.util.function.Predicate<Item> roams) {
        return plan(level, carried, benchNearby, requested, count, grows, roams, null);
    }

    /** {@code trip}: the portal to the Nether he can walk to, and whether he is on the errand there now. */
    public static Plan plan(ServerLevel level, List<ItemStack> carried, boolean benchNearby, String requested, int count, java.util.function.Predicate<Item> grows,
                            java.util.function.Predicate<Item> roams, Trip trip) {
        return plan(level, carried, benchNearby, requested, count, grows, roams, trip, stack -> true);
    }

    /**
     * {@code his}: whether a stack he carries is his to use now — what he carries for the player during a sort is not, and no
     * tool of it is promised for a block only that tool would give (CompanionTools skips it too).
     */
    public static Plan plan(ServerLevel level, List<ItemStack> carried, boolean benchNearby, String requested, int count, java.util.function.Predicate<Item> grows,
                            java.util.function.Predicate<Item> roams, Trip trip, java.util.function.Predicate<ItemStack> his) {
        return plan(level, carried, benchNearby, requested, count, grows, roams, trip, his, null, null, item -> CompanionObsidian.Loose.NONE);
    }

    /**
     * {@code reachable}: what the world about him really gives of an item by the one reach answer (CompanionReach) — how many
     * it yields and the soil a column still asks, or null where the answer is not about blocks. An order for more than is there
     * promises only what is: ten obsidian from one block above him is one (PATH7).
     */
    public static Plan plan(ServerLevel level, List<ItemStack> carried, boolean benchNearby, String requested, int count, java.util.function.Predicate<Item> grows,
                            java.util.function.Predicate<Item> roams, Trip trip, java.util.function.Predicate<ItemStack> his,
                            java.util.function.Function<Item, CompanionReach.Available> reachable) {
        return plan(level, carried, benchNearby, requested, count, grows, roams, trip, his, reachable, null, item -> CompanionObsidian.Loose.NONE);
    }

    /** {@code whyNot}: why no block of the item is come at — its distance, said as the real reason of a refusal. */
    public static Plan plan(ServerLevel level, List<ItemStack> carried, boolean benchNearby, String requested, int count, java.util.function.Predicate<Item> grows,
                            java.util.function.Predicate<Item> roams, Trip trip, java.util.function.Predicate<ItemStack> his,
                            java.util.function.Function<Item, CompanionReach.Available> reachable, java.util.function.Function<Item, String> whyNot) {
        return plan(level, carried, benchNearby, requested, count, grows, roams, trip, his, reachable, whyNot, item -> CompanionObsidian.Loose.NONE);
    }

    /** The whole answer: the blocks the way reaches and the soil they ask, the reason a block is not come at, and what lies on the ground. */
    public static Plan plan(ServerLevel level, List<ItemStack> carried, boolean benchNearby, String requested, int count, java.util.function.Predicate<Item> grows,
                            java.util.function.Predicate<Item> roams, Trip trip, java.util.function.Predicate<ItemStack> his,
                            java.util.function.Function<Item, CompanionReach.Available> reachable, java.util.function.Function<Item, String> whyNot,
                            java.util.function.Function<Item, CompanionObsidian.Loose> loose) {
        boolean[] viaNether = {false};
        return errand(planned(level, carried, benchNearby, requested, count, grows, roams, trip, viaNether, his, reachable, whyNot, loose), level, trip, viaNether[0]);
    }

    private static Plan planned(ServerLevel level, List<ItemStack> carried, boolean benchNearby, String requested, int count, java.util.function.Predicate<Item> grows,
                                java.util.function.Predicate<Item> roams, Trip trip, boolean[] viaNether, java.util.function.Predicate<ItemStack> his,
                                java.util.function.Function<Item, CompanionReach.Available> reachable, java.util.function.Function<Item, String> whyNot,
                                java.util.function.Function<Item, CompanionObsidian.Loose> loose) {
        var id = ResourceLocation.tryParse(requested == null ? "" : requested.trim());
        Item item = id == null ? null : BuiltInRegistries.ITEM.getOptional(id).orElse(null);
        if (item == null || item == Items.AIR) return new Plan(List.of(), "Не понял, какой предмет нужен.");
        CompanionObtain planner = new CompanionObtain(level, carried, benchNearby || carried.stream().anyMatch(stack -> stack.is(Items.CRAFTING_TABLE)), grows, roams, trip, his, reachable, whyNot, loose);
        planner.ordered = planner.name(item);
        // What lies about him of this very item is taken by the one geometry way before anything is made of it — a planks
        // block, a lapis block, a pumpkin in the air, a stripped block as it lies: the same rule for every block, no names
        // (PATH7, #105). It comes before a chain of his own skills: what is already in the world is no work to make.
        // This is the one place the choice «take it or craft it» is made, and the world makes it, never the phrase: a fence,
        // a stair, a slab, wool and glass that stand about him are gathered, and only what is nowhere in the search box is
        // crafted below. The word «блок» is no part of it — it only asks for the block of a thing — and a bare kind («забор»)
        // reaches here as the member of the kind that stands (CompanionServerPlanPort#memberOf), so neither a species nor
        // the measure word decides what is done. The count asked is no part of it either: a block that stands is taken though
        // the order asks for more than stands, and the promise is what the world gives (PATH7) — the chain of another
        // material is never asked for what already stands (the owner, 27.11: five cherry fences about him, planks in the bag,
        // «добудь вишнёвый забор» went gather_wood → craft sixteen and said «Доступного дерева больше не нашёл»).
        // Obsidian keeps its own work, which also cools lava and takes the water back, but its blocks are counted by that answer.
        CompanionReach.Available lying = null;
        if (reachable != null) {
            if (item == Items.OBSIDIAN) CompanionWaySearch.skipped("", item, "обсидиан — своя работа (mine_obsidian), её блоки считает тот же поиск");
            else if (CompanionLeaves.isLeaf(BuiltInRegistries.ITEM.getKey(item).toString())) CompanionWaySearch.skipped("", item, "листва — своё дело листвы (CompanionLeaves)");
            // A field crop is the farm's own: the ripe ones about him are reaped and sown again, never gathered as a block (a
            // carrot crop is a carrot, but the farm knows the field — the picking would mine a young one and leave no seed).
            else if (CompanionCrops.Kind.yielding(item) != null) CompanionWaySearch.skipped("", item, "грядка — своё дело поля (harvest_crops)");
            else lying = reachable.apply(item);
        }
        planner.noteSeen(item, lying);
        // The bag is the answer only when no block of the item stands about him (the owner, 28.11: gold from the blocks of
        // before met an order whose planned gold block still stood on his staircase, and a second «добудь калитку» answered
        // «готово» over the gate on the map). A block that stands is planned even when the bag already holds the count; the
        // count asked is met from the bag only where the world has no block of it at all.
        if ((lying == null || !lying.some()) && carried(carried, item) >= count) return new Plan(List.of(), null);
        // A block that makes the item (a lapis block for nine lapis) is no block OF the item: its own break gives the block, not
        // the item, so the chain gathers the block and crafts it (produce's storage step below). A block that IS the item, or
        // drops it, is taken as it lies.
        boolean asItself = !CompanionPickable.identity(level, item).isEmpty();
        boolean blockItself = asItself || !CompanionPickable.sources(level, item).isEmpty();
        // A block that IS the item gives one of it per block, so the blocks that stand are the whole promise: they are taken
        // up to the count asked, and the promise is what stands (CompanionServerPlanPort) — the recipe of another material is
        // never asked for the part the world cannot give. A block that only DROPS the item (a snow layer, an ore) may give
        // more per block than the search's least count, so there the gather takes the whole count and reports what it got
        // («Собрал 1 из 3», as the chain's own pick does).
        if (lying != null && lying.some() && blockItself && (asItself || lying.count() >= count)) {
            // What the order still lacks is taken: the blocks that stand, less what the bag already holds, but never none —
            // a block that stands is taken even where the bag meets a count that was not said (the owner, 28.11).
            int taken = asItself ? Math.min(Math.max(1, count - carried(carried, item)), lying.count()) : count;
            if (lying.soil() > 0) planner.addSplit("gather_dirt", "", lying.soil(), 64);
            if (!planner.gather(item, id.toString(), taken, 0)) return new Plan(List.of(), planner.why);
            return new Plan(List.copyOf(merged(planner.steps)), null);
        }
        // Logs the player asked for by name are that species, wherever the plan goes on; inside a chain wood stays a family (key).
        var species = CompanionWoodKind.of(id.toString());
        if (species != null && plainLog(id.getPath())) {
            // Only the log itself: a wood block or a stripped log of the species is no log for the bag to count (named wood, #166).
            int have = carried(carried, item);
            return new Plan(have >= count ? List.of() : List.of(new Step("gather_wood", id.toString(), count - have)), null);
        }
        // A stripped block is the plain one of his, set down and worked with an axe (CompanionChores): the plain one first, its own way.
        var grown = CompanionChores.unstripped(item);
        if (grown != null) return planner.stripped(id, item, grown.asItem(), count);
        // Wood of a species that chopping does not give: the wood block is crafted of its own logs.
        if (species != null) return namedWood(carried, id, item, count);
        // Cobbled deepslate by name is that stone, dug where the deepslate shows (stone below), not any of the family.
        String target = CompanionPickable.stone(level, item) ? id.toString() : key(item);
        // Stone is a family inside a chain only: asked for by name, digging promises cobblestone and nothing else.
        if (target.equals(STONE) && item != Items.COBBLESTONE)
            return new Plan(List.of(), carried(carried, item) >= count ? null : "Камень копаю какой попадётся: именно «" + name(item) + "» добыть не умею.");
        if (planner.bag.getOrDefault(target, 0) >= count) return new Plan(List.of(), null);
        // The wood families are named by the exact item at the top: «доски» means real planks in the bag at the end.
        boolean ok = target.equals(PLANKS) || target.equals("minecraft:stick")
                ? planner.need(target, count, 1) && planner.add("craft_item", id.toString(), count)
                : planner.need(target, count, 0);
        if (!ok && planner.errandRefusal != null) return new Plan(List.of(), planner.errandRefusal);
        if (!ok) {
            String reason = planner.why == null ? "Не знаю, как добыть «" + name(item) + "»." : planner.why;
            // «Красную краску» he looked for in every flower that gives it: all of them are named, not the first. A reason that
            // already named the distance of a block SAW it: the list of what is not about is not added to it («вижу, но не
            // достать: 21 блок вверх» and «Рядом не вижу» in one sentence contradict each other, the judge).
            return new Plan(List.of(), planner.absent.isEmpty() || reason.startsWith(ABSENT) || planner.near != null ? reason
                    : reason + " " + ABSENT + ": " + String.join(", ", planner.absent) + ".");
        }
        if (planner.steps.size() > MAX_STEPS) return new Plan(List.of(), "Для «" + name(item) + "» слишком длинная цепочка дел. Давай по частям.");
        viaNether[0] = planner.viaNether;
        return new Plan(List.copyOf(merged(planner.steps)), null);
    }

    /**
     * The errand's shape around the Nether-only steps of a plan: at home the preparation before the first of them, nether_go to the portal, those
     * steps, nether_back, the rest; in the Nether on the errand those steps, nether_back, then everything else (it is made at home).
     */
    private static Plan errand(Plan made, ServerLevel level, Trip trip, boolean viaNether) {
        boolean away = trip != null && trip.away() && level.dimension() == Level.NETHER;
        if (made.refused() || !away && !(viaNether && trip != null && trip.portal() != null)) return made;
        List<Step> before = new ArrayList<>(), dig = new ArrayList<>(), rest = new ArrayList<>();
        for (Step step : made.steps()) (netherStep(step) ? dig : dig.isEmpty() ? before : rest).add(step);
        if (!away && dig.isEmpty()) return made;
        List<Step> steps = new ArrayList<>();
        if (away) { steps.addAll(dig); steps.add(new Step("nether_back", "", 1)); steps.addAll(before); }
        else { steps.addAll(before); steps.add(new Step("nether_go", trip.portal().toShortString(), 1)); steps.addAll(dig); steps.add(new Step("nether_back", "", 1)); }
        steps.addAll(rest);
        return new Plan(List.copyOf(steps), null);
    }

    /** What only the Nether has: quartz ore, netherrack, basalt. */
    private static boolean netherStep(Step step) {
        return step.type().equals("mine_ore") && step.item().equals("minecraft:quartz_ore")
                || step.type().equals("gather_block") && (step.item().equals("minecraft:netherrack") || step.item().equals("minecraft:basalt"));
    }

    private static int carried(List<ItemStack> carried, Item item) {
        return carried.stream().filter(stack -> stack.is(item)).mapToInt(ItemStack::getCount).sum();
    }

    /** «stripped_oak_log»: an axe of his, the logs of that species chopped (the wood block made, the bamboo block crafted), then strip_log. */
    private Plan stripped(ResourceLocation id, Item item, Item grown, int count) {
        int missing = count - carried(carried, item);
        if (missing <= 0) return new Plan(List.of(), null);
        if (!strip(id.toString(), grown, missing, 0)) return new Plan(List.of(), why == null ? "Не знаю, как добыть «" + name(item) + "»." : why);
        return new Plan(List.copyOf(merged(steps)), null);
    }

    /** The steps that strip {@code count} more: an axe unless he has one, the plain blocks he does not carry, strip_log. */
    private boolean strip(String stripped, Item grown, int count, int depth) {
        boolean axe = carried.stream().anyMatch(stack -> stack.is(ItemTags.AXES)) || steps.stream().anyMatch(step -> step.type().equals("craft_item") && step.item().equals("minecraft:wooden_axe"));
        if (!axe && !need("minecraft:wooden_axe", 1, depth + 1)) return false;
        ResourceLocation plain = BuiltInRegistries.ITEM.getKey(grown);
        // ponytail: the plain blocks are counted as he carries them now, not less what this plan takes of them elsewhere; short of them,
        // strip_log says how many it made and the chain plans the rest again.
        int lacking = count - carried(carried, grown);
        if (lacking > 0 && plainLog(plain.getPath())) addSplit("gather_wood", plain.toString(), lacking, 64);
        else if (lacking > 0 && CompanionWoodKind.of(plain.toString()) != null) {
            Plan wood = namedWood(carried, plain, grown, count);
            if (wood.refused()) return refuse(wood.refusal());
            steps.addAll(wood.steps());
        } else if (lacking > 0 && !produce(plain.toString(), lacking, depth + 1)) return false;
        return addSplit("strip_log", stripped, count, 64);
    }

    /** «birch_wood»: four logs of that species make three. */
    private static Plan namedWood(List<ItemStack> carried, ResourceLocation id, Item item, int count) {
        String path = id.getPath();
        int missing = count - carried(carried, item);
        if (missing <= 0) return new Plan(List.of(), null);
        var log = ResourceLocation.fromNamespaceAndPath(id.getNamespace(), path.replace("_wood", "_log").replace("_hyphae", "_stem"));
        Item logItem = BuiltInRegistries.ITEM.getOptional(log).orElse(null);
        if (logItem == null) return new Plan(List.of(), "Не знаю, как добыть «" + name(item) + "».");
        int logs = ceil(missing, 3) * 4 - carried(carried, logItem);
        List<Step> steps = new ArrayList<>();
        for (int left = logs; left > 0; left -= 64) steps.add(new Step("gather_wood", log.toString(), Math.min(64, left)));
        steps.add(new Step("craft_item", id.toString(), missing));
        return new Plan(List.copyOf(steps), null);
    }

    /** Takes {@code count} of the key from the bag, getting what is missing first. */
    private boolean need(String key, int count, int depth) {
        int have = bag.getOrDefault(key, 0);
        if (have >= count) { bag.put(key, have - count); return true; }
        bag.put(key, 0);
        int missing = count - have;
        if (depth > MAX_DEPTH || !active.add(key)) return refuse("Цепочка для «" + label(key) + "» слишком запутанная.");
        try { return produce(key, missing, depth); } finally { active.remove(key); }
    }

    /** Gets {@code count} of the key into the bag and takes it straight out again (it is used by the caller). */
    private boolean produce(String key, int count, int depth) {
        switch (key) {
            case LOGS -> { return addSplit("gather_wood", "", count, 64); }
            case STONE -> { return addSplit("gather_stone", "", count, 64); }
            case PLANKS -> { return need(LOGS, ceil(count, 4), depth + 1); }               // the craft that needs them makes them
            case "minecraft:stick" -> { return need(PLANKS, ceil(count, 4) * 2, depth + 1); }
            case "minecraft:dirt" -> { return addSplit("gather_dirt", "", count, 64); }
            case "minecraft:sand", "minecraft:red_sand", "minecraft:gravel" -> { return addSplit("gather_loose", key, count, 64); }
            case FLINT -> { return addSplit("gather_loose", key, count, FLINT_STEP); }   // gravel dug (and re-placed) until this much flint drops
            // An empty bucket of his (or one made now) filled from living water (CompanionWaterFill); none to be had in the Nether or the
            // End, or with the game's rule that refills water off: then no bucket is made for it either.
            case "minecraft:water_bucket" -> {
                String refusal = CompanionWaterFill.refusal(level);
                if (refusal != null) return refuse(refusal);
                return need("minecraft:bucket", count, depth + 1) && add("fill_bucket", key, count);
            }
            // Obsidian lying about him is mined where it lies (CompanionObsidian): no lava to cool, so no bucket, no iron and no
            // smelting for one. Else lava about him is cooled with his bucket of water. With neither, his own bucket of lava makes
            // it: poured into a hole he digs, his water over it (the player 19.11: two buckets of lava in the bag, no lava in the
            // world, and the order was refused as if there were nothing to dig — the bag was never asked). A bucket dropped on the
            // ground within his hand is a source just the same: he takes it up when the work starts (CompanionObsidian.begin).
            // One lying further off within his sight and a cell to take it from is walked to and taken up as the work goes
            // (CompanionObsidian.fetchLoose), so the plan counts it too.
            case "minecraft:obsidian" -> {
                String refusal = CompanionObsidian.refusal(level, carried);
                if (refusal != null) return refuse(refusal);
                CompanionReach.Available found = reachable == null ? null : reachable.apply(Items.OBSIDIAN);
                noteSeen(Items.OBSIDIAN, found);
                if (found != null && found.some()) {
                    // Only what the world really gives is promised: a portal frame's ten from one block above him is one (PATH7).
                    int promised = Math.min(count, found.count());
                    // A column or a bridge for it stands on soil he does not carry: the plan digs that soil first.
                    if (found.soil() > 0) addSplit("gather_dirt", "", found.soil(), 64);
                    // A promise that counts on cooled lava or on his own lava bucket needs the water for it in the plan.
                    if (found.water() && !need("minecraft:water_bucket", 1, depth + 1)) return false;
                    return add("mine_obsidian", key, promised);
                }
                // A block of obsidian lies about even where the way search reached none: the work asks the way again (another foot
                // may do, a floor across the gap), and only when no block is there at all is lava looked for — never «ни обсидиана,
                // ни лавы» over a block of obsidian in sight (the owner, 25.11). The promise is what the way reached, or the one
                // block in sight when it reached none; with no way answer asked here, the whole count is promised as before.
                if (grows != null && about(Items.OBSIDIAN)) return add("mine_obsidian", key, found == null ? count : Math.min(count, 1));
                // A bucket of lava or water lying on the ground about him is a source as much as one in his bag: within his hand
                // it is taken up when the work starts (CompanionObsidian.begin), further off within his sight it is walked to and
                // taken up as the work goes (CompanionObsidian.fetchLoose), so the plan counts it too.
                CompanionObsidian.Loose lavaLying = lying(Items.LAVA_BUCKET), waterLying = lying(Items.WATER_BUCKET);
                boolean lavaAbout = grows != null && about(Items.LAVA_BUCKET);
                int buckets = bag.getOrDefault("minecraft:lava_bucket", 0) + lavaLying.reach() + lavaLying.fetch();
                if (grows != null && !lavaAbout && buckets == 0) {
                    // The buckets lie there and no way leads to them: said plainly, never «нечего копать» (the player 20.11:
                    // four buckets at his feet and a line about nothing to dig).
                    if (lavaLying.sight() || waterLying.sight()) return refuse(CompanionObsidian.unreached(lavaLying.sight(), waterLying.sight()));
                    // After the blocks his own buckets made, the old line said there was nothing about to dig over a bag that already
                    // held them (the player 19.11: one of two made, then «Рядом нечего копать: ни обсидиана, ни лавы»).
                    int have = carried(carried, Items.OBSIDIAN);
                    return refuse(have > 0
                            ? "Обсидиана у меня " + have + ", а лавы рядом и в вёдрах больше нет — принеси мне её в ведре."
                            : "Рядом нечего копать: ни обсидиана, ни лавы — отведи меня туда, где они есть.");
                }
                // With no obsidian lying about and no lava to cool, his own buckets are the only source: one bucket of lava makes one
                // block, so no more is promised than they can give (the rest is planned again after, the player 19.11).
                if (grows != null && !lavaAbout) count = Math.min(count, buckets);
                int water = bag.getOrDefault("minecraft:water_bucket", 0) + waterLying.reach() + waterLying.fetch();
                if (water == 0 && !need("minecraft:water_bucket", 1, depth + 1)) return false;
                return add("mine_obsidian", key, count);
            }
            // An empty bucket of his (or one made now) under a cow, a mooshroom or a goat about him (CompanionChores).
            case "minecraft:milk_bucket" -> {
                if (!about(Items.MILK_BUCKET)) { absent.add("коровы, чтобы надоить молока"); return refuse(ABSENT + " коровы, чтобы надоить молока."); }
                return need("minecraft:bucket", count, depth + 1) && add("milk_animal", key, count);
            }
            // A fish about him under open water, scooped alive into a bucket of water of his (or one filled now), one bucket each
            // (CompanionChores). An axolotl or a tadpole under the sky is somebody's: said before anything starts.
            // Lava's own source or powder snow about him into an empty bucket of his (or one made now), filled from the bank (CompanionChores).
            case "minecraft:lava_bucket", "minecraft:powder_snow_bucket" -> {
                Item bucket = BuiltInRegistries.ITEM.get(ResourceLocation.parse(key));
                String what = CompanionChores.pouredName(bucket);
                if (!about(bucket)) { absent.add(what); return refuse(ABSENT + " " + what + "."); }
                return need("minecraft:bucket", count, depth + 1) && add("scoop_block", key, count);
            }
            case "minecraft:axolotl_bucket", "minecraft:tadpole_bucket" -> { return refuse("Аксолотлей и головастиков в ведро не черпаю: под открытым небом они чьи-то, а дикие аксолотли живут в пещерах."); }
            case "minecraft:cod_bucket", "minecraft:salmon_bucket", "minecraft:tropical_fish_bucket", "minecraft:pufferfish_bucket" -> {
                Item bucket = BuiltInRegistries.ITEM.get(ResourceLocation.parse(key));
                String whom = CompanionChores.whom(bucket) + " под открытой водой";
                if (!about(bucket)) { absent.add(whom); return refuse(ABSENT + " " + whom + "."); }
                return need("minecraft:water_bucket", count, depth + 1) && add("scoop_mob", key, count);
            }
            // A full hive about him: three combs to his shears, honey into his bottle (CompanionChores), a campfire of his under it
            // unless one burns there. Shears are made by the whole chain: there is no other way to a comb, as a blow is to wool.
            case "minecraft:honeycomb", "minecraft:honey_bottle" -> {
                Item wanted = BuiltInRegistries.ITEM.get(ResourceLocation.parse(key));
                // ponytail: honey bottles are not poured back out of a honey block he carries; the recipe is there when someone asks.
                if (!about(wanted)) { absent.add("полного улья с костром или местом для него"); return refuse(ABSENT + " полного улья, под которым горит костёр или есть место для него."); }
                if (key.equals("minecraft:honeycomb") ? !hasShears() && !need("minecraft:shears", 1, depth + 1) : !need("minecraft:glass_bottle", count, depth + 1)) return false;
                return (about(Items.CAMPFIRE) || need("minecraft:campfire", 1, depth + 1)) && addSplit("harvest_hive", key, count, 64);
            }
            // Bones he carries are ground as the recipe says; else a composter, the safe way; a skeleton only with nothing here to compost.
            case BONE_MEAL -> {
                if (bag.getOrDefault("minecraft:bone", 0) == 0 && bag.getOrDefault("minecraft:bone_block", 0) == 0) {
                    var saved = save();
                    boolean hadBench = bench;
                    if (composted(count, depth)) return true;
                    restore(saved);
                    bench = hadBench;
                    // The one way left is a bone, and that is a skeleton's: both are named when neither is about.
                    if (!hunted(Items.BONE)) return refuse(ABSENT + " ни цветов для компостера, ни скелета, с которого падает кость.");
                }
            }
            default -> { }
        }
        Item item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(key));
        // A block that makes the item lies about him or is already in his bag: the game's own recipe of one block — a lapis
        // block is nine lapis, an iron block nine ingots — so the block is taken and crafted instead of an ore dug for or a
        // furnace lit (PATH7: «лазурит» beside a lapis block hanging in the air, and «поищу руду» was said instead). The blocks
        // are the one search's answer, never a list of names; what he already carries is made into it without digging.
        Storage storage = storage(item);
        if (storage != null) {
            int blocks = ceil(count, storage.yield());
            int have = carried(carried, storage.block());
            if (have >= 1) {
                if (need(key(storage.block()), Math.min(blocks, have), depth)) return add("craft_item", key(item), count);
            } else if (reachable != null) {
                CompanionReach.Available lying = reachable.apply(storage.block());
                if (lying != null && lying.some()) {
                    if (lying.soil() > 0) addSplit("gather_dirt", "", lying.soil(), 64);
                    if (gather(storage.block(), key(storage.block()), blocks, depth)) return add("craft_item", key(item), count);
                }
            }
        }
        // A stripped log inside a chain (a hanging sign takes six of its species): stripped of logs chopped by name.
        var grown = CompanionChores.unstripped(item);
        if (grown != null) { int lacking = count - carried(carried, item); return lacking <= 0 || strip(key, grown.asItem(), lacking, depth); }
        // Wool of a sheep about him that wears the colour is shorn, with the shears he has: the sheep lives. No shears: as before.
        if (CompanionChores.fleece(item) != null && about(item) && shears(depth)) return addSplit("shear_sheep", key, count, 64);
        // A blow at a shorn sheep gives no wool: where the world about him is known, one is hunted for it only if it wears white wool.
        if (item == Items.WHITE_WOOL && grows != null && !about(item)) { absent.add("овцы с шерстью"); return refuse(ABSENT + " овцы, на которой есть шерсть."); }
        if (CompanionPickable.stone(level, item)) return stone(item, key, count, depth);
        if (viaPortal(item)) return nether(item, count, depth);
        for (CompanionOre.Kind ore : CompanionOre.Kind.values())
            if (ore.drop == item) {
                // No ore of it about, and the block the player asked for is seen but no way reaches it: the refusal names that
                // block's distance, never the ore's name («золотой блок вижу в 21 блоке вверх, но пути нет, а руды рядом нет»).
                // about(item) is the ore's own scan too (CompanionBag's grows): an iron block seen far off is no reason to
                // refuse the ore that lies beside him, and with no ore about the seen block's distance is the refusal.
                if (grows != null && !about(item) && near != null && ordered != null)
                    return refuse("«" + ordered + "» вижу — " + near + ", но пути к нему нет, а руды для него рядом тоже нет.");
                return addSplit("mine_ore", "minecraft:" + ore.key() + "_ore", ceil(count, perOre(ore)), CompanionWork.MAX_ORE);
            }
        CompanionGame.Kind game = animalFor(item);
        if (game != null) return addSplit("hunt_animals", "minecraft:" + game.key, perAnimal(item, count), CompanionWork.MAX_GAME);
        // A furnace makes it (ingots, cooked meat, charcoal, glass, smooth stone): its raw material first.
        String smelted = cheapest(smeltingInputs(item), count, depth);
        // Named by the result ("minecraft:charcoal"): the furnace then takes whichever raw material of it he carries.
        if (smelted != null) return need(smelted, count, depth + 1) && add("smelt_items", BuiltInRegistries.ITEM.getKey(item).toString(), count);
        // A recipe makes it: its ingredients, then the craft.
        if (craft(item, count, depth)) return true;
        // A field grows it: the ripe crops about him are reaped and sown again. None ripe: growing takes a day, he does not wait.
        // With bone meal in his bag the harvest ripens young ones too, if the ripe are too few (CompanionFarming, «meal:»).
        CompanionCrops.Kind crop = CompanionCrops.Kind.yielding(item);
        if (crop != null) {
            if (about(item)) return addSplit("harvest_crops", (carried(carried, Items.BONE_MEAL) > 0 ? CompanionFarming.MEAL : "") + crop.seedId(),
                    ceil(count, crop == CompanionCrops.Kind.CARROT || crop == CompanionCrops.Kind.POTATO ? 2 : 1), CompanionCrops.MAX_HARVEST);
            // Named among what is not about him too: a refusal inside a recipe (bread) is forgotten with the recipe.
            absent.add("спелой грядки, чтобы собрать " + crop.plant + " (могу сделать огород: вырастет — соберу)");
            return refuse(ABSENT + " спелой грядки, чтобы собрать " + crop.plant + ". Могу сделать огород: вырастет — соберу.");
        }
        // Eggs lie where the hens walk: those are picked up. A hen lays in five to ten minutes, and that is not waited for.
        if (item == Items.EGG) {
            if (about(item)) return addSplit("collect_eggs", key, count, 64);
            absent.add("снесённых яиц (куры несутся раз в 5–10 минут)");
            return refuse(ABSENT + " снесённых яиц: куры несутся раз в 5–10 минут.");
        }
        // A block gives it when broken (sugar cane, a flower, clay): found and picked, if one is to be had here.
        // What only shears take (leaves, a vine, a cobweb): his shears, made by the whole chain if he has none, as for a comb.
        // A coral block is mined for the dead one: any pickaxe of his, else a wooden one. Snow gives snowballs to a shovel only: the same.
        // What only Silk Touch gives (a coral, its fan, a live coral block) is picked only with a tool that carries it; none is
        // made for it (silk is an enchantment, not a craft), so the chain refuses before the walk when he carries none.
        // How the world gives it is the one reach answer (CompanionReach): walked to, across, up a column of his soil or from
        // under his feet — and only as much as those blocks really yield (PATH7: a pumpkin hanging ten blocks above).
        CompanionReach.Available found = reachable == null || CompanionLeaves.isLeaf(BuiltInRegistries.ITEM.getKey(item).toString())
                ? null : reachable.apply(item);
        noteSeen(item, found);
        if (found == null ? picked(item) : found.some()) {
            if (silked(item) && !carriesSilk(item)) return refuse("Для «" + name(item) + "» нужен инструмент с «Шёлковым касанием»: в сумке такого нет.");
            if (found != null && found.soil() > 0) {
                // A column for it stands on soil he does not carry: the plan digs that soil first, as a crown's is dug.
                addSplit("gather_dirt", "", found.soil(), 64);
            }
            // The gather takes the order as it is said: what the blocks really bring is counted by the gather itself, which
            // reports how far it got («Собрал 1 из 3»), not by a promise of blocks (a layer of snow brings three snowballs).
            return gather(item, key, count, depth);
        }
        // A monster drops it (string, a bone, gunpowder): fought for, if one is about.
        List<String> prey = CompanionMobDrops.names(level, item);
        // Not with bare hands (in game 12.11: five spiders, one killed, and he was dead): a wooden sword first, unless he carries a blade.
        if (hunted(item)) return (armed() || need("minecraft:wooden_sword", 1, depth + 1)) && addSplit("hunt_drop", key, count, 64);
        // A cod or a salmon none of which swims about him: fished out of the water about him with his rod, one made first unless he
        // has it (CompanionFishing). The water is asked of the rod, as the smoke of a hive is asked of a campfire.
        if ((item == Items.COD || item == Items.SALMON) && about(Items.FISHING_ROD))
            return (bag.getOrDefault(CompanionFishing.ROD, 0) > 0 || steps.stream().anyMatch(step -> step.type().equals("craft_item") && step.item().equals(CompanionFishing.ROD))
                    || need(CompanionFishing.ROD, 1, depth + 1)) && addSplit("fish", key, count, 64);
        if (!CompanionPickable.sources(level, item).isEmpty()) { absent.add(name(item)); return refuse(ABSENT + ", где взять «" + name(item) + "»: отведи меня туда, где это есть."); }
        if (!prey.isEmpty()) { absent.add(name(item) + " (" + String.join(", ", prey) + ")"); return refuse(ABSENT + ", с кого добыть «" + name(item) + "» (" + String.join(", ", prey) + ")."); }
        return refuse("Не знаю, где взять «" + name(item) + "»: копать, охотиться, плавить и крафтить его я не умею" + (why == null ? "." : ". " + why));
    }

    /** A block that makes the item by the game's own recipe: the block and how much of the item one of it makes. */
    private record Storage(Item block, int yield) { }

    /**
     * The block a recipe of one block makes this item of, or null: a storage block of the item's own material — a lapis block
     * for nine lapis, an iron block for nine ingots, a wool block for four string. The game's own shapeless recipe of a single
     * block, never a list of names, and the same table the one search asks (CompanionPickable.storage).
     */
    private Storage storage(Item item) {
        List<CompanionPickable.Source> blocks = CompanionPickable.storage(level, item);
        if (blocks.isEmpty()) return null;
        CompanionPickable.Source source = blocks.getFirst();
        return new Storage(source.block().asItem(), source.yield());
    }

    /** gather_block with the tool the block wants: his shears, pickaxe or shovel, else one made by the whole chain first. */
    private boolean gather(Item item, String key, int count, int depth) {
        return (!CompanionPickable.shorn(level, item) || hasShears() || need("minecraft:shears", 1, depth + 1))
                && (!CompanionPickable.mined(level, item) || hasPickaxe() || need("minecraft:wooden_pickaxe", 1, depth + 1))
                && (!CompanionPickable.shoveled(level, item) || hasShovel() || need("minecraft:wooden_shovel", 1, depth + 1)) && addSplit("gather_block", key, count, 64);
    }

    /**
     * Granite, tuff, cobbled deepslate…: dug where a face of it shows about him, else made of what he carries; never of quartz fetched
     * from the Nether for it (the player 17.11: no player goes there for granite), and none in sight is said.
     */
    private boolean stone(Item item, String key, int count, int depth) {
        // Cobbled deepslate is counted with the family in the bag: what he carries of it is taken off here, as for a stripped log.
        int lacking = key(item).equals(STONE) ? count - carried(carried, item) : count;
        if (lacking <= 0) return true;
        // The pickaxe is no link of the stone's chain (deepslate tiles are four crafts deep): its own chain counts from the top.
        if (picked(item)) return gather(item, key, lacking, 0);
        boolean wasHome = home;
        home = true;
        try {
            if (craft(item, lacking, depth)) return true;
        } finally {
            home = wasHome;
        }
        absent.add(name(item));
        // Short enough to be said whole with the longest name (cobbled deepslate).
        return refuse(ABSENT + " «" + name(item) + "»: отведи меня к склону или в пещеру, где он есть.");
    }

    /**
     * Quartz, netherrack and basalt come from the Nether only, so from the overworld by the portal (what lies about him there is the player's:
     * a portal's surround, a fireplace, never a source, CompanionPicking); in the Nether on the errand they are dug there, and with the player
     * in the Nether it is any gathering.
     */
    private boolean viaPortal(Item item) {
        if (item != Items.QUARTZ && item != Items.NETHERRACK && item != Items.BASALT) return false;
        if (level.dimension() == Level.NETHER) return trip != null && trip.away();
        return level.dimension() == Level.OVERWORLD;
    }

    /** The steps of the Nether trip for the item: a pickaxe made at home first (none can be made there), then the digging itself. */
    private boolean nether(Item item, int count, int depth) {
        boolean away = level.dimension() == Level.NETHER;
        if (home) return false;
        if (!away && (trip == null || trip.portal() == null)) { errandRefusal = CompanionErrand.NO_PORTAL; return refuse(CompanionErrand.NO_PORTAL); }
        if (!away && !trip.chunks()) { errandRefusal = CompanionErrand.CHUNKS_OFF; return refuse(CompanionErrand.CHUNKS_OFF); }
        if (!hasPickaxe()) {
            if (away) return refuse("Кирки нет, а в Незере её не сделать.");
            if (!need("minecraft:wooden_pickaxe", 1, depth + 1)) return false;
        }
        viaNether = true;
        return item == Items.QUARTZ ? addSplit("mine_ore", "minecraft:quartz_ore", ceil(count, perOre(CompanionOre.Kind.QUARTZ)), CompanionWork.MAX_ORE)
                : addSplit("gather_block", key(item), count, 64);
    }

    /** Of the recipes that make it, the cheapest: blue dye of the lapis he carries or the cornflower at hand rather than of a mine. */
    private boolean craft(Item item, int count, int depth) {
        String before = why;
        List<net.minecraft.world.item.crafting.CraftingRecipe> recipes = new ArrayList<>();
        for (var holder : level.getRecipeManager().getAllRecipesFor(RecipeType.CRAFTING)) {
            ItemStack result = holder.value().getResultItem(level.registryAccess());
            if (!result.isEmpty() && result.is(item) && !holder.value().isSpecial()) recipes.add(holder.value());
        }
        net.minecraft.world.item.crafting.CraftingRecipe best = recipes.size() == 1 ? recipes.getFirst() : null;
        int bestCost = Integer.MAX_VALUE;
        if (best == null) for (var recipe : recipes) {
            var saved = save();
            boolean hadBench = bench;
            int start = cost();
            if (craft(recipe, item, count, depth) && cost() - start < bestCost) { bestCost = cost() - start; best = recipe; }
            restore(saved);
            bench = hadBench;
        }
        if (best == null) return false;
        var saved = save();
        boolean hadBench = bench;
        if (craft(best, item, count, depth)) { why = before; return true; }
        restore(saved);
        bench = hadBench;
        return false;
    }

    /** The steps of one recipe; on false the caller puts the plan back as it was. */
    private boolean craft(net.minecraft.world.item.crafting.CraftingRecipe recipe, Item item, int count, int depth) {
        int crafts = ceil(count, recipe.getResultItem(level.registryAccess()).getCount());
        Map<String, Integer> needed = new LinkedHashMap<>();
        for (Ingredient ingredient : recipe.getIngredients()) {
            if (ingredient.isEmpty()) continue;
            String option = cheapest(ingredient, crafts, depth);
            if (option == null) return false;
            needed.merge(option, crafts, Integer::sum);
        }
        // A 3x3 recipe and no bench: one more log for it (craft_item sets one down), or the four planks of it the bag holds over the
        // recipe's own — no tree is cut for a bench the bag makes (BEDCR: planks and wool for a bed, and he went for wood).
        boolean large = recipe instanceof net.minecraft.world.item.crafting.ShapedRecipe shaped ? shaped.getWidth() > 2 || shaped.getHeight() > 2
                : recipe.getIngredients().stream().filter(ingredient -> !ingredient.isEmpty()).count() > 4;
        if (large && !bench) {
            boolean planks = bag.getOrDefault(PLANKS, 0) >= needed.getOrDefault(PLANKS, 0) + 4;
            needed.merge(planks ? PLANKS : LOGS, planks ? 4 : 1, Integer::sum);
        }
        for (var entry : needed.entrySet()) if (!need(entry.getKey(), entry.getValue(), depth + 1)) return false;
        if (large) bench = true;
        return add("craft_item", BuiltInRegistries.ITEM.getKey(item).toString(), count);
    }

    /** Of the items an ingredient takes, the one already carried, else the one with the shortest chain; null if none can be got. */
    private String cheapest(Ingredient ingredient, int count, int depth) {
        if (ingredient == null) return null;
        // A recipe that names one stripped block (a hanging sign) takes no other log: that block, not the family of logs. So with
        // cobbled deepslate (polished deepslate): that stone, not any.
        ItemStack[] named = ingredient.getItems();
        if (named.length == 1 && (CompanionChores.unstripped(named[0].getItem()) != null || CompanionPickable.stone(level, named[0].getItem()))) return cheapest(List.of(BuiltInRegistries.ITEM.getKey(named[0].getItem()).toString()), count, depth);
        List<String> options = new ArrayList<>();
        for (ItemStack option : ingredient.getItems()) { String key = key(option.getItem()); if (!options.contains(key)) options.add(key); }
        return cheapest(options, count, depth);
    }
    private String cheapest(List<String> options, int count, int depth) {
        for (String option : options) if (bag.getOrDefault(option, 0) >= count) return option;
        String best = null;
        int bestCost = Integer.MAX_VALUE;
        // Only six are tried, so what a skill takes straight from the world goes first: white wool among the sixteen a dyeing takes.
        List<String> ordered = options.stream().sorted(java.util.Comparator.comparing((String option) -> !direct(option))).toList();
        for (String option : ordered.subList(0, Math.min(ordered.size(), 6))) {
            var saved = save();
            int before = cost();
            if (need(option, count, depth + 1) && cost() - before < bestCost) { bestCost = cost() - before; best = option; }
            restore(saved);
        }
        return best;
    }

    /** Everything any furnace recipe turns into the item: an iron ingot comes from raw iron as well as from the ore block. */
    private List<String> smeltingInputs(Item item) {
        List<String> options = new ArrayList<>();
        for (var holder : level.getRecipeManager().getAllRecipesFor(RecipeType.SMELTING)) {
            var recipe = holder.value();
            if (!recipe.getResultItem(level.registryAccess()).is(item)) continue;
            for (ItemStack option : recipe.getIngredients().getFirst().getItems()) { String key = key(option.getItem()); if (!options.contains(key)) options.add(key); }
        }
        // What he carries first, then raw materials before blocks (the ore block itself is not what a pickaxe gives).
        options.sort(java.util.Comparator.comparing((String key) -> !key.contains("raw_")));
        return options;
    }

    private boolean picked(Item item) {
        return !CompanionPickable.sources(level, item).isEmpty() && about(item);
    }

    private boolean about(Item item) {
        return grows != null && grown.computeIfAbsent(item, grows::test);
    }

    /** What of the item lies on the ground about him as far as it is his to take; none when the ground is not known. */
    private CompanionObsidian.Loose lying(Item item) {
        return loose == null ? CompanionObsidian.Loose.NONE : loosened.computeIfAbsent(item, loose);
    }

    /**
     * Bone meal of a composter (compost_meal): the plant scrap of his bag (flowers, leaves, the saplings and seeds above his
     * reserve), and where that is not enough on average, the flower about him that fills the most. Scrap only: the food, the
     * harvest and the cane he carries are the player's. A composter of his own unless one stands by. False with nothing to compost.
     */
    private boolean composted(int count, int depth) {
        double scrap = CompanionComposting.scrapLayers(carried);
        // ponytail: the scrap is counted as he carries it now, not less what this plan takes of it elsewhere (a flower for a dye);
        // and a composter left part full by the last try is not known here. Either way the chain plans the rest again.
        if (scrap < LAYERS * count) {
            double missing = LAYERS * count * SPARE - scrap;
            Item best = null;
            int bestPieces = Integer.MAX_VALUE;
            for (Item plant : BuiltInRegistries.ITEM) {
                ItemStack one = new ItemStack(plant);
                // What a hand picks only: no leaves or grass are shorn for the composter.
                if (!CompanionComposting.scrap(one) || CompanionPickable.sources(level, plant).isEmpty() || CompanionPickable.shorn(level, plant)) continue;
                int pieces = (int) Math.ceil(missing / net.minecraft.world.level.block.ComposterBlock.getValue(one));
                if (pieces < bestPieces && picked(plant)) { best = plant; bestPieces = pieces; }
            }
            if (best != null) addSplit("gather_block", key(best), bestPieces, 64);
            // None to pick: the little he carries still goes into a composter that stands by; none is built for it.
            else if (scrap <= 0 || !about(Items.COMPOSTER)) return false;
        }
        // His own composter the work makes itself, of any wood (in game 12.11: planned as a recipe it came to oak slabs among dark
        // oaks, and the craft refused): seven slabs are two logs, a bench for them one more.
        // Planks and slabs he carries make it as well: wood is got only if the bag does not.
        if (!about(Items.COMPOSTER) && bag.getOrDefault("minecraft:composter", 0) == 0 && !CompanionCrafting.plan(level, carried, "minecraft:composter", 1, bench).success()
                && !need(LOGS, bench ? 2 : 3, depth + 1)) return false;
        return addSplit("compost_meal", "scrap", count, 64);
    }

    /** A blade for the fight is his: carried, or made earlier in this plan. */
    private boolean armed() {
        return blade || steps.stream().anyMatch(step -> step.type().equals("craft_item") && step.item().equals("minecraft:wooden_sword"));
    }

    /** Shears for the sheep are his: carried, made earlier in this plan, or made now of two ingots he carries; no mine is dug for them. */
    private boolean shears(int depth) {
        return hasShears() || bag.getOrDefault("minecraft:iron_ingot", 0) >= 2 && need("minecraft:shears", 1, depth + 1);
    }

    private boolean hasShears() {
        return bag.getOrDefault("minecraft:shears", 0) > 0 || steps.stream().anyMatch(step -> step.type().equals("craft_item") && step.item().equals("minecraft:shears"));
    }

    private boolean hasPickaxe() { return hasTool(ItemTags.PICKAXES); }

    private boolean hasShovel() { return hasTool(ItemTags.SHOVELS); }

    /** Whether every block that gives the item gives it only to Silk Touch (a coral, its fan, a live coral block). */
    private boolean silked(Item item) {
        List<CompanionPickable.Source> all = CompanionPickable.sources(level, item);
        return !all.isEmpty() && all.stream().allMatch(CompanionPickable.Source::silk);
    }

    /** Whether he carries a tool with Silk Touch that takes one of the blocks giving the item as it stands (silk is never made). */
    private boolean carriesSilk(Item item) {
        for (ItemStack stack : carried) {
            if (stack.isEmpty() || !his.test(stack) || net.minecraft.world.item.enchantment.EnchantmentHelper.getItemEnchantmentLevel(
                    level.registryAccess().holderOrThrow(net.minecraft.world.item.enchantment.Enchantments.SILK_TOUCH), stack) <= 0) continue;
            for (CompanionPickable.Source source : CompanionPickable.sources(level, item)) {
                var state = source.block().defaultBlockState();
                if (!state.requiresCorrectToolForDrops() || stack.isCorrectToolForDrops(state)) return true;
            }
        }
        return false;
    }

    /** A tool of the kind carried or made earlier in this plan, by the game's tag as elsewhere: a pickaxe of another mod is one too. */
    private boolean hasTool(TagKey<Item> kind) {
        return bag.keySet().stream().anyMatch(id -> bag.get(id) > 0 && tagged(id, kind))
                || steps.stream().anyMatch(step -> step.type().equals("craft_item") && tagged(step.item(), kind));
    }

    private static boolean tagged(String id, TagKey<Item> kind) {
        ResourceLocation key = ResourceLocation.tryParse(id);
        return key != null && BuiltInRegistries.ITEM.getOptional(key).map(item -> new ItemStack(item).is(kind)).orElse(false);
    }

    /** Not alone in the Nether on his errand: what only his player's kill brings does not fall there, and the rest of the plan is made at home. */
    private boolean hunted(Item item) {
        return roams != null && (trip == null || !trip.away()) && !CompanionMobDrops.sources(level, item).isEmpty() && roamed.computeIfAbsent(item, roams::test);
    }

    /** A family, an ore's drop, an animal's, a block's that stands here or the wool of a sheep he has shears for: one of his skills gets it, whatever the bag holds. */
    private boolean direct(String key) {
        if (key.startsWith("#")) return true;
        Item item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(key));
        for (CompanionOre.Kind ore : CompanionOre.Kind.values()) if (ore.drop == item) return true;
        return animalFor(item) != null || picked(item) || hunted(item) || CompanionChores.fleece(item) != null && about(item) && bag.getOrDefault("minecraft:shears", 0) > 0;
    }

    private static CompanionGame.Kind animalFor(Item item) {
        if (item == Items.LEATHER) return CompanionGame.Kind.COW;
        if (item == Items.FEATHER) return CompanionGame.Kind.CHICKEN;
        if (item == Items.RABBIT_HIDE) return CompanionGame.Kind.RABBIT;
        if (new ItemStack(item).is(ItemTags.WOOL)) return item == Items.WHITE_WOOL ? CompanionGame.Kind.SHEEP : null;
        for (CompanionGame.Kind kind : CompanionGame.Kind.values()) if (kind.meat == item) return kind;
        return null;
    }
    /** Animals for that many drops: a sheep gives one wool, a cow one or two beef and about one leather. */
    private static int perAnimal(Item item, int count) {
        return item == Items.BEEF || item == Items.PORKCHOP ? ceil(count, 2) : count;
    }
    private static int perOre(CompanionOre.Kind ore) {
        return switch (ore) {
            case COPPER -> 2;
            case LAPIS, REDSTONE -> 4; // raw drops one block gives without Fortune
            case COAL, IRON, GOLD, DIAMOND, EMERALD, QUARTZ -> 1;
        };
    }

    private boolean add(String type, String item, int count) { steps.add(new Step(type, item, count)); return true; }
    private boolean addSplit(String type, String item, int count, int most) {
        for (int left = count; left > 0; left -= most) steps.add(new Step(type, item, Math.min(most, left)));
        return true;
    }
    private boolean refuse(String reason) {
        if (why != null) return false;
        // A refusal that can name the distance SAW the block: it says «вижу, но не достать: 21 блок вверх и 12 вбок», never
        // «Рядом не вижу» and a distance in one line (the judge read both in one sentence).
        why = near == null || reason.contains(near) ? reason
                : reason.contains(ABSENT) ? "«" + nearItem + "» вижу, но не достать: " + near + "."
                : reason + " Ближайший — " + near + ".";
        return false;
    }

    /**
     * The item's own blocks are about him, yet no way reaches one: its distance is kept for the refusal, so a chain of his
     * skills that names an ore or a log says the real reason instead — «блок вижу в 20 блоках вверх, но пути к нему нет».
     */
    private void noteSeen(Item item, CompanionReach.Available answer) {
        if (near != null || answer == null || answer.some() || whyNot == null) return;
        String distance = whyNot.apply(item);
        if (distance != null && !distance.isBlank()) { near = distance; nearItem = name(item); }
    }
    private int cost() {
        int cost = 0;
        for (Step step : steps) cost += switch (step.type()) { case "craft_item" -> 1; case "smelt_items" -> 2; default -> 3; };
        return cost;
    }
    private record Saved(int steps, Map<String, Integer> bag, String why, boolean viaNether) { }
    private Saved save() { return new Saved(steps.size(), new HashMap<>(bag), why, viaNether); }
    private void restore(Saved saved) {
        while (steps.size() > saved.steps()) steps.removeLast();
        bag.clear(); bag.putAll(saved.bag()); why = saved.why(); viaNether = saved.viaNether();
    }

    /** The same gathering one after another becomes one step: three «gather_wood 1» are «gather_wood 3». */
    private static List<Step> merged(List<Step> steps) {
        List<Step> result = new ArrayList<>();
        for (Step step : steps) {
            Step last = result.isEmpty() ? null : result.getLast();
            boolean gather = step.type().startsWith("gather_");
            if (last != null && gather && last.type().equals(step.type()) && last.item().equals(step.item()) && last.count() + step.count() <= (step.item().equals(FLINT) ? FLINT_STEP : 64))
                result.set(result.size() - 1, new Step(step.type(), step.item(), last.count() + step.count()));
            else result.add(step);
        }
        return result;
    }

    /** A log as it grows: stripped logs and wood blocks are crafted or made with an axe, chopping does not give them. */
    private static boolean plainLog(String path) { return !path.startsWith("stripped_") && (path.endsWith("_log") || path.endsWith("_stem")); }

    /** Wood and crafting stone are families: any log, any planks, any cobblestone-like block serve the same recipes. */
    private static String key(Item item) {
        ItemStack stack = new ItemStack(item);
        if (stack.is(ItemTags.LOGS_THAT_BURN) || stack.is(ItemTags.LOGS)) return LOGS;
        if (stack.is(ItemTags.PLANKS)) return PLANKS;
        if (stack.is(ItemTags.STONE_CRAFTING_MATERIALS) || stack.is(ItemTags.STONE_TOOL_MATERIALS)) return STONE;
        return BuiltInRegistries.ITEM.getKey(item).toString();
    }
    private static String label(String key) {
        return switch (key) { case LOGS -> "брёвна"; case PLANKS -> "доски"; case STONE -> "булыжник"; default -> name(BuiltInRegistries.ITEM.get(ResourceLocation.parse(key))); };
    }
    private static String name(Item item) { return new ItemStack(item).getHoverName().getString(); }
    private static int ceil(int value, int by) { return (value + by - 1) / by; }
}
