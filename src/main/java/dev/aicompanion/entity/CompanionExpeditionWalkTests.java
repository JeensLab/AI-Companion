package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The walk of the retreat, on the package-private class it tests. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionExpeditionWalkTests {
    private CompanionExpeditionWalkTests() { }

    /** Stone below {@code floor}, air from it up to the roof of the test area: he stands on the floor with his feet at {@code floor}. */
    private static void cave(GameTestHelper h, int floor) {
        for (int x = 0; x <= 30; x++) for (int z = 0; z <= 30; z++) for (int y = 0; y <= 6; y++) h.setBlock(new BlockPos(x, y, z), y < floor ? Blocks.STONE : Blocks.AIR);
    }

    private static CompanionEntity standAt(GameTestHelper h, double x, double y, double z) {
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), (int) x, (int) y, (int) z);
        BlockPos at = h.absolutePos(new BlockPos((int) x, (int) y, (int) z));
        c.moveTo(at.getX() + (x - (int) x), at.getY() + (y - (int) y), at.getZ() + (z - (int) z));
        c.setOnGround(true);
        return c;
    }

    /** Where the walk over {@code cells} stands after one {@code past}, from the first cell. */
    private static int indexAfterPast(CompanionEntity c, BlockPos... cells) {
        CompanionExpeditionWalk walk = new CompanionExpeditionWalk(new CompanionExpeditionDig(c.work));
        walk.set(List.of(cells), 0);
        walk.past(c);
        return walk.index();
    }

    /**
     * Review of #421: a blow that leaves him nearer to the next cell than to the one ahead does not carry him past the cell ahead when a wall stands between
     * him and the next cell (the entrance is in his sight, the next cell is behind the rock): the walk stays on the entrance. The same place with the rock
     * gone is the way on: the walk goes on from the next cell. A wall one block high is no way either: on the level his move control pushes him against it, as it
     * jumps only for a cell above his feet, and a way over it is looked for only after a second of that. A carpet or a slab there he walks over.
     */
    @GameTest(template = "marathon_cave", timeoutTicks = 100)
    public static void thrownTowardTheNextCellBehindRockHeIsNotPastTheCellAhead(GameTestHelper h) {
        cave(h, 1);
        BlockPos entrance = h.absolutePos(new BlockPos(14, 1, 16)), next = h.absolutePos(new BlockPos(17, 1, 16));
        CompanionEntity c = standAt(h, 17.25, 1, 18.5);
        h.setBlock(new BlockPos(17, 1, 17), Blocks.STONE);
        h.setBlock(new BlockPos(17, 2, 17), Blocks.STONE);
        int two = indexAfterPast(c, entrance, next);
        h.assertTrue(two == 0, "Past the entrance with the rock two high between him and the next cell: index " + two);
        h.setBlock(new BlockPos(17, 2, 17), Blocks.AIR);
        int one = indexAfterPast(c, entrance, next);
        h.assertTrue(one == 0, "Past the entrance with the rock one high between him and the next cell: index " + one);
        c.setPos(c.getX(), c.getY() + .5, c.getZ());
        c.setOnGround(false);
        int lifted = indexAfterPast(c, entrance, next);
        h.assertTrue(lifted == 0, "Past the entrance, lifted by a blow over the rock one high between him and the next cell: index " + lifted);
        c.setPos(c.getX(), c.getY() - .5, c.getZ());
        c.setOnGround(true);
        h.setBlock(new BlockPos(17, 1, 17), Blocks.STONE_SLAB);
        int slab = indexAfterPast(c, entrance, next);
        h.assertTrue(slab == 1, "Not past the entrance with a slab he steps over between him and the next cell: index " + slab);
        h.setBlock(new BlockPos(17, 1, 17), Blocks.AIR);
        int open = indexAfterPast(c, entrance, next);
        h.assertTrue(open == 1, "Not past the entrance with the way to the next cell open: index " + open);
        h.succeed();
    }

    /**
     * Task 155 with the first old stair cell a level above the entrance: the cave floor is his floor, the next cell is the step up, whose block lies on the sloped
     * line from his feet. He is thrown into the cell before the step and goes on from the step: he jumps up, then moves across. No room to lift or a rise
     * of two blocks leaves the cell ahead the way on.
     */
    @GameTest(template = "marathon_cave", timeoutTicks = 100)
    public static void thrownTowardAStepUpHeIsPastTheCellAhead(GameTestHelper h) {
        cave(h, 1);
        h.setBlock(new BlockPos(10, 1, 10), Blocks.STONE);
        BlockPos entrance = h.absolutePos(new BlockPos(10, 1, 12)), step = h.absolutePos(new BlockPos(10, 2, 10));
        CompanionEntity c = standAt(h, 10.5, 1, 11.5);
        int up = indexAfterPast(c, entrance, step);
        h.assertTrue(up == 1, "Not past the entrance with the next cell a step up: index " + up);
        int two = indexAfterPast(c, entrance, step.above());
        h.assertTrue(two == 0, "Past the entrance with the next cell two blocks up: index " + two);
        h.setBlock(new BlockPos(10, 3, 11), Blocks.STONE);
        int low = indexAfterPast(c, entrance, step);
        h.assertTrue(low == 0, "Past the entrance with no room over his head to jump: index " + low);
        h.succeed();
    }

    /** The same a level down: the ledge before the next cell is no wall, he moves across at his height and drops. */
    @GameTest(template = "marathon_cave", timeoutTicks = 100)
    public static void thrownTowardAStepDownHeIsPastTheCellAhead(GameTestHelper h) {
        cave(h, 2);
        h.setBlock(new BlockPos(10, 1, 10), Blocks.AIR);
        BlockPos entrance = h.absolutePos(new BlockPos(10, 2, 12)), step = h.absolutePos(new BlockPos(10, 1, 10));
        CompanionEntity c = standAt(h, 10.5, 2, 11.5);
        int down = indexAfterPast(c, entrance, step);
        h.assertTrue(down == 1, "Not past the entrance with the next cell a step down: index " + down);
        h.succeed();
    }

    /**
     * Review of #421: the way to the next cell is open to his body but has a hole in its floor. The guard over a ledge would not push him across, so past the cell ahead
     * he would stand at the edge under the blows: the walk stays on the cell ahead, and by it he gets round the hole to the end. On a whole floor he goes on from the next cell.
     */
    @GameTest(template = "marathon_cave", timeoutTicks = 100)
    public static void thrownBeforeAHoleInTheFloorHeIsNotPastTheCellAhead(GameTestHelper h) {
        cave(h, 4);
        BlockPos entrance = h.absolutePos(new BlockPos(14, 4, 16)), next = h.absolutePos(new BlockPos(17, 4, 16));
        CompanionEntity c = standAt(h, 17.25, 4, 18.5);
        int whole = indexAfterPast(c, entrance, next);
        h.assertTrue(whole == 1, "Not past the entrance on a whole floor: index " + whole);
        for (int x = 16; x <= 19; x++) for (int y = 0; y <= 3; y++) h.setBlock(new BlockPos(x, y, 17), Blocks.AIR);
        int hole = indexAfterPast(c, entrance, next);
        h.assertTrue(hole == 0, "Past the entrance with a hole in the floor before the next cell: index " + hole);
        CompanionExpeditionWalk walk = new CompanionExpeditionWalk(new CompanionExpeditionDig(c.work));
        walk.set(List.of(entrance, next), 0);
        h.onEachTick(() -> {
            if (walk.done()) return;
            walk.past(c);
            walk.tick();
        });
        h.succeedWhen(() -> h.assertTrue(walk.done(), "Not at the end of the walk, index " + walk.index() + ", at " + c.position()));
    }
}
