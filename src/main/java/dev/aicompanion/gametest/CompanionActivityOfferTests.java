package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.CompanionActivityOfferSession;
import dev.aicompanion.CompanionActivityOfferSession.Answer;
import dev.aicompanion.client.CompanionDialogue;
import dev.aicompanion.client.CompanionParkLink;
import dev.aicompanion.entity.CompanionActionResult;
import dev.aicompanion.entity.CompanionActivityOffers;
import dev.aicompanion.entity.CompanionActivityOffers.Kind;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionFarming;
import dev.aicompanion.entity.CompanionMarkers;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.Random;
import java.util.UUID;

@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionActivityOfferTests {
    private static final int FLOOR = 5;

    @GameTest(template = "empty")
    public static void offersWaitTenMinutesAndStopAfterTwoUnansweredQuestions(GameTestHelper h) {
        var session = new CompanionActivityOfferSession();
        h.assertFalse(session.due(0, 10), "Offer on entry");
        h.assertFalse(session.due(11_999, 10), "Early offer");
        h.assertTrue(session.due(12_000, 10), "First offer missing");
        session.checked(12_000);
        h.assertFalse(session.due(12_599, 10), "Rescan too soon");
        h.assertTrue(session.due(12_600, 10), "Rescan missing");
        session.offered(12_600);
        h.assertTrue(session.waiting(13_799), "Answer window too short");
        h.assertFalse(session.waiting(13_800), "Expired offer still pending");
        h.assertFalse(session.due(24_599, 10), "Second offer too soon");
        h.assertTrue(session.due(24_600, 10), "Second offer missing");
        session.offered(24_600);
        h.assertFalse(session.due(36_600, 10), "Third unanswered offer");
        h.assertTrue(session.answer("да", 36_600) == Answer.UNRELATED, "Silence became consent");
        h.assertTrue(session.due(36_600, 10), "Player returned but offers did not resume");
        session.reset();
        h.assertFalse(session.due(0, 2), "Reset retained old scheduling");
        h.assertTrue(session.due(2_400, 2), "Configured interval ignored");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void onlyDirectRepliesConsumeConsentAndItCannotBeReused(GameTestHelper h) {
        var session = new CompanionActivityOfferSession();
        for (String yes : new String[]{"да", "Да!", "ага", "угу", "Согласна", "Ну давай тогда", "да да", "Конечно, Олег!",
                "хочу", "Да, хочу!", "Олег, давай", "олег ну давай", "хорошо", "ок", "Окей, давай", "ладно", "Ну ладно", "Ладно, давай", "Да, конечно", "можно", "да, пожалуйста", "давай, сходи", "сходи",
                "да, отнеси, пожалуйста", "Конечно, собери", "Хорошо, Олег."}) {
            session.offered(100);
            h.assertTrue(session.answer(CompanionActivityOfferSession.withoutName(yes, "Олег"), 101) == Answer.AGREED, "Missed consent: " + yes);
            h.assertTrue(session.answer(yes, 102) == Answer.UNRELATED, "Consent reused: " + yes);
        }
        for (String no : new String[]{"нет", "не надо", "не сейчас", "потом", "в другой раз", "передумала", "да, но не сейчас"}) {
            session.offered(103);
            h.assertTrue(session.answer(no, 104) == Answer.REFUSED, "Missed decline: " + no);
        }
        for (String other : new String[]{"да?", "давай рыбачить", "давай домой", "собери морковь", "стоп", "да, а где мы?",
                "Олег", "да, Олег?", "хочу домой", "хорошо, иди сюда", "давай собери морковь", "да, принеси 5 досок", "собери", "принеси", "хочу, но не сейчас", "Олегу давай",
                "да ладно", "Ну да ладно", "Да ладно, Олег", "Олег, да ладно тогда", "ага, да ладно", "Ага, конечно", "Ну ага, конечно, Олег"}) {
            session.offered(105);
            h.assertTrue(session.answer(CompanionActivityOfferSession.withoutName(other, "Олег"), 106) == Answer.UNRELATED, "Unrelated speech became consent: " + other);
            h.assertTrue(session.answer("да", 107) == Answer.UNRELATED, "Old offer survived a different request");
        }
        session.offered(108);
        h.assertTrue(session.answer(CompanionActivityOfferSession.withoutName("Алена, давай", "Алёна"), 109) == Answer.AGREED, "Another name was not taken off");
        session.offered(110);
        session.reset();
        h.assertTrue(session.answer("да", 0) == Answer.UNRELATED, "Offer crossed a reset");
        h.succeed();
    }

    @GameTest(template = "tall_tree", timeoutTicks = 900)
    public static void approvedWellOfferFetchesAndHandsOverRealWater(GameTestHelper h) {
        var scene = scene(h);
        pond(h, 28, 15);
        var well = h.absolutePos(new BlockPos(29, FLOOR, 16));
        mark(h, scene, "колодец", well);
        scene.companion().setItem(0, new ItemStack(Items.BUCKET));
        h.runAfterDelay(5, () -> {
            var offer = pick(scene, null);
            h.assertTrue(offer != null && offer.kind() == Kind.WATER && offer.target().equals(well), "Marked well not offered");
            h.assertTrue(!scene.companion().hasActiveWorkOrder() && scene.companion().getItem(0).is(Items.BUCKET), "Offer started work");
            h.assertTrue(pick(scene, Kind.WATER) == null, "Repeated the same offer");
            var session = new CompanionActivityOfferSession();
            session.offered(h.getLevel().getGameTime());
            h.assertTrue(session.answer("да", h.getLevel().getGameTime()) == Answer.AGREED, "Consent refused");
            var run = queue(h, scene).submitActivity(offer, "gametest-activity-water", () -> false);
            h.succeedWhen(() -> {
                h.assertTrue(run.isDone() && !run.isCompletedExceptionally(), "Water errand still running");
                h.assertTrue(h.getLevel().getEntitiesOfClass(ItemEntity.class, scene.player().getBoundingBox().inflate(5),
                                item -> item.getItem().is(Items.WATER_BUCKET) && scene.player().getUUID().equals(item.getTarget())).size() == 1
                                || scene.player().getInventory().contains(new ItemStack(Items.WATER_BUCKET)),
                        "No water handed to player: " + run.join());
                h.assertTrue(h.getLevel().getFluidState(well).isSourceOfType(Fluids.WATER), "The well lost its source");
            });
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 100)
    public static void wellOfferRequiresItsOwnWaterBucketAndCurrentMarker(GameTestHelper h) {
        var scene = scene(h);
        pond(h, 23, 15);
        var well = h.absolutePos(new BlockPos(24, FLOOR, 16));
        h.runAfterDelay(5, () -> {
            h.assertTrue(pick(scene, null) == null, "Dry situation offered an errand");
            mark(h, scene, "колодец", well);
            h.assertTrue(pick(scene, null) == null, "Offer without a bucket");
            scene.companion().setItem(0, new ItemStack(Items.BUCKET));
            var offered = pick(scene, null);
            h.assertTrue(offered != null, "Ready well not offered");
            CompanionActivityOffers.setEnabled(scene.player(), false);
            h.assertTrue(pick(scene, null) == null, "Disabled offers still proposed");
            h.assertTrue(offered.start(scene.player(), "test").status() == CompanionActionResult.Status.BLOCKED, "Disabled offer started");
            h.assertFalse(scene.companion().hasActiveWorkOrder(), "Disabled offer created a work order");
            CompanionActivityOffers.setEnabled(scene.player(), true);
            h.assertTrue(pick(scene, null) != null, "Offers did not return when enabled");
            scene.companion().setItem(0, ItemStack.EMPTY);
            h.assertTrue(offered.start(scene.player(), "test").status() == CompanionActionResult.Status.BLOCKED, "Started after losing the bucket");
            scene.companion().setItem(0, new ItemStack(Items.BUCKET));
            mark(h, scene, "колодец", h.absolutePos(new BlockPos(5, FLOOR, 5)));
            h.assertTrue(pick(scene, null) == null, "Dry marker used water elsewhere");
            h.assertTrue(offered.start(scene.player(), "test").status() == CompanionActionResult.Status.BLOCKED, "Stale marker dispatched");
            mark(h, scene, "колодец", well);
            var late = new CompanionActivityOffers.Offer(Kind.WATER, offered.companion(), offered.dimension(),
                    offered.target(), offered.sampledAt() - CompanionActivityOfferSession.ANSWER_TICKS);
            h.assertTrue(late.start(scene.player(), "test").status() == CompanionActionResult.Status.BLOCKED, "Expired offer dispatched");
            h.assertTrue(CompanionActivityOffers.choose(scene.player(), UUID.randomUUID(), null, new Random(0)) == null, "Wrong speaker offered work");
            scene.player().teleportTo(scene.player().getX() - 13, scene.player().getY(), scene.player().getZ());
            h.assertTrue(pick(scene, null) == null, "Distant player was offered work");
            h.assertTrue(offered.start(scene.player(), "test").status() == CompanionActionResult.Status.BLOCKED, "Distant acceptance dispatched");
            h.succeed();
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 300)
    public static void noErrandInterruptsHisOwnTripToRefillABucket(GameTestHelper h) {
        var scene = scene(h);
        pond(h, 21, 15);
        mark(h, scene, "колодец", h.absolutePos(new BlockPos(22, FLOOR, 16)));
        var c = scene.companion();
        c.setFollowing(false);
        var earlier = new CompanionActivityOffers.Offer[1];
        h.runAfterDelay(5, () -> {
            c.setItem(0, new ItemStack(Items.BUCKET));
            earlier[0] = pick(scene, null);
            h.assertTrue(earlier[0] != null && earlier[0].kind() == Kind.WATER, "Missing offer before the trip");
            c.setFollowing(true);
        });
        h.onEachTick(() -> {
            if (earlier[0] == null || !"Наберу воды в ведро.".equals(c.autonomyLine()) || c.countItem(Items.BUCKET) == 0) return;
            h.assertTrue(pick(scene, null) == null, "Another errand was offered during his own refill trip");
            h.assertTrue(earlier[0].start(scene.player(), "test").status() == CompanionActionResult.Status.BLOCKED,
                    "An earlier offer interrupted his own refill trip");
            h.succeed();
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 850)
    public static void approvedHomeOfferStoresOnlyInTheChestAtHome(GameTestHelper h) {
        var scene = scene(h);
        BlockPos homeChest = new BlockPos(22, FLOOR + 1, 16), otherChest = new BlockPos(11, FLOOR + 1, 16);
        h.setBlock(homeChest, Blocks.CHEST);
        h.setBlock(otherChest, Blocks.CHEST);
        mark(h, scene, "дом", h.absolutePos(homeChest));
        scene.companion().setItem(0, new ItemStack(Items.COBBLESTONE, 16));
        scene.companion().setItem(1, new ItemStack(Items.DIRT, 8));
        h.runAfterDelay(5, () -> {
            var offer = pick(scene, null);
            h.assertTrue(offer != null && offer.kind() == Kind.HOME && offer.target().equals(h.absolutePos(homeChest)), "Home chest not offered");
            var run = queue(h, scene).submitActivity(offer, "gametest-activity-home", () -> false);
            h.succeedWhen(() -> {
                h.assertTrue(run.isDone() && !run.isCompletedExceptionally(), "Home errand still running");
                ChestBlockEntity destination = h.getBlockEntity(homeChest);
                ChestBlockEntity nearby = h.getBlockEntity(otherChest);
                h.assertTrue(destination.countItem(Items.COBBLESTONE) == 16 && nearby.isEmpty(), "Resources did not go home: " + run.join());
                h.assertTrue(scene.companion().countItem(Items.DIRT) == 8, "Reserved support blocks were stored");
                h.assertTrue(CompanionDialogue.summarize(offer.steps(), run.join()).contains("дома"), "Report omitted the destination");
            });
        });
    }

    /** A paused goal's eyes are not spare: no trip home is offered for them alone, the junk beside them is worth one (ticket 281). */
    @GameTest(template = "tall_tree", timeoutTicks = 100)
    public static void noTripHomeIsOfferedForTheGoalsThings(GameTestHelper h) {
        var scene = scene(h);
        BlockPos homeChest = new BlockPos(22, FLOOR + 1, 16);
        h.setBlock(homeChest, Blocks.CHEST);
        mark(h, scene, "дом", h.absolutePos(homeChest));
        var goal = dev.aicompanion.entity.CompanionAgenda.accept(scene.player(), scene.companion(), "defeat_ender_dragon", 0);
        h.assertTrue(goal.success(), goal.message());
        dev.aicompanion.entity.CompanionEvents.executeAction(scene.player(), "wait", "", 1);
        scene.companion().setItem(0, new ItemStack(Items.ENDER_EYE, 12));
        h.runAfterDelay(5, () -> {
            var offer = pick(scene, null);
            h.assertTrue(offer == null, "Offered to carry the goal's eyes: " + offer);
            scene.companion().setItem(1, new ItemStack(Items.OAK_SAPLING, 3));
            offer = pick(scene, null);
            h.assertTrue(offer != null && offer.kind() == Kind.HOME, "The junk is worth no trip: " + offer);
            h.succeed();
        });
    }

    /** The queue holds «сложи всё» until the smelt is collected, and an offer lives for a minute: the yes would come to nothing. */
    @GameTest(template = "tall_tree", timeoutTicks = 1800)
    public static void noTripHomeIsOfferedWhileHisSmeltWouldHoldIt(GameTestHelper h) {
        var scene = scene(h);
        var c = scene.companion();
        BlockPos homeChest = new BlockPos(22, FLOOR + 1, 16);
        h.setBlock(homeChest, Blocks.CHEST);
        h.setBlock(new BlockPos(12, FLOOR + 1, 19), Blocks.FURNACE);
        mark(h, scene, "дом", h.absolutePos(homeChest));
        c.setItem(0, new ItemStack(Items.COBBLESTONE, 16));
        c.setItem(1, new ItemStack(Items.BEEF, 4));
        c.setItem(2, new ItemStack(Items.COAL, 2));
        boolean[] cooked = {false};
        h.runAfterDelay(5, () -> queue(h, scene).submit(java.util.List.of(new dev.aicompanion.client.PlannedAction("smelt_items", 0, 4, "minecraft:beef")),
                "gametest-activity-smelt", () -> false));
        h.onEachTick(() -> {
            var offer = pick(scene, null);
            if (!c.batches().summaries().isEmpty()) {
                cooked[0] = true;
                h.assertTrue(offer == null, "Offered a trip the queue holds for his smelt: " + offer);
            } else if (cooked[0] && offer != null) {
                h.assertTrue(offer.kind() == Kind.HOME, "Another offer: " + offer);
                h.succeed();
            }
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 100)
    public static void choiceDependsOnRipeCropsAndAwakeTradersAndAvoidsRepeats(GameTestHelper h) {
        var scene = scene(h);
        var soil = new BlockPos(13, FLOOR, 15);
        h.setBlock(soil, Blocks.FARMLAND);
        h.setBlock(soil.above(), Blocks.WHEAT);
        var villager = h.spawn(EntityType.VILLAGER, 16, FLOOR + 1, 17);
        villager.setNoAi(true);
        h.runAfterDelay(5, () -> {
            h.assertTrue(pick(scene, null) == null, "Young crops or jobless villager offered");
            h.setBlock(soil.above(), Blocks.WHEAT.defaultBlockState().setValue(CropBlock.AGE, 7));
            h.assertTrue(pick(scene, null).kind() == Kind.HARVEST, "Ripe crops ignored");
            h.assertTrue(pick(scene, Kind.HARVEST) == null, "Repeated harvest offer");
            villager.setVillagerData(villager.getVillagerData().setProfession(VillagerProfession.FARMER));
            h.assertTrue(pick(scene, Kind.HARVEST).kind() == Kind.TRADERS, "Known trader ignored");
            h.assertTrue(pick(scene, Kind.TRADERS).kind() == Kind.HARVEST, "No alternate offer");
            var traderOffer = pick(scene, Kind.HARVEST);
            villager.discard();
            h.assertTrue(traderOffer.start(scene.player(), "test").status() == CompanionActionResult.Status.BLOCKED, "Stale trader offer dispatched");
            var harvest = pick(scene, Kind.TRADERS);
            h.setBlock(soil.above(), Blocks.AIR);
            h.assertTrue(harvest.start(scene.player(), "test").status() == CompanionActionResult.Status.BLOCKED, "Stale harvest offer dispatched");
            h.succeed();
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 100)
    public static void harvestOfferFollowsTheFarmingSwitchAndOtherErrandsStay(GameTestHelper h) {
        var scene = scene(h);
        var soil = new BlockPos(13, FLOOR, 15);
        h.setBlock(soil, Blocks.FARMLAND);
        h.setBlock(soil.above(), Blocks.WHEAT.defaultBlockState().setValue(CropBlock.AGE, 7));
        h.runAfterDelay(5, () -> {
            var offer = pick(scene, null);
            h.assertTrue(offer != null && offer.kind() == Kind.HARVEST, "Ripe crops not offered: " + offer);
            var companion = scene.companion();
            CompanionFarming.setOn(companion, false);
            h.assertTrue(pick(scene, null) == null, "Harvest offered with the farming switch off");
            var refused = offer.start(scene.player(), "test");
            h.assertTrue(refused.status() == CompanionActionResult.Status.BLOCKED && !companion.isWorking(),
                    "Old harvest yes ran with the switch off: " + refused.message());
            var villager = h.spawn(EntityType.VILLAGER, 16, FLOOR + 1, 17);
            villager.setNoAi(true);
            villager.setVillagerData(villager.getVillagerData().setProfession(VillagerProfession.FARMER));
            var trader = pick(scene, null);
            h.assertTrue(trader != null && trader.kind() == Kind.TRADERS, "Other errand hidden by the farming switch: " + trader);
            CompanionFarming.setOn(companion, true);
            var harvest = pick(scene, Kind.TRADERS);
            h.assertTrue(harvest != null && harvest.kind() == Kind.HARVEST, "Harvest not offered with the switch back on: " + harvest);
            h.succeed();
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 100)
    public static void aDeferredPlayerOrderOutranksEvenAnAlreadyOfferedErrand(GameTestHelper h) {
        var scene = scene(h);
        var crop = new BlockPos(13, FLOOR + 1, 15);
        h.setBlock(crop.below(), Blocks.FARMLAND);
        h.setBlock(crop, Blocks.WHEAT.defaultBlockState().setValue(CropBlock.AGE, 7));
        h.runAfterDelay(5, () -> {
            var offer = pick(scene, null);
            h.assertTrue(offer != null && offer.kind() == Kind.HARVEST, "Missing initial harvest offer");
            var companion = scene.companion();
            var rest = java.util.List.of(new dev.aicompanion.client.PlannedAction("gather_wood", 0, 2, ""));
            companion.deferPlan(rest, companion.planDeferToken());
            h.assertTrue(pick(scene, null) == null, "Offered another errand over a deferred player order");
            h.assertTrue(offer.start(scene.player(), "test").status() == CompanionActionResult.Status.BLOCKED, "Old consent displaced the order");
            h.assertTrue(companion.takeDeferredPlan().equals(rest), "The player's order was lost");
            var music = companion.campfire().request(scene.player(), "");
            h.assertTrue(music.success() && companion.campfire().active(), "He did not start the music");
            h.assertTrue(pick(scene, null) == null, "Errand offered during music");
            h.assertTrue(offer.start(scene.player(), "test").status() == CompanionActionResult.Status.BLOCKED
                    && companion.campfire().active(), "The old yes interrupted the guitar");
            h.succeed();
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 100)
    public static void theOldOfferCannotInterruptHisTripForLostItems(GameTestHelper h) {
        var scene = scene(h);
        var crop = new BlockPos(13, FLOOR + 1, 15);
        h.setBlock(crop.below(), Blocks.FARMLAND);
        h.setBlock(crop, Blocks.WHEAT.defaultBlockState().setValue(CropBlock.AGE, 7));
        h.runAfterDelay(5, () -> {
            var offer = pick(scene, null);
            h.assertTrue(offer != null, "Missing initial offer");
            var c = scene.companion();
            c.setDeathRecovery(true);
            var pos = h.absolutePos(new BlockPos(25, FLOOR + 1, 15));
            var stack = DeathTestKit.stack(h, pos, new ItemStack(Items.DIAMOND));
            var id = DeathTestKit.place(h, c, pos, 100, stack);
            h.assertTrue(DeathTestKit.setOut(h, c), "Recovery trip did not start");
            h.assertTrue(pick(scene, null) == null, "Offered work during death recovery");
            h.assertTrue(offer.start(scene.player(), "test").status() == CompanionActionResult.Status.BLOCKED, "Consent cut off the recovery trip");
            h.assertTrue(c.deathTrip.active() && id.equals(c.deathTrip.spotId()), "He abandoned the lost items");
            h.succeed();
        });
    }

    @GameTest(template = "empty")
    public static void onlyTheQuestionHeardAtRecordingStartCanTakeVoiceConsent(GameTestHelper h) {
        var session = new CompanionActivityOfferSession();
        session.due(0, 10);
        session.offered(12_000);
        long heard = session.question(12_001);
        h.assertTrue(heard != 0 && !CompanionActivityOfferSession.staleVoiceReply(heard, heard, "да"), "Current voice consent lost");
        session.cancel();
        h.assertTrue(session.answer("да", 12_002) == Answer.UNRELATED, "An interrupted offer kept consent");
        h.assertTrue(CompanionActivityOfferSession.staleVoiceReply(heard, session.question(12_003), "да"), "Old yes could answer a new speaker turn");
        h.assertFalse(session.due(23_999, 10), "Interruption shortened the configured interval");
        session.offered(24_000);
        long next = session.question(24_000);
        h.assertTrue(CompanionActivityOfferSession.staleVoiceReply(heard, next, "ага"), "A second errand took the old recording");
        h.assertTrue(CompanionActivityOfferSession.staleVoiceReply(0, next, "нет"), "A new errand took the previous turn's refusal");
        h.assertFalse(CompanionActivityOfferSession.staleVoiceReply(heard, next, "иди домой"), "An explicit unrelated order was dropped");
        h.assertTrue(CompanionActivityOfferSession.staleVoiceReply(next, session.question(25_200), "да"), "Expired voice consent survived");
        session.reset();
        session.offered(0);
        h.assertTrue(CompanionActivityOfferSession.staleVoiceReply(heard, session.question(1), "да"), "Consent crossed a world reset");
        h.succeed();
    }

    private record Scene(CompanionEntity companion, ServerPlayer player) { }

    private static Scene scene(GameTestHelper h) {
        for (int x = 1; x < 31; x++) for (int z = 1; z < 31; z++) h.setBlock(new BlockPos(x, FLOOR, z), Blocks.GRASS_BLOCK);
        var companion = h.spawn(AICompanionMod.COMPANION.get(), 10, FLOOR + 1, 16);
        var player = h.makeMockServerPlayerInLevel();
        var stand = h.absolutePos(new BlockPos(8, FLOOR + 1, 16));
        player.teleportTo(stand.getX() + 0.5, stand.getY(), stand.getZ() + 0.5);
        companion.setOwnerId(player.getUUID());
        player.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        companion.setSearchRadius(32);
        return new Scene(companion, player);
    }

    private static void pond(GameTestHelper h, int x, int z) {
        for (int dx = 0; dx < 3; dx++) for (int dz = 0; dz < 3; dz++) {
            h.setBlock(new BlockPos(x + dx, FLOOR - 1, z + dz), Blocks.STONE);
            h.setBlock(new BlockPos(x + dx, FLOOR, z + dz), Blocks.WATER);
        }
    }

    private static void mark(GameTestHelper h, Scene scene, String name, BlockPos pos) {
        Level level = h.getLevel();
        CompanionMarkers.get(h.getLevel().getServer()).add(scene.player().getUUID(), name, level.dimension(), pos, level.getGameTime());
    }

    private static CompanionActivityOffers.Offer pick(Scene scene, Kind last) {
        return CompanionActivityOffers.choose(scene.player(), scene.companion().getUUID(), last, new Random(0));
    }

    private static CompanionParkLink queue(GameTestHelper h, Scene scene) {
        var link = new CompanionParkLink();
        link.bind(h.getLevel().getServer(), scene.player().getUUID());
        return link;
    }
}
