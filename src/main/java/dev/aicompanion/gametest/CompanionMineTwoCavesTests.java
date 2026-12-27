package dev.aicompanion.gametest;

import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionSeal;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import static dev.aicompanion.gametest.CompanionMineArena.CENTER;
import static dev.aicompanion.gametest.CompanionMineArena.GROUND;
import static dev.aicompanion.gametest.CompanionMineArena.TIMEOUT;
import static dev.aicompanion.gametest.CompanionMineArena.mountain;
import static dev.aicompanion.gametest.CompanionMineArena.rel;
import static dev.aicompanion.gametest.CompanionMineArena.report;
import static dev.aicompanion.gametest.CompanionMineArena.rig;
import static dev.aicompanion.gametest.CompanionMineArena.start;

/**
 * One step of the stairs opens two caves, one on each side and at different heights, so that the second opens while he deals with the first
 * (ticket 264). Step 8 of the stairs stands at (24,14,16); its first cell broken is (24,15,16), the second (24,14,16).
 */
@GameTestHolder(dev.aicompanion.AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionMineTwoCavesTests {
    private static final int STEP = 8;
    private static final BlockPos FEET = new BlockPos(CENTER, GROUND + 1 - STEP, CENTER - STEP);
    private static final BlockPos FIRST = FEET.above().west(), SECOND = FEET.east();

    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void plugsBothCavesOfOneStepBeforeSayingSo(GameTestHelper h) { twoCaves(h, true); }

    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void saysTheSecondCaveOfAStepStaysOpenWithNothingToPlugIt(GameTestHelper h) { twoCaves(h, false); }

    /** Two caves of one step take five of the six notes of a report: the word of a later breach he cannot plug is told all the same. */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void tellsOfALaterBreachLeftOpen(GameTestHelper h) {
        mountain(h, false);
        BlockPos later = FIRST.offset(0, -4, -4);
        for (BlockPos cell : new BlockPos[]{FIRST, FIRST.west(), SECOND, SECOND.east(), later, later.west()}) h.setBlock(cell, Blocks.AIR);
        still(h, EntityType.CHICKEN, later);
        CompanionEntity c = rig(h);
        long id = start(h, c, 1);
        // Once per cave: a breach he gave up and took up again tick after tick held him for the whole order (ticket 289).
        int[] plugging = {0};
        String[] was = {""};
        h.onEachTick(() -> {
            String phase = c.expeditionCavePhase();
            if (phase.equals("SEAL") && !phase.equals(was[0])) plugging[0]++;
            was[0] = phase;
            if (rel(h, c.blockPosition()).getY() <= FEET.getY() - 8 && c.isGatheringTask()) c.expireExpeditionStep();
        });
        h.succeedWhen(() -> {
            h.assertTrue(!c.isGatheringTask() && !c.isWorking() && c.workResult(id) != null, "Still at work: " + report(c));
            String said = c.workResult(id).message();
            h.assertTrue(!h.getBlockState(FIRST).isAir() && !h.getBlockState(SECOND).isAir() && h.getBlockState(later).isAir(), "SETUP: " + said);
            h.assertTrue(said.contains("Пролом заделать до конца не вышло."), "The later breach is not told: " + said);
            h.assertTrue(plugging[0] <= 3, "Went back to plugging " + plugging[0] + " times: " + said);
        });
    }

    /** Monsters came while he looked over the first cave: on his way up he plugs the second one, and does not go to look it over. */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aRetreatLooksOverNoSecondCave(GameTestHelper h) {
        mountain(h, false);
        for (BlockPos cell : new BlockPos[]{FIRST, FIRST.west(), SECOND, SECOND.east()}) h.setBlock(cell, Blocks.AIR);
        for (int i = 2; i <= 9; i++) for (int y = 0; y < 2; y++) h.setBlock(FIRST.west(i).above(y), Blocks.AIR);
        for (int i = 1; i <= 5; i++) for (int y = 0; y < 2; y++) h.setBlock(FIRST.west(9).north(i).above(y), Blocks.AIR);
        CompanionEntity c = rig(h);
        start(h, c, 1);
        int[] looks = {0};
        String[] was = {""};
        h.onEachTick(() -> {
            String phase = c.expeditionCavePhase();
            if (phase.equals("EXPLORE") && !phase.equals(was[0]) && looks[0]++ == 0) for (int i = 3; i <= 5; i++) still(h, EntityType.ZOMBIE, FIRST.west(9).north(i));
            was[0] = phase;
        });
        h.succeedWhen(() -> {
            h.assertTrue(looks[0] > 0 && !h.getBlockState(FIRST).isAir() && !h.getBlockState(SECOND).isAir(), "Not both plugged, looks " + looks[0] + ": " + report(c));
            h.assertTrue(c.expeditionCavePhase().equals("IDLE") || c.expeditionCavePhase().isEmpty(), "Still at the cave: " + c.expeditionCavePhase());
            if (looks[0] != 1) h.fail("He looked over the second cave on his way up");
        });
    }

    private static void still(GameTestHelper h, EntityType<? extends Mob> type, BlockPos at) {
        Mob mob = h.spawn(type, at);
        mob.setNoAi(true);
        mob.setPersistenceRequired();
    }

    /** {@code blocks}: false empties his bag of sealing blocks, again and again, once the first cave is plugged. */
    private static void twoCaves(GameTestHelper h, boolean blocks) {
        mountain(h, false);
        for (BlockPos cell : new BlockPos[]{FIRST, FIRST.west(), SECOND, SECOND.east()}) h.setBlock(cell, Blocks.AIR);
        CompanionEntity c = rig(h);
        long id = start(h, c, 1);
        h.onEachTick(() -> {
            if (!blocks && !h.getBlockState(FIRST).isAir()) {
                for (int slot = 0; slot < c.getContainerSize(); slot++) if (CompanionSeal.seals(c.getItem(slot))) c.setItem(slot, ItemStack.EMPTY);
            }
            if (rel(h, c.blockPosition()).getY() <= FEET.getY() - 4 && c.isGatheringTask()) c.expireExpeditionStep();
        });
        h.succeedWhen(() -> {
            h.assertTrue(!c.isGatheringTask() && !c.isWorking() && c.workResult(id) != null, "Still at work: " + report(c));
            String said = c.workResult(id).message();
            h.assertTrue(!h.getBlockState(FIRST).isAir(), "The first cave is open: " + said);
            if (blocks) {
                h.assertTrue(!h.getBlockState(SECOND).isAir(), "The second cave is open: " + said);
                h.assertTrue(said.contains("Пролом заделал."), "No word of the plugs: " + said);
            } else {
                h.assertTrue(h.getBlockState(SECOND).isAir(), "SETUP: the second cave was plugged: " + said);
                h.assertTrue(said.contains("Пролом заделать нечем.") && !said.contains("Пролом заделал."), "The cave left open is not told: " + said);
            }
        });
    }
}
