package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

final class CompanionHunting {
    final CompanionWork w;

    CompanionHunting(CompanionWork w) { this.w = w; }

    private CompanionFarRange range;
    CompanionFarRange range() {
        // For food, and for feathers (chickens hunted not for food: the goal's arrows); what one gave up says nothing of the other.
        if (range == null) range = new CompanionFarRange(w, CompanionFarRange.BOTH_WAYS, () -> w.gameForFood || w.game == CompanionGame.Kind.CHICKEN, () -> true,
                () -> w.gameForFood ? "" : "feathers", "Рядом никого — поищу подальше.",
                () -> "Ищу дичь подальше, добыл " + w.gameKills + " из " + w.gameWanted + ".", () -> "Возвращаюсь с охоты.");
        return range;
    }

    /** Game seen on the walk out: the hunt goes on from here. */
    private boolean sighted(ServerLevel level) {
        if (huntable(level).isEmpty()) return false;
        w.gameAnchor = w.owner.blockPosition();
        return true;
    }

    void fightNearby(ServerLevel level) {
        java.util.List<net.minecraft.world.entity.Mob> remaining = new ArrayList<>();
        boolean unavailable = false;
        for (java.util.UUID id : w.huntTargets) {
            if (w.huntDead.contains(id)) continue;
            var entity = level.getEntity(id);
            if (entity == null) { unavailable = true; continue; }
            if (!(entity instanceof net.minecraft.world.entity.Mob monster) || !monster.isAlive()) w.huntDead.add(id);
            // Splashed for a cure since the order: the player's, no target any more.
            else if (w.owner.combat.kept(monster)) continue;
            // An enderman teleports away in rain or sun: not chased past the order's place (no leash otherwise, review 03.12).
            else if (monster.distanceToSqr(w.placementAnchor.getCenter()) > 32 * 32) unavailable = true;
            else remaining.add(monster);
        }
        if (w.huntTargets.isEmpty()) {
            // Not «закончил»: nothing was fought (stream 29.11, endermen stood by untouched).
            var near = new AABB(w.placementAnchor).inflate(18);
            boolean kept = !level.getEntitiesOfClass(net.minecraft.world.entity.Mob.class, near, mob -> mob.isAlive() && CompanionCombat.hostile(mob) && w.owner.combat.kept(mob)
                    && mob.distanceToSqr(w.placementAnchor.getCenter()) <= 18 * 18).isEmpty();
            boolean piglins = !level.getEntitiesOfClass(net.minecraft.world.entity.Mob.class, near,
                    mob -> mob.isAlive() && (mob instanceof net.minecraft.world.entity.monster.piglin.AbstractPiglin || mob instanceof net.minecraft.world.entity.monster.ZombifiedPiglin)).isEmpty();
            int before = killedBefore(level);
            kills.clear();
            w.finish(true, (before > 0 ? "Уже убил, пока ты говорил: " + before + "." : kept ? "Рядом только монстры, которых не трогаю: с биркой, в лодке, в вагонетке или на лечении." : "Монстров рядом не нашёл.") + (piglins ? " Пиглинов не трогаю, пока не нападут: один удар поднимет всю стаю." : "")); return;
        }
        if (remaining.isEmpty()) {
            // Removed entities may have died or unloaded; only our hits give an exact kill count.
            if (unavailable) w.finish(false, "Часть целей исчезла, ушла далеко или выгрузилась. Их гибель не подтверждаю. Моих добивающих ударов: " + w.huntKills + ".");
            else if (w.huntKills == 0) w.finish(true, "Целей для боя больше нет. Я никого не добил.");
            else w.finish(true, "С выбранными ближайшими монстрами закончил. Моих добивающих ударов: " + w.huntKills + ".");
            return;
        }
        if (retreat(level, remaining)) return;
        // A silverfish by lava is not struck (CompanionCombat.wakesLava): it would let the lava out. A creeper he is not fit to fight now
        // (CompanionCombat.fightsCreeper) is left: the guard leads him off it (CREEP); with a meal in the bag he eats and goes back to it.
        var fightable = remaining.stream().filter(mob -> !CompanionCombat.wakesLava(mob) && w.owner.combat.fightsCreeper(mob)).toList();
        boolean creeper = fightable.isEmpty() && remaining.stream().anyMatch(mob -> mob instanceof net.minecraft.world.entity.monster.Creeper);
        if (creeper && w.owner.getHealth() <= CompanionCreeperGuard.FIGHT_HEALTH && CompanionEating.hasMeal(w.owner)) {
            w.owner.workStatus("Сначала поем: с таким здоровьем к криперу не подхожу.");
            return;
        }
        if (w.orderHasStalled(level, 200)) { w.finish(false, "Не смог добраться до оставшихся монстров. Убил: " + w.huntKills + "."); return; }
        // Those he keeps from (a shooter there is no way to) come last.
        var target = fightable.stream().min(Comparator.<net.minecraft.world.entity.Mob, Boolean>comparing(w.owner.waterBucket.shooters::keptFrom)
                .thenComparingDouble(w.owner::distanceToSqr)).orElse(null);
        if (target == null) {
            w.finish(false, (creeper ? "Остался крипер: здоровья мало, подойду — взорвётся рядом. Не трогаю его."
                    : "Остались чешуйницы у лавы: ударю — выпустят её на пол.") + " Убил: " + w.huntKills + ".");
            return;
        }
        w.owner.selectWeaponForCombat(); w.owner.setTarget(target); w.owner.movementIntent(target.blockPosition());
        w.owner.workStatus("Разбираюсь с ближайшими монстрами, осталось целей: " + remaining.size() + ".");
        // In legs, as far as the way goes; on a leg that fails the stall check above ends the order.
        // Not towards a shooter there is no way to (CompanionCover): the walk only goes further under its fire.
        if (w.owner.waterBucket.shooters.keptFrom(target)) w.owner.waterBucket.shooters.holdBack(level);
        else if (w.route.follow(target.blockPosition(), 2) != CompanionTravel.Step.WALKING) w.owner.travel().reset();
    }

    /** Badly hurt on hunt_mobs or hunt_drop he steps out of the fight; fed, he goes back to it (Oleg 03.12: in the End a pack of endermen killed him otherwise). */
    private static final float RETREAT_BELOW = 10, FIGHT_AGAIN = 16;
    /** Out of the fight to eat: no goal may hand him a target meanwhile (CompanionEntity.setTarget). Cleared when a hunt begins. */
    boolean retreating;

    /** Also before the work's tick has looked: a target goal picks a foe the tick the order starts. */
    boolean retreats() { return w.job == CompanionWork.Job.HUNT && (retreating || w.owner.getHealth() <= RETREAT_BELOW); }

    /** A monster he strikes with no order to goes for him or the player from this near: what he says as he leaves a fight must not deny the blows that follow. */
    boolean pressed(ServerLevel level) {
        var c = w.owner;
        return !level.getEntitiesOfClass(net.minecraft.world.entity.Mob.class, c.getBoundingBox().inflate(8), mob -> mob.isAlive() && CompanionCombat.hostile(mob)
                && c.provokes(mob) && c.fairTarget(mob, true) && c.combat.fightsCreeper(mob)).isEmpty();
    }

    /** The game times of what he killed with no order to: an order that comes after it (the model answers in seconds) is told so once, not «не нашёл». */
    private final java.util.ArrayDeque<Long> kills = new java.util.ArrayDeque<>();
    private static final int JUST_NOW = 200;

    void killedUnasked(ServerLevel level) { killedBefore(level); kills.add(level.getGameTime()); }

    private int killedBefore(ServerLevel level) {
        kills.removeIf(at -> level.getGameTime() - at > JUST_NOW);
        return kills.size();
    }

    /**
     * True while he keeps out of the fight this tick. The melee and bow goals let go of their target meanwhile (retreats), so the work's
     * tick gets here mid-fight too. With nothing to eat the order ends and he goes back to the player.
     */
    boolean retreat(ServerLevel level, List<? extends net.minecraft.world.entity.Mob> remaining) {
        var c = w.owner;
        if (!retreating && c.getHealth() > RETREAT_BELOW) return false;
        if (c.eatTicks == 0 && !CompanionEating.hasMeal(c)) {
            if (retreating && c.getHealth() > RETREAT_BELOW) { retreating = false; return false; }
            retreating = false;
            c.setTarget(null);
            // The order ends, not the fight: whoever is on him he strikes with no order too, right after «отступаю. Убил: 0» (game 29.12).
            boolean pressed = pressed(level);
            w.finish(false, "Меня сильно побили, " + (pressed ? "есть нечего: отхожу, а кто полезет за мной, получит." : "отступаю: есть нечего.")
                    + (pressed && w.huntKills == 0 ? "" : " Убил: " + w.huntKills + "."));
            return true;
        }
        if (c.getHealth() >= FIGHT_AGAIN) { retreating = false; return false; }
        if (!retreating) stepTo = null;
        retreating = true;
        c.setTarget(null);
        w.orderProgressTime = level.getGameTime();
        c.workStatus("Отступаю подлечиться, потом вернусь. Осталось целей: " + remaining.size() + ".");
        // Who is on him is answered where he stands, not chased (review 03.12: an enderman teleports after him, and eating alone loses to it).
        var onHim = level.getEntitiesOfClass(net.minecraft.world.entity.Mob.class, c.getBoundingBox().inflate(4),
                mob -> mob.isAlive() && mob.getTarget() == c && c.fairTarget(mob, true)).stream().min(Comparator.comparingDouble(c::distanceToSqr)).orElse(null);
        if (onHim != null) { c.getLookControl().setLookAt(onHim); c.combat.strike(onHim); }
        var from = onHim != null ? onHim : remaining.stream().min(Comparator.comparingDouble(c::distanceToSqr)).orElse(null);
        if (stepTo != null && c.blockPosition().closerThan(stepTo, 2)) stepTo = null;
        if (stepTo == null && from != null && from.distanceToSqr(c) < 10 * 10) {
            var away = net.minecraft.world.entity.ai.util.LandRandomPos.getPosAway(c, 12, 5, from.position());
            if (away != null) stepTo = BlockPos.containing(away);
        }
        if (stepTo != null && w.route.follow(stepTo, 1, true) != CompanionTravel.Step.WALKING) { stepTo = null; c.travel().reset(); }
        return true;
    }

    /** A hunt under fire from where he cannot get, with no blow of his landed for this long, is over; so long a lull starts it anew (ticks). */
    private static final int UNDER_FIRE = 600;
    /** His tick of the first such hit with no blow of his since, and of the last one; 0 before any. */
    int fireSince, fireLast;

    /** Shot at by what he reaches neither with the blade nor with a bow (CompanionCover): he does not walk out under it again and again. */
    void underFire() {
        if (!w.fightsByOrder()) return;
        var c = w.owner;
        if (fireLast == 0 || c.tickCount - fireLast > UNDER_FIRE || c.getLastHurtMobTimestamp() > fireSince) fireSince = c.tickCount;
        fireLast = c.tickCount;
        // Held under that fire he stands: it is this end that is waited for, not the stall check's.
        w.orderProgressTime = c.level().getGameTime();
        if (c.tickCount - fireSince < UNDER_FIRE || c.tickCount - fireSince < 3 * UNDER_FIRE && w.phase == CompanionWork.Phase.DROPS && bySpawner()) return;
        c.setTarget(null);
        String done = w.phase == CompanionWork.Phase.DROPS ? w.drops.tally() : " Убил: " + w.huntKills + " из " + w.huntTargets.size() + ".";
        w.finish(CompanionActionResult.blocked("По мне бьют оттуда, куда мне не дойти и не достать. Так не добыть, бросаю." + done));
    }

    /** A spawner within a chunk of him: new ones come out, some within his reach, so a hunt for a drop waits three times as long. */
    boolean bySpawner() {
        var at = w.owner.blockPosition();
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) {
            var chunk = w.owner.level().getChunk((at.getX() >> 4) + x, (at.getZ() >> 4) + z);
            for (var entity : chunk.getBlockEntities().values())
                if (entity instanceof net.minecraft.world.level.block.entity.SpawnerBlockEntity && entity.getBlockPos().closerThan(at, 16)) return true;
        }
        return false;
    }

    /** Such a hit is not long past: whatever ends the hunt now, it is part of why. */
    boolean underFireLately() { return fireLast != 0 && w.owner.tickCount - fireLast <= UNDER_FIRE; }

    /** Where he steps back to; a new spot only when this one is reached or out of the way. */
    private BlockPos stepTo;

    /**
     * hunt_animals, like a player: the nearest grown animal on foot, chased and hit with the best weapon; the meat, leather,
     * wool and feathers fall into the world and are picked up. With «any» the herd of the first kill is kept to while it lasts,
     * so the meat goes into one furnace. Calves and somebody's animals (named, leashed, shut in a pen) are spared, and the report says so.
     */
    void hunt(ServerLevel level) {
        if (range().walking(level, () -> level.getGameTime() % 20 == 0 && sighted(level)) || w.gameKills >= w.gameWanted && range().home()) return;
        if (w.gameKills >= w.gameWanted) { w.finish(true, gameReport(true)); return; }
        // Room before the blow, and for the meat of the last one still lying: a tick for the pickup to take it (#270).
        if (w.owner.freeCell.forGame(w.game)) return;
        if (java.util.Arrays.stream(CompanionGame.Kind.values()).noneMatch(kind -> (w.game == null || kind == w.game) && w.owner.freeCell.fits(kind, w.gameForFood))) {
            finishShut();
            return;
        }
        var current = level.getEntity(w.gameTarget == null ? CompanionWork.NO_ID : w.gameTarget) instanceof net.minecraft.world.entity.animal.Animal animal && animal.isAlive() ? animal : null;
        // The cell its drops were to go to is taken since: another kind is chosen.
        if (current != null && (w.owner.combat.kept(current) || !w.owner.freeCell.fits(CompanionGame.Kind.of(current), w.gameForFood))) current = null;
        if (current == null) {
            if (w.owner.getTarget() instanceof net.minecraft.world.entity.animal.Animal animal && !CompanionCombat.hostile(animal)) w.owner.setTarget(null);
            // Vanilla builds no route at all while he is in the air: that is no evidence against any animal.
            if (!w.owner.onGround() && !w.owner.isInWater()) return;
            if (w.gameTravel != null && travelToGame(level)) return;
            List<net.minecraft.world.entity.animal.Animal> game = huntable(level);
            if (!game.isEmpty()) current = nearestGameOnFoot(game);
            // The tick's cells went elsewhere: the animals are asked again next tick, none is skipped.
            if (current == null && !game.isEmpty() && gameBusy) return;
            if (current == null && w.gameTravel != null) { travelToGame(level); return; }
            if (current == null) {
                // None within one route: walk towards the nearest in legs (game log 23.10: «пускай ищет даже если еда далеко»).
                w.gameSkipped.clear();
                List<net.minecraft.world.entity.animal.Animal> any = huntable(level);
                if (any.isEmpty()) { if (!range().farther(level)) finishHunt(level); return; }
                if (w.gameTravels >= 3) { if (!pastThem(level, any)) w.finish(false, gameReport(false) + " К остальным животным не нашёл пути." + range().note()); return; }
                // Not towards one the wide search has gone round and found no way to: that walk only ends in a corner.
                BlockPos to = null;
                for (var animal : any.stream().sorted(Comparator.comparingDouble(w.owner::distanceToSqr)).toList()) {
                    Boolean none = w.route.provenNoWay(animal.blockPosition());
                    if (none == null) return;
                    if (!none && inPen(level, animal, any)) return;
                    if (!none) { to = animal.blockPosition(); break; }
                    w.gameSkipped.put(animal.getUUID(), level.getGameTime() + 20 * 30);
                }
                if (to == null) {
                    if (!pastThem(level, any)) w.finish(w.gameKills >= w.gameWanted || w.gameForFood && w.gameKills > 0, gameReport(false) + " К остальным животным пути нет." + range().note());
                    return;
                }
                w.gameTravel = to;
                travelToGame(level);
                return;
            }
            w.gameTarget = current.getUUID(); w.gameSince = level.getGameTime(); w.gameBest = Double.MAX_VALUE; w.gameHealth = current.getHealth();
        }
        w.owner.selectWeaponForCombat(); w.owner.setTarget(current); w.owner.movementIntent(current.blockPosition());
        var kind = CompanionGame.Kind.of(current);
        w.owner.workStatus("Охочусь на " + (kind == null ? "животное" : kind.one) + ", добыл " + w.gameKills + " из " + w.gameWanted + ".");
    }

    /** Animals there is no way to, set aside for the whole order as the penned are. */
    final java.util.Set<java.util.UUID> noWay = new java.util.HashSet<>();

    /** None of these can be walked to: a hunt for food goes on farther; false when the order ends here. */
    private boolean pastThem(ServerLevel level, List<net.minecraft.world.entity.animal.Animal> any) {
        any.forEach(animal -> noWay.add(animal.getUUID()));
        if (!range().farther(level)) return false;
        w.gameTravels = 0;
        return true;
    }

    /** The walk to game far off; true while walking. On arrival the nearest is chosen again; a failed walk skips them for a while. */
    // The walk to game is to an animal itself (one beyond a search of the game's), not to a place near the herd.
    private boolean gameTravelFar;
    private boolean travelToGame(ServerLevel level) {
        var step = w.route.legs(w.gameTravel, gameTravelFar ? 3 : 10);
        if (step == CompanionTravel.Step.WALKING) { w.owner.workStatus("Иду к животным подальше, добыл " + w.gameKills + " из " + w.gameWanted + "."); return true; }
        w.owner.travel().reset();
        // Each trip counts, arrived or not: an animal near but unreachable (in water) must not send him back and forth.
        w.gameTravels++;
        if (step == CompanionTravel.Step.FAILED) {
            for (var animal : level.getEntitiesOfClass(net.minecraft.world.entity.animal.Animal.class, new AABB(w.gameTravel).inflate(12)))
                w.gameSkipped.put(animal.getUUID(), level.getGameTime() + 20 * 30);
        }
        w.gameTravel = null; gameTravelFar = false;
        return false;
    }

    /**
     * Every tick, also while the melee goal has taken the legs: a chase that brings him no closer and no hit for 15 seconds,
     * or that runs off further than the hunting ground, lets that animal go for half a minute (it ran into water, onto a cliff).
     */
    void watchChase() {
        if (w.job != CompanionWork.Job.GAME || w.gameTarget == null || !(w.owner.level() instanceof ServerLevel level)) return;
        if (!(level.getEntity(w.gameTarget) instanceof net.minecraft.world.entity.animal.Animal animal) || !animal.isAlive()) return;
        double distance = w.owner.distanceToSqr(animal);
        if (distance + .5 < w.gameBest || animal.getHealth() < w.gameHealth) { w.gameBest = distance; w.gameHealth = animal.getHealth(); w.gameSince = level.getGameTime(); }
        boolean tooFar = !w.owner.leashAllows(animal.blockPosition()) || animal.distanceToSqr(w.gameAnchor.getCenter()) > Math.pow(w.huntRadius() + 16, 2);
        if (level.getGameTime() - w.gameSince <= CompanionWork.CHASE_TICKS && !tooFar) return;
        w.gameSkipped.put(animal.getUUID(), level.getGameTime() + 20 * 30);
        dev.aicompanion.CompanionDiagnostics.event(w.owner.diagnosticTrace(), "hunt_target_dropped", "entity", w.owner.getUUID(), "animal", animal.getUUID(),
                "reason", tooFar ? "too_far" : "no_progress", "position", animal.blockPosition());
        w.gameTarget = null;
        if (w.owner.getTarget() == animal) w.owner.setTarget(null);
        w.owner.getNavigation().stop();
    }

    List<net.minecraft.world.entity.animal.Animal> huntable(ServerLevel level) {
        long now = level.getGameTime();
        w.gameSkipped.values().removeIf(until -> until < now);
        int radius = w.huntRadius();
        List<net.minecraft.world.entity.animal.Animal> found = level.getEntitiesOfClass(net.minecraft.world.entity.animal.Animal.class,
                new AABB(w.owner.autonomy().running() ? w.gameAnchor : w.owner.blockPosition()).inflate(radius, 12, radius), animal -> {
                    var kind = CompanionGame.Kind.of(animal);
                    return kind != null && (w.game == null || kind == w.game) && !w.gameSkipped.containsKey(animal.getUUID()) && !penned.contains(animal.getUUID())
                            && w.owner.leashAllows(animal.blockPosition()) && w.owner.fairTarget(animal, false) && CompanionGame.huntable(animal, kind) && w.owner.freeCell.fits(kind, w.gameForFood);
                });
        found.removeIf(animal -> noWay.contains(animal.getUUID()));
        // A food run accepts every kind. An unreachable member of the previous herd must not hide reachable food.
        // Keep the herd preference only for the ordinary «any» hunt.
        if (!w.gameForFood && w.game == null && w.gameLastKind != null && found.stream().anyMatch(animal -> CompanionGame.Kind.of(animal) == w.gameLastKind))
            return found.stream().filter(animal -> CompanionGame.Kind.of(animal) == w.gameLastKind).toList();
        return found;
    }

    /** One route search to all of them at once: the animal nearest on foot, not across the river by the straight line. */
    private boolean gameBusy;
    /** Where the animals were when the search going on was begun: asked for these cells till it answers, as a step of one of the herd is a new search. */
    private final java.util.Map<net.minecraft.world.entity.animal.Animal, BlockPos> asked = new java.util.LinkedHashMap<>();
    private long askedAt;
    /** The search to all of them found none: how many of them have been asked for on their own since; -1 before that. */
    private int alone = -1;
    private net.minecraft.world.entity.animal.Animal nearestGameOnFoot(List<net.minecraft.world.entity.animal.Animal> game) {
        long now = w.owner.level().getGameTime();
        if (!gameBusy || now - askedAt > 60) asked.clear();
        // Killed, skipped, or out of the hunt since.
        asked.keySet().retainAll(new java.util.HashSet<>(game));
        if (asked.isEmpty()) {
            askedAt = now; alone = -1;
            for (var animal : game) asked.put(animal, animal.blockPosition());
        }
        gameBusy = false;
        // Not asked again without the one that has just failed on its own: that was a whole search more for each.
        var reach = alone < 0 ? w.route.cells(java.util.Set.copyOf(asked.values()), 1) : null;
        if (reach != null && reach.busy()) { gameBusy = true; return null; }
        BlockPos at = reach != null && reach.found() ? reach.path().getTarget() : null;
        var best = game.stream().filter(animal -> at != null && at.equals(asked.get(animal))).findFirst().orElse(null);
        if (best == null && reach != null && reach.found()) best = game.stream().min(Comparator.comparingDouble(w.owner::distanceToSqr)).orElse(null);
        if (best == null) {
            // That search may spend its steps on one it cannot reach: the nearest few on their own.
            alone = Math.max(alone, 0);
            for (var animal : asked.keySet().stream().sorted(Comparator.comparingDouble(w.owner::distanceToSqr)).limit(3 - alone).toList()) {
                var single = w.route.cells(java.util.Set.of(asked.get(animal)), 1);
                if (single.busy()) { gameBusy = true; break; }
                if (single.found()) { best = animal; reach = single; break; }
                alone++;
                asked.remove(animal);
                w.gameSkipped.put(animal.getUUID(), w.owner.level().getGameTime() + 20 * 10);
            }
        }
        // Three have failed on their own: the rest of the herd is asked for together once more, one free to be got to may be behind them.
        if (best == null && alone == 3 && !asked.isEmpty()) { alone = -1; gameBusy = true; }
        if (best != null && w.owner.level() instanceof ServerLevel level && inPen(level, best, game)) { gameBusy = true; return null; }
        // Beyond one search: not lost but far, walked to in legs (travelToGame), then chosen again from close by.
        if (best != null && reach.kind() == CompanionRoute.Kind.FAR) { w.gameTravel = best.blockPosition(); gameTravelFar = true; return null; }
        return best;
    }

    /** Shut in a pen: somebody's, left alone for the whole order. The next one looks again, and a gate left open is the player's leave to take them. */
    final java.util.Set<java.util.UUID> penned = new java.util.HashSet<>();
    // ponytail: longer or with more ground than this counts as the open field; a wider pen would need its fence followed round, not its ground walked.
    private static final int PEN_LENGTH = 32, PEN_CELLS = 512;

    /** The animal chosen stands in a pen: it and all the game in there with it are noted, and the choice is made again next tick. */
    private boolean inPen(ServerLevel level, net.minecraft.world.entity.animal.Animal chosen, List<net.minecraft.world.entity.animal.Animal> game) {
        for (var from : standing(level, chosen)) {
            var ground = pen(level, from);
            if (ground.isEmpty()) continue;
            for (var animal : game) if (animal == chosen || standing(level, animal).stream().anyMatch(ground::contains)) penned.add(animal.getUUID());
            return true;
        }
        return false;
    }

    /**
     * The ground under the animal, a hopping one too. A chicken or a rabbit is narrow enough to be pressed with its middle into the cell of the fence itself:
     * then the free cells round it, on both sides. One of them in a pen is enough: whoever leans on the pen from outside is spared with the rest.
     */
    private static List<BlockPos> standing(ServerLevel level, net.minecraft.world.entity.animal.Animal animal) {
        BlockPos at = animal.blockPosition();
        // A swimming one is at the surface, not on the bottom.
        if (free(level, at)) return List.of(level.getFluidState(at).isEmpty() ? down(level, at) : at);
        var round = BlockPos.betweenClosedStream(at.offset(-1, 0, -1), at.offset(1, 0, 1)).filter(cell -> free(level, cell)).map(cell -> down(level, cell.immutable())).toList();
        return round.isEmpty() ? List.of(at) : round;
    }

    /** Room to stand in the cell: no fence or full block in it, nothing over it (a fence on a curb of slabs is over the step). */
    private static boolean free(ServerLevel level, BlockPos cell) { return top(level, cell) < 1 && top(level, cell.above()) == 0; }

    /** The cell something let go in this one falls to, a few blocks at most. */
    private static BlockPos down(ServerLevel level, BlockPos cell) {
        for (int fall = 0; fall < 4 && top(level, cell) == 0 && top(level, cell.below()) == 0; fall++) cell = cell.below();
        return cell;
    }

    /** All the ground an animal can walk to from the cell, if it is shut in there and a fence, a wall, a gate or a door helps to; else empty. In the open it is left after a straight run of cells. */
    private static java.util.Set<BlockPos> pen(ServerLevel level, BlockPos from) {
        java.util.Set<BlockPos> ground = new java.util.HashSet<>(List.of(from));
        var next = new java.util.ArrayDeque<>(ground);
        boolean fenced = false;
        while (!next.isEmpty()) {
            BlockPos at = next.pop();
            double feet = at.getY() + top(level, at);
            for (var side : net.minecraft.core.Direction.Plane.HORIZONTAL) {
                BlockPos beside = at.relative(side);
                if (!level.isLoaded(beside)) return java.util.Set.of();
                double top = top(level, beside);
                BlockPos to = top < 1 ? beside : beside.above();
                // An animal jumps a block and a little over: no fence from the ground.
                if (beside.getY() + top - feet > 1.25 || top(level, to) >= 1 || top(level, to.above()) > 0) {
                    // Over a curb or a slab the fence is a cell or two higher.
                    fenced = fenced || java.util.stream.Stream.of(beside, to, to.above()).map(level::getBlockState).anyMatch(wall -> wall.is(net.minecraft.tags.BlockTags.FENCES)
                            || wall.is(net.minecraft.tags.BlockTags.FENCE_GATES) || wall.is(net.minecraft.tags.BlockTags.WALLS) || wall.is(net.minecraft.tags.BlockTags.DOORS));
                    continue;
                }
                to = down(level, to);
                if (!ground.add(to)) continue;
                if (ground.size() > PEN_CELLS || to.distSqr(from) > PEN_LENGTH * PEN_LENGTH) return java.util.Set.of();
                next.push(to);
            }
        }
        return fenced ? ground : java.util.Set.of();
    }

    /** How high what stands in the cell is: nought for air and an open gate or door, one and a half for a fence. */
    private static double top(ServerLevel level, BlockPos cell) {
        var state = level.getBlockState(cell);
        if (state.getBlock() instanceof net.minecraft.world.level.block.DoorBlock && state.getValue(net.minecraft.world.level.block.DoorBlock.OPEN)) return 0;
        var shape = state.getCollisionShape(level, cell);
        return shape.isEmpty() ? 0 : shape.max(net.minecraft.core.Direction.Axis.Y);
    }

    /** What the next animal would drop has nowhere to go (#270). */
    private void finishShut() {
        w.owner.setTarget(null);
        boolean done = w.gameForFood && w.gameKills > 0;
        if (!done) w.owner.freeCell.noRoomForGame();
        w.finish(done, gameReport(false) + " Сумка полна, " + (w.gameForFood ? "мясу" : "добыче") + " некуда лечь — больше никого не трогаю. Освободи ячейку.");
    }

    /** Nothing more to take here: an honest account of who was left and why. */
    private void finishHunt(ServerLevel level) {
        int radius = w.huntRadius();
        int young = 0, others = 0, shut = 0;
        for (var animal : level.getEntitiesOfClass(net.minecraft.world.entity.animal.Animal.class, new AABB(w.owner.blockPosition()).inflate(radius, 12, radius),
                animal -> animal.isAlive() && CompanionGame.Kind.of(animal) != null && (w.game == null || CompanionGame.Kind.of(animal) == w.game))) {
            if (animal.isBaby()) young++;
            else if (animal.hasCustomName() || animal.isLeashed()) others++;
            else if (!penned.contains(animal.getUUID()) && !w.owner.freeCell.fits(CompanionGame.Kind.of(animal), w.gameForFood)) shut++;
        }
        // Game stands here and only the bag keeps him from it: that, not «no more of them».
        if (shut > 0) { finishShut(); return; }
        String why = young + others == 0 ? " В пределах " + radius + " блоков " + (w.game == null ? "животных" : w.game.many) + " больше не нашёл."
                : " Больше брать не стал:" + (young > 0 ? " " + young + " — детёныши" : "")
                + (others > 0 ? (young > 0 ? "," : "") + " " + others + " — с именем или на поводке, чьи-то" : "") + ".";
        w.finish(w.gameKills >= w.gameWanted || w.gameForFood && w.gameKills > 0, gameReport(false) + why + range().note());
    }

    /** «Добыл 3 коровы: в сумке прибавилось 5 «Сырая говядина», 2 «Кожа».» — counted in the bag, not promised. */
    private String gameReport(boolean all) {
        int last = w.gameKills % 10, tens = w.gameKills % 100;
        // «Любые», but all of one kind: say which («добыл 1 свинью», not «1 животное»).
        var named = w.game != null ? w.game : w.gameKinds.size() == 1 ? w.gameKinds.iterator().next() : null;
        String animals = named != null ? named.count(w.gameKills) : w.gameKills + " " + (last == 1 && tens != 11 ? "животное" : "животных");
        String shut = all || penned.isEmpty() ? "" : " " + CompanionGame.PENNED + " " + penned.size() + " — не трогаю, пока калитка закрыта.";
        if (w.gameKills == 0) return CompanionWork.NOTHING_HUNTED + " из " + w.gameWanted + "." + shut;
        java.util.Map<net.minecraft.world.item.Item, Integer> now = new java.util.LinkedHashMap<>();
        for (ItemStack stack : w.items.carriedItems()) if (!stack.isEmpty()) now.merge(stack.getItem(), stack.getCount(), Integer::sum);
        List<String> gained = new ArrayList<>();
        now.forEach((item, count) -> { int more = count - w.gameBagBefore.getOrDefault(item, 0); if (more > 0) gained.add(more + " «" + new ItemStack(item).getHoverName().getString() + "»"); });
        return (all ? "Готово, добыл " : "Добыл ") + animals + (all ? "" : " из " + w.gameWanted) + (gained.isEmpty() ? "." : ": в сумке прибавилось " + String.join(", ", gained) + ".") + shut;
    }
}
