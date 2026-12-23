package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionActionResult;
import dev.aicompanion.entity.CompanionCaveTrail;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionCaveExitTests {
    private static final BlockPos MOUTH = new BlockPos(4, 8, 10);
    private static final BlockPos END = new BlockPos(20, 4, 24);

    @GameTest(template = "tall_tree", skyAccess = true, timeoutTicks = 140)
    public static void caveTrailSamplesEverySecondUnlessThePlayerChoosesHalfASecond(GameTestHelper h) {
        Cave cave = new Cave(h);
        BlockPos firstStep = new BlockPos(5, 7, 10), secondStep = new BlockPos(6, 6, 10);
        h.startSequence()
            .thenWaitUntil(() -> h.assertTrue(cave.rememberedTrail().length > 0, "Waiting for an open-sky sample"))
            .thenExecute(() -> {
                // Terrain and lighting may settle after the first scheduled sample. The first recorded point
                // still has to land on the one-second tick, and the two underground intervals below are exact.
                h.assertTrue(cave.guide.tickCount % 20 == 0, "The initial trail point was recorded between samples");
                cave.expectTrail(MOUTH);
                cave.placeTogether(firstStep);
            }).thenIdle(19).thenExecute(() -> cave.expectTrail(MOUTH))
            .thenIdle(1).thenExecute(() -> {
                cave.expectTrail(MOUTH, firstStep);
                CompanionEvents.setCaveExitPreferences(cave.guide, true, 10, CompanionCaveTrail.DEFAULT_POINTS);
                cave.placeTogether(secondStep);
            }).thenIdle(9).thenExecute(() -> cave.expectTrail(MOUTH, firstStep))
            .thenIdle(1).thenExecute(() -> cave.expectTrail(MOUTH, firstStep, secondStep))
            .thenSucceed();
    }

    @GameTest(template = "tall_tree", skyAccess = true, timeoutTicks = 100)
    public static void resizesTheRememberedDescentAndKeepsItsEntranceAcrossReload(GameTestHelper h) {
        Cave cave = new Cave(h);
        cave.placeTogether(END);
        // Restore a full trail from an older world, with no saved capacity. Its last cell is one step west.
        var expected = new ArrayList<BlockPos>();
        for (int i = 1024; i > 0; i--) expected.add(END.west(i));
        var saved = cave.guide.saveWithoutId(new CompoundTag());
        var oldTrail = new CompoundTag();
        oldTrail.putString("Dimension", h.getLevel().dimension().location().toString());
        oldTrail.putLongArray("Steps", expected.stream().map(h::absolutePos).mapToLong(BlockPos::asLong).toArray());
        saved.put("CaveDescent", oldTrail);
        cave.reload(saved);
        cave.expectTrail(expected.toArray(BlockPos[]::new));

        h.startSequence().thenIdle(25).thenExecute(() -> {
            expected.remove(1);
            expected.add(END);
            cave.expectTrail(expected.toArray(BlockPos[]::new));
            CompanionEvents.setCaveExitPreferences(cave.guide, true, 5, CompanionCaveTrail.MAX_POINTS);
            cave.placeTogether(END.north());
        }).thenIdle(10).thenExecute(() -> {
            expected.add(END.north());
            cave.expectTrail(expected.toArray(BlockPos[]::new));
            CompanionEvents.setCaveExitPreferences(cave.guide, true, 5, CompanionCaveTrail.MIN_POINTS);
            expected.subList(1, expected.size() - CompanionCaveTrail.MIN_POINTS + 1).clear();
            cave.expectTrail(expected.toArray(BlockPos[]::new));
            cave.reload();
            cave.expectTrail(expected.toArray(BlockPos[]::new));
            cave.placeTogether(END.north(2));
        }).thenIdle(10).thenExecute(() -> {
            expected.remove(1);
            expected.add(END.north(2));
            cave.expectTrail(expected.toArray(BlockPos[]::new));
        }).thenSucceed();
    }

    @GameTest(template = "tall_tree", skyAccess = true, timeoutTicks = 1650)
    public static void retracesTheVisitedForkAndWaitsForThePlayer(GameTestHelper h) {
        Cave cave = new Cave(h);
        CompanionEvents.setLandscapeUnderstanding(cave.guide, false);
        long[] id = {0};
        Vec3[] waiting = {null};
        boolean[] passedFork = {false};
        h.onEachTick(() -> {
            if (id[0] == 0) return;
            BlockPos at = cave.relative(cave.guide.blockPosition());
            passedFork[0] |= at.getX() < 19 && at.getZ() >= 10 && at.getZ() <= 11;
            h.assertTrue(at.getX() <= 22, "Led the player into the unvisited branch at " + at);
        });
        cave.descend().thenExecute(cave::reload).thenExecute(() -> id[0] = cave.order())
            .thenWaitUntil(() -> h.assertTrue(cave.guide.autonomyLine().contains("Подожду тебя здесь"),
                    "The guide has not asked the player to catch up: " + cave.detail()))
            .thenIdle(10).thenExecute(() -> {
                waiting[0] = cave.guide.position();
                h.assertTrue(cave.guide.distanceToSqr(cave.owner) > 9 && !cave.outside(cave.guide.blockPosition()),
                        "Did not lead ahead and wait underground: " + cave.detail());
            }).thenIdle(45).thenExecute(() -> {
                h.assertTrue(cave.guide.workResult(id[0]) == null && waiting[0].distanceToSqr(cave.guide.position()) < 1,
                        "Walked on or reported arrival while the player stayed behind: " + cave.detail());
                cave.followToExit(id[0], MOUTH.getY(), false, () -> {
                    h.assertTrue(passedFork[0] && cave.guide.blockPosition().closerThan(h.absolutePos(MOUTH), 4),
                            "Missed the turn back to the remembered entrance: " + cave.detail());
                    h.assertTrue(cave.guide.getMainHandItem().getDamageValue() == 0, "Mined a shortcut along the intact route");
                });
            });
    }

    @GameTest(template = "tall_tree", skyAccess = true, timeoutTicks = 2350)
    public static void cutsAPlayerWalkableStairPastACaveIn(GameTestHelper h) {
        Cave cave = new Cave(h);
        cave.descend().thenExecute(() -> {
            cave.terrain.fill(20, 4, 16, 21, 6, 17, Blocks.STONE);
            h.assertTrue(cave.nextStep(cave.owner.blockPosition(), h.absolutePos(MOUTH)) == null,
                    "The collapsed fixture still has a walkable exit");
            long id = cave.order();
            boolean[] swung = {false}, sawDrop = {false};
            h.onEachTick(() -> {
                swung[0] |= cave.guide.swinging;
                sawDrop[0] |= !h.getLevel().getEntitiesOfClass(ItemEntity.class, cave.guide.getBoundingBox().inflate(5),
                        drop -> drop.getItem().is(Items.COBBLESTONE)).isEmpty();
            });
            cave.followToExit(id, 12, true, () -> {
                h.assertTrue(swung[0] && cave.guide.getMainHandItem().getDamageValue() > 0 && sawDrop[0], "No physical mining of the rock");
            });
        });
    }

    /**
     * The sealed cave of {@link #refusesToFloodASealedCaveForAnExit}, with the one wall that is not bedrock of stone the player set down
     * himself (andesite, as the game tells it) and dry rock behind it: no step is cut through his wall, and the guide gives up. Without the
     * check he cuts through it.
     */
    @GameTest(template = "tall_tree", skyAccess = true, timeoutTicks = 800)
    public static void cutsNoStairThroughStoneThePlayerSetDown(GameTestHelper h) {
        Cave cave = new Cave(h);
        java.util.List<BlockPos> wall = new ArrayList<>();
        long[] id = {0};
        cave.descend().thenExecute(() -> {
            cave.terrain.fill(18, 3, 22, 23, 7, 26, Blocks.BEDROCK);
            cave.terrain.fill(20, 4, 23, 21, 6, 25, Blocks.AIR);
            cave.terrain.fill(23, 4, 23, 23, 7, 25, Blocks.STONE);
            for (int y = 4; y <= 7; y++) for (int z = 23; z <= 25; z++) {
                BlockPos at = h.absolutePos(new BlockPos(22, y, z));
                h.getLevel().setBlock(at, Blocks.ANDESITE.defaultBlockState(), 2 | 16);
                net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.level.BlockEvent.EntityPlaceEvent(
                        net.neoforged.neoforge.common.util.BlockSnapshot.create(h.getLevel().dimension(), h.getLevel(), at), Blocks.AIR.defaultBlockState(), cave.owner));
                wall.add(at);
            }
            id[0] = cave.order();
        }).thenWaitUntil(() -> {
            for (BlockPos at : wall) h.assertTrue(h.getLevel().getBlockState(at).is(Blocks.ANDESITE), "Cut through the player's stone at " + cave.relative(at) + " | " + cave.detail());
            h.assertTrue(cave.guide.workResult(id[0]) != null, "Still guiding: " + cave.detail());
        }).thenExecute(() -> h.assertTrue(cave.guide.workResult(id[0]).status() == CompanionActionResult.Status.BLOCKED,
                "Claimed a way out through the player's wall: " + cave.guide.workResult(id[0]).message())).thenSucceed();
    }

    @GameTest(template = "tall_tree", skyAccess = true, timeoutTicks = 850)
    public static void stoppingACaveGuideKeepsTheSameOrderCancelled(GameTestHelper h) {
        Cave cave = new Cave(h);
        long[] id = {0};
        Vec3[] stopped = {null};
        cave.descend().thenExecute(() -> id[0] = cave.order())
            .thenIdle(12).thenExecute(() -> {
                CompanionEvents.executeAction(cave.owner, "stop", "", 1);
                stopped[0] = cave.guide.position();
            }).thenIdle(70).thenExecute(() -> {
                var result = cave.guide.workResult(id[0]);
                h.assertTrue(result != null && result.status() == CompanionActionResult.Status.CANCELLED
                        && !cave.guide.hasActiveWorkOrder() && cave.guide.position().distanceToSqr(stopped[0]) < 2,
                        "Continued the cancelled guide order: " + cave.detail());
            }).thenSucceed();
    }

    @GameTest(template = "tall_tree", skyAccess = true, timeoutTicks = 700)
    public static void disablingCaveGuidanceCancelsTheOrderAcrossReload(GameTestHelper h) {
        Cave cave = new Cave(h);
        long[] id = {0};
        cave.descend().thenExecute(() -> id[0] = cave.order()).thenIdle(15).thenExecute(() -> {
            CompanionEvents.setCaveExitPreferences(cave.guide, false, 10, CompanionCaveTrail.DEFAULT_POINTS);
            var retry = CompanionEvents.executeAction(cave.owner, "find_cave_exit", "", 1);
            h.assertTrue(!retry.success() && !cave.guide.hasActiveWorkOrder(), "A disabled guide took a new order");
        }).thenExecute(cave::reload).thenExecute(() -> cave.placeTogether(MOUTH)).thenIdle(25).thenExecute(() -> {
            cave.expectTrail();
            var result = cave.guide.workResult(id[0]);
            h.assertTrue(result != null && result.status() == CompanionActionResult.Status.CANCELLED
                    && !cave.guide.hasActiveWorkOrder(), "The disabled guide resumed or forgot the cancelled work id");
            var retry = CompanionEvents.executeAction(cave.owner, "find_cave_exit", "", 1);
            h.assertTrue(retry.status() == CompanionActionResult.Status.BLOCKED && !cave.guide.hasActiveWorkOrder(),
                    "Reload re-enabled the guide before settings synchronised: " + retry.message());
            var survey = CompanionEvents.executeAction(cave.owner, "survey_terrain", "biome", 1);
            h.assertTrue(survey.success(), "Disabling cave guidance blocked the separate terrain survey: " + survey.message());
        }).thenSucceed();
    }

    @GameTest(template = "tall_tree", skyAccess = true, timeoutTicks = 800)
    public static void refusesToFloodASealedCaveForAnExit(GameTestHelper h) {
        Cave cave = new Cave(h);
        long[] id = {0};
        cave.descend().thenExecute(() -> {
            // All other directions are bedrock. The only mineable wall holds the hillside's water back.
            cave.terrain.fill(18, 3, 22, 23, 7, 26, Blocks.BEDROCK);
            cave.terrain.fill(20, 4, 23, 21, 6, 25, Blocks.AIR);
            cave.terrain.fill(22, 4, 23, 22, 7, 25, Blocks.STONE);
            cave.terrain.fill(23, 4, 23, 23, 7, 25, Blocks.WATER);
            id[0] = cave.order();
        }).thenWaitUntil(() -> h.assertTrue(cave.guide.workResult(id[0]) != null, "Still searching inside the sealed cave"))
            .thenExecute(() -> {
                var result = cave.guide.workResult(id[0]);
                h.assertTrue(result.status() == CompanionActionResult.Status.BLOCKED && result.evidence() == null,
                        "Claimed a way out of the sealed cave: " + result.message());
                for (int y = 4; y <= 7; y++) for (int z = 23; z <= 25; z++)
                    h.assertTrue(h.getBlockState(new BlockPos(22, y, z)).is(Blocks.STONE), "Opened the flooded wall");
                h.assertTrue(cave.guide.getMainHandItem().getDamageValue() == 0 && !cave.guide.isInWater(),
                        "Dug at the unsafe wall or flooded the guide");
            }).thenSucceed();
    }

    private static final class Cave {
        final GameTestHelper h;
        final MarathonTerrain terrain;
        CompanionEntity guide;
        final ServerPlayer owner;

        Cave(GameTestHelper h) {
            this.h = h;
            terrain = new MarathonTerrain(h, 32, 24, 32, 0);
            terrain.fill(0, 12, 0, 31, 23, 31, Blocks.AIR);
            terrain.fill(0, 0, 0, 31, 11, 31, Blocks.STONE);
            terrain.fill(2, 8, 9, 4, 11, 12, Blocks.AIR);
            for (int x = 5; x <= 8; x++) {
                int y = 12 - x;
                terrain.fill(x, y, 10, x, y + 3, 11, Blocks.AIR);
            }
            terrain.fill(8, 4, 10, 21, 6, 11, Blocks.AIR);
            terrain.fill(20, 4, 11, 21, 6, 25, Blocks.AIR);
            // The unvisited fork also leads outdoors, closer than the remembered entrance.
            for (int x = 22; x <= 29; x++) terrain.fill(x, x - 17, 10, x, x - 14, 11, Blocks.AIR);
            guide = h.spawn(AICompanionMod.COMPANION.get(), MOUTH);
            owner = h.makeMockServerPlayerInLevel();
            guide.setOwnerId(owner.getUUID());
            owner.getPersistentData().putUUID("aicompanion:canonical_companion", guide.getUUID());
            guide.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_PICKAXE));
            guide.setFollowing(false);
            placeTogether(MOUTH);
        }

        // Stage the descent one adjacent cell at a time, through normal recording ticks, without seeding the memory.
        GameTestSequence descend() {
            // The cadence has its own test. Keep every staged turn in these navigation fixtures.
            CompanionEvents.setCaveExitPreferences(guide, true, 5, CompanionCaveTrail.DEFAULT_POINTS);
            var sequence = h.startSequence().thenIdle(25);
            for (int x = 5; x <= 20; x++) {
                BlockPos step = new BlockPos(x, Math.max(4, 12 - x), 10);
                sequence.thenExecute(() -> placeTogether(step)).thenIdle(8);
            }
            for (int z = 11; z <= END.getZ(); z++) {
                BlockPos step = new BlockPos(20, 4, z);
                sequence.thenExecute(() -> placeTogether(step)).thenIdle(8);
            }
            return sequence;
        }

        long[] rememberedTrail() {
            return guide.saveWithoutId(new CompoundTag()).getCompound("CaveDescent").getLongArray("Steps");
        }

        void expectTrail(BlockPos... expected) {
            long[] saved = rememberedTrail();
            h.assertTrue(saved.length == expected.length, "Expected " + expected.length + " samples at entity tick "
                    + guide.tickCount + ", found " + saved.length);
            for (int i = 0; i < saved.length; i++)
                h.assertTrue(BlockPos.of(saved[i]).equals(h.absolutePos(expected[i])), "Unexpected position at sample " + i);
        }

        void placeTogether(BlockPos at) {
            BlockPos p = h.absolutePos(at);
            guide.teleportTo(p.getX() + .5, p.getY(), p.getZ() + .5);
            guide.setDeltaMovement(Vec3.ZERO);
            guide.setOnGround(true);
            BlockPos beside = at.getZ() <= 10 ? p.south() : p.east();
            owner.teleportTo(beside.getX() + .5, beside.getY(), beside.getZ() + .5);
        }

        void reload() {
            reload(guide.saveWithoutId(new CompoundTag()));
        }

        void reload(CompoundTag saved) {
            var uuid = guide.getUUID();
            guide.discard();
            guide = AICompanionMod.COMPANION.get().create(h.getLevel());
            guide.load(saved);
            h.assertTrue(h.getLevel().addFreshEntity(guide) && uuid.equals(guide.getUUID()) && owner.getUUID().equals(guide.getOwnerId()),
                    "Companion ownership was lost on reload");
        }

        long order() {
            var result = CompanionEvents.executeAction(owner, "find_cave_exit", "", 1);
            h.assertTrue(result.status() == CompanionActionResult.Status.ACCEPTED && guide.activeWorkId() > 0,
                    "Guide order was not accepted: " + result.message());
            return guide.activeWorkId();
        }

        boolean outside(BlockPos at) { return h.getLevel().canSeeSky(at); }

        BlockPos relative(BlockPos at) { return at.subtract(h.absolutePos(BlockPos.ZERO)); }

        String detail() { return relative(guide.blockPosition()) + ", player " + relative(owner.blockPosition()) + ", " + guide.getLastTaskResult(); }

        void followToExit(long id, int surfaceY, boolean crowdStairs, Runnable verify) {
            long[] stoppedAtLip = {-1};
            boolean[] askedForRoom = {false};
            Vec3[] held = {null};
            int[] stepsBack = {0};
            h.onEachTick(() -> {
                BlockPos target = guide.blockPosition();
                if (crowdStairs && !askedForRoom[0] && guide.autonomyLine().contains("ступень ниже")) {
                    askedForRoom[0] = true;
                    stepsBack[0] = 2;
                }
                var result = guide.workResult(id);
                if (result != null) {
                    h.assertTrue(result.status() == CompanionActionResult.Status.SUCCESS, result.message() + " " + detail());
                    h.assertTrue(atExit(target, surfaceY) && atExit(owner.blockPosition(), surfaceY)
                                    && stoppedAtLip[0] >= 0 && h.getTick() - stoppedAtLip[0] >= 24,
                            "Claimed arrival before the player stepped out onto the surface: " + detail());
                    var facts = result.evidence();
                    h.assertTrue(facts != null && facts.workId() == id && facts.action().equals("find_cave_exit")
                            && owner.getUUID().equals(facts.recipient()), "Missing evidence for the guide order");
                    h.assertTrue(!crowdStairs || askedForRoom[0] && stepsBack[0] == 0,
                            "The guide never asked the crowding player to clear his step");
                    verify.run();
                    h.succeed();
                } else if (crowdStairs && !askedForRoom[0] && (held[0] != null || relative(target).getY() >= END.getY() + 2
                        && !atExit(target, surfaceY) && guide.onGround() && guide.distanceToSqr(owner) <= 4 && standable(target))) {
                    // Stand on the guide's step until he asks for room, then follow the same route as a waiting player. The test holds him
                    // there: on a walled stair the two no longer shove each other, and he walked out to the exit with the player on his step.
                    if (held[0] == null) held[0] = guide.position();
                    guide.teleportTo(held[0].x, held[0].y, held[0].z);
                    guide.setDeltaMovement(Vec3.ZERO);
                    guide.setOnGround(true);
                    BlockPos step = BlockPos.containing(held[0]);
                    owner.teleportTo(step.getX() + .5, step.getY(), step.getZ() + .5);
                } else if (h.getTick() % 4 == 0) {
                    if (stepsBack[0] > 0) {
                        BlockPos back = nextStep(owner.blockPosition(), h.absolutePos(END));
                        h.assertTrue(back != null && back.getY() <= owner.blockPosition().getY(), "The player could not yield on the stairs");
                        owner.teleportTo(back.getX() + .5, back.getY(), back.getZ() + .5);
                        stepsBack[0]--;
                        return;
                    }
                    double followDistance = crowdStairs && !askedForRoom[0] ? 1 : 4;
                    if (guide.distanceToSqr(owner) <= followDistance && !atExit(target, surfaceY)) return;
                    BlockPos next = nextStep(owner.blockPosition(), target);
                    if (next == null) return;
                    // Stay on the last underground step while the guide stands just a block away, in daylight.
                    if (atExit(next, surfaceY) && stoppedAtLip[0] < 0 && atExit(target, surfaceY)) stoppedAtLip[0] = h.getTick();
                    if (atExit(next, surfaceY) && (stoppedAtLip[0] < 0 || h.getTick() - stoppedAtLip[0] < 24)) return;
                    owner.teleportTo(next.getX() + .5, next.getY(), next.getZ() + .5);
                }
            });
        }

        boolean atExit(BlockPos at, int surfaceY) {
            return relative(at).getY() >= surfaceY && standable(at) && outside(at);
        }

        // Move the mock player exactly one supported step along an actual two-block-high passage. Check jump headroom
        // over the lower cell too: the guide fitting through his newly cut hole does not prove a player can climb it.
        BlockPos nextStep(BlockPos from, BlockPos target) {
            record Step(BlockPos at, BlockPos first) {}
            if (from.equals(target) || !standable(target)) return null;
            var queue = new ArrayDeque<Step>();
            var seen = new HashSet<BlockPos>();
            queue.add(new Step(from, null));
            seen.add(from);
            while (!queue.isEmpty()) {
                Step step = queue.remove();
                for (Direction direction : Direction.Plane.HORIZONTAL) {
                    BlockPos side = step.at.relative(direction);
                    for (int dy = -1; dy <= 1; dy++) {
                        BlockPos next = side.above(dy);
                        if (seen.contains(next) || !standable(next)) continue;
                        BlockPos lower = dy > 0 ? step.at : next;
                        if (dy != 0 && !h.getLevel().isEmptyBlock(lower.above(2))) continue;
                        BlockPos first = step.first == null ? next : step.first;
                        if (next.equals(target)) return first;
                        queue.add(new Step(next, first));
                        seen.add(next);
                    }
                }
            }
            return null;
        }

        boolean standable(BlockPos at) {
            BlockPos p = relative(at);
            return p.getX() >= 0 && p.getX() < 32 && p.getZ() >= 0 && p.getZ() < 32 && p.getY() >= 1 && p.getY() <= 12
                    && h.getLevel().isEmptyBlock(at) && h.getLevel().isEmptyBlock(at.above())
                    && h.getLevel().getBlockState(at.below()).is(Blocks.STONE);
        }
    }
}
