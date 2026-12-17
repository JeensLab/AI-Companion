package dev.aicompanion.entity;

import static dev.aicompanion.entity.CompanionObsidian.*;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * What the obsidian order may count and mine: the blocks of the game's own kinds about him, the ones the player set down, and
 * the water and lava a block asks. Split from the order itself so both stay within the size budget.
 */
final class CompanionObsidianSearch {
    private CompanionObsidianSearch() { }

    static boolean takesObsidian(ItemStack stack) { return !stack.isEmpty() && stack.isCorrectToolForDrops(Blocks.OBSIDIAN.defaultBlockState()); }

    static CompanionObsidian.Loose loose(CompanionEntity c, ServerLevel level, Item bucket) {
        int reach = 0, fetch = 0;
        boolean sight = false;
        int radius = c.getSearchRadius();
        for (ItemEntity drop : level.getEntitiesOfClass(ItemEntity.class, new AABB(c.blockPosition()).inflate(radius))) {
            if (!drop.isAlive() || !drop.getItem().is(bucket) || !CompanionPickUp.pickable(drop, c.getOwnerId())) continue;
            if (c.reachesItem(drop)) { reach += drop.getItem().getCount(); continue; }
            if (drop.distanceToSqr(c.position()) > (double) radius * radius) continue;
            // A cell to take it from is a bucket he walks to; seen with none at all, it is named when nothing else is to be had.
            if (!standsFor(c, drop).isEmpty()) { fetch += drop.getItem().getCount(); continue; }
            if (c.hasLineOfSight(drop)) sight = true;
        }
        return new CompanionObsidian.Loose(reach, fetch, sight);
    }

    /**
     * The cells he can take this drop from, as his pickup does (CompanionLoot.tickChase): standing on the floor or swimming, the
     * drop within the reach of his hand. Empty when no cell near it is one.
     */
    static Set<BlockPos> standsFor(CompanionEntity c, ItemEntity drop) {
        Set<BlockPos> stands = new HashSet<>();
        BlockPos center = drop.blockPosition();
        for (int dy = drop.isInWater() ? 0 : -2; dy <= 1; dy++) for (int ox = -1; ox <= 1; ox++) for (int oz = -1; oz <= 1; oz++) {
            BlockPos cell = center.offset(ox, dy, oz);
            if (CompanionMiningNavigation.pickupStand(c, cell) && c.loot.touches(Vec3.atBottomCenterOf(cell), drop)) stands.add(cell.immutable());
        }
        return stands;
    }

    /** «Вижу рядом вёдра лавы и воды, но не дотянуться — подойди ближе, я подберу.»: the buckets are there, his hand is not. */
    static String unreached(boolean lava, boolean water) {
        String what = lava && water ? "вёдра лавы и воды" : lava ? "ведро лавы" : "ведро воды";
        return "Вижу рядом " + what + ", но не дотянуться — подойди ближе, я подберу.";
    }

    /**
     * «Сумка забита — ведро лавы осталось лежать рядом: некуда его взять.»: a bucket the plan counted lies within his hand, but
     * the bag has no room for it, so it stays where it was dropped — named honestly, never «Не нашёл лавы рядом» over it.
     */
    static String bagFullLying(boolean lava, boolean water) {
        String what = lava && water ? "вёдра лавы и воды" : lava ? "ведро лавы" : "ведро воды";
        return "Сумка забита — " + what + (lava && water ? " остались" : " осталось") + " лежать рядом: некуда "
                + (lava && water ? "их" : "его") + " взять.";
    }

    /**
     * The buckets of this kind lying within his hand are taken up before the work starts, as his pickup takes a drop: what the bag
     * cannot hold stays where it lies, so no bucket is lost and none is doubled.
     */
    static int takeLoose(CompanionEntity c, ServerLevel level, Item bucket) {
        int taken = 0;
        for (ItemEntity drop : level.getEntitiesOfClass(ItemEntity.class, c.getBoundingBox().inflate(2), found -> found.isAlive() && found.getItem().is(bucket))) {
            if (!c.reachesItem(drop) || !CompanionPickUp.pickable(drop, c.getOwnerId())) continue;
            ItemStack offered = drop.getItem().copy();
            int before = offered.getCount();
            c.storeLoot(offered);
            int moved = before - offered.getCount();
            if (moved <= 0) continue;
            // As his pickup does it: the packet, then what is left of the stack (the game's take only tells the clients).
            c.take(drop, moved);
            if (offered.isEmpty()) drop.discard(); else drop.setItem(offered);
            taken += moved;
            level.playSound(null, c.blockPosition(), SoundEvents.ITEM_PICKUP, SoundSource.NEUTRAL, .2F, 1.1F);
        }
        return taken;
    }

    /**
     * Whether obsidian he may mine lies within his reach now: it is mined where it lies, so no lava is cooled and no bucket of
     * water is needed for it. What lies beside lava is not his; a frame that holds no portal is his as any block is, and a lit
     * portal's frame only when nothing else is about — his building is protected while other obsidian exists.
     */
    static boolean liesAbout(CompanionEntity c, ServerLevel level, Predicate<BlockPos> laid) {
        return nearest(c, level, DEPTH, state -> state.is(Blocks.OBSIDIAN),
                pos -> !laid.test(pos) && !portal(level, pos) && free(level, pos)) != null;
    }

    /**
     * What the world about him really gives of obsidian by the one search and the one reach answer (CompanionWaySearch,
     * CompanionReach): the blocks he can mine — walked to, across, up a column of his soil or under his feet — and no portal's,
     * none beside lava — and one block for each bucket of lava of his that water can be had for (a bucket makes one). A block the
     * player set down himself lying about is his too: the order named obsidian, and «do not break the player's build» keeps the
     * soil a way lays, never the target (the owner hung obsidian above his own base and «добудь обсидиан» found nothing); a wall
     * of three and more touching is his building and keeps it (CompanionObsidian.loose, #208).
     * The buckets are the fallback after the blocks that lie there: what is in the world is taken first.
     */
    static CompanionReach.Available available(CompanionEntity c, ServerLevel level, Predicate<BlockPos> laid) {
        CompanionReach.Available found = CompanionWaySearch.available(c, level, Items.OBSIDIAN, requested(c, level, laid));
        int lava = 0;
        boolean waterBucket = false;
        for (int slot = 0; slot < c.getContainerSize(); slot++) {
            if (c.getItem(slot).is(Items.LAVA_BUCKET)) lava += c.getItem(slot).getCount();
            if (c.getItem(slot).is(Items.WATER_BUCKET)) waterBucket = true;
        }
        int count = found.count() + (waterBucket ? lava : 0);
        // Lava about gives one block for each source his water cools, and how many there are is the work's own to find: the
        // order's promise stays whole there, and the work says how far it got (a bucket of his own is counted above).
        if ((waterBucket || CompanionWaterFill.refusal(level) == null) && CompanionChores.about(c, level, Items.LAVA_BUCKET)) count = Integer.MAX_VALUE;
        return new CompanionReach.Available(count, found.soil(), count > found.count());
    }

    /** Whether the block at this cell is his to mine at all: lava beside it keeps it, and nothing else. */
    static String whyFree(ServerLevel level, BlockPos pos) {
        if (!level.hasChunkAt(pos) || !level.getBlockState(pos).is(Blocks.OBSIDIAN)) return CompanionWaySearch.Mine.OTHER;
        return safe(level, pos) ? null : CompanionWaySearch.Mine.LAVA;
    }

    /**
     * The rule for an explicit obsidian order, named for the search's line: a block of a lit portal's frame and lava beside it
     * keep a block, and a block the portal-build work is still setting keeps it. A frame that holds no portal is no portal —
     * a portal put out, or one with a block missing — so its obsidian is what the order names, as a wall of the player's is
     * when nothing else is about: his own blocks are taken when he asks for them (the owner, 02.12: two unlit portals in his
     * base, «добудь 12 обсидиана» refused over their twenty-six blocks).
     *
     * A lit portal is another matter: while any other block of obsidian may be mined, its frame is left whole, and only when
     * there is nothing else at all is the nearest block of the lit frame taken (and the order says so).
     */
    static CompanionWaySearch.Mine requested(CompanionEntity c, ServerLevel level, Predicate<BlockPos> laid) {
        Predicate<BlockPos> site = CompanionPicking.sites(c, level);
        return new CompanionWaySearch.Mine() {
            @Override public String why(BlockPos pos) {
                if (laid.test(pos)) return PORTAL;
                // A lit portal's frame is left whole for every ordinary obsidian order; only a block named for itself is taken.
                if (portal(level, pos)) return PORTAL;
                return whyFree(level, pos);
            }
            @Override public boolean own(BlockPos pos) { return site.test(pos); }
        };
    }

    /** Whether any obsidian at all lies about him that is no lit portal's frame: what keeps a lit frame whole. */
    static boolean anyButLit(CompanionEntity c, ServerLevel level, Predicate<BlockPos> laid) {
        return nearest(c, level, DEPTH, state -> state.is(Blocks.OBSIDIAN),
                pos -> !laid.test(pos) && !portal(level, pos) && safe(level, pos)) != null;
    }

    /**
     * A block of the player's site that lies about rather than stands in something he builds: it and the obsidian touching it, corners
     * too, are at most LOOSE. More than that is a wall or a frame he built, taken after the blocks lying about and before a lit
     * portal's (two of a frame he is still setting were taken, review in game 24.11).
     */
    static boolean loose(ServerLevel level, BlockPos pos) {
        Set<BlockPos> group = new HashSet<>(List.of(pos.immutable()));
        ArrayDeque<BlockPos> next = new ArrayDeque<>(group);
        while (!next.isEmpty()) {
            BlockPos at = next.poll();
            for (BlockPos near : BlockPos.betweenClosed(at.offset(-1, -1, -1), at.offset(1, 1, 1))) {
                if (!level.hasChunkAt(near) || !level.getBlockState(near).is(Blocks.OBSIDIAN) || !group.add(near.immutable())) continue;
                if (group.size() > LOOSE) return false;
                next.add(near.immutable());
            }
        }
        return true;
    }

    /** A Nether portal touches it, corners too: it is part of a lit portal's frame. */
    static boolean portal(ServerLevel level, BlockPos pos) {
        for (BlockPos near : BlockPos.betweenClosed(pos.offset(-1, -1, -1), pos.offset(1, 1, 1))) if (level.getBlockState(near).is(Blocks.NETHER_PORTAL)) return true;
        return false;
    }

    /**
     * A frame that holds no portal: an empty frame stands beside it (PortalShape, as the flint and steel finds it). The
     * player's, built before the mod knew his buildings, or anyone's; the broken frame of ruined portals is no frame.
     */
    static boolean frame(ServerLevel level, BlockPos pos) {
        for (Direction side : Direction.values()) {
            BlockPos inside = pos.relative(side);
            if (!level.getBlockState(inside).isAir()) continue;
            if (net.minecraft.world.level.portal.PortalShape.findEmptyPortalShape(level, inside, Direction.Axis.X).isPresent()
                    || net.minecraft.world.level.portal.PortalShape.findEmptyPortalShape(level, inside, Direction.Axis.Z).isPresent()) return true;
        }
        return false;
    }

    /**
     * Every block of this kind within his search radius and {@code depth} above and below him that passes the test: the same
     * scan nearest makes, without stopping at the first, for the one reach answer's count of what the world really gives.
     */
    static List<BlockPos> all(CompanionEntity c, ServerLevel level, int depth, Predicate<BlockState> kind, Predicate<BlockPos> ok) {
        BlockPos center = c.blockPosition();
        int radius = c.getSearchRadius();
        int minY = Math.max(level.getMinBuildHeight(), center.getY() - depth), maxY = Math.min(level.getMaxBuildHeight() - 1, center.getY() + depth);
        double far = (double) radius * radius;
        List<BlockPos> found = new ArrayList<>();
        for (int cx = (center.getX() - radius) >> 4; cx <= (center.getX() + radius) >> 4; cx++)
            for (int cz = (center.getZ() - radius) >> 4; cz <= (center.getZ() + radius) >> 4; cz++)
                for (int index = level.getSectionIndex(minY); index <= level.getSectionIndex(maxY); index++) {
                    var chunk = level.getChunkSource().getChunkNow(cx, cz);
                    if (chunk == null) continue;
                    var section = chunk.getSection(index);
                    if (section.hasOnlyAir() || !section.maybeHas(kind)) continue;
                    int bottom = level.getSectionYFromSectionIndex(index) << 4;
                    for (int y = Math.max(minY, bottom); y <= Math.min(maxY, bottom + 15); y++) for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) {
                        if (!kind.test(section.getBlockState(x, y & 15, z))) continue;
                        BlockPos cell = new BlockPos((cx << 4) + x, y, (cz << 4) + z);
                        if (cell.distSqr(center) > far || !ok.test(cell)) continue;
                        found.add(cell.immutable());
                    }
                }
        return found;
    }

    /**
     * The nearest block of this kind within his search radius and {@code depth} above and below him that passes the test: the
     * sections nearest him first, those without it skipped by their palette (CompanionWaterFill looks for water the same way).
     * The box is the one the way's search uses (CompanionWaySearch): {@code radius} across measured flat, {@code depth} above
     * and below — a block twenty-five to the side and twenty up is in it, as a block at his own level is, and a 3-D radius threw
     * the owner's far corner out while the search had already found it («нашёл 1 … column 17 шагов земли», then «не нашёл»).
     */
    static BlockPos nearest(CompanionEntity c, ServerLevel level, int depth, Predicate<BlockState> kind, Predicate<BlockPos> ok) {
        return nearest(level, c.blockPosition(), c.getSearchRadius(), depth, kind, ok);
    }

    static BlockPos nearest(ServerLevel level, BlockPos center, int radius, int depth, Predicate<BlockState> kind, Predicate<BlockPos> ok) {
        int minY = Math.max(level.getMinBuildHeight(), center.getY() - depth), maxY = Math.min(level.getMaxBuildHeight() - 1, center.getY() + depth);
        long far = (long) radius * radius;
        List<int[]> sections = new ArrayList<>();
        for (int cx = (center.getX() - radius) >> 4; cx <= (center.getX() + radius) >> 4; cx++)
            for (int cz = (center.getZ() - radius) >> 4; cz <= (center.getZ() + radius) >> 4; cz++)
                for (int index = level.getSectionIndex(minY); index <= level.getSectionIndex(maxY); index++) sections.add(new int[]{cx, cz, index});
        sections.sort(java.util.Comparator.comparingDouble(s -> new BlockPos((s[0] << 4) + 8, (level.getSectionYFromSectionIndex(s[2]) << 4) + 8, (s[1] << 4) + 8).distSqr(center)));
        BlockPos best = null;
        for (int[] s : sections) {
            // A nearer one cannot lie in a section whose middle is farther by more than its half diagonal.
            if (best != null && Math.sqrt(new BlockPos((s[0] << 4) + 8, (level.getSectionYFromSectionIndex(s[2]) << 4) + 8, (s[1] << 4) + 8).distSqr(center)) - 14 > Math.sqrt(best.distSqr(center))) break;
            var chunk = level.getChunkSource().getChunkNow(s[0], s[1]);
            if (chunk == null) continue;
            var section = chunk.getSection(s[2]);
            if (section.hasOnlyAir() || !section.maybeHas(kind)) continue;
            int bottom = level.getSectionYFromSectionIndex(s[2]) << 4;
            for (int y = Math.max(minY, bottom); y <= Math.min(maxY, bottom + 15); y++) for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) {
                if (!kind.test(section.getBlockState(x, y & 15, z))) continue;
                BlockPos cell = new BlockPos((s[0] << 4) + x, y, (s[1] << 4) + z);
                long dx = cell.getX() - center.getX(), dz = cell.getZ() - center.getZ();
                if (dx * dx + dz * dz > far || Math.abs(cell.getY() - center.getY()) > depth) continue;
                if (best != null && cell.distSqr(center) >= best.distSqr(center) || !ok.test(cell)) continue;
                best = cell;
            }
        }
        return best;
    }
}
