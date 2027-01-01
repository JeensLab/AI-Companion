package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BlockItemStateProperties;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

final class CompanionPlacement {
    /** Pitch of the place sound of a block set from his hand, as a player's own placing sounds. */
    static final float PLACE_PITCH = .65F;
    final CompanionEntity c;
    /** The bench the last craft set down, for a caller that takes it again at once; null when none was. */
    BlockPos benchSetDown;
    /** The bench is taken up again at once: a cell that shuts the way back for that while is a last resort, not a refusal. */
    boolean takenUpAtOnce;

    /** The niche cut in the wall of his mine's stairs for a block with no free cell (ticket 170). */
    final CompanionNiche niche;

    CompanionPlacement(CompanionEntity c) { this.c = c; niche = new CompanionNiche(c); }

    /** The recipe needs a bench and one is a few steps away: walk there first, like a player (any recipe, not only the known chains). */
    public boolean benchWalkNeeded(String requestedItemId, int requestedCount) {
        return walksToBench(benchPlan(requestedItemId, requestedCount));
    }

    /** The plan at the bench says walk there: possible at a bench, and the chain makes something on the 3×3 grid. One rule for the order and its test. */
    private static boolean walksToBench(CompanionCrafting.Plan atBench) { return atBench != null && atBench.success() && atBench.needsBench(); }

    /**
     * The plan at the bench he could walk to, or null when there is none to walk to (one in reach, or none known within the trip).
     * One plan, the one at a bench (the other makes a bench first and costs more), answers the whole question: a plan of 64 chests
     * costs 7-15 ms in the tick of the order (#149). Possible at a bench, and the chain makes something at the 3×3 grid,
     * so here it needs a bench set down (or cannot be made without one): walk to the one known.
     */
    CompanionCrafting.Plan benchPlan(String requestedItemId, int requestedCount) {
        if (!(c.level() instanceof ServerLevel serverLevel) || hasCraftingTableNearby()) return null;
        // A fresh look as far as the work's trip to a bench: the player's bench 18 blocks off, or set down a moment ago, is walked to (#268).
        c.places.lookAgainForTables();
        if (c.knownCraftingTables().stream().noneMatch(pos -> pos.distSqr(c.blockPosition()) <= CompanionWork.BENCH_TRIP * CompanionWork.BENCH_TRIP)) return null;
        // At a stonecutter in reach its recipes count here and at the bench alike: stairs are cut here, not made from six at the bench.
        boolean cutter = inReach(Blocks.STONECUTTER) != null;
        return CompanionCrafting.plan(serverLevel, c.companionInventory, requestedItemId, requestedCount, true, cutter);
    }

    public CompanionActionResult craftItemResult(String requestedItemId, int requestedCount) {
        return craftItemResult(requestedItemId, requestedCount, null);
    }

    /** The order of a player's craft: made here, or null when the bench known is to be walked to first. One plan answers both. */
    CompanionActionResult craftUnlessBenchWalk(String requestedItemId, int requestedCount) {
        var atBench = benchPlan(requestedItemId, requestedCount);
        return walksToBench(atBench) ? null : c.forPlayer.making(() -> craftItemResult(requestedItemId, requestedCount, atBench));
    }

    /**
     * atBench: the plan benchPlan made a moment ago in this tick, or null. A plan that succeeds and makes nothing on the 3×3 grid
     * is the same plan here with or without a bench (CompanionBenchTests), so it is not made again.
     */
    private CompanionActionResult craftItemResult(String requestedItemId, int requestedCount, CompanionCrafting.Plan atBench) {
        if (c.hasActiveWorkOrder()) return CompanionActionResult.failed("Сначала нужно завершить или отменить текущую добычу.");
        return craftFromBag(requestedItemId, requestedCount, false, atBench != null && atBench.success() && !atBench.needsBench() ? atBench : null);
    }

    CompanionActionResult craftFromBag(String requestedItemId, int requestedCount) {
        return craftFromBag(requestedItemId, requestedCount, false);
    }

    /**
     * The craft with the 3×3 grid as one more cell. A bag with no free cell and no free hand still leaves the planks of
     * a chain in the grid — that is where a player's ingredients sit while he works — and the block made there has no
     * cell of its own: it stays as the work's grid block and is set down from it. Nothing is made up: the grid is real
     * space, and the block leaves it into the world instead of lying on the ground.
     */
    CompanionActionResult craftFromBag(String requestedItemId, int requestedCount, boolean gridCell) {
        return craftFromBag(requestedItemId, requestedCount, gridCell, null);
    }

    CompanionActionResult craftFromBag(String requestedItemId, int requestedCount, boolean gridCell, CompanionCrafting.Plan ready) {
        if (!(c.level() instanceof ServerLevel serverLevel)) return CompanionActionResult.failed("Крафт доступен только в загруженном мире.");
        BlockPos cutter = inReach(Blocks.STONECUTTER);
        java.util.List<ItemStack> bag = new java.util.ArrayList<>(c.companionInventory);
        if (gridCell) bag.add(ItemStack.EMPTY);
        CompanionCrafting.Plan plan = ready != null ? ready : CompanionCrafting.plan(serverLevel, bag, requestedItemId,
                requestedCount, hasCraftingTableNearby(), cutter != null);
        dev.aicompanion.CompanionDiagnostics.event(c.diagnostics.trace(), "craft_decision", "entity", c.getUUID(),
                "item", requestedItemId, "count", requestedCount, "success", plan.success(), "placeTable", plan.placeTable(), "message", plan.message());
        if (!plan.success()) return recordCraftResult(plan.shortage() ? CompanionActionResult.shortage(plan.message()) : CompanionActionResult.failed(plan.message()));
        // A remembered bench far away is not worth the walk: a player would set down another one from own wood.
        if (plan.placeTable() && !c.newBenchAllowed && c.hasKnownCraftingTableWithin(CompanionToolSense.BENCH_WALK))
            return recordCraftResult(CompanionActionResult.failed("Верстак рядом, но я сейчас не у него. Попроси ещё раз — дойду до него и сделаю."));
        // With a bench already at the base, a bench set down out here is a travelling one: taken along after use.
        boolean fieldBench = plan.placeTable() && c.hasKnownCraftingTable();
        BlockPos tablePosition = plan.placeTable() ? findPlacementPosition(serverLevel, Blocks.CRAFTING_TABLE, c.blockPosition(), pos -> true) : null;
        if (plan.placeTable() && (tablePosition == null
                || !serverLevel.setBlock(tablePosition, Blocks.CRAFTING_TABLE.defaultBlockState(), 3))) {
            return recordCraftResult(CompanionActionResult.failed("Не нашёл свободное безопасное место для верстака. Материалы сохранены."));
        }
        if (tablePosition != null) { c.rememberPlaced(tablePosition); benchSetDown = tablePosition.immutable(); markTemporaryInMine(serverLevel, tablePosition); markKitBench(serverLevel, tablePosition); }
        if (tablePosition != null && fieldBench) c.fieldBenches.add(tablePosition.immutable());
        for (int slot = 0; slot < c.companionInventory.size(); slot++) c.companionInventory.set(slot, plan.inventory().get(slot).copy());
        if (gridCell) {
            // The grid's own cell: whatever the chain left there has no place in the bag, so the work keeps it until the
            // block it is is set down (a stack of another kind is stored on the next end of the work, or lies at his feet).
            ItemStack spare = plan.inventory().get(c.companionInventory.size());
            if (!spare.isEmpty()) {
                ItemStack rest = spare.copy();
                if (!c.storeInCompanionInventory(rest)) c.work.items.keepGridBlock(rest);
            }
        }
        if (tablePosition != null) dev.aicompanion.CompanionDiagnostics.event(c.diagnostics.trace(), "block_placed",
                "entity", c.getUUID(), "block", "minecraft:crafting_table", "position", tablePosition, "reason", "craft_prerequisite");
        c.refreshInventorySummary();
        if (plan.cutter() && tablePosition == null) {
            c.animateAction(3, cutter, new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(requestedItemId))));
            serverLevel.playSound(null, cutter, net.minecraft.sounds.SoundEvents.UI_STONECUTTER_TAKE_RESULT, net.minecraft.sounds.SoundSource.BLOCKS, .7F, 1F);
        } else c.animateAction(tablePosition == null ? 2 : 1, tablePosition == null ? c.blockPosition() : tablePosition,
                tablePosition == null ? new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(requestedItemId))) : new ItemStack(net.minecraft.world.item.Items.CRAFTING_TABLE));
        if (tablePosition != null) {
            var table = Blocks.CRAFTING_TABLE.defaultBlockState(); var sound = table.getSoundType();
            serverLevel.playSound(null, tablePosition, sound.getPlaceSound(), net.minecraft.sounds.SoundSource.BLOCKS, .7F, 1F);
        }
        c.madeAt.put(requestedItemId, c.level().getGameTime());
        c.forPlayer.crafted(requestedItemId, bag, plan.inventory());
        return recordCraftResult(CompanionActionResult.ok((plan.placeTable() ? "Сделал и поставил верстак. " : "")
                + plan.message() + " В сумке: " + c.getStoredItemsSummary() + "."));
    }

    private CompanionActionResult recordCraftResult(CompanionActionResult result) {
        return c.sleep.preparingAutomatically() || c.work.crafting.whole.running() ? result : recordActionResult(result);
    }

    public CompanionActionResult placeBlockResult(String requestedBlockId) {
        return placeBlockNearResult(requestedBlockId, c.blockPosition());
    }

    CompanionActionResult placeBlockNearResult(String requestedBlockId, BlockPos origin) {
        return placeBlockNearResult(requestedBlockId, origin, pos -> true);
    }

    CompanionActionResult placeBlockNearResult(String requestedBlockId, BlockPos origin, java.util.function.Predicate<BlockPos> allowed) {
        if (!(c.level() instanceof ServerLevel serverLevel)) return CompanionActionResult.failed("Не могу поставить блок без загруженного мира.");
        ResourceLocation blockId = ResourceLocation.tryParse(requestedBlockId.trim());
        if (blockId == null) return recordActionResult(CompanionActionResult.failed("Не понял ID блока."));
        Block block = BuiltInRegistries.BLOCK.getOptional(blockId).orElse(null);
        if (block == null || block == Blocks.AIR) return recordActionResult(CompanionActionResult.failed("Неизвестный или пустой блок: " + blockId + "."));
        ItemStack item = findBlockItem(block);
        if (item == null) return recordActionResult(CompanionActionResult.failed("У меня в сумке нет блока " + blockId + "."));
        BlockPos position = findPlacementPosition(serverLevel, block, origin, allowed);
        boolean twoHigh = block.defaultBlockState().hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF), twoCells = twoHigh || block.defaultBlockState().hasProperty(BedBlock.PART);
        // As a player's own placing does (BlockItem.place): the block and its block entity take the data the item carries.
        BlockState carried = item.getOrDefault(DataComponents.BLOCK_STATE, BlockItemStateProperties.EMPTY).apply(block.defaultBlockState());
        // The way up is searched for again only for the second cell.
        BlockState state = position == null ? null : !twoCells ? carried : stateAt(serverLevel, carried, position, allowed, CompanionMiningNavigation.provenReturnHeight(c));
        // As DoubleHighBlockItem does: the upper half of tall grass would go by itself and break the lower half of the door with it.
        if (state != null && twoHigh) serverLevel.setBlock(position.above(), Blocks.AIR.defaultBlockState(), 27);
        if (state == null || !serverLevel.setBlock(position, state, 3)) {
            return recordActionResult(CompanionActionResult.failed("Не нашёл безопасное место для " + blockId + " рядом со мной."));
        }
        BlockItem.updateCustomBlockEntityTag(serverLevel, null, position, item);
        var blockEntity = serverLevel.getBlockEntity(position);
        if (blockEntity != null) { blockEntity.applyComponentsFromItemStack(item); blockEntity.setChanged(); }
        // The head of a bed and the upper half of a door or a tall plant are set by the block itself.
        if (twoCells) block.setPlacedBy(serverLevel, position, state, c, item);
        c.animateAction(1, position, item);
        c.lastPlacedPosition = position.immutable();
        c.lastPlacedTick = serverLevel.getGameTime();
        c.rememberPlaced(position);
        markTemporaryInMine(serverLevel, position);
        dev.aicompanion.CompanionDiagnostics.event(c.diagnostics.trace(), "block_placed", "entity", c.getUUID(),
                "block", blockId, "position", position, "reason", "place_block");
        item.shrink(1);
        c.refreshInventorySummary();
        var placedSound = block.defaultBlockState().getSoundType();
        serverLevel.playSound(null, position, placedSound.getPlaceSound(), net.minecraft.sounds.SoundSource.BLOCKS, .7F, 1F);
        return recordActionResult(CompanionActionResult.ok("Поставил " + blockId + ". В сумке: " + c.getStoredItemsSummary() + "."));
    }

    /** Whether a block of this kind could be set down here now; nothing is placed and nothing goes into the journal. */
    boolean canPlaceNear(String requestedBlockId, BlockPos origin, java.util.function.Predicate<BlockPos> allowed) {
        return c.level() instanceof ServerLevel level && findPlacementPosition(level, BuiltInRegistries.BLOCK.get(ResourceLocation.parse(requestedBlockId)), origin, allowed) != null;
    }

    public CompanionActionResult recordActionResult(CompanionActionResult result) {
        c.lastTaskSucceeded = result.success();
        c.getEntityData().set(CompanionEntity.DATA_LAST_TASK_RESULT, result.message());
        if (result.status() != CompanionActionResult.Status.ACCEPTED) c.noteDeed(result.message(), result.success());
        dev.aicompanion.CompanionDiagnostics.event(c.diagnostics.trace(), "engine_result", "entity", c.getUUID(),
                "success", result.success(), "status", result.status(), "message", result.message());
        return result;
    }

    public boolean hasCraftingTableNearby() { return inReach(Blocks.CRAFTING_TABLE) != null; }

    /**
     * A stonecutter a few steps away (as far as a bench is walked to) pays for the walk when the item comes out of less there,
     * or is not made at all without it: stairs, not slabs or walls, which the bench makes as cheaply.
     */
    BlockPos cutterWalk(String requestedItemId, int requestedCount) {
        if (!(c.level() instanceof ServerLevel level) || inReach(Blocks.STONECUTTER) != null) return null;
        BlockPos cutter = nearest(Blocks.STONECUTTER, CompanionToolSense.BENCH_WALK);
        if (cutter == null) return null;
        boolean bench = hasCraftingTableNearby() || c.hasKnownCraftingTableWithin(CompanionToolSense.BENCH_WALK);
        var cut = CompanionCrafting.plan(level, c.companionInventory, requestedItemId, requestedCount, bench, true);
        if (!cut.success() || !cut.cutter()) return null;
        var plain = CompanionCrafting.plan(level, c.companionInventory, requestedItemId, requestedCount, bench, false);
        return !plain.success() || left(cut.inventory()) > left(plain.inventory()) ? cutter : null;
    }

    /** The nearest block of this kind within so many blocks across and four up or down, as a stonecutter or a grindstone is looked for. */
    BlockPos nearest(Block block, int far) {
        BlockPos origin = c.blockPosition(), found = null;
        for (BlockPos pos : BlockPos.betweenClosed(origin.offset(-far, -4, -far), origin.offset(far, 4, far)))
            if (c.level().hasChunkAt(pos) && c.level().getBlockState(pos).is(block) && (found == null || pos.distSqr(origin) < found.distSqr(origin))) found = pos.immutable();
        return found;
    }

    private static int left(java.util.List<ItemStack> bag) { return bag.stream().mapToInt(ItemStack::getCount).sum(); }

    /** The block of this kind he can work at from where he stands, as a player at a bench: in reach and in sight. */
    BlockPos inReach(Block block) {
        BlockPos origin = c.blockPosition();
        for (BlockPos pos : BlockPos.betweenClosed(origin.offset(-4, -2, -4), origin.offset(4, 2, 4)))
            if (reaches(pos, block)) return pos.immutable();
        return null;
    }

    /** This block, if it is of the kind, in reach and in sight: the one he chose, when others of its kind stand nearer. */
    boolean reaches(BlockPos pos, Block block) {
        if (!c.level().hasChunkAt(pos) || !c.level().getBlockState(pos).is(block) || c.distanceToSqr(pos.getCenter()) > 3.2 * 3.2) return false;
        // Walking targets are chosen by the view from a cell's centre. Standing a few hundredths off it
        // must not turn "I am at the bench" into "cannot reach the bench" (game log 22.10, a step beside the bench).
        Vec3 centredEye = Vec3.atBottomCenterOf(c.blockPosition()).add(0, c.getEyeHeight(), 0);
        if (!seesBlock(c.getEyePosition(), pos) && !(c.onGround() && seesBlock(centredEye, pos))) return false;
        if (!c.level().isClientSide) c.rememberObserved(pos);
        return true;
    }
    /** A bench in plain sight within the walk is remembered like one stood next to: the plan walks to it instead of hunting a tree for a new one. */
    boolean seesCraftingTableWithin(int blocks) {
        BlockPos origin = c.blockPosition();
        for (BlockPos pos : BlockPos.betweenClosed(origin.offset(-blocks, -3, -blocks), origin.offset(blocks, 3, blocks))) {
            if (pos.distSqr(origin) > (double) blocks * blocks || !c.level().hasChunkAt(pos) || !c.level().getBlockState(pos).is(Blocks.CRAFTING_TABLE)) continue;
            if (seesBlock(c.getEyePosition(), pos)) { c.rememberObserved(pos.immutable()); return true; }
        }
        return false;
    }
    private boolean seesBlock(Vec3 eye, BlockPos pos) { return seesBlock(c, eye, pos); }

    /** Like a player: a bench or chest is usable when any face turned to the eye can be looked at, not only its exact centre. */
    static boolean seesBlock(net.minecraft.world.entity.Entity viewer, Vec3 eye, BlockPos pos) {
        Vec3 center = pos.getCenter();
        Vec3[] points = {center, center.add(0, .45, 0), center.add(Math.signum(eye.x - center.x) * .45, 0, 0),
                center.add(0, 0, Math.signum(eye.z - center.z) * .45), center.add(0, -.45, 0)};
        for (Vec3 point : points) {
            var hit = viewer.level().clip(new net.minecraft.world.level.ClipContext(eye, point,
                    net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, viewer));
            if (hit.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK && hit.getBlockPos().equals(pos)) return true;
        }
        return false;
    }
    private ItemStack findBlockItem(Block block) {
        for (ItemStack stack : c.companionInventory) {
            if (!stack.isEmpty() && stack.getItem() instanceof BlockItem blockItem && blockItem.getBlock() == block) return stack;
        }
        for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND}) {
            ItemStack stack = c.getItemBySlot(slot);
            if (!stack.isEmpty() && stack.getItem() instanceof BlockItem blockItem && blockItem.getBlock() == block) return stack;
        }
        // A block made in the grid and left there for lack of a cell is set down from the grid itself.
        ItemStack grid = c.work.items.gridBlock();
        return !grid.isEmpty() && grid.getItem() instanceof BlockItem blockItem && blockItem.getBlock() == block ? grid : null;
    }

    /** A bench or a furnace: what he sets down in his mine for a while and takes up again. */
    private static boolean isWorkBlock(Block block) { return block == Blocks.CRAFTING_TABLE || block == Blocks.FURNACE; }

    /**
     * A bench or a furnace the expedition sets down in its mine is a temporary block of it: out of the way it comes up by hand when it shuts the
     * walk. One set down on a player's order or for another work is not the expedition's to take.
     */
    /** A bench a long goal sets down to craft is one the expedition takes along; none else is (CompanionExpeditionBench). */
    private void markKitBench(ServerLevel level, BlockPos cell) {
        if (c.getOwnerId() != null && CompanionAgendaDiamonds.goalRuns(level.getServer(), c.getOwnerId())) c.mineSite().kitBench(cell);
    }

    private void markTemporaryInMine(ServerLevel level, BlockPos cell) {
        if (!c.work.expedition.active() || !isWorkBlock(level.getBlockState(cell).getBlock())) return;
        if (CompanionMineSite.mineCells(c.mineSite()).contains(cell)) c.mineSite().temporary(cell);
    }

    /** A cell {@code dy} blocks above or below his feet that a block of his can go in from where he is: two up or down only as near as a player reaches. */
    static boolean inReach(CompanionEntity c, BlockPos pos, int dy) { return c.distanceToSqr(pos.getCenter()) <= (Math.abs(dy) == 2 ? 3.2 * 3.2 : 16); }

    /** Nothing but the cell itself stands on the line from his eyes to its centre. */
    static boolean lineClear(ServerLevel level, CompanionEntity c, BlockPos pos) {
        var hit = level.clip(new net.minecraft.world.level.ClipContext(c.getEyePosition(), pos.getCenter(),
                net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, c));
        return hit.getType() == net.minecraft.world.phys.HitResult.Type.MISS || hit.getBlockPos().equals(pos);
    }

    /**
     * Sets a block of his own from the stack in his hand as a player sets one: the block in the cell, the gesture, one taken
     * from the stack, the swing, the place sound and the game's block-place event. False when the game refused the cell; the
     * caller says what that means for its order and does what follows (a placed mark, cooldown, status).
     */
    static boolean placeHeldBlock(ServerLevel level, CompanionEntity c, BlockPos cell, BlockState state, ItemStack held,
                                  boolean remember, boolean event, float pitch) {
        if (!level.setBlock(cell, state, 3)) return false;
        playedPlacement(level, c, cell, state, held, remember, event, pitch);
        return true;
    }

    /**
     * The player's side of a block already set (a door and its half, a bed and its head, checked together first): gesture,
     * one from the stack, swing, place sound and the game's block-place event.
     */
    static void playedPlacement(ServerLevel level, CompanionEntity c, BlockPos cell, BlockState state, ItemStack held,
                                boolean remember, boolean event, float pitch) {
        c.animateAction(1, cell, held);
        if (remember) c.rememberPlaced(cell);
        held.shrink(1);
        c.setChanged();
        c.swing(InteractionHand.MAIN_HAND);
        level.playSound(null, cell, state.getSoundType().getPlaceSound(), SoundSource.BLOCKS, pitch, 1F);
        if (event) level.gameEvent(c, GameEvent.BLOCK_PLACE, cell);
    }

    BlockPos findPlacementPosition(ServerLevel serverLevel, Block block, BlockPos origin, java.util.function.Predicate<BlockPos> allowed) {
        if (c.autonomy().running() && (isWorkBlock(block) || block instanceof net.minecraft.world.level.block.ChestBlock))
            allowed = allowed.and(c.autonomy().outsideReadingRoom());
        BlockState state = block.defaultBlockState();
        int returnHeight = CompanionMiningNavigation.provenReturnHeight(c);
        BlockPos shutting = null;
        // Where he stands and a block up or down first; only then as high or as low as a player reaches (marathon 23.10, «долина»:
        // in a crack of the ravine the bench took the one cell beside him, the furnace found no room, though the top of the bench
        // was right in front of his face).
        for (int dy : new int[]{0, -1, 1, 2, -2}) for (int radius = 1; radius <= 3; radius++) {
            for (int dx = -radius; dx <= radius; dx++) for (int dz = -radius; dz <= radius; dz++) {
                if (Math.max(Math.abs(dx), Math.abs(dz)) != radius) continue;
                BlockPos pos = origin.offset(dx, dy, dz);
                if (!room(serverLevel, pos, allowed)) continue;
                if (!serverLevel.getBlockState(pos.below()).isFaceSturdy(serverLevel, pos.below(), Direction.UP)) continue;
                if (!state.canSurvive(serverLevel, pos)) continue;
                if (!inReach(c, pos, dy)) continue;
                if (!lineClear(serverLevel, c, pos)) continue;
                if (block instanceof net.minecraft.world.level.block.ChestBlock) {
                    if (!serverLevel.getBlockState(pos.above()).getCollisionShape(serverLevel, pos.above()).isEmpty()) continue;
                    boolean adjacentChest = false;
                    for (Direction direction : Direction.Plane.HORIZONTAL) if (serverLevel.getBlockState(pos.relative(direction)).getBlock() instanceof net.minecraft.world.level.block.ChestBlock) adjacentChest = true;
                    if (adjacentChest) continue;
                }
                if (!unoccupied(serverLevel, pos) || stateAt(serverLevel, block.defaultBlockState(), pos, allowed, returnHeight) == null) continue;
                if (!CompanionMiningNavigation.preservesReturnOnPlacement(c, pos, returnHeight)) {
                    if (takenUpAtOnce && shutting == null) shutting = pos.immutable();
                    continue;
                }
                return pos.immutable();
            }
        }
        return shutting;
    }

    /** A cell that takes a part of a block of his: free, dry and none of the cells kept for something else. */
    private boolean room(ServerLevel level, BlockPos pos, java.util.function.Predicate<BlockPos> allowed) {
        if (!allowed.test(pos)) return false;
        // Not on the cell his own stairs begin from or on a step of them: a bench there shut his way back up (marathon, 15 s on the stairs).
        // A step dug already has left quarrySoil, but the block it stands on is still in quarrySupports.
        if (pos.equals(c.work.exitCell) || c.work.quarrySoil.contains(pos) || c.work.quarrySupports.contains(pos.below())) return false;
        // Not on a stump of the tree he fells: a bench set there for his axe took the dark oak's square (in game 09.11).
        if (c.replant.awaits(pos)) return false;
        if (!level.hasChunkAt(pos) || !level.getBlockState(pos).canBeReplaced()) return false;
        // Not on top of a bench in his mine: in a one-cell pocket that block hides the bench from his eyes and he can no longer craft at it.
        if (c.work.expedition.active() && level.getBlockState(pos.below()).is(Blocks.CRAFTING_TABLE) || shuts(level, pos.below())) return false;
        return level.getFluidState(pos).isEmpty() && level.getWorldBorder().isWithinBounds(pos);
    }

    /**
     * A bench or a furnace sunk in the ground is used only from above, and a block on top shuts it away (seed 314159, 30.12: his furnace stood on his own
     * bench, and with three ingots in the bag he could not get to it). With a side open it takes a block on top.
     */
    private static boolean shuts(ServerLevel level, BlockPos station) {
        BlockState state = level.getBlockState(station);
        return (state.is(Blocks.CRAFTING_TABLE) || state.getBlock() instanceof net.minecraft.world.level.block.AbstractFurnaceBlock)
                && Direction.Plane.HORIZONTAL.stream().allMatch(side -> level.getBlockState(station.relative(side)).isFaceSturdy(level, station.relative(side), side.getOpposite()));
    }

    /** Air, or one layer of snow: the game puts a player's block in its place (SnowLayerBlock.canBeReplaced). */
    static boolean bare(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return state.isAir() || state.is(Blocks.SNOW) && state.getValue(SnowLayerBlock.LAYERS) == 1;
    }

    /** Nobody stands in the cell. In his mine only what blocks building counts: a mob or the player, not an item lying there (a stone on every step of his stairs). */
    private boolean unoccupied(ServerLevel level, BlockPos pos) {
        boolean inMine = c.work.expedition.active();
        return !c.getBoundingBox().intersects(new AABB(pos)) && level.getEntities(c, new AABB(pos), entity -> net.minecraft.world.entity.EntitySelector.NO_SPECTATORS.test(entity) && !(inMine && entity instanceof ItemEntity)).isEmpty();
    }

    /**
     * The state to set at this cell, or null when the other cell of a bed, a door or a tall plant has no room. Which half stands here and
     * where the other goes is decided here, whatever the item's own data says: the other half is set where the room was checked.
     */
    private BlockState stateAt(ServerLevel level, BlockState state, BlockPos pos, java.util.function.Predicate<BlockPos> allowed, int returnHeight) {
        if (state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF))
            return takesPart(level, pos.above(), allowed, returnHeight) ? state.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.LOWER) : null;
        if (!state.hasProperty(BedBlock.PART)) return state;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos head = pos.relative(side);
            if (takesPart(level, head, allowed, returnHeight) && level.getBlockState(head.below()).isFaceSturdy(level, head.below(), Direction.UP))
                return state.setValue(BedBlock.PART, BedPart.FOOT).setValue(BedBlock.FACING, side);
        }
        return null;
    }

    /** The second cell of a two-cell block. */
    private boolean takesPart(ServerLevel level, BlockPos pos, java.util.function.Predicate<BlockPos> allowed, int returnHeight) {
        return room(level, pos, allowed) && unoccupied(level, pos) && CompanionMiningNavigation.preservesReturnOnPlacement(c, pos, returnHeight);
    }
}
