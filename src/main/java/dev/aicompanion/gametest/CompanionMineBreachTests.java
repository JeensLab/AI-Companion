package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionSeal;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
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
import java.util.List;
import java.util.Set;

import static dev.aicompanion.gametest.CompanionMineArena.CENTER;
import static dev.aicompanion.gametest.CompanionMineArena.GROUND;
import static dev.aicompanion.gametest.CompanionMineArena.TIMEOUT;
import static dev.aicompanion.gametest.CompanionMineArena.mountain;
import static dev.aicompanion.gametest.CompanionMineArena.rel;
import static dev.aicompanion.gametest.CompanionMineArena.report;
import static dev.aicompanion.gametest.CompanionMineArena.rig;
import static dev.aicompanion.gametest.CompanionMineArena.start;

/**
 * A breach the order ends on stays open, and the report and the answer to «стоп» say so (ticket 289). The two caves of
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
