package dev.aicompanion.entity;

import dev.aicompanion.inventory.CompanionEquipmentContainer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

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

    /**
     * What the bag held of each item when its order began: the order counts only what it brings, never what was there before
     * it (the owner, 28.11: a gate of the order before is no answer for «добудь калитку» again, and gold of the earlier blocks
     * is no answer for the gold block still standing on his staircase).
     */
    private final java.util.Map<String, Integer> obtainBaselines = new java.util.HashMap<>();

    /**
     * A new order for this item begins — obtain_item, an ore order, any chain of them: the bag as it is now is that item's
     * starting point, never its result. One baseline per item, so a mine inside an obtain order counts the ore by its own
     * baseline and the ordered item by its own.
     */
    public void beginObtain(String item) { beginObtain(item, true, false); }

    public void beginObtain(String item, boolean newOnly) { beginObtain(item, newOnly, false); }

    public void beginObtain(String item, boolean newOnly, boolean keepBaseline) {
        String id = item == null ? "" : item;
        if (!newOnly) { obtainBaselines.remove(id); return; }
        if (keepBaseline && obtainBaselines.containsKey(id)) return;
        obtainBaselines.put(id, id.startsWith("#") ? groupCarried(id) : carriedCount(id));
    }

    /** The obtain order for this item is over: its starting count is no longer kept. */
    public void endObtain(String item) { obtainBaselines.remove(item == null ? "" : item.trim()); }

    /**
     * What the running order for this item itself brought: the bag now, less what it held when the order began. A member of a
     * kind order («добудь калитку» takes one gate of the tag) is counted as the kind: the order asked for one more of it, and
     * the member the chain picked is no narrower than that.
     */
    public int obtainGathered(String item) {
        String id = item == null ? "" : item;
        Integer base = obtainBaselines.get(id);
        if (base != null) return Math.max(0, (id.startsWith("#") ? groupCarried(id) : carriedCount(id)) - base);
        for (var entry : obtainBaselines.entrySet()) {
            if (!entry.getKey().startsWith("#")) continue;
            for (var member : CompanionItemLookup.members(entry.getKey()))
                if (BuiltInRegistries.ITEM.getKey(member).toString().equals(id))
                    return Math.max(0, groupCarried(entry.getKey()) - entry.getValue());
        }
        return carriedCount(id);
    }

    /** What the bag held of this item when its obtain order began; 0 when no order for it is running. */
    public int obtainBaseline(String item) {
        return obtainBaselines.getOrDefault(item == null ? "" : item.trim(), 0);
    }

    /** Whether an order for this item has a starting count recorded. */
    public boolean hasObtainBaseline(String item) {
        return obtainBaselines.containsKey(item == null ? "" : item.trim());
    }

    /** What the bag holds of a kind («#minecraft:fence_gates»): every member of the game's own tag, counted together. */
    private int groupCarried(String tag) {
        int have = 0;
        for (var member : CompanionItemLookup.members(tag)) have += carriedCount(BuiltInRegistries.ITEM.getKey(member).toString());
        return have;
    }

    /** obtain_item: the chain of his own skills that gets the item, planned from what he carries now (CompanionObtain). */
    public CompanionObtain.Plan obtainPlan(String item, int count) { return obtainPlan(item, count, false, true, java.util.Set.of()); }

    public CompanionObtain.Plan obtainPlan(String item, int count, boolean newOnly) { return obtainPlan(item, count, newOnly, true, java.util.Set.of()); }

    /** An order that looked for these mine_ore items in vain: what is made another way is made that way. */
    public CompanionObtain.Plan obtainPlan(String item, int count, java.util.Set<String> barren) { return obtainPlan(item, count, false, true, barren); }

    public CompanionObtain.Plan obtainPlan(String item, int count, boolean newOnly, boolean allowOwnBuilds) { return obtainPlan(item, count, newOnly, allowOwnBuilds, java.util.Set.of()); }

    /**
     * The plan for an order. {@code allowOwnBuilds}: only a direct player's order may take the player's own blocks of the
     * item, and only as the last resort — growth, digging and crafting come first. A goal's top-up and a shortage inside
     * another order never take the player's build. The natural plan is tried first; the own blocks are planned only when
     * that plan is refused or asks for a resource the world about him does not give. {@code barren}: the ores mined in vain.
     */
    public CompanionObtain.Plan obtainPlan(String item, int count, boolean newOnly, boolean allowOwnBuilds, java.util.Set<String> barren) {
        if (!(c.level() instanceof ServerLevel serverLevel)) return new CompanionObtain.Plan(List.of(), "Для этого нужен загруженный мир.");
        var ordered = ResourceLocation.tryParse(item == null ? "" : item.trim());
        net.minecraft.world.item.Item wanted0 = ordered == null ? null : BuiltInRegistries.ITEM.getOptional(ordered).orElse(null);
        // The plan asks for the whole count the bag must hold after the order: what was there before it is the baseline, not a result.
        int baseline = obtainBaselines.getOrDefault(item == null ? "" : item.trim(), 0);
        List<ItemStack> carried = carriedForPlan();
        if (newOnly && baseline > 0) carried = withoutBaseline(carried, item, baseline);
        boolean bench = c.hasCraftingTableNearby() || c.hasKnownCraftingTableWithin(16) || c.placement.seesCraftingTableWithin(16);
        java.util.function.Predicate<net.minecraft.world.item.Item> growsRaw = wanted -> wanted == net.minecraft.world.item.Items.COMPOSTER ? CompanionComposting.find(c, true) != null
                : wanted == net.minecraft.world.item.Items.FISHING_ROD ? CompanionFishing.about(c, serverLevel)
                : (wanted == net.minecraft.world.item.Items.OBSIDIAN && CompanionObsidian.liesAbout(c, serverLevel, c.work.portal::laid))
                || CompanionPickingSearch.near(c, serverLevel, CompanionPickable.gathered(serverLevel, wanted)) || CompanionOre.liesAbout(c, serverLevel, wanted)
                || CompanionFarming.reapableNear(c, serverLevel, wanted)
                || CompanionChores.about(c, serverLevel, wanted);
        // The natural plan and the own-block fallback ask the same questions: one search answers both (the leaf order's tick).
        java.util.Map<net.minecraft.world.item.Item, Boolean> grownOnce = new java.util.HashMap<>();
        java.util.function.Predicate<net.minecraft.world.item.Item> grows = wanted -> grownOnce.computeIfAbsent(wanted, w -> growsRaw.test(w));
        java.util.function.Predicate<net.minecraft.world.item.Item> roams = wanted -> CompanionMobDrops.near(c, serverLevel, wanted);
        CompanionObtain.Trip trip = new CompanionObtain.Trip(serverLevel.dimension() == net.minecraft.world.level.Level.OVERWORLD ? CompanionPortals.litNear(serverLevel, c.blockPosition()) : null,
                c.errand.away(), CompanionErrand.holdsChunks(c, serverLevel));
        var natural = planObtain(serverLevel, carried, bench, item, count, grows, roams, trip, wanted0, newOnly, false, barren);
        if (!allowOwnBuilds || (!natural.refused() && planResourcesAvailable(serverLevel, natural, grows))) return c.places.withLava(natural);
        var fallback = planObtain(serverLevel, carried, bench, item, count, grows, roams, trip, wanted0, newOnly, true, barren);
        return c.places.withLava(fallback.refused() || fallback.steps().equals(natural.steps()) ? natural : fallback);
    }

    private CompanionObtain.Plan planObtain(ServerLevel serverLevel, List<ItemStack> carried, boolean bench, String item, int count,
            java.util.function.Predicate<net.minecraft.world.item.Item> grows, java.util.function.Predicate<net.minecraft.world.item.Item> roams,
            CompanionObtain.Trip trip, net.minecraft.world.item.Item wanted0, boolean newOnly, boolean ownTargets, java.util.Set<String> barren) {
        Set<net.minecraft.world.item.Item> own = ownItems(serverLevel, wanted0);
        java.util.function.Predicate<net.minecraft.world.item.Item> targetOwn = ownTargets ? own::contains : wanted -> false;
        // In the natural pass a standing block is taken only when it is a source the world grows or drops (a pumpkin, a flower,
        // clay): identity and storage blocks (a wall, a pen, rails, a house of sandstone) wait for the direct-order fallback.
        // In the fallback only the order's own items (and what the world itself gives) may take standing blocks: a pickaxe
        // order does not break the player's iron block for the ingots of its chain.
        java.util.function.Predicate<net.minecraft.world.item.Item> standing = ownTargets
                ? wanted -> own.contains(wanted) || !CompanionPickable.sources(serverLevel, wanted).isEmpty()
                : wanted -> !CompanionPickable.sources(serverLevel, wanted).isEmpty();
        return CompanionObtain.plan(serverLevel, carried, bench, item, count, grows, roams, trip,
                stack -> !c.carriedForPlayer(stack),
                wanted -> standing.test(wanted) ? available(serverLevel, wanted, targetOwn.test(wanted)) : new CompanionReach.Available(0, 0),
                wanted -> whyNot(serverLevel, wanted, targetOwn.test(wanted)),
                wanted -> wanted == net.minecraft.world.item.Items.BUCKET ? CompanionPickUp.emptyBuckets(c, serverLevel) : CompanionObsidian.loose(c, serverLevel, wanted),
                newOnly, barren);
    }

    /**
     * Whether the resources an order names are really about him: wood, loose ground and ores are looked for the way the
     * work itself finds them (not through the site check of {@code grows}, which misses trees beside a house and falling
     * blocks the source table bans). Crops and animals are left to the planner.
     */
    private boolean planResourcesAvailable(ServerLevel serverLevel, CompanionObtain.Plan plan, java.util.function.Predicate<net.minecraft.world.item.Item> grows) {
        for (CompanionObtain.Step step : plan.steps()) {
            switch (step.type()) {
                case "gather_wood" -> { if (!woodAvailable(serverLevel, step.item())) return false; }
                case "gather_dirt" -> { if (!dirtAvailable(serverLevel)) return false; }
                case "gather_loose" -> { if (!looseAvailable(serverLevel, step.item())) return false; }
                case "gather_stone" -> { if (!stoneAvailable(serverLevel)) return false; }
                case "mine_ore" -> {
                    var kind = CompanionOre.Kind.of(step.item());
                    if (kind != null && !grows.test(kind.drop)) return false;
                }
                default -> { }
            }
        }
        return true;
    }

    /** A tree the gather really chops stands in range: not only outside the house site, as the picking's search asks. */
    private boolean woodAvailable(ServerLevel level, String id) {
        net.minecraft.tags.TagKey<net.minecraft.world.level.block.Block> tag = net.minecraft.tags.BlockTags.LOGS;
        if (id != null && !id.isBlank()) {
            var log = itemOf(id);
            if (log == null) return false;
            var kind = CompanionWoodKind.of(BuiltInRegistries.ITEM.getKey(log).toString());
            if (kind != null) tag = kind.blocks;
        }
        java.util.Set<BlockPos> seen = new java.util.HashSet<>();
        for (BlockPos seed : CompanionLogSearch.find(level, c.blockPosition(), CompanionLogSearch.radius(c), tag)) {
            if (seen.contains(seed)) continue;
            java.util.Set<BlockPos> tree = CompanionLogSearch.connected(level, seed, tag);
            seen.addAll(tree);
            if (!tree.isEmpty() && !CompanionBuildings.builtLogs(level, c, tree)
                    && (!c.ownPlacesOnly() || !CompanionBuildings.decorated(level, tree))) return true;
        }
        return false;
    }

    /** Loose ground (sand, gravel and flint out of gravel), the way its dig finds it — not through CompanionPickable, which bans falling blocks. */
    private boolean looseAvailable(ServerLevel level, String id) {
        var ground = CompanionGround.of(id == null ? "" : id);
        if (ground == null || !ground.isLoose()) return false;
        return CompanionObsidian.nearest(c, level, CompanionWaySearch.span(c), ground::matches, c::leashAllows) != null;
    }

    /** Soil about him for a column: a small box under and around his feet, not the whole radius the way search reads. */
    private boolean dirtAvailable(ServerLevel level) {
        BlockPos origin = c.blockPosition();
        for (int dy = -8; dy <= 8; dy++) for (int dx = -8; dx <= 8; dx++) for (int dz = -8; dz <= 8; dz++) {
            BlockPos pos = origin.offset(dx, dy, dz);
            if (CompanionGround.SOIL.matches(level.getBlockState(pos)) && c.leashAllows(pos)) return true;
        }
        return false;
    }

    /** How many scan batches the last {@link #stoneAvailable} asked for (the search stops at the first face). */
    int lastStoneScanBatches;

    /**
     * Natural stone the mine can come at. First the shallow stair the quarry looks for (twelve blocks down); then the mine's
     * own stone search a batch of sections at a time, stopping at the first face the gathering itself would accept — the
     * same rule as gather_stone, no own depth floor: stone six blocks below a sand base is stone he descends to.
     */
    boolean stoneAvailable(ServerLevel level) {
        lastStoneScanBatches = 0;
        if (CompanionQuarry.find(c, 1) != null) return true;
        CompanionStoneSearch search = new CompanionStoneSearch(level, c.blockPosition(), c.getSearchRadius(), CompanionQuarry.mineFloors(c), pos -> c.work.dive.under(level, pos));
        while (true) {
            boolean done = search.scan(level);
            lastStoneScanBatches++;
            for (BlockPos pos : search.results()) if (stoneUsable(level, pos)) return true;
            if (done) return false;
        }
    }

    /** A stone face the gather accepts: safe to dig, exposed (the search's own rule), not the player's build. */
    private boolean stoneUsable(ServerLevel level, BlockPos pos) {
        if (!CompanionWork.isStone(level.getBlockState(pos)) || !c.leashAllows(pos) || !c.work.foundation.allowsDig(level, pos)) return false;
        if (!level.hasChunkAt(pos) || !level.getWorldBorder().isWithinBounds(pos) || CompanionLava.at(level, pos)) return false;
        if (!c.isInWater() && CompanionLava.floods(level, pos, List.of())) return false;
        for (net.minecraft.core.Direction direction : net.minecraft.core.Direction.values()) {
            BlockPos neighbor = pos.relative(direction);
            if (!level.hasChunkAt(neighbor) || CompanionLava.at(level, neighbor)) return false;
        }
        if (CompanionLighting.supportsLight(level, pos) || CompanionQuarry.mineFloor(c, pos)) return false;
        BlockPos above = pos.above();
        if (level.getBlockEntity(above) != null || level.getBlockState(above).is(net.minecraft.world.level.block.Blocks.CRAFTING_TABLE)) return false;
        if (CompanionBuildings.nearCrafted(level, pos)) return false;
        return level.getEntities((net.minecraft.world.entity.Entity) null,
                new net.minecraft.world.phys.AABB(pos).move(0, 1, 0).inflate(0, 0.1D, 0),
                e -> e.isAlive() && ((e instanceof net.minecraft.world.entity.LivingEntity && e != c)
                        || e instanceof net.minecraft.world.entity.item.ItemEntity)).isEmpty();
    }

    private static net.minecraft.world.item.Item itemOf(String id) {
        var key = id == null ? null : ResourceLocation.tryParse(id);
        return key == null ? null : BuiltInRegistries.ITEM.getOptional(key).orElse(null);
    }

    /** The bag as the order sees it: the item's old count is the baseline, and only what came after it is counted. */
    private static List<ItemStack> withoutBaseline(List<ItemStack> carried, String item, int baseline) {
        String id = item == null ? "" : item.trim();
        var tag = id.startsWith("#") ? ResourceLocation.tryParse(id) : null;
        var wanted = tag == null ? ResourceLocation.tryParse(id) : null;
        net.minecraft.world.item.Item itemWanted = wanted == null ? null : BuiltInRegistries.ITEM.getOptional(wanted).orElse(null);
        java.util.Set<net.minecraft.world.item.Item> members = tag == null ? java.util.Set.of() : new java.util.HashSet<>(CompanionItemLookup.members(id));
        List<ItemStack> result = new java.util.ArrayList<>(carried.size());
        int left = baseline;
        for (ItemStack stack : carried) {
            boolean matches = tag != null ? members.contains(stack.getItem()) : itemWanted != null && stack.is(itemWanted);
            if (!matches || left <= 0) { result.add(stack); continue; }
            int cut = Math.min(left, stack.getCount());
            left -= cut;
            if (cut < stack.getCount()) result.add(stack.copyWithCount(stack.getCount() - cut));
        }
        return result;
    }

    /**
     * The items an order takes even where the player set them down: the item asked for, and the block that makes it (a lapis block
     * for lapis). Everything else the chain passes through is a source, and the player's own build keeps it (CompanionPicking).
     */
    private static Set<net.minecraft.world.item.Item> ownItems(ServerLevel level, net.minecraft.world.item.Item ordered) {
        Set<net.minecraft.world.item.Item> own = new HashSet<>();
        if (ordered == null) return own;
        own.add(ordered);
        for (CompanionPickable.Source source : CompanionPickable.storage(level, ordered)) own.add(source.block().asItem());
        return own;
    }

    /**
     * What the world about him really gives of the item by the one search and the one reach answer (CompanionWaySearch,
     * CompanionReach): any block about him that is the item or gives it — hanging in the air as much as lying on the ground —
     * walked to, taken from under his feet, up a column of his soil or across a floor, and the soil a column still asks. Null
     * where the answer is not about blocks (a recipe's or an animal's item), and for leaves, whose own chain sizes their column
     * (CompanionLeaves).
     */
    CompanionReach.Available available(ServerLevel level, net.minecraft.world.item.Item wanted) {
        return available(level, wanted, true);
    }

    /** The same, {@code own} false for an item the chain only passes through: the player's own build keeps its blocks. */
    CompanionReach.Available available(ServerLevel level, net.minecraft.world.item.Item wanted, boolean own) {
        if (wanted == net.minecraft.world.item.Items.OBSIDIAN) return CompanionObsidian.available(c, level, c.work.portal::laid);
        if (CompanionLeaves.isLeaf(BuiltInRegistries.ITEM.getKey(wanted).toString())) {
            CompanionWaySearch.skipped(c.diagnosticTrace(), wanted, "листва — своё дело листвы (CompanionLeaves)");
            return null;
        }
        return CompanionWaySearch.available(c, level, wanted, CompanionPickingSearch.requested(c, level, wanted, own));
    }

    /**
     * Why no block of this item is come at: the nearest one's distance from the one search — «в 6 блоках вверх и 3 вбок»,
     * the real reason, never the first thing that comes to mind. The search itself journals the box it looked through.
     */
    String whyNot(ServerLevel level, net.minecraft.world.item.Item wanted) {
        return whyNot(level, wanted, true);
    }

    /** The same, with the rule of an item the chain only passes through ({@code own} false). */
    String whyNot(ServerLevel level, net.minecraft.world.item.Item wanted, boolean own) {
        // Obsidian is his only where it may be mined: never a portal's frame, never beside lava — and a block the player set down
        // himself is his, the order named it.
        CompanionWaySearch.Mine mine = wanted == net.minecraft.world.item.Items.OBSIDIAN
                ? CompanionObsidian.requested(c, level, c.work.portal::laid)
                : CompanionPickingSearch.requested(c, level, wanted, own);
        BlockPos nearest = CompanionWaySearch.nearestBlock(c, level, wanted, mine);
        if (nearest == null) return "";
        return CompanionReach.distance(c, nearest);
    }
    /** The end of obtain_item: success only by the bag, never by the plan. The count that decided it is journalled. */
    public CompanionActionResult carriedCheck(String item, int count) {
        // «Листва» is no item of its own: a leaf order is met by leaves of any species, counted together.
        if (CompanionLeaves.isFamily(item)) {
            int have = CompanionLeaves.carried(c);
            decide(item, count, have, "Листва");
            obtainBaselines.clear();
            return have >= count ? CompanionActionResult.ok("Готово: «Листва» у меня, " + have + " шт.")
                    : CompanionActionResult.failed("Добыл не всё: «Листва» у меня " + have + " из " + count + ".");
        }
        var id = net.minecraft.resources.ResourceLocation.tryParse(item);
        var wanted = id == null ? null : BuiltInRegistries.ITEM.getOptional(id).orElse(null);
        if (wanted == null) return CompanionActionResult.failed("Не понял, какой предмет проверить.");
        int total = 0;
        for (ItemStack stack : carriedForPlan()) if (stack.is(wanted)) total += stack.getCount();
        // An explicit order counts only what it brought: the bag before it is the baseline, not the answer.
        boolean newOrder = hasObtainBaseline(item) && !"minecraft:obsidian".equals(item);
        int have = newOrder ? obtainGathered(item) : total;
        String name = new ItemStack(wanted).getHoverName().getString();
        decide(item, count, have, name);
        if (have >= count) {
            return CompanionActionResult.ok("Готово: «" + name + "» у меня, " + total + " шт.");
        }
        return CompanionActionResult.failed("Добыл не всё: «" + name + "» у меня " + have + " из " + count + ".");
    }

    /** «order_done» or «order_failed» with the bag's count: what decided the order, in the game log as well as the journal. */
    private void decide(String item, int count, int have, String name) {
        dev.aicompanion.CompanionDiagnostics.event(c.diagnosticTrace(), have >= count ? "order_done" : "order_failed",
                "entity", c.getUUID(), "item", item, "name", name, "asked", count, "have", have);
    }
    /** How many of the item he carries, as obtain_item counts them. */
    public int carriedCount(String item) {
        var id = net.minecraft.resources.ResourceLocation.tryParse(item);
        var wanted = id == null ? null : BuiltInRegistries.ITEM.getOptional(id).orElse(null);
        int have = 0;
        // «logs» is the word of the gather and give orders for wood of any kind.
        // And «stone» for whatever the gathering of stone brings (CompanionGiftKind).
        boolean kind = "logs".equals(item) || "stone".equals(item);
        if (wanted != null || kind) for (ItemStack stack : carriedForPlan()) if (kind ? CompanionGiftKind.matches(c, stack, item) : stack.is(wanted)) have += stack.getCount();
        return have;
    }

    /**
     * How many of the item he really holds: the item itself, and every block that makes it counted for what it gives — a redstone
     * block is nine redstone, a lapis block nine lapis. What an order met by the bag answers with (the owner, 26.11: a redstone
     * block in the bag is no «0 из 4»).
     */
    int carriedOfDrop(ServerLevel level, net.minecraft.world.item.Item wanted) {
        int have = 0;
        List<CompanionPickable.Source> storage = null;
        for (ItemStack stack : carriedForPlan()) {
            if (stack.isEmpty()) continue;
            if (stack.is(wanted)) { have += stack.getCount(); continue; }
            if (storage == null) storage = CompanionPickable.storage(level, wanted);
            for (CompanionPickable.Source source : storage)
                if (stack.is(source.block().asItem())) { have += stack.getCount() * source.yield(); break; }
        }
        return have;
    }
    List<ItemStack> carriedForPlan() {
        List<ItemStack> carried = new java.util.ArrayList<>();
        for (int slot = 0; slot < c.getContainerSize(); slot++) carried.add(c.getItem(slot));
        carried.add(c.getMainHandItem()); carried.add(c.getOffhandItem());
        return carried;
    }
    CompanionReach.Available availableFor(CompanionEntity c, String item) {
        if (!(c.level() instanceof ServerLevel level)) return null;
        var id = net.minecraft.resources.ResourceLocation.tryParse(item == null ? "" : item);
        var wanted = id == null ? null : BuiltInRegistries.ITEM.getOptional(id).orElse(null);
        return wanted == null ? null : available(level, wanted);
    }
    int carriedOfDropOf(CompanionEntity c, String item) {
        if (!(c.level() instanceof ServerLevel level)) return 0;
        var id = net.minecraft.resources.ResourceLocation.tryParse(item == null ? "" : item);
        var wanted = id == null ? null : BuiltInRegistries.ITEM.getOptional(id).orElse(null);
        return wanted == null ? 0 : carriedOfDrop(level, wanted);
    }
}
