package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.AbilitySettings;
import dev.aicompanion.client.CompanionDialogue;
import dev.aicompanion.client.CompanionFoundationOrder;
import dev.aicompanion.client.CompanionLocalAnswers;
import dev.aicompanion.client.CompanionParkLink;
import dev.aicompanion.client.CompanionServerPlanPort;
import dev.aicompanion.client.CompanionTaskQueue.Status;
import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.entity.CompanionBuildPlacement;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.entity.CompanionFoundation;
import dev.aicompanion.entity.CompanionFoundation.Material;
import dev.aicompanion.entity.CompanionFoundation.Plan;
import dev.aicompanion.entity.CompanionPillar;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.BeforeBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionFoundationTests {
    private static final BlockPos BASE = new BlockPos(16, 2, 14);
    private static final BlockPos HOLE = BASE.offset(2, 0, 1);
    private static final String HOUSE = "компактный дом";

    @BeforeBatch(batch = "foundation_night") public static void night(ServerLevel level) { level.setDayTime(18000); }

    @GameTest(template = "tall_tree", timeoutTicks = 2000, batch = "foundation_cobblestone")
    public static void fillsAHoleCutsATreeAndSpendsRealCobblestone(GameTestHelper h) {
        var setup = setup(h);
        h.setBlock(HOLE.below(), Blocks.AIR);
        h.setBlock(HOLE, Blocks.AIR);
        var trunk = BASE.offset(1, 1, 1);
        h.setBlock(trunk, Blocks.OAK_LOG);
        h.setBlock(trunk.above(), Blocks.OAK_LOG);
        h.setBlock(trunk.above(2), Blocks.OAK_LEAVES);
        h.setBlock(BASE.offset(3, 1, 2), Blocks.DIRT);
        setup.companion().setItem(0, new ItemStack(Items.COBBLESTONE, 13));
        setup.companion().setItem(1, new ItemStack(Items.IRON_AXE));
        setup.companion().setItem(2, new ItemStack(Items.IRON_SHOVEL));
        var plan = new Plan(h.absolutePos(BASE), 4, 3, Material.COBBLESTONE);
        h.assertTrue(CompanionFoundation.estimate(h.getLevel(), plan) == 13, "The fill underneath was not counted");
        var order = CompanionBuildPlacement.startFoundation(setup.player(), plan, null);
        h.assertTrue(order.workId() != 0, "Foundation was refused: " + order.refusal());
        h.succeedWhen(() -> {
            var result = CompanionBuildPlacement.foundationResult(setup.player(), order.workId());
            h.assertTrue(result != null && result.success(), result == null ? setup.companion().getLastTaskResult() : result.message());
            for (int x = 0; x < 4; x++) for (int z = 0; z < 3; z++)
                h.assertBlockPresent(Blocks.COBBLESTONE, BASE.offset(x, 0, z));
            h.assertBlockPresent(Blocks.COBBLESTONE, HOLE.below());
            h.assertBlockPresent(Blocks.AIR, trunk);
            h.assertBlockPresent(Blocks.AIR, trunk.above());
            h.assertBlockPresent(Blocks.AIR, trunk.above(2));
            h.assertBlockPresent(Blocks.AIR, BASE.offset(3, 1, 2));
            h.assertTrue(!setup.companion().getStoredItemsForAi().contains("minecraft:cobblestone"), "Filled without paying for blocks");
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 2400, batch = "foundation_house")
    public static void offersTheTurnedHouseFootprintAndAcceptsTheFinishedDirtSurface(GameTestHelper h) {
        var setup = setup(h);
        h.setBlock(BASE.offset(1, 1, 1), Blocks.SHORT_GRASS);
        var corner = h.absolutePos(BASE);
        var preview = CompanionBuildPlacement.preview(h.getLevel(), HOUSE, 1);
        h.assertTrue(preview != null, "No house preview");
        BlockPos hole = BASE.offset(firstInteriorFloor(preview));
        h.setBlock(hole, Blocks.AIR);
        h.setBlock(hole.below(), Blocks.AIR);
        setup.companion().setItem(0, new ItemStack(Items.DIRT, 32));
        var refused = CompanionBuildPlacement.settle(setup.player(), HOUSE, 1, corner);
        var proposal = refused.foundation();
        h.assertTrue(proposal != null, "No foundation proposed: " + refused.why());
        h.assertTrue(proposal.plan().width() == preview.sizeX() && proposal.plan().depth() == preview.sizeZ(), "Wrong rotated footprint");
        h.assertTrue(proposal.house().rotation() == 1 && proposal.house().corner().equals(proposal.plan().corner().above()), "House moved away from its foundation");
        h.assertBlockPresent(Blocks.AIR, hole);
        h.assertTrue(!setup.companion().hasActiveWorkOrder(), "Suggestion started work before confirmation");
        var order = CompanionBuildPlacement.startFoundation(setup.player(), proposal.plan(), proposal.house());
        h.assertTrue(order.workId() != 0, "Suggested foundation refused: " + order.refusal());
        h.succeedWhen(() -> {
            var result = CompanionBuildPlacement.foundationResult(setup.player(), order.workId());
            h.assertTrue(result != null && result.success(), result == null ? setup.companion().getLastTaskResult() : result.message());
            h.assertBlockPresent(Blocks.DIRT, hole);
            var saved = new CompoundTag();
            setup.companion().addAdditionalSaveData(saved);
            h.assertTrue(saved.contains("Foundations"), "The finished surface is lost on save");
            var house = proposal.house();
            var placed = CompanionBuildPlacement.settle(setup.player(), house.name(), house.rotation(), house.corner());
            h.assertTrue(placed.why() == null, "House refused its finished foundation: " + placed.why());
        });
    }

    @GameTest(template = "tall_tree", batch = "foundation_refusals")
    public static void respectsTheSwitchAndProtectsChests(GameTestHelper h) {
        var setup = setup(h);
        h.setBlock(HOLE, Blocks.AIR);
        var plan = new Plan(h.absolutePos(BASE), 3, 3, Material.DIRT);
        CompanionBuildPlacement.setFoundationEnabled(setup.companion(), false);
        var disabled = CompanionBuildPlacement.startFoundation(setup.player(), plan, null);
        h.assertTrue(disabled.refusal() != null && disabled.refusal().contains("выключены"), "Disabled foundation was accepted");
        var preview = CompanionBuildPlacement.preview(h.getLevel(), HOUSE, 1);
        h.setBlock(BASE.offset(firstInteriorFloor(preview)), Blocks.AIR);
        var invalidHouse = CompanionBuildPlacement.settle(setup.player(), HOUSE, 1, h.absolutePos(BASE));
        h.assertTrue(invalidHouse.why() != null && invalidHouse.foundation() == null, "Disabled foundation was offered");
        String all = "companion abilities 1000";
        var abilities = CompanionLocalAnswers.answer(all, "умения", "foundation-on", AbilitySettings.DEFAULT);
        var without = CompanionLocalAnswers.answer(all, "умения", "foundation-off",
                AbilitySettings.DEFAULT.with(AbilitySettings.Switch.FOUNDATION, false));
        h.assertTrue(abilities.contains("кладу фундаменты") && !without.contains("кладу фундаменты") && without.contains("строю дом"), "Wrong abilities with foundations disabled");
        CompanionBuildPlacement.setFoundationEnabled(setup.companion(), true);
        h.setBlock(HOLE.above(), Blocks.CHEST);
        var protectedSite = CompanionBuildPlacement.startFoundation(setup.player(), plan, null);
        h.assertTrue(protectedSite.refusal() != null && protectedSite.workId() == 0, "Chest was approved for removal");
        h.assertBlockPresent(Blocks.CHEST, HOLE.above());
        h.setBlock(HOLE.above(), Blocks.AIR);
        BlockPos raised = BASE.offset(1, 1, 1);
        var old = BlockSnapshot.create(h.getLevel().dimension(), h.getLevel(), h.absolutePos(raised));
        h.setBlock(raised, Blocks.DIRT);
        CompanionEvents.onBlockPlaced(new BlockEvent.EntityPlaceEvent(old, Blocks.AIR.defaultBlockState(), setup.player()));
        var protectedDirt = CompanionBuildPlacement.startFoundation(setup.player(), plan, null);
        h.assertTrue(protectedDirt.workId() == 0 && protectedDirt.refusal() != null, "Player-placed dirt was approved for removal");
        h.assertBlockPresent(Blocks.DIRT, raised);
        h.assertBlockPresent(Blocks.AIR, HOLE);
        h.assertTrue(!setup.companion().hasActiveWorkOrder(), "A refusal started work");
        h.succeed();
    }

    @GameTest(template = "tall_tree", timeoutTicks = 3200, batch = "foundation_gather_stone")
    public static void minesCobblestoneAndReturnsToFinishTheSamePlot(GameTestHelper h) {
        var setup = setup(h);
        setup.companion().setItem(0, new ItemStack(Items.IRON_PICKAXE));
        var quarry = new BlockPos(13, 3, 20);
        for (int x = 0; x < 4; x++) h.setBlock(quarry.offset(x, 0, 0), Blocks.STONE);
        var plan = new Plan(h.absolutePos(BASE), 2, 2, Material.COBBLESTONE);
        var order = CompanionBuildPlacement.startFoundation(setup.player(), plan, null);
        h.assertTrue(order.workId() != 0, "Foundation was refused: " + order.refusal());
        h.succeedWhen(() -> {
            assertFinished(h, setup, order);
            for (int x = 0; x < 2; x++) for (int z = 0; z < 2; z++) h.assertBlockPresent(Blocks.COBBLESTONE, BASE.offset(x, 0, z));
            for (int x = 0; x < 4; x++) h.assertBlockPresent(Blocks.AIR, quarry.offset(x, 0, 0));
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 3200, batch = "foundation_gather_dirt")
    public static void digsDirtOutsideThePlotAndKeepsTheExistingFooting(GameTestHelper h) {
        var setup = setup(h);
        h.setBlock(BASE.offset(1, 0, 1), Blocks.AIR);
        var plan = new Plan(h.absolutePos(BASE), 2, 2, Material.DIRT);
        var order = CompanionBuildPlacement.startFoundation(setup.player(), plan, null);
        h.assertTrue(order.workId() != 0, "Foundation was refused: " + order.refusal());
        h.succeedWhen(() -> {
            assertFinished(h, setup, order);
            for (int x = -1; x < 3; x++) for (int z = -1; z < 3; z++) {
                h.assertBlockPresent(Blocks.DIRT, BASE.offset(x, 0, z));
                h.assertBlockPresent(Blocks.DIRT, BASE.offset(x, -1, z));
            }
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 3200, batch = "foundation_water")
    public static void spansWaterWithoutNeedingBlocksUnderTheWholeSurface(GameTestHelper h) {
        var setup = setup(h);
        setup.companion().setItem(0, new ItemStack(Items.DIRT, 8));
        for (int y = 0; y >= -4; y--) for (int x = 1; x < 3; x++) for (int z = 0; z < 2; z++)
            h.setBlock(BASE.offset(x, y, z), Blocks.WATER);
        var plan = new Plan(h.absolutePos(BASE), 3, 2, Material.DIRT);
        h.assertTrue(CompanionFoundation.estimate(h.getLevel(), plan) == 4, "Deep water is not counted as an extra layer");
        var order = CompanionBuildPlacement.startFoundation(setup.player(), plan, null);
        h.assertTrue(order.workId() != 0, "Water foundation was refused: " + order.refusal());
        h.succeedWhen(() -> {
            assertFinished(h, setup, order);
            for (int x = 0; x < 3; x++) for (int z = 0; z < 2; z++) h.assertBlockPresent(Blocks.DIRT, BASE.offset(x, 0, z));
            h.assertBlockPresent(Blocks.WATER, BASE.offset(2, -1, 1));
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 4800, batch = "foundation_high")
    public static void clearsAYoungTreeAboveTheOldThreeBlockLimit(GameTestHelper h) {
        var setup = setup(h);
        setup.companion().setItem(0, new ItemStack(Items.IRON_AXE));
        setup.companion().setItem(1, new ItemStack(Items.DIRT, 16));
        var trunk = BASE.offset(1, 1, 1);
        for (int y = 0; y < 10; y++) h.setBlock(trunk.above(y), Blocks.OAK_LOG);
        h.setBlock(trunk.above(10), Blocks.OAK_LEAVES);
        var plan = new Plan(h.absolutePos(BASE), 3, 3, Material.DIRT);
        var order = CompanionBuildPlacement.startFoundation(setup.player(), plan, null);
        h.assertTrue(order.workId() != 0, "High clearing was refused: " + order.refusal());
        h.succeedWhen(() -> {
            assertFinished(h, setup, order);
            for (int y = 0; y <= 10; y++) h.assertBlockPresent(Blocks.AIR, trunk.above(y));
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 3200, batch = "foundation_ask_dirt")
    public static void asksForOnlyTheRemainingDirtWhenNoDigSiteExists(GameTestHelper h) {
        var setup = setup(h);
        for (int x = 0; x <= 30; x++) for (int z = 2; z <= 30; z++) {
            h.setBlock(new BlockPos(x, 1, z), Blocks.BEDROCK);
            h.setBlock(new BlockPos(x, 2, z), Blocks.BEDROCK);
            for (int y = 3; y <= 9; y++) h.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        }
        h.setBlock(BASE, Blocks.DIRT);
        h.setBlock(BASE.offset(1, 0, 0), Blocks.DIRT);
        h.setBlock(BASE.offset(0, 0, 1), Blocks.DIRT);
        var missing = BASE.offset(1, 0, 1);
        h.setBlock(missing, Blocks.AIR);
        var order = CompanionBuildPlacement.startFoundation(setup.player(), new Plan(h.absolutePos(BASE), 2, 2, Material.DIRT), null);
        h.assertTrue(order.workId() != 0, "Foundation was refused: " + order.refusal());
        h.succeedWhen(() -> {
            var result = CompanionBuildPlacement.foundationResult(setup.player(), order.workId());
            h.assertTrue(result != null && !result.success() && result.message().contains("1 блоков земли"), result == null
                    ? setup.companion().getLastTaskResult() : result.message());
            h.assertBlockPresent(Blocks.AIR, missing);
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 1600, batch = "foundation_queue")
    public static void foundationWaitsInTasksThenReportsItsOwnCompletion(GameTestHelper h) {
        var setup = setup(h);
        var missing = BASE.offset(1, 0, 1);
        h.setBlock(missing, Blocks.AIR);
        setup.companion().setItem(0, new ItemStack(Items.DIRT));
        var plan = new Plan(h.absolutePos(BASE), 3, 2, Material.DIRT);
        var order = new CompanionFoundationOrder(plan, null, h.getLevel().dimension().location().toString());
        var step = order.step();
        h.assertTrue(order.equals(CompanionFoundationOrder.read(step.item(), step.slot(), step.location())), "Queued footprint changed");
        h.assertTrue(CompanionDialogue.describe(step).equals("Фундамент 3×2 · Земля"), "Wrong task title");
        h.assertTrue(CompanionServerPlanPort.limitSeconds(step) == 0, "The plan would cut off a foundation that is still being laid after "
                + CompanionServerPlanPort.limitSeconds(step) + " s");
        var ghost = CompanionFoundation.preview(plan.width(), plan.depth(), plan.material());
        h.assertTrue(ghost.sizeY() == 1 && ghost.blocks().size() == 6
                && ghost.blocks().stream().allMatch(block -> block.rel().getY() == 0 && block.state().is(Blocks.DIRT)),
                "Foundation preview includes blocks outside the chosen layer");
        h.assertTrue(CompanionBuildPlacement.prepareFoundation(setup.player(), plan, null) == null, "Placement was refused");

        var link = new CompanionParkLink();
        link.bind(h.getLevel().getServer(), setup.player().getUUID());
        link.submit(java.util.List.of(new PlannedAction("wait", 3, 1)), "foundation-queue-ahead", () -> false);
        var completion = link.submit(java.util.List.of(step), "foundation-queue", () -> false);
        h.assertTrue(link.tasks().stream().anyMatch(view -> view.steps().equals(java.util.List.of(step)) && view.status() == Status.QUEUED),
                "Foundation was not queued in Tasks");
        h.assertBlockPresent(Blocks.AIR, missing);
        boolean[] running = {false};
        h.onEachTick(() -> running[0] |= link.tasks().stream().anyMatch(view -> view.steps().equals(java.util.List.of(step))
                && view.status() == Status.RUNNING));
        h.succeedWhen(() -> {
            h.assertTrue(completion.isDone() && completion.join().contains("Фундамент 3×2 готов"), setup.companion().getLastTaskResult());
            h.assertTrue(running[0] && link.tasks().stream().anyMatch(view -> view.steps().equals(java.util.List.of(step))
                    && view.status() == Status.COMPLETED), "Foundation bypassed a task state");
            h.assertBlockPresent(Blocks.DIRT, missing);
            link.close();
        });
    }

    @GameTest(template = "empty")
    public static void theHouseOfAReadyFoundationWaitsForThePlayerAndAFreeScreen(GameTestHelper h) {
        var order = new CompanionFoundationOrder(new Plan(BlockPos.ZERO, 5, 5, Material.DIRT),
                new CompanionBuildPlacement.Site(HOUSE, BlockPos.ZERO.above(), 1), "minecraft:overworld");
        var next = new CompanionFoundationOrder.NextHouse();
        next.ready(order);
        h.assertTrue(next.take("minecraft:the_nether", false) == null, "The house was offered in another dimension");
        h.assertTrue(next.take("minecraft:overworld", true) == null, "The house was offered over an open window");
        h.assertTrue(next.take("minecraft:overworld", false) == order, "The house was dropped instead of waiting");
        h.assertTrue(next.take("minecraft:overworld", false) == null, "The house was offered twice");
        h.succeed();
    }

    @GameTest(template = "tall_tree", timeoutTicks = 1600, batch = "foundation_queue_cancel")
    public static void foundationReleasesTheWaitingHouseAndCanBeCancelledFromTasks(GameTestHelper h) {
        var setup = setup(h);
        var corner = h.absolutePos(BASE);
        var preview = CompanionBuildPlacement.preview(h.getLevel(), HOUSE, 1);
        var house = new CompanionBuildPlacement.Site(HOUSE, corner.above(), 1);
        var plan = new Plan(corner, preview.sizeX(), preview.sizeZ(), Material.COBBLESTONE);
        var step = new CompanionFoundationOrder(plan, house, h.getLevel().dimension().location().toString()).step();
        var link = new CompanionParkLink();
        link.bind(h.getLevel().getServer(), setup.player().getUUID());
        setup.companion().setItem(0, new ItemStack(Items.COBBLESTONE, 64));
        var waiting = link.submit(java.util.List.of(new PlannedAction("build_house", 0, 1, HOUSE)), "foundation-queue-waiting-house", () -> false);
        long[] stopped = {0};
        boolean[] queued = {false};
        h.onEachTick(() -> {
            if (!queued[0] && HOUSE.equals(CompanionBuildPlacement.pendingName(setup.player()))) {
                h.assertTrue(CompanionBuildPlacement.prepareFoundation(setup.player(), plan, house) == null, "Foundation confirmation rejected");
                link.submit(java.util.List.of(step), "foundation-queue-cancel", () -> false);
                queued[0] = true;
            }
            if (queued[0] && stopped[0] == 0 && setup.companion().activeWorkId() > 0 && waiting.isDone()) {
                var task = link.tasks().stream().filter(view -> view.steps().equals(java.util.List.of(step))
                        && view.status() == Status.RUNNING).findFirst().orElse(null);
                if (task == null) return;
                stopped[0] = setup.companion().activeWorkId();
                h.assertTrue(link.cancel(task.id()), "Tasks could not cancel the active foundation");
            }
        });
        h.succeedWhen(() -> {
            h.assertTrue(queued[0] && stopped[0] > 0 && waiting.isDone(), "Waiting house never released the queue");
            h.assertTrue(setup.companion().activeWorkId() == 0, "Cancelled foundation is still active");
            var outcome = setup.companion().workResult(stopped[0]);
            h.assertTrue(outcome != null && outcome.status() == dev.aicompanion.entity.CompanionActionResult.Status.CANCELLED
                    && link.tasks().stream().anyMatch(view -> view.steps().equals(java.util.List.of(step))
                    && view.status() == Status.CANCELLED), "Cancellation was not bound to the foundation's work ID");
            link.close();
        });
    }

    /** He dies and comes back: the surface he finished before is still his foundation, and the house may stand on it. */
    @GameTest(template = "tall_tree", timeoutTicks = 3200, batch = "foundation_death")
    public static void aHouseIsAcceptedOnTheFoundationFinishedBeforeHisDeath(GameTestHelper h) {
        var setup = setup(h);
        var preview = CompanionBuildPlacement.preview(h.getLevel(), HOUSE, 1);
        h.assertTrue(preview != null, "No house preview");
        h.setBlock(BASE.offset(firstInteriorFloor(preview)), Blocks.AIR);
        setup.companion().setItem(0, new ItemStack(Items.DIRT, 32));
        var house = new CompanionBuildPlacement.Site(HOUSE, h.absolutePos(BASE).above(), 1);
        var order = CompanionBuildPlacement.startFoundation(setup.player(), new Plan(h.absolutePos(BASE), preview.sizeX(), preview.sizeZ(), Material.DIRT), house);
        h.assertTrue(order.workId() != 0, "Foundation was refused: " + order.refusal());
        h.startSequence().thenWaitUntil(() -> assertFinished(h, setup, order)).thenExecute(() -> {
            setup.companion().clearContent();
            setup.companion().kill();
        }).thenWaitUntil(() -> {
            var back = CompanionEvents.getOwnedCompanion(setup.player());
            h.assertTrue(back != null && back.isAlive(), "Not back yet");
        }).thenExecute(() -> {
            var placed = CompanionBuildPlacement.settle(setup.player(), HOUSE, 1, house.corner());
            h.assertTrue(placed.why() == null, "House refused its finished foundation: " + placed.why());
        }).thenSucceed();
    }

    @GameTest(template = "tall_tree", timeoutTicks = 200)
    public static void foundationScaffoldIsNotRefusedByTheWaySwitch(GameTestHelper h) {
        var setup = setup(h);
        setup.companion().setBuildWay(false);
        setup.companion().setItem(0, new ItemStack(Items.DIRT, 64));
        var plan = new Plan(h.absolutePos(BASE), 4, 3, Material.DIRT);
        var order = CompanionBuildPlacement.startFoundation(setup.player(), plan, null);
        h.assertTrue(order.workId() != 0, "Foundation was refused: " + order.refusal());
        BlockPos target = BASE.offset(0, 8, 0);
        h.setBlock(target, Blocks.STONE);
        var outcome = setup.companion().temporaryPillar().tickToward(h.absolutePos(target), false, CompanionPillar.MAX_FOUNDATION_SUPPORTS);
        h.assertTrue(!setup.companion().temporaryPillar().failureReason().contains("switch off"),
                "The foundation scaffold was refused by the way switch: " + outcome + " " + setup.companion().temporaryPillar().failureReason());
        h.succeed();
    }

    /**
     * Somebody stands in a hole of the plot: the fill goes into neither him nor his cell. The rest is laid, he waits past the minute and a half
     * after which a work that stands still is stopped, gives up after five minutes naming who is there, and finishes the same plot once he is gone.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 8000, batch = "foundation_occupied")
    public static void theFillGoesIntoNobodyStandingInTheHole(GameTestHelper h) {
        var setup = setup(h);
        var other = BASE.offset(0, 0, 2);
        h.setBlock(HOLE, Blocks.AIR);
        h.setBlock(other, Blocks.AIR);
        setup.companion().setItem(0, new ItemStack(Items.DIRT, 2));
        var chicken = h.spawn(EntityType.CHICKEN, HOLE);
        chicken.setNoAi(true);
        chicken.setNoGravity(true);
        var plan = new Plan(h.absolutePos(BASE), 4, 3, Material.DIRT);
        CompanionBuildPlacement.FoundationOrder[] order = {CompanionBuildPlacement.startFoundation(setup.player(), plan, null)};
        h.assertTrue(order[0].workId() != 0, "Foundation was refused: " + order[0].refusal());
        h.onEachTick(() -> {
            if (chicken.isRemoved()) return;
            chicken.setPos(Vec3.atBottomCenterOf(h.absolutePos(HOLE)));
            h.assertTrue(h.getBlockState(HOLE).isAir(), "The fill was put into the chicken");
            var result = CompanionBuildPlacement.foundationResult(setup.player(), order[0].workId());
            if (result == null) return;
            h.assertTrue(!result.success() && result.message().contains("Жду уже 5 минут") && result.message().contains(chicken.getName().getString()), result.message());
            h.assertBlockPresent(Blocks.DIRT, other);
            chicken.discard();
            order[0] = CompanionBuildPlacement.startFoundation(setup.player(), plan, null);
            h.assertTrue(order[0].workId() != 0, "The same plot was refused: " + order[0].refusal());
        });
        h.succeedWhen(() -> {
            h.assertTrue(chicken.isRemoved(), "He has not given up yet: " + setup.companion().getLastTaskResult());
            assertFinished(h, setup, order[0]);
            h.assertBlockPresent(Blocks.DIRT, HOLE);
        });
    }

    /** A cover of snow and no shovel in the bag: he clears it by hand, as a player would. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400, batch = "foundation_snow")
    public static void aCoverOfSnowNeedsNoShovel(GameTestHelper h) {
        var setup = setup(h);
        for (int x = 0; x < 4; x++) for (int z = 0; z < 3; z++) h.setBlock(BASE.offset(x, 1, z), Blocks.SNOW);
        h.setBlock(HOLE.above(), Blocks.AIR);
        h.setBlock(HOLE, Blocks.AIR);
        h.setBlock(HOLE, Blocks.SNOW);
        h.setBlock(BASE.offset(0, 1, 2), Blocks.SNOW_BLOCK);
        setup.companion().setItem(0, new ItemStack(Items.DIRT));
        var order = CompanionBuildPlacement.startFoundation(setup.player(), new Plan(h.absolutePos(BASE), 4, 3, Material.DIRT), null);
        h.assertTrue(order.workId() != 0, "Foundation was refused: " + order.refusal());
        h.succeedWhen(() -> {
            assertFinished(h, setup, order);
            h.assertBlockPresent(Blocks.DIRT, HOLE);
            for (int x = 0; x < 4; x++) for (int z = 0; z < 3; z++) h.assertBlockPresent(Blocks.AIR, BASE.offset(x, 1, z));
        });
    }

    /** A surface raised a block over snowy ground: the gap beneath it is filled through the snow, as over bare ground. */
    @GameTest(template = "tall_tree", timeoutTicks = 200)
    public static void theGapUnderARaisedSurfaceIsCountedThroughSnow(GameTestHelper h) {
        setup(h);
        var plan = new Plan(h.absolutePos(BASE.above(2)), 4, 3, Material.DIRT);
        int bare = CompanionFoundation.estimate(h.getLevel(), plan);
        for (int x = 0; x < 4; x++) for (int z = 0; z < 3; z++) h.setBlock(BASE.offset(x, 1, z), Blocks.SNOW);
        int snowy = CompanionFoundation.estimate(h.getLevel(), plan);
        h.assertTrue(bare == 24 && snowy == bare, "Blocks over bare ground: " + bare + ", over snow: " + snowy);
        h.succeed();
    }

    /**
     * It snows all the while: a hole that is to be filled gets a layer too, and the fill goes over it, as a block a player puts on snow. The
     * snow that lies on the finished surface is swept only once, or the order would never end.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 1200, batch = "foundation_snowfall")
    public static void snowThatFallsWhileHeWorksIsBuiltOver(GameTestHelper h) {
        var setup = setup(h);
        h.setBlock(HOLE, Blocks.AIR);
        setup.companion().setItem(0, new ItemStack(Items.DIRT));
        var order = CompanionBuildPlacement.startFoundation(setup.player(), new Plan(h.absolutePos(BASE), 4, 3, Material.DIRT), null);
        h.assertTrue(order.workId() != 0, "Foundation was refused: " + order.refusal());
        h.onEachTick(() -> {
            for (int x = 0; x < 4; x++) for (int z = 0; z < 3; z++) {
                var pos = BASE.offset(x, h.getBlockState(BASE.offset(x, 0, z)).is(Blocks.DIRT) ? 1 : 0, z);
                if (h.getBlockState(pos).isAir()) h.setBlock(pos, Blocks.SNOW);
            }
        });
        h.succeedWhen(() -> {
            assertFinished(h, setup, order);
            h.assertBlockPresent(Blocks.DIRT, HOLE);
        });
    }

    /** A dark night and torches in the bag: he lights his way beside the plot, and none of his torches stands on it when it is done. */
    @GameTest(template = "tall_tree", timeoutTicks = 4800, batch = "foundation_night")
    public static void hisPathTorchDoesNotStandOnThePlot(GameTestHelper h) {
        var setup = setup(h);
        setup.companion().setItem(0, new ItemStack(Items.COBBLESTONE, 64));
        setup.companion().setItem(1, new ItemStack(Items.TORCH, 4));
        setup.companion().setItem(2, new ItemStack(Items.IRON_SHOVEL));
        var order = CompanionBuildPlacement.startFoundation(setup.player(), new Plan(h.absolutePos(BASE), 7, 7, Material.COBBLESTONE), null);
        h.assertTrue(order.workId() != 0, "Foundation was refused: " + order.refusal());
        h.succeedWhen(() -> {
            assertFinished(h, setup, order);
            for (BlockPos pos : BlockPos.betweenClosed(BASE, BASE.offset(6, 2, 6))) h.assertTrue(!h.getBlockState(pos).is(Blocks.TORCH), "His torch stands on the plot");
            h.assertTrue(CompanionHouseTests.count(setup.companion(), Items.TORCH) < 4, "He lit nothing: it is not night");
        });
    }

    private static void assertFinished(GameTestHelper h, Setup setup, CompanionBuildPlacement.FoundationOrder order) {
        var result = CompanionBuildPlacement.foundationResult(setup.player(), order.workId());
        h.assertTrue(result != null && result.success(), result == null ? setup.companion().getLastTaskResult() : result.message());
    }

    private static BlockPos firstInteriorFloor(CompanionBuildPlacement.Preview preview) {
        return preview.blocks().stream().map(CompanionBuildPlacement.Block::rel)
                .filter(pos -> pos.getY() == 0 && pos.getX() > 0 && pos.getX() + 1 < preview.sizeX()
                        && pos.getZ() > 0 && pos.getZ() + 1 < preview.sizeZ()).findFirst().orElseThrow();
    }

    private record Setup(CompanionEntity companion, ServerPlayer player) { }

    private static Setup setup(GameTestHelper h) {
        for (int x = 11; x <= 30; x++) for (int z = 9; z <= 30; z++) {
            h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
            h.setBlock(new BlockPos(x, 1, z), Blocks.DIRT);
            h.setBlock(new BlockPos(x, 2, z), Blocks.DIRT);
            for (int y = 3; y <= 13; y++) h.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        }
        var companion = h.spawn(AICompanionMod.COMPANION.get(), 14, 3, 16);
        var player = h.makeMockServerPlayerInLevel();
        player.teleportTo(companion.getX() - 2, companion.getY(), companion.getZ() - 3);
        companion.setOwnerId(player.getUUID());
        player.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        CompanionEvents.getOwnedCompanion(player);
        CompanionBuildPlacement.clientReady(player);
        return new Setup(companion, player);
    }
}
