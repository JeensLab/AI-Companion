package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BrewingStandBlockEntity;
import net.minecraft.world.level.block.state.properties.ChestType;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

/** What a brew finds about him: the stand to use and its fire, the chests its materials may come from. */
final class CompanionBrewPlaces {
    /** How far a standing stand is looked for and how far a chest of his own may be. */
    static final int STAND_NEAR = 24;
    private static final int CHEST_NEAR = 32, HOME_FROM = 64;

    private CompanionBrewPlaces() { }

    /** The chests of the home and those he set down himself; no other chest of the player's is opened for this. */
    static List<BlockPos> chests(CompanionWork w, ServerLevel level) {
        CompanionEntity c = w.owner;
        var found = new LinkedHashSet<BlockPos>();
        var home = c.places.home();
        if (home != null && !home.guessed() && home.pos().closerThan(c.blockPosition(), HOME_FROM)) {
            w.chests.homePos = home.pos();
            for (BlockPos pos : w.chests.blockEntitiesNear(level, home.pos(), CompanionHomeTrip.HOME_RADIUS))
                if (CompanionHaulHome.ofTheHome(w, pos)) found.add(pos.immutable());
        }
        for (BlockPos pos : c.placedByMe("minecraft:chest")) if (pos.closerThan(c.blockPosition(), CHEST_NEAR)) found.add(pos);
        // A double chest is one: its other half is left out.
        found.removeIf(pos -> {
            if (!level.hasChunkAt(pos) || CompanionContainers.chestAt(level, pos) == null) return true;
            var state = level.getBlockState(pos);
            return state.hasProperty(ChestBlock.TYPE) && state.getValue(ChestBlock.TYPE) == ChestType.RIGHT
                    && found.contains(pos.relative(ChestBlock.getConnectedDirection(state)));
        });
        return new ArrayList<>(found);
    }

    private static int fuel(BrewingStandBlockEntity brewer) { return brewer.saveWithoutMetadata(brewer.getLevel().registryAccess()).getByte("Fuel"); }
    static int brewTime(BrewingStandBlockEntity brewer) { return brewer.saveWithoutMetadata(brewer.getLevel().registryAccess()).getShort("BrewTime"); }

    static int charges(BrewingStandBlockEntity brewer) {
        return brewer == null ? 0 : fuel(brewer) + 20 * brewer.getItem(4).getCount();
    }

    /** The nearest stand with nobody's bottles, ingredient or brew in it, by the block entities of the loaded chunks about him. */
    static BlockPos freeStand(CompanionWork w, ServerLevel level) {
        BlockPos from = w.owner.blockPosition(), found = null;
        for (int x = from.getX() - STAND_NEAR >> 4; x <= from.getX() + STAND_NEAR >> 4; x++)
            for (int z = from.getZ() - STAND_NEAR >> 4; z <= from.getZ() + STAND_NEAR >> 4; z++) {
                var chunk = level.getChunkSource().getChunkNow(x, z);
                if (chunk == null) continue;
                for (var entry : chunk.getBlockEntities().entrySet()) {
                    BlockPos pos = entry.getKey();
                    if (!(entry.getValue() instanceof BrewingStandBlockEntity brewer) || !pos.closerThan(from, STAND_NEAR)
                            || found != null && pos.distSqr(from) >= found.distSqr(from)) continue;
                    boolean free = brewTime(brewer) == 0 && (brewer.getItem(4).isEmpty() || fuel(brewer) >= 2);
                    for (int slot = 0; slot < 4; slot++) free &= brewer.getItem(slot).isEmpty();
                    if (free) found = pos.immutable();
                }
            }
        return found;
    }
}
