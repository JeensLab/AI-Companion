package dev.aicompanion.entity;

import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;

/** The game's judgement of cells (type, floor, collision) that the companion's own search (CompanionSearch, CompanionMoves) builds on. */
final class CompanionNodeEvaluator extends WalkNodeEvaluator {
    /** The dragon's breath in the region searched, as walls: never stepped into, waited out where there is no way round. */
    private java.util.List<net.minecraft.world.entity.AreaEffectCloud> breath = java.util.List.of();
    /** But for a cloud he is caught by already: a way out of it, through it, is a way (CompanionDragonBreath walks him out). */
    void keepOffBreath(java.util.List<net.minecraft.world.entity.AreaEffectCloud> clouds) {
        breath = clouds.stream().filter(cloud -> !CompanionDragonBreath.near(cloud, mob.getX(), mob.getY(), mob.getZ(), CompanionDragonBreath.MARGIN)).toList();
        ram = mob instanceof CompanionEntity c && c.dragonBreath.ram.on() && !c.dragonBreath.ram.hits(0) ? c.dragonBreath.ram : null;
    }
    /** The step into this cell has jammed him for long (CompanionStepWatch): a wall for a while; null: none. */
    net.minecraft.core.BlockPos shut;
    /** The ground by the dragon at the portal, walls likewise while he is out of it; null: none. */
    private CompanionDragonRam ram;
    /**
     * A lit portal is a wall for his own ways, but for the cells he stands in (a way out of the portal he came through). Strolling
     * by the player he stepped into the one he had just built and was in the Nether (in game 08.11); the End's exit, once the dragon is
     * dead, is a pit of portal level with the ground. He goes in only after the player or by order, and then the last step is straight
     * in, past the end of any route (CompanionPortals).
     */
    @Override
    public net.minecraft.world.level.pathfinder.PathType getPathType(net.minecraft.world.level.pathfinder.PathfindingContext context, int x, int y, int z) {
        var cell = new net.minecraft.core.BlockPos(x, y, z);
        var state = context.getBlockState(cell);
        if (state.is(net.minecraft.tags.BlockTags.PORTALS) && !mob.getBoundingBox().intersects(new net.minecraft.world.phys.AABB(cell)))
            return net.minecraft.world.level.pathfinder.PathType.BLOCKED;
        var type = super.getPathType(context, x, y, z);
        if (type == net.minecraft.world.level.pathfinder.PathType.RAIL) return underRail(context, state, x, y, z);
        // The cell over a rail is air over air: the game takes the rail for its floor.
        if (type != net.minecraft.world.level.pathfinder.PathType.OPEN && context.getPathTypeFromState(x, y - 1, z) == net.minecraft.world.level.pathfinder.PathType.RAIL
                && context.getPathTypeFromState(x, y, z) == net.minecraft.world.level.pathfinder.PathType.OPEN) return net.minecraft.world.level.pathfinder.PathType.OPEN;
        if (type == net.minecraft.world.level.pathfinder.PathType.DOOR_IRON_CLOSED) return ironDoor(context, cell, state, type);
        boolean hatch = type == net.minecraft.world.level.pathfinder.PathType.TRAPDOOR && openHatch(context, cell);
        if (hatch) plates.add(net.minecraft.world.level.ChunkPos.asLong(x, z));
        if (type == net.minecraft.world.level.pathfinder.PathType.DANGER_TRAPDOOR && openHatch(context, cell.below())
                || hatch && !holds(context, cell.below())) return net.minecraft.world.level.pathfinder.PathType.OPEN;
        // A shut wooden gate he may open by hand is a way through, as a shut wooden door is (idea BDGLW, #105): the game judges
        // it a fence, so his search went round the garden. A gate a redstone signal decides stays a fence: he is not to touch it.
        boolean gates = !(mob instanceof CompanionEntity companion) || companion.fenceGates();
        if (type != net.minecraft.world.level.pathfinder.PathType.FENCE || !canPassDoors() || !gates) return type;
        return state.getBlock() instanceof net.minecraft.world.level.block.FenceGateBlock
                && !state.getValue(net.minecraft.world.level.block.FenceGateBlock.OPEN) && !mob.level().hasNeighborSignal(cell)
                ? net.minecraft.world.level.pathfinder.PathType.WALKABLE_DOOR : type;
    }
    /**
     * A rail is nothing to his body and lies on a solid block: its cell is what it would be without it. The game shuts it to a mob that does not
     * stand on a rail already, and a line of rails from wall to wall was a wall to him (ticket 226). Not by a malus: a rail over a block a step up
     * would then hide the block from the search.
     */
    private static net.minecraft.world.level.pathfinder.PathType underRail(net.minecraft.world.level.pathfinder.PathfindingContext context,
            net.minecraft.world.level.block.state.BlockState state, int x, int y, int z) {
        if (state.getFluidState().is(net.minecraft.tags.FluidTags.WATER)) return net.minecraft.world.level.pathfinder.PathType.WATER;
        if (context.getPathTypeFromState(x, y - 1, z) == net.minecraft.world.level.pathfinder.PathType.DAMAGE_FIRE) return net.minecraft.world.level.pathfinder.PathType.DAMAGE_FIRE;
        return checkNeighbourBlocks(context, x, y, z, net.minecraft.world.level.pathfinder.PathType.WALKABLE);
    }
    /**
     * An open hatch is air, and what is under it his floor. The game calls the cell of any trapdoor and the one over it safe, open or shut, and takes the
     * top of an open plate for the floor: he walked in and fell (ticket 191, point 14). As air it is a drop like any other: stairs under it or a cellar
     * within a safe fall are a way, a shaft is none. With something to stand on right under it the hatch's own cell stays what the game calls it.
     */
    private static boolean openHatch(net.minecraft.world.level.pathfinder.PathfindingContext context, net.minecraft.core.BlockPos cell) {
        var state = context.getBlockState(cell);
        return state.getBlock() instanceof net.minecraft.world.level.block.TrapDoorBlock && state.getValue(net.minecraft.world.level.block.TrapDoorBlock.OPEN);
    }
    private static boolean holds(net.minecraft.world.level.pathfinder.PathfindingContext context, net.minecraft.core.BlockPos cell) {
        return switch (context.getPathTypeFromState(cell.getX(), cell.getY(), cell.getZ())) {
            case OPEN, WALKABLE, WATER, LAVA -> false;
            case TRAPDOOR -> !openHatch(context, cell);
            default -> true;
        };
    }
    /** The columns (x, z) of the open trapdoors met so far, whose plates may stand across a step: nearly no search meets one, and only by these is a block asked for. */
    private final it.unimi.dsi.fastutil.longs.LongSet plates = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();
    boolean metPlates() { return !plates.isEmpty(); }
    /** The cell holds an open trapdoor whose plate, a block high, stands on the edge he comes in by when he walks this way: the one opposite its FACING. */
    boolean plate(int x, int y, int z, net.minecraft.core.Direction way) {
        if (!plates.contains(net.minecraft.world.level.ChunkPos.asLong(x, z))) return false;
        var state = currentContext.getBlockState(new net.minecraft.core.BlockPos(x, y, z));
        return state.getBlock() instanceof net.minecraft.world.level.block.TrapDoorBlock && state.getValue(net.minecraft.world.level.block.TrapDoorBlock.OPEN)
                && state.getValue(net.minecraft.world.level.block.TrapDoorBlock.FACING) == way;
    }
    boolean openHatch(int x, int y, int z) { return openHatch(currentContext, new net.minecraft.core.BlockPos(x, y, z)); }
    /** The step looked for leaves a cell in flames (CompanionMoves.expand): out of them, through them, is a way. */
    boolean inFlames;
    /** The flames that shut a way of this search, no more than {@link #FLAMES}: with one of them out it is worth another search (CompanionNavigation.flameOut). */
    final it.unimi.dsi.fastutil.longs.LongSet flames = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();
    private static final int FLAMES = 64;
    /**
     * What burns in the cell, at his feet or head, or right under it (the air over a fire is the fire's own cell to the game), and sets him alight for eight
     * seconds, past his armour; null: nothing, or fire does him no harm. Magma and a campfire only scorch, and stay a price.
     */
    net.minecraft.core.BlockPos flame(int x, int y, int z) {
        if (mob.fireImmune() || mob.hasEffect(net.minecraft.world.effect.MobEffects.FIRE_RESISTANCE)) return null;
        for (int up = 1; up >= -1; up--) {
            var at = new net.minecraft.core.BlockPos(x, y + up, z);
            if (burns(currentContext.getBlockState(at))) return at;
        }
        return null;
    }
    static boolean burns(net.minecraft.world.level.block.state.BlockState state) {
        return state.is(net.minecraft.tags.BlockTags.FIRE) || state.is(net.minecraft.world.level.block.Blocks.LAVA_CAULDRON);
    }
    /** What the search knows of each shut iron door cell it came to (CompanionIronDoors.verdict), by the cell of its lower half; one search's. */
    private final it.unimi.dsi.fastutil.longs.Long2ObjectMap<CompanionIronDoors.Verdict> ironDoors = new it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<>();
    /**
     * A shut iron door is a wall unless he opens it by a button, lever or plate on each of its sides, or may break it (ticket 35): then
     * a cell as a wooden door's is, dearer by what passing it takes (malusAt). Read once per door; the switch off: a wall as it was.
     */
    private net.minecraft.world.level.pathfinder.PathType ironDoor(net.minecraft.world.level.pathfinder.PathfindingContext context, net.minecraft.core.BlockPos cell,
            net.minecraft.world.level.block.state.BlockState state, net.minecraft.world.level.pathfinder.PathType type) {
        if (!(mob instanceof CompanionEntity companion) || !companion.gateGoal.iron.on || !CompanionIronDoors.shutIron(state)) return type;
        var lower = CompanionIronDoors.lower(state, cell);
        var verdict = ironDoors.get(lower.asLong());
        if (verdict == null) {
            verdict = companion.gateGoal.iron.refused(lower, mob.level().getGameTime()) ? new CompanionIronDoors.Verdict(null, null, false, 0)
                    : companion.gateGoal.iron.verdict(context.level(), lower);
            ironDoors.put(lower.asLong(), verdict);
        }
        return verdict.passable() ? net.minecraft.world.level.pathfinder.PathType.WALKABLE_DOOR : type;
    }
    // What the companion's own search (CompanionSearch) asks of the game's judgement of cells; a cell is one Node for the search.
    net.minecraft.world.level.pathfinder.PathType typeAt(int x, int y, int z) { return getCachedPathType(x, y, z); }
    /** The mob's malus for the cell's type, flames a wall; by a lava lake that stands still (and nothing else hot) the game's malus of «fire near» is cut to a wall's. */
    float malusAt(net.minecraft.world.level.pathfinder.PathType type, int x, int y, int z) {
        if (shut != null && shut.getX() == x && shut.getY() == y && shut.getZ() == z) return -1;
        if (!breath.isEmpty() && CompanionDragonBreath.near(breath, x + .5, y, z + .5, CompanionDragonBreath.WALL)) return -1;
        if (ram != null && ram.hits(x + .5, y, z + .5, CompanionDragonRam.WALL)) return -1;
        if (type == net.minecraft.world.level.pathfinder.PathType.DAMAGE_FIRE && !inFlames) {
            var flame = flame(x, y, z);
            if (flame != null) {
                if (flames.size() < FLAMES) flames.add(flame.asLong());
                return -1;
            }
        }
        float malus = mob.getPathfindingMalus(type);
        // An iron door passed by a button or the pickaxe costs what that takes, in the ticks a walked block costs (CompanionMoves.cost).
        if (type == net.minecraft.world.level.pathfinder.PathType.WALKABLE_DOOR && !ironDoors.isEmpty()) {
            var verdict = ironDoors.get(net.minecraft.core.BlockPos.asLong(x, y, z));
            if (verdict != null) malus += verdict.extra() * 2 / CompanionMoves.TICKS_PER_BLOCK;
        }
        boolean settled = type == net.minecraft.world.level.pathfinder.PathType.DANGER_FIRE && malus > CompanionLava.SETTLED_MALUS
                && CompanionLava.onlySettledLavaNear(mob.level(), x, y, z, pos -> getPathTypeFromState(mob.level(), pos));
        return settled ? CompanionLava.SETTLED_MALUS : malus;
    }
    /**
     * Afloat the game starts a route at the top of the water column he is in. Under a ceiling that cell has no room for his head and
     * no move leaves it, so in a flooded tunnel no route began (and none led back from the work): it starts at his own cell then.
     */
    @Override
    public Node getStart() {
        Node start = fromBoxCorner(super.getStart());
        if (start == null || start.costMalus >= 0 || !mob.isInWater() || !canFloat()) return start;
        var at = mob.blockPosition();
        var type = typeAt(at.getX(), at.getY(), at.getZ());
        float malus = mob.getPathfindingMalus(type);
        return malus >= 0 ? mark(at.getX(), at.getY(), at.getZ(), type, malus) : start;
    }
    /**
     * Where his own cell will not do (a fence post), the game starts the route in the cell of a corner of his box, and an edge exactly
     * on the line to the next cell counts as that cell: behind a fence corner, a cell he does not reach, so every route began there
     * and he stood still under a skeleton's arrows (ticket 158). The corners are of a box a hair smaller, in the game's order and at its height.
     */
    private Node fromBoxCorner(Node start) {
        var own = mob.blockPosition();
        if (start == null || start.x == own.getX() && start.z == own.getZ()) return start;
        var box = mob.getBoundingBox().deflate(CORNER_INSET, 0, CORNER_INSET);
        var pos = new net.minecraft.core.BlockPos.MutableBlockPos();
        if (canStartAt(pos.set(box.minX, start.y, box.minZ)) || canStartAt(pos.set(box.minX, start.y, box.maxZ))
                || canStartAt(pos.set(box.maxX, start.y, box.minZ)) || canStartAt(pos.set(box.maxX, start.y, box.maxZ))) return getStartNode(pos);
        return start;
    }
    private static final double CORNER_INSET = .01;
    double floorAt(int x, int y, int z) { return getFloorLevel(new net.minecraft.core.BlockPos(x, y, z)); }
    double floorAt(net.minecraft.core.BlockPos pos) { return getFloorLevel(pos); }
    /**
     * A ladder, vine or other block a living thing climbs in (the game's own rule: an open hatch over the top of a ladder too), but not
     * scaffolding: a mob never sneaks, so it stands on scaffolding and could climb up the player's but never down it again.
     */
    boolean climbableAt(int x, int y, int z) {
        var cell = new net.minecraft.core.BlockPos(x, y, z);
        var state = currentContext.level().getBlockState(cell);
        return state.isLadder(mob.level(), cell, mob) && !state.is(net.minecraft.world.level.block.Blocks.SCAFFOLDING);
    }
    /** A cell as a way lands on it from a fall of two blocks or more: a node of its own beside the plain one (CompanionMoves.fall). */
    static final class Landing extends Node {
        Landing(int x, int y, int z) { super(x, y, z); }
    }
    private final it.unimi.dsi.fastutil.ints.Int2ObjectMap<Landing> landings = new it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap<>();
    /**
     * A cell inside the rock that a way digs out (CompanionMoves.dig): he stands in it once its blocks are broken, which the walk
     * does when it comes to it (CompanionDigging.Walker). A node of its own beside the plain one; {@code hard}: its blocks that give nothing
     * without the right tool (stone and ore: a pickaxe of their tier), the head one first.
     */
    static final class Dug extends Node {
        final java.util.List<net.minecraft.world.level.block.state.BlockState> hard;
        Dug(int x, int y, int z, java.util.List<net.minecraft.world.level.block.state.BlockState> hard) { super(x, y, z); this.hard = hard; type = net.minecraft.world.level.pathfinder.PathType.WALKABLE; }
    }
    private final it.unimi.dsi.fastutil.ints.Int2ObjectMap<Dug> dugs = new it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap<>();
    Node dug(int x, int y, int z, java.util.List<net.minecraft.world.level.block.state.BlockState> hard) { return dugs.computeIfAbsent(Node.createHash(x, y, z), key -> new Dug(x, y, z, hard)); }
    /**
     * A cell of a bridge he lays on the way (CompanionMoves.lay): over lava, or over a drop, the block under it put down from the cell before
     * it as he comes to it (CompanionBridge). A node of its own beside the plain one; {@code run}: the blocks laid one after another up to it.
     */
    static final class Laid extends Node {
        int run;
        Laid(int x, int y, int z) { super(x, y, z); type = net.minecraft.world.level.pathfinder.PathType.WALKABLE; }
    }
    private final it.unimi.dsi.fastutil.ints.Int2ObjectMap<Laid> laids = new it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap<>();
    Laid laid(int x, int y, int z) { return laids.computeIfAbsent(Node.createHash(x, y, z), key -> new Laid(x, y, z)); }
    @Override
    public void prepare(net.minecraft.world.level.PathNavigationRegion level, net.minecraft.world.entity.Mob mob) {
        super.prepare(level, mob);
        landings.clear();
        dugs.clear();
        laids.clear();
        ironDoors.clear();
        plates.clear();
    }
    /** The landing node of the cell {@code plain} is. */
    Node landing(Node plain) {
        Landing node = landings.computeIfAbsent(Node.createHash(plain.x, plain.y, plain.z), key -> new Landing(plain.x, plain.y, plain.z));
        // The plain node's judgement of the cell may be raised after the landing was made (mark keeps the highest malus).
        node.type = plain.type;
        node.costMalus = plain.costMalus;
        return node;
    }
    /** The world as this search sees it (the snapshot its cells are read from). */
    net.minecraft.world.level.CollisionGetter level() { return currentContext.level(); }
    boolean collides(net.minecraft.world.phys.AABB box) { return !currentContext.level().noCollision(mob, box); }
    /**
     * The water straight up from (x, y, z) ends in air within {@code blocks}, and none of it is a bubble column that drags down (over
     * magma): a way up to breathe at its top, not a pocket of water under rock (review 08.11) nor deeper than his breath.
     */
    boolean airUp(int x, int y, int z, int blocks) {
        var pos = new net.minecraft.core.BlockPos.MutableBlockPos(x, y, z);
        for (int i = 0; i <= blocks; i++, pos.move(0, 1, 0)) {
            var state = currentContext.level().getBlockState(pos);
            if (!state.getFluidState().is(net.minecraft.tags.FluidTags.WATER)) return state.isAir();
            if (state.hasProperty(net.minecraft.world.level.block.BubbleColumnBlock.DRAG_DOWN)
                    && state.getValue(net.minecraft.world.level.block.BubbleColumnBlock.DRAG_DOWN)) return false;
        }
        return false;
    }
    Node mark(int x, int y, int z, net.minecraft.world.level.pathfinder.PathType type, float malus) {
        Node node = getNode(x, y, z);
        node.type = type;
        node.costMalus = Math.max(node.costMalus, malus);
        return node;
    }
}
