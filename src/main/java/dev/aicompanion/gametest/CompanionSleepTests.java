package dev.aicompanion.gametest;

import com.google.gson.JsonParser;
import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionPlanCodec;
import dev.aicompanion.entity.CompanionActionResult;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.BeforeBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionSleepTests {
    private static final String TEMPLATE = "tall_tree";
    private static long previousTime;
    private static int previousSleepPercentage;

    @BeforeBatch(batch = "companion_sleep_borrowed") public static void beforeBorrowed(ServerLevel level) { startNight(level); }
    @BeforeBatch(batch = "companion_sleep_portable") public static void beforePortable(ServerLevel level) { startNight(level); }
    @BeforeBatch(batch = "companion_sleep_threat") public static void beforeThreat(ServerLevel level) { startNight(level); }
    @BeforeBatch(batch = "companion_sleep_auto") public static void beforeAuto(ServerLevel level) { startNight(level); }
    @AfterBatch(batch = "companion_sleep_borrowed") public static void afterBorrowed(ServerLevel level) { endNight(level); }
    @AfterBatch(batch = "companion_sleep_portable") public static void afterPortable(ServerLevel level) { endNight(level); }
    @AfterBatch(batch = "companion_sleep_threat") public static void afterThreat(ServerLevel level) { endNight(level); }
    @AfterBatch(batch = "companion_sleep_auto") public static void afterAuto(ServerLevel level) { endNight(level); }
    @BeforeBatch(batch = "companion_sleep_meal") public static void beforeMeal(ServerLevel level) { startNight(level); }
    @AfterBatch(batch = "companion_sleep_meal") public static void afterMeal(ServerLevel level) { endNight(level); }
    @BeforeBatch(batch = "companion_sleep_storm") public static void beforeStorm(ServerLevel level) { startNight(level); level.setDayTime(6000); storm(level, true); }
    @AfterBatch(batch = "companion_sleep_storm") public static void afterStorm(ServerLevel level) { storm(level, false); endNight(level); }
    @BeforeBatch(batch = "companion_sleep_noon") public static void beforeNoon(ServerLevel level) { startNight(level); level.setDayTime(6000); }
    @AfterBatch(batch = "companion_sleep_noon") public static void afterNoon(ServerLevel level) { endNight(level); }

    static void startNight(ServerLevel level) {
        previousTime = level.getDayTime();
        var required = level.getGameRules().getRule(GameRules.RULE_PLAYERS_SLEEPING_PERCENTAGE);
        previousSleepPercentage = required.get();
        required.set(101, level.getServer());
        level.setDayTime(14000);
    }

    static void endNight(ServerLevel level) {
        level.setDayTime(previousTime);
        level.getGameRules().getRule(GameRules.RULE_PLAYERS_SLEEPING_PERCENTAGE).set(previousSleepPercentage, level.getServer());
        CompanionFixtureCleanup.afterAtomicTests(level);
    }

    @GameTest(template = TEMPLATE, batch = "companion_sleep_borrowed", timeoutTicks = 400)
    public static void walksToFreeBedAndWakesWithPlayer(GameTestHelper h) {
        Scene scene = scene(h);
        BlockPos playerBed = bed(h, new BlockPos(14, 1, 12));
        BlockPos borrowed = bed(h, new BlockPos(20, 1, 16));
        scene.player().startSleeping(playerBed);
        long id = sendToBed(h, scene);
        h.startSequence().thenWaitUntil(() -> {
            h.assertTrue(scene.companion().getSleepingPos().filter(borrowed::equals).isPresent(),
                    "Did not use the free bed: " + scene.companion().getActivityForAi() + "; time=" + h.getLevel().getDayTime());
            h.assertTrue(scene.companion().getPose() == Pose.SLEEPING, "No sleeping pose");
            h.assertTrue(h.getLevel().getBlockState(borrowed).getValue(BedBlock.OCCUPIED), "Bed not occupied");
            h.assertTrue(scene.companion().workResult(id) != null && scene.companion().workResult(id).status() == CompanionActionResult.Status.SUCCESS,
                    "The command did not finish when he lay down");
        }).thenExecute(() -> scene.player().stopSleepInBed(true, false)).thenWaitUntil(() -> {
            h.assertTrue(!scene.companion().isSleeping(), "Ignored the player's early wake");
            h.assertTrue(h.getLevel().getBlockState(borrowed).is(Blocks.RED_BED), "Borrowed bed taken");
            h.assertTrue(!h.getLevel().getBlockState(borrowed).getValue(BedBlock.OCCUPIED), "Borrowed bed remained occupied");
        }).thenSucceed();
    }

    /** One bed in the house, the player's, and he took it on the order: a click on either half of it gets him up and lays the player down. */
    @GameTest(template = TEMPLATE, batch = "companion_sleep_borrowed", timeoutTicks = 600)
    public static void givesThePlayerTheBedBackOnAClick(GameTestHelper h) {
        Scene scene = scene(h);
        BlockPos head = bed(h, new BlockPos(16, 1, 14)), foot = h.absolutePos(new BlockPos(16, 1, 14));
        var sequence = h.startSequence();
        for (BlockPos half : new BlockPos[]{head, foot}) sequence.thenExecute(() -> sendToBed(h, scene))
                .thenWaitUntil(() -> h.assertTrue(scene.companion().getSleepingPos().filter(head::equals).isPresent(), "Did not take the only bed"))
                .thenExecute(() -> {
                    click(scene, half);
                    h.assertTrue(!scene.companion().isSleeping() && scene.player().getSleepingPos().filter(head::equals).isPresent(),
                            "The bed stayed his after a click on its " + (half == head ? "head" : "foot") + ": he sleeps " + scene.companion().isSleeping()
                                    + ", the player sleeps " + scene.player().isSleeping());
                    h.assertTrue(h.getLevel().getBlockState(head).getValue(BedBlock.OCCUPIED), "The player's bed is not occupied");
                    scene.player().stopSleepInBed(true, false);
                }).thenIdle(5);
        sequence.thenSucceed();
    }

    /** One layer of snow gives way to a bed, as it does under a player's hand. His own camp bed he does not give up on a click. */
    @GameTest(template = TEMPLATE, batch = "companion_sleep_borrowed", timeoutTicks = 400)
    public static void laysHisBedOnThinSnowAndKeepsIt(GameTestHelper h) {
        Scene scene = scene(h);
        for (int x = 9; x <= 24; x++) for (int z = 9; z <= 24; z++) h.setBlock(new BlockPos(x, 1, z), Blocks.SNOW);
        scene.companion().setItem(0, new ItemStack(Items.BLUE_BED));
        sendToBed(h, scene);
        h.startSequence().thenWaitUntil(() -> h.assertTrue(scene.companion().isSleeping(), "No bed on the snow: " + scene.companion().getLastTaskResult()))
                .thenExecute(() -> {
                    BlockPos head = scene.companion().getSleepingPos().orElseThrow();
                    h.assertTrue(h.getLevel().getBlockState(head).is(Blocks.BLUE_BED), "Not his own bed");
                    click(scene, head);
                    h.assertTrue(scene.companion().getSleepingPos().filter(head::equals).isPresent() && !scene.player().isSleeping(), "Gave up his own camp bed");
                }).thenSucceed();
    }

    /** The game lets a player sleep in a thunderstorm at noon: he goes to bed on the order too, and stays there. */
    @GameTest(template = TEMPLATE, batch = "companion_sleep_storm", timeoutTicks = 400)
    public static void sleepsInADaytimeStorm(GameTestHelper h) {
        Scene scene = scene(h);
        bed(h, new BlockPos(18, 1, 16));
        sendToBed(h, scene);
        h.startSequence().thenWaitUntil(() -> h.assertTrue(scene.companion().isSleeping(), "Not in bed in the storm: " + scene.companion().getLastTaskResult()))
                .thenIdle(20).thenExecute(() -> h.assertTrue(scene.companion().isSleeping(), "Got up in the middle of the storm"))
                .thenSucceed();
    }

    @GameTest(template = TEMPLATE, batch = "companion_sleep_noon")
    public static void doesNotSleepOnAClearNoon(GameTestHelper h) {
        Scene scene = scene(h);
        bed(h, new BlockPos(18, 1, 16));
        var refused = CompanionEvents.executeAction(scene.player(), "sleep", "", 1, "auto", "", "near_player");
        h.assertTrue(!refused.success() && refused.message().contains("Ещё светло"), "Went to bed on a clear noon: " + refused.message());
        h.succeed();
    }

    @GameTest(template = TEMPLATE, batch = "companion_sleep_portable", timeoutTicks = 400)
    public static void makesAPortableBedAndPicksItUpAtDawn(GameTestHelper h) {
        Scene scene = scene(h);
        CompanionEntity[] companion = {scene.companion()};
        h.setBlock(new BlockPos(15, 1, 17), Blocks.CRAFTING_TABLE);
        companion[0].setItem(0, new ItemStack(Items.BLUE_WOOL, 3));
        companion[0].setItem(1, new ItemStack(Items.OAK_PLANKS, 3));
        sendToBed(h, scene);
        BlockPos[] head = new BlockPos[1];
        h.startSequence().thenWaitUntil(() -> {
            h.assertTrue(companion[0].isSleeping(), "Did not place and use the crafted bed: " + companion[0].getLastTaskResult());
            head[0] = companion[0].getSleepingPos().orElseThrow();
            h.assertTrue(h.getLevel().getBlockState(head[0]).is(Blocks.BLUE_BED), "Wrong bed color");
            h.assertTrue(companion[0].carriedCount("minecraft:blue_wool") == 0 && companion[0].carriedCount("minecraft:oak_planks") == 0, "Craft did not spend materials");
        }).thenExecute(() -> {
            var data = companion[0].saveWithoutId(new CompoundTag());
            companion[0].discard();
            var restored = AICompanionMod.COMPANION.get().create(h.getLevel());
            if (restored == null) { h.fail("Could not load the sleeping companion"); return; }
            restored.load(data);
            h.assertTrue(h.getLevel().addFreshEntity(restored) && restored.isSleeping(), "Reload cleared the sleeping position");
            companion[0] = restored;
            h.getLevel().setDayTime(24000);
        }).thenWaitUntil(() -> {
            h.assertTrue(!companion[0].isSleeping() && h.getLevel().isEmptyBlock(head[0]), "Portable bed remained in the world");
            h.assertTrue(companion[0].carriedCount("minecraft:blue_bed") == 1, "Portable bed did not return as one real item");
        }).thenSucceed();
    }

    @GameTest(template = TEMPLATE, batch = "companion_sleep_threat", timeoutTicks = 400)
    public static void clearsAHostileMobBeforeLyingDown(GameTestHelper h) {
        Scene scene = scene(h);
        CompanionEntity companion = scene.companion();
        bed(h, new BlockPos(20, 1, 16));
        var zombie = h.spawn(EntityType.ZOMBIE, 18, 1, 16);
        zombie.setNoAi(true);
        zombie.setHealth(1);
        zombie.setPersistenceRequired();
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        h.onEachTick(() -> h.assertTrue(!companion.isSleeping() || !zombie.isAlive(), "Fell asleep next to a live zombie"));
        sendToBed(h, scene);
        h.succeedWhen(() -> h.assertTrue(!zombie.isAlive() && companion.isSleeping(),
                "Did not clear the threat and return to the bed: " + companion.getActivityForAi() + "; zombie alive=" + zombie.isAlive()));
    }

    @GameTest(template = TEMPLATE, batch = "companion_sleep_auto", timeoutTicks = 400)
    public static void sleepsAutomaticallyOnlyWhenEnabled(GameTestHelper h) {
        Scene scene = scene(h);
        CompanionEntity companion = scene.companion();
        BlockPos playerBed = bed(h, new BlockPos(14, 1, 12));
        BlockPos spare = bed(h, new BlockPos(19, 1, 16));
        String previous = companion.getLastTaskResult();
        CompanionEvents.setSleep(companion, true, true);
        h.startSequence().thenIdle(40).thenExecute(() -> {
                    h.assertTrue(companion.isFollowing() && !companion.hasActiveWorkOrder() && !companion.isSleeping(),
                            "Auto sleep left the player while they were awake at night");
                    h.assertTrue(previous.equals(companion.getLastTaskResult()), "Auto sleep replaced the previous result");
                    CompanionEvents.setSleep(companion, false, true);
                    scene.player().startSleeping(playerBed);
                    var refused = CompanionEvents.executeAction(scene.player(), "sleep", "", 1, "auto", "", "near_player");
                    h.assertTrue(!refused.success(), "Disabled command succeeded");
                }).thenIdle(20)
                .thenExecute(() -> {
                    h.assertFalse(companion.isSleeping(), "Disabled sleep started");
                    CompanionEvents.setSleep(companion, true, false);
                }).thenIdle(20)
                .thenExecute(() -> h.assertFalse(companion.isSleeping(), "Disabled auto sleep started"))
                .thenExecute(() -> CompanionEvents.setSleep(companion, true, true))
                .thenWaitUntil(() -> h.assertTrue(companion.getSleepingPos().filter(spare::equals).isPresent(), "Did not join the sleeping player"))
                .thenExecute(() -> scene.player().stopSleepInBed(true, false))
                .thenWaitUntil(() -> h.assertFalse(companion.isSleeping(), "Did not wake with the player"))
                .thenExecute(() -> scene.player().startSleeping(playerBed))
                .thenWaitUntil(() -> h.assertTrue(companion.isSleeping(), "Did not join the player a second time that night"))
                .thenExecute(() -> {
                    companion.setItem(0, new ItemStack(Items.OAK_PLANKS, 2));
                    var craft = CompanionEvents.executeAction(scene.player(), "craft_item", "minecraft:stick", 1, "auto", "", "near_player");
                    h.assertTrue(craft.success() && !companion.isSleeping(), "A new order did not wake him: " + craft.message());
                })
                .thenSucceed();
    }

    /** «Поешь» wakes him like any order: asleep his meal would freeze at the first bite and be eaten in the morning. */
    @GameTest(template = TEMPLATE, batch = "companion_sleep_meal", timeoutTicks = 400)
    public static void aMealOrderWakesHimAndIsEaten(GameTestHelper h) {
        Scene scene = scene(h);
        CompanionEntity companion = scene.companion();
        BlockPos playerBed = bed(h, new BlockPos(14, 1, 12));
        bed(h, new BlockPos(19, 1, 16));
        CompanionEvents.setSleep(companion, true, true);
        scene.player().startSleeping(playerBed);
        var plan = new java.util.concurrent.atomic.AtomicReference<java.util.concurrent.CompletableFuture<dev.aicompanion.client.CompanionPlanRunner.Outcome>>();
        h.startSequence().thenWaitUntil(() -> h.assertTrue(companion.isSleeping(), "Did not join the sleeping player"))
                .thenExecute(() -> {
                    companion.setItem(0, new ItemStack(Items.BREAD, 3));
                    companion.setHealth(17);
                    plan.set(dev.aicompanion.client.CompanionPlanRunner.run(java.util.List.of(new dev.aicompanion.client.PlannedAction("eat_food", 0, 1)),
                            new dev.aicompanion.client.CompanionServerPlanPort(new dev.aicompanion.client.CompanionPlanScheduler(h.getLevel().getServer()), companion.getOwnerId(), "gametest-sleep-meal", () -> false)));
                })
                .thenWaitUntil(() -> {
                    h.assertTrue(plan.get().isDone() && !plan.get().isCompletedExceptionally(), "The meal is still going on");
                    String report = plan.get().join().report();
                    h.assertTrue(report.contains("Съел") && companion.carriedCount("minecraft:bread") == 2, "Bread " + companion.carriedCount("minecraft:bread") + " | " + report);
                })
                .thenSucceed();
    }

    @GameTest(template = TEMPLATE, batch = "companion_sleep_auto", timeoutTicks = 400)
    public static void stopsLookingForABedWhenThePlayerGetsUp(GameTestHelper h) {
        Scene scene = scene(h);
        var companion = scene.companion();
        var playerBed = bed(h, new BlockPos(14, 1, 12));
        var spare = bed(h, new BlockPos(23, 1, 16));
        CompanionEvents.setSleep(companion, true, true);
        scene.player().startSleeping(playerBed);
        h.startSequence().thenWaitUntil(() -> h.assertTrue(companion.hasActiveWorkOrder(), "Did not start walking to a bed"))
                .thenExecute(() -> scene.player().stopSleepInBed(true, false))
                .thenIdle(40).thenExecute(() -> {
                    h.assertTrue(companion.isFollowing() && !companion.hasActiveWorkOrder() && !companion.isSleeping(),
                            "Continued looking for a bed after the player got up");
                    h.assertFalse(h.getLevel().getBlockState(spare).getValue(BedBlock.OCCUPIED), "Occupied a bed after the player got up");
                }).thenSucceed();
    }

    @GameTest(template = TEMPLATE, batch = "companion_sleep_auto", timeoutTicks = 1550)
    public static void doesNotRetryABedUntilThePlayerLiesDownAgain(GameTestHelper h) {
        Scene scene = scene(h);
        var companion = scene.companion();
        var playerBed = bed(h, new BlockPos(14, 1, 12));
        CompanionEvents.setSleep(companion, true, true);
        scene.player().startSleeping(playerBed);
        h.startSequence().thenIdle(20).thenExecute(() -> bed(h, new BlockPos(19, 1, 16)))
                .thenIdle(1250).thenExecute(() -> {
                    h.assertTrue(companion.isFollowing() && !companion.hasActiveWorkOrder() && !companion.isSleeping(),
                            "Retried after failing to find a bed during the same player sleep");
                    scene.player().stopSleepInBed(true, false);
                })
                // Two ticks were a window the companion's own sleep tick could miss: the one-shot «tried» flag is cleared only
                // on a tick that sees the player awake, and he must be following again before the next bedtime, or the tick
                // that opens it finds him still standing and never tries (the judge, 30.11).
                .thenIdle(20)
                .thenWaitUntil(() -> h.assertTrue(companion.isFollowing(), "Did not follow again after the player got up"))
                .thenExecute(() -> scene.player().startSleeping(playerBed))
                .thenWaitUntil(() -> h.assertTrue(companion.isSleeping(), "Did not try when the player lay down again; hostiles within 16: "
                        + h.getLevel().getEntitiesOfClass(net.minecraft.world.entity.Mob.class, companion.getBoundingBox().inflate(16),
                                mob -> mob instanceof net.minecraft.world.entity.monster.Enemy).size()
                        + ", following " + companion.isFollowing() + ", order " + companion.hasActiveWorkOrder()
                        + ", playerSleeping " + scene.player().isSleeping() + ", night " + h.getLevel().isNight()
                        + ", target " + companion.getTarget()
                        + ", dist " + companion.distanceToSqr(scene.player()) + ", " + companion.getLastTaskResult()))
                .thenSucceed();
    }

    /**
     * He stands on the far side of the player from the free bed: it is beside the player's bed and out of ten blocks of him. The bed for
     * sleeping with the player is sought round the player, so he takes it; round himself he found none and did not try again that night.
     */
    @GameTest(template = TEMPLATE, batch = "companion_sleep_auto", timeoutTicks = 400)
    public static void takesTheFreeBedBesideThePlayerFromHisFarSide(GameTestHelper h) {
        Scene scene = scene(h);
        var companion = scene.companion();
        var playerBed = bed(h, new BlockPos(14, 1, 12));
        var spare = bed(h, new BlockPos(22, 1, 16));
        var far = h.absolutePos(new BlockPos(9, 1, 9));
        companion.teleportTo(far.getX() + .5, far.getY(), far.getZ() + .5);
        CompanionEvents.setSleep(companion, true, true);
        scene.player().startSleeping(playerBed);
        h.succeedWhen(() -> h.assertTrue(companion.getSleepingPos().filter(spare::equals).isPresent(),
                "Did not take the free bed beside the player: " + companion.getLastTaskResult()));
    }

    @GameTest(template = TEMPLATE, batch = "companion_sleep_auto", timeoutTicks = 400)
    public static void keepsWorkingInsteadOfJoiningTheSleepingPlayer(GameTestHelper h) {
        Scene scene = scene(h);
        bed(h, new BlockPos(19, 1, 16));
        var playerBed = bed(h, new BlockPos(14, 1, 12));
        CompanionEntity companion = scene.companion();
        CompanionEvents.setSleep(companion, true, true);
        var started = companion.startWork("come", "", 1);
        h.assertTrue(started.status() == CompanionActionResult.Status.ACCEPTED, started.message());
        long id = companion.activeWorkId();
        scene.player().startSleeping(playerBed);
        h.startSequence().thenWaitUntil(() -> {
            var result = companion.workResult(id);
            h.assertTrue(result != null && result.status() == CompanionActionResult.Status.SUCCESS, "The previous order did not complete");
        }).thenIdle(200).thenExecute(() -> {
            h.assertTrue(!companion.isSleeping() && !companion.hasActiveWorkOrder(), "Auto sleep started after an order that was active when the player lay down");
            h.assertTrue(companion.workResult(id).status() == CompanionActionResult.Status.SUCCESS, "The previous result was replaced");
        }).thenSucceed();
    }

    @GameTest(template = TEMPLATE)
    public static void routesExplicitSleepAndValidatesThePlan(GameTestHelper h) {
        h.assertTrue("companion sleep".equals(CompanionLocalCommands.route("Олег, иди ложись спать!", "Олег")), "Explicit order did not route locally");
        h.assertTrue("companion sleep".equals(CompanionLocalCommands.route("Олег, пора спать", "Олег")), "Short order did not route locally");
        h.assertTrue("companion sleep".equals(CompanionLocalCommands.route("Ложись в кровать, пожалуйста.", "Олег")), "Polite order did not route locally");
        h.assertTrue(CompanionLocalCommands.route("Не ложись спать", "Олег") == null, "Negation dispatched a sleep order");
        h.assertTrue(CompanionLocalCommands.route("Ложись спать потом поешь", "Олег") == null, "Local sleep swallowed a compound plan");
        for (String phrase : new String[]{"Олег, вставай", "Вставай, Олег!", "ну вставай уже", "Олег, проснись", "Подъём!", "Олег, хватит спать", "просыпайся, пожалуйста", "Олег, за мной", "за мной!", "давай за мной"})
            h.assertTrue("companion follow".equals(CompanionLocalCommands.route(phrase, "Олег")), phrase + " => " + CompanionLocalCommands.route(phrase, "Олег"));
        for (String phrase : new String[]{"Не вставай", "Вставай на стену", "Вставай и иди копать", "Когда вставать?", "Он проснись не скажет", "За мной гонится крипер", "Не за мной", "За мной кто-то идёт?"})
            h.assertTrue(!"companion follow".equals(CompanionLocalCommands.route(phrase, "Олег")), phrase + " got him up");
        var actions = CompanionPlanCodec.parsePlan(JsonParser.parseString("[{\"action\":\"sleep\",\"count\":1}]"));
        h.assertTrue(actions.size() == 1 && "sleep".equals(actions.getFirst().type()), "Valid sleep plan rejected");
        boolean rejected = false;
        try { CompanionPlanCodec.parsePlan(JsonParser.parseString("[{\"action\":\"sleep\",\"item\":\"minecraft:bed\"}]")); }
        catch (IllegalStateException expected) { rejected = true; }
        h.assertTrue(rejected, "Plan supplied an item to sleep");
        h.succeed();
    }

    private static long sendToBed(GameTestHelper h, Scene scene) {
        var action = CompanionLocalCommands.action(CompanionLocalCommands.route("Иди ложись спать", "Олег"));
        var result = CompanionEvents.executeAction(scene.player(), action.type(), action.item(), action.count(), action.slot(), "", action.location());
        h.assertTrue(result.status() == CompanionActionResult.Status.ACCEPTED, result.message());
        return scene.companion().activeWorkId();
    }

    /** The packet's own way: the game reads the block before the event of the click, so a call of the block alone would not show a stale state. */
    private static void click(Scene scene, BlockPos pos) {
        scene.player().gameMode.useItemOn(scene.player(), scene.player().level(), ItemStack.EMPTY, InteractionHand.MAIN_HAND,
                new BlockHitResult(pos.getCenter(), Direction.UP, pos, false));
    }

    private static void storm(ServerLevel level, boolean on) {
        level.setWeatherParameters(on ? 0 : 6000, on ? 6000 : 0, on, on);
        level.setRainLevel(on ? 1 : 0);
        level.setThunderLevel(on ? 1 : 0);
    }

    private static Scene scene(GameTestHelper h) {
        for (int x = 9; x <= 24; x++) for (int z = 9; z <= 24; z++) {
            h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
            for (int y = 1; y <= 4; y++) h.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        }
        CompanionEntity companion = h.spawn(AICompanionMod.COMPANION.get(), 16, 1, 16);
        var player = h.makeMockServerPlayerInLevel();
        var stand = h.absolutePos(new BlockPos(14, 1, 15));
        player.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        companion.setOwnerId(player.getUUID());
        player.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        CompanionEvents.getOwnedCompanion(player);
        CompanionEvents.setSleep(companion, true, false);
        return new Scene(companion, player);
    }

    private static BlockPos bed(GameTestHelper h, BlockPos relativeFoot) {
        var level = h.getLevel();
        BlockPos foot = h.absolutePos(relativeFoot);
        BlockPos north = h.absolutePos(relativeFoot.north()).subtract(foot);
        Direction facing = Direction.getNearest(north.getX(), 0, north.getZ());
        var state = Blocks.RED_BED.defaultBlockState().setValue(BedBlock.FACING, facing);
        level.setBlock(foot, state, 2);
        BlockPos head = foot.relative(facing);
        level.setBlockAndUpdate(head, state.setValue(BedBlock.PART, BedPart.HEAD));
        return head;
    }

    private record Scene(CompanionEntity companion, ServerPlayer player) { }
}
