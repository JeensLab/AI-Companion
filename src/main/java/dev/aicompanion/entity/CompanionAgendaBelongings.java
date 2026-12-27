package dev.aicompanion.entity;

import dev.aicompanion.CompanionDiagnostics;
import dev.aicompanion.entity.CompanionAgendaData.Goal;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.FlyingMob;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Blaze;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.PathNavigationRegion;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.PathFinder;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** The trip of a long goal for his things after a death: whether he goes for them, and why not (moved out of {@link CompanionAgenda}). */
public final class CompanionAgendaBelongings {
    /** The things of a dead companion are searched this far round his death place, and fetched from no farther than a trip he can make. */
    private static final int RECOVER_RADIUS = 8, RECOVER_RANGE = 96, VOID_MARGIN = 4, FOE_RADIUS = 12, FOE_CLOSE = 4;
    /** The length of a foe's walk that is still looked for, and the cells the searches may open: each, and all of them together. */
    private static final int FOE_WALK = FOE_RADIUS * 4, FOE_NODES = 2048, FOE_ALL_NODES = 4096;
    /** The health he goes for his things with after a death: the same he rests up to in a retreat. */
    private static final String FOES_AT_THE_THINGS = "рядом с вещами мобы, а оружия у меня нет";
    private static final float RECOVER_HEALTH = CompanionExpeditionRetreat.FIT;

    private CompanionAgendaBelongings() { }

    /**
     * A boundary of the goal's steps after a death. One try per death place, so neither a reload nor a second death can make the goal
     * wait for them: his things within reach on a safe spot go on his pickup list (he walks to them and takes them up like his own
     * harvest; nothing is made anew), anything else is said once, without the place (issue 61); the place stays in the journal. True: the pickup
     * begins and the goal waits for it.
     */
    static boolean recover(CompanionAgendaData data, Goal goal, CompanionEntity c, ServerLevel level) {
        BlockPos place = goal.deathPlace;
        if (place == null) return false;
        UUID owner = c.getOwnerId();
        // Hurt, he goes for his things only after he has mended; with nothing to mend him the try is spent, with the reason said.
        boolean hurt = c.getHealth() < RECOVER_HEALTH;
        if (hurt && (c.satiety > 0 || c.eatTicks > 0 || CompanionEating.hasFood(c))) { CompanionAgenda.waiting(data, owner, goal, c, "жду, пока поправлюсь, прежде чем идти за вещами"); return true; }
        String why = !level.dimension().equals(goal.deathDimension) ? "это другое измерение"
                : !level.isLoaded(place) ? "туда не дойти, место не загружено"
                : c.blockPosition().distSqr(place) > RECOVER_RANGE * RECOVER_RANGE ? "до них слишком далеко"
                : place.getY() < level.getMinBuildHeight() + VOID_MARGIN ? "там пустота"
                : c.mineSite().shunned(place) ? "там пещера, из которой я бежал"
                : !c.equipment.hasMeleeWeapon() && foeNear(level, place) ? FOES_AT_THE_THINGS
                : hurt ? "я ранен, а лечиться нечем" : null;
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

    /** A hostile (any {@link Enemy}: slimes and phantoms too) with a mind of its own near the place that can get at it. */
    private static boolean foeNear(ServerLevel level, BlockPos place) {
        return threaten(level, level.getEntitiesOfClass(Mob.class, new AABB(place).inflate(FOE_RADIUS),
                foe -> foe instanceof Enemy && foe.isAlive() && !foe.isNoAi()), place);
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

    /** Where the things of a death at this place lie: one who died in a jump or a fall leaves them on the ground under it. */
    private static BlockPos restingAt(ServerLevel level, BlockPos place) {
        BlockPos at = place;
        while (at.getY() > place.getY() - 8 && open(level, at) && open(level, at.below())) at = at.below();
        return at;
    }

    private static boolean open(ServerLevel level, BlockPos cell) {
        var state = level.getBlockState(cell);
        return state.getFluidState().isEmpty() && state.getCollisionShape(level, cell).isEmpty();
    }

    private static boolean atOrSees(ServerLevel level, Mob foe, BlockPos place) {
        if (Math.abs(foe.getBlockX() - place.getX()) <= FOE_CLOSE && Math.abs(foe.getBlockZ() - place.getZ()) <= FOE_CLOSE && Math.abs(foe.getBlockY() - place.getY()) <= 1) return true;
        return level.clip(new ClipContext(foe.getEyePosition(), Vec3.atCenterOf(place).add(0, .5, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, foe))
                .getType() == HitResult.Type.MISS;
    }

    /**
     * The cells opened to learn that the foe has no walk to the place; -1 when it has one or that cannot be told: it flies, swims or goes through
     * walls, or the cells allowed ran out. One in a jump or a fall is judged from the ground under it, where the finder starts.
     */
    private static int shutOff(ServerLevel level, Mob foe, BlockPos place, int allowed) {
        // ponytail: a spider is judged by a walk too, so one in an open pit with no way round counts as none; a climb search when that bites.
        var navigation = foe.getNavigation();
        if (!(navigation instanceof GroundPathNavigation) || foe instanceof FlyingMob || foe instanceof Blaze || foe.isNoGravity() || foe.noPhysics) return -1;
        // A finder of our own, not the foe's navigation: that one, asked for a path, remembers the place as its target and the foe (a spider
        // above all) turns to it. It goes through doors and swims as the foe's own does. The range is the length of the walk, not the foe's
        // follow range (16 for a skeleton or a spider): a way round a wall of the cube is longer than the cube is wide.
        int[] opened = {0};
        var walk = new WalkNodeEvaluator() {
            @Override public int getNeighbors(Node[] out, Node node) { opened[0]++; return super.getNeighbors(out, node); }
        };
        walk.setCanPassDoors(navigation.getNodeEvaluator().canPassDoors());
        walk.setCanOpenDoors(navigation.getNodeEvaluator().canOpenDoors());
        walk.setCanFloat(navigation.getNodeEvaluator().canFloat());
        BlockPos at = foe.blockPosition();
        int reach = FOE_WALK + 8;
        var region = new PathNavigationRegion(level, at.offset(-reach, -reach, -reach), at.offset(reach, reach, reach));
        var way = new PathFinder(walk, allowed).findPath(region, foe, Set.of(place), FOE_WALK, 1, 1f);
        // The finder opens one cell fewer than allowed at most: that many opened is a search cut short.
        return way == null || way.canReach() || opened[0] >= allowed - 1 ? -1 : opened[0];
    }
}
