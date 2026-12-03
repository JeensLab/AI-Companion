package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Path;
import net.neoforged.neoforge.common.Tags;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Predicate;

/**
 * Digging on the way (ticket 13): the rules of what he may dig out of a route (the search asks, CompanionMoves.dig) and the walk's
 * digging itself (the navigation's tick: real swings, sound, drop and pickup, as CompanionCaveStairs breaks). Only nature is dug
 * (dirt, stone, sand, gravel, clay, snow, leaves, ore, netherrack); stone and ore only with a pickaxe, soft ground by hand. What was made
 * by hand is never touched, and nothing within three blocks of a door, a bed or glass. No block beside a liquid, no sand or gravel over a
 * dug cell, and the floor under it stays whole. The same rules are asked again at every break, in the world as it is by then.
 */
final class CompanionDigging {
    /** The zone around a door, a bed or glass in which nothing is dug. */
    private static final int ZONE = 3;
    /** The ticks a block costs to come out beyond the swings: the tool taken, the drop picked up. */
    private static final float EXTRA = 4;
    /** The ways of digging are this much dearer than their ticks: the walk round is taken unless it is at least twice as long (spec, «обход вдвое»). */
    static final float PENALTY = 2;
    /** A tool that has this share of its wear left is kept for the walk's end when no new one can be made. */
    private static final float RESERVE = .1F;

    /** What one cell of the way costs to dig out: ticks of the swings, and how many of its blocks need a pickaxe. */
    record Dig(float ticks, int hard) { }

    private final CompanionEntity owner;
    private final BlockGetter level;
    private final boolean hardAllowed;
    private final Predicate<BlockPos> placedStone;
    private final Map<BlockState, Float> prices = new HashMap<>();
    private final it.unimi.dsi.fastutil.longs.Long2BooleanMap triggers = new it.unimi.dsi.fastutil.longs.Long2BooleanOpenHashMap();

    /** {@code level}: the world the rules read (the search's snapshot, or the real one); {@code hardAllowed}: stone and ore too (a pickaxe in his bag). */
    CompanionDigging(CompanionEntity owner, BlockGetter level, boolean hardAllowed) {
        this.owner = owner; this.level = level; this.hardAllowed = hardAllowed;
        this.placedStone = owner.getOwnerId() != null && owner.level() instanceof ServerLevel server
                ? CompanionPlayerBuilds.get(server.getServer()).placedStone(owner.getOwnerId(), server) : pos -> false;
    }

    /** What nature made and he may dig: not a thing a hand set down (a block with an inventory, planks, bricks, glass, a door are not in it). */
    static boolean natural(BlockState state) {
        if (state.hasBlockEntity()) return false;
        if (state.getBlock() instanceof LeavesBlock) return !state.getValue(LeavesBlock.PERSISTENT);
        return state.is(BlockTags.DIRT) || state.is(BlockTags.BASE_STONE_OVERWORLD) || state.is(BlockTags.BASE_STONE_NETHER)
                || state.is(BlockTags.SAND) || state.is(Blocks.GRAVEL) || state.is(Blocks.CLAY)
                || state.is(Blocks.SNOW_BLOCK) || state.is(Blocks.SNOW) || state.is(Tags.Blocks.ORES);
    }

    /** Nothing of him stops in this cell: no collision, no liquid, nothing that burns or clings. */
    private static boolean open(BlockState state) {
        return state.isAir() || state.getFluidState().isEmpty() && state.getCollisionShape(level0, BlockPos.ZERO).isEmpty() && !state.is(BlockTags.FIRE)
                && !state.is(Blocks.COBWEB) && !state.is(Blocks.POWDER_SNOW) && !state.is(Blocks.SWEET_BERRY_BUSH) && !state.is(Blocks.WITHER_ROSE);
    }
    private static final BlockGetter level0 = net.minecraft.world.level.EmptyBlockGetter.INSTANCE;

    private BlockState at(BlockPos pos) {
        return level instanceof LevelReader reader && !reader.hasChunkAt(pos) ? Blocks.VOID_AIR.defaultBlockState() : level.getBlockState(pos);
    }

    /**
     * The price of digging out the cell (x, y, z), as he stands in it afterwards: its two blocks, the head one first; null if he may
     * not, nothing to break is a price of zero. Under the cell a floor that holds, over it no sand or gravel, no liquid by any block he breaks.
     */
    Dig column(int x, int y, int z) {
        long key = BlockPos.asLong(x, y, z);
        Dig known = columns.get(key);
        if (known == null) { known = compute(x, y, z); columns.put(key, known == null ? NO : known); }
        return known == NO ? null : known;
    }

    private static final Dig NO = new Dig(-1, 0);
    /** The answers so far: a cell is asked about from each side. */
    private final Map<Long, Dig> columns = new HashMap<>();

    private Dig compute(int x, int y, int z) {
        BlockPos feet = new BlockPos(x, y, z), head = feet.above();
        BlockState f = at(feet), hd = at(head);
        float ticks = 0; int hard = 0;
        boolean top = false;
        for (BlockPos pos : new BlockPos[]{head, feet}) {
            BlockState state = pos == head ? hd : f;
            if (open(state)) continue;
            float price = price(pos, state);
            if (price < 0 || !mayBreak(pos, state)) return null;
            ticks += price + EXTRA;
            if (state.requiresCorrectToolForDrops()) hard++;
            if (!top) { top = true; if (at(pos.above()).getBlock() instanceof FallingBlock) return null; }
        }
        if (top && !floor(feet.below())) return null;
        return new Dig(ticks, hard);
    }

    private boolean floor(BlockPos pos) {
        BlockState state = at(pos);
        return state.isFaceSturdy(level, pos, Direction.UP) && state.getFluidState().isEmpty() && !state.is(Blocks.MAGMA_BLOCK)
                && !state.is(Blocks.CAMPFIRE) && !state.is(Blocks.SOUL_CAMPFIRE) && !state.is(Blocks.CACTUS)
                && (!(state.getBlock() instanceof FallingBlock) || !FallingBlock.isFree(at(pos.below())));
    }

    /** Ticks the block takes with the best tool he has, as the break counts them (CompanionBlockBreaking); -1 if he has none for it. */
    private float price(BlockPos pos, BlockState state) {
        Float known = prices.get(state);
        if (known != null) return known;
        float price = -1;
        float hardness = state.getDestroySpeed(level, pos);
        boolean needs = state.requiresCorrectToolForDrops();
        ItemStack tool = CompanionTools.bestToolForBlock(owner, state);
        if (hardness >= 0 && (!needs || hardAllowed && !tool.isEmpty())) {
            float speed = Math.max(1, CompanionTools.breakSpeed(owner, tool, state));
            price = Math.max(1, (float)Math.ceil(hardness * (!needs || tool.isCorrectToolForDrops(state) ? 30 : 100) / speed));
        }
        prices.put(state, price);
        return price;
    }

    private boolean mayBreak(BlockPos pos, BlockState state) {
        if (!natural(state) || !state.getFluidState().isEmpty() || placedStone.test(pos) || !owner.leashAllows(pos)) return false;
        for (Direction side : Direction.values()) if (!at(pos.relative(side)).getFluidState().isEmpty()) return false;
        return !zone(pos);
    }

    private static boolean builtZone(BlockState state) {
        return state.is(BlockTags.DOORS) || state.is(BlockTags.BEDS) || state.is(Tags.Blocks.GLASS_BLOCKS) || state.is(Tags.Blocks.GLASS_PANES);
    }

    /** A door, a bed or glass within three blocks. The world is read in cubes of eight first: where a cube has none, no scan of the seven. */
    private boolean zone(BlockPos pos) {
        boolean near = false;
        for (int cx = (pos.getX() - ZONE) >> 3; cx <= (pos.getX() + ZONE) >> 3; cx++)
            for (int cy = (pos.getY() - ZONE) >> 3; cy <= (pos.getY() + ZONE) >> 3; cy++)
                for (int cz = (pos.getZ() - ZONE) >> 3; cz <= (pos.getZ() + ZONE) >> 3; cz++)
                    near |= cubeHas(cx, cy, cz);
        if (!near) return false;
        for (BlockPos cell : BlockPos.betweenClosed(pos.offset(-ZONE, -ZONE, -ZONE), pos.offset(ZONE, ZONE, ZONE))) if (builtZone(at(cell))) return true;
        return false;
    }

    private boolean cubeHas(int cx, int cy, int cz) {
        long key = BlockPos.asLong(cx, cy, cz);
        if (triggers.containsKey(key)) return triggers.get(key);
        boolean has = cube(cx, cy, cz);
        triggers.put(key, has);
        return has;
    }

    private boolean cube(int cx, int cy, int cz) {
        for (BlockPos cell : BlockPos.betweenClosed(cx << 3, cy << 3, cz << 3, (cx << 3) + 7, (cy << 3) + 7, (cz << 3) + 7)) if (builtZone(at(cell))) return true;
        return false;
    }

    // The pickaxe: what a way of stone may cost (ticket 13, «Решения Олега 03.12»).

    enum Verdict { OK, RESERVE, NO }

    /** Pickaxes in his bag and hands, those carried for the player not counted. */
    private static void pickaxes(CompanionEntity owner, java.util.function.Consumer<ItemStack> each) {
        for (int slot = 0; slot < owner.getContainerSize(); slot++) if (owner.getItem(slot).is(ItemTags.PICKAXES) && !owner.carriedForPlayer(owner.getItem(slot))) each.accept(owner.getItem(slot));
        for (ItemStack held : new ItemStack[]{owner.getMainHandItem(), owner.getOffhandItem()}) if (held.is(ItemTags.PICKAXES)) each.accept(held);
    }

    /** Wood to make a wooden pickaxe of in the bag: three planks and two sticks (a plank and a half more), logs and planks together. */
    private static boolean canCraftPickaxe(CompanionEntity owner) {
        int sticks = CompanionTools.count(owner, Tags.Items.RODS_WOODEN);
        return CompanionTools.count(owner, ItemTags.PLANKS) + 4 * CompanionTools.count(owner, ItemTags.LOGS) >= 3 + (sticks >= 2 ? 0 : 1);
    }

    /**
     * Whether his pickaxes last for {@code hard} blocks of a way: the sum of what is left of them covers all, and when no new one can be
     * made the last tenth of them stays: that is dug into only by a way with no other (RESERVE).
     */
    static Verdict verdict(CompanionEntity owner, int hard) {
        if (hard == 0) return Verdict.OK;
        int[] left = {0}, max = {0};
        pickaxes(owner, stack -> { left[0] += stack.getMaxDamage() - stack.getDamageValue(); max[0] += stack.getMaxDamage(); });
        int usable = canCraftPickaxe(owner) ? left[0] : left[0] - (int)Math.ceil(max[0] * RESERVE);
        return hard <= usable ? Verdict.OK : hard <= left[0] ? Verdict.RESERVE : Verdict.NO;
    }

    /** The blocks of the way that need a pickaxe. */
    static int hardBlocks(Path path) {
        int hard = 0;
        for (int i = 0; i < path.getNodeCount(); i++) if (path.getNode(i) instanceof CompanionNodeEvaluator.Dug dug) hard += dug.hard;
        return hard;
    }

    // The walk: the blocks of the next dug cell are broken before he steps into it.

    /**
     * Called by the navigation each tick: when the next node of the path is a cell to dig out and he stands by it, breaks its blocks (the
     * head one first) as a player does, and the tick is his (true). A block that may not be broken now (the world changed, a fight began,
     * the switch was turned off) stops the walk; the way is searched again.
     */
    static boolean tick(CompanionNavigation nav, CompanionEntity c, ServerLevel level, Path path) {
        if (path == null || path.isDone() || !(path.getNextNode() instanceof CompanionNodeEvaluator.Dug next)) { leave(c); return false; }
        double dx = c.getX() - (next.x + .5), dz = c.getZ() - (next.z + .5);
        if (dx * dx + dz * dz > 1.6 * 1.6 || Math.abs(c.getY() - next.y) > 1.5 || !c.onGround()) { leave(c); return false; }
        CompanionDigging rules = new CompanionDigging(c, level, true);
        Dig dig = c.digThroughOn && c.getTarget() == null ? rules.column(next.x, next.y, next.z) : null;
        if (dig == null) { nav.stop(); c.digBreaking.reset(); return true; }
        for (int up = 1; up >= 0; up--) {
            BlockPos cell = new BlockPos(next.x, next.y + up, next.z);
            BlockState state = level.getBlockState(cell);
            if (open(state)) continue;
            c.selectToolForBlock(state);
            if (state.requiresCorrectToolForDrops() && !c.getMainHandItem().isCorrectToolForDrops(state)) { nav.stop(); c.digBreaking.reset(); return true; }
            c.workStatus("Пробиваю проход.");
            if (c.digBreaking.tick(level, cell)) {
                ItemStack tool = c.getMainHandItem();
                var drops = CompanionTools.drops(state, level, cell, null, c, tool);
                if (!level.destroyBlock(cell, false, c, 512)) { nav.stop(); return true; }
                CompanionTools.wearOnBreak(tool, level, state, cell, c);
                c.dropHarvest(cell, drops);
                c.digBreaking.reset();
            }
            return true;
        }
        return false;
    }

    /** The way moved on from a cell he was breaking (a new path, a stop): its cracks and the swing go with it. */
    private static void leave(CompanionEntity c) { if (c.digBreaking.busy()) c.digBreaking.reset(); }
}
