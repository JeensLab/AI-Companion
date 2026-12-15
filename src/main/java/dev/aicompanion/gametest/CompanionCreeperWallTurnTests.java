package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionMineSite;
import dev.aicompanion.entity.CompanionShaftPlan;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

import static dev.aicompanion.gametest.CompanionMineArena.CENTER;
import static dev.aicompanion.gametest.CompanionMineArena.GROUND;
import static dev.aicompanion.gametest.CompanionMineArena.TIMEOUT;
import static dev.aicompanion.gametest.CompanionMineArena.count;
import static dev.aicompanion.gametest.CompanionMineArena.mountain;
import static dev.aicompanion.gametest.CompanionMineArena.rel;
import static dev.aicompanion.gametest.CompanionMineArena.report;
import static dev.aicompanion.gametest.CompanionMineArena.rig;
import static dev.aicompanion.gametest.CompanionMineArena.start;

/**
 * His wall against a creeper, with other mobs at him on the open side of it (series h2c 20261031/descent: 128 ticks behind the wall, the
 * creeper hidden and unlit, nine blows of four zombies, dead at the spot): the wall shuts the creeper out, and the turn is the fight's or
 * the retreat's.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionCreeperWallTurnTests {
    /** The floor of the cave, the steps of his stairs down to it, and the blocks in his bag. */
    private static final int FLOOR = 10, STEPS = GROUND + 1 - FLOOR, BAG = 128;
    private static final int WALL_WAIT = 200;
    /** He gives up the turn in 2 to 17 ticks; held behind the wall as before he had it for 29 to 38, and died in a quarter of the runs. */
    private static final int TURN_TICKS = 24;

    private CompanionCreeperWallTurnTests() { }

    /**
     * The nook of the death: rock on both sides of him, the wall with the creeper in a pocket behind it, and four zombies at the one open side;
     * his stairs come down into the cave a few steps off. He strikes one or steps out of the nook at once, and leaves the wall shut.
     */
    @GameTest(template = "marathon_cave", timeoutTicks = TIMEOUT)
    public static void fourZombiesAtTheOpenSideTakeTheTurnFromHisWall(GameTestHelper h) {
        Scene s = new Scene(h);
        h.onEachTick(() -> {
            if (!s.walled()) return;
            if (s.zombies.isEmpty()) {
                s.zombies(new int[][]{{26, 7}, {26, 8}, {26, 6}, {27, 7}});
                start(h, s.c, 1);
            }
            h.assertTrue(s.c.isAlive() && s.creeper.isAlive() && s.standing() == 2, "The wall was opened on the creeper" + s.trace());
            if (!s.inNook() || s.zombies.stream().anyMatch(zombie -> zombie.getHealth() < zombie.getMaxHealth())) { h.succeed(); return; }
            h.assertTrue(s.since() <= TURN_TICKS, "He stands behind the wall with zombies at him for " + s.since() + " ticks" + s.trace());
        });
    }

    /** The cave at the foot of his stairs, the nook in its west wall, the creeper's pocket behind the nook, and he in the nook. */
    private static final class Scene {
        final GameTestHelper h;
        final CompanionEntity c;
        final Creeper creeper;
        final List<Zombie> zombies = new ArrayList<>();
        private final double speed;
        private long raised = -1;

        Scene(GameTestHelper h) {
            this.h = h;
            mountain(h, false);
            c = rig(h);
            c.setItem(6, new ItemStack(Items.STONE_SWORD));
            BlockPos entrance = h.absolutePos(new BlockPos(CENTER, GROUND + 1, CENTER));
            List<BlockPos> stairs = CompanionShaftPlan.stands(entrance, Direction.NORTH, STEPS);
            for (BlockPos stand : stairs) for (BlockPos cell : CompanionShaftPlan.column(stand)) air(cell);
            CompanionMineSite site = c.mineSite();
            site.start(entrance, Direction.NORTH);
            for (BlockPos stand : stairs.subList(1, stairs.size())) site.reached(stand);
            for (int x = 24; x <= 31; x++) for (int z = 4; z <= 12; z++) for (int up = 0; up < 4; up++) air(cell(x, up, z));
            for (int x = 21; x <= 23; x++) for (int up = 0; up < 2; up++) air(cell(x, up, 7));
            put(23, 7);
            speed = c.getAttribute(Attributes.MOVEMENT_SPEED).getBaseValue();
            // Kept on the spot until the wall is up, as two zombies' blows kept him there in the run: the run from the fuse gains nothing.
            c.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
            creeper = CompanionMineFightTests.creeper(h, cell(21, 0, 7));
            creeper.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
            creeper.setTarget(c);
        }

        void put(int x, int z) {
            BlockPos stand = cell(x, 0, z);
            c.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        }

        /** True from the tick the wall stands and the fuse behind it is out; he has his legs again then. */
        boolean walled() {
            if (raised >= 0) return true;
            h.assertTrue(c.isAlive() && creeper.isAlive() && h.getTick() < WALL_WAIT, "SETUP: no wall was set against the creeper" + trace());
            if (standing() < 2 || creeper.getSwellDir() > 0) return false;
            c.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(speed);
            c.setHealth(c.getMaxHealth());
            raised = h.getTick();
            return true;
        }

        boolean inNook() { return c.blockPosition().getX() <= cell(23, 0, 7).getX() && c.blockPosition().getZ() == cell(23, 0, 7).getZ(); }

        long since() { return h.getTick() - raised; }

        void zombies(int[][] at) {
            for (int[] xz : at) {
                Zombie zombie = CompanionMineFightTests.zombie(h, cell(xz[0], 0, xz[1]));
                zombie.setTarget(c);
                zombies.add(zombie);
            }
        }

        /** The blocks of the wall that stand, in the two cells between the nook and the pocket. */
        int standing() {
            int blocks = 0;
            for (int up = 0; up < 2; up++) if (h.getLevel().getBlockState(cell(22, up, 7)).is(Blocks.COBBLESTONE)) blocks++;
            return blocks;
        }

        String trace() {
            return " | zombies alive " + zombies.stream().filter(Zombie::isAlive).count() + ", creeper " + (creeper.isAlive() ? "alive, fuse " + creeper.getSwellDir() : "gone") + ", wall " + standing()
                    + ", cobblestone " + count(c, Items.COBBLESTONE) + " of " + BAG + ", he at " + rel(h, c.blockPosition()).toShortString() + ", health " + c.getHealth() + ", stage " + c.expeditionStage() + " | " + report(c);
        }

        private void air(BlockPos cell) { h.getLevel().setBlock(cell, Blocks.AIR.defaultBlockState(), 2 | 16); }

        private BlockPos cell(int x, int up, int z) { return h.absolutePos(new BlockPos(x, FLOOR + up, z)); }
    }
}
