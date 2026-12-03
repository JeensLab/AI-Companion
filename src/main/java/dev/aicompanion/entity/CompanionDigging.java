package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.level.pathfinder.Path;
import net.neoforged.neoforge.common.Tags;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * Digging on the way (ticket 13): the rules of what he may dig out of a route (the search asks, CompanionMoves.dig) and the walk's
 * digging itself ({@link Walker}: real swings, sound, drop and pickup, as CompanionCaveStairs breaks). Only nature is dug (dirt,
 * stone, sand, gravel, clay, snow, leaves, ore, netherrack); stone and ore only with a tool of his that takes their drop, soft ground by
 * hand. What was made by hand is never touched: the stone the player set down, his building sites (CompanionPlayerBuilds), nothing
 * within three blocks of a door, a bed or glass, and no block that holds up a torch, a ladder, a sign or a flower. No block beside a
 * liquid, no sand or gravel over a dug cell, and the floor under it stays whole. The same rules are asked again at every break, in the
 * world as it is by then.
 */
final class CompanionDigging {
    /** The zone around a door, a bed or glass in which nothing is dug. */
    private static final int ZONE = 3;
    /** The ticks a block costs to come out beyond the swings: the tool taken, the drop picked up. */
    private static final float EXTRA = 4;
    /** A tool that has this share of its wear left is kept for the walk's end when no new one can be made. */
    private static final float RESERVE = .1F;
    /** The status line while he digs; aloud only the end of the walk is said. */
    static final String STATUS = "Пробиваю проход.";

    /** What one cell of the way costs to dig out: ticks of the swings, and its blocks that give nothing without the right tool, the head one first. */
    record Dig(float ticks, List<BlockState> hard) { }

    private final CompanionEntity owner;
    private final BlockGetter level;
    private final boolean hardAllowed;
    private final Predicate<BlockPos> placedStone, sites;
    private final Map<BlockState, Float> prices = new HashMap<>();
    private final it.unimi.dsi.fastutil.longs.Long2BooleanMap triggers = new it.unimi.dsi.fastutil.longs.Long2BooleanOpenHashMap();

    /** {@code level}: the world the rules read (the search's snapshot, or the real one); {@code hardAllowed}: stone and ore too. */
    CompanionDigging(CompanionEntity owner, BlockGetter level, boolean hardAllowed) {
        this.owner = owner; this.level = level; this.hardAllowed = hardAllowed;
        ServerLevel server = owner.getOwnerId() != null && owner.level() instanceof ServerLevel s ? s : null;
        this.placedStone = server == null ? pos -> false : CompanionPlayerBuilds.get(server.getServer()).placedStone(owner.getOwnerId(), server);
        this.sites = server == null ? pos -> false : CompanionPicking.sites(owner, server);
    }

    /** Whether he may dig on his way now: the switch on, no fight, and no evening by the fire (a stroll leaves the world as it is). */
    static boolean allowed(CompanionEntity c) { return c.digThroughOn && c.getTarget() == null && !c.campfire.active(); }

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

    private static final Dig NO = new Dig(-1, List.of());
    /** The answers so far: a cell is asked about from each side. */
    private final Map<Long, Dig> columns = new HashMap<>();

    private Dig compute(int x, int y, int z) {
        BlockPos feet = new BlockPos(x, y, z), head = feet.above();
        float ticks = 0;
        List<BlockState> hard = new ArrayList<>(2);
        boolean top = false;
        for (BlockPos pos : new BlockPos[]{head, feet}) {
            BlockState state = at(pos);
            if (open(state)) continue;
            float price = price(pos, state);
            if (price < 0 || !mayBreak(pos, state)) return null;
            ticks += price + EXTRA;
            if (state.requiresCorrectToolForDrops()) hard.add(state);
            if (!top) { top = true; if (at(pos.above()).getBlock() instanceof FallingBlock) return null; }
        }
        if (top && !floor(feet.below())) return null;
        return new Dig(ticks, List.copyOf(hard));
    }

    private boolean floor(BlockPos pos) {
        BlockState state = at(pos);
        return state.isFaceSturdy(level, pos, Direction.UP) && state.getFluidState().isEmpty() && !state.is(Blocks.MAGMA_BLOCK)
                && !state.is(Blocks.CAMPFIRE) && !state.is(Blocks.SOUL_CAMPFIRE) && !state.is(Blocks.CACTUS)
                && (!(state.getBlock() instanceof FallingBlock) || !FallingBlock.isFree(at(pos.below())));
    }

    /**
     * Ticks the block takes with the tool he would take for it, as the break counts them (CompanionBlockBreaking); -1 if he has none of
     * his own that takes its drop (the tool the walk takes, CompanionTools.bestToolForBlock, is the one that must be his).
     */
    private float price(BlockPos pos, BlockState state) {
        Float known = prices.get(state);
        if (known != null) return known;
        float price = -1;
        float hardness = state.getDestroySpeed(level, pos);
        boolean needs = state.requiresCorrectToolForDrops();
        ItemStack tool = CompanionTools.bestToolForBlock(owner, state);
        if (hardness >= 0 && (!needs || hardAllowed && !tool.isEmpty()) && his(owner, tool)) {
            float speed = Math.max(1, CompanionTools.breakSpeed(owner, tool, state));
            price = Math.max(1, (float)Math.ceil(hardness * (!needs || tool.isCorrectToolForDrops(state) ? 30 : 100) / speed));
        }
        prices.put(state, price);
        return price;
    }

    private boolean mayBreak(BlockPos pos, BlockState state) {
        if (!natural(state) || !state.getFluidState().isEmpty() || placedStone.test(pos) || sites.test(pos) || !owner.leashAllows(pos)) return false;
        for (Direction side : Direction.values()) {
            BlockPos near = pos.relative(side);
            BlockState other = at(near);
            if (!other.getFluidState().isEmpty() || side != Direction.DOWN && holds(near, other)) return false;
        }
        return !zone(pos);
    }

    /**
     * Something beside or on top that the block holds up and that would pop off with it: a torch, a ladder, a rail, a sign, a button, a
     * lantern, a carpet, a flower. CompanionBreath's rule of what rests on a block it cuts (not air, nothing a block simply replaces, no
     * whole block), kept to what needs the block to stand (no collision, broken by a piston's push, a carpet): a chest or a step beside
     * the way stands on its own, and the spec digs by them (the GameTest of the chest and the stair in the mine).
     */
    private boolean holds(BlockPos near, BlockState other) {
        // ponytail: blocks only; an item frame or a painting on the wall is an entity and is not looked for (the search reads no entities).
        // Upgrade: ask the Walker's check at the break for hanging entities on the block's faces.
        if (other.isAir() || other.canBeReplaced() || other.isCollisionShapeFullBlock(level, near)) return false;
        return other.getCollisionShape(level, near).isEmpty() || other.getPistonPushReaction() == PushReaction.DESTROY
                || other.is(BlockTags.WOOL_CARPETS) || other.is(Blocks.MOSS_CARPET);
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

    // The tools: what a way through stone may cost (ticket 13, «Решения Олега 03.12»).

    enum Verdict { OK, RESERVE, NO }

    /** A stack of his to wear: not one he carries for the player (CompanionSorting) nor the one he is giving him (CompanionHandOver). */
    private static boolean his(CompanionEntity c, ItemStack stack) {
        return stack.isEmpty() || !c.carriedForPlayer(stack) && stack.getCount() > c.work.handOver.reserved(stack);
    }

    private static int left(ItemStack stack) { return stack.isDamageableItem() ? stack.getMaxDamage() - stack.getDamageValue() : Integer.MAX_VALUE; }

    /**
     * Whether his tools last for the blocks of a way that give nothing without the right tool, in the way's order: each is broken with the
     * tool the walk takes for it (the fastest of his that takes its drop, the one with more wear left at the same speed, as
     * CompanionTools.bestToolForBlock chooses), and that tool has a use left for it, so a stone pickaxe on its last uses and a wooden one
     * do not pay for iron ore. NO when some block finds none; RESERVE when a tool would go into its last tenth and no wooden pickaxe can
     * be made: that is dug into only by a way with no other.
     */
    static Verdict verdict(CompanionEntity c, List<BlockState> hard) {
        if (hard.isEmpty()) return Verdict.OK;
        List<ItemStack> tools = new ArrayList<>();
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (!c.getItem(slot).isEmpty() && his(c, c.getItem(slot))) tools.add(c.getItem(slot));
        for (ItemStack held : new ItemStack[]{c.getMainHandItem(), c.getOffhandItem()}) if (!held.isEmpty() && his(c, held)) tools.add(held);
        int[] left = new int[tools.size()];
        boolean[] used = new boolean[tools.size()];
        for (int i = 0; i < left.length; i++) left[i] = left(tools.get(i));
        for (BlockState state : hard) {
            int best = -1;
            float fastest = 1;
            for (int i = 0; i < left.length; i++) {
                if (left[i] <= 0 || !tools.get(i).isCorrectToolForDrops(state)) continue;
                float speed = CompanionTools.breakSpeed(c, tools.get(i), state);
                if (speed > fastest || best >= 0 && speed == fastest && left[i] > left[best]) { best = i; fastest = speed; }
            }
            if (best < 0) return Verdict.NO;
            left[best]--;
            used[best] = true;
        }
        boolean reserve = false;
        for (int i = 0; i < left.length; i++)
            reserve |= used[i] && tools.get(i).isDamageableItem() && left[i] < Math.ceil(tools.get(i).getMaxDamage() * RESERVE);
        return !reserve || canCraftPickaxe(c) ? Verdict.OK : Verdict.RESERVE;
    }

    /** What his bag makes a wooden pickaxe of, as the crafting plans it: three planks and two sticks, and a bench by him or one made too. */
    private static boolean canCraftPickaxe(CompanionEntity c) {
        return c.level() instanceof ServerLevel level && CompanionCrafting.plan(level, c.companionInventory, "minecraft:wooden_pickaxe", 1, c.hasCraftingTableNearby()).success();
    }

    /** The blocks of the way that give nothing without the right tool, in its order. */
    static List<BlockState> hardBlocks(Path path) {
        List<BlockState> hard = new ArrayList<>();
        for (int i = 0; i < path.getNodeCount(); i++) if (path.getNode(i) instanceof CompanionNodeEvaluator.Dug dug) hard.addAll(dug.hard);
        return hard;
    }

    /**
     * The walk's digging, one for each navigation: when the next node of the path is a cell to dig out and he stands by it, its blocks
     * (the head one first) are broken as a player does, with the tool for them taken out and put back once the tunnel is behind him.
     * The rules are taken once for the path, asked again before each block and at its break: a block that may not be broken now (the
     * world changed, a fight began, the switch was turned off) stops the walk, and the way is searched again.
     */
    static final class Walker {
        private Path of;
        private CompanionDigging rules;
        private BlockPos swinging;
        /** The tool is out and the status line says so: put back when the tunnel is behind him or the walk is over. */
        private boolean active;
        private String statusBefore;

        /** Called by the navigation each tick; true when the tick was his (the path is not followed this tick). */
        boolean tick(CompanionNavigation nav, CompanionEntity c, ServerLevel level, Path path) {
            if (path == null || path.isDone() || !digsAhead(path)) { leave(c); return false; }
            if (!(path.getNextNode() instanceof CompanionNodeEvaluator.Dug next)) return false;
            double dx = c.getX() - (next.x + .5), dz = c.getZ() - (next.z + .5);
            if (dx * dx + dz * dz > 1.6 * 1.6 || Math.abs(c.getY() - next.y) > 1.5 || !c.onGround()) { reset(c); return false; }
            if (!allowed(c)) return refuse(nav, c);
            if (rules == null || of != path) { rules = new CompanionDigging(c, level, true); of = path; }
            for (int up = 1; up >= 0; up--) {
                BlockPos cell = new BlockPos(next.x, next.y + up, next.z);
                BlockState state = level.getBlockState(cell);
                if (open(state)) continue;
                if (!cell.equals(swinging)) {
                    if (rules.compute(next.x, next.y, next.z) == null) return refuse(nav, c);
                    swinging = cell.immutable();
                }
                begin(c);
                c.takeToolForBlock(state);
                ItemStack tool = c.getMainHandItem();
                if (tool.isDamageableItem() && !his(c, tool) || state.requiresCorrectToolForDrops() && !tool.isCorrectToolForDrops(state)) return refuse(nav, c);
                if (c.digBreaking.tick(level, cell)) {
                    if (rules.compute(next.x, next.y, next.z) == null) return refuse(nav, c);
                    var drops = CompanionTools.drops(state, level, cell, null, c, tool);
                    if (!nav.breakOwn(cell, () -> level.destroyBlock(cell, false, c, 512))) return refuse(nav, c);
                    CompanionTools.wearOnBreak(tool, level, state, cell, c);
                    c.dropHarvest(cell, drops);
                    c.digBreaking.reset();
                    swinging = null;
                }
                return true;
            }
            return false;
        }

        /** A cell of the tunnel at or after the one he is walking to: the tool stays out between its cells. */
        private static boolean digsAhead(Path path) {
            for (int i = Math.max(0, path.getNextNodeIndex() - 1); i < path.getNodeCount(); i++) if (path.getNode(i) instanceof CompanionNodeEvaluator.Dug) return true;
            return false;
        }

        private void begin(CompanionEntity c) {
            if (!active) { active = true; statusBefore = c.getLastTaskResult(); }
            if (!STATUS.equals(c.getLastTaskResult())) c.workStatus(STATUS);
        }

        private boolean refuse(CompanionNavigation nav, CompanionEntity c) {
            nav.stop();
            leave(c);
            return true;
        }

        /** Off the block he was breaking (not by it now): its cracks and the swing go. */
        private void reset(CompanionEntity c) {
            if (swinging != null) { c.digBreaking.reset(); swinging = null; }
        }

        /** The tunnel is behind him or the walk is over: no cracks left, the tool back where it was, the status line as it was. */
        private void leave(CompanionEntity c) {
            if (c.digBreaking.busy()) c.digBreaking.reset();
            swinging = null; rules = null; of = null;
            if (!active) return;
            active = false;
            c.putToolAway();
            if (STATUS.equals(c.getLastTaskResult())) c.workStatus(statusBefore == null ? "" : statusBefore);
            statusBefore = null;
        }
    }
}
