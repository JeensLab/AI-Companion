package dev.aicompanion.gametest;

import dev.aicompanion.entity.CompanionEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

import static dev.aicompanion.gametest.CompanionMineArena.TIMEOUT;
import static dev.aicompanion.gametest.CompanionMineArena.carveMine;
import static dev.aicompanion.gametest.CompanionMineArena.mountain;
import static dev.aicompanion.gametest.CompanionMineArena.rel;
import static dev.aicompanion.gametest.CompanionMineArena.report;
import static dev.aicompanion.gametest.CompanionMineArena.start;
import static dev.aicompanion.gametest.CompanionMineFightTests.armed;
import static dev.aicompanion.gametest.CompanionMineFightTests.place;
import static dev.aicompanion.gametest.CompanionMineFightTests.zombie;

/** Ticket 317: thrown back down a step of his own stairs, he climbs on from where he landed. */
@GameTestHolder(dev.aicompanion.AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionMineThrownDownTests {
    private static final int FROM_STEP = 14, CLIMB = 8, FIRST_THROW = 3, THROWS = 3, STILL_TICKS = 40;
    private static final float LOW = 4;
    private static final double LEAVING = .3;

    private CompanionMineThrownDownTests() { }

    /**
     * On the retreat, each time he jumps off the same step for the next one the scene puts him back on the step before it, as a blow does. The cell he was walking to
     * is then two steps up, over a jump: he pushed into the step for twenty ticks, and thrown down again on the way round it for a hundred,
     * and then gave the climb up and stayed on the stairs. The zombie that sends him off stands far below and does not walk.
     */
    @GameTest(batch = "mine_climb", template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void thrownBackDownAStepOnTheRetreatHeClimbsOnFromWhereHeLanded(GameTestHelper h) {
        mountain(h, false);
        CompanionEntity c = armed(h);
        List<BlockPos> stairs = carveMine(h, c, 0);
        place(c, stairs.get(FROM_STEP));
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_SWORD));
        c.setHealth(LOW);
        Zombie zombie = zombie(h, stairs.get(FROM_STEP + 4));
        zombie.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        BlockPos top = stairs.get(FROM_STEP - FIRST_THROW), under = stairs.get(FROM_STEP - FIRST_THROW + 1);
        start(h, c, 1);
        int[] thrown = {0}, highest = {c.getBlockY()};
        long[] since = {h.getTick()};
        h.onEachTick(() -> {
            String trace = " | thrown " + thrown[0] + " times, he at " + rel(h, c.blockPosition()).toShortString() + ", stage " + c.expeditionStage() + " | " + report(c);
            h.assertTrue(c.isAlive(), "Died" + trace);
            // In the jump off that step: the next one up is the cell he walks to by then, and he jumps no higher than a quarter over a step he comes up to.
            boolean leaving = !c.onGround() && c.getBlockX() == top.getX() && c.getBlockZ() == top.getZ() && c.getY() > top.getY() + LEAVING;
            if (thrown[0] < THROWS && leaving) {
                h.assertTrue("RETREAT".equals(c.expeditionStage()), "Thrown down outside the retreat, not what the scene is about" + trace);
                place(c, under);
                c.setDeltaMovement(Vec3.ZERO);
                thrown[0]++;
                highest[0] = under.getY();
                since[0] = h.getTick();
            } else if (c.getBlockY() > highest[0]) {
                highest[0] = c.getBlockY();
                since[0] = h.getTick();
            }
            h.assertTrue(thrown[0] == 0 || h.getTick() - since[0] < STILL_TICKS, "Thrown down a step he did not climb on in " + STILL_TICKS + " ticks" + trace);
            if (thrown[0] == THROWS && highest[0] >= stairs.get(FROM_STEP - CLIMB).getY()) h.succeed();
        });
    }
}
