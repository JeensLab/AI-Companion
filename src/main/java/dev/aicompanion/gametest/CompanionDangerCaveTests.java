package dev.aicompanion.gametest;

import dev.aicompanion.entity.CompanionDanger;
import dev.aicompanion.entity.CompanionEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

import static dev.aicompanion.gametest.CompanionMineArena.TIMEOUT;
import static dev.aicompanion.gametest.CompanionMineArena.carveMine;
import static dev.aicompanion.gametest.CompanionMineArena.mountain;
import static dev.aicompanion.gametest.CompanionMineArena.rel;
import static dev.aicompanion.gametest.CompanionMineArena.report;
import static dev.aicompanion.gametest.CompanionMineArena.start;

/**
 * Fight or not on a mine trip (ticket 44, CompanionDanger), in the middle of a cave episode: the crowd at a breach being sealed is the cave's to judge, not the trip's alarm.
 * An alarm there left the breach open and shunned the cave, which cut the mine back above it (run d44on7/descent seed 7: the way down was lost, the goal blocked five times).
 */
@GameTestHolder(dev.aicompanion.AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionDangerCaveTests {
    private static final int PASSAGE_LENGTH = 4, PASSAGE_OFFSET = 2, PASSAGE_HEIGHT = 2, CROWD = 3, STRIKE_TICKS = 100;
    private static final double WEAK_BLOW = 1;

    /**
     * The breach of a cave is being sealed and three zombies (18 against his reserve of 16: a stone sword) wake in the passage he stands in: no climb up the stairs, no standing off,
     * a zombie is struck with the sword, and when the plugs are in the stairs are all still his (no stand of them shunned).
     */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void aCrowdAtABreachBeingSealedIsFoughtNotRetreatedFrom(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = CompanionMineFightTests.armed(h);
        List<BlockPos> stairs = carveMine(h, c, 0);
        BlockPos foot = stairs.get(stairs.size() - 1);
        for (int dx = -PASSAGE_LENGTH; dx <= 1; dx++) for (int dy = 0; dy < PASSAGE_HEIGHT; dy++) {
            h.getLevel().setBlock(foot.offset(dx, dy, -PASSAGE_OFFSET), Blocks.AIR.defaultBlockState(), 2 | 16);
        }
        CompanionMineFightTests.place(c, stairs.get(stairs.size() - 3));
        CompanionDanger.configure(c, true);
        List<Zombie> zombies = new ArrayList<>();
        for (int k = 0; k < CROWD; k++) {
            Zombie zombie = CompanionMineFightTests.zombie(h, foot.offset(-3 - k % 2, 0, -PASSAGE_OFFSET));
            // A wound sends him up whatever the alarm does (the retreat of the health limit): the blows are one health, so only the crowd is in question.
            zombie.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(WEAK_BLOW);
            zombie.setNoAi(true);
            zombies.add(zombie);
        }
        long[] sealing = {-1};
        boolean[] struck = {false}, hot = {false};
        start(h, c, 1);
        h.onEachTick(() -> {
            String phase = c.expeditionCavePhase();
            if (sealing[0] < 0 && phase.equals("SEAL")) {
                sealing[0] = h.getTick();
                CompanionMineFightTests.place(c, foot.offset(0, 0, -PASSAGE_OFFSET));
                for (Zombie zombie : zombies) zombie.setNoAi(false);
            }
            for (Zombie zombie : zombies) if (zombie.isAlive() && zombie.getTarget() == null && h.getTick() % 20 == 0) zombie.setTarget(c);
            String trace = " | stage " + c.expeditionStage() + ", cave phase " + phase + ", first shunned stand " + c.mineSite().firstShunned() + ", he at " + rel(h, c.blockPosition()).toShortString()
                    + ", health " + c.getHealth() + ", hand " + c.getMainHandItem().getItem() + " | " + report(c);
            h.assertTrue(c.isAlive(), "Died" + trace);
            if (sealing[0] < 0) return;
            h.assertTrue(!"RETREAT".equals(c.expeditionStage()) && !"CLIMB".equals(c.expeditionStage()), "The crowd at the breach sent him up the stairs" + trace);
            for (Zombie zombie : zombies) struck[0] |= zombie.getHealth() < zombie.getMaxHealth();
            double[] scales = CompanionDanger.scales(c);
            hot[0] |= scales[1] > scales[0];
            h.assertTrue(struck[0] || h.getTick() - sealing[0] < STRIKE_TICKS, "No zombie was struck while the cave was being sealed" + trace);
            // The episode is over, the breach plugged on his side: the stairs are whole.
            if (phase.equals("IDLE") && struck[0]) {
                h.assertTrue(c.mineSite().firstShunned() == -1, "The cave was shunned and the stairs cut back" + trace);
                h.assertTrue(hot[0], "The crowd never outweighed him: the scene proves nothing" + trace);
                h.succeed();
            }
        });
    }
}
