package dev.aicompanion.entity;

import dev.aicompanion.CompanionDiagnostics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * «Подними меня наверх»: a staircase of the player's own kind for a pit or the foot of a wall. A step is one block a cell further and one
 * higher, along the wall (or straight at it), with three clear cells over each so a player jumps from one to the next; the last one is a
 * jump from the top. He places the blocks from his bag, one by one, walking up his own steps; from a top he cannot come down from, he lays
 * them from above. What is left to do is read from the world every time, so «стоп», «продолжай» and a reload go on with the same staircase.
 * Not a work order: its own goal holds him, and its end is said as a line.
 */
public final class CompanionLift {
    public static final String ACTION = "lift_player";
    private static final int MAX_RISE = 10, WALL_WITHIN = 8, ASIDE = 4, MAX_DIGS = 6, LEFT = 16;
    private static final int PLACE_TICKS = 8, STUCK_TICKS = 20 * 15, BODY_TICKS = 20 * 30, UP_TICKS = 20 * 60, GATHER_TICKS = 20 * 90;
    static final String DOING = "строит тебе ступеньки";
    private static final String NO_WAY = "Не могу подобраться, ступеньки пока брошу. Скажи «продолжай», попробую ещё.";
    private static final String LAVA = "Рядом лава, туда ступеньки не поведу. Отойди от неё и скажи ещё раз.";

    /** {@code floor}: the cell the player stood in; {@code end}: the last step's column; {@code run}: the way the steps go. */
    record Plan(BlockPos floor, BlockPos end, Direction wall, Direction run, int rise, BlockPos approach) {
        int steps() { return rise - 1; }
        BlockPos step(int i) { return end.relative(run.getOpposite(), steps() - i).atY(floor.getY() + i - 1); }
        BlockPos top() { return end.relative(wall).atY(floor.getY() + rise); }
    }

    /** What a plan still takes; {@code attached}: every block has a face to be set against without the steps below it. */
    private record Cost(int blocks, int digs, boolean attached) { }

    private record Choice(Plan plan, String refusal) { }

    /** One thing left to do at step {@code step} (0: the cells he first stands in). */
    private record Todo(int step, BlockPos cell, boolean dig) { }

    private final CompanionEntity c;
    final Goal goal = new HoldGoal();
    private boolean enabled = true, running, done, down, started, asked, reached;
    private Plan plan;
    private String dimension = "";
    private CompanionBridgeStone quarry;
    private int cooldown, stuck, blocked, gathering, up, rescues, freed, moved;
    /** Where the last rescue left him, and at first where the stairs were asked for. */
    private net.minecraft.world.phys.Vec3 leftAt;
    private BlockPos breaking;
    /** The cell he is walking to, and the nearest he has come to it. */
    private BlockPos toward;
    private double nearest;

    CompanionLift(CompanionEntity c) { this.c = c; }

    public void setEnabled(boolean on) { enabled = on; if (!on) drop(); }
    /** A staircase under way or put aside by «стоп». */
    boolean active() { return plan != null && !done; }
    public boolean running() { return plan != null && running; }
    /** The same on the client too, which knows it by his activity (sent once a second). */
    public static boolean building(CompanionEntity c) { return c.level().isClientSide ? c.getActivityForAi().startsWith(DOING) : c.lift.running(); }
    /** Put aside and still wanted by this player: «продолжай» is about these stairs. */
    boolean waitsFor(ServerPlayer player) {
        return active() && !running && player.level() == c.level() && player.level().dimension().location().toString().equals(dimension)
                && !far(player) && !upThere(player);
    }
    /** Where he is going to first stand; null once he has stood there: from then on no way out is dug through the steps or the pit. */
    BlockPos wayTo() { return running() && !reached ? stand(down ? plan.steps() : 1) : null; }
    Plan plan() { return plan; }
    /** The player is up, gone or in another world: a rescue on his way to the pit has nothing left to dig for. */
    boolean needless() {
        ServerPlayer player = running() ? c.getOwnerPlayer() : null;
        return running() && (player == null || player.level() != c.level() || far(player) || upThere(player));
    }

    CompanionActionResult request(ServerPlayer player) {
        if (!enabled) return CompanionActionResult.blocked("Строить ступеньки игроку выключено в настройках.");
        if (!(c.level() instanceof ServerLevel level) || player.level() != level || !player.isAlive() || player.isSpectator())
            return CompanionActionResult.blocked("Мне до тебя отсюда не достать.");
        if (c.isPassenger()) return CompanionActionResult.blocked("Дай сначала вылезу, потом построю.");
        BlockPos floor = floorOf(level, player);
        if (floor == null) return CompanionActionResult.blocked("Встань на землю, тогда построю ступеньки.");
        Choice choice = choose(level, player, floor);
        if (choice.plan() == null) return CompanionActionResult.blocked(choice.refusal() + " Если мы в пещере, попроси вывести из пещеры.");
        // Not stopGatheringForPlayer: the dig put aside for this order stays put aside.
        c.newYear.stop("stop");
        c.horse.dismount();
        c.archery.distance.halt();
        c.gathering.stopGathering();
        plan = choice.plan();
        dimension = level.dimension().location().toString();
        begin();
        int blocks = cost(level, plan).blocks(), have = CompanionSeal.available(c);
        CompanionDiagnostics.event(c.diagnosticTrace(), "lift_begin", "entity", c.getUUID(), "floor", floor, "end", plan.end(), "rise", plan.rise(), "blocks", blocks, "have", have);
        return CompanionActionResult.ok(blocks <= have ? "Сейчас построю тебе ступеньки. Стой пока внизу."
                : "На ступеньки нужно блоков: " + blocks + ", а у меня " + have + ". Сначала накопаю рядом.");
    }

    private void begin() {
        running = true;
        done = down = started = asked = reached = false;
        stuck = blocked = gathering = up = cooldown = freed = moved = 0;
        leftAt = c.position();
        toward = null;
    }

    /** «Стоп», a wait or a guard: what stands stays, and «продолжай» goes on with it. */
    void pause() {
        running = false;
        stopHands();
    }

    private void stopHands() {
        if (breaking != null) { c.dirtBreaking.reset(); c.putToolAway(); breaking = null; }
        if (quarry != null) { quarry.stop(); quarry = null; }
        c.travel().reset();
        c.getNavigation().stop();
    }

    private void drop() {
        if (plan == null) return;
        pause();
        plan = null;
    }

    /** An order of the player: the ones that only hold or call him keep the staircase for «продолжай», any other work ends it. */
    void playerOrder(String action) {
        if (plan == null) return;
        if (done) { drop(); return; }
        switch (action) {
            case "wait", "follow", "come", "protect" -> {
                if (running) c.autonomySay("Ступеньки пока оставил, скажи «продолжай».");
                pause();
            }
            // What may bring him the missing blocks, or hands something over, holds it too.
            case "stop", "enter_room", "stop_protect", "goal_resume", "pick_up", "take_items", "gather_dirt", "gather_stone", "give_items" -> pause();
            // No other work for him: he goes on building.
            case "equip_item", "unequip_item", "autonomy", "goal_defer", "goal_cancel" -> { }
            default -> drop();
        }
    }

    /** «Продолжай». */
    CompanionActionResult resume(ServerPlayer player) {
        if (running) return CompanionActionResult.ok("Строю, не бросаю.");
        if (!waitsFor(player)) {
            drop();
            return CompanionActionResult.blocked("Те ступеньки уже не нужны. Скажи «подними меня», если опять надо.");
        }
        // Short of blocks he may have gone back to a dig or a step of a long goal: following cancels any work, so both are put by first.
        CompanionAgenda.playerOrder(player, c, ACTION);
        c.parkWork();
        c.setFollowing(true);
        begin();
        return CompanionActionResult.ok("Продолжаю ступеньки.");
    }

    private boolean far(ServerPlayer player) {
        double dx = player.getX() - plan.floor().getX() - .5, dz = player.getZ() - plan.floor().getZ() - .5;
        return dx * dx + dz * dz > LEFT * LEFT || player.getY() < plan.floor().getY() - 8;
    }

    private boolean upThere(ServerPlayer player) { return player.onGround() && player.getY() >= plan.floor().getY() + plan.rise() - .01; }

    private void finish(String line) {
        CompanionDiagnostics.event(c.diagnosticTrace(), "lift_end", "entity", c.getUUID(), "said", line);
        drop();
        if (line != null) c.autonomySay(line);
    }

    /** It stays for «продолжай». */
    private void halt(String line) {
        CompanionDiagnostics.event(c.diagnosticTrace(), "lift_halt", "entity", c.getUUID(), "said", line);
        pause();
        c.autonomySay(line);
    }

    private void tick(ServerLevel level) {
        // The goal is ticked every tick but asked only every other one: an order between may have held or dropped the stairs.
        if (!running) return;
        // Not getOwnerPlayer: that one knows nothing of a player in another world.
        ServerPlayer player = level.getServer().getPlayerList().getPlayer(c.getOwnerId());
        if (player == null || !player.isAlive()) { finish(null); return; }
        if (player.level() != level || !level.dimension().location().toString().equals(dimension)) {
            // A line over his head is not seen from there.
            String line = "Ты в другом мире, ступеньки бросаю.";
            player.sendSystemMessage(net.minecraft.network.chat.Component.literal(c.getName().getString() + ": " + line));
            finish(line);
            return;
        }
        if (far(player)) { finish("Ты ушёл, так что ступеньки бросаю."); return; }
        if (done) { stepAside(level, player); return; }
        if (upThere(player)) { finish("Ты уже наверху, ступеньки больше не строю."); return; }
        // A torch, a slab or a chest put where a step goes since it was planned: planned anew from the same floor.
        if (cost(level, plan) == null) {
            if (!replan(level, player)) finish("Дальше что-то мешает, ступеньки так и оставлю.");
            return;
        }
        if (cooldown > 0) { cooldown--; return; }
        // He has dug himself out of where he was shut in: the way is asked for anew from there.
        // One that got him nowhere, and a seventh, leave his patience to run out: he says that he cannot come (ticket 272).
        if (rescues != c.recovery.begun()) {
            rescues = c.recovery.begun();
            asked = false;
            if (c.position().distanceToSqr(leftAt) > 2.25 && ++freed <= 6) stuck = 0;
            leftAt = c.position();
        }
        // From a top with no way down to the foot of the stairs, they are laid from above.
        if (!asked && (c.onGround() || c.isInWater())) {
            CompanionRoute.Reach way = c.work.route.cells(Set.of(plan.approach()), 0);
            if (!way.busy() && !CompanionRoute.NOT_SEARCHED.equals(way.reason())) {
                asked = true;
                down = c.getY() >= plan.floor().getY() + 2 && !way.found() && cost(level, plan).attached();
            }
        }
        if (!asked) {
            if (++stuck > STUCK_TICKS) halt(NO_WAY);
            return;
        }
        Todo todo = next(level);
        if (todo == null) {
            done = true;
            c.autonomySay("Готово, вставай на первую ступень " + side(player, plan.step(1)) + " и прыгай по ним наверх.");
            return;
        }
        // Not a half staircase without a word: the blocks are counted before the first one, and dug first if short.
        if (!started && !supplied(level)) return;
        BlockPos stand = stand(todo.step());
        if (todo.step() == 0 ? c.getEyePosition().distanceToSqr(todo.cell().getCenter()) > CompanionSeal.REACH * CompanionSeal.REACH || !c.onGround()
                : !on(stand)) {
            double away = c.position().distanceTo(net.minecraft.world.phys.Vec3.atBottomCenterOf(stand));
            if (!stand.equals(toward)) { toward = stand; nearest = away; }
            // His patience is for standing still: a walk that brings him nearer takes as long as it takes.
            if (walk(stand) != CompanionTravel.Step.FAILED && away < nearest - .5) { nearest = away; stuck = 0; }
            else if (++stuck > STUCK_TICKS) halt(c.getY() > plan.floor().getY() + 2 ? "Мне к тебе не спуститься. Скажи «продолжай», если получится встать рядом." : NO_WAY);
            return;
        }
        if (todo.step() != 0) reached = true;
        c.getNavigation().stop();
        if (todo.dig()) dig(level, todo.cell());
        else place(level, todo.cell());
    }

    private boolean replan(ServerLevel level, ServerPlayer player) {
        Choice again = choose(level, player, plan.floor());
        if (again.plan() == null) return false;
        plan = again.plan();
        asked = false;
        return true;
    }

    /** Other stairs from where the player stands now, clear of their body; false once a step stands or there is no other place. */
    private boolean elsewhere(ServerLevel level, ServerPlayer player) {
        for (int i = 1; i <= plan.steps(); i++) if (solid(level, plan.step(i))) return false;
        BlockPos floor = floorOf(level, player);
        Plan other = floor == null ? null : choose(level, player, floor, true).plan();
        if (other == null) return false;
        plan = other;
        asked = started = reached = down = false;
        toward = null;
        return true;
    }

    /** Standing in the middle of the cell: at its edge his body is in the step beside, which then takes no block. */
    private boolean on(BlockPos cell) {
        return c.onGround() && c.blockPosition().equals(cell) && Math.abs(c.getX() - cell.getX() - .5) < .18 && Math.abs(c.getZ() - cell.getZ() - .5) < .18;
    }

    private BlockPos stand(int step) {
        if (step == 0) return plan.approach();
        if (down) return step == plan.steps() ? plan.top() : plan.step(step + 1).above();
        return step == 1 ? plan.approach() : plan.step(step - 1).above();
    }

    private CompanionTravel.Step walk(BlockPos to) {
        double dx = to.getX() + .5 - c.getX(), dz = to.getZ() + .5 - c.getZ();
        if (dx * dx + dz * dz < 2.3 && Math.abs(to.getY() - c.getY()) <= 1.2) {
            c.getNavigation().stop();
            c.getMoveControl().setWantedPosition(to.getX() + .5, to.getY(), to.getZ() + .5, 1);
        } else return c.travel().toward(to, 1);
        return CompanionTravel.Step.WALKING;
    }

    /** True once the bag holds all the blocks left to place; until then he digs them by the player, or says how many are missing. */
    private boolean supplied(ServerLevel level) {
        int blocks = cost(level, plan).blocks(), have = CompanionSeal.available(c);
        ServerPlayer player = c.getOwnerPlayer();
        if (have >= blocks && quarry == null) {
            started = true;
            return true;
        }
        // In the Nether what he would dig is no block he builds with.
        if (have < blocks && level.dimension() != Level.NETHER) {
            if (quarry == null) {
                quarry = new CompanionBridgeStone(c);
                quarry.start(level);
                // Never under the floor the player stands on.
                quarry.noLowerThan(plan.floor().getY());
            }
            // What he dug and has not yet picked up is waited for: the arm may run out of blocks before they are in the bag.
            if (++gathering < GATHER_TICKS && (quarry.tick(level) || c.loot.hasPending())) return false;
        }
        // What he dug may have been the wall or the very floor he was to build from: planned anew from the same floor of the player.
        if (quarry != null) {
            quarry.stop();
            quarry = null;
            replan(level, player);
            if (cost(level, plan) == null) { finish("Дальше что-то мешает, ступеньки так и оставлю."); return false; }
            blocks = cost(level, plan).blocks();
            have = CompanionSeal.available(c);
            if (have >= blocks) return false;
        }
        gathering = 0;
        halt("Не хватает блоков на ступеньки: нужно " + blocks + ", а у меня " + have + ". Дай ещё " + (blocks - have)
                + " булыжника или земли и скажи «продолжай».");
        return false;
    }

    private void dig(ServerLevel level, BlockPos cell) {
        BlockState state = level.getBlockState(cell);
        if (!diggable(level, new CompanionDigging(c, level, true), cell)) { finish("Дальше мешает то, что ломать не буду. Ступеньки так и оставлю."); return; }
        breaking = cell;
        c.takeToolForBlock(state);
        ItemStack tool = c.getMainHandItem();
        if (!c.dirtBreaking.tick(level, cell)) return;
        var drops = CompanionTools.drops(state, level, cell, null, c, tool);
        c.dirtBreaking.reset();
        breaking = null;
        if (!((CompanionNavigation) c.getNavigation()).breakOwn(cell, () -> level.destroyBlock(cell, false, c, 512))) return;
        c.loot.broke(cell);
        CompanionTools.wearOnBreak(tool, level, state, cell, c);
        c.dropHarvest(cell, drops);
        c.putToolAway();
        stuck = 0;
    }

    private void place(ServerLevel level, BlockPos cell) {
        if (lavaNear(level, cell)) { finish(LAVA); return; }
        c.getLookControl().setLookAt(cell.getX() + .5, cell.getY() + .5, cell.getZ() + .5, 30, 40);
        switch (CompanionSeal.plug(c, cell)) {
            case PLACED -> { cooldown = PLACE_TICKS; stuck = blocked = 0; }
            case NO_BLOCK -> { started = false; }
            case OUT_OF_REACH -> { if (++stuck > STUCK_TICKS) halt("Не дотянуться до следующей ступеньки. Скажи «продолжай», попробую ещё."); }
            case OCCUPIED -> {
                if (level.getEntitiesOfClass(LivingEntity.class, new AABB(cell)).isEmpty()) { finish("Дальше что-то мешает, ступеньки так и оставлю."); return; }
                ServerPlayer player = c.getOwnerPlayer();
                boolean them = player != null && player.getBoundingBox().intersects(new AABB(cell));
                // Before the first step they are not asked to move (he may have pushed them there himself on his way): the stairs go elsewhere.
                if (them && blocked == 10 && moved < 3 && elsewhere(level, player)) { moved++; blocked = 0; return; }
                if (blocked++ == 20) c.autonomySay(them ? "Отойди чуть со ступеньки, а то придавлю." : "Тут кто-то стоит на месте ступеньки, жду, пока отойдёт.");
                if (blocked > BODY_TICKS) halt(them ? "Ты стоишь там, где нужна ступенька. Отойди на пару шагов и скажи «продолжай»."
                        : "Место под ступеньку всё ещё занято. Как освободится, скажи «продолжай».");
            }
        }
    }

    /** Up on the top and off the way, until the player is up too. */
    private void stepAside(ServerLevel level, ServerPlayer player) {
        BlockPos top = plan.top(), aside = top;
        for (Direction side : new Direction[]{plan.wall(), plan.run().getClockWise(), plan.run()}) {
            BlockPos beside = top.relative(side);
            if (standable(level, beside)) { aside = beside; break; }
        }
        if (!c.blockPosition().equals(aside)) walk(aside);
        else {
            c.getNavigation().stop();
            c.getLookControl().setLookAt(player, 30, 30);
        }
        if (upThere(player) || ++up > UP_TICKS) finish(null);
    }

    private static String side(ServerPlayer player, BlockPos step) {
        Direction look = player.getDirection();
        double dx = step.getX() + .5 - player.getX(), dz = step.getZ() + .5 - player.getZ();
        double ahead = dx * look.getStepX() + dz * look.getStepZ(), right = dx * look.getClockWise().getStepX() + dz * look.getClockWise().getStepZ();
        return Math.abs(ahead) >= Math.abs(right) ? ahead >= 0 ? "перед тобой" : "за спиной" : right > 0 ? "справа" : "слева";
    }

    /** The first thing left undone, in the order he does them: from the floor up, or from the top down. */
    private Todo next(ServerLevel level) {
        List<Todo> floor = new ArrayList<>();
        for (int h = 2; h >= 0; h--) if (!clear(level, plan.approach().above(h))) floor.add(new Todo(0, plan.approach().above(h), true));
        if (!down && !floor.isEmpty()) return floor.getFirst();
        for (int k = 0; k < plan.steps(); k++) {
            int i = down ? plan.steps() - k : k + 1;
            BlockPos cell = plan.step(i);
            for (int h = 3; h >= 1; h--) if (!clear(level, cell.above(h))) return new Todo(i, cell.above(h), true);
            if (solid(level, cell)) continue;
            return new Todo(i, needsSupport(level, cell) && !down ? cell.below() : cell, false);
        }
        return floor.isEmpty() ? null : floor.getFirst();
    }

    private Choice choose(ServerLevel level, ServerPlayer player, BlockPos floor) { return choose(level, player, floor, false); }

    /** {@code clearOfThem}: only stairs whose low steps do not touch the player where they stand. */
    private Choice choose(ServerLevel level, ServerPlayer player, BlockPos floor, boolean clearOfThem) {
        Set<BlockPos> pit = pit(level, floor);
        CompanionDigging rules = new CompanionDigging(c, level, true);
        Direction look = player.getDirection();
        boolean wall = false, high = false, lava = false;
        Plan lump = null;
        double lumpScore = 0;
        for (Direction d : new Direction[]{look, look.getClockWise(), look.getCounterClockWise(), look.getOpposite()}) {
            Plan best = null;
            double score = 0;
            for (int o = -ASIDE; o <= ASIDE; o++) {
                BlockPos end = floor.relative(d.getClockWise(), o);
                for (int k = 0; k < WALL_WITHIN && clear(level, end.relative(d)); k++) end = end.relative(d);
                if (!pit.contains(end) || clear(level, end.relative(d))) continue;
                // The first place to stand that leads on; a lump of two blocks or a niche serves only where nothing else does.
                int rise = 0, dead = 0;
                for (int h = 0; h <= MAX_RISE && rise == 0; h++) {
                    BlockPos up = end.relative(d).above(h);
                    if (!standable(level, up)) continue;
                    if (leadsOn(level, up)) rise = h;
                    else if (dead == 0) dead = h;
                }
                boolean real = rise != 0;
                if (!real) rise = dead;
                if (rise == 0) { high |= solid(level, end.relative(d).above(MAX_RISE)); continue; }
                if (rise < 2) continue;
                wall = true;
                for (Direction run : new Direction[]{d.getClockWise(), d.getCounterClockWise(), d}) {
                    Plan bare = new Plan(floor, end, d, run, rise, null);
                    if (clearOfThem && touches(bare, player)) continue;
                    BlockPos first = bare.step(1);
                    for (Direction from : new Direction[]{run.getOpposite(), d.getOpposite(), d, run}) {
                        BlockPos approach = first.relative(from);
                        if (!pit.contains(approach) || onStairs(bare, approach)) continue;
                        Plan tried = new Plan(floor, end, d, run, rise, approach);
                        if (!reaches(pit, tried)) continue;
                        Cost cost = cost(level, tried);
                        if (cost == null) continue;
                        if (cost.digs() > 0 && !digsAllowed(level, rules, tried)) continue;
                        if (cost.digs() > MAX_DIGS) continue;
                        if (lavaBeside(level, tried)) { lava = true; continue; }
                        double s = cost.blocks() + cost.digs() + Math.sqrt(floor.distSqr(end)) + (onStairs(tried, floor) ? 50 : 0);
                        if (!real) {
                            if (lump == null || s < lumpScore) { lump = tried; lumpScore = s; }
                        } else if (best == null || s < score) { best = tried; score = s; }
                        break;
                    }
                }
            }
            if (best != null) return new Choice(best, null);
        }
        if (lump != null) return new Choice(lump, null);
        if (lava) return new Choice(null, LAVA);
        if (!wall && high) return new Choice(null, "Тут стены выше десяти блоков, такие ступеньки не построю.");
        if (!wall) return new Choice(null, "Рядом не вижу уступа, на который нельзя запрыгнуть: ступеньки тут не нужны.");
        if (pit.size() <= 4) return new Choice(null, "Тут узкий колодец, ступеньки не поместятся. Расширь яму хотя бы на несколько блоков и скажи ещё раз.");
        return new Choice(null, "Не нашёл места под ступеньки: мешают стены, потолок или чья-то постройка. Встань в другом месте и скажи ещё раз.");
    }

    /** The player gets from where they stand to the foot of the stairs round the two steps low enough to be in the way of a body. */
    private static boolean reaches(Set<BlockPos> pit, Plan plan) {
        Set<BlockPos> seen = new HashSet<>();
        var queue = new ArrayDeque<BlockPos>();
        seen.add(plan.floor());
        queue.add(plan.floor());
        while (!queue.isEmpty()) {
            BlockPos at = queue.poll();
            if (at.equals(plan.approach())) return true;
            for (Direction side : Direction.Plane.HORIZONTAL) {
                BlockPos beside = at.relative(side);
                boolean barred = false;
                for (int i = 1; i <= Math.min(2, plan.steps()); i++) barred |= plan.step(i).getX() == beside.getX() && plan.step(i).getZ() == beside.getZ();
                if (!barred && pit.contains(beside) && seen.add(beside)) queue.add(beside);
            }
        }
        return false;
    }

    /** From {@code top} a few cells can be walked, up or down one: somewhere to get to. */
    private static boolean leadsOn(ServerLevel level, BlockPos top) {
        Set<BlockPos> seen = new HashSet<>();
        var queue = new ArrayDeque<BlockPos>();
        seen.add(top);
        queue.add(top);
        while (!queue.isEmpty() && seen.size() < 8) {
            BlockPos at = queue.poll();
            for (Direction side : Direction.Plane.HORIZONTAL) for (int h = -1; h <= 1; h++) {
                BlockPos beside = at.relative(side).above(h);
                if (standable(level, beside) && seen.add(beside)) queue.add(beside);
            }
        }
        return seen.size() >= 8;
    }

    private static boolean onStairs(Plan plan, BlockPos cell) {
        for (int i = 1; i <= plan.steps(); i++) if (plan.step(i).getX() == cell.getX() && plan.step(i).getZ() == cell.getZ()) return true;
        return false;
    }

    private static boolean touches(Plan plan, ServerPlayer player) {
        for (int i = 1; i <= Math.min(2, plan.steps()); i++) if (player.getBoundingBox().intersects(new AABB(plan.step(i)))) return true;
        return false;
    }

    /** Null: a cell of it takes no block. Digs are counted here and judged by {@link #digsAllowed}. */
    private static Cost cost(ServerLevel level, Plan plan) {
        int blocks = 0, digs = 0;
        boolean attached = true;
        for (int i = 1; i <= plan.steps(); i++) {
            BlockPos cell = plan.step(i);
            if (!solid(level, cell)) {
                if (!takes(level, cell)) return null;
                blocks++;
                if (needsSupport(level, cell)) {
                    attached = false;
                    if (!takes(level, cell.below())) return null;
                    blocks++;
                }
            }
            for (int h = 1; h <= 3; h++) if (!clear(level, cell.above(h))) digs++;
        }
        if (plan.approach() != null) for (int h = 0; h < 3; h++) if (!clear(level, plan.approach().above(h))) digs++;
        return new Cost(blocks, digs, attached);
    }

    private static boolean digsAllowed(ServerLevel level, CompanionDigging rules, Plan plan) {
        for (int i = 1; i <= plan.steps(); i++) for (int h = 1; h <= 3; h++) {
            BlockPos cell = plan.step(i).above(h);
            if (!clear(level, cell) && !diggable(level, rules, cell)) return false;
        }
        for (int h = 0; h < 3; h++) if (!clear(level, plan.approach().above(h)) && !diggable(level, rules, plan.approach().above(h))) return false;
        return true;
    }

    private static boolean diggable(ServerLevel level, CompanionDigging rules, BlockPos cell) {
        return rules.mayBreak(cell, level.getBlockState(cell), false) && !(level.getBlockState(cell.above()).getBlock() instanceof FallingBlock);
    }

    private static boolean lavaBeside(ServerLevel level, Plan plan) {
        for (int i = 1; i <= plan.steps(); i++) for (int h = -1; h <= 3; h++) if (lavaNear(level, plan.step(i).above(h))) return true;
        return lavaNear(level, plan.approach()) || lavaNear(level, plan.top());
    }

    private static boolean lavaNear(ServerLevel level, BlockPos cell) {
        if (level.getFluidState(cell).is(FluidTags.LAVA)) return true;
        for (Direction side : Direction.values()) if (level.getFluidState(cell.relative(side)).is(FluidTags.LAVA)) return true;
        return false;
    }

    /** Air, a plant or water: not a waterlogged chest or fence, not on top of a chest or a furnace, and no door by it. */
    private static boolean takes(ServerLevel level, BlockPos cell) {
        if (!CompanionSeal.replaceable(level, cell) || level.getFluidState(cell).is(FluidTags.LAVA) || level.getBlockState(cell).getBlock() instanceof DoorBlock) return false;
        BlockState state = level.getBlockState(cell);
        if (state.hasProperty(BlockStateProperties.WATERLOGGED) && !state.canBeReplaced() || level.getBlockState(cell.below()).hasBlockEntity()) return false;
        for (Direction side : Direction.Plane.HORIZONTAL) for (int h = -1; h <= 1; h++)
            if (level.getBlockState(cell.relative(side).above(h)).getBlock() instanceof DoorBlock) return false;
        return true;
    }

    private static boolean needsSupport(ServerLevel level, BlockPos cell) {
        if (solid(level, cell.below())) return false;
        for (Direction side : Direction.Plane.HORIZONTAL) if (solid(level, cell.relative(side))) return false;
        return true;
    }

    private static boolean solid(ServerLevel level, BlockPos cell) {
        return Block.isShapeFullBlock(level.getBlockState(cell).getCollisionShape(level, cell));
    }

    /** Nothing in the way of a body; water is no obstacle. */
    private static boolean clear(ServerLevel level, BlockPos cell) {
        return level.hasChunkAt(cell) && level.getBlockState(cell).getCollisionShape(level, cell).isEmpty()
                && !level.getFluidState(cell).is(FluidTags.LAVA) && !level.getBlockState(cell).is(BlockTags.FIRE);
    }

    private static boolean standable(ServerLevel level, BlockPos cell) {
        return clear(level, cell) && clear(level, cell.above()) && solid(level, cell.below());
    }

    /** The cell he stands in: on the ground, or on the bed of shallow water. */
    private static BlockPos floorOf(ServerLevel level, ServerPlayer player) {
        BlockPos feet = BlockPos.containing(player.getX(), player.getY() + .2, player.getZ());
        if (player.isInWater()) for (int i = 0; i < 3 && clear(level, feet.below()); i++) feet = feet.below();
        else if (!player.onGround()) return null;
        return feet;
    }

    /** The open floor the player can walk over, on his level. */
    private static Set<BlockPos> pit(ServerLevel level, BlockPos floor) {
        Set<BlockPos> seen = new HashSet<>();
        var queue = new ArrayDeque<BlockPos>();
        seen.add(floor);
        queue.add(floor);
        while (!queue.isEmpty() && seen.size() < 300) {
            BlockPos at = queue.poll();
            for (Direction side : Direction.Plane.HORIZONTAL) {
                BlockPos beside = at.relative(side);
                if (beside.distManhattan(floor) <= 12 && clear(level, beside) && clear(level, beside.above())
                        && !level.getBlockState(beside.below()).getCollisionShape(level, beside.below()).isEmpty() && seen.add(beside)) queue.add(beside);
            }
        }
        return seen;
    }

    void save(CompoundTag tag) {
        if (!active()) return;
        CompoundTag lift = new CompoundTag();
        lift.putLong("Floor", plan.floor().asLong());
        lift.putLong("End", plan.end().asLong());
        lift.putLong("Approach", plan.approach().asLong());
        lift.putInt("Wall", plan.wall().get2DDataValue());
        lift.putInt("Run", plan.run().get2DDataValue());
        lift.putInt("Rise", plan.rise());
        lift.putString("Dimension", dimension);
        tag.put("Lift", lift);
    }

    /** Loaded put aside: the player says «продолжай». */
    void load(CompoundTag tag) {
        pause();
        plan = null;
        done = false;
        if (!tag.contains("Lift")) return;
        CompoundTag lift = tag.getCompound("Lift");
        plan = new Plan(BlockPos.of(lift.getLong("Floor")), BlockPos.of(lift.getLong("End")), Direction.from2DDataValue(lift.getInt("Wall")),
                Direction.from2DDataValue(lift.getInt("Run")), lift.getInt("Rise"), BlockPos.of(lift.getLong("Approach")));
        dimension = lift.getString("Dimension");
    }

    /** His legs while the staircase is built; a fight comes first. */
    private final class HoldGoal extends Goal {
        HoldGoal() { setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK)); }
        @Override public boolean canUse() {
            // What he dug for the steps is picked up by the goal of pickups. It takes its target only once it runs, so it is let through before that.
            return running() && c.getTarget() == null && !c.recovery.active() && !c.recovery.canStart() && !(quarry != null && c.loot.chases());
        }
        @Override public boolean requiresUpdateEveryTick() { return true; }
        @Override public void start() { c.getNavigation().stop(); c.travel().reset(); }
        @Override public void tick() { if (c.level() instanceof ServerLevel level) CompanionLift.this.tick(level); }
        /** Taken off it in the middle of a swing: no cracks are left on the block. */
        @Override public void stop() {
            if (breaking == null && quarry == null) return;
            c.dirtBreaking.reset();
            c.putToolAway();
            breaking = null;
        }
    }
}
