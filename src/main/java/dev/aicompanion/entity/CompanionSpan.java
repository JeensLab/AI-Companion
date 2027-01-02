package dev.aicompanion.entity;

import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.monster.Ghast;
import net.minecraft.world.level.pathfinder.Path;

/**
 * The last piece of the way to the player: he is as high as the player (often on a column of his own, CompanionRecovery) with a drop or lava between
 * them and no way round. As a player does it, a bridge of his own blocks, laid as where he leads (CompanionCrossing), and left for a ghast as there. In game 30.12, under a Nether
 * fortress: up twenty blocks by himself, and then he stood on top of his column eight blocks from the player. And before the climb: from under the
 * very floor the player stands on, where a column ends at the ceiling, aside to where the way up is open. And cut off from a player farther off than a
 * bridge is long (the End's arrival platform and the island): a bridge to the near bank of his land, if that one is not too long.
 */
final class CompanionSpan {
    /** Cells between them: nearer is a step or a jump, farther a journey of its own. */
    private static final int NEAR = 2, FAR = 24;
    /** The player's floor lies this far below his at most, and one block above. */
    private static final int BELOW = 3;
    /** To a portal the bridge is asked for from this far below it on. */
    private static final int LAST = 3;
    /** A side of his cell with no floor this deep is the edge of a drop. */
    private static final int DROP = 4;
    /** Ticks on the way without a step or a block laid. */
    private static final int STILL = 100;
    /** The player this far from where the bridge led has gone elsewhere. */
    private static final int GONE = 8;
    /** How far aside he goes for an open way up, and how high such a way is at most. */
    private static final int ASIDE = 10, HIGH = 32;
    /** Cells round him with no block to cut steps or a passage into, and a drop among them: cut off. */
    private static final int ROUND = 4;
    /** What a look for a bank found holds so long: that search is a dear one. */
    private static final int LOOK_AGAIN = 20 * 20;
    /** The blocks short for the bridge are told anew, their number changed, no sooner than this. */
    private static final int TELL_AGAIN = 20 * 60;
    /** The follow keeps its «не могу пройти» back so long while the bank is looked for. */
    private static final int LOOKING = 20 * 10;
    /** Ticks a passing thing (a jump) is waited for in the rescue. */
    private static final int HOLD = 20;
    /** By so much nearer to him or to the start of the bridge than to its far end, a player gone from where it leads has come back. */
    private static final int BACK = 4;

    private final CompanionEntity c;
    private boolean tried, triedAside, outside, walking;
    private int still, left, height;
    private BlockPos at;
    /** The last cell of the walk over a bridge that is none of it; null: the walk is aside, under a ceiling. */
    private BlockPos shore;
    /** Where the player was when a ghast drove him off the bridge to him; null on the way to a portal. Once he has gone elsewhere there is nothing to wait for. */
    private BlockPos toPlayer;
    /** Since when a ghast holds him off the bridge (0: none does, kept past the rescue it ended: {@link #heldOff}), and when one was last about. */
    private long driven, seen;
    /** When a ghast, and a walk to a player who has gone elsewhere, were looked for last: each is a search, and the rule is asked by several goals a tick. */
    private long looked, asked;
    /** A ghast that has shot him, not only been seen. */
    private Ghast foe;
    /** When a ghast last kept him from a bridge, begun or only wanted (0: never). */
    private long barred;
    /** Waited a ghast out: the bridge begun goes on, whether or not there is still a drop beside him. */
    private boolean resume;
    /** Said of this ghast that it does not let him go on. */
    private boolean told;
    /** The player his bridge to a bank leads to, and its dimension; kept while he is out on it. */
    private BlockPos bridged;
    private net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> bridgedIn;
    /** Walking that bridge now. Short of blocks for one: this rescue raises no column of what he has. */
    private boolean crossing, noColumn;
    /** The search under way: to whom. */
    private BlockPos sought;
    /** A way found and not yet laid (a passing thing), from where; the start and the last cell of the bridge being walked. */
    private Path ready;
    private BlockPos readyFrom, bridgeFrom, landing;
    private int held;
    /** No bank at his own height: the top of a column on the spot the search looks from, and that search. */
    private BlockPos top;
    private CompanionSearch fromTop;
    /** The way found is from such a column, not yet laid. */
    private boolean above;
    /** The last look: when, from where (null: none holds), with how many blocks, and the blocks short (0: no bank; -1: the player has gone, wait). */
    private long lookedAt, saidAt, mutedAt;
    private BlockPos lookedFrom;
    private int lookedCarried, lookedShort, saidShort;
    /** Looks begun (GameTests). */
    int looks;

    CompanionSpan(CompanionEntity c) { this.c = c; }

    /** «Ко мне», «стой», «за мной»: looked for and told anew. */
    void called() { lookedFrom = sought = top = null; ready = null; fromTop = null; above = false; saidShort = 0; mutedAt = 0; }

    /** No column of what he has: short of blocks for the bridge, or out on his own unfinished one, where it would rise over the void. */
    boolean noColumn() { return noColumn || onHisBridge(); }

    private boolean onHisBridge() {
        return bridged != null && bridgedIn == c.level().dimension() && CompanionCrossing.overSea((ServerLevel) c.level(), c.blockPosition());
    }

    /** Stepped off his bridge onto firm ground: no bridge of his is under him any more. */
    private void offBridge() {
        if (c.onGround() && !onHisBridge()) bridged = null;
    }

    /** The way found is from the top of a column he has yet to raise, or stands on: the rescue raises it and comes back here, past its own limit of blocks. */
    boolean above() { return above; }
    boolean rising() { return above && ready != null && c.getBlockY() < readyFrom.getY(); }

    /** On a bridge of his to a bank, or the player farther off than a bridge is long with a drop by him and nothing to cut steps or a passage into. */
    private boolean cutOff(ServerLevel level) {
        var player = c.getOwnerPlayer();
        if (player == null || player.level() != level || !c.buildWay() || !c.lavaBridgeOn) return false;
        offBridge();
        BlockPos feet = c.blockPosition();
        if (onHisBridge()) return true;
        if (Math.max(Math.abs(player.getBlockX() - feet.getX()), Math.abs(player.getBlockZ() - feet.getZ())) <= FAR) return false;
        // The drop first: what the rescue would dig is asked of cells only where there is one.
        boolean drop = false;
        for (BlockPos cell : BlockPos.betweenClosed(feet.offset(-ROUND, 0, -ROUND), feet.offset(ROUND, 0, ROUND)))
            if (!CompanionBridge.missing(level, cell.below()) && edge(level, cell)) { drop = true; break; }
        if (!drop) return false;
        for (BlockPos cell : BlockPos.betweenClosed(feet.offset(-ROUND, 0, -ROUND), feet.offset(ROUND, 1, ROUND)))
            if (wall(level, feet, cell)) return false;
        return true;
    }

    /** What the rescue would dig, not a block he set down himself, and floor all the way to it: not across a drop. */
    private boolean wall(ServerLevel level, BlockPos feet, BlockPos cell) {
        if (hollow(level, cell) || c.placedByMe(cell) || !c.recovery.safeToDig(level, cell)) return false;
        for (BlockPos at = feet; at.getX() != cell.getX() || at.getZ() != cell.getZ(); at = at.offset(Integer.signum(cell.getX() - at.getX()), 0, Integer.signum(cell.getZ() - at.getZ())))
            if (CompanionBridge.missing(level, at.below())) return false;
        return true;
    }

    /**
     * Cut off, before any climb towards him: the bridge to the near bank. True while that has his legs or the rescue is put off (a jump, a
     * flight, a fight, a ghast, the dragon in the way: a column raised for a passing thing strands him); false: as without this. What passes of
     * itself keeps a look from being begun and a block from being laid, never a look under way from being gone on with.
     */
    boolean ashore(ServerLevel level) {
        if (walking) return false;
        if (!cutOff(level)) {
            // The player is near again: the column under way is no longer for a bridge.
            if (above) { above = false; ready = null; }
            return false;
        }
        var player = c.getOwnerPlayer();
        long now = level.getGameTime();
        var nav = (CompanionNavigation) c.getNavigation();
        if (rising()) return false;
        if (ready == null) {
            int carried = CompanionLava.plugsCarried(c);
            if (sought == null) {
                if (lookedFrom != null && now - lookedAt < LOOK_AGAIN && carried <= lookedCarried) {
                    if (lookedShort == 0) return false;
                    if (lookedShort < 0 || !c.blockPosition().closerThan(lookedFrom, 4)) return waits();
                    return shortOf(lookedShort, now);
                }
                if (passing(level, player)) return hold();
                // At the very edge of a block the cell under him is air.
                BlockPos to = player.blockPosition();
                if (CompanionBridge.missing(level, to.below())) to = player.getOnPos().above();
                // One target to the end of the search: a player walking on would begin it anew for ever.
                sought = to.immutable(); top = null; fromTop = null; looks++;
            }
            CompanionSearch search = top == null ? nav.probeCross(Set.of(sought)) : (fromTop = nav.probeCross(fromTop, top, Set.of(sought)));
            if (search != null && search.state() == CompanionSearch.State.RUNNING) return true;
            Path way = search == null || !search.reached() ? null : search.from(top == null ? c.position() : top.getBottomCenter());
            int takes = way == null ? 0 : CompanionCrossing.take(level, way);
            boolean bank = takes > 0 && takes <= FAR;
            BlockPos feet = c.blockPosition();
            int up = sought.getY() - feet.getY();
            // A sheer shore over him: looked for once more from as high as the player, where a column of his would have him.
            if (!bank && top == null && !onHisBridge() && up >= 2 && up <= HIGH && column(level, feet, sought.getY() + 1)) {
                top = feet.atY(sought.getY());
                return true;
            }
            up = top == null ? 0 : top.getY() - feet.getY();
            fromTop = null;
            // The column and the bridge, counted before the first block of either.
            int lack = bank ? Math.max(up + takes - carried, up - c.recovery.blocksCarried()) : 0;
            dev.aicompanion.CompanionDiagnostics.event(c.diagnosticTrace(), "span_shore", "entity", c.getUUID(), "from", feet.toShortString(), "player", sought.toShortString(), "column", up, "blocks", takes, "carried", carried);
            lookedAt = now; lookedFrom = feet; lookedCarried = carried;
            lookedShort = Math.max(0, lack);
            if (!bank || lack > 0) {
                sought = null;
                return lack > 0 && shortOf(lack, now);
            }
            lookedFrom = null; saidShort = 0;
            ready = way; readyFrom = top == null ? feet : top; above = top != null;
            if (above) c.workStatus("Поднимусь столбом и положу к тебе мост.");
            if (rising()) return false;
        }
        if (passing(level, player)) return hold();
        Path way = ready;
        bridged = sought; bridgedIn = level.dimension(); crossing = true;
        ready = null; sought = null; held = 0; above = false;
        bridgeFrom = c.blockPosition();
        for (int i = 0; i < way.getNodeCount(); i++)
            if (way.getNode(i) instanceof CompanionNodeEvaluator.Laid) landing = way.getNode(i).asBlockPos();
        c.workStatus("Кладу к тебе мост.");
        nav.moveTo(way, 1);
        if (!resume || shore == null) shore = c.blockPosition();
        driven = 0;
        return set();
    }

    private boolean passing(ServerLevel level, ServerPlayer player) {
        boolean passing = !player.onGround() || c.getTarget() != null || CompanionCrossing.ghast(level, c)
                || !player.blockPosition().equals(c.dragonBreath.meetingPoint(player, false));
        if (!passing) held = 0;
        return passing;
    }

    /** Waited in the rescue for about a jump's length; longer, and the rescue is put off. */
    private boolean hold() {
        if (++held <= HOLD) return true;
        held = 0;
        return waits();
    }

    /** The player come back: gone from where the bridge leads, within a bridge's length of him or of its start, and nearer to that than to the bank. */
    private boolean cameBack(ServerPlayer player) {
        double back = Math.min(player.distanceTo(c), Math.sqrt(player.distanceToSqr(bridgeFrom.getCenter())));
        return !player.blockPosition().closerThan(bridged, GONE) && back <= FAR && back + BACK < Math.sqrt(player.distanceToSqr(landing.getCenter()));
    }

    /** Told once; steps and digging go on as ever, only no column takes what he has. */
    private boolean shortOf(int blocks, long now) {
        noColumn = true;
        if (saidShort == 0 || blocks != saidShort && now - saidAt >= TELL_AGAIN) {
            c.autonomySay("На мост к тебе не хватает блоков: нужно ещё " + blocks + ".");
            saidShort = blocks; saidAt = now;
        }
        return false;
    }

    private boolean waits() {
        c.recovery.cancel();
        return true;
    }

    /** The bridge to a bank is over or interrupted: so is the rescue, no column from its end; the legs are the follow's and the fight's. */
    private boolean over() {
        walking = crossing = false;
        return waits();
    }

    /** Whether the follow keeps its «не могу пройти» back, a minute at the most: the bridge speaks for itself, short of blocks or not yet looked at. */
    boolean speaks(ServerLevel level) {
        if (!cutOff(level)) return false;
        if (lookedFrom != null && lookedShort == 0) return false;
        long now = level.getGameTime();
        if (mutedAt == 0 || now - mutedAt > 2 * TELL_AGAIN) mutedAt = now;
        return now - mutedAt < (lookedFrom != null ? TELL_AGAIN : LOOKING);
    }

    /** No block of the bridge is left ahead on this way. */
    private static boolean crossed(Path way) {
        for (int i = Math.max(0, way.getNextNodeIndex() - 1); i < way.getNodeCount(); i++)
            if (way.getNode(i) instanceof CompanionNodeEvaluator.Laid) return false;
        return true;
    }

    void begin(BlockPos to) {
        // The rescue that a ghast ended goes on with the same bridge; till it is laid again the ghast is not forgotten (driven).
        long off = c.level().getGameTime() - driven;
        resume = driven != 0 && off <= 2 * CompanionCrossing.BESIEGED && shore != null && c.blockPosition().closerThan(shore, FAR);
        if (resume && off > CompanionCrossing.BESIEGED && !told) besieged(to);
        tried = triedAside = outside = walking = crossing = noColumn = false; foe = null;
        held = 0;
        offBridge();
        var player = c.getOwnerPlayer();
        boolean gone = sought != null && (player == null || !player.blockPosition().closerThan(sought, GONE));
        if (gone || ready != null && !c.blockPosition().equals(readyFrom)) { sought = null; ready = null; above = false; }
        // A search from a column is of this spot: begun anew with the rescue.
        if (fromTop != null) { top = null; fromTop = null; sought = null; }
    }

    /**
     * Back from his bridge, a ghast about: no rescue takes his legs till none has been for a while, or it stays too long, and neither the follow nor
     * the bow walks him out on what he has laid. Till then he shoots it or hides from it, as where he leads (there the walk is below the fight, a rescue is above it).
     */
    boolean heldOff(ServerLevel level) {
        long now = level.getGameTime();
        if (driven == 0 || now - driven > CompanionCrossing.BESIEGED || shore == null || !c.blockPosition().closerThan(shore, 4)) return false;
        var player = c.getOwnerPlayer();
        // Gone elsewhere, and a way there on foot: nothing to wait for. With none he would be led out on the unfinished bridge, under the ghast.
        if (toPlayer != null && player != null && !player.blockPosition().closerThan(toPlayer, GONE) && now - asked >= 20) {
            asked = now;
            if (c.work.route.toCells(Set.of(player.blockPosition()), 1) != null) { driven = 0; return false; }
        }
        if (now - seen >= 10 && now - looked >= 10) { looked = now; if (about(level)) seen = now; }
        if (now - seen >= CompanionCrossing.QUIET) return false;
        barred = now;
        return true;
    }

    /** A ghast that keeps him from the bridge to his player is his to shoot while an arrow gets to it, however far off over the lava the player is (live 02.01: nineteen blocks, and he only waited). */
    boolean keptOffBy(net.minecraft.world.entity.LivingEntity one) {
        return one instanceof Ghast && c.distanceTo(one) <= CompanionArchery.FARTHEST && barred != 0 && c.level().getGameTime() - barred <= CompanionCrossing.BESIEGED && c.following && !c.work.isHunting()
                && c.getOwnerPlayer() != null && c.getOwnerPlayer().level() == c.level() && c.combat.fairTarget(one, true);
    }

    /** A ghast in sight, or the one that has shot him, heard from behind what he hides behind. */
    private boolean about(ServerLevel level) {
        if (c.waterBucket.shooters.latest() instanceof Ghast by) foe = by;
        return foe != null && foe.isAlive() && foe.level() == level && foe.distanceToSqr(c) <= CompanionCrossing.GHAST * CompanionCrossing.GHAST || CompanionCrossing.ghast(level, c);
    }

    private void besieged(BlockPos to) {
        told = true;
        boolean portal = c.work.course.sites.climb.leadsTo(to);
        c.work.course.say("Гаст не улетает и не даёт достелить мост " + (portal ? "к порталу." : "к товарищу."), "Гаст не даёт положить мост.");
    }

    boolean walking() { return walking; }

    /** Come out from under the ceiling for the climb: up from here, not a step towards the player, back under it. */
    boolean outside() { return outside; }

    /** This tick's share of the search or of the walk over the bridge; false when it has nothing to do with his legs. */
    boolean tick(ServerLevel level, BlockPos to) {
        var nav = (CompanionNavigation) c.getNavigation();
        if (walking) {
            if (shore != null && driven(level, to)) return true;
            if (!walking) return crossing && over();
            if (crossing) {
                if (c.onGround() && nav.getPath() != null && crossed(nav.getPath()) && !CompanionCrossing.overSea(level, c.blockPosition())) {
                    nav.stop();
                    bridged = null;
                    return over();
                }
                var player = c.getOwnerPlayer();
                // Running about over there the bridge goes on; come back, or gone to another world, he stops and it is decided anew.
                if (player == null || player.level() != level || cameBack((ServerPlayer) player)) {
                    nav.stop();
                    lookedFrom = c.blockPosition(); lookedShort = -1;
                    return over();
                }
            }
            int carried = CompanionLava.plugsCarried(c);
            if (!c.blockPosition().equals(at) || carried != left) { at = c.blockPosition(); left = carried; still = 0; }
            walking = !nav.isDone() && ++still < STILL;
            if (!walking) nav.stop();
            return walking || crossing && over();
        }
        // To a portal from each of the last blocks of the column, through the rock too: the column came up into the roof beside it, where no bridge is laid.
        boolean portal = c.work.course.sites.climb.leadsTo(to);
        if (portal && c.getBlockY() != height) tried = false;
        if (tried || !wanted(level, to, portal)) return false;
        CompanionSearch search = nav.cross(Set.of(to), portal);
        if (search != null && search.state() == CompanionSearch.State.RUNNING) return true;
        tried = true; height = c.getBlockY();
        Path way = search == null || !search.reached() ? null : search.from(c.position());
        int takes = way == null ? 0 : CompanionCrossing.take(level, way);
        dev.aicompanion.CompanionDiagnostics.event(c.diagnosticTrace(), "span_bridge", "entity", c.getUUID(), "from", c.blockPosition().toShortString(), "player", to.toShortString(), "blocks", takes, "carried", CompanionLava.plugsCarried(c));
        if (takes == 0 || takes > Math.min(FAR, CompanionLava.plugsCarried(c))) return false;
        c.workStatus(!portal ? "Кладу к тебе мост." : c.work.course.sites.portal() != null ? "Кладу мост к порталу." : "Кладу мост к крепости.");
        nav.moveTo(way, 1);
        // Gone on after a ghast from wherever he was: back is still where the bridge began.
        if (!resume || shore == null) shore = c.blockPosition();
        driven = 0;
        return set();
    }

    /** As CompanionCrossing.driven: a ghast in sight while he is on the bridge, back along it, and there the rescue ends ({@link #heldOff}); gone before that, on with it. True while he is driven off. */
    private boolean driven(ServerLevel level, BlockPos to) {
        var nav = (CompanionNavigation) c.getNavigation();
        long now = level.getGameTime();
        boolean bridge = CompanionCrossing.overSea(level, c.blockPosition());
        if (driven == 0) {
            if (!bridge && c.onGround()) shore = c.blockPosition();
            if (!bridge || now % 10 != 0 || !CompanionCrossing.ghast(level, c)) return false;
            driven = seen = now; told = false;
            toPlayer = c.work.course.sites.climb.leadsTo(to) ? null : to.immutable();
            nav.stop();
            c.work.course.say("Гаст, а я на мосту " + (c.work.course.sites.climb.leadsTo(to) ? "к порталу" : "к товарищу") + ", тут как в тире. Отхожу назад, пережду и потом дострою.", "Гаст! Отхожу с моста назад, пережду.");
        }
        if (now % 10 == 0 && about(level)) seen = now;
        if (c.onGround() && c.getBlockX() == shore.getX() && c.getBlockZ() == shore.getZ()) {
            walking = false;
            c.recovery.cancel();
            return true;
        }
        if (c.getTarget() instanceof Ghast) c.setTarget(null);
        if (now - seen >= CompanionCrossing.QUIET) {
            walking = tried = false; resume = true; driven = 0;
            nav.forget();
        } else if (now - driven > CompanionCrossing.BESIEGED) {
            walking = false; driven = 0;
            besieged(to);
            return false;
        } else if (nav.isDone()) {
            Path back = nav.search(Set.of(shore), 0);
            if (back != CompanionNavigation.BUSY && back != null) nav.moveTo(back, 1);
        }
        return true;
    }

    private boolean set() {
        walking = true; still = 0; at = c.blockPosition(); left = CompanionLava.plugsCarried(c);
        return true;
    }

    /** Before he climbs to the player: under a ceiling, to the nearest place with nothing over it up to the player's height; false when there is none or none is needed. */
    boolean aside(ServerLevel level, BlockPos to) {
        BlockPos feet = c.blockPosition();
        int high = to.getY() - feet.getY();
        if (triedAside || !c.buildWay() || high < 2 || high > HIGH || column(level, feet, to.getY() + 1) || CompanionLava.plugsCarried(c) < high) return false;
        Set<BlockPos> cells = new HashSet<>();
        for (BlockPos cell : BlockPos.betweenClosed(feet.offset(-ASIDE, -1, -ASIDE), feet.offset(ASIDE, 1, ASIDE)))
            // Not the very next cell: the walk of one step counted as done before he had left the floor over him.
            if (Math.max(Math.abs(cell.getX() - feet.getX()), Math.abs(cell.getZ() - feet.getZ())) >= 2
                    && !CompanionBridge.missing(level, cell.below()) && column(level, cell, to.getY() + 1)) cells.add(cell.immutable());
        int busy = c.work.route.busyAnswers();
        Path way = cells.isEmpty() ? null : c.work.route.toCells(cells);
        if (way == null && c.work.route.busyAnswers() != busy) return true;
        triedAside = true;
        dev.aicompanion.CompanionDiagnostics.event(c.diagnosticTrace(), "span_aside", "entity", c.getUUID(), "from", feet.toShortString(), "player", to.toShortString(), "places", cells.size(), "way", way == null ? "none" : way.getTarget().toShortString());
        if (way == null) return false;
        c.work.route.walk(way);
        outside = true;
        shore = null;
        return set();
    }

    /**
     * A step from under the open sky to under the very floor the player stands on, where a column would end at the ceiling: he builds it
     * here instead. Only with the way from here his to make (the switches, blocks a bridge takes); any other overhang is walked under as before.
     */
    boolean shuts(ServerLevel level, BlockPos feet, BlockPos aside, BlockPos to) {
        int high = to.getY() - feet.getY();
        if (high < 2 || high > HIGH || Math.max(Math.abs(to.getX() - aside.getX()), Math.abs(to.getZ() - aside.getZ())) > FAR
                || !c.buildWay() || !c.lavaBridgeOn || !column(level, feet, to.getY() + 1)
                // Both kinds: andesite or tuff goes into a bridge and into no column, planks into a column and into no bridge.
                || CompanionLava.plugsCarried(c) < high || c.recovery.blocksCarried() < high) return false;
        // The player's floor, unbroken from over that step to under his feet: a tree's crown or a ledge of the rock beside is not it.
        for (BlockPos cell = aside.atY(to.getY() - 1); ; cell = cell.offset(Integer.signum(to.getX() - cell.getX()), 0, Integer.signum(to.getZ() - cell.getZ()))) {
            if (hollow(level, cell)) return false;
            if (cell.getX() == to.getX() && cell.getZ() == to.getZ()) return true;
        }
    }

    /** A column of his can go up from this cell to that height: no liquid and nothing to bump into; grass gives way to his block, a flower, a torch or a hanging vine takes none. */
    private static boolean column(ServerLevel level, BlockPos feet, int top) {
        for (BlockPos cell = feet; cell.getY() <= top; cell = cell.above())
            if (!hollow(level, cell) || !level.getBlockState(cell).canBeReplaced() || !level.getFluidState(cell).isEmpty()) return false;
        return true;
    }

    private static boolean hollow(ServerLevel level, BlockPos cell) { return level.getBlockState(cell).getCollisionShape(level, cell).isEmpty(); }

    private boolean wanted(ServerLevel level, BlockPos to, boolean portal) {
        BlockPos feet = c.blockPosition();
        int up = to.getY() - feet.getY(), across = Math.max(Math.abs(to.getX() - feet.getX()), Math.abs(to.getZ() - feet.getZ()));
        // The player has a floor under him: one who flies gets no bridge into the air.
        if (!c.lavaBridgeOn || !c.buildWay() || c.getTarget() != null || up > (portal ? LAST : 1) || up < -BELOW || across < NEAR || across > FAR
                || CompanionBridge.missing(level, to.below()) || !portal && !resume && !edge(level, feet)) return false;
        if (!CompanionCrossing.ghast(level, c)) return true;
        barred = level.getGameTime();
        return false;
    }

    /** A drop or lava right beside him: no wall to dig through and no ledge to step off. */
    private static boolean edge(ServerLevel level, BlockPos feet) {
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos cell = feet.relative(side);
            if (!CompanionBridge.missing(level, cell) || !CompanionBridge.missing(level, cell.above())) continue;
            int deep = 0;
            while (deep < DROP && CompanionBridge.missing(level, cell.below(deep + 1)) && level.getFluidState(cell.below(deep + 1)).isEmpty()) deep++;
            if (deep == DROP || level.getFluidState(cell.below(deep + 1)).is(net.minecraft.tags.FluidTags.LAVA)) return true;
        }
        return false;
    }
}
