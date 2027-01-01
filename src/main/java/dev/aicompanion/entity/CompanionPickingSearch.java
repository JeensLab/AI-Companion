package dev.aicompanion.entity;

import static dev.aicompanion.entity.CompanionPicking.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CocoaBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/**
 * The picking's own search: where the loose things it takes stand about him — the same box as the way's search, the game's
 * own sources of an item, and the soil a crown over his head asks. Split from the picking itself so both stay within the
 * size budget; the picking calls it, nothing else does except the plans that ask it what the world gives.
 */
final class CompanionPickingSearch {
    private CompanionPickingSearch() { }

    /**
     * How far above and below him the picking looks for the loose things it takes (a leaf crown, a flower, a cane): the same box
     * as the way's own search — the player's search distance, 16..128 — so a block the plan promised 65..128 over his head or
     * under him is found by the picking too, and no second, shorter box refuses what the plan offered (the judge, 30.11).
     */
    static int depth(CompanionEntity c) { return CompanionWaySearch.span(c); }

    /** Whether one of these blocks stands within his search radius where he may take it. */
    static boolean near(CompanionEntity c, ServerLevel level, List<CompanionPickable.Source> sources) {
        return near(c, level, sources, false);
    }

    static boolean near(CompanionEntity c, ServerLevel level, List<CompanionPickable.Source> sources, boolean own) {
        return CompanionMiningNavigation.oneLook(c, () -> {
            List<CompanionPickable.Source> here = CompanionPicking.allowed(level, sources);
            if (here.isEmpty()) return false;
            Predicate<BlockPos> site = own ? keptUnlessOwn(c, level, here.getFirst().block().asItem()) : kept(c, level);
            Predicate<BlockPos> timber = CompanionBuildings.timber(level, c);
            if (find(c, level, here, site, Set.of(), new HashSet<>(), false, false, false) != null) return true;
            if (own && CompanionObsidian.nearest(c, level, depth(c), state -> gives(here, state) > 0,
                    pos -> c.errand.within(pos) && takes(level, pos, site) && !timber.test(pos)) != null) return true;
            // A crown above every stand cell is still his when the soil for the column can be dug about him (the owner, 18.11).
            return find(c, level, here, site, Set.of(), new HashSet<>(), true, false, false) != null && soilAbout(c, level);
        });
    }

    /**
     * The blocks that are the item's own: they ARE the item (a pumpkin, a lapis block, the cobblestone he hung) or a block a recipe
     * of one makes it of (a lapis block for nine lapis, an iron block for ingots). Such a block is the order's target wherever it
     * stands, the player's own build or not. A block that merely gives the item when broken — the poppy for red dye, the clay for
     * clay balls — is a source, and the flowers by the player's chest stay his (the owner, 18.11).
     */
    static Set<Block> ownBlocks(ServerLevel level, Item item) {
        Set<Block> blocks = new HashSet<>();
        // Stone dug by name (a player's path of granite) stays his: its own record keeps it, never the target exemption.
        for (CompanionPickable.Source source : CompanionPickable.identity(level, item))
            if (!CompanionPickable.stone(source.block())) blocks.add(source.block());
        for (CompanionPickable.Source source : CompanionPickable.storage(level, item)) blocks.add(source.block());
        return blocks;
    }

    /** What the player's own build keeps: his site and his stone — but never a block of the item itself. */
    static Predicate<BlockPos> keptUnlessOwn(CompanionEntity c, ServerLevel level, Item item) {
        Predicate<BlockPos> kept = kept(c, level);
        Set<Block> own = ownBlocks(level, item);
        return pos -> kept.test(pos) && !own.contains(level.getBlockState(pos).getBlock());
    }

    /**
     * The gather's rule for an explicit order, named for the search's line: a block of the item itself is no reason to pass it
     * over because the player set it down — «do not break the player's build» governs the soil a way lays under his feet and the
     * flowers by his chest, never the target the order named (the owner: he hung a pumpkin above his own base and «добудь тыкву»
     * found nothing). What still keeps a block is lava beside it, a drop that would burn, and the rest of the gather's own rules.
     */
    static CompanionWaySearch.Mine requested(CompanionEntity c, ServerLevel level, Item item) {
        return requested(c, level, item, true);
    }

    /**
     * The same rule for an item the chain only passes through ({@code takeOwn} false): the order named another thing, so the
     * player's own build keeps its blocks — the flowers by his chest stay his for a dye made of the wild bush (the owner, 18.11).
     */
    static CompanionWaySearch.Mine requested(CompanionEntity c, ServerLevel level, Item item, boolean takeOwn) {
        Predicate<BlockPos> own = kept(c, level);
        Predicate<BlockPos> keptRule = takeOwn ? keptUnlessOwn(c, level, item) : own;
        Predicate<BlockPos> timber = CompanionBuildings.timber(level, c);
        return new CompanionWaySearch.Mine() {
            @Override public String why(BlockPos pos) {
                if (lavaBeside(level, pos)) return LAVA;
                if (!grounded(c, level, pos) || !takes(level, pos, keptRule)) return OTHER;
                return null;
            }
            @Override public boolean own(BlockPos pos) { return own.test(pos); }
            @Override public boolean timber(BlockPos pos) { return timber.test(pos); }
        };
    }

    /** The nearest of these leaf blocks he can come at: a tree's own first, the ground reach before a column, the player's own last. */
    static BlockPos nearestLeaf(CompanionEntity c, ServerLevel level, List<CompanionPickable.Source> all) {
        return nearestLeaf(c, level, all, false);
    }

    /** The same, {@code naturalOnly} leaving out the leaves a player set down: only the crowns a tree grew. */
    static BlockPos nearestLeaf(CompanionEntity c, ServerLevel level, List<CompanionPickable.Source> all, boolean naturalOnly) {
        if (all.isEmpty()) return null;
        Predicate<BlockPos> site = CompanionPicking.sites(c, level);
        boolean dug = soilAbout(c, level);
        for (boolean natural : naturalOnly ? new boolean[]{true} : new boolean[]{true, false})
            for (boolean soil : new boolean[]{false, true}) {
                if (soil && !dug) continue;
                BlockPos found = find(c, level, all, site, Set.of(), new HashSet<>(), soil, natural, false);
                if (found != null) return found;
            }
        return null;
    }

    /**
     * The leaf the gather comes at first, in the gather's own order: the named species' own crown, another tree's or hedge's
     * leaves about, the named one's leaves a player set down, then any set-down leaf — so the plan names the species it really
     * cuts (the soil for a crown is sized for it, CompanionLeaves.leafTarget). A kind whose reachable leaves cannot give the
     * order is passed over for one that can: a small crown beside a hedge that meets the count is no reason to come short
     * (the owner, 19.11). When none of them meets it, the first found stands as before.
     */
    static BlockPos firstLeaf(CompanionEntity c, ServerLevel level, Item requested, int count) {
        List<CompanionPickable.Source> named = requested == null ? List.of()
                : CompanionPicking.allowed(level, CompanionPickable.sources(level, requested)).stream()
                        .filter(source -> source.block().defaultBlockState().is(BlockTags.LEAVES)).toList();
        List<CompanionPickable.Source> all = CompanionPicking.allowed(level, CompanionPickable.leaves(level));
        BlockPos first = null;
        for (boolean natural : new boolean[]{true, false})
            for (List<CompanionPickable.Source> from : List.of(named, all)) {
                BlockPos found = nearestLeaf(c, level, from, natural);
                if (found == null) continue;
                if (first == null) first = found;
                if (reachable(c, level, from, natural) >= count) return found;
            }
        return first;
    }

    /**
     * How many leaves of these sources the gather can come at now: from a stand under them or up a column on the soil about
     * him, as {@link #atHand} takes them. The count an order asks for is what a kind must be able to give before it is named
     * over another kind that can (the owner, 19.11).
     */
    static int reachable(CompanionEntity c, ServerLevel level, List<CompanionPickable.Source> from, boolean natural) {
        Predicate<BlockPos> site = CompanionPicking.sites(c, level);
        boolean dug = soilAbout(c, level);
        int found = 0;
        for (BlockPos pos : CompanionLogSearch.find(level, c.blockPosition(), c.searchRadius, BlockTags.LEAVES)) {
            BlockState state = level.getBlockState(pos);
            if (gives(from, state) == 0 || natural && setDown(state) || !c.errand.within(pos) || !takes(level, pos, site)
                    || !grounded(c, level, pos) || lavaBeside(level, pos) || !atHand(c, level, pos, dug, false)) continue;
            found++;
        }
        return found;
    }

    /** Whether a block of soil stands within the reach the dig works in, where he may take it: the one reach answer's soil (CompanionReach). */
    static boolean soilAbout(CompanionEntity c, ServerLevel level) { return CompanionReach.soilAbout(c, level); }

    /**
     * The soil he must dig for the crown of these leaves the order will come at: the steps of the longest column among the
     * leaves no stand he can walk to serves, less what he carries. 0 when the stands serve the whole order or the bag already
     * has the soil; a leaf no column reaches is not counted (the order is refused for its height then). A stair that serves only
     * part of a crown is no reason to pass the far leaves over: the dig is sized for the leaves that remain reachable, not only
     * for the first (the owner, 19.11).
     */
    static int soilToDig(CompanionEntity c, ServerLevel level, String item, int count) {
        var id = ResourceLocation.tryParse(item == null ? "" : item);
        var leaf = id == null ? null : BuiltInRegistries.ITEM.getOptional(id).orElse(null);
        if (leaf == null) return 0;
        List<CompanionPickable.Source> all = CompanionPicking.allowed(level, CompanionPickable.sources(level, leaf)).stream()
                .filter(source -> source.block().defaultBlockState().is(BlockTags.LEAVES)).toList();
        Predicate<BlockPos> site = CompanionPicking.sites(c, level);
        List<BlockPos> candidates = CompanionLogSearch.find(level, c.blockPosition(), c.searchRadius, BlockTags.LEAVES).stream()
                .filter(pos -> gives(all, level.getBlockState(pos)) > 0 && c.errand.within(pos) && takes(level, pos, site)
                        && grounded(c, level, pos) && !lavaBeside(level, pos))
                .toList();
        // The leaves the order comes at: those a stand serves need no soil, and the leaf the gather comes at first is walked to,
        // so a stair he cannot climb (a step of two, a wall across it) leaves it to a column. The leaves above every stand cell
        // are climbed for: the dig is sized for the longest of those columns, so a stair that serves only part of a crown is no
        // reason to pass the far leaves over (the owner, 19.11).
        int byStand = 0;
        for (BlockPos found : candidates) if (low(c, level, found)) byStand++;
        int steps = 0;
        BlockPos first = find(c, level, all, site, Set.of(), new HashSet<>(), false, true, true);
        if (first == null) first = find(c, level, all, site, Set.of(), new HashSet<>(), false, false, true);
        if (first == null) first = nearestLeaf(c, level, all);
        if (byStand >= count && first != null) {
            Set<BlockPos> stands = standsFor(c, level, first);
            // The stands serve the whole order and the first of them is walked to: no column, no soil.
            if (!stands.isEmpty() && CompanionMiningNavigation.canWalkTo(c, c.blockPosition(), stands)) return 0;
            steps = c.temporaryPillar.columnSteps(first);
        }
        for (BlockPos found : candidates) {
            if (low(c, level, found) || c.temporaryPillar.buildCellsWithAnySoil(found).isEmpty()) continue;
            steps = Math.max(steps, c.temporaryPillar.columnSteps(found));
        }
        if (steps == 0) return 0;
        // No soil he can really dig (the dig's own reach, not the search radius of the order): the leaf is passed over for the
        // one beside it, as it was — a leaf on a stone shelf with the dirt twenty blocks off (the owner, 18.11).
        if (!soilAbout(c, level)) return 0;
        return Math.max(0, steps - c.temporaryPillar.soilCarried());
    }

    /**
     * Whether a crown about him is out of his ground reach only for want of soil: a leaf of a tree he could come at up a short
     * column of his own, if the bag held the soil for it. Said as the soil the refusal names, not as no leaves at all — and
     * never when that soil lies about him to dig (the owner, 18.11).
     */
    static boolean soilForACrown(CompanionEntity c, ServerLevel level) {
        List<CompanionPickable.Source> all = CompanionPicking.allowed(level, CompanionPickable.leaves(level));
        if (all.isEmpty() || soilAbout(c, level)) return false;
        Predicate<BlockPos> site = CompanionPicking.sites(c, level);
        return CompanionObsidian.nearest(c, level, depth(c), state -> gives(all, state) > 0, pos ->
                c.errand.within(pos) && takes(level, pos, site) && grounded(c, level, pos) && !lavaBeside(level, pos)
                && crownOverSoil(c, level, pos)) != null;
    }

    /** A leaf the ground reach does not give, but a short column of his would — the soil being there. */
    static boolean crownOverSoil(CompanionEntity c, ServerLevel level, BlockPos pos) {
        return !(low(c, level, pos) && !standsFor(c, level, pos).isEmpty()) && !c.temporaryPillar.buildCellsWithAnySoil(pos).isEmpty();
    }

    /**
     * Whether a crown about him is above even the longest column of his own: a leaf of a tree he could come at that neither the
     * ground reach nor six steps of soil bring within a swing. Said as its height, not as no leaves at all (the owner, 17.11).
     */
    static boolean aboveAnyColumn(CompanionEntity c, ServerLevel level) {
        List<CompanionPickable.Source> all = CompanionPicking.allowed(level, CompanionPickable.leaves(level));
        if (all.isEmpty()) return false;
        Predicate<BlockPos> site = CompanionPicking.sites(c, level);
        return CompanionObsidian.nearest(c, level, depth(c), state -> gives(all, state) > 0, pos ->
                c.errand.within(pos) && takes(level, pos, site) && grounded(c, level, pos) && !lavaBeside(level, pos)
                && !(low(c, level, pos) && !standsFor(c, level, pos).isEmpty())
                && c.temporaryPillar.buildCellsWithAnySoil(pos).isEmpty()) != null;
    }

    static BlockPos find(CompanionEntity c, ServerLevel level, List<CompanionPickable.Source> sources, Predicate<BlockPos> site,
                                 Set<BlockPos> passed, Set<BlockPos> lava, boolean dugSoil, boolean naturalOnly, boolean standOnly) {
        int depth = c.buildWay() && !sources.stream().allMatch(source -> CompanionPickable.stone(source.block())) ? Math.max(DEPTH, c.temporaryPillar.waySpan()) : DEPTH;
        Predicate<BlockPos> timber = CompanionBuildings.timber(level, c);
        return CompanionObsidian.nearest(c, level, depth, state -> gives(sources, state) > 0, pos -> {
            if (passed.contains(pos) || !c.errand.within(pos) || !takes(level, pos, site) || timber.test(pos) || !atHand(c, level, pos, dugSoil, standOnly)
                    || naturalOnly && setDown(level.getBlockState(pos)) || !grounded(c, level, pos)) return false;
            if (!lavaBeside(level, pos)) return true;
            lava.add(pos.immutable());
            return false;
        });
    }

    /** The blocks of the second list added to the first, one source per block: a block is taken once, whatever names it. */
    static List<CompanionPickable.Source> merge(List<CompanionPickable.Source> first, List<CompanionPickable.Source> second) {
        if (second.isEmpty()) return first;
        List<CompanionPickable.Source> all = new ArrayList<>(first);
        for (CompanionPickable.Source source : second) {
            boolean known = false;
            for (CompanionPickable.Source has : all) if (has.block() == source.block()) { known = true; break; }
            if (!known) all.add(source);
        }
        return all;
    }

    /** A block of the kind he may take now: dry, not on a site of the player's (but the fruit of a stem, and leaves of any kind), ripe, and not the root of a growing column. */
    static boolean takes(ServerLevel level, BlockPos pos, Predicate<BlockPos> site) {
        BlockState state = level.getBlockState(pos);
        // Stone dug by name where a face of it shows, as a player sees it: one hidden in the ground is not dug for (the player 17.11);
        // nor one that holds a torch or a pond back, as gather_stone leaves them.
        if (CompanionPickable.stone(state.getBlock()) && (!CompanionPicking.shows(level, pos) || CompanionLighting.supportsLight(level, pos) || CompanionLava.floods(level, pos, List.of())))
            return false;
        // A leaf is no building of the player's: a tree's own crown and the leaves he set down alike stand on a site of his (a
        // tree beside the house is not his wall). The gather takes a tree's own leaves first and a leaf the player set down
        // only when no natural leaf is reachable for the order, so a hedge beside a working tree stands (the owner, 18.11, 19.11).
        if (site.test(pos) && !CompanionCrops.onStem(level, pos) && !state.is(BlockTags.LEAVES)) return false;
        // Clay on the bed of a pond has no water in its own cell: the water over it counts too. Only what grows there is dived for.
        // A coral block under another one, or a sea pickle sat on it, is not under open water: none of it is dived for.
        if (CompanionPicking.wet(level, pos) ? !CompanionPicking.grows(state) || depth(level, pos) < 0 : state.is(BlockTags.CORAL_BLOCKS)) return false;
        // A rose bush is taken by its foot: the top half gives nothing, and the foot it brings down would lie there unclaimed.
        if (state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF) && state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.UPPER) return false;
        if (state.getBlock() instanceof CocoaBlock && state.getValue(CocoaBlock.AGE) < CocoaBlock.MAX_AGE) return false;
        // A leaf that does not fade was set down by someone: a hedge, a roof of leaves. It is still leaves, and its own item
        // comes to shears the same (the owner, 18.11: the leaves beside him were his own); it is the last the gather comes at,
        // after every tree's own leaf about.
        // A hanging vine from its lower end: the ones under a cut fall with nothing to pick up.
        if (state.is(Blocks.VINE) && level.getBlockState(pos.below()).is(Blocks.VINE)) return false;
        // The block above the root, within his reach from the ground: the root grows again.
        if (column(state)) return kin(state, level.getBlockState(pos.below())) && !kin(state, level.getBlockState(pos.below(2)));
        return true;
    }

    /** Still water over the block he swims through, up to the sky: -1 under a roof (a cave's too), in running water or deeper than {@link #DEEP}. */
    static int depth(ServerLevel level, BlockPos pos) {
        BlockPos.MutableBlockPos cell = pos.above().mutable();
        for (int blocks = 0; blocks <= DEEP; blocks++, cell.move(0, 1, 0)) {
            var fluid = level.getFluidState(cell);
            boolean open = level.getBlockState(cell).getCollisionShape(level, cell).isEmpty();
            if (fluid.isEmpty()) return open && level.canSeeSky(cell) ? blocks : -1;
            if (!fluid.is(FluidTags.WATER) || !fluid.isSource() || !open) return -1;
        }
        return -1;
    }

    /**
     * Leaves he reaches from a stand: a crown high over the ground is no source (a spruce, a tall oak) unless he builds up to
     * it, but any cell he can stand in within the reach of the leaf is — the ground, a stair or ledge the player built, a
     * pillar left standing. A stand on top of a leaf or of the trunk alone is no such reach: nothing walks up there without a
     * column — the rule {@link #standsFor} follows for a leaf too, so the stand the walk is sent to is one it can come down from.
     */
    static boolean low(CompanionEntity c, ServerLevel level, BlockPos pos) {
        if (!level.getBlockState(pos).is(BlockTags.LEAVES)) return true;
        for (int dy = -4; dy <= 1; dy++) for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) {
            BlockPos cell = pos.offset(dx, dy, dz);
            BlockState floor = level.getBlockState(cell.below());
            if (floor.is(BlockTags.LEAVES) || floor.is(BlockTags.LOGS)) continue;
            if (Vec3.atBottomCenterOf(cell).distanceToSqr(pos.getCenter()) > LEAF_REACH * LEAF_REACH) continue;
            if (CompanionMiningNavigation.standable(c, cell)) return true;
        }
        return false;
    }

    /**
     * Whether this block is his to take: from a stand under it (the ground reach of before), or — for a crown above every
     * stand cell (a tree grown with bone meal) — up a short column of his own soil (CompanionPillar). The soil for that column
     * is his to dig when a block that gives dirt stands about him, so a crown is not out of reach for want of soil he can get
     * (the owner, 18.11). Nothing else is a source of his. {@code standOnly} asks for the stand alone: what the gather takes
     * first, before it raises anything — a stair the player built is walked up, not built over (the owner, 18.11).
     */
    static boolean atHand(CompanionEntity c, ServerLevel level, BlockPos pos, boolean dugSoil, boolean standOnly) {
        boolean stand = low(c, level, pos) && !standsFor(c, level, pos).isEmpty();
        if (standOnly) return stand;
        if (stand) return true;
        int limit = level.getBlockState(pos).is(BlockTags.LEAVES) ? CompanionPillar.MAX_SUPPORTS : c.buildWay() ? c.temporaryPillar.waySpan() : 0;
        if (limit == 0) return false;
        if (!c.temporaryPillar.buildCells(pos, limit, c.temporaryPillar.soilCarried()).isEmpty()) return true;
        if (dugSoil && !c.temporaryPillar.buildCellsWithAnySoil(pos, limit).isEmpty()) return true;
        return !level.getBlockState(pos).is(BlockTags.LEAVES)
                && CompanionReach.how(c, level, pos, CompanionReach.WORK_REACH, true, dugSoil, c.temporaryPillar.waySpan()).up();
    }

    /**
     * The cells he takes the block from. A block with a body is worked like ore: in sight, and from where its drop is picked up.
     * A flower or a cane has no body for the eye to rest on (the game's sight goes through it): from the ground at it or beside it.
     */
    static Set<BlockPos> standsFor(CompanionEntity c, ServerLevel level, BlockPos block) {
        Set<BlockPos> cells = new HashSet<>();
        // On the bed of the water: the open water straight over it (depth), the surface the way comes to and the dive down from there.
        // Not the columns beside it: from the floor by a drop-off he could not sink to it (in game 13.11, 45 s on the spot).
        if (CompanionPicking.wet(level, block)) {
            for (int dy = 1; dy <= DEEP + 1; dy++) {
                BlockPos cell = block.above(dy);
                if (level.getFluidState(cell).is(FluidTags.WATER) && CompanionMiningNavigation.pickupStand(c, cell)) cells.add(cell);
            }
            return cells;
        }
        if (!level.getBlockState(block).getCollisionShape(level, block).isEmpty()) {
            boolean leaf = level.getBlockState(block).is(BlockTags.LEAVES);
            for (BlockPos stand : CompanionMiningNavigation.standCells(c, block, leaf ? LEAF_REACH : CompanionReach.WORK_REACH, false, true)) {
                // A leaf's drop falls off a crown or a stair to the ground below: the stand is still his, and the pickup walks
                // down for what fell. Any standable cell within reach counts — a stair the player built, a ledge, a pillar.
                // A cell on top of a leaf or of the trunk is no stand for a leaf: nothing walks up there without a column of
                // his own (the same rule the ground reach follows), so a crown whose only cells are leaf tops is climbed, and
                // the walk is not sent up to a leaf top it cannot come down from (the owner, 18.11).
                if (leaf && (level.getBlockState(stand.below()).is(BlockTags.LEAVES) || level.getBlockState(stand.below()).is(BlockTags.LOGS))) continue;
                // The drop is picked up from where it rests, walked to when the stand is a player's reach away: a block is no
                // reason to leave standing for the drop lying a step farther (the owner, 28.11).
                if (leaf || CompanionMiningNavigation.dropCollectable(level, block, stand) || CompanionMiningNavigation.dropWalkable(level, block)) cells.add(stand);
            }
            return cells;
        }
        for (int dy = -2; dy <= 1; dy++) for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            BlockPos cell = block.offset(dx, dy, dz);
            // Not from inside a cobweb: it holds him.
            if (!CompanionMiningNavigation.standable(c, cell) || level.getBlockState(cell).is(Blocks.COBWEB)) continue;
            // Nothing between his eyes and it: not through a fence, nor from the cave under the flower.
            Vec3 eye = Vec3.atBottomCenterOf(cell).add(0, c.getEyeHeight(), 0);
            if (level.clip(new ClipContext(eye, block.getCenter(), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, c)).getType() == HitResult.Type.MISS) cells.add(cell);
        }
        return cells;
    }
}
