package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;

import java.util.ArrayDeque;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.Set;

/** Walk to the player's room through a real doorway, then close that door after clearing it. */
final class CompanionRoomEntry {
    private static final int HORIZONTAL_LIMIT = 16;
    private static final int VERTICAL_LIMIT = 4;
    private static final int CELL_LIMIT = 384;
    static final int LIMIT_SECONDS = 20;

    private final CompanionWork work;
    private final Room room;
    private BlockPos doorway;
    private boolean needsDoor;
    /** He comes in on his own (ShelterGoal.comeInForTheNight), not by «заходи»: nothing of it is reported, and not getting in he follows on. */
    private final boolean byHimself;

    private CompanionRoomEntry(CompanionWork work, Room room) {
        this.work = work;
        this.room = room;
        byHimself = work.owner.roomShelter.starting;
        needsDoor = !room.cells().contains(work.owner.blockPosition());
    }

    /** «Заходи»: the room the player stands in, or an honest refusal; the walk itself is the come order's. Null when it begins. */
    static CompanionActionResult begin(CompanionWork work, ServerLevel level) {
        if (!work.owner.roomShelter.enabled) return CompanionActionResult.blocked("Понимание помещений выключено в настройках.");
        work.roomEntry = find(work, level, work.owner.getOwnerPlayer());
        if (work.roomEntry == null) return CompanionActionResult.failed("Не вижу, в какое помещение к тебе зайти.");
        work.job = CompanionWork.Job.COME;
        work.phase = CompanionWork.Phase.RETURN;
        return null;
    }

    /**
     * While he walks in or waits inside, a monster out of the room is no target: going for it would leave the walk and the
     * shelter. One in the room or in its doorway, with him and the player, is fought.
     */
    static boolean keepsFrom(CompanionEntity companion, LivingEntity target) {
        Room room = companion.work.roomEntry != null ? companion.work.roomEntry.room
                : companion.roomShelter.holding() ? companion.roomShelter.room : null;
        return room != null && !room.includingDoorway(target.blockPosition());
    }

    static CompanionRoomEntry find(CompanionWork work, ServerLevel level, ServerPlayer player) {
        if (player == null) return null;
        Room room = Room.find(level, player.blockPosition());
        return room == null ? null : new CompanionRoomEntry(work, room);
    }

    void tick(ServerLevel level) {
        CompanionEntity companion = work.owner;
        var nav = (CompanionNavigation) companion.getNavigation();
        ServerPlayer player = companion.getOwnerPlayer();
        if (level.getGameTime() > work.deadline) {
            finish(CompanionActionResult.timeout("Не успел зайти и закрыть дверь."));
            return;
        }
        if (!companion.roomShelter.enabled) {
            finish(CompanionActionResult.blocked("Понимание помещений выключено в настройках."));
            return;
        }
        if (player == null || !room.cells().contains(player.blockPosition())) {
            finish(CompanionActionResult.failed("Ты уже вышел из комнаты. Позови меня ещё раз."));
            return;
        }

        boolean inside = room.cells().contains(companion.blockPosition());
        if (inside && needsDoor) {
            if (doorway == null) {
                finish(CompanionActionResult.failed("Не смог войти через дверь."));
                return;
            }
            AABB opening = new AABB(doorway).expandTowards(0, 1, 0);
            if (!opening.intersects(companion.getBoundingBox()) && !opening.intersects(player.getBoundingBox())) {
                if (!close(level, companion, doorway)) {
                    finish(CompanionActionResult.failed("Я внутри, но не могу закрыть эту дверь."));
                    return;
                }
                needsDoor = false;
            }
        }
        if (inside && !needsDoor && companion.distanceToSqr(player) <= 4 && companion.hasLineOfSight(player)) {
            finish(CompanionActionResult.ok(doorway == null ? "Я рядом, внутри. Подожду здесь." : "Я внутри. Дверь закрыл. Подожду здесь."));
            companion.roomShelter.stay(room, byHimself);
            return;
        }

        companion.movementIntent(player.blockPosition());
        if (!nav.isDone()) {
            // The unmodified door goal opens closed wooden doors along the route.
            // Record only a doorway he actually reaches, so a recompute cannot close a different one.
            if (needsDoor && !inside) {
                BlockPos next = entrance(level, nav.getPath());
                if (next != null && new AABB(next).intersects(companion.getBoundingBox())) doorway = next;
            }
            return;
        }

        if (!companion.onGround() && !companion.isInWater()) return;

        Set<BlockPos> targets = new HashSet<>();
        targets.add(player.blockPosition());
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos nearby = player.blockPosition().relative(side);
            if (room.cells().contains(nearby)) targets.add(nearby);
        }
        Path route = nav.search(targets, 0);
        if (route == CompanionNavigation.BUSY) return;
        if (route == null || !route.canReach() || !targets.contains(route.getEndNode().asBlockPos())
                || needsDoor && !inside && entrance(level, route) == null || !nav.moveTo(route, 1.15)) {
            finish(CompanionActionResult.failed("Не нашёл проходимую дверь в твою комнату."));
        }
    }

    private void finish(CompanionActionResult result) {
        if (byHimself) work.owner.finishFollowing(); else work.finish(result);
    }

    private BlockPos entrance(ServerLevel level, Path path) {
        for (int i = 0; i + 1 < path.getNodeCount(); i++) {
            BlockPos at = path.getNode(i).asBlockPos();
            if (room.doors().contains(at) && room.cells().contains(path.getNode(i + 1).asBlockPos())
                    && byHand(level.getBlockState(at))) return at;
        }
        return null;
    }

    private static boolean byHand(BlockState state) {
        return DoorBlock.isWoodenDoor(state)
                && state.getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER && !state.getValue(DoorBlock.POWERED);
    }

    private static boolean close(ServerLevel level, CompanionEntity companion, BlockPos at) {
        BlockState state = level.getBlockState(at);
        if (!byHand(state)) return false;
        if (state.getValue(DoorBlock.OPEN)) {
            ((DoorBlock) state.getBlock()).setOpen(companion, level, state, at, false);
            companion.swing(InteractionHand.MAIN_HAND);
        }
        return !level.getBlockState(at).getValue(DoorBlock.OPEN);
    }

    /**
     * Hold the movement flags while the player is still taking shelter. Emergency goals can still take the flags, and a step out of the
     * player's way (CompanionMakeRoom, of the same priority) is let through.
     */
    static final class ShelterGoal extends Goal {
        private final CompanionEntity companion;
        private Room room;
        /** The player's switch «Понимание помещений»; not saved, the settings set it again. */
        boolean enabled = true;

        ShelterGoal(CompanionEntity companion) {
            this.companion = companion;
            setFlags(EnumSet.of(Flag.MOVE, Flag.JUMP));
        }

        /** Between two tries of his own to come in, and between two looks at a place that is no room. */
        private static final int NEXT_TRY = 600, NEXT_LOOK = 100;
        private boolean starting, byHimself;
        private long nextTry;

        private void stay(Room room, boolean byHimself) { this.room = room; this.byHimself = byHimself; if (byHimself) nextTry = 0; }

        /** He is on his way in without a word from the player: not an order, so any order takes over from it. */
        boolean comingIn() { return starting || companion.work.roomEntry != null && companion.work.roomEntry.byHimself; }

        /** He waits inside because he was told to, not because he came in for the night: then the player's bed time does not move him. */
        boolean holdingByOrder() { return holding() && !byHimself; }

        /**
         * The player shut himself in for the night and he, free and following, is left behind the wall: the follow goal is content with
         * eight blocks, whatever stands between. He comes in as by «заходи» and shuts the door. Called every tick, looks once in two seconds.
         */
        void comeInForTheNight(ServerLevel level) {
            if (!enabled || companion.tickCount % 40 != 0 || !level.isNight() || level.getGameTime() < nextTry || holding()) return;
            ServerPlayer player = companion.getOwnerPlayer();
            if (player == null || !player.isAlive() || player.isSpectator() || player.level() != level || companion.isProtecting() || companion.autonomy.staysAtWork()
                    || !companion.sleep.freeBeside(player) || companion.hasLineOfSight(player)) return;
            nextTry = level.getGameTime() + NEXT_LOOK;
            Room found = Room.find(level, player.blockPosition());
            if (found == null || found.includingDoorway(companion.blockPosition())) return;
            nextTry = level.getGameTime() + NEXT_TRY;
            starting = true;
            companion.startWork("enter_room", "", 1);
            starting = false;
        }

        void leave() { room = null; }

        boolean holding() {
            if (room == null) return false;
            ServerPlayer player = companion.getOwnerPlayer();
            if (!enabled || player == null || !player.isAlive()
                    || !room.includingDoorway(player.blockPosition()) || !room.includingDoorway(companion.blockPosition())) leave();
            return room != null;
        }

        /** A monster in the room is fought first (keepsFrom): the shelter gives the legs back until it is gone. */
        @Override public boolean canUse() {
            return holding() && !companion.makeRoom.pending() && (companion.getTarget() == null || !companion.getTarget().isAlive());
        }

        @Override public void start() { companion.getNavigation().stop(); }
    }

    /** Flood walkable cells from the player with both open and closed doorways treated as walls. */
    private record Room(Set<BlockPos> cells, Set<BlockPos> doors) {
        boolean includingDoorway(BlockPos at) {
            BlockPos below = at.below();
            return cells.contains(at) || cells.contains(below) || doors.contains(at) || doors.contains(below);
        }

        static Room find(ServerLevel level, BlockPos origin) {
            if (!standing(level, origin) || !covered(level, origin)) return null;
            Set<BlockPos> cells = new HashSet<>(), doors = new HashSet<>();
            var pending = new ArrayDeque<BlockPos>();
            cells.add(origin);
            pending.add(origin);
            while (!pending.isEmpty()) {
                BlockPos at = pending.removeFirst();
                for (Direction side : Direction.Plane.HORIZONTAL) {
                    BlockPos adjacent = at.relative(side);
                    if (!level.hasChunkAt(adjacent)) return null;
                    for (int step = -1; step <= 1; step++) {
                        BlockPos next = adjacent.above(step);
                        BlockState floor = level.getBlockState(next.below());
                        if (floor.getBlock() instanceof DoorBlock) continue;
                        BlockState state = level.getBlockState(next);
                        if (state.getBlock() instanceof DoorBlock && state.getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER) {
                            doors.add(next);
                            continue;
                        }
                        if (step < 0 && !clear(level, adjacent.above()) || step > 0 && !clear(level, at.above(2))) continue;
                        if (!standing(level, next) || !cells.add(next)) continue;
                        if (Math.abs(next.getX() - origin.getX()) > HORIZONTAL_LIMIT
                                || Math.abs(next.getZ() - origin.getZ()) > HORIZONTAL_LIMIT
                                || Math.abs(next.getY() - origin.getY()) > VERTICAL_LIMIT || cells.size() > CELL_LIMIT) return null;
                        pending.add(next);
                    }
                }
            }
            return doors.isEmpty() ? null : new Room(cells, doors);
        }

        private static boolean standing(ServerLevel level, BlockPos at) {
            return clear(level, at) && clear(level, at.above())
                    && level.getBlockState(at.below()).isFaceSturdy(level, at.below(), Direction.UP);
        }

        private static boolean clear(ServerLevel level, BlockPos at) {
            BlockState state = level.getBlockState(at);
            return !(state.getBlock() instanceof DoorBlock) && state.getFluidState().isEmpty()
                    && state.getCollisionShape(level, at).isEmpty();
        }

        private static boolean covered(ServerLevel level, BlockPos at) {
            for (int above = 2; above <= 8; above++) {
                BlockPos ceiling = at.above(above);
                if (!level.getBlockState(ceiling).getCollisionShape(level, ceiling).isEmpty()) return true;
            }
            return false;
        }
    }
}
