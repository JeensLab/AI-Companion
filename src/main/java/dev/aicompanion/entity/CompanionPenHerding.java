package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Animals brought into a pen of his as a player does it: their food in his hand, those within ten blocks walk after him, he opens
 * the gate, goes in, they follow; the food goes back into the bag, he comes out and shuts the gate. Vanilla animals are tempted by
 * players only, so each is sent after him by its own navigation at its own tempting pace; nothing is moved by force and not a
 * grain of the food is spent. After two trips in a row that brought nobody what came of it is said.
 */
public final class CompanionPenHerding {
    /** Before the kind in a build_pen order: one more pen, though a finished one stands. */
    public static final String ANOTHER = "another ";
    /** The food is seen from TEMPT; one farther than NEAR is waited for until it is CLOSE again. */
    private static final double TEMPT = 10, NEAR = 7.5, CLOSE = 5;
    private static final int EMPTY_TRIPS = 2, COMMAND_EVERY = 10, LAG_TICKS = 100;
    private enum Stage { OFF, START, GATHER, ENTER, INSIDE, LEAVE }

    private final CompanionPen pen;
    private final CompanionWork w;
    private boolean on = true;
    private Stage stage = Stage.OFF;
    /** What was built or stands already: the report begins with it. */
    private String before = "";
    private boolean built;
    private CompanionGame.Kind kind;
    private final Set<UUID> herd = new LinkedHashSet<>();
    /** Out of his reach, or too slow to come: left alone until the next trip. */
    private final Set<UUID> given = new HashSet<>();
    private final Map<UUID, Long> lagging = new HashMap<>();
    /** Animals of other kinds that were in the pen: they may walk out while the gate is open, and that is said. */
    private final Set<UUID> neighbours = new HashSet<>();
    /** «Any animals»: those of the other kinds seen near by, for the report. */
    private String others = "";
    private int trips, emptyTrips, insideAtStart, insideBefore;
    private long stageSince, stageEnds, nextCommand, nextPath;
    /** Nobody to lead: this is all there is to say once the gate that stood open is shut. */
    private String verdict;
    private boolean verdictFine;
    private ItemStack handBefore;
    private boolean openedGate;
    private Path path;
    private BlockPos pathTo;

    CompanionPenHerding(CompanionPen pen) { this.pen = pen; this.w = pen.w; }

    public static void setOn(CompanionEntity companion, boolean on) { companion.work.pen.herding.on = on; }

    boolean on() { return on; }
    boolean active() { return stage != Stage.OFF; }

    /** The order found his pen standing: nothing is built. */
    void begin(CompanionGame.Kind asked) {
        kind = asked; before = "Загон на " + pen.base().toShortString() + " уже стоит."; built = false; stage = Stage.START;
    }

    /**
     * A pen just built with fewer inside than asked for. Null when he goes for the ones outside; otherwise what to add to the
     * report: nothing, or the food he lacks.
     */
    String after(ServerLevel level, CompanionGame.Kind asked, String report, int inside) {
        kind = asked;
        herd.clear();
        collect(level);
        if (herd.isEmpty() || inside >= pen.wanted()) return "";
        if (food(sample(level)).isEmpty()) return lack(sample(level));
        before = report; built = true; stage = Stage.START;
        return null;
    }

    /** The work is dropped or done: the animals stop, the food is put away, a gate he opened is shut if it can be. */
    void cancel() {
        if (stage == Stage.OFF) return;
        stopHerd();
        stow();
        // With the gates switched off he could not get out of a pen shut round him.
        if (openedGate && (w.owner.fenceGates() || !pen.insideRing(w.owner.blockPosition()))) setGate((ServerLevel) w.owner.level(), false);
        openedGate = false; stage = Stage.OFF; path = null; pathTo = null; verdict = null; others = "";
        herd.clear(); given.clear(); lagging.clear(); neighbours.clear();
    }

    void tick(ServerLevel level) {
        long now = level.getGameTime();
        if (stage == Stage.START) { start(level, now); return; }
        if (!level.hasChunkAt(pen.gateCell()) || !(level.getBlockState(pen.gateCell()).getBlock() instanceof FenceGateBlock)) {
            report(level, " Калитки на месте нет, заводить некуда."); return;
        }
        if (stage != Stage.LEAVE) {
            if (!hold(level)) { w.finish(false, before + " Корм в руку не взять: он кончился или в сумке нет места."); return; }
            if (now >= nextCommand) { nextCommand = now + COMMAND_EVERY; lure(level, now); }
        }
        switch (stage) {
            case GATHER -> gather(level, now);
            case ENTER -> enter(level, now);
            case INSIDE -> inside(level, now);
            case LEAVE -> leave(level, now);
            case OFF, START -> { }
        }
    }

    // ---- the trip ----

    private void start(ServerLevel level, long now) {
        herd.clear();
        collect(level);
        List<Animal> in = penned(level);
        insideAtStart = insideBefore = in.size();
        trips = emptyTrips = 0;
        verdict = null;
        if (insideAtStart >= pen.wanted() || herd.isEmpty()) {
            verdictFine = insideAtStart > 0;
            verdict = verdictFine ? " Внутри " + CompanionPen.describe(in) + "." + left(in, outside(level))
                    : " Внутри никого, и " + (kind == null ? "животных" : kind.many) + " снаружи рядом не нашёл.";
        } else if (food(sample(level)).isEmpty()) { verdictFine = false; verdict = lack(sample(level)); }
        // Those inside are of the herd too: one that slips out through the open gate is brought back, or at least named.
        for (Animal animal : in) herd.add(animal.getUUID());
        for (Animal animal : level.getEntitiesOfClass(Animal.class, pen.interior(), animal -> CompanionGame.Kind.of(animal) != null && CompanionGame.Kind.of(animal) != kind))
            neighbours.add(animal.getUUID());
        if (verdict == null) { trip(now); return; }
        // Left open by the player, or by a leading cut short when the world was closed.
        if (level.getBlockState(pen.gateCell()).getValue(FenceGateBlock.OPEN)) { openedGate = true; to(Stage.LEAVE, now); return; }
        w.finish(verdictFine, before + verdict);
    }

    private void trip(long now) { trips++; given.clear(); lagging.clear(); to(Stage.GATHER, now); nextCommand = now; }

    private void to(Stage next, long now) {
        stage = next; stageSince = now; path = null; pathTo = null; nextPath = now;
        // The herd is walked with and waited for: a second more for every block of the way to the gate.
        stageEnds = now + 20 * (30 + (long) Math.sqrt(w.owner.blockPosition().distSqr(door())));
    }

    /** Round to the ones that have not noticed the food yet. */
    private void gather(ServerLevel level, long now) {
        if (waitsForTheSlow(level, now)) return;
        Animal far = outside(level).stream().filter(animal -> !given.contains(animal.getUUID()) && w.owner.distanceTo(animal) > NEAR)
                .min(Comparator.comparingDouble(w.owner::distanceToSqr)).orElse(null);
        if (far == null || now - stageSince > 20 * 40) { to(Stage.ENTER, now); return; }
        BlockPos at = far.blockPosition();
        w.owner.workStatus("Подхожу к ним с кормом.");
        if (!walk(at, () -> about(at), now)) given.add(far.getUUID());
    }

    /** Two to four blocks from the animal: near enough for it to see the food, not on its toes. */
    private Set<BlockPos> about(BlockPos at) {
        Set<BlockPos> feet = new HashSet<>();
        for (int dy = -1; dy <= 1; dy++) for (int dx = -4; dx <= 4; dx++) for (int dz = -4; dz <= 4; dz++) {
            BlockPos cell = at.offset(dx, dy, dz);
            int off = dx * dx + dz * dz;
            if (off >= 4 && off <= 20 && !pen.insideRing(cell) && CompanionMiningNavigation.standable(w.owner, cell)) feet.add(cell);
        }
        return feet;
    }

    /** To the cell before the gate, and the gate is opened. */
    private void enter(ServerLevel level, long now) {
        if (waitsForTheSlow(level, now)) return;
        BlockPos door = door();
        w.owner.workStatus("Веду к калитке загона.");
        if (at(door)) {
            w.owner.getNavigation().stop();
            if (!setGate(level, true)) { report(level, " Калитку не открыть: ею управляет редстоун."); return; }
            openedGate = true;
            to(Stage.INSIDE, now);
            return;
        }
        if (!walk(door, () -> Set.of(door), now) || now > stageEnds) report(level, " К калитке не подойти.");
    }

    /** To the far side of the pen, and there until they have come in after him. */
    private void inside(ServerLevel level, long now) {
        BlockPos spot = farSpot();
        w.owner.workStatus("Зову в загон.");
        setGate(level, true);
        if (spot != null && !at(spot)) {
            // Not let past the ones in the gate: from where he got to is good enough.
            if (walk(spot, () -> Set.of(spot), now) && now - stageSince < 20 * 10) return;
        }
        w.owner.getNavigation().stop();
        boolean coming = outside(level).stream().anyMatch(animal -> !given.contains(animal.getUUID()) && w.owner.distanceTo(animal) <= TEMPT);
        if (now - stageSince < 20 * 20 && (coming && penned(level).size() < pen.wanted() || penned(level).stream().anyMatch(this::byTheGate))) return;
        stopHerd();
        stow();
        to(Stage.LEAVE, now);
    }

    /** Out without the food, the gate shut behind him. */
    private void leave(ServerLevel level, long now) {
        BlockPos door = door();
        w.owner.workStatus("Выхожу и закрываю калитку.");
        // Those inside do not stroll out after him in the seconds the gate stands open; one shoved into the gate itself is free to step off.
        for (Animal animal : level.getEntitiesOfClass(Animal.class, pen.interior(), animal -> pen.interior().contains(animal.position()))) animal.getNavigation().stop();
        if (!at(door)) {
            if (now < stageEnds && walk(door, () -> Set.of(door), now)) return;
            if (pen.insideRing(w.owner.blockPosition())) { report(level, " Выйти из загона не смог."); return; }
            // By hand only: not from across the field.
            if (w.owner.distanceToSqr(pen.gateCell().getCenter()) > 4.5 * 4.5) { openedGate = false; report(level, " Калитка открыта, но к ней не подойти."); return; }
        }
        w.owner.getNavigation().stop();
        // One standing in the gate is given a moment to step out of it.
        if (now - stageSince < 20 * 8 && !level.getEntitiesOfClass(Animal.class, new AABB(pen.gateCell()),
                animal -> animal.blockPosition().equals(pen.gateCell())).isEmpty()) return;
        boolean shut = setGate(level, false);
        openedGate = false;
        if (verdict != null) { report(level, shut ? " Калитку закрыл." : ""); return; }
        int in = penned(level).size();
        emptyTrips = in > insideBefore ? 0 : emptyTrips + 1;
        insideBefore = Math.max(in, insideBefore);
        if (emptyTrips < EMPTY_TRIPS && in < pen.wanted()) {
            collect(level);
            if (!outside(level).isEmpty()) { trip(now); return; }
        }
        report(level, "");
    }

    private void report(ServerLevel level, String trouble) {
        if (verdict != null) { w.finish(verdictFine, before + verdict + trouble); return; }
        List<Animal> in = penned(level), out = outside(level);
        int brought = Math.max(0, in.size() - insideAtStart);
        String said = brought > 0 ? " Загнал " + kind.count(brought) + "." : " Заманить внутрь никого не вышло.";
        if (brought < in.size()) said += " Всего внутри " + CompanionPen.describe(in) + ".";
        said += left(in, out);
        AABB inside = pen.interior();
        List<Animal> gone = new ArrayList<>();
        for (UUID id : neighbours) if (level.getEntity(id) instanceof Animal animal && animal.isAlive() && !inside.contains(animal.position())) gone.add(animal);
        if (!gone.isEmpty()) said += " Пока калитка была открыта, наружу ушли: " + CompanionPen.describe(gone) + ".";
        if (!others.isEmpty()) said += " Рядом ещё есть: " + others + ".";
        if (brought > 0) pen.settledBy(kind);
        dev.aicompanion.CompanionDiagnostics.event(w.owner.diagnosticTrace(), "pen_herded", "entity", w.owner.getUUID(), "inside", in.size(), "outside", out.size(), "trips", trips);
        w.finish(built || brought > 0, before + said + trouble);
    }

    private static String left(List<Animal> in, List<Animal> out) {
        return out.isEmpty() ? "" : " Снаружи осталось: " + CompanionPen.describe(out) + "." + (in.size() >= CompanionGame.MAX_PEN ? " Больше " + CompanionGame.MAX_PEN + " в загоне не держу." : "");
    }

    // ---- the animals ----

    /** The grown and the young that are nobody's to hold: not leashed, not ridden. Looked for once a trip, added to those known already. */
    private void collect(ServerLevel level) {
        int radius = Math.clamp(w.owner.getSearchRadius(), 16, 32);
        Set<Animal> found = new LinkedHashSet<>();
        for (AABB area : new AABB[]{new AABB(w.owner.blockPosition()).inflate(radius, 8, radius), new AABB(pen.base()).inflate(16, 6, 16)})
            found.addAll(level.getEntitiesOfClass(Animal.class, area, animal -> free(animal) && !pen.interior().contains(animal.position())));
        if (kind == null) {
            Map<CompanionGame.Kind, Integer> counts = new HashMap<>();
            for (Animal animal : found) if (!food(animal).isEmpty()) counts.merge(CompanionGame.Kind.of(animal), 1, Integer::sum);
            // With food for none of them the report names what the most numerous ones eat.
            if (counts.isEmpty()) for (Animal animal : found) counts.merge(CompanionGame.Kind.of(animal), 1, Integer::sum);
            // Those the pen is for come first: the others would have it open while its own walk out.
            if (!counts.isEmpty()) kind = counts.containsKey(pen.kind()) ? pen.kind() : Collections.max(counts.entrySet(), Map.Entry.comparingByValue()).getKey();
            others = CompanionPen.describe(found.stream().filter(animal -> CompanionGame.Kind.of(animal) != kind).toList());
        }
        found.stream().filter(animal -> CompanionGame.Kind.of(animal) == kind).sorted(Comparator.comparingDouble(w.owner::distanceToSqr))
                .forEach(animal -> herd.add(animal.getUUID()));
    }

    private static boolean free(Animal animal) {
        return animal.isAlive() && CompanionGame.Kind.of(animal) != null && !animal.isLeashed() && !animal.isVehicle() && !animal.isPassenger();
    }

    private Animal sample(ServerLevel level) { return (Animal) level.getEntity(herd.iterator().next()); }

    private List<Animal> outside(ServerLevel level) {
        AABB inside = pen.interior();
        List<Animal> result = new ArrayList<>();
        for (UUID id : herd) if (level.getEntity(id) instanceof Animal animal && free(animal) && !inside.contains(animal.position())) result.add(animal);
        return result;
    }

    private List<Animal> penned(ServerLevel level) {
        AABB inside = pen.interior();
        return level.getEntitiesOfClass(Animal.class, inside, animal -> animal.isAlive() && CompanionGame.Kind.of(animal) != null
                && (kind == null || CompanionGame.Kind.of(animal) == kind) && inside.contains(animal.position()));
    }

    /** Those that see the food walk after him, as after a player holding it: only so many as are asked for. */
    private void lure(ServerLevel level, long now) {
        int room = pen.wanted() - penned(level).size();
        List<Animal> follow = new ArrayList<>(outside(level).stream().filter(animal -> !given.contains(animal.getUUID()) && w.owner.distanceTo(animal) <= TEMPT)
                .limit(Math.max(0, room)).toList());
        // Through the open gate one at a time, the nearest first: two cows abreast in a gap a block wide push each other onto the posts for good.
        if (stage == Stage.INSIDE && follow.size() > 1) {
            Animal first = Collections.min(follow, Comparator.comparingDouble(animal -> animal.distanceToSqr(Vec3.atBottomCenterOf(door()))));
            for (Animal animal : follow) if (animal != first) animal.getNavigation().stop();
            follow = new ArrayList<>(List.of(first));
        }
        // Inside with him they make way for the ones still in the gate.
        if (pen.insideRing(w.owner.blockPosition())) follow.addAll(penned(level));
        for (Animal animal : follow) {
            if (!animal.isFood(w.owner.getMainHandItem())) continue;
            if (pen.interior().contains(animal.position()) && animal.distanceToSqr(w.owner) < 6.25 && !byTheGate(animal)) animal.getNavigation().stop();
            // To him round the fence by way of the gate: on its own an animal beside the pen presses against the nearest fence, the gate being too long a way about.
            else if (stage == Stage.INSIDE && !pen.interior().contains(animal.position()) && animal.distanceToSqr(Vec3.atBottomCenterOf(door())) > 2 && animal.distanceToSqr(pen.gateCell().getBottomCenter()) > 1)
                animal.getNavigation().moveTo(door().getX() + .5, door().getY(), door().getZ() + .5, pace(kind));
            else animal.getNavigation().moveTo(w.owner, pace(kind));
        }
    }

    /** Near enough to the gate to be shoved out through it by him as he leaves. */
    private boolean byTheGate(Animal animal) { return animal.distanceToSqr(pen.gateCell().getCenter()) < 2 * 2; }

    /** The speed of the game's own tempting of each. */
    private static double pace(CompanionGame.Kind kind) {
        return switch (kind) { case COW -> 1.25; case PIG -> 1.2; case SHEEP -> 1.1; case CHICKEN, RABBIT -> 1.0; };
    }

    /** He walks faster than they do: one that falls behind is waited for, but not for ever. */
    private boolean waitsForTheSlow(ServerLevel level, long now) {
        boolean wait = false;
        for (Animal animal : outside(level)) {
            UUID id = animal.getUUID();
            double distance = w.owner.distanceTo(animal);
            // Past ten blocks it no longer sees the food: standing would not bring it, he goes round for it again.
            if (given.contains(id) || distance > TEMPT || distance <= (lagging.containsKey(id) ? CLOSE : NEAR)) { lagging.remove(id); continue; }
            if (now - lagging.computeIfAbsent(id, key -> now) < LAG_TICKS) wait = true; else given.add(id);
        }
        if (wait) { w.owner.getNavigation().stop(); path = null; w.owner.workStatus("Жду, пока подойдут."); }
        return wait;
    }

    private void stopHerd() {
        ServerLevel level = (ServerLevel) w.owner.level();
        for (UUID id : herd) if (level.getEntity(id) instanceof Animal animal && animal.getNavigation().getTargetPos() != null
                && animal.getNavigation().getTargetPos().closerThan(w.owner.blockPosition(), 4)) animal.getNavigation().stop();
    }

    // ---- his hand, the gate and his feet ----

    private ItemStack food(Animal animal) {
        if (animal.isFood(w.owner.getMainHandItem())) return w.owner.getMainHandItem();
        // Not from the left hand: he takes things into the right one out of the bag.
        for (ItemStack stack : w.items.carriedItems()) if (!stack.isEmpty() && stack != w.owner.getOffhandItem() && animal.isFood(stack)) return stack;
        return ItemStack.EMPTY;
    }

    /** The food in his hand; false when there is none or no room to take it. A meal or a fight may have put something else there. */
    private boolean hold(ServerLevel level) {
        for (UUID id : herd) if (level.getEntity(id) instanceof Animal animal) {
            ItemStack food = food(animal);
            if (food.isEmpty()) return false;
            // Food already in his hand is put away at the end like any other: they are to stop following.
            if (handBefore == null) handBefore = food == w.owner.getMainHandItem() ? ItemStack.EMPTY : w.owner.getMainHandItem().copy();
            return food == w.owner.getMainHandItem() || w.owner.equipForWork(BuiltInRegistries.ITEM.getKey(food.getItem()).toString()).success();
        }
        return true;
    }

    /** What he held before comes back; otherwise the hand is emptied into the bag. */
    private void stow() {
        ItemStack previous = handBefore;
        handBefore = null;
        if (previous == null) return;
        if (previous.isEmpty() || !w.owner.equipForWork(BuiltInRegistries.ITEM.getKey(previous.getItem()).toString()).success())
            w.owner.unequipForSupport("mainhand");
    }

    private BlockPos door() { return pen.gateCell().relative(pen.gateSide()); }

    /** The floor cell inside farthest from the gate that can be stood in, a corner as a rule: they gather round him, off his way out. */
    private BlockPos farSpot() {
        BlockPos best = null;
        for (int x = 1; x <= CompanionPen.INSIDE; x++) for (int z = 1; z <= CompanionPen.INSIDE; z++) {
            BlockPos cell = pen.base().offset(x, 0, z);
            if ((best == null || cell.distSqr(pen.gateCell()) > best.distSqr(pen.gateCell())) && CompanionMiningNavigation.standable(w.owner, cell)) best = cell;
        }
        return best;
    }

    /** In the very cell: a step short of it before the gate is still the gate's own cell, and a gate shut on him is the gate goal's to shut again. */
    private boolean at(BlockPos cell) { return w.owner.blockPosition().equals(cell); }

    /** False when there is no way; a search that goes on next tick is not that. */
    private boolean walk(BlockPos toward, java.util.function.Supplier<Set<BlockPos>> where, long now) {
        if (w.owner.blockPosition().distSqr(toward) > 24 * 24) {
            var step = w.owner.travel().toward(toward, 8);
            if (step == CompanionTravel.Step.WALKING) return true;
            w.owner.travel().reset();
            return step != CompanionTravel.Step.FAILED;
        }
        boolean moved = pathTo == null || !pathTo.closerThan(toward, 2.5);
        if (moved || path == null || w.owner.getNavigation().isDone() || w.owner.getNavigation().isStuck()) {
            if (!moved && now < nextPath) return true;
            nextPath = now + 5;
            Set<BlockPos> feet = where.get();
            if (feet.isEmpty()) return false;
            int busy = w.route.busyAnswers();
            path = w.route.toCells(feet);
            if (path == null) return w.route.busyAnswers() != busy;
            pathTo = toward;
        }
        CompanionMiningNavigation.walk(w.owner, path);
        return true;
    }

    /** By his own hand, as the gate goal does; false when a redstone signal decides it. */
    private boolean setGate(ServerLevel level, boolean open) {
        BlockPos gate = pen.gateCell();
        if (!level.hasChunkAt(gate)) return true;
        BlockState state = level.getBlockState(gate);
        if (!(state.getBlock() instanceof FenceGateBlock block) || state.getValue(FenceGateBlock.OPEN) == open) return true;
        if (level.hasNeighborSignal(gate)) return false;
        level.setBlock(gate, state.setValue(FenceGateBlock.OPEN, open), 10);
        level.playSound(null, gate, open ? block.openSound : block.closeSound, SoundSource.BLOCKS, 1F, 1F);
        w.owner.swing(InteractionHand.MAIN_HAND);
        return true;
    }

    private static String lack(Animal animal) { return " Заманить нечем: нужен корм (" + CompanionBreeding.foodList(animal) + ")."; }
}
