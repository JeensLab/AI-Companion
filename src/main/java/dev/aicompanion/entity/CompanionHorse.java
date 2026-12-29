package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.animal.camel.Camel;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.animal.horse.Llama;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.item.ItemStack;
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
    private AbstractHorse target;
    private CompanionMount wanted;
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
            if (target != null) work.finish(false, "Поручение о верховых остановил. Настройка выключена.");
        }
    }

    void setSearchRadius(int radius) {
        this.radius = Math.clamp(radius, CompanionPet.MIN_SEARCH_RADIUS, CompanionPet.MAX_SEARCH_RADIUS);
    }

    private CompanionHorseBonds bonds(ServerLevel level) { return CompanionHorseBonds.get(level.getServer()); }

    CompanionActionResult begin(ServerLevel level, String action, int count, String item) {
        String kind = item == null || item.equals("resources") ? "" : item;
        // No item names no animal («садись верхом»): whichever is his.
        var asked = kind.isEmpty() ? null : CompanionMount.byItem(kind);
        if (count != 1 || !kind.isEmpty() && asked == null) return CompanionActionResult.failed("Не понял поручение о лошади.");
        if (!enabled) return CompanionActionResult.failed("«Своя лошадь» выключена в настройках.");
        if (owner.getOwnerId() == null) return CompanionActionResult.failed("Не могу запомнить, чья это лошадь.");
        taming = TAME.equals(action);
        searchOrigin = owner.blockPosition();
        var data = bonds(level);
        var bond = data.horse(owner.getOwnerId());
        if (bond != null) {
            if (taming) return CompanionActionResult.ok("У меня уже есть " + bond.kind().own() + ".");
            if (asked != null && asked != bond.kind())
                return CompanionActionResult.failed("У меня " + bond.kind().own() + ", а не " + asked.name + ".");
            target = data.loaded(level, owner.getOwnerId());
            if (target == null) return CompanionActionResult.failed(data.location(level.getServer(), owner.getOwnerId()));
        } else {
            // A camel needs no taming: «садись на верблюда» takes a free one straight away.
            if (!taming && asked != CompanionMount.CAMEL)
                return CompanionActionResult.failed("У меня пока нет " + (asked == null ? "своей лошади" : asked.none) + ". Попроси меня приручить.");
            taming = true;
            wanted = asked == null ? CompanionMount.HORSE : asked;
            target = nearest(level);
            if (target == null) return CompanionActionResult.failed(wanted == CompanionMount.HORSE
                    ? "Рядом не вижу дикой лошади. Поищем на открытой равнине."
                    : "Рядом не вижу ничейного животного, чтобы взять себе " + wanted.accusative + ".");
        }
        deadline = level.getGameTime() + WORK_TICKS;
        owner.workStatus(taming ? "Иду приручать " + wanted.accusative + "." : "Иду к своему животному.");
        return null;
    }

    boolean mounting(AbstractHorse horse) { return target == horse && work.job == CompanionWork.Job.HORSE; }
    boolean keepsSeat() { return owner.getVehicle() instanceof AbstractHorse horse && mounting(horse); }
    boolean isRiding() { return riding && owner.getVehicle() instanceof AbstractHorse; }

    /** Nobody's animal. A camel counts as tamed from birth, so a saddle, a name or a mark of a keeper is what tells it is someone's. */
    private boolean wild(AbstractHorse horse) {
        return horse.isAlive() && !horse.isBaby() && CompanionMount.of(horse) == wanted
                && (wanted == CompanionMount.CAMEL ? !horse.isSaddled() : !horse.isTamed())
                && horse.getOwnerUUID() == null && !horse.hasCustomName() && !CompanionHorseBonds.kept(horse)
                && !horse.isLeashed() && (!horse.isVehicle() || horse.getFirstPassenger() == owner);
    }

    private AbstractHorse nearest(ServerLevel level) {
        return level.getEntitiesOfClass(AbstractHorse.class, new AABB(searchOrigin).inflate(radius),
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
            nextHorse(level, "Сейчас не подойти.");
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
        // Leading needs no room on her back.
        if (!taming && target instanceof Llama llama) { lead(llama); return; }
        boolean camel = target instanceof Camel;
        var seat = target.getPassengerRidingPosition(owner);
        // A sitting camel gets up under him: the room is for the standing one.
        if (camel) seat = new Vec3(seat.x, target.getY() + (target.getType().getDimensions().height() - 0.375) * target.getScale(), seat.z);
        if (!mountedRoute.roomForRider(level, seat)) {
            nextHorse(level, "Здесь мало места, чтобы сесть верхом.");
            return;
        }
        if ((!taming || camel) && !saddle()) { work.finish(false, "Нужно седло. Положи его мне в сумку, и я смогу поехать."); return; }
        if (!owner.startRiding(target)) { nextHorse(level, "Не получается сесть верхом."); return; }
        work.resetTarget();
        if (camel) {
            ((Camel) target).standUp();
            if (taming && !bonds(level).claim(level, owner, target)) { nextHorse(level, "Этот верблюд не достался."); return; }
        }
        if (taming && !camel) {
            nextAttempt = level.getGameTime() + ATTEMPT_TICKS;
            owner.workStatus("Сел верхом. Жду, пока привыкнет.");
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
            work.finish(true, "Сел верхом. Поеду за тобой.");
        }
    }

    /** A llama cannot be steered, even saddled by nobody: he takes it on a real lead and walks. */
    private void lead(Llama llama) {
        if (llama.getLeashHolder() != owner) {
            if (llama.isLeashed()) { work.finish(false, "Ламу уже держат на поводке."); return; }
            if (work.items.takeCarried(Items.LEAD, 1).isEmpty()) {
                work.finish(false, "Верхом ламой не управлять. Положи мне в сумку поводок, и поведу её.");
                return;
            }
            llama.setLeashedTo(owner, true);
        }
        work.finish(true, "Верхом ламой не управлять, поэтому веду её на поводке.");
    }

    /** The llama he has on his lead, if any: read from the world, so it holds after a reload. */
    private Llama led() {
        return owner.level() instanceof ServerLevel level && owner.getOwnerId() != null
                && bonds(level).loaded(level, owner.getOwnerId()) instanceof Llama llama && llama.getLeashHolder() == owner
                ? llama : null;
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
            owner.observeEvent("horse", "Приручил " + wanted.accusative + ".");
            work.finish(true, target instanceof Llama
                    ? "Приручил ламу. Верхом ею не управлять: могу только вести на поводке, скажи «веди ламу»."
                    : "Получилось! Теперь у меня " + wanted.own() + ".");
            return;
        }
        target.modifyTemper(5);
        target.makeMad();
        level.broadcastEntityEvent(target, (byte) 6);
        owner.workStatus("Меня сбросили. Попробую ещё раз.");
    }

    private void nextHorse(ServerLevel level, String reason) {
        if (!taming) { work.finish(false, reason); return; }
        if (owner.getVehicle() == target) dismount();
        if (target != null) skipped.add(target.getUUID());
        work.resetTarget();
        target = nearest(level);
        if (target == null) work.finish(false, reason + " Другого ничейного животного рядом не нашёл.");
    }

    void tickRiding(ServerLevel level) {
        if (!(owner.getVehicle() instanceof AbstractHorse horse)) return;
        // A camel walks by its brain, which a rider does not switch off: drop its stroll before it starts.
        if (horse instanceof Camel camel) camel.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
        if (owner.inventoryViewers > 0) {
            horse.getNavigation().stop();
            rideProgress = null;
            return;
        }
        if (keepsSeat()) return;
        // A sitting camel stays put until its rider gets it up, as a player does.
        if (horse instanceof Camel camel && camel.isCamelSitting()) camel.standUp();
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
        double pace = pace(horse);
        if (moving && safe(level, horse, direct) && navigation.moveTo(direct, pace)) return;
        Path detour = mountedRoute.plan(level, horse, player.position());
        if (moving && detour != null && detour.canReach() && navigation.moveTo(detour, pace)) return;
        if (mountedRoute.jump(level, horse, player.position())) return;
        if (detour != null && navigation.moveTo(detour, pace)) return;
        navigation.stop();
    }

    /** A mob's pace grows with the square of its speed: a slow animal is asked for more, to keep up with a walking player. */
    private static double pace(AbstractHorse horse) {
        if (CompanionMount.of(horse) == CompanionMount.HORSE) return 1.05;
        return Math.max(1.05, 0.315 / horse.getAttributeValue(Attributes.MOVEMENT_SPEED));
    }

    private void continueOnFoot() {
        if (dismount()) owner.petSay("Верхом здесь не проехать. Дальше пойду пешком.");
    }

    private boolean safe(ServerLevel level, AbstractHorse horse, Path path) {
        if (path == null || !path.canReach()) return false;
        Vec3 riderOffset = horse.getPassengerRidingPosition(owner).subtract(horse.position());
        for (int i = path.getNextNodeIndex(); i < path.getNodeCount(); i++) {
            var pos = path.getNodePos(i);
            if (!level.hasChunkAt(pos) || !level.getFluidState(pos).isEmpty() || CompanionLava.at(level, pos.below())
                    || !mountedRoute.roomForRider(level, path.getEntityPosAtNode(horse, i).add(riderOffset))) return false;
        }
        return true;
    }

    /** What «слезь» answers: asked before {@link #dismount}, which forgets the lead. */
    String dismountLine() { return led() == null ? "Слез." : "Отпустил ламу с поводка."; }

    boolean dismount() {
        riding = false;
        mountedRoute.reset();
        var llama = led();
        if (llama != null) {
            llama.dropLeash(true, false);
            var lead = new ItemStack(Items.LEAD);
            if (!owner.storeInCompanionInventory(lead) && !lead.isEmpty()) owner.spawnAtLocation(lead);
        }
        if (!(owner.getVehicle() instanceof AbstractHorse horse)) return llama != null;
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
