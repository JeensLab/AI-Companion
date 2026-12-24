package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.NetherPortalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;

/**
 * After the player through a portal, on foot and never by teleport: when he leaves this world by a Nether or an End portal, a companion
 * who follows him walks to that portal and steps in, and the game takes him over as any mob. A player's order in hand goes first, «стой»
 * holds; what he says is sent to the player, who is no longer near enough to hear him. Not saved: a world closed on the way leaves him
 * where he stood, for /companion summon. The portal he came by is no part of it: the game sets him beside the player's way out, but for
 * the End's exit, which takes the player to his bed and anyone else to the world's spawn point: he says so as he sets off.
 * «Зайди в портал» sends him the same way into the nearest Nether portal, with the player staying where he is.
 */
final class CompanionPortals {
    /** The player's last cell here, and how far from it the portal he took may be: the End portal takes him a little above its plane. */
    private static final int PORTAL_SEEN_WITHIN = 3;
    /** Farther off he stays; the walk is given this long, then he stays and says so. */
    private static final int WALKS_FROM = 64, PATIENCE_TICKS = 20 * 60, RETRY_TICKS = 20;
    /** From this close to the place before the portal he walks straight in, past the end of any route: a portal is no place a route stands on. */
    private static final double STEP_IN_FROM = 2.5, BEFORE_THE_PLANE = 1.5;
    /** Higher over his feet than he jumps, the place is walked to: a stronghold's ring hangs two blocks over the floor, its steps on one side. */
    private static final double JUMPS_UP = 1.25;
    /** An End portal this near at «зайди в портал» with no Nether portal about: the order is answered about the End. */
    private static final int END_NEAR = 12;

    private final CompanionEntity c;
    private BlockPos playerSeen, portal, entry, lastHere;
    private long giveUpAt, retryAt;
    /** Round an End portal: the cells he can stand in beside it, each with the block of it he steps into from there. None for a Nether portal. */
    private Map<BlockPos, BlockPos> rim = Map.of();
    /** Which cell of the rim his way comes to is still to be asked. */
    private boolean choosing;
    /** Sent by the player's order: the walk goes on with the player still here. */
    private boolean ordered;

    CompanionPortals(CompanionEntity c) { this.c = c; }

    boolean walking() { return portal != null; }

    /** The cell before the portal, where the walk goes: route recovery digs out of a pit towards it. */
    BlockPos entryCell() { return entry; }

    /** Any later order of the player ends the walk. */
    void stop() { portal = null; ordered = false; }

    /** The player went through this portal while he was led to it (CompanionPortalBuild): the walk after him is decided next tick. */
    void playerWentThrough(BlockPos portal) { playerSeen = portal; }

    /** The player's last cell in this world, seen every tick, kept after he left it (CompanionPortalBuild asks where he left from). */
    BlockPos lastHere() { return lastHere; }

    /** The player's order: the nearest Nether portal, whoever lit it. What he works on ends here, as on «иди за мной». */
    CompanionActionResult enter(ServerLevel level) {
        BlockPos found = litNear(level, c.blockPosition(), WALKS_FROM);
        // An order into the Nether is an errand he comes back from; from the End there is no way back while the dragon lives.
        if (found == null) return CompanionActionResult.failed(level.dimension() != net.minecraft.world.level.Level.END && CompanionEndPortal.openNear(level, c.blockPosition(), END_NEAR)
                ? "В Край первым не пойду: оттуда не вернуться, пока жив дракон. Иди — я за тобой." : "Рядом нет портала в Незер.");
        c.setFollowing(true);
        goTo(level, found);
        return CompanionActionResult.ok("Иду к порталу.");
    }

    /** The foot of the nearest lit Nether portal within the radius of the place, or null: the portal he can walk to and be taken by. */
    static BlockPos litNear(ServerLevel level, BlockPos from, int radius) {
        var found = level.getPoiManager().findClosest(type -> type.is(PoiTypes.NETHER_PORTAL),
                pos -> level.hasChunkAt(pos) && level.getBlockState(pos).is(Blocks.NETHER_PORTAL), from, radius, PoiManager.Occupancy.ANY);
        return found.isEmpty() ? null : foot(level, found.get());
    }

    static BlockPos litNear(ServerLevel level, BlockPos from) { return litNear(level, from, WALKS_FROM); }

    /** The walk to this portal on an order, with the player staying where he is; the errand's work drives it (CompanionErrand). */
    void goTo(ServerLevel level, BlockPos foot) {
        walkTo(level, foot);
        ordered = true;
    }

    private void walkTo(ServerLevel level, BlockPos taken) {
        // Fresh from a crossing the game keeps him from the portal for as long as he stands in it; a walk into one is no bounce.
        c.setPortalCooldown(0);
        portal = taken;
        rim = level.getBlockState(taken).is(Blocks.END_PORTAL) ? rim(level, taken) : Map.of();
        choosing = !rim.isEmpty();
        if (choosing) stepFrom(rim.keySet().stream().min(Comparator.comparingDouble(cell -> cell.distSqr(taken))).orElseThrow());
        else entry = entry(level, taken);
        giveUpAt = level.getGameTime() + PATIENCE_TICKS;
        retryAt = 0;
    }

    void tick(ServerLevel level) {
        ServerPlayer owner = c.ownerId == null ? null : level.getServer().getPlayerList().getPlayer(c.ownerId);
        // Through the End's exit for the first time he watches the credits: out of the world, though his player still says he is in it.
        boolean playerHere = owner != null && owner.level() == level && !owner.wonGame;
        if (owner == null || playerHere) {
            playerSeen = owner == null ? null : owner.blockPosition();
            if (owner != null) lastHere = owner.blockPosition();
            if (owner == null || !ordered) stop();
        }
        if (portal != null) {
            // An empty world stops ticking its entities after fifteen seconds; his leased chunks do not count as a player there.
            level.resetEmptyTime();
            // Digging out of a pit (CompanionRecovery) is no failed walk: the clock waits for it, which is bounded itself.
            if (c.recovery.active()) giveUpAt++;
            if (level.getGameTime() >= giveUpAt || !isPortal(level.getBlockState(portal))) giveUp(owner);
            return;
        }
        if (playerHere || owner == null || playerSeen == null) return;
        BlockPos taken = portalNear(level, playerSeen);
        playerSeen = null;
        // Dead, or sent by a command: there is no way to walk after him.
        if (taken == null) return;
        if (c.busyForOrders()) {
            // The promise holds only while his chunks and this world are kept (CompanionChunks).
            // A mine holds its own chunks, and a forced chunk keeps the world awake whatever the switch says.
            tell(owner, (CompanionErrand.holdsChunks(c, level) || CompanionChunkTicket.holds(c) ? "Закончу начатое и останусь здесь."
                    : "«Работа вдали от игрока» выключена: без тебя я здесь остановлюсь, и начатое может прерваться.") + " Позови через /companion summon.");
            return;
        }
        if (c.autonomy.staysAtWork() || !c.following && !c.protecting) return;
        if (c.blockPosition().distSqr(taken) > WALKS_FROM * WALKS_FROM) { tell(owner, "Я слишком далеко от портала. Позови через /companion summon."); return; }
        // As on «иди за мной»: what he did here stays here, a long goal waits for «продолжай».
        c.goals().playerOrder("follow"); c.autonomy().playerOrder("follow"); CompanionAgenda.playerOrder(owner, c, "follow");
        walkTo(level, taken);
        tell(owner, "Иду за тобой через портал." + (comesOutElsewhere(level, owner)
                ? " Но выйду на точке появления мира, а не рядом с тобой: позови через /companion summon." : ""));
    }

    /** Out of the End, with the player's bed (or anchor) far from the world's spawn point or in another world. */
    private static boolean comesOutElsewhere(ServerLevel level, ServerPlayer owner) {
        BlockPos bed = owner.getRespawnPosition();
        return level.dimension() == Level.END && bed != null && (owner.getRespawnDimension() != Level.OVERWORLD
                || !bed.closerThan(level.getServer().overworld().getSharedSpawnPos(), WALKS_FROM));
    }

    private void giveUp(ServerPlayer owner) {
        tell(owner, ordered ? "Не смог дойти до портала." : "Не смог дойти до портала. Позови через /companion summon.");
        stop();
    }

    private void tell(ServerPlayer owner, String text) { owner.sendSystemMessage(Component.literal(c.getName().getString() + ": " + text)); }

    private static boolean isPortal(BlockState state) { return state.is(Blocks.NETHER_PORTAL) || state.is(Blocks.END_PORTAL); }

    /** The nearest portal block round the place, at the foot of its column: the cell he can step into. */
    private static BlockPos portalNear(ServerLevel level, BlockPos seen) {
        BlockPos best = null;
        double distance = Double.MAX_VALUE;
        for (BlockPos pos : BlockPos.betweenClosed(seen.offset(-PORTAL_SEEN_WITHIN, -PORTAL_SEEN_WITHIN, -PORTAL_SEEN_WITHIN), seen.offset(PORTAL_SEEN_WITHIN, PORTAL_SEEN_WITHIN, PORTAL_SEEN_WITHIN))) {
            if (!level.hasChunkAt(pos) || !isPortal(level.getBlockState(pos)) || pos.distSqr(seen) >= distance) continue;
            distance = pos.distSqr(seen);
            best = pos.immutable();
        }
        return best == null ? null : foot(level, best);
    }

    private static BlockPos foot(ServerLevel level, BlockPos pos) {
        BlockPos foot = pos;
        while (level.getBlockState(foot.below()).is(Blocks.NETHER_PORTAL)) foot = foot.below();
        return foot;
    }

    /**
     * An End portal lies flat, one taking all who step in anywhere, and is a wall to his routes: he comes to its rim, on the ground beside it or on
     * the frame. Not every side can be come to (a stronghold's ring has steps on one), so his way chooses, not the straight distance.
     */
    private Map<BlockPos, BlockPos> rim(ServerLevel level, BlockPos taken) {
        Map<BlockPos, BlockPos> cells = new HashMap<>();
        for (BlockPos pos : BlockPos.betweenClosed(taken.offset(-PORTAL_SEEN_WITHIN, 0, -PORTAL_SEEN_WITHIN), taken.offset(PORTAL_SEEN_WITHIN, 0, PORTAL_SEEN_WITHIN))) {
            if (!level.hasChunkAt(pos) || !level.getBlockState(pos).is(Blocks.END_PORTAL)) continue;
            for (Direction side : Direction.Plane.HORIZONTAL) {
                BlockPos beside = pos.relative(side);
                if (level.getBlockState(beside).is(Blocks.END_PORTAL)) continue;
                BlockPos stand = CompanionMiningNavigation.standable(c, beside) ? beside : beside.above();
                if (CompanionMiningNavigation.standable(c, stand)) cells.put(stand, pos.immutable());
            }
        }
        return cells;
    }

    private void stepFrom(BlockPos cell) { entry = cell; portal = rim.get(cell); }

    /** A Nether portal is entered from before or behind its plane, not past the end of its frame; an End portal with no rim to stand on, from anywhere. */
    private BlockPos entry(ServerLevel level, BlockPos taken) {
        BlockState state = level.getBlockState(taken);
        if (!state.is(Blocks.NETHER_PORTAL)) return taken;
        Direction front = state.getValue(NetherPortalBlock.AXIS) == Direction.Axis.X ? Direction.NORTH : Direction.EAST;
        BlockPos one = taken.relative(front), other = taken.relative(front.getOpposite());
        boolean oneFree = CompanionMiningNavigation.standable(c, one), otherFree = CompanionMiningNavigation.standable(c, other);
        if (oneFree != otherFree) return oneFree ? one : other;
        return c.blockPosition().distSqr(one) <= c.blockPosition().distSqr(other) ? one : other;
    }

    void walk() {
        // The selector checks canContinueToUse every other tick only: on the tick between, a stopped walk still comes here.
        if (portal == null) return;
        Vec3 inside = Vec3.atBottomCenterOf(portal), before = Vec3.atBottomCenterOf(entry), here = c.position();
        double near = entry.equals(portal) ? STEP_IN_FROM : BEFORE_THE_PLANE;
        if (Math.hypot(before.x - here.x, before.z - here.z) <= near && before.y - here.y <= JUMPS_UP && here.y - before.y <= STEP_IN_FROM) {
            c.getNavigation().stop();
            c.getMoveControl().setWantedPosition(inside.x, inside.y, inside.z, 1D);
            if (c.horizontalCollision && c.onGround()) c.getJumpControl().jump();
            return;
        }
        if (c.level().getGameTime() < retryAt || !c.onGround() && !c.isInWater()) return;
        if (choosing) {
            CompanionRoute.Reach way = c.work.route.cells(rim.keySet(), 0);
            if (way.busy()) return;
            choosing = false;
            // None from here (too far off yet): towards the player's side of it, and asked again where that walk ends.
            if (way.found()) stepFrom(way.path().getTarget());
        }
        if (c.work.route.follow(entry, 1.5, true) != CompanionTravel.Step.WALKING) {
            c.travel().reset();
            retryAt = c.level().getGameTime() + RETRY_TICKS;
            choosing = !rim.isEmpty();
        }
    }

    /** Above following, which has no player to go to here; a fight or a rescue comes first and the walk goes on after it. */
    static final class FollowThroughPortalGoal extends Goal {
        final CompanionEntity c;
        FollowThroughPortalGoal(CompanionEntity c) { this.c = c; setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP)); }
        @Override public boolean canUse() { return c.portals.walking() && c.inventoryViewers == 0 && !c.work.leadsPortalWalk(); }
        @Override public boolean canContinueToUse() { return canUse(); }
        @Override public boolean requiresUpdateEveryTick() { return true; }
        @Override public void tick() { c.portals.walk(); }
        @Override public void stop() { c.travel().reset(); c.getNavigation().stop(); }
    }
}
