package dev.aicompanion.entity;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.ToIntFunction;

/**
 * Milestones of a long goal: conditions checked against {@link CompanionFacts}, each with a short plan of known actions that
 * reaches it. The plan is built only for the next unmet milestone and only from fresh facts; a milestone already met is skipped,
 * so an interruption, a reload or a death never repeats what is done.
 */
public final class CompanionMilestones {
    /** Kinds of gear in the order of what they are better than; netherite only ever counts as "at least diamond". */
    public enum Tier {
        IRON("iron", Items.IRON_INGOT), DIAMOND("diamond", Items.DIAMOND), NETHERITE("netherite", null);
        final String prefix; final Item material;
        Tier(String prefix, Item material) { this.prefix = prefix; this.material = material; }
    }

    public enum Piece {
        PICKAXE("pickaxe", 3, null), SWORD("sword", 2, null), HELMET("helmet", 5, EquipmentSlot.HEAD),
        CHESTPLATE("chestplate", 8, EquipmentSlot.CHEST), LEGGINGS("leggings", 7, EquipmentSlot.LEGS), BOOTS("boots", 4, EquipmentSlot.FEET);
        final String suffix; final int cost; final EquipmentSlot slot;
        Piece(String suffix, int cost, EquipmentSlot slot) { this.suffix = suffix; this.cost = cost; this.slot = slot; }
        Item item(Tier tier) { return BuiltInRegistries.ITEM.get(ResourceLocation.withDefaultNamespace(tier.prefix + "_" + suffix)); }
    }

    /** TRIP, PREY, EYES and DRAGON are the part of the dragon goal made with the player ({@link CompanionAgendaTogether}). */
    public enum Kind { PIECE, MATERIALS, FOOD, STOCK, BOW, PORTAL, TRIP, PREY, EYES, DRAGON, EXPEDITION }

    /** One step of a milestone's plan: an allowlisted action as the plan runner takes it. */
    public record Step(String type, String item, int count, String slot) { }

    static final Set<Item> READY_FOOD = Set.of(Items.COOKED_BEEF, Items.COOKED_PORKCHOP, Items.COOKED_MUTTON, Items.COOKED_CHICKEN,
            Items.COOKED_RABBIT, Items.COOKED_COD, Items.COOKED_SALMON, Items.BREAD, Items.BAKED_POTATO, Items.GOLDEN_CARROT);
    /** The ready food a long goal stocks. */
    static final int FOOD_STOCK = 16;
    static final Set<Item> RAW_MEAT = Set.of(Items.BEEF, Items.PORKCHOP, Items.MUTTON, Items.CHICKEN, Items.RABBIT);
    /**
     * What a step of the mine starts with: below the minimum he tops up to the stock on the surface (supplies are never milestones,
     * they are used up below). Blocks to plug caves with, a bench and sticks for a pickaxe made on the spot belong to the kit.
     */
    static final int TORCHES_STOCK = 64;
    private static final int TORCHES_MIN = 32, TORCHES_NIGHT = 8, TORCHES_WOODLESS = 16, STONE_PICKAXES_MIN = 2, STONE_PICKAXES_STOCK = 6, IRON_SWORD_INGOTS = 2;
    private static final int SEALS_MIN = 16, SEALS_STOCK = 32, STICKS_MIN = 8, STICKS_STOCK = 32, STICKS_PER_PICKAXE = 2;
    /** Food for the mine ({@link CompanionFacts#foodPoints}): four pieces of {@link #READY_FOOD}, the leanest of which (bread, a baked potato) give five points. */
    private static final int READY_FOOD_POINTS = 5, FOOD_POINTS = 4 * READY_FOOD_POINTS;
    /** Ingots beyond the sword's that buy a second iron pickaxe, so that a broken first one does not send him to smelt iron. */
    private static final int SPARE_PICKAXE_INGOTS = 3, BUCKET_INGOTS = 3;
    /** A shield is made of what the bag holds already: six boards and an ingot, with the boards a missing bench and sticks would take kept apart. */
    private static final int SHIELD_PLANKS = 6, BENCH_PLANKS = 4, STICK_PLANKS = 4, PLANKS_PER_LOG = 4, PICKAXE_STONE = 3;
    /**
     * The twelve frames of the End, and the eyes he makes for them: with three to spare for those thrown for the way (the game breaks one throw in
     * five, and the one over the stronghold stays in the ground). Arrows for the dragon, and how many are made at a time: what one lot lacks does not take the others with it.
     */
    static final int FRAMES = 12;
    // In a live End (30.12) an arrow of his took 2.1-2.6 of the dragon's 200 health, misses counted; the crystals take some first.
    private static final int EYES = FRAMES + 3, ARROWS = 96, ARROW_LOT = 16;
    /** Fewer arrows than this are worth another go: about ten go on the crystals, and the other fifty-odd take only some 110-140 of the dragon's 200 at that rate, the blade the rest. */
    static final int ARROWS_ENOUGH = 4 * ARROW_LOT;
    /** Kept with the goal ({@link CompanionAgendaTogether}): the frames counted at the portal that the eyes of the two of them do not fill. */
    static final String FRAMES_LEFT = "frames:";
    /** Swords he goes down with; without one he fights the tunnel's monsters with his pickaxes (a wooden or golden one is no better). */
    private static final Set<Item> MINE_SWORDS = Set.of(Items.STONE_SWORD, Items.IRON_SWORD, Items.DIAMOND_SWORD, Items.NETHERITE_SWORD);

    /**
     * {@code supported}: Oleg does it alone; at the first unmet one that he does not, the goal waits for the player ({@link CompanionAgendaTogether}).
     * {@code done}: made together once and kept with the goal, whatever the facts say now ({@link CompanionPlaybooks.Playbook#reached}).
     * A diamond milestone falls back to iron for the whole goal once diamonds cannot be got.
     */
    public record Milestone(String key, Kind kind, Piece piece, Tier tier, Item item, int count, String label, boolean supported, boolean done) {
        Milestone(String key, Kind kind, Piece piece, Tier tier, Item item, int count, String label, boolean supported) { this(key, kind, piece, tier, item, count, label, supported, false); }

        Milestone met() { return new Milestone(key, kind, piece, tier, item, count, label, supported, true); }

        /** A diamond milestone, the only kind that can fall back to iron. */
        boolean concernsDiamonds(boolean fallback) { return kind == Kind.MATERIALS && effective(tier, fallback) == Tier.DIAMOND; }

        /**
         * The diamonds of this milestone as trips to the mine, under the same key, so the counters of the goal stay with it. Its tier tells it
         * from the mine of find_diamonds: once this one refuses for good the gear is made of iron ({@link CompanionAgendaMine}).
         */
        Milestone mined(CompanionFacts facts, boolean fallback, List<Milestone> all) {
            return new Milestone(key, Kind.EXPEDITION, null, Tier.DIAMOND, Items.DIAMOND, need(facts, fallback, all, true), label(fallback), true);
        }

        /** The iron ingots this unmet milestone is still to be made of; zero for one that takes none or is made already. */
        int iron(CompanionFacts facts, boolean fallback) {
            if (kind == Kind.PIECE) return effective(tier, fallback) == Tier.IRON && carriedAtLeast(facts, piece, Tier.IRON) == 0 ? piece.cost : 0;
            if (kind != Kind.STOCK || facts.carried(item) >= count) return 0;
            return item == Items.FLINT_AND_STEEL ? 1 : item == Items.WATER_BUCKET && facts.carried(Items.BUCKET) == 0 ? BUCKET_INGOTS : 0;
        }

        /**
         * Below his entrance he climbs before this one: a furnace set down in the tunnels would be taken up by the mine with what cooks in it, and
         * cobblestone is not to be had from the deepslate down there; the makings of arrows and the portal's place are up there too. The iron of {@code MATERIALS} is smelted where he stands all the same.
         */
        boolean doneAbove(CompanionFacts facts, boolean fallback) { return kind == Kind.STOCK && item == Items.COBBLESTONE || smeltsRaw(facts, fallback) || kind == Kind.BOW
                // Short of obsidian the portal stage has to get it first, and that may be down here (CompanionLavaTrip); a frame begun, or the player down here too, and it is built here.
                || kind == Kind.PORTAL && facts.carried(Items.OBSIDIAN) >= CompanionPortalBuild.OBSIDIAN && facts.inFrame() == 0 && !facts.playerBelow(); }

        /** Down in his mine, and of this food or cobblestone he has what a mine is gone down to with. */
        boolean rationBelow(CompanionFacts facts) {
            return facts.belowMine() && (kind == Kind.FOOD ? facts.foodPoints() >= FOOD_POINTS
                    : kind == Kind.STOCK && item == Items.COBBLESTONE && facts.carried(held -> CompanionSeal.seals(new ItemStack(held))) >= SEALS_MIN);
        }

        /** The iron of a piece, a bucket or a flint and steel is in the bag only as ore. */
        private boolean smeltsRaw(CompanionFacts facts, boolean fallback) {
            int cost = iron(facts, fallback), ingots = facts.carried(Items.IRON_INGOT);
            return ingots < cost && ingots + facts.carried(Items.RAW_IRON) >= cost;
        }

        public String label(boolean fallback) {
            return switch (kind) {
                case PIECE -> (piece.slot == null ? "" : "надеть ") + "«" + CompanionWork.itemName(piece.item(effective(tier, fallback))) + "»";
                case MATERIALS -> "материал на снаряжение: «" + CompanionWork.itemName(effective(tier, fallback).material) + "»";
                case FOOD, STOCK, BOW, PORTAL, TRIP, PREY, EYES, DRAGON, EXPEDITION -> label;
            };
        }

        public boolean satisfied(CompanionFacts facts, boolean fallback, List<Milestone> all) {
            return done || switch (kind) {
                case PIECE -> piece.slot == null ? carriedAtLeast(facts, piece, effective(tier, fallback)) > 0
                        : atLeast(piece, effective(tier, fallback)).contains(facts.worn(piece.slot));
                case MATERIALS -> facts.carried(effective(tier, fallback).material) >= need(facts, fallback, all, true);
                case FOOD -> facts.carried(READY_FOOD::contains) >= count;
                case EXPEDITION -> facts.carried(item) >= count;
                // The obsidian of a portal that stands near went into it: it is not got again for a second one.
                case STOCK -> facts.carried(item) >= count || item == Items.OBSIDIAN && (facts.carried(item) + facts.inFrame() >= count || facts.portal())
                        // Nor is the flint and steel that lights it; preparing for the Nether alone still asks for one, whatever rods he has.
                        || (item == Items.OBSIDIAN || item == Items.FLINT_AND_STEEL && all.stream().anyMatch(other -> other.kind == Kind.EYES)) && rodsForFrames(facts, all);
                case BOW -> facts.carried(Items.BOW) > 0 && facts.carried(Items.ARROW) >= count;
                // The Nether is gone to for the rods: with enough of them in the two bags neither it nor its portal is needed.
                case PORTAL -> facts.portal() || rodsForFrames(facts, all);
                // The spare is no reason to go: the Nether, its portal and the obsidian for it are asked for the frames only.
                case TRIP -> item != null && CompanionMilestones.toGet(facts, item, Math.min(count > 0 ? count : EYES, FRAMES)) == 0;
                case PREY -> toGet(facts) == 0;
                case EYES -> facts.ours(Items.ENDER_EYE) >= count;
                case DRAGON -> facts.dragonDead();
            };
        }

        /** Rods or pearls still to be got for the eyes this milestone of the way to them is counted for ({@link #wanting}). */
        int toGet(CompanionFacts facts) { return CompanionMilestones.toGet(facts, item, count > 0 ? count : EYES); }

        /** The eyes, and what is got for them, counted for {@code eyes}; any other milestone as it is. */
        Milestone wanting(int eyes) {
            if (kind != Kind.EYES && kind != Kind.PREY && (kind != Kind.TRIP || item == null)) return this;
            String text = kind == Kind.EYES ? amount(eyes, "очей Края", "очи Края")
                    : kind == Kind.TRIP ? label
                    : item == Items.BLAZE_ROD ? amount((eyes + 1) / 2, "огненных стержней", "огненные стержни") : amount(eyes, "жемчужин Края", "жемчуг Края");
            return new Milestone(key, kind, piece, tier, item, eyes, text, supported, done);
        }

        /**
         * What a step toward this milestone can change, compared with equals: a run that ended with the same list moved nothing,
         * one that ended with another list made progress even if the milestone is not met yet.
         */
        public List<Integer> progress(CompanionFacts facts, boolean fallback, List<Milestone> all) {
            List<Integer> signature = new ArrayList<>();
            signature.add(satisfied(facts, fallback, all) ? 1 : 0);
            Tier tier = effective(this.tier, fallback);
            switch (kind) {
                case PIECE -> {
                    signature.add(carriedAtLeast(facts, piece, tier));
                    signature.add(materialCount(facts, tier));
                    if (tier == Tier.IRON) signature.add(facts.carried(Items.RAW_IRON));
                }
                case MATERIALS -> {
                    signature.add(materialCount(facts, tier));
                    if (tier == Tier.IRON) signature.add(facts.carried(Items.RAW_IRON));
                }
                case FOOD -> {
                    signature.add(facts.carried(READY_FOOD::contains));
                    signature.add(facts.carried(RAW_MEAT::contains));
                }
                case STOCK -> signature.add(facts.carried(item));
                case EXPEDITION -> { signature.add(facts.carried(item)); signature.add(facts.mineOpened()); }
                case PORTAL -> signature.add(facts.carried(Items.OBSIDIAN));
                case BOW -> { for (Item part : List.of(Items.BOW, Items.ARROW, Items.STRING, Items.FEATHER, Items.FLINT)) signature.add(facts.carried(part)); }
                case PREY -> signature.add(facts.carried(item));
                case EYES -> signature.add(facts.carried(Items.ENDER_EYE));
                case TRIP, DRAGON -> { }
            }
            return signature;
        }

        /** What of the bag counts toward this milestone, for a haul home to leave with him; the material of pieces adds up. */
        void counts(CompanionFacts facts, boolean fallback, Map<Item, Integer> into) {
            java.util.function.BiConsumer<Item, Integer> least = (wanted, n) -> into.merge(wanted, n, Math::max);
            switch (kind) {
                case PIECE -> {
                    Tier tier = effective(this.tier, fallback);
                    if (satisfied(facts, fallback, List.of()) || carriedAtLeast(facts, piece, tier) > 0) return;
                    into.merge(tier.material, piece.cost, Integer::sum);
                    if (tier == Tier.IRON) into.merge(Items.RAW_IRON, piece.cost, Integer::sum);
                    if (piece.slot == null) least.accept(Items.STICK, STICKS_MIN);
                }
                case STOCK -> least.accept(item, count);
                case EXPEDITION -> { least.accept(item, count); least.accept(Items.TORCH, TORCHES_MIN); least.accept(Items.STICK, STICKS_MIN); }
                case BOW -> {
                    least.accept(Items.ARROW, ARROWS);
                    if (satisfied(facts, fallback, List.of())) return;
                    least.accept(Items.STRING, 3); least.accept(Items.FLINT, ARROWS / 4); least.accept(Items.FEATHER, ARROWS / 4); least.accept(Items.STICK, ARROWS / 4);
                    least.accept(Items.GRAVEL, 64); // flint comes of it, placed and broken again
                }
                case PORTAL -> { least.accept(Items.OBSIDIAN, 10); least.accept(Items.BUCKET, 1); }
                case EYES -> {
                    for (Item part : List.of(Items.ENDER_EYE, Items.ENDER_PEARL, Items.BLAZE_POWDER)) least.accept(part, count);
                    least.accept(Items.BLAZE_ROD, count / 2);
                    // Every eye he has: the throws on the way to the stronghold break some.
                    least.accept(Items.ENDER_EYE, Integer.MAX_VALUE);
                }
                case MATERIALS, FOOD, TRIP, PREY, DRAGON -> { }
            }
        }

        /** The plugs of a mine kept beside {@link #counts}: any stone of theirs does, short of them the expedition digs for more. */
        int plugs() { return kind == Kind.EXPEDITION ? SEALS_MIN : 0; }

        /** Whether a batch of his own that cooks {@code output} is what this milestone waits for: it is not made again meanwhile. */
        public boolean dependsOn(Item output, CompanionFacts facts, boolean fallback) {
            return switch (kind) {
                case PIECE -> carriedAtLeast(facts, piece, effective(tier, fallback)) == 0 && output == effective(tier, fallback).material;
                case MATERIALS -> output == effective(tier, fallback).material;
                case FOOD -> READY_FOOD.contains(output);
                case STOCK -> output == item || output == Items.IRON_INGOT && iron(facts, fallback) > 0;
                case EXPEDITION -> READY_FOOD.contains(output) && facts.foodPoints() < FOOD_POINTS;
                case PORTAL -> false;
                case BOW, TRIP, PREY, EYES, DRAGON -> false;
            };
        }

        /** The torches of the kit wait for {@code output}: charcoal of his own in a furnace, and what he carries does not make the least of them. */
        boolean torchesFrom(Item output, CompanionFacts facts) { return torchesShort(output, facts, TORCHES_MIN); }

        /** Down in the mine the torches are all but out and {@code output} makes more: short of the first steps' worth, not of a full kit. */
        boolean torchesOut(Item output, CompanionFacts facts) { return torchesShort(output, facts, TORCHES_NIGHT); }

        private boolean torchesShort(Item output, CompanionFacts facts, int wanted) {
            return kind == Kind.EXPEDITION && (output == Items.CHARCOAL || output == Items.COAL)
                    && facts.carried(Items.TORCH) + 4L * (facts.carried(Items.COAL) + facts.carried(Items.CHARCOAL)) < wanted;
        }

        private static int materialCount(CompanionFacts facts, Tier tier) {
            return tier.material == null ? 0 : facts.carried(tier.material);
        }

        /** The steps from here, for the facts as they are now; empty for a milestone he has no skill for. */
        public List<Step> method(CompanionFacts facts, boolean fallback, List<Milestone> all) {
            Tier tier = effective(this.tier, fallback);
            return switch (kind) {
                case PIECE -> {
                    Item wanted = piece.item(tier);
                    if (piece.slot == null) yield List.of(obtain(wanted, 1));
                    Item carried = bestCarried(facts, piece, tier);
                    yield carried != null ? List.of(equip(carried)) : List.of(obtain(wanted, 1), equip(wanted));
                }
                case MATERIALS -> List.of(obtain(tier.material, need(facts, fallback, all, true)));
                case FOOD -> foodSteps(facts, count - facts.carried(READY_FOOD::contains));
                case EXPEDITION -> {
                    // Below the entrance only the sword is made up (after a death he comes back to his things down there and must not
                    // go on bare-handed); the rest of the kit waits, the way up is for a retreat or a pickaxe he cannot make there.
                    // A trip for the iron of his first iron pickaxe: the iron he already has is for it, not for a sword or a shield of the kit.
                    boolean keepIron = item == Items.RAW_IRON && facts.carried(Items.IRON_PICKAXE) + facts.carried(Items.DIAMOND_PICKAXE)
                            + facts.carried(Items.NETHERITE_PICKAXE) == 0;
                    List<Step> steps = facts.inMine() ? swordSteps(facts, keepIron) : supplySteps(facts, keepIron);
                    if (facts.inMine()) steps.addAll(shieldSteps(facts, false));
                    steps.add(digStep(facts));
                    yield steps;
                }
                // Obsidian wants a diamond pickaxe: with the diamonds for one in the bag it is made for this, whatever the rest is made of (191, 34).
                // What stands in his unfinished frame is not got again.
                case STOCK -> !supported ? List.of() : item == Items.OBSIDIAN && facts.carried(Items.DIAMOND) >= Piece.PICKAXE.cost
                        && facts.carried(Items.DIAMOND_PICKAXE) + facts.carried(Items.NETHERITE_PICKAXE) == 0
                        ? List.of(obtain(Items.DIAMOND_PICKAXE, 1), obtain(item, count - facts.inFrame()))
                        : List.of(obtain(item, item == Items.OBSIDIAN ? count - facts.inFrame() : count));
                // Short of obsidian or of a flint and steel, the step gets them first (CompanionPlanRunner).
                case PORTAL -> List.of(new Step("build_portal", "", 1, "auto"));
                case BOW -> bowSteps(facts);
                // Only what is in his sight now; who it is hunted from is looked for together.
                case PREY -> facts.prey(item) ? List.of(new Step("hunt_drop", BuiltInRegistries.ITEM.getKey(item).toString(), toGet(facts), "auto")) : List.of();
                case EYES -> { int made = eyesToMake(facts); yield made == 0 ? List.of() : List.of(obtain(Items.ENDER_EYE, facts.carried(Items.ENDER_EYE) + made)); }
                case TRIP, DRAGON -> List.of();
            };
        }

        /** For the materials milestone: the bag holds the material of every piece still missing at once, the pickaxe's lot and the rest. */
        boolean coversAll(CompanionFacts facts, List<Milestone> all) { return facts.carried(tier.material) >= need(facts, false, all, false); }

        private List<Step> bowSteps(CompanionFacts facts) {
            List<Step> steps = new ArrayList<>();
            if (facts.carried(Items.BOW) == 0) steps.add(obtain(Items.BOW, 1));
            for (int lot = facts.carried(Items.ARROW) / ARROW_LOT * ARROW_LOT + ARROW_LOT; lot <= count; lot += ARROW_LOT) steps.add(obtain(Items.ARROW, lot));
            return steps;
        }

        /** Of the eyes still to be made, those his own bag makes: the player's pearls and rods are his to give. */
        private int eyesToMake(CompanionFacts facts) {
            return Math.clamp(Math.min(facts.carried(Items.ENDER_PEARL), facts.carried(Items.BLAZE_POWDER) + 2 * facts.carried(Items.BLAZE_ROD)), 0, Math.max(0, count - facts.ours(Items.ENDER_EYE)));
        }

        /**
         * Food always, and below the least is two stone pickaxes' worth, carried or makeable: a bench (or its wood), two sticks and three stone each (the stock of {@link #STICKS_MIN} is only a top-up target).
         * What is already made needs neither sticks nor a bench: a bag of made pickaxes was held back for sticks (runs of 07.11); a pickaxe is made below only with them (seed 7, retreat and void-5).
         */
        public boolean kitMinimum(CompanionFacts facts) {
            if (facts.inMine()) return true;
            int need = Math.max(0, STONE_PICKAXES_MIN - facts.carried(Items.STONE_PICKAXE));
            boolean bench = facts.carried(Items.CRAFTING_TABLE) > 0 || facts.carried(held -> new ItemStack(held).is(ItemTags.PLANKS)) >= BENCH_PLANKS
                    || facts.carried(held -> new ItemStack(held).is(ItemTags.LOGS)) >= 1;
            boolean makeable = bench && facts.carried(Items.STICK) >= STICKS_PER_PICKAXE * need
                    && facts.carried(held -> new ItemStack(held).is(ItemTags.STONE_TOOL_MATERIALS)) >= PICKAXE_STONE;
            return facts.foodPoints() >= FOOD_POINTS && (need == 0 || makeable);
        }

        /**
         * With no tree for sticks: food and torches for the whole trip, as none are made below without sticks; the rock is then dug with a pickaxe
         * that is no stone one ({@link CompanionExpeditionDig#hasRockTool}).
         */
        boolean woodlessKit(CompanionFacts facts) {
            return kind == Kind.EXPEDITION && facts.foodPoints() >= FOOD_POINTS && facts.carried(Items.TORCH) >= TORCHES_WOODLESS;
        }

        /** Food is what the kit lacks above the ground: a top-up that found no game waits and tries again, like a hurt goal that cannot eat. */
        public boolean foodShort(CompanionFacts facts) {
            return !facts.inMine() && facts.foodPoints() < FOOD_POINTS;
        }

        /**
         * The least he goes down with at dusk: the minimum of the kit and torches for the first steps; the rest of the top-up waits for the day, and the night is spent below.
         * The sticks are those of the pickaxes still missing up to one more than the minimum's: the tunnels below stop at the last pickaxe, and that one is for the way up.
         */
        public boolean nightKit(CompanionFacts facts) {
            return kitMinimum(facts) && facts.carried(Items.TORCH) >= TORCHES_NIGHT
                    && (facts.inMine() || facts.carried(Items.STICK) >= STICKS_PER_PICKAXE * Math.max(0, STONE_PICKAXES_MIN + 1 - facts.carried(Items.STONE_PICKAXE)));
        }

        private Step digStep(CompanionFacts facts) {
            return new Step("dig_for_diamonds", "", Math.clamp(count - facts.carried(item), 1, CompanionPlaybooks.DIAMONDS_MAX), "auto");
        }

        /**
         * The night's short plan: only what the bag makes in seconds (torches from its coal, within the sticks of the pickaxes kept apart), then the mine;
         * nothing that leaves the surface at night.
         */
        public List<Step> nightSteps(CompanionFacts facts) {
            int torches = facts.carried(Items.TORCH);
            int spareSticks = facts.carried(Items.STICK) - STICKS_PER_PICKAXE * (STONE_PICKAXES_MIN + 1);
            int target = (int) Math.min(TORCHES_MIN, torches + Math.min(4L * facts.carried(Items.COAL), 4L * Math.max(0, spareSticks)));
            if (torches >= TORCHES_MIN || target <= torches) return List.of(digStep(facts));
            return List.of(obtain(Items.TORCH, target), digStep(facts));
        }

        private List<Step> supplySteps(CompanionFacts facts, boolean keepIron) {
            List<Step> steps = new ArrayList<>();
            // The coal he carries is made into torches first: a trip for ore to reach the full stock may find none, and then the bag's coal must still be enough.
            int sticksLeft = facts.carried(Items.STICK);
            boolean stockShort = false;
            int stockSticks = 0;
            // A trip for iron cooks before it makes torches (CompanionAgendaWaits.foodFirst): one coal is left to cook the meat on.
            int coal = Math.max(0, facts.carried(Items.COAL) - (item == Items.RAW_IRON && facts.foodPoints() < FOOD_POINTS ? 1 : 0));
            if (facts.carried(Items.TORCH) < TORCHES_STOCK) {
                int torches = (int) Math.clamp(facts.carried(Items.TORCH) + 4L * coal, TORCHES_MIN, TORCHES_STOCK);
                stockShort = torches < TORCHES_STOCK;
                if (torches > facts.carried(Items.TORCH)) steps.add(obtain(Items.TORCH, torches));
                // Only the coal in the bag turns into torches here: a torch the plan cannot make takes no stick.
                int made = (int) Math.min(torches - facts.carried(Items.TORCH), 4L * coal);
                sticksLeft -= (made + 3) / 4;
                stockSticks = (TORCHES_STOCK - torches + 3) / 4;
            }
            if (facts.carried(Items.STONE_PICKAXE) < STONE_PICKAXES_MIN) {
                // With no coal the torches are made of charcoal, which takes all the wood there is: the pickaxes come first (seed 20261031, 30.12: one board short of the second one).
                boolean charcoal = facts.carried(Items.COAL) + facts.carried(Items.CHARCOAL) == 0;
                steps.add(charcoal ? 0 : steps.size(), obtain(Items.STONE_PICKAXE, STONE_PICKAXES_STOCK));
                sticksLeft -= STICKS_PER_PICKAXE * (STONE_PICKAXES_STOCK - facts.carried(Items.STONE_PICKAXE));
            }
            steps.addAll(swordSteps(facts, keepIron));
            if (sparePickaxe(facts)) steps.add(obtain(Items.IRON_PICKAXE, 2));
            if (facts.carried(Items.CRAFTING_TABLE) == 0) steps.add(obtain(Items.CRAFTING_TABLE, 1));
            // The torches and the pickaxes made above take their sticks first, the full stock of torches too (seed 314159: it took the last eight, and the
            // pickaxes ran out at the diamonds' depth): what is left must still be enough for a pickaxe made below.
            boolean stockTorches = stockShort && facts.coalInSight();
            if (stockTorches) sticksLeft -= stockSticks;
            if (sticksLeft < STICKS_MIN) steps.add(obtain(Items.STICK, STICKS_STOCK));
            if (facts.carried(held -> CompanionSeal.seals(new ItemStack(held))) < SEALS_MIN) steps.add(obtain(Items.COBBLESTONE, SEALS_STOCK));
            if (facts.foodPoints() < FOOD_POINTS) steps.addAll(foodSteps(facts, Math.ceilDiv(FOOD_POINTS - facts.foodPoints(), READY_FOOD_POINTS)));
            // The full stock last, and only for coal in sight: coal fetched from afar may not be found, and a failed step must not take the rest of the kit with it.
            if (stockTorches) steps.add(obtain(Items.TORCH, TORCHES_STOCK));
            steps.addAll(shieldSteps(facts, !keepIron));
            return steps;
        }

        private static List<Step> swordSteps(CompanionFacts facts, boolean keepIron) {
            List<Step> steps = new ArrayList<>();
            if (facts.carried(MINE_SWORDS::contains) == 0)
                steps.add(obtain(!keepIron && facts.carried(Items.IRON_INGOT) >= IRON_SWORD_INGOTS ? Items.IRON_SWORD : Items.STONE_SWORD, 1));
            return steps;
        }

        /**
         * A shield in the left hand against a creeper's blast. Optional: it is made from iron and boards he carries (a spare ingot, or raw iron
         * with a furnace in the bag); a bag without them goes down as it is. One carried is only put on. Iron for it that lies in the open
         * near him is fetched by a run of its own ({@link #shieldTrekSteps}), before the kit.
         */
        private static List<Step> shieldSteps(CompanionFacts facts, boolean mayMake) {
            List<Step> steps = new ArrayList<>();
            if (facts.worn(EquipmentSlot.OFFHAND) == Items.SHIELD) return steps;
            if (facts.carried(Items.SHIELD) == 0) {
                if (!mayMake || !shieldAffordable(facts)) return steps;
                steps.add(obtain(Items.SHIELD, 1));
            }
            steps.add(equip(Items.SHIELD, "offhand"));
            return steps;
        }

        /**
         * The run that makes a shield with iron fetched for it, before the kit so that a step of the kit that fails cannot spend the only trip:
         * none in the bag to spare, some in the open near him, and the goal has not gone out for it before (a shield broken or lost later is
         * made again only from what he carries). Its ore comes after the pickaxe's and the sword's iron: both are made before the mine.
         */
        public static List<Step> shieldTrekSteps(CompanionFacts facts) {
            boolean trek = !facts.belowMine() && !facts.shieldTrekSpent() && facts.carried(Items.SHIELD) == 0 && facts.worn(EquipmentSlot.OFFHAND) != Items.SHIELD
                    && !shieldIron(facts) && facts.ironInSight();
            return trek ? List.of(obtain(Items.SHIELD, 1), equip(Items.SHIELD, "offhand")) : List.of();
        }

        /** A shield for the blazes of the Nether: of iron he has or sees near, the wood is got for it. By then all else of iron is made. */
        static List<Step> netherShieldSteps(CompanionFacts facts) {
            boolean iron = facts.carried(Items.IRON_INGOT) + facts.carried(Items.RAW_IRON) > 0 || facts.ironInSight();
            return facts.carried(Items.SHIELD) > 0 || facts.worn(EquipmentSlot.OFFHAND) == Items.SHIELD || !iron ? List.of()
                    : List.of(obtain(Items.SHIELD, 1), equip(Items.SHIELD, "offhand"));
        }

        private static boolean shieldAffordable(CompanionFacts facts) {
            int wood = facts.carried(held -> new ItemStack(held).is(ItemTags.PLANKS)) + PLANKS_PER_LOG * facts.carried(held -> new ItemStack(held).is(ItemTags.LOGS));
            int kept = (facts.carried(Items.CRAFTING_TABLE) == 0 ? BENCH_PLANKS : 0) + (facts.carried(Items.STICK) < STICKS_MIN ? STICK_PLANKS : 0);
            return shieldIron(facts) && wood >= SHIELD_PLANKS + kept;
        }

        private static int ingotsAfterSword(CompanionFacts facts) {
            int ingots = facts.carried(Items.IRON_INGOT);
            return facts.carried(MINE_SWORDS::contains) == 0 && ingots >= IRON_SWORD_INGOTS ? ingots - IRON_SWORD_INGOTS : ingots;
        }

        /** A second iron pickaxe is made from the ingots left after the sword, ahead of the shield. */
        private static boolean sparePickaxe(CompanionFacts facts) {
            return facts.carried(Items.IRON_PICKAXE) == 1 && ingotsAfterSword(facts) >= SPARE_PICKAXE_INGOTS;
        }

        private static boolean shieldIron(CompanionFacts facts) {
            // The sword he is yet to make takes its ingots first, then the spare pickaxe; the pickaxe is made before the mine.
            int ingots = ingotsAfterSword(facts) - (sparePickaxe(facts) ? SPARE_PICKAXE_INGOTS : 0);
            return ingots >= 1 || facts.carried(Items.RAW_IRON) >= 1 && facts.carried(Items.FURNACE) >= 1;
        }

        private static List<Step> foodSteps(CompanionFacts facts, int missing) {
            int raw = facts.carried(RAW_MEAT::contains);
            Step cook = new Step("smelt_items", CompanionGame.ANY_MEAT, CompanionWork.WHOLE_STOCK, "auto");
            return raw >= missing ? List.of(cook)
                    : List.of(new Step("hunt_animals", "food", Math.min(CompanionWork.MAX_GAME, missing - raw), "auto"), cook);
        }

        /**
         * Material for the pieces of this tier that are neither met nor carried: a carried helmet only needs putting on. Diamonds come in two
         * lots ({@code pickaxeFirst}), the pickaxe's first: it is made as soon as they are there, whatever becomes of the rest (and the obsidian needs it).
         */
        private int need(CompanionFacts facts, boolean fallback, List<Milestone> all, boolean pickaxeFirst) {
            Tier tier = effective(this.tier, fallback);
            int need = 0;
            for (Milestone other : all)
                if (other.kind == Kind.PIECE && other.tier == this.tier && !other.satisfied(facts, fallback, all)
                        && carriedAtLeast(facts, other.piece, tier) == 0) {
                    if (pickaxeFirst && tier == Tier.DIAMOND && other.piece == Piece.PICKAXE) return other.piece.cost;
                    need += other.piece.cost;
                }
            return need;
        }
    }

    static Milestone piece(Piece piece, Tier tier) {
        return new Milestone("piece:" + tier.prefix + ":" + piece.suffix, Kind.PIECE, piece, tier, piece.item(tier), 1, "", true);
    }

    static Milestone materials(Tier tier) {
        return new Milestone("materials:" + tier.prefix, Kind.MATERIALS, null, tier, tier.material, 0, "", true);
    }

    /** Ready food still wanted: by the count of the food stage itself, at any other stage by the mine's points (zero or less: enough). */
    static int portionsShort(Milestone stage, CompanionFacts facts) {
        if (stage != null && stage.kind() == Kind.FOOD) return stage.count() - facts.carried(READY_FOOD::contains);
        return Math.ceilDiv(FOOD_POINTS - facts.foodPoints(), READY_FOOD_POINTS);
    }

    static Milestone food(int count) {
        return new Milestone("food", Kind.FOOD, null, null, null, count, "запас готовой еды: " + count, true);
    }

    static Milestone stock(Item item, int count, String label, boolean supported) {
        return new Milestone("stock:" + BuiltInRegistries.ITEM.getKey(item).getPath(), Kind.STOCK, null, null, item, count, label, supported);
    }

    /** The mine: done when the bag holds {@code count} diamonds; each step of it is bounded, the goal repeats the step. */
    static Milestone expedition(int count) {
        return new Milestone("expedition:diamond", Kind.EXPEDITION, null, null, Items.DIAMOND, count, "добыть алмазы: " + count, true);
    }

    /** A lit Nether portal near the player, built by him with what he carries (CompanionPortalBuild) or found standing. */
    static Milestone portal(String label) {
        return new Milestone("portal", Kind.PORTAL, null, null, null, 0, label, true);
    }

    static Milestone bow() {
        return new Milestone("bow", Kind.BOW, null, null, null, ARROWS, "лук и " + ARROWS + " стрел", true);
    }

    /** A place he comes to only with the player; {@code prey}: what it is gone to for, null for a place that nothing in the bag stands in for. */
    static Milestone trip(String name, Item prey, String label) {
        return new Milestone("trip:" + name, Kind.TRIP, null, null, prey, 0, label, false);
    }

    static Milestone prey(Item item) {
        return new Milestone("prey:" + BuiltInRegistries.ITEM.getKey(item).getPath(), Kind.PREY, null, null, item, 0, "", false).wanting(EYES);
    }

    static Milestone eyes() {
        return new Milestone("eyes", Kind.EYES, null, null, Items.ENDER_EYE, 0, "", false).wanting(EYES);
    }

    /** The eyes the dragon goal is after: those of the frames counted at the portal, no spare once the stronghold is found, else with the spare. */
    static int eyesWanted(Set<String> reached) {
        for (String key : reached) if (key.startsWith(FRAMES_LEFT)) return frames(key);
        return reached.contains("trip:stronghold") || reached.contains("trip:end") ? FRAMES : EYES;
    }

    /** {@link #lacking} for {@code wanted} eyes: those not wanted count as had already. */
    static int toGet(CompanionFacts facts, Item item, int wanted) { return toGet(facts::ours, item, wanted); }

    /** The same by the caller's own count of what they have. */
    static int toGet(ToIntFunction<Item> ours, Item item, int wanted) {
        return lacking(have -> ours.applyAsInt(have) + (have == Items.ENDER_EYE ? EYES - wanted : 0), item);
    }

    private static boolean rodsForFrames(CompanionFacts facts, List<Milestone> all) { return rodsForFrames(facts::ours, all); }

    static boolean rodsForFrames(ToIntFunction<Item> facts, List<Milestone> all) {
        int wanted = all.stream().filter(milestone -> milestone.kind() == Kind.EYES).mapToInt(Milestone::count).findFirst().orElse(FRAMES);
        return toGet(facts, Items.BLAZE_ROD, Math.min(wanted, FRAMES)) == 0;
    }

    /** The count of a saved {@link #FRAMES_LEFT} key, or 0 for any other key or a broken one. */
    static int frames(String key) {
        for (int count = 1; count <= FRAMES; count++) if (key.equals(FRAMES_LEFT + count)) return count;
        return 0;
    }

    private static String amount(int count, String many, String few) { return count < 5 ? few + ": " + count : count + " " + many; }

    /** Rods or pearls still to be got for the eyes: an eye is a pearl and a powder, a rod grinds into two of it, and what is made already counts. */
    static int lacking(CompanionFacts facts, Item item) { return lacking(facts::ours, item); }

    /** The same by the caller's own count of what they have. */
    static int lacking(ToIntFunction<Item> have, Item item) {
        int eyes = EYES - have.applyAsInt(Items.ENDER_EYE);
        int need = item == Items.BLAZE_ROD ? (eyes - have.applyAsInt(Items.BLAZE_POWDER) + 1) / 2 : eyes;
        return Math.max(0, need - have.applyAsInt(item));
    }

    static Milestone dragon() {
        return new Milestone("dragon", Kind.DRAGON, null, null, null, 0, "победить дракона Края", false);
    }

    static Tier effective(Tier tier, boolean fallback) { return fallback && tier == Tier.DIAMOND ? Tier.IRON : tier; }

    /** The piece of this tier or a better one. */
    static List<Item> atLeast(Piece piece, Tier tier) {
        List<Item> items = new ArrayList<>();
        for (Tier better : Tier.values()) if (better.ordinal() >= tier.ordinal()) items.add(piece.item(better));
        return items;
    }

    private static int carriedAtLeast(CompanionFacts facts, Piece piece, Tier tier) {
        return atLeast(piece, tier).stream().mapToInt(facts::carried).sum();
    }

    private static Item bestCarried(CompanionFacts facts, Piece piece, Tier tier) {
        List<Item> items = atLeast(piece, tier);
        for (int i = items.size() - 1; i >= 0; i--) if (facts.carried(items.get(i)) > 0) return items.get(i);
        return null;
    }

    private static Step obtain(Item item, int count) {
        return new Step("obtain_item", BuiltInRegistries.ITEM.getKey(item).toString(), count, "auto");
    }

    private static Step equip(Item item) { return equip(item, "auto"); }

    private static Step equip(Item item, String slot) {
        return new Step("equip_item", BuiltInRegistries.ITEM.getKey(item).toString(), 1, slot);
    }
}
