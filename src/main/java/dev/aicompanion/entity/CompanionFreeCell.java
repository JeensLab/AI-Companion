package dev.aicompanion.entity;

import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorMaterials;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Working on an order with no cell left, he lets go of what he can do without, as a real item on the ground that he does
 * not take back: cobbled deepslate and the mine's rubble over the seal reserve, mob leftovers
 * ({@link CompanionExpeditionDig#SPARE}), a wooden or stone tool when he carries a better one of its kind, iron armor about to
 * break under a better piece he has on (a sound one goes into a chest, {@link CompanionAgendaStow}), stone pickaxes
 * over the mine's stock, seeds and gunpowder, then the Nether's growth, leather and raw meat over the food to be had, and out of the mine
 * small heaps of that rubble too. Cobblestone stays, and so does what the player had him bring or gave him. Never on a deed of his
 * own, nor while a house is being built (#270).
 */
public final class CompanionFreeCell {
    private static final List<String> TOOLS = List.of("_pickaxe", "_axe", "_shovel", "_hoe", "_sword");
    private static final List<String> TIERS = List.of("wooden_", "stone_", "iron_", "diamond_", "netherite_");
    /** Orders of the player's that bring things into the bag. */
    private static final Set<String> BRINGING = Set.of("gather_stone", "gather_dirt", "gather_loose", "gather_block",
            "hunt_drop", "hunt_animals", "take_items", "smelt_items", CompanionBrewing.ACTION, "craft_item", "pick_up");
    private static final String SAVED = "OrderedItems";
    private static final int MATERIAL_KEPT = 64;
    /** What he breaks on a walk through the Nether's forests and nothing is made of on the way. */
    private static final Set<Item> NETHER_GROWTH = Set.of(Items.WARPED_NYLIUM, Items.CRIMSON_NYLIUM, Items.WARPED_ROOTS, Items.CRIMSON_ROOTS,
            Items.NETHER_SPROUTS, Items.WARPED_WART_BLOCK, Items.NETHER_WART_BLOCK, Items.TWISTING_VINES, Items.WEEPING_VINES);
    /** As many as the mine stocks ({@link CompanionMilestones}); those beyond are spare. */
    private static final int STONE_PICKAXES_STOCK = 6;
    /** Sealing blocks that stay with him when small heaps of rubble are let go of above the ground. */
    private static final int BITS_KEPT = CompanionExpeditionDig.SEAL_RESERVE / 2;

    private final CompanionEntity c;
    /** The player's setting; not saved, sent by the client like the others. */
    private boolean on = true;
    /**
     * How many of a kind that may be spare the player had him bring (an order) or gave him (the bag's window, a throw): only
     * what was actually added, and never more than is carried. That many stay.
     */
    private final Map<Item, Integer> marked = new LinkedHashMap<>();
    /** Of {@link #marked}, what a hunt brought: not to be thrown out, but a chest takes it as before. */
    private final Map<Item, Integer> hunted = new LinkedHashMap<>();
    private static final String SAVED_HUNTED = "HuntedItems";
    /** Whether the order noted in {@link #before} is a hunt. */
    private boolean hunting;
    private boolean wasWorking;
    /** What the bag held of each such kind when the order under way was taken; null when none is. */
    private Map<Item, Integer> before;
    private long beforeWork;
    /** The same, from the moment the player opened the bag's window. */
    private Map<Item, Integer> atWindow;
    /** What the bag held before a craft done at once. */
    private Map<Item, Integer> beforeCraft;
    /** The work whose first throw he has spoken of. */
    private long saidFor = Long.MIN_VALUE;
    /** The hunt under way is a step of the goal; it has ended for want of a cell. */
    private boolean goalHunt, huntShut;
    private long freeableAt = Long.MIN_VALUE;
    private boolean freeable;

    CompanionFreeCell(CompanionEntity c) { this.c = c; }

    public static void setOn(CompanionEntity companion, boolean on) {
        companion.freeCell.on = on;
        companion.freeCell.freeableAt = Long.MIN_VALUE;
    }

    boolean on() { return on; }

    /** Whether the bag would be left with less of this kind than the player is owed without this stack. */
    boolean ordered(ItemStack stack) { return carried(stack.getItem()) - stack.getCount() < owed(stack.getItem()); }

    /** Marked, plus what the order still under way has added. Never with the setting off: the mine then spares as it always did. */
    private int owed(Item kind) {
        if (!on) return 0;
        int owed = marked.getOrDefault(kind, 0);
        if (before != null) owed += Math.max(0, carried(kind) - before.getOrDefault(kind, 0));
        return Math.min(owed, carried(kind));
    }

    /** A craft ordered now, outside any work: throws only when it then succeeds, and only as many stacks as that takes. */
    void forOrder(String itemId, int count, boolean tableNearby) {
        if (!c.hasActiveWorkOrder()) {
            saidFor = Long.MIN_VALUE;
            forCraft(itemId, count, tableNearby);
        }
        beforeCraft = held();
    }

    /** False when the craft cannot be made, spare things or not; true when it can, or was not asked about (a roomy bag). */
    boolean forCraft(String itemId, int count, boolean tableNearby) {
        if (!(c.level() instanceof ServerLevel level) || !allowed() || count < 1 || free() > 1) return true;
        ResourceLocation id = itemId == null ? null : ResourceLocation.tryParse(itemId);
        Item target = id == null ? Items.AIR : BuiltInRegistries.ITEM.get(id);
        if (target == Items.AIR) return false;
        List<ItemStack> bag = new ArrayList<>();
        for (ItemStack stack : c.companionInventory) bag.add(stack.copy());
        var plan = CompanionCrafting.plan(level, bag, itemId, count, tableNearby);
        if (plan.success() || plan.shortage()) return plan.success();
        Set<Item> keep = materials(level);
        keep.addAll(CompanionCrafting.chainMaterials(level, target));
        List<Integer> spare = spare(keep);
        var all = planWithout(level, bag, spare, itemId, count, tableNearby);
        // Nothing is thrown for a craft that fails anyway, the bench with nowhere to stand included.
        if (spare.isEmpty() || !all.success() || all.placeTable()
                && c.placement.findPlacementPosition(level, Blocks.CRAFTING_TABLE, c.blockPosition(), pos -> true) == null) return false;
        int fewest = 1, enough = spare.size();
        while (fewest < enough) {
            int half = (fewest + enough) / 2;
            if (planWithout(level, bag, spare.subList(0, half), itemId, count, tableNearby).success()) enough = half;
            else fewest = half + 1;
        }
        toss(level, spare.subList(0, enough));
        return true;
    }

    private static CompanionCrafting.Plan planWithout(ServerLevel level, List<ItemStack> bag, List<Integer> slots, String itemId, int count, boolean tableNearby) {
        List<ItemStack> left = new ArrayList<>(bag);
        for (int slot : slots) left.set(slot, ItemStack.EMPTY);
        return CompanionCrafting.plan(level, left, itemId, count, tableNearby);
    }

    /** Whether one cell could be freed if a block's drops needed it; nothing is thrown. */
    boolean canFree() {
        if (!(c.level() instanceof ServerLevel level) || !allowed()) return false;
        // Asked of every log looked at: the bag is read once a tick.
        if (freeableAt != level.getGameTime()) {
            freeableAt = level.getGameTime();
            freeable = !spare(materials(level)).isEmpty();
        }
        return freeable;
    }

    /** Whether the drops of the block he is about to break fit, after one cell is freed for them if need be. */
    boolean forDrops(List<ItemStack> drops) {
        if (c.canStoreDrops(drops)) return true;
        if (!(c.level() instanceof ServerLevel level) || !allowed()) return false;
        if (CompanionBag.makeRoomByMerging(c, 1) && c.canStoreDrops(drops)) return true;
        Set<Item> keep = materials(level);
        List<Integer> spare = spare(keep);
        // Nothing of what is about to be picked up: it would be one kind thrown for itself.
        spare.removeIf(slot -> drops.stream().anyMatch(drop -> c.getItem(slot).is(drop.getItem())));
        if (spare.isEmpty()) return false;
        toss(level, spare.subList(0, 1));
        return c.canStoreDrops(drops);
    }

    /** The mine's own list ran dry for an ore: one cell of whatever else he can do without, as for any work. */
    boolean oneCell() {
        if (!(c.level() instanceof ServerLevel level) || !allowed()) return false;
        List<Integer> spare = spare(materials(level));
        if (spare.isEmpty()) return false;
        toss(level, spare.subList(0, 1));
        return true;
    }

    /** On a hunt two cells are kept, for the meat and for the hide or feathers. True when something was thrown out now. */
    boolean forGame(CompanionGame.Kind kind) {
        if (!(c.level() instanceof ServerLevel level) || !allowed() || kind != null && c.canStoreDrops(loot(kind).stream().map(ItemStack::new).toList())
                || CompanionBag.makeRoomByMerging(c, 2)) return false;
        List<Integer> thrown = new ArrayList<>();
        int free = free();
        for (int slot : spare(materials(level))) if (free + thrown.size() < 2) thrown.add(slot);
        if (thrown.isEmpty()) CompanionBag.makeRoomByMerging(c, 1);
        else toss(level, thrown);
        return !thrown.isEmpty();
    }

    /**
     * Whether what the next animal of this kind drops has where to go, so that he does not strike one for nothing: on a
     * food run its meat, on any other hunt anything it drops (wool, feathers, a hide). Always with the setting off.
     */
    boolean fits(CompanionGame.Kind kind, boolean food) {
        if (!on || kind == null) return true;
        return (food ? List.of(kind.meat) : loot(kind)).stream().anyMatch(item -> c.canStore(new ItemStack(item)));
    }

    private List<Item> loot(CompanionGame.Kind kind) {
        return switch (kind) {
            case COW -> List.of(kind.meat, Items.LEATHER);
            case PIG -> List.of(kind.meat);
            // A shorn or a dyed one gives another wool; white is what a pasture mostly gives.
            case SHEEP -> List.of(kind.meat, Items.WHITE_WOOL);
            case CHICKEN -> List.of(kind.meat, Items.FEATHER);
            case RABBIT -> List.of(kind.meat, Items.RABBIT_HIDE, Items.RABBIT_FOOT);
        };
    }

    /**
     * An order was given (the player's, or a step of the goal's). For the player's one that brings things, what the bag holds
     * is noted; when its work is over, however it ends, the kinds there is more of are marked.
     */
    void dispatched(boolean goalStep, String action, String item, boolean taken) {
        clamp();
        if (!taken) return;
        if (action.equals("hunt_animals")) { goalHunt = goalStep; huntShut = false; }
        // A hunt for food or for whatever is about brings him his own meat; only game the player named is the player's.
        boolean hunt = action.equals("hunt_animals");
        if (goalStep || !BRINGING.contains(action) || hunt && (CompanionGame.anyKind(item) || CompanionGame.foodRun(item))) return;
        Map<Item, Integer> now = held();
        if (before != null) over(now);
        hunting = hunt;
        before = now;
        beforeWork = c.work.taskId;
        // A craft done at once has no work to wait for: its own product is noted by forOrder.
        if (action.equals("craft_item") && beforeCraft != null) before = beforeCraft;
        beforeCraft = null;
        tick();
    }

    /** Each tick: a work is over, or the order's one. */
    void tick() {
        // Only the order being taken may use it: a goal's craft or a refused one leaves it behind.
        beforeCraft = null;
        boolean working = c.hasActiveWorkOrder();
        if (wasWorking && !working) clamp();
        wasWorking = working;
        if (before == null || working && c.work.taskId == beforeWork) return;
        over(held());
        before = null;
    }

    private void over(Map<Item, Integer> now) {
        mark(before, now);
        if (hunting) now.forEach((kind, count) -> { if (count > before.getOrDefault(kind, 0)) hunted.merge(kind, count - before.getOrDefault(kind, 0), Integer::sum); });
    }

    /** {@link #playersCount} without the loot of a hunt: what stays out of a chest. */
    int broughtCount(Item kind) {
        int hunt = hunted.getOrDefault(kind, 0);
        if (before != null && hunting) hunt += Math.max(0, carried(kind) - before.getOrDefault(kind, 0));
        return Math.max(0, playersCount(kind) - hunt);
    }

    void windowOpened() { if (atWindow == null) atWindow = held(); }

    void windowClosed() {
        if (atWindow == null) return;
        mark(atWindow, held());
        atWindow = null;
        clamp();
    }

    /** The player threw him this and he took it up. */
    void gave(Item kind, int count) { marked.merge(kind, count, Integer::sum); }

    private void mark(Map<Item, Integer> was, Map<Item, Integer> now) {
        now.forEach((kind, count) -> { if (count > was.getOrDefault(kind, 0)) marked.merge(kind, count - was.getOrDefault(kind, 0), Integer::sum); });
    }

    private Map<Item, Integer> held() {
        Map<Item, Integer> held = new HashMap<>();
        // Every kind he carries, not only the spare ones: throwing a named thing out asks about what the player gave (CompanionThrowOut).
        for (Item kind : kinds()) held.put(kind, carried(kind));
        return held;
    }

    /** The goal's own hunt ends for want of a cell: the goal says so at once instead of waiting for game. */
    void noRoomForGame() { if (goalHunt && !c.autonomy().running()) huntShut = true; }

    /** Asked once by the goal at the end of its step; stale if a cell has been freed since. */
    boolean takeHuntShut() {
        boolean was = huntShut;
        huntShut = false;
        return was && free() == 0;
    }

    void save(CompoundTag tag) {
        CompoundTag kept = new CompoundTag();
        // The order still under way is not saved; what it has brought so far is.
        for (Item kind : kinds()) {
            int owed = owed(kind);
            if (owed > 0) kept.putInt(BuiltInRegistries.ITEM.getKey(kind).toString(), owed);
        }
        if (!kept.isEmpty()) tag.put(SAVED, kept);
        CompoundTag game = new CompoundTag();
        for (Item kind : kinds()) {
            int hunt = playersCount(kind) - broughtCount(kind);
            if (hunt > 0) game.putInt(BuiltInRegistries.ITEM.getKey(kind).toString(), hunt);
        }
        if (!game.isEmpty()) tag.put(SAVED_HUNTED, game);
    }

    /** Absent in older saves: nothing marked. */
    void load(CompoundTag tag) {
        before = atWindow = null;
        load(tag.getCompound(SAVED), marked);
        load(tag.getCompound(SAVED_HUNTED), hunted);
    }

    private static void load(CompoundTag kept, Map<Item, Integer> into) {
        into.clear();
        for (String name : kept.getAllKeys()) {
            ResourceLocation id = ResourceLocation.tryParse(name);
            if (id != null && BuiltInRegistries.ITEM.containsKey(id)) into.put(BuiltInRegistries.ITEM.get(id), kept.getInt(name));
        }
    }

    /**
     * What went out of the bag (given, spent) is owed no longer. Asked before anything is picked to be thrown and when an
     * order begins or ends, not every tick.
     */
    void clamp() {
        marked.replaceAll((kind, count) -> Math.min(count, carried(kind)));
        marked.values().removeIf(count -> count <= 0);
        hunted.replaceAll((kind, count) -> Math.min(count, marked.getOrDefault(kind, 0)));
        hunted.values().removeIf(count -> count <= 0);
    }

    private Set<Item> kinds() {
        Set<Item> kinds = new LinkedHashSet<>(marked.keySet());
        for (ItemStack stack : c.companionInventory) if (!stack.isEmpty()) kinds.add(stack.getItem());
        for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND})
            if (!c.getItemBySlot(slot).isEmpty()) kinds.add(c.getItemBySlot(slot).getItem());
        return kinds;
    }

    /** How many of this kind the player had him bring or gave him, whatever the setting says. */
    int playersCount(Item kind) {
        int count = marked.getOrDefault(kind, 0);
        if (before != null) count += Math.max(0, carried(kind) - before.getOrDefault(kind, 0));
        return Math.min(count, carried(kind));
    }

    /** «Выброси всё лишнее» (#271): the slots the rule of the full bag would let go of, asked for now, on or off. */
    List<Integer> spareNow(ServerLevel level) {
        List<Integer> slots = spare(materials(level));
        Map<Item, Integer> left = new HashMap<>();
        slots.removeIf(slot -> {
            ItemStack stack = c.getItem(slot);
            int rest = left.computeIfAbsent(stack.getItem(), this::carried) - stack.getCount();
            if (rest < playersCount(stack.getItem())) return true;
            left.put(stack.getItem(), rest);
            return false;
        });
        return slots;
    }

    /** A wooden or stone tool with a better one of its kind: no gear he needs. */
    boolean spareTool(ItemStack stack) { return outdated(stack); }

    /** Not on a deed of his own, nor while a house goes up: its template wants blocks of the spare kinds. */
    private boolean allowed() { return on && !c.autonomy().running() && c.work.job != CompanionWork.Job.HOUSE; }

    int free() {
        int free = 0;
        for (ItemStack stack : c.companionInventory) if (stack.isEmpty()) free++;
        return free;
    }

    private int carried(Item kind) {
        int count = 0;
        for (ItemStack stack : c.companionInventory) if (stack.is(kind)) count += stack.getCount();
        for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND})
            if (c.getItemBySlot(slot).is(kind)) count += c.getItemBySlot(slot).getCount();
        return count;
    }

    /** What the work under way is made of or fills: the craft's chain, the smelting's raw material and furnace, the ground dug. */
    private Set<Item> materials(ServerLevel level) {
        Set<Item> keep = new HashSet<>();
        // Whatever the step under way, the thing he is getting is made of these.
        var getting = ResourceLocation.tryParse(c.bag.getting);
        if (getting != null) BuiltInRegistries.ITEM.getOptional(getting).ifPresent(item -> keep.addAll(CompanionCrafting.chainMaterials(level, item)));
        if (c.work.job == CompanionWork.Job.CRAFT) {
            BuiltInRegistries.ITEM.getOptional(ResourceLocation.tryParse(c.work.requestedItem))
                    .ifPresent(item -> keep.addAll(CompanionCrafting.chainMaterials(level, item)));
        } else if (c.work.job == CompanionWork.Job.SMELT && c.work.smelt != null) {
            keep.add(c.work.smelt.input());
            keep.addAll(CompanionCrafting.chainMaterials(level, Items.FURNACE));
        } else if (c.work.job == CompanionWork.Job.DIRT) {
            // The shovel for the dig is not paid for with the stack the dig is to fill.
            keep.add(c.work.ground.item());
            if (c.work.ground == CompanionGround.FLINT) keep.add(Items.GRAVEL);
        } else if (c.work.job == CompanionWork.Job.GAME) {
            // Not thrown for itself: what the hunt under way is after.
            for (var kind : CompanionGame.Kind.values()) if (c.work.game == null || c.work.game == kind) keep.addAll(loot(kind));
        }
        return keep;
    }

    /**
     * The slots he can do without, the most useless first. Of a material in {@code keep} a stack's worth always stays:
     * a recipe that takes any stone names deepslate too, and four stacks of it are not all material.
     */
    private List<Integer> spare(Set<Item> keep) {
        clamp();
        List<Integer> slots = new ArrayList<>();
        int seals = CompanionSeal.available(c), stonePickaxes = carried(Items.STONE_PICKAXE);
        Map<Item, Integer> left = new HashMap<>();
        // Raw meat is food to be: over the stock of the goal's food stage it may go, and what he can eat as it is only over the reserve too.
        int meals = 0, stock = 0;
        for (ItemStack stack : c.companionInventory) {
            if (ownMeal(stack)) meals += stack.getCount();
            if (CompanionMilestones.READY_FOOD.contains(stack.getItem()) || CompanionMilestones.RAW_MEAT.contains(stack.getItem())) stock += stack.getCount();
        }
        for (int rank = 0; rank < 10; rank++) for (int slot = 0; slot < c.getContainerSize(); slot++) {
            ItemStack stack = c.getItem(slot);
            if (stack.isEmpty() || slots.contains(slot)) continue;
            int rest = left.computeIfAbsent(stack.getItem(), this::carried) - stack.getCount();
            if (keep.contains(stack.getItem()) && rest < MATERIAL_KEPT || rest < owed(stack.getItem())) continue;
            boolean spare = switch (rank) {
                case 0 -> stack.is(Items.COBBLED_DEEPSLATE);
                case 1 -> CompanionExpeditionDig.SPARE.get(0).contains(stack.getItem()) || CompanionExpeditionDig.SEALING_ROCK.contains(stack.getItem());
                case 2 -> CompanionExpeditionDig.SPARE.get(1).contains(stack.getItem());
                case 3 -> !stack.is(Items.STONE_PICKAXE) && outdated(stack) || outworn(stack) && ruined(stack);
                case 4 -> stack.is(Items.STONE_PICKAXE) && stonePickaxes > STONE_PICKAXES_STOCK;
                case 5 -> CompanionExpeditionDig.SPARE.get(4).contains(stack.getItem());
                case 6 -> NETHER_GROWTH.contains(stack.getItem());
                case 7 -> stack.is(Items.LEATHER);
                // Raw chicken, no meal of his as it is, before the rest of the raw meat.
                default -> CompanionMilestones.RAW_MEAT.contains(stack.getItem()) && CompanionEating.safeFood(stack) == (rank == 9)
                        && stock - stack.getCount() >= CompanionMilestones.FOOD_STOCK && (rank == 8 || meals - stack.getCount() >= CompanionAutonomy.FOOD_RESERVE);
            };
            // The mine's seal reserve stays whole, or the next preparations would dig it again.
            if (!spare || someonesOrSpecial(stack) || CompanionAgendaDetour.keeps(c, stack) || CompanionSeal.seals(stack) && seals - stack.getCount() < CompanionExpeditionDig.SEAL_RESERVE) continue;
            if (CompanionSeal.seals(stack)) seals -= stack.getCount();
            if (rank == 4) stonePickaxes--;
            if (rank >= 8) stock -= stack.getCount();
            if (rank == 9 && ownMeal(stack)) meals -= stack.getCount();
            left.put(stack.getItem(), rest);
            slots.add(slot);
        }
        if (c.work.job != CompanionWork.Job.EXPEDITION) bits(keep, slots, left, seals);
        return slots;
    }

    /** Food he would eat of his own: not the player's, carried or made for them. */
    private boolean ownMeal(ItemStack stack) { return CompanionEating.safeFood(stack) && !c.carriedForPlayer(stack) && !c.forPlayer.playersFood(stack); }

    /**
     * Out of the mine the seal reserve is not worth the order it stops: the full run of 30.12 stood with five kinds of rock in five cells, 66 blocks in
     * all, and a hunt with no cell for the meat. After everything else the smallest heaps of rubble may go too, down to {@link #BITS_KEPT} seals.
     */
    private void bits(Set<Item> keep, List<Integer> slots, Map<Item, Integer> left, int seals) {
        List<Integer> heaps = new ArrayList<>();
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (rubble(c.getItem(slot))) heaps.add(slot);
        heaps.sort(java.util.Comparator.comparingInt(slot -> c.getItem(slot).getCount()));
        for (int slot : heaps) {
            ItemStack stack = c.getItem(slot);
            if (slots.contains(slot) || someonesOrSpecial(stack) || CompanionAgendaDetour.keeps(c, stack)) continue;
            int rest = left.getOrDefault(stack.getItem(), carried(stack.getItem())) - stack.getCount();
            if (keep.contains(stack.getItem()) && rest < MATERIAL_KEPT || rest < owed(stack.getItem())) continue;
            if (CompanionSeal.seals(stack) && (seals -= stack.getCount()) < BITS_KEPT) return;
            left.put(stack.getItem(), rest);
            slots.add(slot);
        }
    }

    private static boolean rubble(ItemStack stack) {
        return stack.is(Items.COBBLED_DEEPSLATE) || CompanionExpeditionDig.SPARE.get(0).contains(stack.getItem()) || CompanionExpeditionDig.SEALING_ROCK.contains(stack.getItem());
    }

    private boolean someonesOrSpecial(ItemStack stack) {
        return c.carriedForPlayer(stack) || c.work.handOver.reserved(stack) > 0 || c.work.handOver.asked(stack) || stack.isEnchanted()
                || stack.has(DataComponents.CUSTOM_NAME) || c.leftForPlayer(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(), 0) > 0;
    }

    /** A wooden or stone tool with a better one of the same kind in the bag or in hand. */
    private boolean outdated(ItemStack stack) {
        String path = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
        int tier = tier(path);
        String kind = TOOLS.stream().filter(path::endsWith).findFirst().orElse(null);
        if (tier < 0 || tier > 1 || kind == null) return false;
        List<ItemStack> carried = new ArrayList<>(c.companionInventory);
        carried.add(c.getItemBySlot(EquipmentSlot.MAINHAND));
        carried.add(c.getItemBySlot(EquipmentSlot.OFFHAND));
        return carried.stream().map(other -> BuiltInRegistries.ITEM.getKey(other.getItem()).getPath())
                .anyMatch(other -> other.endsWith(kind) && tier(other) > tier);
    }

    /**
     * A plain iron or chainmail piece that guards less than the one he has on there: two iron helmets left from the way to diamond held the last
     * cells under a diamond one, and the goal stopped for want of a cell for planks. Gold is no such piece (piglins), nor leather (powder snow).
     */
    private boolean outworn(ItemStack stack) {
        return stack.getItem() instanceof ArmorItem piece && (piece.getMaterial().is(ArmorMaterials.IRON) || piece.getMaterial().is(ArmorMaterials.CHAIN))
                && !stack.has(DataComponents.TRIM) && c.getItemBySlot(piece.getEquipmentSlot()).getItem() instanceof ArmorItem worn && worn.getDefense() > piece.getDefense();
    }

    /** About to break: worth no cell of a chest either. Iron armor smelts into one nugget, never back into ingots. */
    private static boolean ruined(ItemStack stack) { return (stack.getMaxDamage() - stack.getDamageValue()) * 10 <= stack.getMaxDamage(); }

    /** The old armor for a chest, by kind: his own and sound. A kind with an enchanted or a named one among it is left: a store goes by the kind. */
    Map<Item, Integer> outwornArmor() {
        clamp();
        Map<Item, Integer> old = new LinkedHashMap<>();
        for (ItemStack stack : c.companionInventory)
            if (outworn(stack) && !ruined(stack) && !someonesOrSpecial(stack)) old.merge(stack.getItem(), stack.getCount(), Integer::sum);
        old.keySet().removeIf(kind -> carried(kind) != old.get(kind));
        // As many as the player had him bring stay: of two helmets, one of them ordered, the other goes.
        old.replaceAll((kind, count) -> count - owed(kind));
        old.values().removeIf(count -> count <= 0);
        return old;
    }

    /** The bag is as good as full, and he may see to it himself. */
    boolean wantsRoom() { return allowed() && free() <= 1; }

    private static int tier(String path) {
        for (int tier = 0; tier < TIERS.size(); tier++) if (path.startsWith(TIERS.get(tier))) return tier;
        return -1;
    }

    /** Throws the slots out and says so, once a work. */
    private void toss(ServerLevel level, List<Integer> slots) {
        Set<String> names = new LinkedHashSet<>();
        for (int slot : slots) {
            ItemStack thrown = c.getItem(slot);
            dev.aicompanion.CompanionDiagnostics.event(c.diagnosticTrace(), "spare_thrown_out", "entity", c.getUUID(),
                    "item", BuiltInRegistries.ITEM.getKey(thrown.getItem()), "count", thrown.getCount(), "position", c.blockPosition());
            names.add("«" + thrown.getHoverName().getString() + "»");
            c.setItem(slot, ItemStack.EMPTY);
            CompanionExpeditionDig.toss(c, level, c.blockPosition(), List.of(thrown));
        }
        freeableAt = Long.MIN_VALUE;
        if (saidFor == c.work.taskId) return;
        saidFor = c.work.taskId;
        c.autonomySay("Сумка полна, выбросил лишнее: " + String.join(", ", names) + ".", false);
    }
}
