package dev.aicompanion.entity;

import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Working on an order with no cell left, he lets go of what he can do without, as a real item on the ground that he does
 * not take back: the mine's rubble and mob leftovers ({@link CompanionExpeditionDig#SPARE}), a wooden or stone tool when
 * he carries a better one of its kind, stone pickaxes over the mine's stock. Never on a deed of his own (#270).
 */
final class CompanionFreeCell {
    private static final List<String> TOOLS = List.of("_pickaxe", "_axe", "_shovel", "_hoe", "_sword");
    private static final List<String> TIERS = List.of("wooden_", "stone_", "iron_", "diamond_", "netherite_");

    private CompanionFreeCell() { }

    /** Throws only when the craft then succeeds, and only as many stacks as that takes. */
    static void forCraft(CompanionEntity c, String itemId, int count, boolean tableNearby) {
        if (!(c.level() instanceof ServerLevel level) || count < 1 || c.autonomy().running() || free(c) > 1) return;
        ResourceLocation id = itemId == null ? null : ResourceLocation.tryParse(itemId);
        Item target = id == null ? Items.AIR : BuiltInRegistries.ITEM.get(id);
        if (target == Items.AIR) return;
        List<ItemStack> bag = new ArrayList<>();
        for (ItemStack stack : c.companionInventory) bag.add(stack.copy());
        if (CompanionCrafting.plan(level, bag, itemId, count, tableNearby).success()) return;
        List<Integer> spare = spare(c, CompanionCrafting.chainMaterials(level, target));
        for (int n = 0; n < spare.size(); n++) {
            bag.set(spare.get(n), ItemStack.EMPTY);
            if (!CompanionCrafting.plan(level, bag, itemId, count, tableNearby).success()) continue;
            for (int slot : spare.subList(0, n + 1)) toss(c, level, slot);
            return;
        }
    }

    /** Whether the drops of the block he is about to break fit, after one cell is freed for them if need be. */
    static boolean forDrops(CompanionEntity c, List<ItemStack> drops) {
        if (c.canStoreDrops(drops)) return true;
        if (!(c.level() instanceof ServerLevel level) || c.autonomy().running()) return false;
        if (CompanionBag.makeRoomByMerging(c, 1) && c.canStoreDrops(drops)) return true;
        Set<Item> keep = materials(c, level);
        for (ItemStack drop : drops) keep.add(drop.getItem());
        List<Integer> spare = spare(c, keep);
        if (spare.isEmpty()) return false;
        toss(c, level, spare.getFirst());
        return c.canStoreDrops(drops);
    }

    /** On a hunt two cells are kept, for the meat and for the hide or feathers. True when something was thrown out now. */
    static boolean forGame(CompanionEntity c) {
        if (!(c.level() instanceof ServerLevel level) || c.autonomy().running() || CompanionBag.makeRoomByMerging(c, 2)) return false;
        boolean threw = false;
        for (int slot : spare(c, materials(c, level))) {
            if (free(c) >= 2) break;
            toss(c, level, slot);
            threw = true;
        }
        if (!threw) CompanionBag.makeRoomByMerging(c, 1);
        return threw;
    }

    /** Whether the meat of the next animal has where to go: he does not strike one for nothing. */
    static boolean fitsMeat(CompanionEntity c, CompanionGame.Kind kind) {
        return free(c) > 0 || kind != null && c.canStore(new ItemStack(kind.meat));
    }

    private static int free(CompanionEntity c) {
        int free = 0;
        for (ItemStack stack : c.companionInventory) if (stack.isEmpty()) free++;
        return free;
    }

    /** What the craft under way is made of. */
    private static Set<Item> materials(CompanionEntity c, ServerLevel level) {
        Set<Item> keep = new HashSet<>();
        if (c.work.job != CompanionWork.Job.CRAFT) return keep;
        BuiltInRegistries.ITEM.getOptional(ResourceLocation.tryParse(c.work.requestedItem))
                .ifPresent(item -> keep.addAll(CompanionCrafting.chainMaterials(level, item)));
        return keep;
    }

    /** The slots he can do without, the most useless first. */
    private static List<Integer> spare(CompanionEntity c, Set<Item> keep) {
        List<Integer> slots = new ArrayList<>();
        int seals = CompanionSeal.available(c), stonePickaxes = 0;
        for (ItemStack stack : c.companionInventory) if (stack.is(Items.STONE_PICKAXE)) stonePickaxes++;
        for (int rank = 0; rank < 4; rank++) for (int slot = 0; slot < c.getContainerSize(); slot++) {
            ItemStack stack = c.getItem(slot);
            if (stack.isEmpty() || slots.contains(slot) || keep.contains(stack.getItem()) || someonesOrSpecial(c, stack)) continue;
            boolean spare = switch (rank) {
                case 0 -> CompanionExpeditionDig.SPARE.get(0).contains(stack.getItem()) || CompanionExpeditionDig.SEALING_ROCK.contains(stack.getItem());
                case 1 -> CompanionExpeditionDig.SPARE.get(1).contains(stack.getItem());
                case 2 -> !stack.is(Items.STONE_PICKAXE) && outdated(c, stack);
                default -> stack.is(Items.STONE_PICKAXE) && stonePickaxes > CompanionMilestones.STONE_PICKAXES_STOCK;
            };
            // The mine's seal reserve stays whole, or the next preparations would dig it again.
            if (!spare || CompanionSeal.seals(stack) && seals - stack.getCount() < CompanionExpeditionDig.SEAL_RESERVE) continue;
            if (CompanionSeal.seals(stack)) seals -= stack.getCount();
            if (rank == 3) stonePickaxes--;
            slots.add(slot);
        }
        return slots;
    }

    private static boolean someonesOrSpecial(CompanionEntity c, ItemStack stack) {
        return c.carriedForPlayer(stack) || c.work.handOver.reserved(stack) > 0 || stack.isEnchanted() || stack.has(DataComponents.CUSTOM_NAME)
                || c.leftForPlayer(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(), 0) > 0;
    }

    /** A wooden or stone tool with a better one of the same kind in the bag or in hand. */
    private static boolean outdated(CompanionEntity c, ItemStack stack) {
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

    private static void toss(CompanionEntity c, ServerLevel level, int slot) {
        ItemStack thrown = c.getItem(slot);
        dev.aicompanion.CompanionDiagnostics.event(c.diagnosticTrace(), "spare_thrown_out", "entity", c.getUUID(),
                "item", BuiltInRegistries.ITEM.getKey(thrown.getItem()), "count", thrown.getCount(), "position", c.blockPosition());
        c.setItem(slot, ItemStack.EMPTY);
        CompanionExpeditionDig.toss(c, level, c.blockPosition(), List.of(thrown));
    }
}
