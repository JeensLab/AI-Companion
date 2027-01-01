package dev.aicompanion.entity;

import dev.aicompanion.CompanionDiagnostics;
import dev.aicompanion.entity.CompanionAgendaData.Goal;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.FlyingMob;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.ai.navigation.WallClimberNavigation;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Blaze;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.breeze.Breeze;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.Slime;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.PathNavigationRegion;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.PathFinder;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** The trip of a long goal for his things after a death: whether he goes for them, and why not (moved out of {@link CompanionAgenda}). */
public final class CompanionAgendaBelongings {
    /** The things of a dead companion are searched this far round his death place, and fetched from no farther than a trip he can make. */
    private static final int RECOVER_RADIUS = 8, RECOVER_RANGE = 96, VOID_MARGIN = 4, FOE_RADIUS = 12, FOE_CLOSE = 4;
    /** How far from the foe its walk is followed, and the cells the searches may open: each, and all of them together. */
    private static final int FOE_WALK = FOE_RADIUS * 4, FOE_NODES = 2048, FOE_ALL_NODES = 2048;
    /** The health he goes for his things with after a death: the same he rests up to in a retreat. */
    private static final String FOES_AT_THE_THINGS = "рядом с вещами мобы, а оружия у меня нет";
    private static final float RECOVER_HEALTH = CompanionExpeditionRetreat.FIT;

    private CompanionAgendaBelongings() { }

    /** His walk after a death took things at this place: a goal that remembered it has nothing to look for there any more (191, 28). */
    static void fetched(net.minecraft.server.MinecraftServer server, UUID owner, net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dimension, BlockPos place) {
        CompanionAgendaData data = CompanionAgendaData.get(server);
        for (Goal goal : new Goal[]{data.active(owner), data.deferred(owner)})
            if (goal != null && place.equals(goal.deathPlace) && dimension.equals(goal.deathDimension)) {
                goal.deathPlace = null; goal.deathDimension = null;
                data.setDirty();
            }
    }

    /**
     * A boundary of the goal's steps after a death. One try per death place, so neither a reload nor a second death can make the goal
     * wait for them: his things within reach on a safe spot go on his pickup list (he walks to them and takes them up like his own
     * harvest; nothing is made anew), anything else is said once, without the place (issue 61); the place stays in the journal. A place too far
     * for that pickup, or not loaded, is walked to as after a death without a goal (CompanionDeathTrip). True: the goal waits for the pickup or
     * the walk.
     */
    static boolean recover(CompanionAgendaData data, Goal goal, CompanionEntity c, ServerLevel level) {
        // A walk for his things and a step of the goal cannot go on together.
        if (c.deathTrip.active()) return true;
        BlockPos place = goal.deathPlace;
        if (place == null) return false;
        // The walk there is over, whatever it brought: one try.
        if (c.deathTrip.sentTo(place)) {
            goal.deathPlace = null; goal.deathDimension = null;
            data.setDirty();
            return false;
        }
        UUID owner = c.getOwnerId();
        // Hurt, he goes for his things only after he has mended; with nothing to mend him the try is spent, with the reason said.
        boolean hurt = c.getHealth() < RECOVER_HEALTH;
        if (hurt && (CompanionEating.canMendFromStomach(c) || c.eatTicks > 0 || CompanionEating.hasFood(c))) { CompanionAgenda.waiting(data, owner, goal, c, "жду, пока поправлюсь, прежде чем идти за вещами"); return true; }
        String why = !level.dimension().equals(goal.deathDimension) ? "это другое измерение"
                : place.getY() < level.getMinBuildHeight() + VOID_MARGIN ? "там пустота"
                : c.mineSite().shunned(place) ? "там пещера, из которой я бежал"
                // Nothing to look at in a chunk nobody has loaded, and looking would load it.
                : !c.equipment.hasMeleeWeapon() && level.isLoaded(place) && foeNear(level, place) ? FOES_AT_THE_THINGS
                : hurt ? "я ранен, а лечиться нечем" : null;
        String beyond = why != null ? null : !level.isLoaded(place) ? "туда не дойти, место не загружено"
                : c.blockPosition().distSqr(place) > RECOVER_RANGE * RECOVER_RANGE ? "до них слишком далеко" : null;
        // The place is kept while he walks: a reload in the middle sends him there again.
        if (beyond != null && c.deathTrip.beginAt(place)) {
            CompanionDiagnostics.event(c.diagnosticTrace(), "goal_belongings", "goal", goal.playbook, "place", place.toShortString(), "why", "walk");
            return true;
        }
        if (beyond != null) why = beyond;
        if (FOES_AT_THE_THINGS.equals(why)) c.mineSite().shunTheEnd(place);
        goal.deathPlace = null; goal.deathDimension = null;
        data.setDirty();
        List<ItemEntity> mine = why != null ? List.of() : level.getEntitiesOfClass(ItemEntity.class, new AABB(place).inflate(RECOVER_RADIUS),
                item -> item.isAlive() && item.getPersistentData().hasUUID(CompanionBag.BELONGINGS)
                        && item.getPersistentData().getUUID(CompanionBag.BELONGINGS).equals(owner));
        // Lava is judged by what it does (CompanionLava): his things in it, or with lava running beside them, are left where they are.
        int found = mine.size();
        mine = mine.stream().filter(item -> CompanionLava.safeToFetch(level, item.blockPosition())).toList();
        if (mine.isEmpty() && found > 0) why = "они лежат в лаве или рядом течёт лава";
        CompanionDiagnostics.event(c.diagnosticTrace(), "goal_belongings", "goal", goal.playbook, "place", place.toShortString(), "found", found, "why", why == null ? "" : why);
        if (mine.isEmpty()) {
            c.autonomy().report("Мои вещи остались там, где я погиб (" + place.toShortString() + "): " + (why == null ? "я их там уже не нашёл" : why) + ".");
            return false;
        }
        c.loot.claim(mine);
        c.autonomy().report("Иду за своими вещами, что выпали на " + place.toShortString() + "." + (mine.size() < found ? " Часть осталась в лаве или рядом течёт лава, туда не полезу." : ""));
        return true;
    }

    static boolean hasFreeSlot(CompanionEntity c) {
        for (int i = 0; i < c.getContainerSize(); i++) if (c.getItem(i).isEmpty()) return true;
        return false;
    }

    /** A hostile (any {@link Enemy}: phantoms too; not a slime or a magma cube, they hurt only players and golems) with a mind of its own near the place that can get at it. */
    private static boolean foeNear(ServerLevel level, BlockPos place) {
        return threaten(level, level.getEntitiesOfClass(Mob.class, new AABB(place).inflate(FOE_RADIUS),
                foe -> foe instanceof Enemy && !(foe instanceof Slime) && foe.isAlive() && !foe.isNoAi()), place);
    }

    /**
     * Whether any of these foes is a threat to the things at the place: without a weapon (after a death the sword lies with the other things)
     * he would meet it with bare hands. One shut in rock beside the place (underground there is almost always one in the cube) is none: a foe
     * counts if it stands there, sees the place, or has a walk to it. What cannot be told counts: a second death costs more than the things.
     * Asked once a death, not every tick. Public for the GameTests.
     */
    public static boolean threaten(ServerLevel level, List<Mob> foes, BlockPos place) {
        BlockPos things = restingAt(level, place);
        // The cheap answers for all of them first: one that stands there or sees the place spares every search.
        if (foes.stream().anyMatch(foe -> atOrSees(level, foe, things))) return true;
        List<Mob> nearest = new ArrayList<>(foes);
        nearest.sort(Comparator.comparingDouble(foe -> foe.distanceToSqr(Vec3.atCenterOf(things))));
        int nodes = FOE_ALL_NODES;
        for (Mob foe : nearest) {
            int opened = shutOff(level, foe, things, Math.min(nodes, FOE_NODES));
            if (opened < 0) return true;
            nodes -= opened;
        }
        return false;
    }

    /** Where the things of a death at this place lie: on the ground under one who died in a jump or a fall, at the top of the water he drowned in. */
    private static BlockPos restingAt(ServerLevel level, BlockPos place) {
        BlockPos at = place;
        if (level.getFluidState(at).is(FluidTags.WATER)) {
            while (level.getFluidState(at.above()).is(FluidTags.WATER)) at = at.above();
            return at;
        }
        while (at.getY() > place.getY() - 8 && open(level, at) && open(level, at.below())) at = at.below();
        return at;
    }

    private static boolean open(ServerLevel level, BlockPos cell) {
        var state = level.getBlockState(cell);
        return state.getFluidState().isEmpty() && state.getCollisionShape(level, cell).isEmpty();
    }

    private static boolean atOrSees(ServerLevel level, Mob foe, BlockPos place) {
        if (Math.abs(foe.getBlockX() - place.getX()) <= FOE_CLOSE && Math.abs(foe.getBlockZ() - place.getZ()) <= FOE_CLOSE && Math.abs(foe.getBlockY() - place.getY()) <= 1) return true;
        // The things on the ground, and the chest and head of one standing over them: any of them in its sight is the place seen.
        for (double up : new double[] {.2, 1, 1.6})
            if (level.clip(new ClipContext(foe.getEyePosition(), Vec3.atBottomCenterOf(place).add(0, up, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, foe))
                    .getType() == HitResult.Type.MISS) return true;
        return false;
    }

    /**
     * The cells opened to learn that the foe has no walk to the place; -1 when it has one or that cannot be told: it flies, swims or goes through
     * walls, or the cells allowed ran out. One in a jump or a fall is judged from the ground under it, where the finder starts.
     */
    private static int shutOff(ServerLevel level, Mob foe, BlockPos place, int allowed) {
        var navigation = foe.getNavigation();
        // A spider on a wall walker's navigation is a ground one to the game too; a breeze leaps what no walk crosses.
        // A warden's boom needs neither sight nor a way.
        if (!(navigation instanceof GroundPathNavigation) || foe instanceof FlyingMob || foe instanceof Blaze || foe instanceof Breeze
                || foe instanceof Warden || foe.isNoGravity() || foe.noPhysics) return -1;
        // A finder of our own, not the foe's navigation: that one, asked for a path, remembers the place as its target and the foe (a spider
        // above all) turns to it. It goes through doors and swims as the foe's own does. It looks much farther than the foe's follow range
        // (16 for a skeleton or a spider): a way round a wall of the cube is longer than the cube is wide.
        int[] opened = {0};
        boolean[] cut = {false};
        BlockPos at = foe.blockPosition();
        int drop = dropAtTarget(level, foe);
        var walk = new WalkNodeEvaluator() {
            @Override public int getNeighbors(Node[] out, Node node) {
                opened[0]++;
                // The answer is known: the rest of the search would only cost time.
                if (cut[0]) return 0;
                // A walk that leads this far from the foe is not followed: what lies beyond is not known.
                if (node.asBlockPos().distSqr(at) > FOE_WALK * FOE_WALK) { cut[0] = true; return 0; }
                // The ground under a chunk that is not loaded is not known.
                cut[0] |= !level.isLoaded(node.asBlockPos().offset(-1, 0, -1)) || !level.isLoaded(node.asBlockPos().offset(1, 0, 1))
                        || !level.isLoaded(node.asBlockPos().offset(-1, 0, 1)) || !level.isLoaded(node.asBlockPos().offset(1, 0, -1));
                return super.getNeighbors(out, node);
            }

            /** The finder drops as far as the foe does with no target; with one it jumps down much farther, and it is asked for that. */
            @Override protected Node findAcceptedNode(int x, int y, int z, int step, double floor, Direction direction, PathType from) {
                Node found = super.findAcceptedNode(x, y, z, step, floor, direction, from);
                if (found == null || found.costMalus >= 0 || getCachedPathType(x, y, z) != PathType.OPEN) return found;
                for (int down = y - 1; y - down <= drop && down >= level.getMinBuildHeight(); down--) {
                    PathType type = getCachedPathType(x, down, z);
                    if (type == PathType.OPEN) continue;
                    if (mob.getPathfindingMalus(type) < 0) break;
                    Node land = getNode(x, down, z);
                    land.type = type;
                    land.costMalus = Math.max(land.costMalus, mob.getPathfindingMalus(type));
                    return land;
                }
                return found;
            }
        };
        walk.setCanPassDoors(navigation.getNodeEvaluator().canPassDoors());
        walk.setCanOpenDoors(navigation.getNodeEvaluator().canOpenDoors());
        walk.setCanFloat(navigation.getNodeEvaluator().canFloat());
        int reach = FOE_WALK + 8;
        var region = new PathNavigationRegion(level, at.offset(-reach, -reach, -reach), at.offset(reach, reach, reach));
        // No length of walk is given to the finder: the one it keeps of a cell is the last way it looked at, not the shortest, and in an open
        // cave that left cells twenty blocks off untaken. The cells allowed and the distance above bound the search.
        var way = new PathFinder(walk, allowed).findPath(region, foe, Set.of(place), Float.MAX_VALUE, 1, 1f);
        // The finder opens one cell fewer than allowed at most: that many opened is a search cut short.
        if (way == null || way.canReach() || cut[0] || opened[0] >= allowed - 1) return -1;
        // A spider climbs and one in water swims where the walk finder sees no way: for them any open cells from it to the place are a way.
        if (!(foe.getNavigation() instanceof WallClimberNavigation) && !foe.isInWater()) return opened[0];
        int cells = openCells(level, at, place, allowed - opened[0]);
        return cells < 0 ? -1 : opened[0] + cells;
    }

    /** How far the foe drops once it has a target ({@code Mob} and {@code Creeper.getMaxFallDistance}); asked of it now, it has none. */
    private static int dropAtTarget(ServerLevel level, Mob foe) {
        int spare = foe instanceof Creeper ? (int) foe.getHealth() - 1
                : (int) (foe.getHealth() - foe.getMaxHealth() * .33f) - (3 - level.getDifficulty().getId()) * 4;
        return Math.max(foe.getMaxFallDistance(), Math.max(0, spare) + 3);
    }

    /** The cells without collision joined to the foe's, all of them shut off from the place; -1 when the place is among them or the cells allowed ran out. */
    private static int openCells(ServerLevel level, BlockPos from, BlockPos place, int allowed) {
        Set<BlockPos> seen = new HashSet<>(List.of(from));
        ArrayDeque<BlockPos> next = new ArrayDeque<>(seen);
        while (!next.isEmpty()) {
            BlockPos at = next.poll();
            // Next to it is there: the things may lie on a slab or a carpet, a cell that is not empty.
            if (at.distManhattan(place) <= 1) return -1;
            for (Direction side : Direction.values()) {
                BlockPos to = at.relative(side);
                if (!level.isLoaded(to)) return -1;
                if (level.getBlockState(to).getCollisionShape(level, to).isEmpty() && seen.add(to)) next.add(to);
            }
            if (seen.size() > allowed) return -1;
        }
        return seen.size();
    }
}
