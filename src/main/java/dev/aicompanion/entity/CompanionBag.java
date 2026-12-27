package dev.aicompanion.entity;

import dev.aicompanion.inventory.CompanionEquipmentContainer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

final class CompanionBag {
    /** On a piece of armor that fell out of its slot: it goes back there when he takes it up (CompanionEquipment#putBackOn). */
    static final String WORN = "aicompanion:worn";
    /** On every item that fell from him at death: the owner's UUID, so the goal that outlives him can fetch its own things (CompanionAgenda.died). */
    static final String BELONGINGS = "aicompanion:belongings";
    /** The death these things fell from, so a walk fetches exactly them and never somebody else's pile. */
    static final String BELONGINGS_SPOT = "aicompanion:belongings_spot";
    /** On junk he let go to make room for his own things: never counted as part of a death place again. */
    static final String JUNK = "aicompanion:junk";
    /** Junk thrown out of a full bag (#270): an order naming the thing takes it back. */
    static final String SPARED = "aicompanion:spared";
    /** How the AI summary names what a grid craft left in the 3×3 grid rather than in the bag. */
    private static final String GRID_CELL = " (в сетке крафта)";
    final CompanionEntity c;

    CompanionBag(CompanionEntity c) { this.c = c; }

    /** The order a tidy bag follows: what he fights with, what he eats, then what he builds and carries. */
    private static final List<CompanionSortGroups.Group> BAG_ORDER = List.of(
            CompanionSortGroups.Group.GEAR, CompanionSortGroups.Group.FOOD, CompanionSortGroups.Group.ORE,
            CompanionSortGroups.Group.STONE, CompanionSortGroups.Group.WOOD, CompanionSortGroups.Group.MOB,
            CompanionSortGroups.Group.OTHER);

    /** Reorders his bag in that order and then by item; {@code descending} puts the same order the other way round. */
    void sortStored(boolean descending) {
        List<ItemStack> stacks = new ArrayList<>();
        for (int slot = 0; slot < c.getContainerSize(); slot++) {
            ItemStack stack = c.getItem(slot);
            if (!stack.isEmpty()) stacks.add(stack.copy());
        }
        Comparator<ItemStack> order = Comparator.<ItemStack>comparingInt(
                        stack -> BAG_ORDER.indexOf(CompanionSortGroups.of(stack)))
                .thenComparing(stack -> BuiltInRegistries.ITEM.getKey(stack.getItem()).toString())
                .thenComparingInt(stack -> -stack.getCount());
        if (descending) order = order.reversed();
        stacks.sort(order);
        // Written straight into the bag and summarised once: setItem would refresh the entity data 27 times.
        for (int slot = 0; slot < c.getContainerSize(); slot++)
            c.companionInventory.set(slot, slot < stacks.size() ? stacks.get(slot) : ItemStack.EMPTY);
        c.setChanged();
    }

    /** The bag changes only if merging equal stacks frees enough cells for the work. */
    static boolean makeRoomByMerging(CompanionEntity owner, int minimumFree) {
        List<ItemStack> inventory = owner.companionInventory;
        if (freeCells(inventory) >= minimumFree) return true;
        List<ItemStack> packed = new ArrayList<>(inventory.size());
        for (ItemStack stack : inventory) packed.add(stack.copy());
        mergePartialStacks(packed);
        if (freeCells(packed) < minimumFree) return false;
        for (int slot = 0; slot < inventory.size(); slot++) inventory.set(slot, packed.get(slot));
        owner.setChanged();
        return true;
    }

    private static long freeCells(List<ItemStack> bag) {
        return bag.stream().filter(ItemStack::isEmpty).count();
    }

    /** Half stacks of one thing into one cell. The same items and components, with quantities preserved. */
    static void mergePartialStacks(List<ItemStack> bag) {
        for (int slot = 0; slot < bag.size(); slot++) {
            ItemStack stack = bag.get(slot);
            if (stack.isEmpty() || stack.getCount() >= stack.getMaxStackSize()) continue;
            for (int other = slot + 1; other < bag.size() && stack.getCount() < stack.getMaxStackSize(); other++) {
                ItemStack candidate = bag.get(other);
                if (candidate.isEmpty() || !ItemStack.isSameItemSameComponents(stack, candidate)) continue;
                int moved = Math.min(candidate.getCount(), stack.getMaxStackSize() - stack.getCount());
                if (moved <= 0) continue;
                stack.grow(moved);
                candidate.shrink(moved);
                if (candidate.isEmpty()) bag.set(other, ItemStack.EMPTY);
            }
        }
    }

    public String getStoredItemsSummary() {
        return c.getEntityData().get(CompanionEntity.DATA_INVENTORY_SUMMARY);
    }

    public String getStoredItemsForAi() {
        return c.getEntityData().get(CompanionEntity.DATA_INVENTORY_AI);
    }

    public void mergeStoredItemsFrom(CompanionEntity other) {
        if (other == c || c.level().isClientSide) return;
        // One just loaded from a save in the middle of a column holds its blocks yet (CompanionMineSite#hold).
        for (var held : other.work.mine.takeHeld()) c.dropHarvest(c.blockPosition(), held.drops());
        for (ItemStack stack : other.companionInventory) {
            if (stack.isEmpty()) continue;
            ItemStack remaining = stack.copy();
            if (!storeInCompanionInventory(remaining) && c.level() instanceof ServerLevel serverLevel) {
                Block.popResource(serverLevel, c.blockPosition(), remaining);
            }
        }
        other.companionInventory.clear();
        c.playersThings.takeFrom(other.playersThings);
        for (EquipmentSlot slot : CompanionEquipmentContainer.SLOTS) {
            ItemStack equipment = other.getItemBySlot(slot);
            if (equipment.isEmpty()) continue;
            if (c.getItemBySlot(slot).isEmpty()) c.setItemSlot(slot, equipment.copy());
            else {
                ItemStack remaining = equipment.copy();
                if (!storeInCompanionInventory(remaining) && c.level() instanceof ServerLevel serverLevel) Block.popResource(serverLevel, c.blockPosition(), remaining);
            }
            other.setItemSlot(slot, ItemStack.EMPTY);
        }
        other.refreshInventorySummary();
    }

    private String buildInventorySummary() {
        java.util.Map<String, Integer> counts = new java.util.LinkedHashMap<>();
        for (ItemStack stack : c.companionInventory) {
            if (!stack.isEmpty()) counts.merge(stack.getHoverName().getString(), stack.getCount(), Integer::sum);
        }
        return counts.isEmpty() ? "пусто" : counts.entrySet().stream()
                .map(entry -> entry.getValue() + " " + entry.getKey()).collect(java.util.stream.Collectors.joining(", "));
    }

    boolean storeInCompanionInventory(ItemStack stack) {
        ItemStack remaining = stack.copy();
        for (ItemStack stored : c.companionInventory) {
            if (stored.isEmpty() || !ItemStack.isSameItemSameComponents(stored, remaining)) continue;
            int move = Math.min(remaining.getCount(), stored.getMaxStackSize() - stored.getCount());
            if (move > 0) {
                stored.grow(move);
                remaining.shrink(move);
            }
            if (remaining.isEmpty()) {
                refreshInventorySummary();
                stack.setCount(0);
                return true;
            }
        }
        for (int slot = 0; slot < c.companionInventory.size() && !remaining.isEmpty(); slot++) {
            if (c.companionInventory.get(slot).isEmpty()) {
                // One cell holds what the item stacks to: a stack of two unstackable buckets takes two cells, and what finds
                // none stays with the caller (the drop on the ground), never lost and never doubled.
                int moved = Math.min(remaining.getCount(), remaining.getMaxStackSize());
                c.companionInventory.set(slot, remaining.copyWithCount(moved));
                remaining.shrink(moved);
            }
        }
        // Nothing went in (a stack at his feet the full bag has no room for is offered every tick): the summaries stand.
        if (remaining.getCount() != stack.getCount()) refreshInventorySummary();
        stack.setCount(remaining.getCount());
        return remaining.isEmpty();
    }

    /** Summaries built so far: counted for the GameTest of a full bag's tick, read by nothing else. */
    static int summaries;

    void refreshInventorySummary() {
        summaries++;
        c.getEntityData().set(CompanionEntity.DATA_INVENTORY_SUMMARY, buildInventorySummary());
        java.util.Map<String, Integer> items = new java.util.LinkedHashMap<>();
        for (ItemStack stack : c.companionInventory) {
            // Enchantments and wear are named for the model: «почини» and «сними чары» (CompanionGrinding) are about them.
            if (!stack.isEmpty()) items.merge(BuiltInRegistries.ITEM.getKey(stack.getItem()) + (net.minecraft.world.item.enchantment.EnchantmentHelper.hasAnyEnchantments(stack) ? " (с чарами)" : "")
                    + (stack.isDamaged() ? " (с износом)" : ""), stack.getCount(), Integer::sum);
        }
        // A block a grid craft left in the 3×3 grid is carried as much as the bag's stacks: without it the model sees
        // neither the block it asked for nor the leftovers of a multi-output craft, which the bag has no cell for.
        ItemStack inGrid = c.work.items.gridBlock();
        if (!inGrid.isEmpty()) items.merge(BuiltInRegistries.ITEM.getKey(inGrid.getItem()) + GRID_CELL, inGrid.getCount(), Integer::sum);
        c.getEntityData().set(CompanionEntity.DATA_INVENTORY_AI, items.isEmpty() ? "пусто" : items.entrySet().stream()
                .map(entry -> entry.getValue() + "x " + entry.getKey()).collect(java.util.stream.Collectors.joining(", ")));
    }

    /**
     * He died, and the pickup ends: what it had still to take falls with his bag. The one who comes back is another entity, to whom the dead
     * one's tag means somebody else's harvest for ever, so it comes off everything. What is worth something (raw iron and up) joins this
     * fall; the rest lies like any drop, his if he comes by it. Things of an earlier fall, tagged when a goal sent him for them, are in the
     * manifest of that fall already.
     */
    java.util.List<ItemEntity> leaveHarvest(java.util.UUID spot) {
        java.util.List<ItemEntity> fallen = new java.util.ArrayList<>();
        for (ItemEntity item : c.loot.tagged()) {
            if (!c.loot.untag(item) || item.getPersistentData().hasUUID(BELONGINGS_SPOT) || CompanionBelongings.worth(item.getItem()) < 1) continue;
            markFallen(item, spot);
            fallen.add(item);
        }
        c.loot.cancel();
        return fallen;
    }

    /** Part of his fall at this spot: it does not despawn, and whoever comes back in his place knows it for his. */
    private void markFallen(ItemEntity item, java.util.UUID spot) {
        item.setUnlimitedLifetime();
        if (c.getOwnerId() != null) item.getPersistentData().putUUID(BELONGINGS, c.getOwnerId());
        if (spot != null) item.getPersistentData().putUUID(BELONGINGS_SPOT, spot);
    }

    /** Everything he carries falls where he died, marked with the fall it belongs to; the stacks themselves are the manifest. */
    java.util.List<ItemEntity> dropBelongings(java.util.UUID spot) {
        java.util.List<ItemEntity> fallen = new java.util.ArrayList<>();
        java.util.List<ItemStack> belongings = new java.util.ArrayList<>();
        for (int slot = 0; slot < c.companionInventory.size(); slot++) { belongings.add(c.companionInventory.get(slot)); c.companionInventory.set(slot, ItemStack.EMPTY); }
        for (EquipmentSlot slot : CompanionEquipmentContainer.SLOTS) { belongings.add(c.getItemBySlot(slot)); c.setItemSlot(slot, ItemStack.EMPTY); }
        int armor = belongings.size() - CompanionEquipmentContainer.SLOTS.length;
        for (int index = 0; index < belongings.size(); index++) {
            ItemStack stack = belongings.get(index);
            if (stack.isEmpty()) continue;
            var item = c.spawnAtLocation(stack.copy(), 0.5F);
            if (item != null) {
                markFallen(item, spot);
                EquipmentSlot slot = index < armor ? null : CompanionEquipmentContainer.SLOTS[index - armor];
                if (slot != null && slot.getType() == EquipmentSlot.Type.HUMANOID_ARMOR) item.getPersistentData().putString(WORN, slot.getName());
                fallen.add(item);
            }
        }
        refreshInventorySummary();
        return fallen;
    }

    /** obtain_item: the chain of his own skills that gets the item, planned from what he carries now (CompanionObtain). Barren: the ores it looked for in vain. */
    public CompanionObtain.Plan obtainPlan(String item, int count, java.util.Set<String> barren) {
        if (!(c.level() instanceof ServerLevel serverLevel)) return new CompanionObtain.Plan(List.of(), "Для этого нужен загруженный мир.");
        return c.places.withLava(CompanionObtain.plan(serverLevel, carriedForPlan(), c.hasCraftingTableNearby() || c.hasKnownCraftingTableWithin(16) || c.placement.seesCraftingTableWithin(16), item, count,
                wanted -> wanted == net.minecraft.world.item.Items.COMPOSTER ? CompanionComposting.find(c, true) != null
                        : wanted == net.minecraft.world.item.Items.FISHING_ROD ? CompanionFishing.about(c, serverLevel)
                        : (wanted == net.minecraft.world.item.Items.OBSIDIAN && CompanionObsidian.liesAbout(c, serverLevel, c.work.portal::laid))
                        || CompanionPicking.near(c, serverLevel, CompanionPickable.sources(serverLevel, wanted)) || CompanionFarming.reapableNear(c, serverLevel, wanted)
                        || CompanionChores.about(c, serverLevel, wanted), wanted -> CompanionMobDrops.near(c, serverLevel, wanted),
                new CompanionObtain.Trip(serverLevel.dimension() == net.minecraft.world.level.Level.OVERWORLD ? CompanionPortals.litNear(serverLevel, c.blockPosition()) : null, c.errand.away(), CompanionErrand.holdsChunks(c, serverLevel)),
                stack -> !c.carriedForPlayer(stack),
                wanted -> wanted == net.minecraft.world.item.Items.BUCKET ? CompanionPickUp.emptyBuckets(c, serverLevel) : CompanionObsidian.loose(c, serverLevel, wanted), barren));
    }
    /** The end of obtain_item: success only by the bag, never by the plan. */
    public CompanionActionResult carriedCheck(String item, int count) {
        // «Листва» is no item of its own: a leaf order is met by leaves of any species, counted together.
        if (CompanionLeaves.isFamily(item)) {
            int have = CompanionLeaves.carried(c);
            return have >= count ? CompanionActionResult.ok("Готово: «Листва» у меня, " + have + " шт.")
                    : CompanionActionResult.failed("Добыл не всё: «Листва» у меня " + have + " из " + count + ".");
        }
        var id = net.minecraft.resources.ResourceLocation.tryParse(item);
        var wanted = id == null ? null : BuiltInRegistries.ITEM.getOptional(id).orElse(null);
        if (wanted == null) return CompanionActionResult.failed("Не понял, какой предмет проверить.");
        int have = 0;
        for (ItemStack stack : carriedForPlan()) if (stack.is(wanted)) have += stack.getCount();
        String name = new ItemStack(wanted).getHoverName().getString();
        return have >= count ? CompanionActionResult.ok("Готово: «" + name + "» у меня, " + have + " шт.")
                : CompanionActionResult.failed("Добыл не всё: «" + name + "» у меня " + have + " из " + count + ".");
    }
    /** How many of the item he carries, as obtain_item counts them. */
    public int carriedCount(String item) {
        var id = net.minecraft.resources.ResourceLocation.tryParse(item);
        var wanted = id == null ? null : BuiltInRegistries.ITEM.getOptional(id).orElse(null);
        int have = 0;
        // «logs» is the word of the gather and give orders for wood of any kind.
        // And «stone» for whatever the gathering of stone brings (CompanionGiftKind).
        boolean kind = "logs".equals(item) || "stone".equals(item) || CompanionPotion.byGift(item) != null;
        if (wanted != null || kind) for (ItemStack stack : carriedForPlan()) if (kind ? CompanionGiftKind.matches(c, stack, item) : stack.is(wanted)) have += stack.getCount();
        return have;
    }
    List<ItemStack> carriedForPlan() {
        List<ItemStack> carried = new java.util.ArrayList<>();
        for (int slot = 0; slot < c.getContainerSize(); slot++) carried.add(c.getItem(slot));
        carried.add(c.getMainHandItem()); carried.add(c.getOffhandItem());
        return carried;
    }
}
