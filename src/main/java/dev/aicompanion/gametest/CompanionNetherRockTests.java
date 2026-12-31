package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/**
 * Game 31.12, by a Nether fortress: the player at the blaze spawner, fifty blocks off through solid netherrack. He cut steps up to the player's
 * height, and stood there for four minutes: the search that digs does not see that far, and the self-rescue only went up.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionNetherRockTests {
    private static final String BATCH = "nether_rock";
    /** The rock ends at {@link #CLIFF}, the fortress begins at {@link #BRICKS}, a drop to lava between them; its floor and the floor of his pocket. */
    private static final int LONG = 47, WIDE = 31, HIGH = 18, CLIFF = 30, BRICKS = 35, FLOOR = 8, POCKET = 3;
    private static final AtomicInteger BOXES = new AtomicInteger();

    private CompanionNetherRockTests() { }

    @AfterBatch(batch = BATCH) public static void after(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }

    /** Up, through the rock at the player's height, and over the drop to the fortress. */
    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 4000)
    public static void throughTheRockHeComesToThePlayerInTheFortress(GameTestHelper h) {
        run(h, true, s -> {
            h.assertTrue(s.c().distanceToSqr(s.p()) <= 16 && s.c().onGround(), "Not with the player");
            h.assertTrue(s.c().getHealth() == s.c().getMaxHealth(), "Hurt: " + s.c().getHealth());
        });
    }

    /** «Пробивать проход» is off: no passage, as before. */
    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 1200)
    public static void switchedOffHeBoresNoPassage(GameTestHelper h) {
        double[] from = {Double.NaN};
        run(h, false, s -> {
            if (Double.isNaN(from[0])) from[0] = s.c().getX();
            h.assertTrue(s.c().tickCount >= 900, "Not yet ticked long enough");
            h.assertTrue(s.c().getX() - from[0] < 12, "A passage bored all the same");
        });
    }

    private static void run(GameTestHelper h, boolean dig, Consumer<CompanionDragonGoalTests.Scene> end) {
        ServerLevel nether = h.getLevel().getServer().getLevel(Level.NETHER);
        BlockPos base = new BlockPos(4032 + 128 * BOXES.getAndIncrement(), 150, 4640);
        ChunkPos first = new ChunkPos(base), last = new ChunkPos(base.offset(LONG, 0, WIDE));
        ChunkPos.rangeClosed(first, last).forEach(at -> nether.setChunkForced(at.x, at.z, true));
        for (int x = 0; x <= LONG; x++) for (int z = 0; z <= WIDE; z++) for (int y = 0; y <= HIGH; y++)
            nether.setBlock(base.offset(x, y, z), block(x, y, z).defaultBlockState(), 2);
        CompanionDragonGoalTests.Scene[] scene = {null};
        h.onEachTick(() -> {
            if (scene[0] != null || !ChunkPos.rangeClosed(first, last).allMatch(at -> nether.isPositionEntityTicking(at.getWorldPosition()) && nether.areEntitiesLoaded(at.toLong()))) return;
            var s = CompanionDragonGoalTests.in(h, nether, base);
            s.c().moveTo(base.getX() + 3.5, base.getY() + POCKET + 1, base.getZ() + 3.5, 0, 0);
            s.p().teleportTo(nether, base.getX() + 40.5, base.getY() + FLOOR + 1, base.getZ() + 26.5, 0, 0);
            s.p().setOnGround(true);
            s.c().setItem(0, new ItemStack(Items.STONE_PICKAXE));
            s.c().setItem(1, new ItemStack(Items.DIRT, 12));
            s.c().setDigThrough(dig);
            CompanionEvents.executeAction(s.p(), "follow", "", 1);
            scene[0] = s;
        });
        h.succeedWhen(() -> {
            h.assertTrue(scene[0] != null, "Not loaded");
            try { end.accept(scene[0]); }
            catch (net.minecraft.gametest.framework.GameTestAssertException e) {
                throw new net.minecraft.gametest.framework.GameTestAssertException(e.getMessage() + ", at " + scene[0].c().blockPosition().subtract(base).toShortString() + " | " + scene[0].c().getLastTaskResult());
            }
            scene[0].leave(h);
            ChunkPos.rangeClosed(first, last).forEach(at -> nether.setChunkForced(at.x, at.z, false));
        });
    }

    private static Block block(int x, int y, int z) {
        if (x == 0 || x == LONG || z == 0 || z == WIDE || y == 0 || y == HIGH) return Blocks.BEDROCK;
        if (x <= CLIFF) return x >= 2 && x <= 4 && z >= 2 && z <= 4 && y > POCKET && y <= POCKET + 3 ? Blocks.AIR : Blocks.NETHERRACK;
        if (y == 1) return Blocks.LAVA;
        return x >= BRICKS && y == FLOOR ? Blocks.NETHER_BRICKS : Blocks.AIR;
    }
}
