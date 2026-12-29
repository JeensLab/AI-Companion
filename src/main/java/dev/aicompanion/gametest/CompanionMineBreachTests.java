package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionMineSite;
import dev.aicompanion.entity.CompanionSeal;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

import static dev.aicompanion.gametest.CompanionMineArena.CENTER;
import static dev.aicompanion.gametest.CompanionMineArena.GROUND;
import static dev.aicompanion.gametest.CompanionMineArena.TIMEOUT;
import static dev.aicompanion.gametest.CompanionMineArena.carveMine;
import static dev.aicompanion.gametest.CompanionMineArena.mountain;
import static dev.aicompanion.gametest.CompanionMineArena.rel;
import static dev.aicompanion.gametest.CompanionMineArena.report;
import static dev.aicompanion.gametest.CompanionMineArena.rig;
import static dev.aicompanion.gametest.CompanionMineArena.start;

/**
 * A breach the order ends on stays open, the report and the answer to «стоп» say so, and the next descent plugs it (ticket 289). The two caves of
 * {@link CompanionMineTwoCavesTests}: step 8 of the stairs opens one on each side.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionMineBreachTests {
    private static final int STEP = 8;
    private static final BlockPos FEET = new BlockPos(CENTER, GROUND + 1 - STEP, CENTER - STEP);
    private static final BlockPos FIRST = FEET.above().west(), SECOND = FEET.east(), HOLE = FEET.west();
    private static final String LEFT = "остался открытым";

    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aStopAfterTheFirstPlugTellsOfTheSecondCave(GameTestHelper h) {
        mountain(h, false);
        for (BlockPos cell : new BlockPos[]{FIRST, FIRST.west(), SECOND, SECOND.east()}) h.setBlock(cell, Blocks.AIR);
        CompanionEntity c = rig(h);
        long id = start(h, c, 1);
        h.succeedWhen(() -> {
            h.assertTrue(!h.getBlockState(FIRST).isAir(), "Not yet: " + report(c));
            c.stopGatheringForPlayer();
            h.assertTrue(h.getBlockState(SECOND).isAir(), "SETUP: the second cave was plugged before the stop");
            String said = c.workResult(id).message();
            h.assertTrue(said.contains(LEFT), "The stop says nothing of the open breach: " + said);
        });
    }

    /** The way back from the look over a cave is shut: the order ends there, and says the breach is open. */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aLostWayBackFromACaveTellsOfTheOpenBreach(GameTestHelper h) {
        mountain(h, false);
        for (int i = 0; i <= 9; i++) for (int y = 0; y < 2; y++) h.setBlock(FIRST.west(i).above(y), Blocks.AIR);
        CompanionEntity c = rig(h);
        long id = start(h, c, 1);
        h.onEachTick(() -> {
            if (c.expeditionCavePhase().equals("EXPLORE") && rel(h, c.blockPosition()).getX() <= FIRST.getX() - 4) {
                for (int y = 0; y < 2; y++) h.setBlock(FIRST.west(2).above(y), Blocks.BEDROCK);
            }
        });
        h.succeedWhen(() -> {
            h.assertTrue(!c.isGatheringTask() && !c.isWorking() && c.workResult(id) != null, "Still at work: " + report(c));
            String said = c.workResult(id).message();
            h.assertTrue(said.contains("Не смог вернуться из пещеры"), "SETUP: " + said);
            h.assertTrue(said.contains(LEFT), "Nothing of the open breach: " + said);
        });
    }

    /**
     * A chicken keeps the upper cell of the breach from being plugged, and the lower one opens again and again, so the cave holds him
     * until the reserve for it is out: the order ends by time and says the breach is open.
     */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void theTimeReserveOfACaveRunningOutTellsOfTheOpenBreach(GameTestHelper h) {
        mountain(h, false);
        for (BlockPos cell : new BlockPos[]{FIRST, FIRST.below(), FIRST.west()}) h.setBlock(cell, Blocks.AIR);
        Mob chicken = h.spawn(EntityType.CHICKEN, FIRST);
        chicken.setNoAi(true);
        chicken.setPersistenceRequired();
        CompanionEntity c = rig(h);
        long id = start(h, c, 1);
        int[] since = {-1};
        h.onEachTick(() -> {
            if (!c.isGatheringTask()) return;
            if (since[0] < 0) {
                if (!c.expeditionCavePhase().equals("SEAL")) return;
                c.expireExpeditionStep();
            }
            for (int slot = 0; CompanionSeal.available(c) < 8 && slot < c.getContainerSize(); slot++) {
                if (c.getItem(slot).isEmpty()) c.setItem(slot, new ItemStack(Blocks.COBBLESTONE, 64));
            }
            if (++since[0] % 100 == 0) h.setBlock(FIRST.below(), Blocks.AIR);
        });
        h.succeedWhen(() -> {
            h.assertTrue(since[0] >= 0 && !c.isGatheringTask() && !c.isWorking() && c.workResult(id) != null, "Still at work: " + report(c));
            String said = c.workResult(id).message();
            h.assertTrue(said.contains("Время вылазки вышло") && since[0] >= 1100 && h.getBlockState(FIRST).isAir(), "SETUP, ticks " + since[0] + ": " + said);
            h.assertTrue(said.contains(LEFT), "Nothing of the open breach: " + said);
        });
    }

    /** The next descent plugs the breach the stopped order left, with a block of his bag and no look into the cave; a hole the player made stays. */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void theNextDescentPlugsTheBreachLeftOpen(GameTestHelper h) {
        nextDescent(h, c -> { });
    }

    /** The same through a save and a load; a save from before the list loads with none. */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aSavedBreachIsPluggedAfterALoad(GameTestHelper h) {
        nextDescent(h, c -> {
            CompoundTag tag = new CompoundTag();
            c.mineSite().save(tag);
            CompoundTag old = tag.copy();
            old.getCompound(CompanionMineSite.KEY).remove("Breaches");
            c.mineSite().load(old);
            h.assertTrue(c.mineSite().exists() && c.mineSite().breaches.cells().isEmpty(), "SETUP: the old save");
            c.mineSite().load(tag);
        });
    }

    /** With an empty bag he takes stone from the wall for it, as for a cave met the first time, and still does not look into it. */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void withNoBlockHeCutsStoneForTheBreach(GameTestHelper h) {
        // The bag stays empty of sealing blocks until he goes for stone: what he digs on the way would else plug it in passing.
        CompanionEntity[] empty = {null};
        h.onEachTick(() -> {
            CompanionEntity c = empty[0];
            if (c == null) return;
            if (c.expeditionCavePhase().equals("STOCK")) { empty[0] = null; return; }
            for (int slot = 0; slot < c.getContainerSize(); slot++) if (CompanionSeal.seals(c.getItem(slot))) c.setItem(slot, ItemStack.EMPTY);
        });
        nextDescent(h, c -> empty[0] = c);
    }

    /** The order is stopped while he looks over the cave, and the next one starts with him in it: the plug is not laid between him and his stairs. */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void heDoesNotPlugHisWayOutOfTheCave(GameTestHelper h) {
        mountain(h, false);
        for (int i = 0; i <= 9; i++) for (int y = 0; y < 2; y++) h.setBlock(FIRST.west(i).above(y), Blocks.AIR);
        CompanionEntity c = rig(h);
        start(h, c, 1);
        boolean[] stopped = {false}, shut = {false};
        h.onEachTick(() -> {
            if (!stopped[0]) {
                if (!c.expeditionCavePhase().equals("EXPLORE") || rel(h, c.blockPosition()).getX() > FIRST.getX() - 1) return;
                stopped[0] = true;
                c.stopGatheringForPlayer();
                h.assertTrue(c.mineSite().breaches.cells().contains(h.absolutePos(FIRST)), "SETUP: not remembered: " + c.mineSite().breaches.cells());
                start(h, c, 1);
            } else if (!h.getBlockState(FIRST).isAir() && rel(h, c.blockPosition()).getX() < FIRST.getX()) shut[0] = true;
        });
        h.succeedWhen(() -> {
            h.assertTrue(!shut[0], "He plugged the breach from the cave side: " + report(c));
            h.assertTrue(stopped[0] && rel(h, c.blockPosition()).getY() <= FEET.getY() - 3 && !h.getBlockState(FIRST).isAir(), "Not past yet: " + report(c));
        });
    }

    /**
     * The mine starts again where he stands in the cave, two blocks from the breach: that cell is then the new entrance, and a plug would
     * shut him off from his old stairs. The breach is forgotten and left open.
     */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aMineStartedAgainInTheCaveLeavesTheBreachOpen(GameTestHelper h) {
        mountain(h, false);
        for (int i = 0; i <= 9; i++) for (int y = 0; y < 2; y++) h.setBlock(FIRST.west(i).above(y), Blocks.AIR);
        CompanionEntity c = rig(h);
        start(h, c, 1);
        int[] since = {-1};
        boolean[] shut = {false};
        h.onEachTick(() -> {
            if (since[0] >= 0) {
                since[0]++;
                shut[0] |= !h.getBlockState(FIRST).isAir();
                return;
            }
            if (!c.expeditionCavePhase().equals("EXPLORE") || rel(h, c.blockPosition()).getX() != FIRST.getX() - 2) return;
            since[0] = 0;
            c.stopGatheringForPlayer();
            h.assertTrue(c.mineSite().breaches.cells().contains(h.absolutePos(FIRST)), "SETUP: not remembered: " + c.mineSite().breaches.cells());
            start(h, c, 1);
            restart(c, h.getLevel());
        });
        h.succeedWhen(() -> {
            // A few ticks: from the new entrance he is on his way down, where a remembered breach is plugged.
            h.assertTrue(since[0] >= 5, "Not yet: " + report(c));
            h.assertTrue(!shut[0], "He plugged the breach: " + report(c));
            h.assertTrue(c.mineSite().breaches.cells().isEmpty(), "Still listed: " + c.mineSite().breaches.cells());
        });
    }

    /** What the expedition does when its stairs are lost: the mine begins again at his feet. */
    private static void restart(CompanionEntity c, ServerLevel level) {
        Object expedition = field(field(c, "work"), "expedition");
        try {
            Method method = expedition.getClass().getDeclaredMethod("restartAt", ServerLevel.class, BlockPos.class, Direction.class, int.class);
            method.setAccessible(true);
            method.invoke(expedition, level, c.blockPosition(), Direction.NORTH, 0);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** A remembered cell that has become his stairs or a tunnel since is no breach: it is dropped, not plugged. */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aCellHisMineTookOverIsNotPlugged(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = rig(h);
        List<BlockPos> stairs = carveMine(h, c, 2);
        BlockPos step = stairs.get(4).above(), tunnel = c.mineSite().foot().west().above();
        CompoundTag tag = new CompoundTag();
        c.mineSite().save(tag);
        tag.getCompound(CompanionMineSite.KEY).putLongArray("Breaches", new long[]{step.asLong(), tunnel.asLong()});
        c.mineSite().load(tag);
        start(h, c, 1);
        boolean[] plugged = {false};
        h.onEachTick(() -> {
            if (!h.getLevel().getBlockState(step).isAir() || !h.getLevel().getBlockState(tunnel).isAir()) plugged[0] = true;
        });
        h.succeedWhen(() -> {
            h.assertTrue(!plugged[0], "His own mine was plugged: " + report(c));
            h.assertTrue(c.mineSite().breaches.cells().isEmpty(), "Still listed: " + c.mineSite().breaches.cells() + " " + report(c));
        });
    }

    /** A breach left beside a step already dug, and an empty bag: passing it he cuts stone from the wall where he stands and plugs it. */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void passingWithAnEmptyBagHeCutsStoneForIt(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = rig(h);
        BlockPos hole = carveMine(h, c, 0).get(4).west();
        cave(h, hole, 2);
        remember(c, hole);
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (CompanionSeal.seals(c.getItem(slot))) c.setItem(slot, ItemStack.EMPTY);
        start(h, c, 1);
        h.succeedWhen(() -> {
            h.assertTrue(!h.getLevel().getBlockState(hole).isAir(), "Still open: " + report(c));
            h.assertTrue(c.mineSite().breaches.cells().isEmpty(), "Still listed: " + c.mineSite().breaches.cells());
        });
    }

    /** A torch standing in the breach itself is broken and the plug laid, as for a cave met the first time. */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aTorchInTheBreachIsTakenOut(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = rig(h);
        BlockPos hole = carveMine(h, c, 0).get(4).west();
        cave(h, hole, 2);
        h.getLevel().setBlockAndUpdate(hole, Blocks.TORCH.defaultBlockState());
        remember(c, hole);
        start(h, c, 1);
        h.succeedWhen(() -> {
            h.assertTrue(h.getLevel().getBlockState(hole).is(Blocks.COBBLESTONE), "Not plugged: " + h.getLevel().getBlockState(hole) + " " + report(c));
            h.assertTrue(c.mineSite().breaches.cells().isEmpty(), "Still listed: " + c.mineSite().breaches.cells());
        });
    }

    /** Three blocks from his stairs is plugged in passing, four is not, though both are in reach and in sight. */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void threeBlocksIsNearAndFourIsNot(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = rig(h);
        List<BlockPos> stairs = carveMine(h, c, 0);
        BlockPos near = stairs.get(8).west(3), far = stairs.get(3).west(4);
        cave(h, stairs.get(8).west(), 3);
        cave(h, stairs.get(3).west(), 4);
        remember(c, near, far);
        start(h, c, 1);
        h.succeedWhen(() -> {
            h.assertTrue(c.blockPosition().getY() <= stairs.get(11).getY(), "Not past yet: " + report(c));
            h.assertTrue(!h.getLevel().getBlockState(near).isAir(), "Three blocks off, left open: " + report(c));
            h.assertTrue(h.getLevel().getBlockState(far).isAir() && c.mineSite().breaches.cells().contains(far), "Four blocks off: " + h.getLevel().getBlockState(far));
        });
    }

    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aBreachBesideATunnelIsPlugged(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = rig(h);
        carveMine(h, c, 6);
        BlockPos hole = c.mineSite().foot().west(4).south();
        cave(h, hole, 1);
        remember(c, hole);
        start(h, c, 1);
        h.succeedWhen(() -> {
            h.assertTrue(!h.getLevel().getBlockState(hole).isAir(), "Still open: " + report(c));
            h.assertTrue(c.mineSite().breaches.cells().isEmpty(), "Still listed: " + c.mineSite().breaches.cells());
        });
    }

    /** A cell left open that the mine took over since is air of his own: «стоп» tells of no breach there. */
    @GameTest(batch = "mine_core", template = "marathon_cave")
    public static void aCellOfHisOwnMineIsNotToldAsABreach(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = rig(h);
        c.setNoAi(true);
        List<BlockPos> stairs = carveMine(h, c, 2);
        String said = told(c, stairs.get(4).above(), c.mineSite().foot().west());
        h.assertTrue(said.isEmpty(), "His own mine told as a breach: " + said);
        h.succeed();
    }

    /** With no block and none to be had the cave sends him up: a cave that drove him up is not come back to (#105, BRCH5). */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aCaveThatDroveHimUpBareHandedIsNotComeBackTo(GameTestHelper h) {
        mountain(h, false);
        for (BlockPos cell : new BlockPos[]{HOLE, HOLE.west()}) h.setBlock(cell, Blocks.AIR);
        CompanionEntity c = rig(h);
        long id = start(h, c, 1);
        h.onEachTick(() -> {
            for (int slot = 0; slot < c.getContainerSize(); slot++) if (CompanionSeal.seals(c.getItem(slot))) c.setItem(slot, ItemStack.EMPTY);
        });
        h.succeedWhen(() -> {
            Object expedition = field(field(c, "work"), "expedition");
            String stage = (String) call(expedition, "stageName"), notes = field(field(expedition, "cave"), "notes").toString();
            h.assertTrue(notes.contains("заделывать нечем") && c.expeditionCavePhase().equals("IDLE") && (stage.equals("BACKTRACK") || stage.equals("CLIMB") || stage.equals("RETREAT")), "Not yet: " + stage + " " + notes);
            h.assertTrue(h.getBlockState(HOLE).isAir(), "SETUP: the breach was plugged");
            c.stopGatheringForPlayer();
            h.assertTrue(c.mineSite().breaches.cells().isEmpty(), "To be plugged later: " + c.workResult(id).message());
        });
    }

    /** {@code length} cells of a cave going west from {@code from}, two high. */
    private static void cave(GameTestHelper h, BlockPos from, int length) {
        for (int i = 0; i < length; i++) for (int y = 0; y < 2; y++) h.getLevel().setBlockAndUpdate(from.west(i).above(y), Blocks.AIR.defaultBlockState());
    }

    /** Puts the cells into the mine's record as breaches, the way a save carries them. */
    private static void remember(CompanionEntity c, BlockPos... cells) {
        CompoundTag tag = new CompoundTag();
        c.mineSite().save(tag);
        tag.getCompound(CompanionMineSite.KEY).putLongArray("Breaches", Arrays.stream(cells).mapToLong(BlockPos::asLong).toArray());
        c.mineSite().load(tag);
    }

    /** A cave met badly wounded is very dangerous and sends him up: its breach is not one to come back to. */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aDangerousCaveIsNotComeBackTo(GameTestHelper h) {
        mountain(h, false);
        for (BlockPos cell : new BlockPos[]{HOLE, HOLE.west()}) h.setBlock(cell, Blocks.AIR);
        CompanionEntity c = rig(h);
        long id = start(h, c, 1);
        boolean[] hurt = {false};
        // The step that opens the breach is broken: the cave is judged on the next tick.
        h.onEachTick(() -> {
            if (hurt[0] || !h.getBlockState(FEET).isAir()) return;
            hurt[0] = true;
            c.setHealth(4);
        });
        h.succeedWhen(() -> {
            h.assertTrue(hurt[0] && c.expeditionCavePhase().equals("IDLE"), "Not yet: " + report(c));
            h.assertTrue(h.getBlockState(HOLE).isAir(), "SETUP: the breach was plugged");
            c.stopGatheringForPlayer();
            String said = c.workResult(id).message();
            h.assertTrue(c.mineSite().breaches.cells().isEmpty(), "To be plugged later: " + said);
        });
    }

    /** Stops the first order as the breach at step 8 is open, then starts the next one from the entrance. */
    private static void stopAtBreach(GameTestHelper h, CompanionEntity c, Runnable between) {
        var entrance = c.position();
        start(h, c, 1);
        boolean[] stopped = {false};
        h.onEachTick(() -> {
            if (stopped[0] || c.expeditionCavePhase().equals("IDLE") || !h.getBlockState(HOLE).isAir() || !h.getBlockState(FEET).isAir()) return;
            stopped[0] = true;
            c.stopGatheringForPlayer();
            h.assertTrue(c.mineSite().breaches.cells().contains(h.absolutePos(HOLE)), "SETUP: not remembered: " + c.mineSite().breaches.cells());
            c.moveTo(entrance.x, entrance.y, entrance.z);
            between.run();
            start(h, c, 1);
        });
    }

    private static void nextDescent(GameTestHelper h, Consumer<CompanionEntity> between) {
        mountain(h, false);
        for (BlockPos cell : new BlockPos[]{HOLE, HOLE.west()}) h.setBlock(cell, Blocks.AIR);
        CompanionEntity c = rig(h);
        // A hole of the player's beside step 4 of the stairs.
        BlockPos players = new BlockPos(CENTER - 1, GROUND - 3, CENTER - 4);
        boolean[] second = {false}, looked = {false};
        stopAtBreach(h, c, () -> {
            h.setBlock(players, Blocks.AIR);
            between.accept(c);
            second[0] = true;
        });
        h.onEachTick(() -> {
            if (second[0] && (c.expeditionCavePhase().equals("WAIT") || c.expeditionCavePhase().equals("EXPLORE"))) looked[0] = true;
        });
        h.succeedWhen(() -> {
            h.assertTrue(second[0] && rel(h, c.blockPosition()).getY() <= FEET.getY() - 3, "Not past yet: " + report(c));
            h.assertTrue(h.getBlockState(HOLE).is(Blocks.COBBLESTONE), "The breach is open: " + h.getBlockState(HOLE));
            h.assertTrue(!looked[0], "He went to look into the cave");
            h.assertTrue(c.mineSite().breaches.cells().isEmpty(), "Still listed: " + c.mineSite().breaches.cells());
            h.assertTrue(h.getBlockState(players).isAir(), "The player's hole was closed: " + h.getBlockState(players));
        });
    }

    /** A torch on the step beside a breach he gave up on: it is still open, and the later «стоп» says so. */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aLaterStopTellsOfTheBreachWithATorchBesideIt(GameTestHelper h) {
        laterStop(h, () -> h.setBlock(HOLE.east(), Blocks.TORCH), true);
    }

    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aLaterStopSaysNothingOfABreachPluggedSince(GameTestHelper h) {
        laterStop(h, () -> h.setBlock(HOLE, Blocks.COBBLESTONE), false);
    }

    /** A breach he gave up on (a chicken in it), the stairs dug on, {@code change}, then «стоп»: the answer names it only while it is open. */
    private static void laterStop(GameTestHelper h, Runnable change, boolean told) {
        mountain(h, false);
        for (BlockPos cell : new BlockPos[]{HOLE, HOLE.west()}) h.setBlock(cell, Blocks.AIR);
        Mob chicken = h.spawn(EntityType.CHICKEN, HOLE);
        chicken.setNoAi(true);
        chicken.setPersistenceRequired();
        CompanionEntity c = rig(h);
        long id = start(h, c, 1);
        String[] said = {null};
        boolean[] changed = {false};
        h.succeedWhen(() -> {
            if (said[0] == null) {
                int y = rel(h, c.blockPosition()).getY();
                // While he is still close: ticks pass between the change and the «стоп».
                if (!changed[0] && y <= FEET.getY() - 1 && h.getBlockState(FEET).isAir()) { change.run(); changed[0] = true; }
                h.assertTrue(changed[0] && y <= FEET.getY() - 3, "Not past yet: " + report(c));
                h.assertTrue(h.getBlockState(HOLE).isAir() == told, "SETUP: " + h.getBlockState(HOLE));
                c.stopGatheringForPlayer();
                said[0] = c.workResult(id).message();
            }
            h.assertTrue(said[0].contains("Пролом") == told, "The stop said: " + said[0]);
        });
    }

    /** A wound with the breach not plugged yet (the step is still being dug): he goes up, and the «стоп» on the way says it is open. */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void goingUpFromDangerAmidACaveKeepsTheBreachToTell(GameTestHelper h) {
        mountain(h, false);
        for (BlockPos cell : new BlockPos[]{FIRST, FIRST.west()}) h.setBlock(cell, Blocks.AIR);
        CompanionEntity c = rig(h);
        long id = start(h, c, 1);
        boolean[] hurt = {false};
        h.succeedWhen(() -> {
            if (!hurt[0] && c.expeditionCavePhase().equals("WAIT")) {
                // No food: a meal would let him stay.
                for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(Items.BREAD)) c.setItem(slot, ItemStack.EMPTY);
                c.setHealth(4);
                hurt[0] = true;
            }
            h.assertTrue(hurt[0] && c.expeditionCavePhase().equals("IDLE"), "Not yet: " + report(c));
            h.assertTrue(h.getBlockState(FIRST).isAir(), "SETUP: the breach was plugged");
            c.stopGatheringForPlayer();
            String said = c.workResult(id).message();
            h.assertTrue(said.contains(LEFT), "Nothing of the breach left behind: " + said);
        });
    }

    /** The order ends for want of progress in the middle of a cave: the watchdog's ticks are run off at once. */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void standingWithoutProgressAmidACaveTellsOfTheOpenBreach(GameTestHelper h) {
        mountain(h, false);
        for (BlockPos cell : new BlockPos[]{HOLE, HOLE.west()}) h.setBlock(cell, Blocks.AIR);
        Mob chicken = h.spawn(EntityType.CHICKEN, HOLE);
        chicken.setNoAi(true);
        chicken.setPersistenceRequired();
        CompanionEntity c = rig(h);
        long id = start(h, c, 1);
        h.succeedWhen(() -> {
            h.assertTrue(c.expeditionCavePhase().equals("SEAL"), "Not yet: " + report(c));
            Object work = field(c, "work");
            for (int i = 0; i < 2000 && c.isWorking(); i++) call(work, "stalled");
            String said = c.workResult(id).message();
            h.assertTrue(said.contains("Полторы минуты"), "SETUP: " + said);
            h.assertTrue(said.contains(LEFT), "Nothing of the open breach: " + said);
        });
    }

    /** One breach of any connected shape is told in the singular, two apart in the plural. */
    @GameTest(batch = "mine_core", template = "tall_tree")
    public static void aBreachOfAnyShapeIsOne(GameTestHelper h) {
        CompanionEntity c = rig(h, 16, 6, 16);
        c.setNoAi(true);
        BlockPos base = c.blockPosition().atY(200);
        String bent = told(c, base.above(), base.above(2), base.offset(1, 2, 0), base.offset(1, 1, 0), base.east());
        h.assertTrue(bent.equals(" Пролом в пещеру остался открытым."), "One bent breach told as: " + bent);
        String apart = told(c, base, base.east(2));
        h.assertTrue(apart.equals(" Проломы в пещеру остались открытыми."), "Two breaches told as: " + apart);
        h.succeed();
    }

    /** The same coordinates in another dimension are no breach of his. */
    @GameTest(batch = "mine_core", template = "tall_tree")
    public static void aBreachIsNotToldInAnotherDimension(GameTestHelper h) {
        CompanionEntity here = rig(h, 16, 6, 16);
        here.setNoAi(true);
        // Above the floor of both dimensions, unlike the arena itself.
        BlockPos hole = here.blockPosition().atY(100);
        ServerLevel nether = h.getLevel().getServer().getLevel(Level.NETHER);
        CompanionEntity there = AICompanionMod.COMPANION.get().create(nether);
        BlockState was = nether.getBlockState(hole);
        nether.setBlockAndUpdate(hole, Blocks.AIR.defaultBlockState());
        try {
            h.assertTrue(nether.isLoaded(hole) && !told(here, hole).isEmpty(), "SETUP: no breach to speak of");
            String said = told(there, hole);
            h.assertTrue(said.isEmpty(), "Told in the Nether: " + said);
        } finally {
            nether.setBlockAndUpdate(hole, was);
        }
        h.succeed();
    }

    /** What his expedition says is left open when it has these cells to remember. */
    @SuppressWarnings("unchecked")
    private static String told(CompanionEntity c, BlockPos... cells) {
        Object expedition = field(field(c, "work"), "expedition");
        Set<BlockPos> given = (Set<BlockPos>) field(field(expedition, "cave"), "given");
        given.clear();
        given.addAll(List.of(cells));
        return (String) call(expedition, "leftOpen");
    }

    private static Object field(Object of, String name) {
        try {
            Field field = of.getClass().getDeclaredField(name);
            field.setAccessible(true);
            return field.get(of);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Object call(Object of, String name) {
        try {
            Method method = of.getClass().getDeclaredMethod(name);
            method.setAccessible(true);
            return method.invoke(of);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Two caves open beside the step when he is stopped: the answer speaks of breaches, not of one. */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aStopBesideTwoOpenCavesSpeaksOfBoth(GameTestHelper h) {
        mountain(h, false);
        for (BlockPos cell : new BlockPos[]{FIRST, FIRST.west(), SECOND, SECOND.east()}) h.setBlock(cell, Blocks.AIR);
        CompanionEntity c = rig(h);
        long id = start(h, c, 1);
        h.succeedWhen(() -> {
            h.assertTrue(!c.expeditionCavePhase().equals("IDLE") && h.getBlockState(FEET).isAir() && h.getBlockState(FIRST).isAir(), "Not yet: " + report(c));
            c.stopGatheringForPlayer();
            String said = c.workResult(id).message();
            h.assertTrue(said.contains("Проломы в пещеру остались открытыми."), "Two breaches told as: " + said);
        });
    }
}
