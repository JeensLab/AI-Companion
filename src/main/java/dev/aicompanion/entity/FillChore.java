package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.pathfinder.Path;

import java.util.HashSet;
import java.util.Set;

/** scoop_block: lava's own source or powder snow into an empty bucket of his, from the firm ground beside it. */
final class FillChore implements CompanionChore {
    private final CompanionChores ctx;
    /** The lava or the powder snow he goes to fill his bucket from. */
    private BlockPos pool;
    /** The cells a block is worked from, his walks to them. */
    private Set<BlockPos> stands = Set.of();
    private Path path;
    private int legs, waited;
    /** Places he found no way to. */
    private final Set<BlockPos> skipped = new HashSet<>();

    FillChore(CompanionChores ctx) { this.ctx = ctx; }

    @Override public boolean accepts(Item item) { return CompanionChores.poured(item) != null; }

    @Override
    public void begin() {
        skipped.clear();
        release();
    }

    @Override
    public void release() {
        pool = null;
        stands = Set.of();
        path = null;
        legs = waited = 0;
    }

    @Override public String jobName() { return ctx.item() == Items.LAVA_BUCKET ? "набор лавы" : "набор рыхлого снега"; }

    @Override
    public void tick(ServerLevel level) {
        CompanionEntity c = ctx.c();
        CompanionWork w = ctx.w();
        int got = ctx.got();
        // The game's bucket fills one of his bag (CompanionWaterBucket.scoopInto): one in his hand is said, not walked round the lava with.
        if (!CompanionWaterBucket.roomToScoop(c)) {
            boolean bagged = false;
            for (int slot = 0; slot < c.getContainerSize(); slot++) bagged |= c.getItem(slot).is(Items.BUCKET);
            String why = w.items.countCarried(Items.BUCKET) == 0 ? "Пустого ведра нет: набрать не во что." : bagged ? CompanionPicking.FULL_BAG : "Пустое ведро у меня в руке, а набираю я из сумки.";
            ctx.end(CompanionActionResult.blocked(why + ctx.part(got)));
            return;
        }
        boolean lava = ctx.item() == Items.LAVA_BUCKET;
        if (pool != null && !level.getBlockState(pool).is(CompanionChores.poured(ctx.item()))) release();
        if (pool == null) {
            BlockPos found = skipped.size() >= CompanionChores.SKIPS ? null : CompanionChores.pool(c, level, ctx.item(), skipped);
            if (found == null) { ctx.out(got, skipped.isEmpty() ? "Рядом нет " + CompanionChores.pouredName(ctx.item()) + "." : "Вижу " + (lava ? "лаву" : "рыхлый снег") + ", но подойти не смог."); return; }
            Set<BlockPos> cells = CompanionChores.banks(c, level, found), still = new HashSet<>(cells);
            still.removeIf(cell -> !CompanionLava.safeToScoop(level, cell));
            // Each bucket of his stirs the sources beside the hole (a flow tick for a second or two): waited for, not given up; the
            // wait is counted for the whole order, not anew for each source.
            if (still.isEmpty() && !cells.isEmpty() && ++waited < CompanionChores.WAIT) { c.workStatus("Жду, пока лава уляжется."); return; }
            // The middle of a lake of lava, snow over his head all round: this one is passed over, the next looked for at the next tick.
            if (still.isEmpty()) { skipped.add(found); return; }
            pool = found; stands = still; path = null; legs = waited = 0;
        }
        if (!stands.contains(c.blockPosition())) {
            c.workStatus(lava ? "Иду за лавой." : "Иду за рыхлым снегом.");
            CompanionRoute route = w.route;
            if (path != null && !route.legOver()) return;
            if (++legs <= CompanionChores.LEGS) {
                CompanionRoute.Reach reach = route.cells(stands, 0);
                // He is in the air or the search goes on: asked again at the next tick, though not for ever.
                if (reach.busy() || CompanionRoute.NOT_SEARCHED.equals(reach.reason())) { legs--; if (++waited < CompanionChores.WAIT) return; }
                else if (reach.found()) { waited = 0; path = reach.path(); route.walk(path); return; }
            }
            skipped.add(pool); release();
            return;
        }
        c.getNavigation().stop();
        c.getLookControl().setLookAt(pool.getX() + .5, pool.getY() + .5, pool.getZ() + .5);
        // The game's own bucket, sound and all (CompanionWaterBucket.scoopInto, as for water); false with no room for the full one.
        if (!CompanionWaterBucket.scoopInto(c, level, pool)) skipped.add(pool);
        c.setChanged();
        w.cooldown = 8;
        release();
    }
}
