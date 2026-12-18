package dev.aicompanion.gametest;

import dev.aicompanion.entity.CompanionEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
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
import static dev.aicompanion.gametest.CompanionMineFightTests.armed;
import static dev.aicompanion.gametest.CompanionMineFightTests.zombie;

/**
 * Ticket 159, run h2b-s7/descent (tick 466622): a trip ended by a retreat, he rested up to eighteen health at the entrance behind the plug,
 * and then walked back down his own stairs for his drops lying in the mine, to the zombies that had followed him, and died there.
 */
@GameTestHolder(dev.aicompanion.AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionMineAfterRetreatTests {
    private static final float HURT = 7, FIT = 18;
    /** The wound comes this many steps down; for the {@link #STAY_TICKS} after the trip he stays on the plug's level. */
    private static final int WOUND_DEPTH = 8, STAY_TICKS = 600, TRIP_TICKS = 3000, FIRST_ZOMBIE = 3, ZOMBIES = 3, DROPS = 3, DROPS_AT = 12;

    private CompanionMineAfterRetreatTests() { }

    /** The trip over by a retreat, healthy again, his own drops lying on the stairs far below the plug, no mob about: he does not go down for them. */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void afterARetreatHealthyAgainHeDoesNotGoDownTheMineForHisDrops(GameTestHelper h) { afterRetreat(h, false); }

    /** Zombies on the steps right below the plug, no drops: they do not bring him down either. */
    @GameTest(batch = "mine_core", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void afterARetreatHealthyAgainHeDoesNotGoDownTheMineToZombiesOnTheSteps(GameTestHelper h) { afterRetreat(h, true); }

    private static void afterRetreat(GameTestHelper h, boolean zombiesOnSteps) {
        mountain(h, false);
        CompanionEntity c = armed(h);
        List<BlockPos> stairs = carveMine(h, c, 0);
        BlockPos entrance = stairs.get(0);
        // No bread: a meal would mend the wound where he stands (CompanionMineRetreatFightTests.blastDrop).
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(Items.BREAD)) c.setItem(slot, ItemStack.EMPTY);
        start(h, c, 1);
        long begun = h.getTick();
        long[] over = {-1};
        boolean[] hurt = {false}, retreated = {false};
        List<Zombie> zombies = new ArrayList<>();
        h.onEachTick(() -> {
            String stage = c.expeditionStage();
            String trace = " | he at " + rel(h, c.blockPosition()).toShortString() + ", entrance " + rel(h, entrance).toShortString() + ", health " + c.getHealth()
                    + ", stage " + stage + ", since the end " + (over[0] < 0 ? "-" : h.getTick() - over[0]) + " | " + report(c);
            h.assertTrue(c.isAlive(), "Died" + trace);
            if (over[0] < 0) {
                h.assertTrue(h.getTick() - begun < TRIP_TICKS, "SETUP: the trip did not end by a retreat in time" + trace);
                if (!hurt[0]) {
                    // Some steps down: the wound that sends him up (below the cave's very low health, as ticket 138's blast).
                    if (("DESCEND".equals(stage) || "BRANCH".equals(stage)) && entrance.getY() - c.getBlockY() >= WOUND_DEPTH) { c.setHealth(HURT); hurt[0] = true; }
                    return;
                }
                if ("RETREAT".equals(stage)) {
                    retreated[0] = true;
                    // At the top of his stairs the rest is cut short: he is fit as the real rest ends.
                    if (c.getBlockY() >= entrance.getY() && c.getHealth() < FIT) c.setHealth(FIT);
                    return;
                }
                if (!retreated[0] || !stage.isEmpty()) return;
                over[0] = h.getTick();
                h.assertTrue(c.mineSite().plug() != null, "SETUP: no plug of the retreat stands" + trace);
                if (zombiesOnSteps) for (int k = 0; k < ZOMBIES; k++) {
                    // Stuck below the plug as the crowd of the real run was; standing, they are in sight and out of his reach.
                    Zombie zombie = zombie(h, stairs.get(FIRST_ZOMBIE + k));
                    zombie.setNoAi(true);
                    zombies.add(zombie);
                }
                else {
                    // His own drops on the stairs well below the plug: tagged as his harvest, not rubble (diorite).
                    List<ItemEntity> drops = new ArrayList<>();
                    for (int k = 0; k < DROPS; k++) {
                        BlockPos at = stairs.get(DROPS_AT + k);
                        ItemEntity drop = new ItemEntity(h.getLevel(), at.getX() + .5, at.getY(), at.getZ() + .5, new ItemStack(Items.DIORITE, 4));
                        h.getLevel().addFreshEntity(drop);
                        drops.add(drop);
                    }
                    c.claimDrops(drops);
                }
                c.setHealth(FIT);
                return;
            }
            for (Zombie zombie : zombies) if (zombie.isAlive() && zombie.getTarget() == null) zombie.setTarget(c);
            // The plug is the top of his stairs: off it and down the steps below is the walk to the drops or to the zombies (the rest of the mine is far below).
            h.assertTrue(c.getBlockY() >= stairs.get(1).getY(), "He went down the steps below the plug" + trace);
            if (h.getTick() - over[0] >= STAY_TICKS) h.succeed();
        });
    }
}
