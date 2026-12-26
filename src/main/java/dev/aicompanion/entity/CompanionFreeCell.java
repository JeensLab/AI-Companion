package dev.aicompanion.entity;

import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Working on an order with no cell left, he lets go of what he can do without, as a real item on the ground that he does
 * not take back: cobbled deepslate and the mine's rubble over the seal reserve, mob leftovers
 * ({@link CompanionExpeditionDig#SPARE}), a wooden or stone tool when he carries a better one of its kind, stone pickaxes
 * over the mine's stock. Cobblestone and what the player ordered stay. Never on a deed of his own (#270).
 */
public final class CompanionFreeCell {
    private static final List<String> TOOLS = List.of("_pickaxe", "_axe", "_shovel", "_hoe", "_sword");
    private static final List<String> TIERS = List.of("wooden_", "stone_", "iron_", "diamond_", "netherite_");
    /** Orders of the player's that bring things into the bag (or name what is to be worked there). */
    private static final Set<String> BRINGING = Set.of("gather_stone", "gather_dirt", "gather_loose", "gather_block",
            "hunt_drop", "take_items", "smelt_items", "craft_item", "pick_up");
    private static final String SAVED = "OrderedItems";
    private static final int MATERIAL_KEPT = 64;
    /** As many as the mine stocks ({@link CompanionMilestones}); those beyond are spare. */
    private static final int STONE_PICKAXES_STOCK = 6;

    private final CompanionEntity c;
    /** The player's setting; not saved, sent by the client like the others. */
    private boolean on = true;
    /** Kinds the player ordered that may be among the spare ones; forgotten once carried and then gone. */
    private final Set<Item> ordered = new LinkedHashSet<>();
    /** Of those, the ones seen in the bag since: an order that has brought nothing yet is not «gone». */
    private final Set<Item> had = new HashSet<>();
    /** The work whose first throw he has spoken of. */
    private long saidFor = Long.MIN_VALUE;

    CompanionFreeCell(CompanionEntity c) { this.c = c; }

    public static void setOn(CompanionEntity companion, boolean on) { companion.freeCell.on = on; }

    boolean on() { return on; }

    boolean ordered(ItemStack stack) { return ordered.contains(stack.getItem()); }

    /** A craft ordered now, outside any work: throws only when it then succeeds, and only as many stacks as that takes. */
    void forOrder(String itemId, int count, boolean tableNearby) {
        if (c.hasActiveWorkOrder()) return;
        saidFor = Long.MIN_VALUE;
        forCraft(itemId, count, tableNearby);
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
        for (int n = 0; n < spare.size(); n++) {
            bag.set(spare.get(n), ItemStack.EMPTY);
            if (!CompanionCrafting.plan(level, bag, itemId, count, tableNearby).success()) continue;
            toss(level, spare.subList(0, n + 1));
            return true;
        }
        return false;
    }

    /** Whether one cell could be freed if a block's drops needed it; nothing is thrown. */
    boolean canFree() {
        if (!(c.level() instanceof ServerLevel level) || !allowed()) return false;
        return !spare(materials(level)).isEmpty();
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
     * An order was given (the player's, or a step of the goal's). Kinds that were carried and are gone are forgotten; what
     * the player's own order brings, of the kinds that could be thrown out, is remembered.
     */
    void dispatched(boolean goalStep, String action, String item, boolean taken) {
        for (Item kind : ordered) if (carried(kind) > 0) had.add(kind);
        ordered.removeIf(kind -> had.contains(kind) && carried(kind) == 0);
        had.retainAll(ordered);
        if (goalStep || !taken || !BRINGING.contains(action)) return;
        for (Item kind : throwable()) if (covers(action, item == null ? "" : item, new ItemStack(kind))) ordered.add(kind);
    }

    void save(CompoundTag tag) {
        if (ordered.isEmpty()) return;
        ListTag list = new ListTag();
        for (Item kind : ordered) list.add(StringTag.valueOf(BuiltInRegistries.ITEM.getKey(kind).toString()));
        tag.put(SAVED, list);
    }

    /** Absent in older saves: nothing ordered. */
    void load(CompoundTag tag) {
        ordered.clear();
        had.clear();
        for (Tag entry : tag.getList(SAVED, Tag.TAG_STRING)) {
            ResourceLocation id = ResourceLocation.tryParse(entry.getAsString());
            if (id != null && BuiltInRegistries.ITEM.containsKey(id)) ordered.add(BuiltInRegistries.ITEM.get(id));
        }
    }

    /** Every kind {@link #spare} may ever pick. */
    private static List<Item> throwable() {
        List<Item> all = new ArrayList<>(CompanionExpeditionDig.SPARE.get(0));
        all.addAll(CompanionExpeditionDig.SPARE.get(1));
        all.addAll(CompanionExpeditionDig.SEALING_ROCK);
        all.add(Items.COBBLED_DEEPSLATE);
        for (String tier : List.of("wooden", "stone"))
            for (String tool : TOOLS) all.add(BuiltInRegistries.ITEM.get(ResourceLocation.withDefaultNamespace(tier + tool)));
        return all;
    }

    private boolean covers(String action, String item, ItemStack stack) {
        // What the block gives, not the block: stone and deepslate come as cobble.
        if (action.startsWith("gather_") && (action.equals("gather_stone") || item.endsWith(":stone") || item.endsWith(":deepslate"))
                && (stack.is(Items.COBBLESTONE) || stack.is(Items.COBBLED_DEEPSLATE))) return true;
        if (action.equals("gather_dirt") && (item.isEmpty() || item.endsWith("dirt"))
                && (stack.is(Items.DIRT) || stack.is(Items.COARSE_DIRT) || stack.is(Items.ROOTED_DIRT))) return true;
        if (action.equals("take_items") && (item.equals("all") || item.equals("resources"))) return true;
        if (item.isEmpty()) return false;
        // A craft is of the very thing: an ordered diamond pickaxe says nothing about the stone ones.
        if (action.equals("craft_item")) return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString().equals(item);
        var meaning = CompanionPickUp.of(item);
        // «Подбери всё»: of what lies there, not of every kind there is.
        if (action.equals("pick_up") && meaning != null && (meaning.leaving() || item.endsWith("any") || item.endsWith("all")))
            return meaning.is(stack) && c.level() instanceof ServerLevel level
                    && CompanionPickUp.find(level, c.blockPosition(), c.pickUpRadius(), meaning, 64, c.getOwnerId()).stream().anyMatch(drop -> drop.getItem().is(stack.getItem()));
        return meaning != null && meaning.is(stack) || CompanionGiftKind.accepts(item) && CompanionGiftKind.matches(c, stack, item);
    }

    private boolean allowed() { return on && !c.autonomy().running(); }

    private int free() {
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

    /** What the work under way is made of: the craft's chain, or the smelting's raw material and its furnace. */
    private Set<Item> materials(ServerLevel level) {
        Set<Item> keep = new HashSet<>();
        if (c.work.job == CompanionWork.Job.CRAFT) {
            BuiltInRegistries.ITEM.getOptional(ResourceLocation.tryParse(c.work.requestedItem))
                    .ifPresent(item -> keep.addAll(CompanionCrafting.chainMaterials(level, item)));
        } else if (c.work.job == CompanionWork.Job.SMELT && c.work.smelt != null) {
            keep.add(c.work.smelt.input());
            keep.addAll(CompanionCrafting.chainMaterials(level, Items.FURNACE));
        }
        return keep;
    }

    /**
     * The slots he can do without, the most useless first. Of a material in {@code keep} a stack's worth always stays:
     * a recipe that takes any stone names deepslate too, and four stacks of it are not all material.
     */
    private List<Integer> spare(Set<Item> keep) {
        List<Integer> slots = new ArrayList<>();
        int seals = CompanionSeal.available(c), stonePickaxes = carried(Items.STONE_PICKAXE);
        Map<Item, Integer> left = new HashMap<>();
        for (int rank = 0; rank < 5; rank++) for (int slot = 0; slot < c.getContainerSize(); slot++) {
            ItemStack stack = c.getItem(slot);
            if (stack.isEmpty() || slots.contains(slot) || someonesOrSpecial(stack)) continue;
            int rest = left.computeIfAbsent(stack.getItem(), this::carried) - stack.getCount();
            if (keep.contains(stack.getItem()) && rest < MATERIAL_KEPT) continue;
            boolean spare = switch (rank) {
                case 0 -> stack.is(Items.COBBLED_DEEPSLATE);
                case 1 -> CompanionExpeditionDig.SPARE.get(0).contains(stack.getItem()) || CompanionExpeditionDig.SEALING_ROCK.contains(stack.getItem());
                case 2 -> CompanionExpeditionDig.SPARE.get(1).contains(stack.getItem());
                case 3 -> !stack.is(Items.STONE_PICKAXE) && outdated(stack);
                default -> stack.is(Items.STONE_PICKAXE) && stonePickaxes > STONE_PICKAXES_STOCK;
            };
            // The mine's seal reserve stays whole, or the next preparations would dig it again.
            if (!spare || CompanionSeal.seals(stack) && seals - stack.getCount() < CompanionExpeditionDig.SEAL_RESERVE) continue;
            if (CompanionSeal.seals(stack)) seals -= stack.getCount();
            if (rank == 4) stonePickaxes--;
            left.put(stack.getItem(), rest);
            slots.add(slot);
        }
        return slots;
    }

    private boolean someonesOrSpecial(ItemStack stack) {
        return ordered(stack) || c.carriedForPlayer(stack) || c.work.handOver.reserved(stack) > 0 || stack.isEnchanted()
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
        if (saidFor == c.work.taskId) return;
        saidFor = c.work.taskId;
        c.autonomySay("Сумка полна, выбросил лишнее: " + String.join(", ", names) + ".", false);
    }
}
