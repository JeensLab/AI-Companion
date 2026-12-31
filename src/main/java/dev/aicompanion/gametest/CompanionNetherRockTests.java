package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.decoration.Painting;
import net.minecraft.world.entity.decoration.PaintingVariants;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.WallSignBlock;
import net.minecraft.world.level.block.WallTorchBlock;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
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

    /** Pressed to the wall he does not take himself for someone standing on its block: on to the player, thirty-five blocks at one height. */
    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 9000)
    public static void straightThroughTheRockHeDoesNotStopHalfway(GameTestHelper h) {
        straight(h, 4800, (level, base) -> { }, (s, far) -> far >= 37, "Not with the player");
    }

    /** A gallery of the player's across the way, its near wall lit from end to end: no way past, every torch stays and he says why he stands, till the player comes out to him. */
    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 6000)
    public static void aWallOfTorchesIsNotDugThrough(GameTestHelper h) {
        straight(h, 2200, (level, base) -> { gallery(level, base); for (int z = 2; z <= 14; z++) torch(level, base.offset(GALLERY, 7, z)); },
                (s, far) -> torches(s, GALLERY, 2, 14) == 13 && s.c().getLastTaskResult().contains("держится") && s.c().autonomyLine().contains("держится"),
                "Torches knocked off, or not a word", true);
    }

    /** One torch on that wall: round it by a cell beside, and on. */
    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 9000)
    public static void roundOneTorchAndOnToThePlayer(GameTestHelper h) {
        straight(h, 4800, (level, base) -> { gallery(level, base); torch(level, base.offset(GALLERY, 7, 8)); },
                (s, far) -> torches(s, GALLERY, 8, 8) == 1 && far >= 37, "The torch knocked off, or not with the player");
    }

    /** The torches in the player's own room, on the wall he comes through. */
    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 9000)
    public static void theTorchesOfThePlayersRoomStay(GameTestHelper h) {
        straight(h, 4800, (level, base) -> { for (int z = 6; z <= 10; z++) torch(level, base.offset(40, 7, z)); },
                (s, far) -> torches(s, 40, 6, 10) == 5 && far >= 34, "Torches knocked off, or the passage not dug up to them");
    }

    /** A sign, a ladder, an item frame and a painting on the wall of the gallery, on his way and beside it. */
    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 9000)
    public static void aSignAFrameAndAPaintingStayOnTheWall(GameTestHelper h) {
        straight(h, 4800, (level, base) -> {
            gallery(level, base);
            level.setBlock(base.offset(GALLERY, 7, 7), Blocks.OAK_WALL_SIGN.defaultBlockState().setValue(WallSignBlock.FACING, Direction.EAST), 2);
            level.setBlock(base.offset(GALLERY, 6, 9), Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.EAST), 2);
            var frame = new ItemFrame(level, base.offset(GALLERY, 7, 8), Direction.EAST);
            frame.setItem(new ItemStack(Items.CLOCK));
            level.addFreshEntity(frame);
            level.addFreshEntity(new Painting(level, base.offset(GALLERY, 7, 10), Direction.EAST, level.registryAccess().registryOrThrow(Registries.PAINTING_VARIANT).getHolderOrThrow(PaintingVariants.KEBAB)));
        }, (s, far) -> {
            var level = (ServerLevel) s.c().level(); var base = s.c().blockPosition();
            return level.getEntitiesOfClass(HangingEntity.class, new AABB(base).inflate(64)).size() == 2
                    && found(level, base, Blocks.OAK_WALL_SIGN) && found(level, base, Blocks.LADDER) && far >= 37;
        }, "Something knocked off the wall, or not with the player");
    }

    private static final int GALLERY = 11;
    private static boolean found(ServerLevel level, BlockPos from, Block block) {
        return BlockPos.betweenClosedStream(from.offset(-45, -6, -14), from.offset(10, 6, 14)).anyMatch(at -> level.getBlockState(at).is(block));
    }
    private static void gallery(ServerLevel level, BlockPos base) {
        for (BlockPos at : BlockPos.betweenClosed(base.offset(GALLERY, 6, 2), base.offset(GALLERY + 2, 8, 14))) level.setBlock(at, Blocks.AIR.defaultBlockState(), 2);
    }
    private static void torch(ServerLevel level, BlockPos at) { level.setBlock(at, Blocks.WALL_TORCH.defaultBlockState().setValue(WallTorchBlock.FACING, Direction.EAST), 2); }
    private static int torches(CompanionDragonGoalTests.Scene s, int x, int from, int to) {
        BlockPos base = s.p().blockPosition().offset(-42, -6, -8);
        int left = 0;
        for (int z = from; z <= to; z++) if (s.c().level().getBlockState(base.offset(x, 7, z)).is(Blocks.WALL_TORCH)) left++;
        return left;
    }

    /**
     * His pocket and the player's room at one height, solid netherrack between; {@code end} is asked at {@code ticks}, with the farthest he has been. The
     * scene waits for its chunks first, on a busy server for hundreds of ticks: the time limits leave room for that.
     */
    private static void straight(GameTestHelper h, int ticks, BiConsumer<ServerLevel, BlockPos> built, BiPredicate<CompanionDragonGoalTests.Scene, Integer> end, String fault) { straight(h, ticks, built, end, fault, false); }

    private static void straight(GameTestHelper h, int ticks, BiConsumer<ServerLevel, BlockPos> built, BiPredicate<CompanionDragonGoalTests.Scene, Integer> end, String fault, boolean comesOut) {
        ServerLevel nether = h.getLevel().getServer().getLevel(Level.NETHER);
        BlockPos base = new BlockPos(4032 + 128 * BOXES.getAndIncrement(), 150, 6640);
        ChunkPos first = new ChunkPos(base), last = new ChunkPos(base.offset(LONG, 0, 16));
        ChunkPos.rangeClosed(first, last).forEach(at -> nether.setChunkForced(at.x, at.z, true));
        CompanionDragonGoalTests.Scene[] scene = {null}; int[] n = {0}, far = {0};
        h.onEachTick(() -> {
            if (scene[0] == null) {
                if (!ChunkPos.rangeClosed(first, last).allMatch(at -> nether.isPositionEntityTicking(at.getWorldPosition()) && nether.areEntitiesLoaded(at.toLong()))) return;
                for (int x = 0; x <= LONG; x++) for (int z = 0; z <= 16; z++) for (int y = 0; y <= HIGH; y++) {
                    boolean edge = x == 0 || x == LONG || z == 0 || z == 16 || y == 0 || y == HIGH;
                    boolean air = y >= 6 && y <= 8 && (x >= 2 && x <= 4 && z >= 7 && z <= 9 || x >= 40 && x <= 44 && z >= 6 && z <= 10);
                    nether.setBlock(base.offset(x, y, z), (edge ? Blocks.BEDROCK : air ? Blocks.AIR : Blocks.NETHERRACK).defaultBlockState(), 2);
                }
                var s = CompanionDragonGoalTests.in(h, nether, base);
                built.accept(nether, base); // after the scene has cleared the entities of the place
                s.c().moveTo(base.getX() + 3.5, base.getY() + 6, base.getZ() + 8.5, 0, 0);
                s.p().teleportTo(nether, base.getX() + 42.5, base.getY() + 6, base.getZ() + 8.5, 0, 0);
                s.p().setOnGround(true);
                s.c().setItem(0, new ItemStack(Items.STONE_PICKAXE));
                s.c().setItem(1, new ItemStack(Items.DIRT, 12));
                s.c().setDigThrough(true);
                CompanionEvents.executeAction(s.p(), "follow", "", 1);
                scene[0] = s;
                return;
            }
            var s = scene[0];
            far[0] = Math.max(far[0], s.c().blockPosition().getX() - base.getX());
            if (++n[0] < ticks || n[0] > ticks && n[0] < ticks + 40) return;
            String at = ": far " + far[0] + ", at " + s.c().blockPosition().subtract(base).toShortString() + " | " + s.c().getLastTaskResult();
            System.out.println("NETHER ROCK " + fault + at);
            boolean over = !comesOut || n[0] > ticks;
            try {
                if (n[0] == ticks) h.assertTrue(end.test(s, far[0]) && s.c().getHealth() == s.c().getMaxHealth(), fault + at);
                else h.assertTrue(!s.c().getLastTaskResult().contains("держится"), "The player is with him, and he still digs no further" + at);
                if (!over) { s.p().teleportTo(nether, s.c().getX(), s.c().getY(), s.c().getZ(), 0, 0); return; }
            } catch (RuntimeException failed) { over = true; throw failed; }
            finally { if (over) { s.leave(h); ChunkPos.rangeClosed(first, last).forEach(c -> nether.setChunkForced(c.x, c.z, false)); } }
            h.succeed();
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
