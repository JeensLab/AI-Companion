package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.PathNavigationRegion;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.pathfinder.NodeEvaluator;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.pathfinder.PathFinder;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/**
 * What {@link CompanionCreeperGuard} does against a lit fuse it cannot run from.
 * <p>
 * Under rock a lit fuse he cannot run from is walled out: two blocks from the bag on the next step towards the creeper, which stands while
 * its fuse burns. A wall cuts the creeper's sight of him, and a hiss goes out then, so it may stand with no blast: he remembers its cells (kept
 * over a reload) and, once no fuse has burned near for a while, takes it down with the visible swing and picks the blocks up
 * ({@link #takeDown}); what a blast knocks out of it and drops lies loose, and his gathering of loose things nearby picks it up. It is set
 * only where it does no harm (see {@link #raise}). In water, which has no floor for a way out, he swims straight off the creeper.
 * <p>
 * On his own stairs or tunnel in the mine the way between him and a creeper is shut a few stands off, before any fuse ({@link #shutCells},
 * {@link #place}): such a block is one of the mine's temporary blocks, taken up again when the walk reaches it ({@link CompanionExpeditionDig}).
 * It is a block of his bag like the wall, so the switch «Стенка от крипера» turns it off too ({@link CompanionCreeperGuard}).
 */
final class CompanionCreeperWall {
    /** How far ahead of him the point lies that he swims for, straight off a lit creeper in water. */
    private static final double SWIM_OFF = 4;
    /** A wall is set no nearer the player than this (it would shut him off from the way out), and no nearer a block of his making than this (it would stay there for good). */
    private static final double PLAYER_NEAR = 8;
    private static final int BUILT_NEAR = 4;
    /** A player this far off, at about his level and not on the creeper's side of him, would be shut off from the way out: no wall. */
    private static final double SIDE_RANGE = 32, SIDE_HEIGHT = 6;
    /** No axis leads (a creeper on the diagonal): the one pillar would shield nothing. */
    private static final double DIAGONAL = 1.5;
    private static final int SHUT_STANDS = 3, ON_ROUTE_SQR = 2, ROUTE_CREEPER_SQR = 4, PASSAGE_RANGE = 24;
    /** The search for a creeper's walk to him: the blocks round it, and the nodes, of a vanilla creeper's own search (follow range 16). */
    private static final int SEARCH_SPAN = 16, SEARCH_NODES = 256;
    /** A walk that ends this near his stand is near enough: the fuse is lit at three blocks, and he steps about his stand. */
    private static final double LIGHTS_WITHIN = 4;
    /** A creeper lights under this, feet to feet (SwellGoal); one this far below him or farther never does. */
    private static final double SWELLS_UNDER = 3, BELOW = 1;
    private static final int REFUSED_TICKS = 20;
    /**
     * A blow this recent from a mob that is no creeper means it is at him, wherever it stands (a skeleton's arrows come up to sixty ticks apart);
     * one after him in his sight this near is at him with no blow yet (a zombie his blow threw back comes straight on).
     */
    private static final int STRUCK_TICKS = 60;
    private static final double AT_HIM = 6;
    private static final String KEY = "CreeperWall";

    final CompanionEntity c;
    private BlockPos refusedAt;
    private long refusedUntil;
    private final CompanionBlockBreaking breaking;
    /** The cells of the wall he has set, and the cells of it still to set (a creeper in the cell, a block not in reach yet). */
    private final List<BlockPos> set = new ArrayList<>(), pending = new ArrayList<>();
    /** The world the wall stands in: another world's cells are none of his. */
    private ResourceKey<Level> world;

    CompanionCreeperWall(CompanionEntity c) {
        this.c = c;
        breaking = new CompanionBlockBreaking(c);
    }

    /**
     * His own way up, from the depth to the entrance; empty with no mine, with no expedition on (following the player along his old stairs, a
     * block there would shut the player off from the way out) or out of its dimension. Never on to the surface past the entrance of a mine started again under
     * the ground ({@link CompanionMineWay#out}): the side of a creeper is read by the nearer end of the way, with the depth end in the cave, and the
     * cells over the entrance lie in the open cave, where a wall of the stairs' cells would not shut anything.
     */
    List<BlockPos> way(ServerLevel level) {
        CompanionMineSite mine = c.work.mine;
        return mine.exists() && c.work.expedition.active() && level.dimension() == Level.OVERWORLD ? CompanionMineWay.up(mine, level, c.blockPosition()) : List.of();
    }

    /** The cell of his way he stands at under the ground, or -1: on the surface and off his way the guard does as anywhere else. */
    int at(ServerLevel level, List<BlockPos> way) {
        return level.canSeeSky(c.blockPosition()) ? -1 : indexOf(way, c.blockPosition(), ON_ROUTE_SQR);
    }

    /**
     * On top of his own column, with nowhere to walk to, a flight from an unlit creeper has no reason to hold his legs (ticket 171): with
     * every creeper three blocks or more below his feet none lights at him there (a creeper lights under three blocks, feet to feet), unless
     * he is waiting up there to mend; and a descent under way is not stopped by one still below him that could not light at him from the
     * column's foot either. One that could is, once he is down in reach of its fuse (the last two blocks), the flight's as with no column.
     * Never let go to with a charged one about.
     */
    boolean outOfReach(List<Creeper> threats) {
        if (!c.temporaryPillar.onTop() || threats.stream().anyMatch(Creeper::isPowered)) return false;
        if (threats.stream().allMatch(creeper -> c.getY() - creeper.getY() >= SWELLS_UNDER)) return !mending();
        Vec3 foot = Vec3.atBottomCenterOf(c.temporaryPillar.foot());
        return c.temporaryPillar.isRecovering() && threats.stream().allMatch(creeper -> c.getY() - creeper.getY() >= BELOW
                && creeper.distanceToSqr(foot) >= SWELLS_UNDER * SWELLS_UNDER);
    }

    /** Too hurt to fight a creeper and with something to mend him ({@link CompanionAgendaBelongings} waits the same way). */
    private boolean mending() {
        return c.getHealth() <= CompanionCreeperGuard.FIGHT_HEALTH && (c.satiety > 0 || c.eatTicks > 0 || CompanionEating.hasFood(c));
    }

    /** True when the walk to the spot chosen can be made; a refusal is remembered for this cell, so the searches are not run again at once. */
    boolean remember(boolean way) {
        if (!way) { refusedAt = c.blockPosition(); refusedUntil = c.level().getGameTime() + REFUSED_TICKS; }
        return way;
    }

    boolean refused() { return c.level().getGameTime() < refusedUntil && c.blockPosition().equals(refusedAt); }

    /**
     * Some block of the wall he set stands: the guard holds behind it, then takes it down ({@link #takeDown}). A cell that lost its block (a blast)
     * is forgotten, and so is one he was led off, out of his reach: it is let be. In another world (a portal) none of it is his.
     */
    boolean standing() {
        if (set.isEmpty() && pending.isEmpty()) return false;
        if (c.level() instanceof ServerLevel level && !level.dimension().equals(world)) { set.clear(); pending.clear(); }
        if (c.level() instanceof ServerLevel level) set.removeIf(cell -> !level.hasChunkAt(cell) || !CompanionSeal.kind(level.getBlockState(cell))
                || c.distanceToSqr(Vec3.atCenterOf(cell)) > CompanionSeal.REACH * CompanionSeal.REACH);
        if (set.isEmpty()) pending.clear();
        return !set.isEmpty();
    }

    /**
     * The wall shuts out its creeper and nobody else: with another mob at him, or on the way up his stairs from one, and no fuse burning near, the
     * turn is the fight's or the retreat's (series h2c 20261031/descent: held behind it for 128 ticks under four zombies, dead there at twenty health).
     * Not for a mob neither of them takes the turn for ({@link #met}), save one whose arrows reach him: behind the wall he would stand under them.
     */
    boolean pressed() {
        var by = c.getLastHurtByMob();
        boolean at = c.work.expedition.fleeing()
                || !(by instanceof Creeper) && c.tickCount - c.getLastHurtByMobTimestamp() < STRUCK_TICKS && c.fairTarget(by, true) && (CompanionCombat.shooter(by) || met(by))
                || !c.level().getEntitiesOfClass(Monster.class, c.getBoundingBox().inflate(AT_HIM), foe -> !(foe instanceof Creeper) && foe.isAlive() && !foe.isNoAi()
                        && foe.getTarget() == c && c.distanceTo(foe) <= AT_HIM && c.hasLineOfSight(foe) && met(foe)).isEmpty();
        return at && c.level().getEntitiesOfClass(Creeper.class, c.getBoundingBox().inflate(CompanionCreeperGuard.FUSE_NEAR),
                creeper -> creeper.isAlive() && c.creeperGuard.burns(creeper)).isEmpty();
    }

    /**
     * The fight goes for this mob, or, wounded, he leaves it for his stairs. One he lets be on a trip (under an edge he does not go down, in the cave his
     * mine has opened) gives the turn to neither, and the pickup or the work would walk him off by the creeper (series s428a 20261031/descent).
     */
    private boolean met(LivingEntity foe) {
        var trip = c.work.expedition;
        return !trip.shuns(foe) || !trip.retreating() && trip.fight.fleeable();
    }

    /** One tick behind the wall while a fuse burns: the cells not yet set are tried again. */
    void complete(ServerLevel level) {
        pending.removeIf(cell -> {
            CompanionSeal.Result result = CompanionSeal.place(c, cell);
            if (result == CompanionSeal.Result.PLACED) added(level, cell);
            return result == CompanionSeal.Result.PLACED || result == CompanionSeal.Result.NO_BLOCK || !free(level, cell);
        });
    }

    /** A swing stopped half way leaves no cracks. */
    void rest() { breaking.reset(); }

    /**
     * One tick of taking his wall down, a block at a time with the swing of a player and its drop picked up as any harvest is. True when none
     * of it stands.
     */
    boolean takeDown(ServerLevel level) {
        pending.clear();
        standing();
        if (set.isEmpty()) { breaking.reset(); return true; }
        BlockPos cell = set.get(0);
        BlockState state = level.getBlockState(cell);
        c.getNavigation().stop();
        c.takeToolForBlock(state);
        if (!breaking.tick(level, cell)) return false;
        ItemStack tool = c.getMainHandItem();
        var drops = CompanionTools.drops(state, level, cell, level.getBlockEntity(cell), c, tool);
        if (level.destroyBlock(cell, false, c, 512)) {
            CompanionTools.wearOnBreak(tool, level, state, cell, c);
            c.swing(InteractionHand.MAIN_HAND);
            c.dropHarvest(cell, drops);
        }
        breaking.reset();
        c.putToolAway();
        set.remove(0);
        return set.isEmpty();
    }

    private void added(ServerLevel level, BlockPos cell) {
        world = level.dimension();
        set.add(cell.immutable());
    }

    void save(CompoundTag tag) {
        if (set.isEmpty() || world == null) return;
        tag.putLongArray(KEY, set.stream().mapToLong(BlockPos::asLong).toArray());
        tag.putString(KEY + "World", world.location().toString());
    }

    /** An old save has no key: no wall. */
    void load(CompoundTag tag) {
        set.clear(); pending.clear(); world = null;
        if (!tag.contains(KEY + "World")) return;
        ResourceLocation id = ResourceLocation.tryParse(tag.getString(KEY + "World"));
        if (id == null) return;
        world = ResourceKey.create(Registries.DIMENSION, id);
        for (long cell : tag.getLongArray(KEY)) set.add(BlockPos.of(cell));
    }

    /**
     * Sets the wall: blocks from the bag at his feet and head on the next step towards the creeper, which stands while its fuse burns. True when
     * a block of it was set just now; false where there is no block, no free cell, or the creeper or the reach stand in the way of it (a cell
     * left to set later is no wall: with no block set he is not shut, and the guard strikes instead of standing, run full130 mobs 786023). Nobody
     * takes such a wall out but him, so it is set only under a roof of rock (leaves and water are none), away from the buildings of the
     * player, not in water, not with the player by or behind him (it would cut him off from the way out), and not with the creeper on the
     * diagonal (one pillar shields nothing); a cell that holds water or light is no free cell anywhere.
     */
    boolean raise(ServerLevel level, Creeper creeper) {
        if (c.isInWater() || CompanionSeal.available(c) <= 0 || playerNear(level, creeper) || !roofed(level) || byABuilding(level)) return false;
        boolean shut = false;
        for (BlockPos cell : wallCells(level, creeper)) {
            CompanionSeal.Result result = CompanionSeal.place(c, cell);
            if (result == CompanionSeal.Result.PLACED) { added(level, cell); shut = true; }
            else if (result == CompanionSeal.Result.NO_BLOCK) return shut;
            else if (!free(level, cell)) shut = true;
            else pending.add(cell.immutable());
        }
        return shut;
    }

    /** A cell a wall may take: air or a plant, with no water in it (a chest, a stair or a plate of the player's that holds water is his) and no light block. */
    static boolean free(ServerLevel level, BlockPos cell) {
        BlockState state = level.getBlockState(cell);
        return state.isAir() || state.canBeReplaced() && state.getFluidState().isEmpty() && !state.is(Blocks.LIGHT);
    }

    /** A block that stops light and a step above his head, below the surface of the column (the leaves of a tree and the water of a pond are no roof). */
    private boolean roofed(ServerLevel level) {
        BlockPos head = c.blockPosition().above(2);
        int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, head.getX(), head.getZ());
        BlockPos.MutableBlockPos cell = head.mutable();
        for (int y = head.getY(); y < top; y++) if (level.getBlockState(cell.setY(y)).canOcclude()) return true;
        return false;
    }

    /** Any player within a few blocks, or farther at about his level and not on the creeper's side of him (deeper in the same tunnel). */
    private boolean playerNear(ServerLevel level, Creeper creeper) {
        Vec3 towards = creeper.position().subtract(c.position()).multiply(1, 0, 1);
        for (var player : level.players()) {
            if (player.isSpectator()) continue;
            double distance = c.distanceTo(player);
            if (distance <= PLAYER_NEAR) return true;
            Vec3 to = player.position().subtract(c.position());
            if (distance <= SIDE_RANGE && Math.abs(to.y) <= SIDE_HEIGHT && to.multiply(1, 0, 1).dot(towards) <= 0) return true;
        }
        return false;
    }

    /**
     * A block of a player's making within a few blocks of him: a crafted block or a chest ({@link CompanionShaftPlan#built}), or stone he set down
     * (it is looked up block by block). Not the site zones of {@link CompanionPlayerBuilds#sites}: a zone is sixteen blocks round a building and
     * says nothing of the blocks by the wall (a live world has one wherever the player has built), and a home is {@link CompanionCreeperGuard}'s.
     */
    private boolean byABuilding(ServerLevel level) {
        BlockPos at = c.blockPosition();
        Predicate<BlockPos> stone = c.getOwnerId() == null ? pos -> false : CompanionPlayerBuilds.get(level.getServer()).placedStone(c.getOwnerId(), level);
        for (BlockPos pos : BlockPos.betweenClosed(at.offset(-BUILT_NEAR, -BUILT_NEAR, -BUILT_NEAR), at.offset(BUILT_NEAR, BUILT_NEAR, BUILT_NEAR))) {
            if (level.hasChunkAt(pos) && (CompanionShaftPlan.built(level, pos) || stone.test(pos))) return true;
        }
        return false;
    }

    private List<BlockPos> wallCells(ServerLevel level, Creeper creeper) {
        Vec3 towards = creeper.position().subtract(c.position());
        double x = Math.abs(towards.x), z = Math.abs(towards.z);
        if (x < DIAGONAL * z && z < DIAGONAL * x) return List.of();
        Direction side = x > z ? (towards.x > 0 ? Direction.EAST : Direction.WEST) : (towards.z > 0 ? Direction.SOUTH : Direction.NORTH);
        for (int rise : new int[]{0, 1, -1}) {
            BlockPos feet = c.blockPosition().relative(side).above(rise);
            if (free(level, feet) && free(level, feet.above())) return List.of(feet, feet.above());
        }
        return List.of();
    }

    /**
     * Where he swims or wades to, straight off the creeper, or null out of water or with rock or lava ahead: a push into those is worse than
     * a blow. A few blocks halve the blast; a blow throws the creeper back by less than one (run r314159-d3/retreat: in a lake, three blows,
     * the fourth too late, dead at sixteen).
     */
    Vec3 swimOff(ServerLevel level, Creeper creeper) {
        Vec3 away = c.position().subtract(creeper.position()).multiply(1, 0, 1);
        if (!c.isInWater() || away.lengthSqr() <= 1.0E-4) return null;
        Vec3 way = away.normalize();
        BlockPos ahead = BlockPos.containing(c.position().add(way));
        if (!level.noCollision(c, c.getBoundingBox().move(way)) || CompanionLava.at(level, ahead) || CompanionLava.at(level, ahead.above())) return null;
        return c.position().add(way.scale(SWIM_OFF));
    }

    /**
     * The creeper can walk to his stand, or near enough to light its fuse at him, by its own rules of walking (a search of his own: its
     * navigation, and with it where it is headed, is left alone). One in a pit or a cave below with no way up is no reason to act: a block
     * set against it the walk takes up again with no creeper near it, and a step away from it he walks back from, both for ever.
     */
    boolean walks(ServerLevel level, Creeper creeper, BlockPos stand) {
        BlockPos from = creeper.blockPosition();
        var region = new PathNavigationRegion(level, from.offset(-SEARCH_SPAN, -SEARCH_SPAN, -SEARCH_SPAN), from.offset(SEARCH_SPAN, SEARCH_SPAN, SEARCH_SPAN));
        NodeEvaluator its = creeper.getNavigation().getNodeEvaluator();
        WalkNodeEvaluator walker = new WalkNodeEvaluator();
        walker.setCanFloat(its.canFloat());
        walker.setCanPassDoors(its.canPassDoors());
        walker.setCanOpenDoors(its.canOpenDoors());
        Path path = new PathFinder(walker, SEARCH_NODES).findPath(region, creeper, Set.of(stand), SEARCH_SPAN, 1, 1);
        return path != null && path.getEndNode() != null
                && (path.canReach() || Vec3.atBottomCenterOf(path.getEndNode().asBlockPos()).distanceTo(Vec3.atBottomCenterOf(stand)) < LIGHTS_WITHIN);
    }

    /** The head-height cells of the stand a few steps off on the creeper's side, far enough that its fuse is not lit; empty when that is shut already or out of reach. */
    List<BlockPos> shutCells(List<BlockPos> way, int at, Creeper creeper) {
        int side = sideOf(way, at, creeper), creeperAt = indexOf(way, creeper.blockPosition(), ROUTE_CREEPER_SQR);
        ServerLevel level = (ServerLevel) c.level();
        for (int k = SHUT_STANDS; k >= 1; k--) {
            int index = at + side * k;
            if (index < 0 || index >= way.size() || creeperAt >= 0 && Math.abs(creeperAt - at) <= k) continue;
            List<BlockPos> open = new ArrayList<>();
            for (BlockPos cell : headRow(way, index)) if (CompanionSeal.replaceable(level, cell)) open.add(cell);
            if (open.isEmpty()) return List.of();
            if (open.stream().allMatch(cell -> CompanionSeal.reachable(c, cell))) return open;
        }
        return List.of();
    }

    /**
     * One tick of setting the blocks of {@link #shutCells}: the cells still open after it, or null with no block in the bag. Standing half in a
     * cell, on the edge of his stand where the guard stopped his walk, he first steps back onto the middle of the stand.
     */
    List<BlockPos> place(List<BlockPos> cells, BlockPos stand, double speed) {
        List<BlockPos> left = new ArrayList<>(cells);
        for (BlockPos cell : cells) {
            CompanionSeal.Result result = CompanionSeal.place(c, cell);
            if (result == CompanionSeal.Result.PLACED) {
                c.work.mine.temporary(cell);
                left.remove(cell);
            } else if (result == CompanionSeal.Result.NO_BLOCK) {
                return null;
            } else if (c.getBoundingBox().intersects(new AABB(cell))) {
                Vec3 back = Vec3.atBottomCenterOf(stand);
                CompanionCreeperGuard.faceTowards(c, back);
                c.getMoveControl().setWantedPosition(back.x, back.y, back.z, speed);
            }
        }
        return left;
    }

    /** The cell above the stand, and in a 2x2 tunnel the one beside it too: a creeper is nearly two blocks tall and cannot pass under them. */
    private List<BlockPos> headRow(List<BlockPos> way, int index) {
        BlockPos cell = way.get(index);
        // A level step of the way is a tunnel, whichever of his it is, and it runs from the cell nearer the entrance to this one.
        BlockPos next = index + 1 < way.size() ? way.get(index + 1) : cell;
        Direction along = Direction.fromDelta(cell.getX() - next.getX(), cell.getY() - next.getY(), cell.getZ() - next.getZ());
        if (along == null || along.getAxis().isVertical()) return List.of(cell.above());
        return List.of(cell.above(), cell.relative(CompanionShaftPlan.right(along)).above());
    }

    /** +1 when the creeper is towards the entrance, -1 when it is towards the depth; one off the route is at the end of it that it is nearer to (a cave opens onto the depth end). */
    private static int sideOf(List<BlockPos> way, int at, Creeper creeper) {
        int creeperAt = indexOf(way, creeper.blockPosition(), ROUTE_CREEPER_SQR);
        if (creeperAt >= 0 && creeperAt != at) return Integer.signum(creeperAt - at);
        double depth = creeper.distanceToSqr(Vec3.atCenterOf(way.get(0))), entrance = creeper.distanceToSqr(Vec3.atCenterOf(way.get(way.size() - 1)));
        return entrance < depth ? 1 : -1;
    }

    /** On his route, away from the creeper's side for a few cells; null where the route ends. */
    Vec3 alongRoute(List<BlockPos> way, int at, Creeper creeper, int cells) {
        int side = sideOf(way, at, creeper);
        int target = Math.max(0, Math.min(way.size() - 1, at - side * cells));
        return target == at ? null : Vec3.atBottomCenterOf(way.get(target));
    }

    /** Off the route: the nearest cell of his own passage that is farther from the creeper than he is; null with none. */
    Vec3 passageFrom(List<BlockPos> way, Creeper creeper) {
        double mine = creeper.distanceToSqr(c);
        BlockPos best = null;
        double bestDistance = PASSAGE_RANGE * PASSAGE_RANGE;
        for (BlockPos cell : way) {
            double distance = c.distanceToSqr(Vec3.atBottomCenterOf(cell));
            if (distance < bestDistance && creeper.distanceToSqr(Vec3.atBottomCenterOf(cell)) > mine) { best = cell; bestDistance = distance; }
        }
        return best == null ? null : Vec3.atBottomCenterOf(best);
    }

    /** The cells of his passage about him: places to step away to besides those round him. */
    List<Vec3> passage(List<BlockPos> way) {
        List<Vec3> spots = new ArrayList<>();
        for (BlockPos cell : way) {
            Vec3 spot = Vec3.atBottomCenterOf(cell);
            if (c.distanceToSqr(spot) <= PASSAGE_RANGE * PASSAGE_RANGE) spots.add(spot);
        }
        return spots;
    }

    private static int indexOf(List<BlockPos> way, BlockPos here, int within) {
        int best = -1;
        double bestDistance = within + 1;
        for (int i = 0; i < way.size(); i++) {
            double distance = way.get(i).distSqr(here);
            if (distance <= within && distance < bestDistance) { best = i; bestDistance = distance; }
        }
        return best;
    }
}
