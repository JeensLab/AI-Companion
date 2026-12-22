package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.BasePressurePlateBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FaceAttachedHorizontalDirectionalBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A shut iron door on his way (ticket 35): a door the game does not let a hand open is a wall to the game's search and to the movement,
 * so a base with an iron door and a button was shut to him. He uses a button, a lever or a pressure plate within two blocks of the door
 * on his side that powers it itself (it or the block it is fixed to touches the door; one wired to it by dust or repeaters is not known), as a player does: presses the button and walks through while it holds, pulls the lever and puts it back afterwards,
 * steps on the plate; a button or a lever is pressed only when he sees it, as a player does. A passage he could not open again from the
 * other side is a one-way one: the search does not take it. A door of a stronghold's prison cells that nothing powers (the
 * stronghold's doors made with no button; a small door of its other pieces gets one on each side, though the outer one is lost where the
 * piece ends on a chunk's edge, and that door is a one-way passage to him) that is neither within a building of the
 * player's, nor by a chest of his, nor set down by a player may be broken by him honestly, with a pickaxe of his own and in real time, as the search weighs the detour round it against the swings; any other door is the player's, never
 * broken, a wall when nothing opens it. The world puts nothing that powers a cell's door, so one that anything powers is a player's and never
 * broken: an opener wired to it on either side, redstone by it or under it. An opener that did not open the door is not used again for five minutes. Levers farther than two blocks
 * (pistons, traps) are never touched. The search asks {@link #verdict} for each door cell once (CompanionNodeEvaluator): the walk, {@link #tick}, is called by the
 * navigation each tick, and begins only when the next nodes of the path hold a shut iron door.
 */
public final class CompanionIronDoors {
    /** Blocks around the door in which an opener counts, and how far he reaches one (a player's reach is 4.5). */
    private static final int AROUND = 2;
    private static final double REACH = 4.5, REACH_SQR = REACH * REACH;
    /** Ticks the search is told it costs to open a door (the press, the wait) and to break one beyond its swings (the tool taken, the drop picked up). */
    static final float OPEN_TICKS = 12, BREAK_EXTRA = 10;
    /** How long he waits for a lever or a plate to open the door, and for a button, before he gives the opener up. */
    private static final int WAIT = 24, WALK = 60, THROUGH = 100;
    private static final int REFUSED = 400, RESTORE_FOR = 1200, TRIES = 3, BREAK_GIVE_UP = 600;

    /** What opens a door by hand. */
    enum Kind { BUTTON, LEVER, PLATE }

    record Opener(Kind kind, BlockPos pos) { }

    /**
     * What the search and the walk know of a door: the nearest opener he can use on each side of it (one in the door's own plane counts for both, if he can use it from both),
     * whether he may break it (never a door that anything powers), and what passing it costs in ticks beyond the walk.
     */
    record Verdict(Opener minus, Opener plus, boolean breakable, float breakTicks) {
        boolean passable() { return minus != null && plus != null || breakable; }
        float extra() { return minus != null && plus != null ? OPEN_TICKS : breakTicks + BREAK_EXTRA; }
    }

    private final CompanionEntity c;
    /** Its own swing: the digger's (CompanionDigging.Walker) is reset by that walk's every tick that has no tunnel ahead. */
    private final CompanionBlockBreaking breaking;
    /** The switch «Проходить железные двери» (the player's setting, CompanionPreferences). */
    boolean on = true;
    /** The doors the walk gave up, until when: the search takes them for walls meanwhile. */
    private final Map<Long, Long> refused = new LinkedHashMap<>();
    /** The door a prison hall of a stronghold has in this cell (air: none), asked once per cell: the lookup reads the chunk's structure references. */
    private final Map<Long, BlockState> structures = new LinkedHashMap<>();
    /** The openers that did not open their door (a lever of someone's trap), until when: not used meanwhile, so a one-off failure is forgiven; the oldest forgotten at 32. */
    private final Map<Long, Long> useless = new LinkedHashMap<>();
    private static final int USELESS_FOR = 6000;
    /** The levers he could not put back (they stay as he pulled them): the test's and the journal's count. */
    private int leversLeft;

    /** The walk: the door in hand and how far it is. */
    private enum Stage { NONE, USE, CHECK, THROUGH, BREAK }
    private Stage stage = Stage.NONE;
    private BlockPos door, lastDoor;
    private Opener use;
    private int side, tries;
    private long since;
    /** The lever he pulled for this door, and the state it was in. */
    private BlockPos pulled;
    private boolean pulledWas;
    private ItemStack handBefore = ItemStack.EMPTY;
    private boolean tool;
    private net.minecraft.world.item.Item took = net.minecraft.world.item.Items.AIR;

    /** A lever to put back as it was, once the door is behind him. */
    record Restore(BlockPos lever, boolean powered, BlockPos door, long until) { }
    final List<Restore> restores = new ArrayList<>();

    CompanionIronDoors(CompanionEntity c) { this.c = c; this.breaking = new CompanionBlockBreaking(c); }

    public static void setOn(CompanionEntity companion, boolean on) { companion.gateGoal.iron.on = on; }

    /** Whether the walk gave the door up and the search takes it for a wall now (the tests'). */
    public static boolean isRefused(CompanionEntity companion, BlockPos lower) { return companion.gateGoal.iron.refused(lower, companion.level().getGameTime()); }

    /** How many levers he left as he pulled them, as he could not reach them to put them back. */
    public static int leversLeft(CompanionEntity companion) { return companion.gateGoal.iron.leversLeft; }

    /** The swings he has landed on the door he is breaking, 0 when on none (the tests'). */
    public static int swings(CompanionEntity companion) { return companion.gateGoal.iron.breaking.swings(); }

    // ---- what the search asks ----

    /** A shut iron door's cell (either half). */
    static boolean shutIron(BlockState state) {
        return state.getBlock() instanceof DoorBlock door && !door.type().canOpenByHand() && !state.getValue(DoorBlock.OPEN);
    }

    static BlockPos lower(BlockState state, BlockPos pos) { return state.getValue(DoorBlock.HALF) == DoubleBlockHalf.UPPER ? pos.below() : pos; }

    private static Kind kind(BlockState state) {
        if (state.getBlock() instanceof ButtonBlock) return Kind.BUTTON;
        if (state.getBlock() instanceof LeverBlock) return Kind.LEVER;
        return state.getBlock() instanceof BasePressurePlateBlock ? Kind.PLATE : null;
    }

    boolean refused(BlockPos lower, long now) {
        if (refused.isEmpty()) return false;
        Long until = refused.get(lower.asLong());
        return until != null && until > now;
    }

    /**
     * The door at {@code lower} as the search sees it (the shut door's state read from {@code level}): the openers around it, within two
     * blocks, wired to it and on each side, and, with nothing at all that powers it, whether he may break it. O(150) block reads, once per door cell
     * per search (the evaluator keeps the answer); the structure is looked up only when the door is found to be a wall otherwise and he carries a pickaxe for it.
     */
    Verdict verdict(BlockGetter level, BlockPos lower) {
        BlockState state = level.getBlockState(lower);
        if (!(state.getBlock() instanceof DoorBlock)) return new Verdict(null, null, false, 0);
        boolean xAxis = state.getValue(DoorBlock.FACING).getAxis() == Direction.Axis.X;
        Opener minus = null, plus = null;
        int dMinus = Integer.MAX_VALUE, dPlus = Integer.MAX_VALUE;
        var at = new BlockPos.MutableBlockPos();
        long now = c.level().getGameTime();
        // Anything that powers it, or may: a wired opener he does not use too (under the floor, over the door, given up), and any other signal source.
        boolean fed = state.getValue(DoorBlock.POWERED);
        for (int dx = -AROUND; dx <= AROUND; dx++) for (int dz = -AROUND; dz <= AROUND; dz++) for (int dy = -AROUND; dy <= AROUND + 1; dy++) {
            at.set(lower.getX() + dx, lower.getY() + dy, lower.getZ() + dz);
            BlockState near = level.getBlockState(at);
            Kind kind = kind(near);
            if (kind == null) { fed |= near.isSignalSource(); continue; }
            if (!opens(level, at, near, kind, lower)) continue;
            fed = true;
            if (dy < 0 || dy > AROUND || !useless.isEmpty() && useless.getOrDefault(at.asLong(), 0L) > now) continue;
            int along = Integer.signum(xAxis ? dx : dz), d = dx * dx + dy * dy + dz * dz;
            if (along <= 0 && d < dMinus && usableFrom(level, lower, xAxis, -1, kind, at)) { dMinus = d; minus = new Opener(kind, at.immutable()); }
            if (along >= 0 && d < dPlus && usableFrom(level, lower, xAxis, 1, kind, at)) { dPlus = d; plus = new Opener(kind, at.immutable()); }
        }
        if (minus != null && plus != null) return new Verdict(minus, plus, false, 0);
        float ticks = breakTicks(state);
        return new Verdict(minus, plus, ticks >= 0 && !fed && ofPrisonCell(lower, state) && !site(lower), Math.max(0, ticks));
    }

    /**
     * Whether he can use the button or lever from that side of the shut door, asked before he goes in, or it shuts him in: somewhere on the
     * walk {@link #use} takes from the cell before the door toward it, not nearer the door's plane than that cell, it is in reach and in sight.
     * A plate is walked onto, not looked at. ponytail: five points of a straight walk on the door's level (what he can step over ignored);
     * an opener reached only round a corner is no way through; upgrade: a path from the cell before the door.
     */
    private boolean usableFrom(BlockGetter level, BlockPos lower, boolean xAxis, int side, Kind kind, BlockPos pos) {
        if (kind == Kind.PLATE) return true;
        Vec3 from = Vec3.atBottomCenterOf(lower.relative(xAxis ? Direction.Axis.X : Direction.Axis.Z, side));
        double x = pos.getX() + .5 - from.x, z = pos.getZ() + .5 - from.z;
        if (xAxis && x * side < 0) x = 0;
        if (!xAxis && z * side < 0) z = 0;
        var body = c.getDimensions(Pose.STANDING);
        for (int i = 0; i <= 4; i++) {
            Vec3 at = from.add(x * i / 4, 0, z * i / 4);
            AABB box = body.makeBoundingBox(at);
            if (!c.level().noCollision(c, box.setMinY(box.minY + c.maxUpStep()))) return false;
            if (atHand(level, at.add(0, body.eyeHeight(), 0), pos)) return true;
        }
        return false;
    }

    /**
     * Whether the opener at {@code at} powers the door at {@code lower} by itself, as the game passes power: it touches one of the door's
     * halves, or the block it is fixed to (the one under a plate) conducts and touches one. A switch of something else near the door is no way through it.
     */
    private static boolean opens(BlockGetter level, BlockPos at, BlockState state, Kind kind, BlockPos lower) {
        if (touches(at, lower)) return true;
        Direction held = kind == Kind.PLATE ? Direction.DOWN : switch (state.getValue(FaceAttachedHorizontalDirectionalBlock.FACE)) {
            case FLOOR -> Direction.DOWN;
            case CEILING -> Direction.UP;
            case WALL -> state.getValue(FaceAttachedHorizontalDirectionalBlock.FACING).getOpposite();
        };
        BlockPos support = at.relative(held);
        return touches(support, lower) && level.getBlockState(support).isRedstoneConductor(level, support);
    }

    private static boolean touches(BlockPos pos, BlockPos lower) { return pos.distManhattan(lower) == 1 || pos.distManhattan(lower.above()) == 1; }

    /** The swings the door takes with the pickaxe of his that gives its drop; -1 if he has none, or may not use it. */
    private float breakTicks(BlockState state) {
        if (!c.rightToolForBlock() || c.getTarget() != null) return -1;
        ItemStack pick = CompanionTools.bestToolForBlock(c, state);
        float hardness = state.getDestroySpeed(c.level(), BlockPos.ZERO);
        if (pick.isEmpty() || !pick.isCorrectToolForDrops(state) || !CompanionDigging.his(c, pick) || hardness < 0) return -1;
        return Math.max(1, (float)Math.ceil(hardness * 30 / Math.max(1, CompanionTools.breakSpeed(c, pick, state))));
    }

    /**
     * Whether the door is one the world made with no button: of a prison hall of a stronghold, in one of the two cells its doors are made in
     * and turned as they are (the small doors of the other pieces get a button on each side). Any other iron door is the player's, however it came there.
     */
    private boolean ofPrisonCell(BlockPos lower, BlockState state) {
        if (!(c.level() instanceof ServerLevel level) || level.dimension() != net.minecraft.world.level.Level.OVERWORLD) return false;
        BlockState made = structures.get(lower.asLong());
        if (made == null) {
            made = worldsDoor(level, lower);
            if (structures.size() >= 64) structures.remove(structures.keySet().iterator().next());
            structures.put(lower.asLong(), made);
        }
        return !made.isAir() && state.is(made.getBlock()) && state.getValue(DoorBlock.FACING) == made.getValue(DoorBlock.FACING)
                && state.getValue(DoorBlock.HINGE) == made.getValue(DoorBlock.HINGE);
    }

    /** The door a stronghold's prison hall here is made with in the cell {@code lower}, air when there is none. */
    static BlockState worldsDoor(ServerLevel level, BlockPos lower) {
        var start = level.structureManager().getStructureWithPieceAt(lower, holder -> holder.is(BuiltinStructures.STRONGHOLD));
        return !start.isValid() ? Blocks.AIR.defaultBlockState() : start.getPieces().stream().filter(piece -> piece.getType() == StructurePieceType.STRONGHOLD_PRISON_HALL)
                .map(piece -> madeDoor(piece, lower)).filter(door -> !door.isAir()).findFirst().orElse(Blocks.AIR.defaultBlockState());
    }

    /**
     * The door the hall is made with in the cell {@code lower}, air when there is none: facing west at (4, 1, 2) and (4, 1, 8) of the piece
     * (StrongholdPieces.PrisonHall.postProcess), turned with the piece as StructurePiece.getWorldPos and placeBlock do.
     */
    static BlockState madeDoor(net.minecraft.world.level.levelgen.structure.StructurePiece piece, BlockPos lower) {
        var box = piece.getBoundingBox();
        Direction turned = piece.getOrientation();
        if (turned == null || !box.isInside(lower) || lower.getY() != box.minY() + 1) return Blocks.AIR.defaultBlockState();
        boolean alongZ = turned.getAxis() == Direction.Axis.Z;
        int across = alongZ ? lower.getX() - box.minX() : lower.getZ() - box.minZ();
        int along = turned == Direction.NORTH ? box.maxZ() - lower.getZ() : turned == Direction.SOUTH ? lower.getZ() - box.minZ()
                : turned == Direction.WEST ? box.maxX() - lower.getX() : lower.getX() - box.minX();
        return across != 4 || along != 2 && along != 8 ? Blocks.AIR.defaultBlockState()
                : Blocks.IRON_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.WEST).mirror(piece.getMirror()).rotate(piece.getRotation());
    }

    /**
     * Whether the door at {@code lower} is a player's: within a building of the owner's or by a chest of his, or set down by a player in place of
     * the world's (a lone door is no building, its points stay below a home's). ponytail: one set down in the very cell, turned as the world's,
     * before the doors were recorded is taken for the world's; upgrade: none, nothing in the save tells them apart.
     */
    private boolean site(BlockPos lower) {
        if (!(c.level() instanceof ServerLevel level)) return false;
        CompanionPlayerBuilds builds = CompanionPlayerBuilds.get(level.getServer());
        return c.getOwnerId() != null && builds.homeOrChest(c.getOwnerId(), level, lower) || builds.placedDoor(lower);
    }

    // ---- the walk ----

    /** Called by the navigation each tick; true when the tick was his (the path is not followed this tick). */
    boolean tick(CompanionNavigation nav, ServerLevel level, Path path) {
        long now = level.getGameTime();
        // Every tick only during the walk (the doorway, where the lever is in sight for a moment); otherwise once in five ticks.
        if (!restores.isEmpty() && (stage != Stage.NONE || now % 5 == 0)) restore(level, now, false);
        if (!on) { if (stage != Stage.NONE) leave(level); return false; }
        // The path is gone or done, or no longer goes through the door (a call-off, a new order, a way round): the walk is over, the tool put away.
        if (stage != Stage.NONE && (path == null || path.isDone() || !onPath(path))) {
            // The path counts the node past the door as reached before the frame is cleared: that is a pass, and passed() would come a tick too late.
            if (stage == Stage.THROUGH && pastDoor(level)) tries = 0;
            leave(level);
            return false;
        }
        if (stage == Stage.NONE) {
            if (path == null || path.isDone() || (door = ahead(level, path)) == null) return false;
            if (!door.equals(lastDoor)) { lastDoor = door; tries = 0; }
            stage = Stage.USE; since = now; use = null; tool = false;
            if (!begin(nav, level, path, now)) return true;
        }
        BlockState state = level.getBlockState(door);
        if (!(state.getBlock() instanceof DoorBlock) || state.getValue(DoorBlock.HALF) != DoubleBlockHalf.LOWER) { leave(level); return false; }
        if (stage == Stage.BREAK && now - since > BREAK_GIVE_UP) return fail(nav, level, "too_long", now);
        boolean open = state.getValue(DoorBlock.OPEN);
        switch (stage) {
            case USE -> {
                // Opened by someone else meanwhile: not his to press, pull or break.
                if (open) { stage = Stage.THROUGH; since = now; return false; }
                return use(nav, level, now);
            }
            case CHECK -> {
                if (open) { stage = Stage.THROUGH; since = now; return false; }
                if (now - since > WAIT) return fail(nav, level, "no_open", now);
                stand();
                return true;
            }
            case THROUGH -> {
                if (passed()) { tries = 0; leave(level); return false; }
                if (now - since > THROUGH) { leave(level); return false; }
                // A button let go while the shut leaf is still between him and the way on (it may lie on the far side of the cell, so the cell's middle is no measure):
                // once more, as often as the tries go. Not once he is past the leaf.
                if (!open && beyondLeaf() < 0) {
                    stage = Stage.USE; since = now;
                    // begin() may turn to breaking (nothing to press on his side): there is no opener to use then.
                    return !begin(nav, level, path, now) || stage != Stage.USE || use(nav, level, now);
                }
                return false;
            }
            case BREAK -> {
                if (open) { stage = Stage.THROUGH; since = now; return false; }
                return breakDoor(nav, level, state, now);
            }
            case NONE -> { return false; }
        }
        return false;
    }

    /** The walk's door is still among the nodes of the path he has not left behind. */
    private boolean onPath(Path path) {
        for (int i = Math.max(0, path.getNextNodeIndex() - 1); i < path.getNodeCount(); i++) {
            Node node = path.getNode(i);
            if (node.x == door.getX() && node.y == door.getY() && node.z == door.getZ()) return true;
        }
        return false;
    }

    /** The shut iron door among the next nodes of the path, near him and not yet behind him; null if none. */
    private BlockPos ahead(ServerLevel level, Path path) {
        int next = path.getNextNodeIndex();
        var at = new BlockPos.MutableBlockPos();
        for (int i = Math.max(0, next - 1); i < Math.min(path.getNodeCount(), next + 2); i++) {
            Node node = path.getNode(i);
            at.set(node.x, node.y, node.z);
            BlockState state = level.getBlockState(at);
            if (!shutIron(state) || state.getValue(DoorBlock.HALF) != DoubleBlockHalf.LOWER) continue;
            if (c.distanceToSqr(node.x + .5, c.getY(), node.z + .5) > 6.25) continue;
            // A door that shut behind him (the lever put back) is on the nodes of the path still: it is not a door ahead. Measured from the shut leaf, not the cell's middle:
            // he stands against a leaf on the far side of the cell with his centre short of the middle.
            boolean xAxis = state.getValue(DoorBlock.FACING).getAxis() == Direction.Axis.X;
            int before = xAxis ? path.getNode(Math.max(0, i - 1)).x : path.getNode(Math.max(0, i - 1)).z;
            int after = xAxis ? path.getNode(Math.min(path.getNodeCount() - 1, i + 1)).x : path.getNode(Math.min(path.getNodeCount() - 1, i + 1)).z;
            double from = (xAxis ? c.getX() - (node.x + .5) : c.getZ() - (node.z + .5)) - leafOffset(level, at, state);
            if (Integer.signum(after - before) * from >= 0 && after != before) continue;
            return at.immutable();
        }
        return null;
    }

    /** Chooses how to pass the door he came to; false (the tick is his) when he turns away from it. */
    private boolean begin(CompanionNavigation nav, ServerLevel level, Path path, long now) {
        if (++tries > TRIES * 4) return refuse(nav, level, "tries", now) && false;
        BlockState state = level.getBlockState(door);
        Verdict verdict = verdict(level, door);
        if (!verdict.passable() || refused(door, now)) return refuse(nav, level, "no_way", now) && false;
        boolean xAxis = state.getValue(DoorBlock.FACING).getAxis() == Direction.Axis.X;
        double from = (xAxis ? c.getX() - (door.getX() + .5) : c.getZ() - (door.getZ() + .5));
        side = from < 0 ? -1 : 1;
        // Passable either by an opener on each side or, a cell's door that nothing powers, by the pickaxe: none is on his side then.
        use = mine(verdict);
        stage = use == null ? Stage.BREAK : Stage.USE;
        return true;
    }

    private Opener mine(Verdict verdict) { return side < 0 ? verdict.minus : verdict.plus; }

    /** At the opener: reach it, press, pull or step on it. */
    private boolean use(CompanionNavigation nav, ServerLevel level, long now) {
        BlockPos pos = use.pos;
        BlockState state = level.getBlockState(pos);
        Kind kind = kind(state);
        if (kind != use.kind) return fail(nav, level, "gone", now);
        if (now - since > WALK) return fail(nav, level, "unreached", now);
        if (kind == Kind.PLATE) {
            if (!c.getBoundingBox().intersects(new AABB(pos))) return walkTo(pos);
            stage = Stage.CHECK; since = now;
            return true;
        }
        if (!atHand(level, c.getEyePosition(), pos)) return walkTo(pos);
        c.getLookControl().setLookAt(pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5);
        c.swing(InteractionHand.MAIN_HAND);
        if (state.getBlock() instanceof ButtonBlock button) button.press(state, level, pos, null);
        else if (state.getBlock() instanceof LeverBlock lever) {
            pulled = pos; pulledWas = state.getValue(LeverBlock.POWERED);
            lever.pull(state, level, pos, null);
            restores.add(new Restore(pos, pulledWas, door, now + RESTORE_FOR));
        }
        dev.aicompanion.CompanionDiagnostics.event(c.diagnosticTrace(), "iron_door", "entity", c.getUUID(), "door", door, "action", "used", "opener", kind + " " + pos);
        stage = Stage.CHECK; since = now;
        return true;
    }

    /** Whether he may press or pull the block with his eyes at {@code eye}: within a player's reach and in sight. */
    private boolean atHand(BlockGetter level, Vec3 eye, BlockPos pos) { return eye.distanceToSqr(Vec3.atCenterOf(pos)) <= REACH_SQR && sees(level, eye, pos); }

    /**
     * Whether he sees the block from {@code eye}, as a player must to press it: a sight line to its middle, or to a point a third of a block
     * off it either way (a lever on the frame is seen past the frame's corner, not through it), ends on the block itself, nothing stands in it.
     */
    private boolean sees(BlockGetter level, Vec3 eye, BlockPos pos) {
        Vec3 mid = Vec3.atCenterOf(pos);
        if (clear(level, eye, mid, pos)) return true;
        for (double off : new double[]{.3, -.3})
            if (clear(level, eye, mid.add(off, 0, 0), pos) || clear(level, eye, mid.add(0, 0, off), pos)) return true;
        return false;
    }

    private boolean clear(BlockGetter level, Vec3 eye, Vec3 to, BlockPos pos) {
        var hit = level.clip(new ClipContext(eye, to, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, c));
        return hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(pos);
    }

    /** A step toward the opener, straight: it is within two blocks of the door he came to. */
    private boolean walkTo(BlockPos pos) {
        c.getMoveControl().setWantedPosition(pos.getX() + .5, pos.getY(), pos.getZ() + .5, 1);
        return true;
    }

    private void stand() { c.getMoveControl().setWantedPosition(c.getX(), c.getY(), c.getZ(), 1); }

    /** How far past the door's centre he is, on the side he is going to: negative while he is still on the side he came from. */
    private double beyond() {
        boolean xAxis = c.level().getBlockState(door).getValue(DoorBlock.FACING).getAxis() == Direction.Axis.X;
        return -side * (xAxis ? c.getX() - (door.getX() + .5) : c.getZ() - (door.getZ() + .5));
    }

    /** He is past the shut leaf on the side he went to (the door is still there). */
    private boolean pastDoor(ServerLevel level) { return level.getBlockState(door).getBlock() instanceof DoorBlock && beyondLeaf() > 0; }

    /** How far the shut leaf's middle lies from the cell's middle along the door's axis (a leaf is 3/16 thick and lies against one face of the cell). */
    private static double leafOffset(BlockGetter level, BlockPos pos, BlockState state) {
        AABB leaf = state.setValue(DoorBlock.OPEN, false).getCollisionShape(level, pos).bounds();
        return (state.getValue(DoorBlock.FACING).getAxis() == Direction.Axis.X ? leaf.minX + leaf.maxX : leaf.minZ + leaf.maxZ) / 2 - .5;
    }

    /** How far past the shut leaf's middle he is, on the side he is going to: negative while the leaf is still between him and the way on. */
    private double beyondLeaf() { return beyond() + side * leafOffset(c.level(), door, c.level().getBlockState(door)); }

    /** He is on the far side of the door and out of its cell (the path may turn right after it: a measure along the door's axis alone would miss that). */
    private boolean passed() { return beyond() > 0 && !c.getBoundingBox().intersects(new AABB(door).expandTowards(0, 1, 0)); }

    /** The door stays shut by what he did: the opener is no use, and the search leaves the door alone for a while. */
    private boolean fail(CompanionNavigation nav, ServerLevel level, String why, long now) {
        // An opener that did not open the door, or could not be reached, is not tried again for a while (a lever of a trap, say), and the tries go on counting.
        if (use != null && (why.equals("no_open") || why.equals("unreached"))) {
            if (useless.size() >= 32) useless.remove(useless.keySet().iterator().next());
            useless.put(use.pos.asLong(), now + USELESS_FOR);
        }
        if (pulled != null) {
            BlockState lever = level.getBlockState(pulled);
            if (lever.getBlock() instanceof LeverBlock block && lever.getValue(LeverBlock.POWERED) != pulledWas) block.pull(lever, level, pulled, null);
            restores.removeIf(r -> r.lever.equals(pulled));
            pulled = null;
        }
        return refuse(nav, level, why, now);
    }

    private boolean refuse(CompanionNavigation nav, ServerLevel level, String why, long now) {
        dev.aicompanion.CompanionDiagnostics.event(c.diagnosticTrace(), "iron_door", "entity", c.getUUID(), "door", door, "action", "refused", "reason", why);
        if (refused.size() >= 16) refused.remove(refused.keySet().iterator().next());
        refused.put(door.asLong(), now + REFUSED);
        if (why.equals("tries")) tries = 0;
        nav.stop();
        leave(level);
        return true;
    }

    /** He is done with the door (through it, or he gave it up): the tool away, the lever to be put back. */
    private void leave(ServerLevel level) {
        putAway();
        stage = Stage.NONE; door = null; use = null; pulled = null;
    }

    /** The swings stopped, the tool he took for them back where it was. */
    private void putAway() {
        if (breaking.busy()) breaking.reset();
        if (tool) {
            tool = false;
            c.putToolAway();
            if (!ItemStack.matches(c.getMainHandItem(), handBefore) && c.getMainHandItem().is(took)) {
                if (handBefore.isEmpty()) c.unequipForSupport("mainhand");
                else c.equipForSupport(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(handBefore.getItem()).toString());
            }
            handBefore = ItemStack.EMPTY;
        }
    }

    /** The door a player's hand does not break, broken by his pickaxe in a structure: real swings, the drop picked up as any mined block's. */
    private boolean breakDoor(CompanionNavigation nav, ServerLevel level, BlockState state, long now) {
        if (c.distanceToSqr(door.getX() + .5, c.getY(), door.getZ() + .5) > 2.9) return false;
        if (!on || c.getTarget() != null || !c.rightToolForBlock() || !ofPrisonCell(door, state) || site(door)) return fail(nav, level, "not_allowed", now);
        if (!tool) { tool = true; handBefore = c.getMainHandItem().copy(); }
        c.takeToolForBlock(state);
        ItemStack pick = c.getMainHandItem();
        took = pick.getItem();
        // Only his own pickaxe: not one he carries for the player or is handing over (as the digger's walk).
        if (!pick.isCorrectToolForDrops(state) || pick.isDamageableItem() && !CompanionDigging.his(c, pick)) return fail(nav, level, "no_pickaxe", now);
        boolean done = breaking.tick(level, door);
        // Something set to power the door meanwhile: looked for every few swings and before the door comes down. With an opener on each side
        // now he goes by the one on his; otherwise it is someone's door and he only stops.
        if (done || breaking.swings() % 4 == 0) {
            Verdict again = verdict(level, door);
            if (!again.breakable) {
                if (!again.passable()) return fail(nav, level, "not_allowed", now);
                putAway(); use = mine(again); stage = Stage.USE; since = now;
                return true;
            }
        }
        if (done) {
            var drops = CompanionTools.drops(state, level, door, null, c, pick);
            BlockPos cell = door;
            if (!nav.breakOwn(cell, () -> level.destroyBlock(cell, false, c, 512))) return fail(nav, level, "kept", now);
            CompanionTools.wearOnBreak(pick, level, state, cell, c);
            c.dropHarvest(cell, drops);
            breaking.reset();
            dev.aicompanion.CompanionDiagnostics.event(c.diagnosticTrace(), "iron_door", "entity", c.getUUID(), "door", cell, "action", "broken");
            leave(level);
        }
        return true;
    }

    /**
     * The levers he pulled, put back as they were once the door is behind him: while he is passing it, or something stands in it, they
     * wait. Only with a sight line to the lever and within a player's reach: in the doorway, past the door's middle, when the leaf shuts
     * behind him (a lever on the frame beside the door is in sight from there and from nowhere further on), or once he is out of it,
     * looking back through the open doorway. A lever he cannot see waits (a minute at most) and is then left, not flipped through the wall, and he says so to the owner;
     * with the leaf on the far side of the way a frame lever on the side he came from is left so, as the door cannot shut in his face.
     * {@code leaving}: he dies, is discarded or leaves by a portal: now or never.
     */
    private void restore(ServerLevel level, long now, boolean leaving) {
        restores.removeIf(r -> {
            if (!level.isLoaded(r.lever)) {
                if (!leaving && r.until >= now) return false;
                leverLeft(r, "unloaded", leaving);
                return true;
            }
            BlockState state = level.getBlockState(r.lever);
            if (!(state.getBlock() instanceof LeverBlock lever)) return true;
            if (state.getValue(LeverBlock.POWERED) == r.powered) return true;
            if (!leaving && r.until < now) {
                leverLeft(r, "no_sight", false);
                return true;
            }
            // While he passes the door it waits, but for the moment he is past its middle with the leaf (as it shuts) behind him: from the doorway
            // the lever on the frame beside it is still in sight, and the door shuts at his back.
            if (!leaving && stage != Stage.NONE && r.door.equals(door) && !(stage == Stage.THROUGH && leafBehind(level))) return false;
            double dx = r.lever.getX() + .5 - c.getX(), dy = r.lever.getY() + .5 - c.getEyeY(), dz = r.lever.getZ() + .5 - c.getZ();
            if (dx * dx + dy * dy + dz * dz > REACH_SQR) {
                if (leaving) leverLeft(r, "no_reach", true);
                return leaving;
            }
            // Anything alive where the shut leaf would stand, he himself included: the door is not shut on anyone.
            if (!leaving && !leafFree(level, r.door)) return false;
            if (!sees(level, c.getEyePosition(), r.lever)) {
                if (leaving) leverLeft(r, "no_sight", true);
                return leaving;
            }
            c.swing(InteractionHand.MAIN_HAND);
            lever.pull(state, level, r.lever, null);
            dev.aicompanion.CompanionDiagnostics.event(c.diagnosticTrace(), "iron_door", "entity", c.getUUID(), "door", r.door, "action", "lever_restored");
            return true;
        });
    }

    /** A lever he did not put back: it stays as it is, noted in the journal and in the count, and told to the owner unless he is {@code leaving}. */
    private void leverLeft(Restore r, String why, boolean leaving) {
        dev.aicompanion.CompanionDiagnostics.event(c.diagnosticTrace(), "iron_door", "entity", c.getUUID(), "door", r.door, "action", "lever_left", "reason", why);
        leversLeft++;
        if (!leaving) c.autonomySay("Рычаг у двери не вернул как было: не дотянуться или в проходе кто-то стоял.", false);
    }

    /** He is past the door's middle and the leaf of the shut door lies on the side he came from: it shuts behind him, not in front of him. */
    private boolean leafBehind(ServerLevel level) {
        BlockState state = level.getBlockState(door);
        if (!(state.getBlock() instanceof DoorBlock) || beyond() <= 0) return false;
        return leafOffset(level, door, state) * side > 0;
    }

    /** Nothing alive stands where the leaf of the shut door would be. */
    private static boolean leafFree(ServerLevel level, BlockPos lower) {
        BlockState state = level.getBlockState(lower);
        if (!(state.getBlock() instanceof DoorBlock)) return true;
        AABB leaf = state.setValue(DoorBlock.OPEN, false).getCollisionShape(level, lower).bounds().move(lower).expandTowards(0, 1, 0).inflate(.05);
        return level.getEntities((net.minecraft.world.entity.Entity)null, leaf, e -> e instanceof LivingEntity && !e.isSpectator()).isEmpty();
    }

    /**
     * He dies, is discarded (Entity.remove) or goes through a portal (CompanionEntity.changeDimension) in the middle of it: the levers within
     * his sight are put back, the walk is dropped. A logout or a chunk unload does not come here (the game does not call remove for them): the lever stays.
     * Nor do {@code /companion summon} from another dimension and a {@code /tp} across dimensions (Entity.teleportTo ends in setRemoved(CHANGED_DIMENSION)).
     */
    void removed() {
        if (!(c.level() instanceof ServerLevel level) || level.isClientSide) return;
        restore(level, level.getGameTime(), true);
        restores.clear();
        if (stage != Stage.NONE) leave(level);
    }
}
