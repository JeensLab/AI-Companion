package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Where a step finds the entrance of his one mine (task 103, spec 12): by the home, 8 to 24 blocks off it and under no building; with no home, where
 * the order found him (the mine of #256), and he goes back to it after. Farther than {@link #HOME_REACH} from the mine by the home he digs a temporary
 * one near him and keeps the record of the home one aside (the owner 05.12). A mine whose stairs no longer lead down to its floor ({@link #broken}) is
 * forgotten, its air kept as his own, and a new one is begun beside it, out of its way.
 */
final class CompanionExpeditionEntrance {
    /** How far round him a new entrance is looked for with no home in reach; a mine forgotten is replaced within {@link CompanionShaftPlan#HOME_FAR}. */
    static final int NEAR_RADIUS = 12;
    /**
     * Farther than this from the entrance of the mine by the home, on the surface or under it, a temporary mine is dug near him; nearer than {@link
     * #HOME_BACK} the home one is his mine again (the gap keeps a temporary entrance a little nearer the home from swapping the mines each order).
     */
    static final int HOME_REACH = 128, HOME_BACK = 112;
    /**
     * A big cave-in: this many cells of his stairs (two whole steps) shut by rock, soil, sand or gravel. Fewer he digs out again on the way down, as in
     * #256; a block of the player's making (a trapdoor, a slab, a fence) is never a cave-in.
     */
    static final int CAVE_IN = 6;
    /** Afloat in a pool under a cliff, the surface lies above the reach of the entrance search from his height: it is looked for this much higher, up to the limit. */
    private static final int POOL_RISE = 8, MAX_POOL_RISE = 32;

    private final CompanionWork w;

    CompanionExpeditionEntrance(CompanionWork w) { this.w = w; }

    private BlockPos home() {
        CompanionPlaces.Home home = w.owner.places.home();
        return home == null ? null : home.pos();
    }

    private static int flat(BlockPos a, BlockPos b) { return Math.max(Math.abs(a.getX() - b.getX()), Math.abs(a.getZ() - b.getZ())); }

    /** His mine is the one by the home: he walks to it from wherever the order finds him within {@link #HOME_REACH}. */
    boolean atHome(CompanionMineSite mine) {
        BlockPos home = home();
        return home != null && mine.exists() && flat(mine.entrance(), home) <= CompanionShaftPlan.HOME_FAR;
    }

    /**
     * The record for a step that begins at {@code here}: farther than {@link #HOME_REACH} from every cell of the mine by the home it is put aside (a
     * temporary mine is begun near him); nearer than {@link #HOME_BACK} to one, it comes back and the temporary one is dropped; a record put aside
     * far from a home named since is dropped. True when the record changed.
     */
    boolean homeOrAway(BlockPos here) {
        CompanionMineSite mine = w.mine, aside = CompanionMineHome.aside(mine);
        BlockPos home = home();
        if (aside != null && home != null && flat(aside.entrance(), home) > CompanionShaftPlan.HOME_FAR) { CompanionMineHome.drop(mine); aside = null; }
        if (aside != null && reach(aside, here, HOME_BACK - 1) < HOME_BACK) { CompanionMineHome.back(mine); return true; }
        if (aside != null || !atHome(mine) || reach(mine, here, HOME_REACH) <= HOME_REACH) return false;
        CompanionMineHome.putAside(mine);
        return true;
    }

    /**
     * How far {@code here} is from the nearest cell of {@code mine} (flat): by its entrance when that settles it against {@code limit} either way (the
     * mine reaches no farther off it than its stairs, its longest corridor and a branch), else cell by cell. ponytail: the corridors of floors left
     * above are not counted. Upgrade: their cells from {@link CompanionMineFloors}.
     */
    private static int reach(CompanionMineSite mine, BlockPos here, int limit) {
        int distance = flat(here, mine.entrance()), longest = 0;
        for (CompanionMineSite.Tunnel tunnel : mine.tunnels()) longest = Math.max(longest, tunnel.length());
        if (distance <= limit || distance > limit + mine.stands().size() + longest + CompanionShaftPlan.BRANCH_CELLS + 2) return distance;
        for (BlockPos cell : CompanionMineSite.mineCells(mine)) distance = Math.min(distance, flat(here, cell));
        return distance;
    }

    /** Why no mine begins here: under the ground with no mine of his own near, an entrance is no place to be looked for. */
    static String noSpot(ServerLevel level, BlockPos here) {
        return here.getY() < level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, here.getX(), here.getZ()) - CompanionMineSite.UNDERGROUND_DEPTH
                ? "Я под землёй, а своей шахты рядом нет, и вход отсюда не начать. Выведи меня на поверхность, там начну новую."
                : "Рядом нет места для входа в шахту: нужна твёрдая земля без построек и воды.";
    }

    /**
     * A new entrance: in the ring round the home (not while its mine is put aside: he is far from it; a home named since is looked at), else within
     * {@code radius} of {@code here}; out
     * of {@code keep}, the coarse columns of mines forgotten. ponytail: a home out of the loaded ground cannot be looked at, so the mine begins near him as
     * with no home; the next order at home begins one there. Upgrade: walk home first.
     */
    CompanionShaftPlan.Entrance choose(ServerLevel level, BlockPos here, int radius, Set<Long> keep) {
        BlockPos home = home(), aside = w.mine.homeAside();
        if (home != null && aside != null && flat(home, aside) <= CompanionShaftPlan.HOME_FAR) home = null;
        CompanionShaftPlan.Entrance entrance = home == null || !level.hasChunkAt(home) ? null
                : CompanionShaftPlan.chooseEntrance(level, home, CompanionShaftPlan.HOME_NEAR, CompanionShaftPlan.HOME_FAR, keep);
        if (entrance == null) entrance = CompanionShaftPlan.chooseEntrance(level, here, 0, radius, keep);
        for (int up = POOL_RISE; entrance == null && w.owner.isInWater() && up <= MAX_POOL_RISE; up += POOL_RISE)
            entrance = CompanionShaftPlan.chooseEntrance(level, here.above(up), 0, radius, keep);
        return entrance;
    }

    /**
     * The stairs of the record no longer lead down to its floor (spec 12, A9), read from the entrance down whatever the check of the record cut: liquid
     * stands in a cell of them (flooded), or {@link #CAVE_IN} cells and more are shut by natural blocks (a big cave-in). His own plugs, seals and
     * temporary blocks and anything of the player's making are no cave-in; a floor taken from under a step is not either (ore under a corridor that
     * became stairs). A stand level with the one before it is the base of a tunnel ({@link CompanionMineSite#rebase}), two cells high, as the check of
     * the record reads it: the rock over it is no cave-in. Parts in unloaded ground are not judged. ponytail: the count is over the whole stairs, not
     * per stretch: six cells of gravel spread over many steps forget the mine too. Upgrade: count the longest shut stretch.
     */
    boolean broken(ServerLevel level, List<BlockPos> stairs) {
        CompanionMineSite mine = w.mine;
        int shut = 0;
        List<BlockPos> stands = new java.util.ArrayList<>(stairs);
        stands.addFirst(mine.entrance());
        BlockPos before = null;
        for (BlockPos stand : stands) {
            List<BlockPos> column = before != null && before.getY() == stand.getY() ? List.of(stand, stand.above()) : CompanionShaftPlan.column(stand);
            before = stand;
            for (BlockPos cell : column) {
                if (!level.hasChunkAt(cell)) continue;
                if (!level.getFluidState(cell).isEmpty()) return true;
                BlockState state = level.getBlockState(cell);
                if (CompanionShaftPlan.open(level, cell) || cell.equals(mine.plug()) || mine.seals().contains(cell) || mine.temporary().contains(cell)) continue;
                if ((CompanionOre.tunnelable(state) || state.getBlock() instanceof FallingBlock) && ++shut >= CAVE_IN) return true;
            }
        }
        return false;
    }

    /**
     * The stairs can be judged from where he is: the entrance is in the loaded ground and he stands as high as it or under the open sky (not down his
     * stairs, nor in a cave). Not judged, the step keeps them as they are ({@link #stairs}) and judges them when he comes to the entrance (an order
     * given far off or from under it): the check of the record may cut them before that.
     */
    boolean judged(ServerLevel level, BlockPos here) {
        BlockPos entrance = w.mine.entrance();
        return level.hasChunkAt(entrance) && (here.getY() >= entrance.getY() - CompanionMineSite.UNDERGROUND_DEPTH || CompanionExpeditionRecord.underSky(level, here.above()));
    }

    /** The stairs of the record as they are now, the entrance first. */
    static List<BlockPos> stairs(CompanionMineSite mine) {
        List<BlockPos> stairs = new java.util.ArrayList<>(mine.stands());
        stairs.addFirst(mine.entrance());
        return List.copyOf(stairs);
    }

    /**
     * The stairs can be {@link #judged} (as they were when they could not be: {@code unjudged}) and the mine is {@link #broken}: it is forgotten, its
     * air kept as his own (the ore he saw and could not break stays known too), and the mine begins at a new entrance within {@link
     * CompanionShaftPlan#HOME_FAR} that keeps out of the old one and of mines forgotten before. True when it did; with no spot for one the record stays
     * and the stairs are dug on from the cut, as in #256.
     */
    boolean renew(ServerLevel level, BlockPos here, List<BlockPos> unjudged) {
        CompanionMineSite mine = w.mine;
        BlockPos old = mine.entrance();
        if (mine.buried() || !judged(level, here)) return false;
        List<BlockPos> stairs = unjudged.size() > mine.stands().size() + 1 && unjudged.getFirst().equals(old) ? unjudged.subList(1, unjudged.size()) : mine.stands();
        if (!broken(level, stairs)) return false;
        Set<BlockPos> ownAir = new HashSet<>(mine.dug());
        ownAir.addAll(CompanionMineSite.mineCells(mine));
        for (BlockPos stand : stairs) ownAir.addAll(CompanionShaftPlan.column(stand));
        CompanionShaftPlan.Entrance entrance = choose(level, here, CompanionShaftPlan.HOME_FAR, CompanionShaftPlan.keepOut(ownAir));
        if (entrance == null) return false;
        dev.aicompanion.CompanionDiagnostics.event(w.owner.diagnostics.trace(), "mine_forgotten", "entrance", old.toShortString(), "stands", mine.stands().size(), "new", entrance.feet().toShortString());
        mine.startAnew(entrance.feet(), entrance.direction(), ownAir);
        w.owner.workStatus("Старую шахту завалило или залило, до низа по ней не пройти. Начинаю новую рядом.");
        return true;
    }
}
