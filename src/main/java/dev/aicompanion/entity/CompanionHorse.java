package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.animal.horse.Horse;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

final class CompanionHorse {
    public static final String TAME = "tame_horse", RIDE = "ride_horse", DISMOUNT = "dismount_horse";
    private static final double MOUNT_REACH = 2.5;
    private static final int WORK_TICKS = 20 * 90;
    private static final int ATTEMPT_TICKS = 40;
    private static final int RETRY_ROUTE_TICKS = 60;
    private static final int STALLED_RIDE_TICKS = 240;
    private final CompanionWork work;
    private final CompanionEntity owner;
    private final CompanionHorseRoute mountedRoute;
    private final Set<UUID> skipped = new HashSet<>();
    private Horse target;
    private BlockPos searchOrigin;
    private Vec3 rideProgress;
    private long rideProgressAt;
    private long deadline, nextAttempt, nextRoute;
    private boolean taming, riding, enabled = true;
    private int radius = CompanionPet.DEFAULT_SEARCH_RADIUS;

    CompanionHorse(CompanionWork work) {
        this.work = work;
        owner = work.owner;
        mountedRoute = new CompanionHorseRoute(owner);
    }

    void setEnabled(boolean enabled) {
        this.enabled = enabled;
        if (!enabled) {
            dismount();
            if (target != null) work.finish(false, "Поручение о лошади остановил. Настройка выключена.");
        }
    }

    void setSearchRadius(int radius) {
        this.radius = Math.clamp(radius, CompanionPet.MIN_SEARCH_RADIUS, CompanionPet.MAX_SEARCH_RADIUS);
    }

    private CompanionHorseBonds bonds(ServerLevel level) { return CompanionHorseBonds.get(level.getServer()); }

    CompanionActionResult begin(ServerLevel level, String action, int count, String item) {
        if (count != 1 || item != null && !item.isEmpty() && !item.equals("resources"))
            return CompanionActionResult.failed("Не понял поручение о лошади.");
        if (!enabled) return CompanionActionResult.failed("«Своя лошадь» выключена в настройках.");
        if (owner.getOwnerId() == null) return CompanionActionResult.failed("Не могу запомнить, чья это лошадь.");
        taming = TAME.equals(action);
        searchOrigin = owner.blockPosition();
        var data = bonds(level);
        var bond = data.horse(owner.getOwnerId());
        if (taming) {
            if (bond != null) return CompanionActionResult.ok("У меня уже есть своя лошадь.");
            target = nearest(level);
            if (target == null) return CompanionActionResult.failed("Рядом не вижу дикой лошади. Поищем на открытой равнине.");
        } else {
            if (bond == null) return CompanionActionResult.failed("У меня пока нет своей лошади. Попроси меня её приручить.");
            target = data.loaded(level, owner.getOwnerId());
            if (target == null) return CompanionActionResult.failed(data.location(level.getServer(), owner.getOwnerId()));
        }
        deadline = level.getGameTime() + WORK_TICKS;
        owner.workStatus(taming ? "Иду приручать дикую лошадь." : "Иду к своей лошади.");
        return null;
    }

    boolean mounting(Horse horse) { return target == horse && work.job == CompanionWork.Job.HORSE; }
    boolean keepsSeat() { return owner.getVehicle() instanceof Horse horse && mounting(horse); }
    boolean isRiding() { return riding && owner.getVehicle() instanceof Horse; }

    private boolean wild(Horse horse) {
        return horse.isAlive() && !horse.isBaby() && !horse.isTamed() && horse.getOwnerUUID() == null
                && !horse.isLeashed() && (!horse.isVehicle() || horse.getFirstPassenger() == owner);
    }

    private Horse nearest(ServerLevel level) {
        return level.getEntitiesOfClass(Horse.class, new AABB(searchOrigin).inflate(radius),
                        horse -> wild(horse) && !skipped.contains(horse.getUUID())
                                && horse.distanceToSqr(searchOrigin.getCenter()) <= radius * radius)
                .stream().min(Comparator.comparingDouble(owner::distanceToSqr)).orElse(null);
    }

    void tick(ServerLevel level) {
        if (target == null || owner.getOwnerPlayer() == null || level.getGameTime() >= deadline) {
            work.finish(false, "Не успел выполнить поручение о лошади.");
            return;
        }
        if (!target.isAlive() || target.isRemoved() || target.level() != level
                || !taming && bonds(level).loaded(level, owner.getOwnerId()) != target
                || taming && !wild(target) || target.isVehicle() && target.getFirstPassenger() != owner) {
            nextHorse(level, "К лошади сейчас не подойти.");
            return;
        }
        if (owner.getVehicle() == target) {
            tryTame(level);
            return;
        }
        var feet = target.blockPosition();
        if (target.getBoundingBox().distanceToSqr(owner.getEyePosition()) > MOUNT_REACH * MOUNT_REACH
                || !owner.hasLineOfSight(target)) {
            if (!feet.equals(work.target)) {
                work.resetTarget();
                work.target = feet;
            }
            owner.movementIntent(feet);
            if (owner.onGround() && !work.approachPet(level, target, 2.25)) nextHorse(level, "До лошади не добрался.");
            return;
        }
        owner.getNavigation().stop();
        if (owner.justGotOut()) return;
        if (target.isInWaterOrBubble() || !target.onGround()) return;
        if (!mountedRoute.roomForRider(level, target.getPassengerRidingPosition(owner))) {
            nextHorse(level, "Над лошадью мало места, чтобы сесть верхом.");
            return;
        }
        if (!taming && !saddle()) { work.finish(false, "Нужно седло. Положи его мне в сумку, и я смогу поехать."); return; }
        if (!owner.startRiding(target)) { nextHorse(level, "Не получается сесть на лошадь."); return; }
        work.resetTarget();
        if (taming) {
            nextAttempt = level.getGameTime() + ATTEMPT_TICKS;
            owner.workStatus("Сел верхом. Даю лошади привыкнуть.");
            var run = DefaultRandomPos.getPos(target, 4, 2);
            if (run != null) {
                var path = target.getNavigation().createPath(BlockPos.containing(run), 0);
                if (safe(level, target, path)) target.getNavigation().moveTo(path, 0.85);
            }
        } else {
            target.setOwnerUUID(owner.getUUID());
            riding = true;
            mountedRoute.reset();
            nextRoute = 0;
            rideProgress = null;
            work.finish(true, "Сел на свою лошадь. Поеду за тобой.");
        }
    }

    private boolean saddle() {
        if (target.isSaddled()) return true;
        if (!target.isSaddleable()) return false;
        var saddle = work.items.takeCarried(Items.SADDLE, 1);
        if (saddle.isEmpty()) return false;
        target.equipSaddle(saddle, SoundSource.NEUTRAL);
        return target.isSaddled();
    }

    private void tryTame(ServerLevel level) {
        if (level.getGameTime() < nextAttempt) return;
        target.getNavigation().stop();
        owner.stopRiding();
        if (target.getRandom().nextInt(target.getMaxTemper()) < target.getTemper()
                && bonds(level).claim(level, owner, target)) {
            owner.observeEvent("horse", "Приручил дикую лошадь.");
            work.finish(true, "Получилось! Теперь у меня своя лошадь.");
            return;
        }
        target.modifyTemper(5);
        target.makeMad();
        level.broadcastEntityEvent(target, (byte) 6);
        owner.workStatus("Лошадь сбросила меня. Попробую ещё раз.");
    }

    private void nextHorse(ServerLevel level, String reason) {
        if (!taming) { work.finish(false, reason); return; }
        if (owner.getVehicle() == target) dismount();
        if (target != null) skipped.add(target.getUUID());
        work.resetTarget();
        target = nearest(level);
        if (target == null) work.finish(false, reason + " Другой дикой лошади рядом не нашёл.");
    }

    void tickRiding(ServerLevel level) {
        if (!(owner.getVehicle() instanceof Horse horse)) return;
        if (owner.inventoryViewers > 0) {
            horse.getNavigation().stop();
            rideProgress = null;
            return;
        }
        if (keepsSeat()) return;
        var player = owner.getOwnerPlayer();
        if (!isRiding() || !enabled || player == null || player.level() != level || !horse.isSaddled()
                || owner.fighting() || horse.isInWaterOrBubble() || horse.isOnFire()
                || bonds(level).loaded(level, owner.getOwnerId()) != horse) {
            dismount();
            return;
        }
        if (mountedRoute.tickJump(level, horse) || level.getGameTime() < nextRoute) return;
        nextRoute = level.getGameTime() + 15;
        if (horse.distanceToSqr(player) <= 5 * 5 && Math.abs(horse.getY() - player.getY()) <= 1.25) {
            horse.getNavigation().stop();
            rideProgress = null;
            return;
        }
        long now = level.getGameTime();
        if (rideProgress == null || horse.position().distanceToSqr(rideProgress) > 1) {
            rideProgress = horse.position();
            rideProgressAt = now;
        }
        var navigation = horse.getNavigation();
        Path direct = navigation.createPath(player.blockPosition(), 2);
        long stalledFor = now - rideProgressAt;
        if (stalledFor >= STALLED_RIDE_TICKS) {
            continueOnFoot();
            return;
        }
        boolean moving = stalledFor < RETRY_ROUTE_TICKS;
        if (moving && safe(level, horse, direct) && navigation.moveTo(direct, 1.05)) return;
        Path detour = mountedRoute.plan(level, horse, player.position());
        if (moving && detour != null && detour.canReach() && navigation.moveTo(detour, 1.05)) return;
        if (mountedRoute.jump(level, horse, player.position())) return;
        if (detour != null && navigation.moveTo(detour, 1.05)) return;
        navigation.stop();
    }

    private void continueOnFoot() {
        if (dismount()) owner.petSay("Верхом здесь не проехать. Дальше пойду пешком.");
    }

    private boolean safe(ServerLevel level, Horse horse, Path path) {
        if (path == null || !path.canReach()) return false;
        Vec3 riderOffset = horse.getPassengerRidingPosition(owner).subtract(horse.position());
        for (int i = path.getNextNodeIndex(); i < path.getNodeCount(); i++) {
            var pos = path.getNodePos(i);
            if (!level.hasChunkAt(pos) || !level.getFluidState(pos).isEmpty() || CompanionLava.at(level, pos.below())
                    || !mountedRoute.roomForRider(level, path.getEntityPosAtNode(horse, i).add(riderOffset))) return false;
        }
        return true;
    }

    boolean dismount() {
        riding = false;
        mountedRoute.reset();
        if (!(owner.getVehicle() instanceof Horse horse)) return false;
        horse.getNavigation().stop();
        owner.stopRiding();
        return !owner.isPassenger();
    }

    void cancelWork() {
        if (!riding && target != null && owner.getVehicle() == target) dismount();
        target = null;
        skipped.clear();
    }
}
