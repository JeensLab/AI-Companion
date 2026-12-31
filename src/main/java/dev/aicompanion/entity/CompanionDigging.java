package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.PointedDripstoneBlock;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.level.pathfinder.Path;
import net.neoforged.neoforge.common.Tags;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Digging on the way (ticket 13): the rules of what he may dig out of a route (the search asks, CompanionMoves.dig) and the walk's
 * digging itself ({@link Walker}: real swings, sound, drop and pickup, as CompanionCaveStairs breaks). Only nature is dug (dirt,
 * stone, sand, gravel, clay, snow, leaves, ore, netherrack); stone and ore only with a tool of his that takes their drop, soft ground by
 * hand. What was made by hand is never touched: every natural block the player set down (CompanionPlayerBuilds), his building sites, nothing
 * within three blocks of a door, a bed or glass, and no block that holds up a torch, a ladder, a sign or a flower. No block beside a
 * liquid, no sand or gravel over a dug cell, and the floor under it stays whole; so do the floors of the stairs of his own mine. The same
 * rules are asked again at every break, in the world as it is by then.
 */
final class CompanionDigging {
    /** The zone around a door, a bed or glass in which nothing is dug. */
    private static final int ZONE = 3;
    /** The ticks a block costs to come out beyond the swings: the tool taken, the drop picked up. */
    private static final float EXTRA = 4;
    /** A tool that has this share of its wear left is kept for the walk's end when no new one can be made. */
    private static final float RESERVE = .1F;

    /** What one cell of the way costs to dig out: ticks of the swings, and its blocks that give nothing without the right tool, the head one first. */
    record Dig(float ticks, List<BlockState> hard) { }

    private final CompanionEntity owner;
    private final BlockGetter level;
    private final boolean hardAllowed;
    private final Predicate<BlockPos> placed, sites, refused;
    /** The floors of the stairs of his mine: with one dug out the next stair is two blocks up, and he stays below (run r155c, seed 7). */
    private final Set<BlockPos> stairFloors;
    private final Map<BlockState, Float> prices = new HashMap<>();
    /** The doors, beds and glass of each cube of eight, as BlockPos longs: the zone is asked by distance to these, not by a scan of its cells. */
    private final it.unimi.dsi.fastutil.longs.Long2ObjectMap<long[]> triggers = new it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<>();

    /** The rules of a way over a sea (CompanionCrossing): what his pickaxe is not to be worn out on goes by hand. */
    CompanionDigging overSea(boolean sea) { this.sea = sea; return this; }
    private boolean sea;

    /** {@code level}: the world the rules read (the search's snapshot, or the real one); {@code hardAllowed}: stone and ore too. */
    CompanionDigging(CompanionEntity owner, BlockGetter level, boolean hardAllowed) {
        this.owner = owner; this.level = level; this.hardAllowed = hardAllowed;
        ServerLevel server = owner.getOwnerId() != null && owner.level() instanceof ServerLevel s ? s : null;
        CompanionPlayerBuilds builds = server == null ? null : CompanionPlayerBuilds.get(server.getServer());
        this.placed = builds == null ? pos -> false : builds.placedStone(owner.getOwnerId(), server).or(builds.placedNatural(owner.getOwnerId(), server));
        this.sites = server == null ? pos -> false : CompanionPicking.sites(owner, server);
        // The record of the mine keeps no dimension, and a mine is dug in the Overworld only.
        this.stairFloors = owner.level().dimension() == Level.OVERWORLD ? owner.mineSite().stairFloors() : Set.of();
        this.refused = owner.getNavigation() instanceof CompanionNavigation nav ? nav::refusedDig : pos -> false;
    }

    /**
     * Whether he may dig on his way now: the switch on, no fight, no evening by the fire (a stroll leaves the world as it is), and no mine
     * expedition: the mine digs by its own rules (lava, the floor of the kept way up), and a passage of the walk would bypass its record.
     */
    static boolean allowed(CompanionEntity c) { return c.digThroughOn && c.getTarget() == null && !c.campfire.active() && c.work.job != CompanionWork.Job.EXPEDITION; }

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
            if (price < 0 || !mayBreak(pos, state, pos == head)) return null;
            ticks += price + EXTRA;
            if (state.requiresCorrectToolForDrops()) hard.add(state);
            if (!top) { top = true; if (at(pos.above()).getBlock() instanceof FallingBlock) return null; }
        }
        if (top && !floor(feet.below())) return null;
        return new Dig(ticks, List.copyOf(hard));
    }

    /**
     * The price of a stair down into the cell (x, y, z) from the one a block over it beside: its two blocks and the one over them, which
     * his head passes; null if he may not break one of them, or there is no floor that holds.
     */
    Dig stair(int x, int y, int z) {
        Dig cell = column(x, y, z);
        BlockPos top = new BlockPos(x, y + 2, z);
        BlockState state = at(top);
        if (cell == null || !floor(new BlockPos(x, y - 1, z))) return null;
        if (open(state)) return cell;
        float price = price(top, state);
        if (price < 0 || !mayBreak(top, state, true) || at(top.above()).getBlock() instanceof FallingBlock) return null;
        List<BlockState> hard = new ArrayList<>(cell.hard);
        if (state.requiresCorrectToolForDrops()) hard.addFirst(state);
        return new Dig(cell.ticks + price + EXTRA, List.copyOf(hard));
    }

    /** The rules asked anew for a cell of the walked way, in the world as it is by now. */
    private Dig asked(net.minecraft.world.level.pathfinder.Node cell, boolean stair) {
        columns.clear();
        return stair ? stair(cell.x, cell.y, cell.z) : column(cell.x, cell.y, cell.z);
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
        // ponytail: stone and ore only with the switch «правильный инструмент» on: off, the walk takes no tool and would refuse the tunnel the search offered.
        // Upgrade: accept a pickaxe already in his hand.
        // On a way over a sea with no pickaxe left: the Nether's own stone goes by hand (Walker).
        if (sea && tool.isEmpty() && hardAllowed && state.is(BlockTags.BASE_STONE_NETHER)) price = (float)Math.ceil(hardness * 100);
        else if (hardness >= 0 && (!needs || hardAllowed && !tool.isEmpty() && owner.rightToolForBlock()) && his(owner, tool)) {
            float speed = Math.max(1, CompanionTools.breakSpeed(owner, tool, state));
            price = Math.max(1, (float)Math.ceil(hardness * (!needs || tool.isCorrectToolForDrops(state) ? 30 : 100) / speed));
        }
        prices.put(state, price);
        return price;
    }

    /** {@code head}: the upper block of the cell; what hangs from it (a hanging sign) is the cell's lower one, the lower block has only a floor under it. */
    boolean mayBreak(BlockPos pos, BlockState state, boolean head) {
        return natural(state) && spares(pos, state, head);
    }

    /** The same but for what the block itself is: nothing of the player's, nothing that hangs or stands on it, no liquid by it, no door, bed or glass near. */
    boolean spares(BlockPos pos, BlockState state, boolean head) {
        if (!state.getFluidState().isEmpty() || placed.test(pos) || sites.test(pos) || refused.test(pos) || stairFloors.contains(pos) || !owner.leashAllows(pos)) return false;
        for (Direction side : Direction.values()) {
            BlockPos near = pos.relative(side);
            BlockState other = at(near);
            // Under the head block is his own cell: what stands on its floor (a torch, a flower, a carpet) is no business of the block over it, only what hangs does.
            // The floor torch in his own cell holds nothing of the wall beside it (he lights his stairs where he stands); any other torch marks a lit passage, and its walls stay.
            boolean held = side == Direction.DOWN ? head && hangs(other) : holds(near, other) && !(floorTorch(other) && near.equals(owner.blockPosition()));
            if (!other.getFluidState().isEmpty() || held) return false;
        }
        return !zone(pos);
    }

    /** A torch on the floor (not the wall one): it is held up by the block under it. */
    private static boolean floorTorch(BlockState state) { return state.is(Blocks.TORCH) || state.is(Blocks.SOUL_TORCH) || state.is(Blocks.REDSTONE_TORCH); }

    /**
     * Hung from the block above it and popping off with it. ponytail: the known ceiling blocks of the game; a modded one is not in the list
     * and the column under it is dug. Upgrade: ask the block's own update, with the block above gone.
     */
    private static boolean hangs(BlockState state) {
        return state.is(BlockTags.CEILING_HANGING_SIGNS) || state.is(Blocks.SPORE_BLOSSOM) || state.is(Blocks.HANGING_ROOTS) || state.is(Blocks.CAVE_VINES)
                || state.is(Blocks.CAVE_VINES_PLANT) || state.is(Blocks.WEEPING_VINES) || state.is(Blocks.WEEPING_VINES_PLANT)
                || state.is(Blocks.LANTERN) && state.getValue(LanternBlock.HANGING) || state.is(Blocks.SOUL_LANTERN) && state.getValue(LanternBlock.HANGING)
                || state.is(Blocks.VINE) && state.getValue(VineBlock.UP)
                || state.is(Blocks.POINTED_DRIPSTONE) && state.getValue(PointedDripstoneBlock.TIP_DIRECTION) == Direction.DOWN;
    }

    /**
     * Something beside or on top that the block holds up and that would pop off with it: a torch, a ladder, a rail, a sign, a button, a
     * lantern, a carpet, a flower. CompanionBreath's rule of what rests on a block it cuts (not air, nothing a block simply replaces, no
     * whole block), kept to what needs the block to stand (no collision, broken by a piston's push, a carpet): a chest or a step beside
     * the way stands on its own, and the spec digs by them (the GameTest of the chest and the stair in the mine).
     */
    private boolean holds(BlockPos near, BlockState other) {
        // Blocks only: the search reads no entities; an item frame or a painting is looked for at the break ({@link #hung}).
        if (other.isAir() || other.canBeReplaced() || other.isCollisionShapeFullBlock(level, near)) return false;
        return other.getCollisionShape(level, near).isEmpty() || other.getPistonPushReaction() == PushReaction.DESTROY
                || other.is(BlockTags.WOOL_CARPETS) || other.is(Blocks.MOSS_CARPET);
    }

    /** An item frame or a painting on one of its faces. */
    static boolean hung(ServerLevel level, BlockPos pos) {
        return !level.getEntitiesOfClass(net.minecraft.world.entity.decoration.HangingEntity.class, new net.minecraft.world.phys.AABB(pos).inflate(.05)).isEmpty();
    }

    private static boolean builtZone(BlockState state) {
        return state.is(BlockTags.DOORS) || state.is(BlockTags.BEDS) || state.is(Tags.Blocks.GLASS_BLOCKS) || state.is(Tags.Blocks.GLASS_PANES);
    }

    /** A door, a bed or glass within three blocks: the cubes of eight round the cell are read once each, then asked by distance. */
    private boolean zone(BlockPos pos) {
        for (int cx = (pos.getX() - ZONE) >> 3; cx <= (pos.getX() + ZONE) >> 3; cx++)
            for (int cy = (pos.getY() - ZONE) >> 3; cy <= (pos.getY() + ZONE) >> 3; cy++)
                for (int cz = (pos.getZ() - ZONE) >> 3; cz <= (pos.getZ() + ZONE) >> 3; cz++)
                    for (long cell : cube(cx, cy, cz))
                        if (Math.abs(BlockPos.getX(cell) - pos.getX()) <= ZONE && Math.abs(BlockPos.getY(cell) - pos.getY()) <= ZONE && Math.abs(BlockPos.getZ(cell) - pos.getZ()) <= ZONE) return true;
        return false;
    }

    private static final long[] NONE = new long[0];

    private long[] cube(int cx, int cy, int cz) {
        long key = BlockPos.asLong(cx, cy, cz);
        long[] known = triggers.get(key);
        if (known != null) return known;
        it.unimi.dsi.fastutil.longs.LongArrayList found = null;
        for (BlockPos cell : BlockPos.betweenClosed(cx << 3, cy << 3, cz << 3, (cx << 3) + 7, (cy << 3) + 7, (cz << 3) + 7)) {
            BlockState state = at(cell);
            if (state.isAir() || !builtZone(state)) continue;
            if (found == null) found = new it.unimi.dsi.fastutil.longs.LongArrayList();
            found.add(cell.asLong());
        }
        known = found == null ? NONE : found.toLongArray();
        triggers.put(key, known);
        return known;
    }

    // The tools: what a way through stone may cost (ticket 13, «Решения Олега 03.12»).

    enum Verdict { OK, RESERVE, NO }

    /** A stack of his to wear: not one he carries for the player (CompanionSorting) nor the one he is giving him (CompanionHandOver). */
    static boolean his(CompanionEntity c, ItemStack stack) {
        return stack.isEmpty() || !c.carriedForPlayer(stack) && stack.getCount() > c.work.handOver.reserved(stack);
    }

    private static int left(ItemStack stack) { return stack.isDamageableItem() ? stack.getMaxDamage() - stack.getDamageValue() : Integer.MAX_VALUE; }

    /** More than the last tenth of its wear left. */
    private static boolean fit(ItemStack stack, int left) { return !stack.isDamageableItem() || left > stack.getMaxDamage() * RESERVE; }

    /** The fastest tool of his for the block with more than its last tenth left; empty when he has none. */
    private static ItemStack fitTool(CompanionEntity c, BlockState state) {
        List<ItemStack> tools = new ArrayList<>(List.of(c.getMainHandItem(), c.getOffhandItem()));
        for (int slot = 0; slot < c.getContainerSize(); slot++) tools.add(c.getItem(slot));
        ItemStack best = ItemStack.EMPTY;
        float fastest = 1;
        for (ItemStack stack : tools) {
            if (stack.isEmpty() || !his(c, stack) || !fit(stack, left(stack)) || !stack.isCorrectToolForDrops(state)) continue;
            float speed = CompanionTools.breakSpeed(c, stack, state);
            if (speed > fastest || !best.isEmpty() && speed == fastest && left(stack) > left(best)) { best = stack; fastest = speed; }
        }
        return best;
    }

    /**
     * Whether his tools last for the blocks of a way that give nothing without the right tool, in the way's order: each is broken with the
     * tool the walk takes for it (the fastest of his that takes its drop, the one with more wear left at the same speed, as
     * CompanionTools.bestToolForBlock chooses), and that tool has a use left for it, so a stone pickaxe on its last uses and a wooden one
     * do not pay for iron ore. NO when some block finds none; RESERVE when a tool would go into its last tenth and no wooden pickaxe can
     * be made: that is dug into only by a way with no other.
     */
    static Verdict verdict(CompanionEntity c, List<BlockState> hard) { return verdict(c, hard, false); }

    /** {@code sea}: on a way over a sea the Nether's own stone is for a tool with more than its last tenth left, while he has one (Walker). */
    static Verdict verdict(CompanionEntity c, List<BlockState> hard, boolean sea) {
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
            for (boolean spared = sea && state.is(BlockTags.BASE_STONE_NETHER); best < 0; spared = false) {
                for (int i = 0; i < left.length; i++) {
                    if (left[i] <= 0 || spared && !fit(tools.get(i), left[i]) || !tools.get(i).isCorrectToolForDrops(state)) continue;
                    float speed = CompanionTools.breakSpeed(c, tools.get(i), state);
                    if (speed > fastest || best >= 0 && speed == fastest && left[i] > left[best]) { best = i; fastest = speed; }
                }
                if (!spared) break;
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

    /**
     * What his own bag makes a wooden pickaxe of, as the crafting plans it: three planks and two sticks, and a bench by him or one made too.
     * Not what he carries for the player or is giving him: that pays for no pickaxe of his.
     */
    private static boolean canCraftPickaxe(CompanionEntity c) {
        if (!(c.level() instanceof ServerLevel level)) return false;
        List<ItemStack> own = new ArrayList<>(c.companionInventory.size());
        for (ItemStack stack : c.companionInventory)
            own.add(stack.isEmpty() || c.carriedForPlayer(stack) ? ItemStack.EMPTY : stack.copyWithCount(Math.max(0, stack.getCount() - c.work.handOver.reserved(stack))));
        return CompanionCrafting.plan(level, own, "minecraft:wooden_pickaxe", 1, c.hasCraftingTableNearby()).success();
    }

    /** His tools last for the way if the Nether's own stone is broken by hand (netherrack two seconds a block, basalt and blackstone six, no drop), as a player does with a pickaxe near its end. */
    static boolean byHand(CompanionEntity c, Path path) {
        List<BlockState> rest = hardBlocks(path);
        rest.removeIf(state -> state.is(BlockTags.BASE_STONE_NETHER));
        return verdict(c, rest) != Verdict.NO;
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
        /** The tool is out (the activity says «пробивает проход»): put back when the tunnel is behind him or the walk is over. */
        private boolean active;
        private ItemStack handBefore = ItemStack.EMPTY;
        /** The item of the tool he took for the blocks: the hand is given back only while it is still that (a rescue or a new order may have put something else there). */
        private net.minecraft.world.item.Item took = net.minecraft.world.item.Items.AIR;

        /** Whether he is breaking his way through now: the activity he is asked about says so (CompanionEntity.getActivityForAi), the task result is not touched. */
        boolean digging() { return active; }

        /** He broke a block of his tunnel in the last five seconds: a walk found now (a recompute, a pickup that broke off the follow) is no reason to leave it. */
        boolean recently(long now) { return active || now - lastDug <= 100; }
        private long lastDug = Long.MIN_VALUE / 2;

        /** Called by the navigation each tick; true when the tick was his (the path is not followed this tick). */
        boolean tick(CompanionNavigation nav, CompanionEntity c, ServerLevel level, Path path) {
            if (path == null || path.isDone() || !digsAhead(path)) { leave(c); return false; }
            if (!(path.getNextNode() instanceof CompanionNodeEvaluator.Dug next)) return false;
            double dx = c.getX() - (next.x + .5), dz = c.getZ() - (next.z + .5);
            if (dx * dx + dz * dz > 1.6 * 1.6 || Math.abs(c.getY() - next.y) > 1.5 || !c.onGround()) { reset(c); return false; }
            if (!allowed(c)) return refuse(nav, c, null);
            if (rules == null || of != path) { rules = new CompanionDigging(c, level, true).overSea(path instanceof CompanionSearch.Found found && found.sea); of = path; }
            // A stair down (CompanionMoves.dig): the block over the cell too, his head passes it on the step.
            boolean down = path.getNextNodeIndex() > 0 && path.getNode(path.getNextNodeIndex() - 1).y > next.y;
            for (int up = down ? 2 : 1; up >= 0; up--) {
                BlockPos cell = new BlockPos(next.x, next.y + up, next.z);
                BlockState state = level.getBlockState(cell);
                if (open(state)) continue;
                if (!cell.equals(swinging)) {
                    if (rules.asked(next, down) == null || hung(level, cell)) return refuse(nav, c, cell);
                    swinging = cell.immutable();
                }
                begin(c);
                // On a way over a sea the last tenth of a pickaxe is not worn on the Nether's own stone: another of his goes for it, or his hand.
                ItemStack spare = rules.sea && state.is(BlockTags.BASE_STONE_NETHER) ? fitTool(c, state) : null;
                boolean bare = spare != null && spare.isEmpty();
                if (bare) { if (c.getMainHandItem().isDamageableItem()) c.unequipForSupport("mainhand"); }
                else if (spare == null || spare == CompanionTools.bestToolForBlock(c, state)) c.takeToolForBlock(state);
                else if (spare != c.getMainHandItem()) c.equipment.equipStackForWork(spare);
                ItemStack tool = c.getMainHandItem();
                took = tool.getItem();
                if (tool.isDamageableItem() && !his(c, tool) || !bare && state.requiresCorrectToolForDrops() && !tool.isCorrectToolForDrops(state)) return refuse(nav, c, cell);
                if (c.digBreaking.tick(level, cell)) {
                    if (rules.asked(next, down) == null) return refuse(nav, c, cell);
                    var drops = CompanionTools.drops(state, level, cell, null, c, tool);
                    if (!nav.breakOwn(cell, () -> level.destroyBlock(cell, false, c, 512))) return refuse(nav, c, cell);
                    c.loot.broke(cell);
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

        /** The tool is about to be taken: what he holds now is what is owed back. */
        private void begin(CompanionEntity c) {
            lastDug = c.level().getGameTime();
            if (!active) { active = true; handBefore = c.getMainHandItem().copy(); }
        }

        /**
         * A block he may not or cannot break now: the walk stops and the way is searched again. {@code cell}: the block that did not go
         * (null: the rules as a whole, the switch or a fight, which the search asks itself): the search leaves it out for a while, or it
         * would offer the same tunnel again, and he would stop at it again, for ever.
         */
        private boolean refuse(CompanionNavigation nav, CompanionEntity c, BlockPos cell) {
            if (cell != null) nav.refuseDig(cell);
            nav.stop();
            leave(c);
            return true;
        }

        /** Off the block he was breaking (not by it now): its cracks and the swing go. */
        private void reset(CompanionEntity c) {
            if (swinging != null) { c.digBreaking.reset(); swinging = null; }
        }

        /** The tunnel is behind him or the walk is over: no cracks left, the tool back where it was. */
        private void leave(CompanionEntity c) {
            if (c.digBreaking.busy()) c.digBreaking.reset();
            swinging = null; rules = null; of = null;
            if (!active) return;
            active = false;
            c.putToolAway();
            // A call-off, a new order or a rescue that began forgot what the equipment kept for putToolAway (CompanionRecovery.restoreHand): the hand he had is put back here.
            if (!ItemStack.matches(c.getMainHandItem(), handBefore) && c.getMainHandItem().is(took)) {
                if (handBefore.isEmpty()) c.unequipForSupport("mainhand");
                else c.equipForSupport(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(handBefore.getItem()).toString());
            }
            handBefore = ItemStack.EMPTY;
        }
    }
}
