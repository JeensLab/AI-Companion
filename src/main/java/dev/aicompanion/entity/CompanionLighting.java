package dev.aicompanion.entity;

import dev.aicompanion.CompanionDiagnostics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.HitResult;

/** Real torches from the bag, for a dark path: no replacement of blocks, no chat, no free items. */
public final class CompanionLighting {
    /** Keep the floor and walls carrying existing path lights, including lights placed by the player. */
    static boolean supportsLight(net.minecraft.world.level.Level level, BlockPos pos) {
        for (Direction side : Direction.values()) {
            var state = level.getBlockState(pos.relative(side));
            if (side == Direction.UP && state.is(Blocks.TORCH)) return true;
            if (state.is(Blocks.WALL_TORCH) && state.getValue(net.minecraft.world.level.block.WallTorchBlock.FACING) == side) return true;
        }
        return false;
    }
    public static final int DARK = 7, MINE_DARK = 2, SPACING = 6, COOLDOWN = 20 * 3;
    private final CompanionEntity owner;
    private long nextPlacement;
    private int freeTicks;
    /** The bag that a torch could not be made from; 0: none. */
    private int refusedBag;
    /**
     * Where the last torch went, and the spots its torches did not stay in (ticket 125: the stairs took it off the next step and it went back
     * there 65 times). Kept in memory only, the last few.
     */
    private BlockPos lastPlaced;
    private final java.util.SequencedSet<BlockPos> lost = new java.util.LinkedHashSet<>();
    private static final int LOST_KEPT = 8;

    CompanionLighting(CompanionEntity owner) { this.owner = owner; }

    void tick() {
        if (owner.hasActiveWorkOrder() || owner.isGatheringTask()) freeTicks = 0; else freeTicks++;
        if (owner.tickCount % 20 != 0 || !(owner.level() instanceof ServerLevel level)
                || !owner.canCollectItems() || !owner.onGround() || owner.isSelfRescuing() || owner.getTarget() != null
                || !(owner.isFollowing() || owner.isRoaming() || owner.hasActiveWorkOrder() || owner.autonomy().staysAtWork())
                || owner.getOwnerPlayer() == null || level.getGameTime() < nextPlacement || !dark(level) || owner.creeperGuard.nearby(CompanionLoot.CREEPER_NEAR)) return;
        if (lastPlaced != null && !level.hasChunkAt(lastPlaced)) lastPlaced = null;
        if (lastPlaced != null && !level.getBlockState(lastPlaced).is(Blocks.TORCH)) {
            lost.add(lastPlaced);
            if (lost.size() > LOST_KEPT) lost.removeFirst();
            lastPlaced = null;
        }
        BlockPos place = place(level);
        if (place == null) return;
        int slot = torchSlot();
        // Do not consume a just-completed order's coal before its workId result is observed.
        // A long goal owns his sticks and coal: its smelt and crafts need them.
        // Torches a building under way sets aside are no path lights: crafting more of them for the path would only be crafting again and again.
        if (slot < 0 && freeTicks >= 100 && torches() + 4 > owner.work.buildingNeeds(Items.TORCH) && hasFuel() && hasStickMaterials() && !CompanionAgenda.suppressesDeeds(owner)) {
            // A cell for the planks and the torches is made as for any craft (ticket 455); the mine's own stock keeps to makeTorches alone.
            if (bagStamp() != refusedBag) owner.freeCell.forCraft("minecraft:torch", 4, owner.hasCraftingTableNearby());
            if (makeTorches(level)) slot = torchSlot();
            if (slot < 0) nextPlacement = level.getGameTime() + COOLDOWN;
        }
        if (slot < 0) return;
        // The one layer of snow that place() lets through gives way to the torch, as it does under a player's hand.
        if (level.getBlockState(place).is(Blocks.SNOW)) level.removeBlock(place, false);
        var state = Blocks.TORCH.defaultBlockState();
        if (!level.isEmptyBlock(place) || !state.canSurvive(level, place) || !level.setBlock(place, state, 3)) return;
        owner.getItem(slot).shrink(1); owner.setChanged(); owner.forPlayer.used(new ItemStack(Items.TORCH));
        owner.animateAction(1, place, new ItemStack(Items.TORCH));
        var sound = state.getSoundType();
        level.playSound(null, place, sound.getPlaceSound(), SoundSource.BLOCKS, .7F, 1F);
        nextPlacement = level.getGameTime() + COOLDOWN;
        lastPlaced = place;
        CompanionDiagnostics.event(owner.diagnosticTrace(), "path_torch_placed", "entity", owner.getUUID(), "position", place,
                "brightness", level.getMaxLocalRawBrightness(owner.blockPosition()));
    }

    /**
     * Four torches from the bag, made only when they can be: a refusal (a full bag, ticket 447: 366 of them) is no result of any
     * order, and nothing is asked again until the bag changes.
     */
    boolean makeTorches(ServerLevel level) {
        int bag = bagStamp();
        if (bag == refusedBag) return false;
        if (!CompanionCrafting.plan(level, owner.companionInventory, "minecraft:torch", 4, owner.hasCraftingTableNearby(), false).success()) {
            refusedBag = bag;
            return false;
        }
        return owner.craftFromBag("minecraft:torch", 4).success();
    }
    private int bagStamp() {
        int stamp = 1;
        for (ItemStack stack : owner.companionInventory) stamp = 31 * stamp + 31 * ItemStack.hashItemAndComponents(stack) + stack.getCount();
        return stamp;
    }

    /**
     * Underground on the diamond mine a torch goes down only near light 0, the one light monsters spawn in: the old light 7 laid one
     * every three steps, forty-odd on each way down, and the stock was gone in the tunnels. Two, not one: the cell beside him is a block darker.
     */
    public boolean dark(ServerLevel level) {
        return level.getMaxLocalRawBrightness(owner.blockPosition()) <= (owner.work.expedition.underground() ? MINE_DARK : DARK);
    }
    private boolean hasFuel() {
        for (int slot = 0; slot < owner.getContainerSize(); slot++) if (owner.getItem(slot).is(ItemTags.COALS) && !owner.carriedForPlayer(owner.getItem(slot))) return true;
        return false;
    }
    /** The torches an unfinished building still takes are its material, not path lights: only those above that count may be put down. */
    private int torchSlot() {
        for (int slot = 0; slot < owner.getContainerSize(); slot++) if (spare(owner.getItem(slot)) > 0) return torches() > owner.work.buildingNeeds(Items.TORCH) ? slot : -1;
        return -1;
    }
    private int torches() {
        int count = 0;
        for (int slot = 0; slot < owner.getContainerSize(); slot++) count += spare(owner.getItem(slot));
        // Made for the player and not on the way to them yet: a «стой» came between.
        return Math.min(count, owner.carriedCount("minecraft:torch") - owner.forPlayer.kept("minecraft:torch"));
    }
    /** Torches of the stack that are his to put down: not those he is bringing to the player (CompanionHandOver.reserved). */
    private int spare(ItemStack stack) {
        return stack.is(Items.TORCH) && !owner.carriedForPlayer(stack) ? stack.getCount() - owner.work.handOver.reserved(stack) : 0;
    }
    private boolean hasStickMaterials() {
        int planks = 0;
        for (int slot = 0; slot < owner.getContainerSize(); slot++) {
            var stack = owner.getItem(slot);
            if (owner.carriedForPlayer(stack)) continue;
            if (stack.is(Items.STICK) || stack.is(ItemTags.LOGS)) return true;
            if (stack.is(ItemTags.PLANKS)) planks += stack.getCount();
        }
        return planks >= 2;
    }
    private BlockPos place(ServerLevel level) {
        BlockPos here = owner.blockPosition();
        java.util.List<BlockPos> torches = new java.util.ArrayList<>();
        int scan = SPACING + 2; // A candidate can be two blocks closer to an existing torch than Oleg is.
        for (BlockPos pos : BlockPos.betweenClosed(here.offset(-scan,-3,-scan), here.offset(scan,3,scan))) {
            if (!level.hasChunkAt(pos)) continue;
            var state = level.getBlockState(pos);
            if (state.is(Blocks.TORCH) || state.is(Blocks.WALL_TORCH) || state.is(Blocks.SOUL_TORCH) || state.is(Blocks.SOUL_WALL_TORCH)) {
                torches.add(pos.immutable());
                if (pos.distSqr(here) < SPACING * SPACING) return null;
            }
        }
        for (int radius = 1; radius <= 2; radius++) for (Direction side : Direction.Plane.HORIZONTAL) for (int dy : new int[]{0,-1,1}) {
            BlockPos pos = here.relative(side, radius).above(dy);
            if (!level.hasChunkAt(pos) || !level.getWorldBorder().isWithinBounds(pos) || !CompanionPlacement.bare(level, pos)
                    || !level.getFluidState(pos).isEmpty() || !Blocks.TORCH.defaultBlockState().canSurvive(level, pos) || lost.contains(pos)) continue;
            if (owner.work.buildingGround(pos) || owner.work.buildPlans.occupied(pos) || owner.work.portal.holds(pos)) continue;
            // The plank house and the foundation have no plan on the board. The house keeps its ground also while it is left unfinished.
            if (owner.work.house.blocksLeft() && owner.work.house.holds(pos) || owner.work.foundation.holds(pos)) continue;
            if (torches.stream().anyMatch(torch -> torch.distSqr(pos) < SPACING * SPACING)) continue;
            var hit = level.clip(new ClipContext(owner.getEyePosition(), pos.getCenter(), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, owner));
            if (hit.getType() == HitResult.Type.MISS) return pos.immutable();
        }
        return null;
    }
}
