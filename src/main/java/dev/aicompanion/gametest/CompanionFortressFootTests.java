package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.structures.NetherFortressPieces;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * In game 30.12 he brought the player to the foot of a Nether fortress, fifteen blocks under its floor, and waited there in silence for a blaze
 * that could not come to him. Now he says the blazes are up there, and goes up after the player.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionFortressFootTests {
    private static final String BATCH = "fortress_foot", UP = "Ифриты наверху, в крепости", FOLLOW = "залезай, я следом", ASK = "дай булыжника", WAIT = "Увижу рядом ифрита";
    /** The floor of the fortress' one bridge this many blocks over his feet. */
    private static final int ABOVE = 10;
    private static final AtomicInteger BOXES = new AtomicInteger();

    private CompanionFortressFootTests() { }

    @AfterBatch(batch = BATCH) public static void after(ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }

    /** Said once, lava beside the foot, and it is what «как там цель» answers too. */
    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 900)
    public static void atTheFootHeSaysTheBlazesAreUp(GameTestHelper h) {
        var f = new Foot(h, ABOVE, 64);
        long[] said = {0, -1};
        f.run(s -> {
            s.forBlazes();
            for (int x = 3; x <= 6; x++) f.nether.setBlockAndUpdate(f.base.offset(x, 0, 11), Blocks.LAVA.defaultBlockState());
        }, s -> {
            if (said[1] < 0) {
                if (!s.c().autonomyLine().contains(UP)) return;
                h.assertTrue(s.c().autonomyLine().contains(FOLLOW) && s.c().autonomyLine().contains("стержней — 8"), "Said: " + s.c().autonomyLine());
                said[0] = s.c().autonomyLineSerial(); said[1] = h.getTick();
            } else if (h.getTick() == said[1] + 200) {
                h.assertTrue(s.c().autonomyLineSerial() == said[0], "Said again: " + s.c().autonomyLine());
                h.assertTrue(s.order("goal_status").message().contains(UP), "Not in «как там цель»: " + s.order("goal_status").message());
                f.done = true;
            }
        });
    }

    /** Planks make a column and no bridge: he asks for blocks, and says he comes once he has them, once. */
    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 1200)
    public static void withPlanksOnlyHeAsksAndSpeaksAgainOnceGivenBlocks(GameTestHelper h) {
        var f = new Foot(h, ABOVE, Items.OAK_PLANKS, 64);
        long[] said = {0, -1};
        f.run(s -> { }, s -> {
            String line = s.c().autonomyLine();
            if (said[0] == 0) {
                if (!line.contains(UP)) return;
                h.assertTrue(line.contains(ASK) && !line.contains(FOLLOW), "Said: " + line);
                s.c().setItem(7, new ItemStack(Items.COBBLESTONE, 64));
                said[0] = h.getTick();
            } else if (said[1] < 0) {
                if (line.contains(FOLLOW)) said[1] = s.c().autonomyLineSerial();
            } else if (h.getTick() > said[0] + 200) {
                h.assertTrue(s.c().autonomyLineSerial() == said[1], "Said again: " + line);
                f.done = true;
            }
        });
    }

    /** The count goes up and down at the threshold: each line once, and «залезай» again only for blocks given with some to spare. */
    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 1200)
    public static void atTheThresholdHeDoesNotRepeatHimself(GameTestHelper h) {
        var f = new Foot(h, ABOVE, ABOVE + 8);
        // Ticks since the first line, lines of the blazes heard, serial of the last one.
        long[] seen = {0, 0, -1};
        f.run(s -> { }, s -> {
            if (s.c().autonomyLine().contains(UP) && s.c().autonomyLineSerial() != seen[2]) { seen[1]++; seen[2] = s.c().autonomyLineSerial(); }
            if (seen[1] == 0) return;
            long tick = ++seen[0];
            if (tick <= 400 && tick % 50 == 0) s.c().setItem(6, new ItemStack(Items.NETHERRACK, ABOVE + (tick % 100 == 0 ? 8 : 7)));
            if (tick == 420) {
                h.assertTrue(seen[1] == 2, "At the threshold he spoke " + seen[1] + " times: " + s.c().autonomyLine());
                s.c().setItem(6, new ItemStack(Items.NETHERRACK, 40));
            }
            if (tick == 520) {
                h.assertTrue(seen[1] == 3 && s.c().autonomyLine().contains(FOLLOW), "Given plenty: " + seen[1] + " lines, " + s.c().autonomyLine());
                f.done = true;
            }
        });
    }

    /** Under the fortress only later (it comes to hang over him): he says it then. */
    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 900)
    public static void comeUnderTheFortressLaterHeSaysItThen(GameTestHelper h) {
        var f = new Foot(h, 0, 64);
        boolean[] moved = {false};
        f.run(s -> { }, s -> {
            if (!moved[0]) {
                if (!s.c().autonomyLine().contains(WAIT)) return;
                f.piece(ABOVE);
                moved[0] = true;
            } else if (s.c().autonomyLine().contains(UP)) f.done = true;
        });
    }

    /** Seven under the walking floor: the bridge itself begins only two over his feet. */
    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 600)
    public static void sevenUnderTheWalkwayHeSaysItToo(GameTestHelper h) {
        var f = new Foot(h, 7, 64);
        f.run(s -> { }, s -> { if (s.c().autonomyLine().contains(UP)) f.done = true; });
    }

    /** Building his way is switched off: no promise to come. */
    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 600)
    public static void withBuildingOffHeDoesNotPromiseToCome(GameTestHelper h) {
        var f = new Foot(h, ABOVE, 64);
        f.run(s -> s.c().setBuildWay(false), s -> {
            String line = s.c().autonomyLine();
            if (!line.contains(UP)) return;
            h.assertTrue(line.contains("выключено") && !line.contains(FOLLOW), "Said: " + line);
            f.done = true;
        });
    }

    /** «Стоп» in the middle of the climb, then «продолжай»: he still gets up to the player, unhurt. */
    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 3000)
    public static void stoppedOnTheWayUpAndToldToGoOnHeStillGetsUp(GameTestHelper h) {
        var f = new Foot(h, ABOVE, 64);
        long[] step = {0, 0};
        f.run(s -> { }, s -> {
            if (step[0] == 0) {
                if (!s.c().autonomyLine().contains(UP)) return;
                f.ledge(s); step[0] = 1;
            } else if (step[0] == 1 && s.c().getY() >= f.base.getY() + 4) {
                s.order("stop"); step[0] = 2; step[1] = h.getTick();
            } else if (step[0] == 2 && h.getTick() >= step[1] + 100) {
                h.assertTrue(s.c().distanceToSqr(s.p()) > 16, "Up already: «стоп» did not stop him");
                s.order("goal_resume"); step[0] = 3;
            } else if (step[0] == 3 && s.c().getY() > f.base.getY() + ABOVE && s.c().distanceToSqr(s.p()) <= 16) {
                h.assertTrue(s.c().getHealth() == s.c().getMaxHealth(), "Hurt: " + s.c().getHealth());
                f.done = true;
            }
        });
    }

    /** On the floor of the fortress already: the old words and nothing about going up. */
    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 600)
    public static void onTheFortressFloorNothingIsSaidOfGoingUp(GameTestHelper h) {
        var f = new Foot(h, 0, 64);
        f.run(s -> { }, s -> {
            if (!s.c().autonomyLine().contains(WAIT)) return;
            h.assertTrue(!s.c().autonomyLine().contains(UP), "Said: " + s.c().autonomyLine());
            f.done = true;
        });
    }

    /** «Стоп» before he has spoken: he says nothing of the blazes. */
    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 600)
    public static void stoppedAtTheFootHeSaysNothing(GameTestHelper h) {
        var f = new Foot(h, ABOVE, 64);
        long[] since = {0};
        f.run(s -> s.order("stop"), s -> {
            h.assertTrue(!s.c().autonomyLine().contains(UP), "Said after «стоп»: " + s.c().autonomyLine());
            if (++since[0] > 200) f.done = true;
        });
    }

    /** Game 31.12: the walk ended «крепость рядом, только выше на 25» and the goal asked to be led to the fortress again and again. */
    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 600)
    public static void farUnderTheFortressItIsReachedAndHeSaysItUnbidden(GameTestHelper h) {
        var f = new Foot(h, 30, 64);
        f.run(s -> { }, s -> { if (s.c().autonomyLine().contains(UP)) f.done = true; });
    }

    /** The walk stops eight blocks short of the outer piece, in a chunk that names no fortress: that is at it all the same. */
    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 600)
    public static void shortOfTheOuterPieceInTheNextChunkItIsReachedToo(GameTestHelper h) {
        var f = new Foot(h, ABOVE, 64);
        f.besideChunk = true;
        f.run(s -> { }, s -> { if (s.c().autonomyLine().contains(UP)) f.done = true; });
    }

    /** Game 31.12: a blaze over his head that he could not reach held the danger pause, and he said nothing for minutes. */
    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 900)
    public static void aBlazeOverHisHeadDoesNotKeepHimSilent(GameTestHelper h) {
        var f = new Foot(h, ABOVE, 64);
        var blaze = new net.minecraft.world.entity.monster.Blaze[1];
        long[] said = {0, -1};
        f.run(s -> {
            blaze[0] = net.minecraft.world.entity.EntityType.BLAZE.create(f.nether);
            blaze[0].setNoAi(true); blaze[0].setInvulnerable(true); blaze[0].setPersistenceRequired();
            blaze[0].moveTo(f.base.getX() + 9.5, f.base.getY() + 13, f.base.getZ() + 8.5);
            f.nether.addFreshEntity(blaze[0]);
            s.c().setTarget(blaze[0]);
        }, s -> {
            s.c().setTarget(blaze[0]);
            if (said[1] < 0) {
                if (!s.c().autonomyLine().contains(UP)) return;
                said[0] = s.c().autonomyLineSerial(); said[1] = h.getTick();
            } else if (h.getTick() == said[1] + 200) {
                h.assertTrue(s.c().autonomyLineSerial() == said[0], "Said again: " + s.c().autonomyLine());
                blaze[0].discard();
                f.done = true;
            }
        });
    }

    /** A box of the Nether's own, open high enough to climb in, and a fortress whose one piece hangs {@code above} over his feet. */
    private static final class Foot {
        final GameTestHelper h;
        final ServerLevel nether;
        final BlockPos base;
        private final int above, blocks;
        private final Item item;
        private CompanionDragonGoalTests.Scene scene;
        boolean done, besideChunk;

        Foot(GameTestHelper h, int above, int blocks) { this(h, above, Items.NETHERRACK, blocks); }

        Foot(GameTestHelper h, int above, Item item, int blocks) {
            this.h = h; this.above = above; this.item = item; this.blocks = blocks;
            nether = h.getLevel().getServer().getLevel(Level.NETHER);
            base = new BlockPos(4032 + 128 * BOXES.getAndIncrement(), 150, 3616);
            var home = new ChunkPos(base);
            nether.setChunkForced(home.x, home.z, true);
            for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) nether.getChunk(home.x + x, home.z + z);
            ChunkPos.rangeClosed(home, 1).forEach(at -> {
                var chunk = nether.getChunk(at.x, at.z);
                chunk.setAllStarts(java.util.Map.of()); chunk.setAllReferences(java.util.Map.of());
            });
            for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) for (int y = 0; y <= 18; y++) {
                boolean shell = x == 0 || x == 15 || z == 0 || z == 15 || y == 0 || y == 18;
                nether.setBlockAndUpdate(base.offset(x, y, z), (shell ? Blocks.BEDROCK : Blocks.AIR).defaultBlockState());
            }
        }

        /** The one piece of the fortress: a bridge as the game builds it, its walking floor {@code up} blocks over his feet. */
        void piece(int up) {
            var structure = nether.registryAccess().registryOrThrow(Registries.STRUCTURE).getOrThrow(BuiltinStructures.FORTRESS);
            var chunk = nether.getChunkAt(base.offset(besideChunk ? 16 : 0, 0, 0));
            // A bridge's box begins five cells under the floor one walks on.
            int y = base.getY() + 1 + up - 5;
            int x = base.getX() + (besideChunk ? 16 : 4);
            var box = new BoundingBox(x, y, base.getZ(), x + 4, y + 9, base.getZ() + 15);
            chunk.setStartForStructure(structure, new StructureStart(structure, chunk.getPos(), 0,
                    new PiecesContainer(List.of(new NetherFortressPieces.BridgeStraight(0, RandomSource.create(), box, Direction.NORTH)))));
            chunk.addReferenceForStructure(structure, chunk.getPos().toLong());
        }

        /** The player goes up: a ledge at the floor's height, and he on it. */
        void ledge(CompanionDragonGoalTests.Scene s) {
            for (int x = 11; x <= 14; x++) for (int z = 6; z <= 10; z++) nether.setBlockAndUpdate(base.offset(x, above, z), Blocks.NETHER_BRICKS.defaultBlockState());
            s.p().teleportTo(nether, base.getX() + 12.5, base.getY() + above + 1, base.getZ() + 8.5, 0, 0);
            s.p().setOnGround(true);
        }

        /** The goal is taken where he stands; {@code first} once it is, {@code each} every tick until {@link #done}. */
        void run(java.util.function.Consumer<CompanionDragonGoalTests.Scene> first, java.util.function.Consumer<CompanionDragonGoalTests.Scene> each) {
            var home = new ChunkPos(base);
            h.onEachTick(() -> {
                if (scene == null) {
                    if (!nether.isPositionEntityTicking(base) || !nether.areEntitiesLoaded(home.toLong())) return;
                    scene = CompanionDragonGoalTests.in(h, nether, base);
                    scene.gear();
                    scene.c().setItem(5, new ItemStack(Items.ENDER_PEARL, 15));
                    if (blocks > 0) scene.c().setItem(6, new ItemStack(item, blocks));
                    piece(above);
                    scene.start();
                    first.accept(scene);
                    return;
                }
                if (!done) each.accept(scene);
            });
            h.succeedWhen(() -> {
                h.assertTrue(done, scene == null ? "Not loaded" : "At " + scene.c().position() + ", line «" + scene.c().autonomyLine() + "» | " + scene.told());
                scene.leave(h);
                nether.setChunkForced(home.x, home.z, false);
            });
        }
    }
}
