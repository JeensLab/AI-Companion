package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

/** Walking up to an animal and working it with the tool in hand, shared by shearing and milking. */
abstract class TendChore implements CompanionChore {
    final CompanionChores ctx;
    private UUID target;
    private long since, nextPath;
    private double best;
    private Path path;
    private Vec3 pathAt = Vec3.ZERO;
    /** Animals he found no way to and passed over. */
    private final Set<UUID> passed = new HashSet<>();

    TendChore(CompanionChores ctx) { this.ctx = ctx; }

    /** The tool the work needs in the bag. */
    abstract Item tool();

    /** Said when the tool is not carried. */
    abstract String noTool();

    abstract Predicate<Animal> fits();

    /** «овцы, которую можно постричь» in «Рядом нет …». */
    abstract String whom();

    /** Said when animals are seen but none can be reached. */
    abstract String noWay();

    /** The status while walking to the animal. */
    abstract String going();

    /** Works the animal within reach. */
    abstract void act(ServerLevel level, Animal animal, int got);

    @Override
    public void begin() {
        passed.clear();
        release();
    }

    @Override
    public void release() {
        target = null;
        path = null;
        nextPath = 0;
    }

    @Override
    public void tick(ServerLevel level) {
        int got = ctx.got();
        if (ctx.w().items.countCarried(tool()) == 0) { ctx.end(CompanionActionResult.blocked(noTool() + ctx.part(got))); return; }
        CompanionEntity c = ctx.c();
        long now = level.getGameTime();
        Animal animal = target != null && level.getEntity(target) instanceof Animal found && found.isAlive() && fits().test(found) ? found : null;
        if (animal == null) {
            release();
            animal = CompanionChores.herd(c, level, fits(), passed).stream().min(Comparator.comparingDouble(c::distanceToSqr)).orElse(null);
            if (animal == null) {
                ctx.out(got, passed.isEmpty() ? "Рядом нет " + whom() + "." : noWay());
                return;
            }
            target = animal.getUUID(); since = now; best = Double.MAX_VALUE;
        }
        double distance = animal.getBoundingBox().distanceToSqr(c.getEyePosition());
        if (distance > CompanionChores.REACH * CompanionChores.REACH) {
            if (distance + .05 < best) { best = distance; since = now; }
            // In the middle of a pen no hand reaches it, or no way to it is found: the next one, this one is not waited for.
            if (now - since > CompanionChores.STALL || !walk(c, animal, now)) { passed.add(target); release(); return; }
            c.workStatus(going());
            return;
        }
        c.getNavigation().stop();
        c.getLookControl().setLookAt(animal, 30, 30);
        act(level, animal, got);
        c.setChanged();
        ctx.w().cooldown = 8;
        release();
    }

    /** One tick of the walk to where a hand reaches the animal (it drifts: the way is found again once it has gone two blocks). False when there is no way. */
    private boolean walk(CompanionEntity c, Animal animal, long now) {
        CompanionRoute route = ctx.w().route;
        if (path != null && !route.legOver() && pathAt.distanceToSqr(animal.position()) <= 4 || now < nextPath) return true;
        Set<BlockPos> stands = new HashSet<>();
        BlockPos at = animal.blockPosition();
        for (int dy = -2; dy <= 1; dy++) for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) {
            BlockPos cell = at.offset(dx, dy, dz);
            if (!CompanionMiningNavigation.standable(c, cell)) continue;
            Vec3 eye = Vec3.atBottomCenterOf(cell).add(0, c.getEyeHeight(), 0);
            if (animal.getBoundingBox().distanceToSqr(eye) <= (CompanionChores.REACH - .2) * (CompanionChores.REACH - .2)) stands.add(cell);
        }
        nextPath = now + 5;
        // No cell to stand on yet (it is in the water, in the air), or the search has not come about: asked again, the stall bounds it.
        if (stands.isEmpty()) return true;
        CompanionRoute.Reach reach = route.cells(stands, 0);
        if (reach.busy() || CompanionRoute.NOT_SEARCHED.equals(reach.reason())) return true;
        if (!reach.found()) return false;
        path = reach.path(); pathAt = animal.position();
        route.walk(path);
        return true;
    }
}
