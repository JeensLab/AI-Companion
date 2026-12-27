package dev.aicompanion.gametest;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionPlanCodec;
import dev.aicompanion.client.CompanionPlanRequirements;
import dev.aicompanion.client.CompanionWorkCommands;
import dev.aicompanion.entity.CompanionActionResult;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.entity.CompanionPet;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Issue #71: «веди на восток» — he leads the player along the heading, goes round what stands in the way and back to the line,
 * stops before lava and wide water, waits for a player left behind, and stops at what was looked for. The arenas are open to
 * the sky: he finds the ground of the way by the height map, which a barrier roof over the test would hide.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionCourseTests {
    /** He starts here (relative), heading east along z = LINE. */
    private static final int START_X = 20, LINE = 64;

    @GameTest(template = "large_search", timeoutTicks = 500, skyAccess = true, batch = "cat_village_confirmation")
    public static void waitsForConsentBeforeLeadingToLookForVillage(GameTestHelper h) {
        var companion = arena(h, null);
        var owner = owner(h, companion);
        String command = CompanionLocalCommands.route("Олег, пойдём ката искать", "Олег");
        h.assertTrue(command != null, "The spoken request fell through to the model");
        var action = CompanionLocalCommands.action(command);
        h.assertTrue(action.type().equals("tame_cat") && action.item().equals("village"), "The request did not ask about a village trip");
        var start = companion.position();
        long[] refused = {0};
        h.assertTrue(CompanionEvents.executeAction(owner, action.type(), action.item(), action.count()).success(), "Could not propose a trip");
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(companion.petQuestion(CompanionPet.CAT) > 0 && companion.autonomyLine().contains("Пойдём?"),
                        "Did not ask for consent to look for a village"))
                .thenIdle(35)
                .thenExecute(() -> {
                    h.assertTrue(companion.position().distanceToSqr(start) < .1, "Started walking before the player answered");
                    refused[0] = companion.petQuestion(CompanionPet.CAT);
                    CompanionEvents.answerPetQuestion(owner, companion.getUUID(), CompanionPet.CAT, refused[0],
                            CompanionWorkCommands.petTripAnswer("Не, не надо", "Олег"));
                    h.assertTrue(!companion.hasActiveWorkOrder() && companion.petQuestion(CompanionPet.CAT) == 0, "A refusal left the proposal active");
                    h.assertTrue(companion.getLastTaskResult().equals("Ладно, останемся здесь."), "Did not acknowledge the refusal");
                }).thenIdle(20)
                .thenExecute(() -> {
                    h.assertTrue(companion.position().distanceToSqr(start) < .1, "Started walking after the player declined");
                    var model = CompanionPlanCodec.decode(message("{\"action\":\"walk_heading\",\"item\":\"north:village\"}"));
                    var proposal = CompanionPlanRequirements.apply("А может, сходим вместе поискать себе кошку?", model).actions().getFirst();
                    h.assertTrue(CompanionEvents.executeAction(owner, proposal.type(), proposal.item(), proposal.count()).success(), "Could not propose another trip");
                }).thenWaitUntil(() -> h.assertTrue(companion.petQuestion(CompanionPet.CAT) > refused[0]
                        && companion.autonomyLine().contains("на север"), "No new question about the model's direction"))
                .thenExecute(() -> {
                    long question = companion.petQuestion(CompanionPet.CAT);
                    h.assertTrue(!CompanionEvents.executeAction(owner, "walk_heading", "south:village", 0).success(),
                            "A walk command bypassed the unanswered proposal");
                    CompanionEvents.answerPetQuestion(owner, companion.getUUID(), CompanionPet.CAT, refused[0], "go");
                    h.assertTrue(companion.petQuestion(CompanionPet.CAT) == question, "A stale answer accepted the new proposal");
                    CompanionEvents.answerPetQuestion(owner, companion.getUUID(), CompanionPet.CAT, question, "clarify");
                    h.assertTrue(companion.petQuestion(CompanionPet.CAT) == question && companion.autonomyLine().contains("Пока не знаю, где деревня"),
                            "An unclear reply started the walk or was given an invented location");
                    CompanionEvents.answerPetQuestion(owner, companion.getUUID(), CompanionPet.CAT, question,
                            CompanionWorkCommands.petTripAnswer("Да, пойдём", "Олег"));
                    h.assertTrue(companion.petQuestion(CompanionPet.CAT) == 0 && companion.activeWorkId() == question,
                            "Consent did not continue the same work");
                }).thenWaitUntil(() -> h.assertTrue(companion.getZ() < start.z - 5, "Did not lead north after consent: " + companion.getLastTaskResult()))
                .thenExecute(companion::stopGatheringForPlayer)
                .thenSucceed();
    }

    @GameTest(template = "large_search", timeoutTicks = 1000, skyAccess = true, batch = "cat_search_after_village_arrival")
    public static void keepsSearchingForCatOnArrivalAndAnnouncesWhatHeSpots(GameTestHelper h) {
        var companion = arena(h, null);
        var owner = owner(h, companion);
        var villager = h.spawn(EntityType.VILLAGER, START_X + 12, 2, LINE + 34);
        villager.setNoAi(true);
        h.onEachTick(() -> owner.teleportTo(companion.getX() - 2, companion.getY(), companion.getZ()));
        var result = CompanionEvents.executeAction(owner, "tame_cat", "village", 1);
        h.assertTrue(result.status() == CompanionActionResult.Status.ACCEPTED, result.message());
        long id = companion.activeWorkId();
        h.startSequence().thenWaitUntil(() -> h.assertTrue(companion.petQuestion(CompanionPet.CAT) == id, "Did not ask about going to the village"))
                .thenExecute(() -> CompanionEvents.answerPetQuestion(owner, companion.getUUID(), CompanionPet.CAT, id, "go"))
                .thenWaitUntil(() -> {
                    h.assertTrue(companion.activeWorkId() == id && companion.hasActiveWorkOrder(), "Finding a village ended the pet order");
                    h.assertTrue(companion.autonomyLine().contains("мы в деревне") && companion.autonomyLine().contains("искать кота"),
                            "Did not invite the player to look for a cat in the village");
                }).thenExecute(() -> {
                    h.assertTrue(companion.distanceToSqr(villager) <= 64, "Announced arrival while still far from the village");
                    h.assertTrue(companion.autonomyLine().contains("найдёшь, скажи"), "Did not invite the player to report a sighting");
                    h.spawn(EntityType.CAT, at(h, companion).offset(3, 0, 0)).setNoAi(true);
                }).thenWaitUntil(() -> h.assertTrue(companion.autonomyLine().contains("сам нашёл бездомную кошку"), "Did not report the cat he spotted"))
                .thenExecute(() -> h.assertTrue(companion.activeWorkId() == id && companion.autonomyLine().contains("сырой трески или лосося"),
                        "Did not continue the same order with the fish question"))
                .thenSucceed();
    }

    @GameTest(template = "large_search", timeoutTicks = 1000, skyAccess = true, batch = "dog_search_after_village_arrival")
    public static void verifiesPlayersWolfSightingAfterArrivingAtVillage(GameTestHelper h) {
        var companion = arena(h, null);
        var owner = owner(h, companion);
        h.spawn(EntityType.VILLAGER, START_X, 2, LINE + 34).setNoAi(true);
        h.onEachTick(() -> owner.teleportTo(companion.getX() - 2, companion.getY(), companion.getZ()));
        var command = CompanionLocalCommands.route("Пойдём пса искать", "Олег");
        h.assertTrue(command != null, "Did not understand the invitation to look for a dog");
        var action = CompanionLocalCommands.action(command);
        h.assertTrue(action.type().equals("tame_dog") && action.item().equals("village"), "Requested the wrong pet or did not use a village trip");
        var model = CompanionPlanCodec.decode(message("{\"action\":\"walk_heading\",\"item\":\"south:village\"}"));
        var proposal = CompanionPlanRequirements.apply("А может, сходим поищем себе собаку?", model).actions().getFirst();
        h.assertTrue(proposal.type().equals("tame_dog") && proposal.item().equals("village:south"), "The model's heading did not become a dog search proposal");
        var result = CompanionEvents.executeAction(owner, action.type(), action.item(), action.count());
        h.assertTrue(result.status() == CompanionActionResult.Status.ACCEPTED, result.message());
        long id = companion.activeWorkId();
        h.startSequence().thenWaitUntil(() -> h.assertTrue(companion.petQuestion(CompanionPet.DOG) == id, "Did not ask about going to the village"))
                .thenExecute(() -> CompanionEvents.answerPetQuestion(owner, companion.getUUID(), CompanionPet.DOG, id, "go"))
                .thenWaitUntil(() -> h.assertTrue(companion.petQuestionMode() == CompanionPet.Question.HABITAT_SEARCH
                        && companion.petQuestion(CompanionPet.DOG) == id && companion.autonomyLine().contains("искать собаку здесь"),
                        "Did not invite the player to look for the dog"))
                .thenExecute(() -> {
                    String reported = CompanionWorkCommands.petSighting("Олег, я нашёл волка!", CompanionPet.DOG, "Олег");
                    h.assertTrue(reported.equals("found") && CompanionWorkCommands.petSighting("Не нашёл", CompanionPet.DOG, "Олег").isEmpty(),
                            "Confused a real sighting and a negative reply");
                    var petPos = at(h, companion).offset(3, 0, 0);
                    var tamed = h.spawn(EntityType.WOLF, petPos);
                    tamed.setNoAi(true);
                    tamed.setTame(true, true);
                    CompanionEvents.answerPetQuestion(owner, companion.getUUID(), CompanionPet.DOG, id, reported);
                    h.assertTrue(companion.petQuestionMode() == CompanionPet.Question.HABITAT_SEARCH
                            && companion.autonomyLine().contains("Покажи, где"), "A sighting without an eligible animal ended the search");
                    h.spawn(EntityType.WOLF, petPos.offset(0, 0, 2)).setNoAi(true);
                    CompanionEvents.answerPetQuestion(owner, companion.getUUID(), CompanionPet.DOG, id, reported);
                    h.assertTrue(companion.activeWorkId() == id && companion.autonomyLine().contains("Ага, вижу волка!")
                            && companion.autonomyLine().contains("есть кости"), "Did not acknowledge the player's sighting and ask for bait");
                }).thenSucceed();
    }

    @GameTest(template = "large_search", timeoutTicks = 1600, skyAccess = true)
    public static void walksTheBlocksAskedAndHoldsTheLine(GameTestHelper h) {
        CompanionEntity companion = arena(h, null);
        long id = lead(h, companion, "east", 40, true);
        h.succeedWhen(() -> {
            CompanionActionResult result = finished(h, companion, id);
            h.assertTrue(result.success() && result.message().contains("40 блоков на восток"), result.message());
            BlockPos at = at(h, companion);
            h.assertTrue(at.getX() >= START_X + 36 && Math.abs(at.getZ() - LINE) <= 3, "Ended at " + at.toShortString());
        });
    }

    @GameTest(template = "large_search", timeoutTicks = 1600, skyAccess = true)
    public static void walksADiagonal(GameTestHelper h) {
        CompanionEntity companion = arena(h, null);
        long id = lead(h, companion, "northeast", 30, true);
        h.succeedWhen(() -> {
            CompanionActionResult result = finished(h, companion, id);
            BlockPos at = at(h, companion);
            int east = at.getX() - START_X, north = LINE - at.getZ();
            h.assertTrue(result.success() && result.message().contains("на северо-восток") && east + north >= 2 * 19 && Math.abs(east - north) <= 4,
                    result.message() + " at " + at.toShortString());
        });
    }

    /**
     * Game 01.11: north — the sea; back south — the sea; and so on. On a strip of land between two waters the second water is
     * said honestly (over water only: swim?), and the first heading again from that shore is the player's «плывём».
     */
    @GameTest(template = "large_search", timeoutTicks = 3000, skyAccess = true)
    public static void secondWaterIsSaidHonestlyAndSwumWhenTold(GameTestHelper h) {
        CompanionEntity companion = arena(h, null);
        for (int x = 1; x < 127; x++) for (int z = 1; z < 127; z++) if (z < LINE - 10 || z > LINE + 10) h.setBlock(new BlockPos(x, 1, z), Blocks.WATER);
        ServerPlayer player = owner(h, companion);
        h.onEachTick(() -> player.teleportTo(companion.getX() - 3, companion.getY(), companion.getZ()));
        long[] id = {0};
        java.util.List<CompanionActionResult> results = new java.util.ArrayList<>();
        h.onEachTick(() -> {
            if (results.size() >= 2) return;
            if (id[0] != 0) {
                CompanionActionResult result = companion.workResult(id[0]);
                if (result == null || companion.isWorking()) return;
                results.add(result); id[0] = 0;
            }
            String heading = results.size() == 1 ? "south" : "north";
            CompanionActionResult started = CompanionEvents.executeAction(player, "walk_heading", heading, 0);
            if (started.success()) id[0] = companion.activeWorkId(); else results.add(started);
        });
        h.succeedWhen(() -> {
            h.assertTrue(results.size() >= 2, "Results so far: " + results.stream().map(CompanionActionResult::message).toList());
            h.assertTrue(results.get(0).message().contains("большая вода") && !results.get(0).message().contains("только через"), results.get(0).message());
            h.assertTrue(results.get(1).message().contains("большая вода") && results.get(1).message().contains("только через"), results.get(1).message());
            CompanionActionResult swim = CompanionEvents.executeAction(player, "walk_heading", "north", 0);
            h.assertTrue(swim.success() && companion.isWorking(), "«Плывём» refused: " + swim.message());
        });
    }

    @GameTest(template = "large_search", timeoutTicks = 2400, skyAccess = true)
    public static void goesRoundAWallAndBackToTheLine(GameTestHelper h) {
        CompanionEntity companion = arena(h, null);
        for (int z = LINE - 14; z <= LINE + 14; z++) for (int y = 2; y <= 4; y++) h.setBlock(new BlockPos(40, y, z), Blocks.STONE);
        long id = lead(h, companion, "east", 50, true);
        h.succeedWhen(() -> {
            CompanionActionResult result = finished(h, companion, id);
            BlockPos at = at(h, companion);
            h.assertTrue(result.success() && at.getX() >= START_X + 46 && Math.abs(at.getZ() - LINE) <= 3,
                    result.message() + " at " + at.toShortString());
        });
    }

    @GameTest(template = "large_search", timeoutTicks = 2400, skyAccess = true)
    public static void crossesABrook(GameTestHelper h) {
        CompanionEntity companion = arena(h, Blocks.WATER.defaultBlockState());
        for (int x = 42; x < 126; x++) for (int z = 1; z < 127; z++) h.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
        long id = lead(h, companion, "east", 40, true);
        h.succeedWhen(() -> {
            CompanionActionResult result = finished(h, companion, id);
            h.assertTrue(result.success() && at(h, companion).getX() >= START_X + 36, result.message());
        });
    }

    @GameTest(template = "large_search", timeoutTicks = 2400, skyAccess = true)
    public static void stopsAtWideWater(GameTestHelper h) {
        CompanionEntity companion = arena(h, Blocks.WATER.defaultBlockState());
        long id = lead(h, companion, "east", 0, true);
        h.succeedWhen(() -> {
            CompanionActionResult result = finished(h, companion, id);
            h.assertTrue(!result.success() && result.message().contains("вода") && result.message().contains("Плывём"), result.message());
            h.assertTrue(at(h, companion).getX() < 41, "Went into the water: " + at(h, companion).toShortString());
        });
    }

    /**
     * Game 24.11 (AgentTest, «пройди 200 блоков на запад» from 1993 72 1297): a ravine across the way, a waterfall from the lake in
     * the north running down it. Pressed by the current against a birch at its edge (1883 62 1299, where he starts here), he bobbed
     * in the water for a minute and said «не пройти: обойти не вышло». The template is that piece of the world as it is,
     * x 1826..1897, y 36..75, z 1280..1318. The route on the line fails; a point aside leads across.
     */
    @GameTest(template = "heading_waterfall", timeoutTicks = 4000, skyAccess = true)
    public static void crossesTheRavineOfTheWaterfall(GameTestHelper h) {
        CompanionEntity companion = spawn(h, new BlockPos(57, 26, 19), new BlockPos(61, 27, 19));
        ServerPlayer player = owner(h, companion);
        h.assertTrue(CompanionEvents.executeAction(player, "walk_heading", "west", 40).success(), "Walk not accepted: " + companion.getLastTaskResult());
        long id = companion.activeWorkId();
        h.onEachTick(() -> player.teleportTo(companion.getX() + 3, companion.getY(), companion.getZ()));
        h.succeedWhen(() -> {
            CompanionActionResult result = finished(h, companion, id);
            h.assertTrue(result.success() && at(h, companion).getX() <= 20, result.message() + " at " + at(h, companion).toShortString());
        });
    }

    /**
     * Stream 29.11 (#264): the eye led over a lake and he stopped on the shore every time, asking. Water up to 32 blocks wide is
     * swum across, nothing asked.
     */
    @GameTest(template = "large_search", timeoutTicks = 2400, skyAccess = true)
    public static void swimsAcrossALake(GameTestHelper h) {
        CompanionEntity companion = deepArena(h);
        lake(h, 40, 69, 1, 126);
        long id = lead(h, companion, "east", 60, true);
        h.succeedWhen(() -> {
            CompanionActionResult result = finished(h, companion, id);
            h.assertTrue(result.success() && at(h, companion).getX() >= START_X + 56, result.message() + " at " + at(h, companion).toShortString());
        });
    }

    /** Wider water with a way round not much longer than the water is wide: round it, nothing asked, and back on the line. */
    @GameTest(template = "large_search", timeoutTicks = 3000, skyAccess = true)
    public static void goesRoundAWideLake(GameTestHelper h) {
        CompanionEntity companion = deepArena(h);
        // The lake reaches farther south than north of his line: the nearer way round is to the north.
        lake(h, 40, 110, 40, 120);
        long id = lead(h, companion, "east", 100, true);
        h.succeedWhen(() -> {
            CompanionActionResult result = finished(h, companion, id);
            BlockPos at = at(h, companion);
            h.assertTrue(result.success() && at.getX() >= START_X + 96 && Math.abs(at.getZ() - LINE) <= 3, result.message() + " at " + at.toShortString());
        });
    }

    /** The bare «плывём» is read as a boat order (row_boat ride:forward): with no boat about he swims on where the water stopped him. */
    @GameTest(template = "large_search", timeoutTicks = 4000, skyAccess = true)
    public static void theBareWordToHisOwnQuestionSwimsWhenThereIsNoBoat(GameTestHelper h) {
        CompanionEntity companion = deepArena(h);
        lake(h, 40, 90, 1, 126);
        long id = lead(h, companion, "east", 0, true);
        long[] swim = {0};
        h.succeedWhen(() -> {
            if (swim[0] == 0) {
                CompanionActionResult result = finished(h, companion, id);
                h.assertTrue(!result.success() && result.message().contains("Плывём"), result.message());
                CompanionActionResult again = CompanionEvents.executeAction(owner(h, companion), "row_boat", "ride:forward", 1);
                h.assertTrue(again.success(), "«Плывём» refused: " + again.message());
                swim[0] = companion.activeWorkId();
                h.fail("swimming");
            }
            h.assertTrue(at(h, companion).getX() >= START_X + 60, "Not swum over: " + at(h, companion).toShortString() + " " + companion.getLastTaskResult());
        });
    }

    /**
     * Wide water with no way round: one question, swim or not. The same heading again from that shore is the player's «плывём»:
     * he swims, however wide.
     */
    @GameTest(template = "large_search", timeoutTicks = 4000, skyAccess = true)
    public static void asksAboutWideWaterAndSwimsWhenTold(GameTestHelper h) {
        CompanionEntity companion = deepArena(h);
        lake(h, 40, 90, 1, 126);
        long id = lead(h, companion, "east", 0, true);
        long[] swim = {0};
        h.succeedWhen(() -> {
            if (swim[0] == 0) {
                CompanionActionResult result = finished(h, companion, id);
                h.assertTrue(!result.success() && result.message().contains("Плывём"), result.message());
                h.assertTrue(at(h, companion).getX() < 41, "Went into the water: " + at(h, companion).toShortString());
                CompanionActionResult again = CompanionEvents.executeAction(owner(h, companion), "walk_heading", "east", 80);
                h.assertTrue(again.success(), "«Плывём» refused: " + again.message());
                swim[0] = companion.activeWorkId();
                h.fail("swimming");
            }
            CompanionActionResult result = finished(h, companion, swim[0]);
            h.assertTrue(result.success() && at(h, companion).getX() >= START_X + 76, result.message() + " at " + at(h, companion).toShortString());
        });
    }

    /**
     * Stream 29.11 (#264): «веди на восток» in the Nether, he climbed a huge fungus and stood there. The top of a column there is
     * the bedrock roof; under a roof the way is on the floor he walks.
     */
    @GameTest(template = "large_search", timeoutTicks = 2400, skyAccess = true)
    public static void walksUnderARoof(GameTestHelper h) {
        CompanionEntity companion = arena(h, null);
        for (int x = 1; x < 127; x++) for (int z = 1; z < 127; z++) h.setBlock(new BlockPos(x, 14, z), Blocks.NETHERRACK);
        // A huge fungus by the line: a stem, a cap high up over the line with no way down but the vines (here a ladder) it is
        // climbed by, off the line so that only a way led up takes him there.
        for (int y = 2; y <= 9; y++) h.setBlock(new BlockPos(37, y, LINE + 3), Blocks.WARPED_STEM);
        for (int x = 33; x <= 41; x++) for (int z = LINE - 1; z <= LINE + 7; z++) h.setBlock(new BlockPos(x, 10, z), Blocks.WARPED_WART_BLOCK);
        for (int y = 2; y <= 10; y++)
            h.setBlock(new BlockPos(36, y, LINE + 3), Blocks.LADDER.defaultBlockState().setValue(net.minecraft.world.level.block.LadderBlock.FACING, net.minecraft.core.Direction.WEST));
        // Another with its stem on the line, its vines on the far side.
        for (int y = 2; y <= 9; y++) h.setBlock(new BlockPos(48, y, LINE), Blocks.WARPED_STEM);
        for (int x = 44; x <= 52; x++) for (int z = LINE - 4; z <= LINE + 4; z++) h.setBlock(new BlockPos(x, 10, z), Blocks.WARPED_WART_BLOCK);
        for (int y = 2; y <= 10; y++)
            h.setBlock(new BlockPos(49, y, LINE), Blocks.LADDER.defaultBlockState().setValue(net.minecraft.world.level.block.LadderBlock.FACING, net.minecraft.core.Direction.EAST));
        long id = lead(h, companion, "east", 40, true);
        int[] highest = {0};
        h.onEachTick(() -> highest[0] = Math.max(highest[0], at(h, companion).getY()));
        h.succeedWhen(() -> {
            CompanionActionResult result = finished(h, companion, id);
            h.assertTrue(result.success() && at(h, companion).getX() >= START_X + 36 && highest[0] <= 4,
                    result.message() + " at " + at(h, companion).toShortString() + ", highest y " + highest[0]);
        });
    }

    /** Game 02.12 (the Nether, «на север»): no floor near on the whole leg is no way, not «большая вода». */
    @GameTest(template = "large_search", timeoutTicks = 2400, skyAccess = true)
    public static void noFloorUnderARoofIsNotWater(GameTestHelper h) {
        CompanionEntity companion = arena(h, null);
        for (int x = 1; x < 127; x++) for (int z = 1; z < 127; z++) h.setBlock(new BlockPos(x, 14, z), Blocks.NETHERRACK);
        for (int x = 30; x <= 90; x++) for (int z = 1; z < 127; z++) for (int y = 2; y <= 13; y++) h.setBlock(new BlockPos(x, y, z), Blocks.NETHERRACK);
        // A puddle before it is no wide water either.
        for (int x = 27; x <= 29; x++) for (int z = 1; z < 127; z++) h.setBlock(new BlockPos(x, 1, z), Blocks.WATER);
        long id = lead(h, companion, "east", 0, true);
        h.succeedWhen(() -> {
            CompanionActionResult result = finished(h, companion, id);
            h.assertTrue(!result.success() && result.message().contains("не пройти") && !result.message().contains("вода"), result.message());
        });
    }

    /**
     * Game 01.11: on an island he stopped by the sea in the south, and the next order (look for a village) sent him south again.
     * Water all round is said as an island, and he asks whether to swim: the same order again is «плывём», another one into the
     * same water (a village looked for) is not.
     */
    @GameTest(template = "large_search", timeoutTicks = 2400, skyAccess = true)
    public static void anIslandIsSaidAndSwumWhenTold(GameTestHelper h) {
        CompanionEntity companion = arena(h, null);
        // In the middle of the arena: the water to its walls is wider than a crossing every way.
        int middle = 64;
        for (int x = 1; x < 127; x++) for (int z = 1; z < 127; z++)
            if (x < middle - 6 || x > middle + 6 || z < LINE - 6 || z > LINE + 6) h.setBlock(new BlockPos(x, 1, z), Blocks.WATER);
        BlockPos island = h.absolutePos(new BlockPos(middle, 2, LINE));
        companion.teleportTo(island.getX() + .5, island.getY(), island.getZ() + .5);
        owner(h, companion).teleportTo(island.getX() - 2.5, island.getY(), island.getZ() + .5);
        long id = lead(h, companion, "east", 0, true);
        h.succeedWhen(() -> {
            CompanionActionResult result = finished(h, companion, id);
            h.assertTrue(!result.success() && result.message().contains("острове") && result.message().contains("Плывём"), result.message());
            CompanionActionResult village = CompanionEvents.executeAction(owner(h, companion), "walk_heading", "east:village", 0);
            h.assertTrue(!village.success() && village.message().contains("уже упёрлись") && !companion.isWorking(), village.message());
            CompanionActionResult again = CompanionEvents.executeAction(owner(h, companion), "walk_heading", "east", 0);
            h.assertTrue(again.success() && companion.isWorking(), "«Плывём» refused: " + again.message());
        });
    }

    @GameTest(template = "large_search", timeoutTicks = 2400, skyAccess = true)
    public static void stopsBeforeLava(GameTestHelper h) {
        CompanionEntity companion = arena(h, null);
        for (int x = 40; x <= 44; x++) for (int z = 1; z < 127; z++) h.setBlock(new BlockPos(x, 1, z), Blocks.LAVA);
        long id = lead(h, companion, "east", 0, true);
        h.succeedWhen(() -> {
            CompanionActionResult result = finished(h, companion, id);
            h.assertTrue(!result.success() && result.message().contains("лава"), result.message());
            h.assertTrue(at(h, companion).getX() < 40 && companion.getHealth() >= companion.getMaxHealth() && !companion.isOnFire(),
                    "Lava reached: " + at(h, companion).toShortString() + ", health " + companion.getHealth());
        });
    }

    @GameTest(template = "large_search", timeoutTicks = 3000, skyAccess = true)
    public static void waitsForAPlayerLeftBehind(GameTestHelper h) {
        CompanionEntity companion = arena(h, null);
        ServerPlayer player = owner(h, companion);
        long id = lead(h, companion, "east", 0, false);
        double[] farthest = {0};
        java.util.Set<String> urged = new java.util.LinkedHashSet<>();
        h.onEachTick(() -> {
            farthest[0] = Math.max(farthest[0], Math.hypot(companion.getX() - player.getX(), companion.getZ() - player.getZ()));
            String said = companion.socialObservation();
            if (dev.aicompanion.CompanionConversation.isUrgent(said) && said.contains("отстал")) urged.add(said);
        });
        h.succeedWhen(() -> {
            CompanionActionResult result = finished(h, companion, id);
            h.assertTrue(!result.success() && result.message().contains("отстал"), result.message());
            h.assertTrue(farthest[0] <= 28, "Went " + farthest[0] + " blocks from the player");
            // One line of the model about it; the half-minute warning is the status line.
            h.assertTrue(urged.size() == 1, "Urged: " + urged);
        });
    }

    /** A player who keeps catching up and falling behind on one road is told about by the model once (game 26.12: 22 times). */
    @GameTest(template = "large_search", timeoutTicks = 2400, skyAccess = true)
    public static void aPlayerFallingBehindAgainIsNotToldAboutAgain(GameTestHelper h) {
        CompanionEntity companion = arena(h, null);
        ServerPlayer player = owner(h, companion);
        lead(h, companion, "east", 0, false);
        int[] heard = {companion.socialSequence(), 0, 0, 0};
        h.onEachTick(() -> {
            if (companion.socialSequence() != heard[0]) {
                heard[0] = companion.socialSequence();
                if (companion.socialObservation().contains("отстал")) heard[1]++;
            }
            double far = Math.hypot(companion.getX() - player.getX(), companion.getZ() - player.getZ());
            // Waited for: the player comes up, and stays there while the companion walks off again.
            heard[3] = far > 24 ? heard[3] + 1 : 0;
            if (heard[3] >= 40 && heard[2] < 3) { heard[2]++; player.teleportTo(companion.getX() - 2, companion.getY(), companion.getZ()); }
        });
        h.succeedWhen(() -> {
            h.assertTrue(heard[2] == 3, "Left behind " + heard[2] + " times");
            h.assertTrue(heard[1] == 1, "Lines of the model: " + heard[1]);
        });
    }

    @GameTest(template = "large_search", timeoutTicks = 600, skyAccess = true)
    public static void stopEndsTheWalk(GameTestHelper h) {
        CompanionEntity companion = arena(h, null);
        long id = lead(h, companion, "east", 0, true);
        h.runAfterDelay(60, () -> CompanionEvents.executeAction(owner(h, companion), "stop", "", 1));
        h.succeedWhen(() -> {
            CompanionActionResult result = finished(h, companion, id);
            h.assertTrue(result.status() == CompanionActionResult.Status.CANCELLED, result.status() + ": " + result.message());
        });
    }

    @GameTest(template = "large_search", timeoutTicks = 1600, skyAccess = true)
    public static void stopsAtTheAnimalsLookedFor(GameTestHelper h) {
        CompanionEntity companion = arena(h, null);
        h.spawn(EntityType.COW, 62, 2, LINE).setNoAi(true);
        long id = lead(h, companion, "east:cow", 0, true);
        h.succeedWhen(() -> {
            CompanionActionResult result = finished(h, companion, id);
            h.assertTrue(result.success() && result.message().contains("коров"), result.message());
            h.assertTrue(at(h, companion).getX() < 62, "Walked past: " + at(h, companion).toShortString());
        });
    }

    @GameTest(template = "empty")
    public static void headingsAreHeardAndChecked(GameTestHelper h) {
        String[][] said = {
                {"Олег, веди на северо-восток", "companion work walk_heading 0 northeast"},
                {"пройди 200 блоков на запад", "companion work walk_heading 200 west"},
                {"иди на юго запад 30 блоков", "companion work walk_heading 30 southwest"},
                {"веди нас к востоку", "companion work walk_heading 0 east"},
                {"давай пошли в сторону севера", "companion work walk_heading 0 north"},
                {"веди на юг, пока не найдем деревню", "companion work walk_heading 0 south:village"},
                {"веди на север, пока не скажу стоп", "companion work walk_heading 0 north"},
                {"Олег, веди к крепости", "companion work walk_heading 0 fortress_here"},
                {"отведи меня к крепости края", "companion work walk_heading 0 stronghold"},
                {"брось око", "companion work walk_heading 0 stronghold"},
                {"кинь око края", "companion work walk_heading 0 stronghold"},
                {"найди комнату портала", "companion work walk_heading 0 stronghold"},
                {"веди к порталу края", "companion work walk_heading 0 stronghold"},
                {"веди на восток 70 блоков", "companion work walk_heading 70 east"},
                {"веди на восток", "companion work walk_heading 0 east"},
                {"пошли в сторону севера", "companion work walk_heading 0 north"},
                {"стоп", "companion stop"}};
        for (String[] pair : said) {
            String routed = CompanionLocalCommands.route(pair[0], "Олег");
            h.assertTrue(pair[1].equals(routed), "«" + pair[0] + "» routed as " + routed);
        }
        for (String other : new String[]{"иди на север и добудь дерево", "веди на юг, пока не найдем дракона", "что на севере", "найди портал", "где комната портала", "не веди к порталу края", "пошли в портал края", "пойдем в портал края", "идем в портал края"}) {
            String routed = CompanionLocalCommands.route(other, "Олег");
            h.assertTrue(routed == null || !routed.contains("walk_heading"), "«" + other + "» routed as " + routed);
        }
        // «Веди к крепости» is the eye's walk only while no marker bears that name: the player's own «крепость» is walked to.
        var noMarker = dev.aicompanion.client.CompanionPlaceSpeech.parse("Олег, веди к крепости", "Олег", java.util.List.of("дача"), true);
        h.assertTrue(noMarker.kind() == dev.aicompanion.client.CompanionPlaceSpeech.Kind.NONE, "Asked about a marker: " + noMarker.question());
        var marker = dev.aicompanion.client.CompanionPlaceSpeech.parse("Олег, веди к крепости", "Олег", java.util.List.of("крепость"), true);
        h.assertTrue(marker.kind() == dev.aicompanion.client.CompanionPlaceSpeech.Kind.GO, "The marker «крепость» is not walked to: " + marker.kind());
        var which = dev.aicompanion.client.CompanionPlaceSpeech.parse("Олег, веди к крепости", "Олег", java.util.List.of("крепость2", "дача"), true);
        h.assertTrue(which.kind() != dev.aicompanion.client.CompanionPlaceSpeech.Kind.NONE, "With a marker «крепость2» the eye is thrown, no question asked");
        String thrown = CompanionLocalCommands.route("брось око", "Олег", java.util.List.of("крепость"), true);
        h.assertTrue("companion work walk_heading 0 stronghold".equals(thrown), "«брось око» with a marker «крепость» routed as " + thrown);
        String toMarker = CompanionLocalCommands.route("Олег, веди к крепости", "Олег", java.util.List.of("крепость"), true);
        h.assertTrue(toMarker != null && toMarker.startsWith("companion place lead"), "With a marker «крепость» routed as " + toMarker);
        var walk = CompanionPlanCodec.decode(message("{\"action\":\"walk_heading\",\"item\":\"northeast\"}")).actions();
        h.assertTrue(walk.size() == 1 && walk.getFirst().count() == 0 && "northeast".equals(walk.getFirst().item()), "Decoded " + walk);
        h.assertTrue(CompanionPlanCodec.decode(message("{\"action\":\"walk_heading\",\"item\":\"west:village\",\"count\":500}")).actions().getFirst().count() == 500, "500 blocks refused");
        h.assertTrue("stronghold".equals(CompanionPlanCodec.decode(message("{\"action\":\"walk_heading\",\"item\":\"stronghold\"}")).actions().getFirst().item()), "The eye's walk refused");
        for (String bad : new String[]{"{\"action\":\"walk_heading\",\"item\":\"up\"}", "{\"action\":\"walk_heading\",\"item\":\"east:dragon\"}", "{\"action\":\"walk_heading\",\"item\":\"stronghold:village\"}",
                "{\"action\":\"walk_heading\",\"item\":\"east\",\"count\":501}"})
            h.assertTrue(rejects(() -> CompanionPlanCodec.decode(message(bad))), "Decoded " + bad);
        h.succeed();
    }

    /**
     * Bedrock under a stone floor (y=1) with a bedrock border; {@code water}, when given, fills the floor from x=40 eastwards.
     * He stands at (START_X, 2, LINE), the player behind him.
     */
    private static CompanionEntity arena(GameTestHelper h, BlockState water) {
        for (int x = 0; x < 128; x++) for (int z = 0; z < 128; z++) {
            h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
            boolean border = x == 0 || x == 127 || z == 0 || z == 127;
            h.setBlock(new BlockPos(x, 1, z), border ? Blocks.BEDROCK.defaultBlockState() : water != null && x >= 40 ? water : Blocks.STONE.defaultBlockState());
            if (border) for (int y = 2; y <= 4; y++) h.setBlock(new BlockPos(x, y, z), Blocks.BEDROCK);
        }
        return spawn(h, new BlockPos(START_X, 2, LINE), new BlockPos(START_X - 3, 2, LINE));
    }

    /** He at (START_X, 3, LINE) on a stone floor two blocks thick, the player behind him; a {@link #lake} in it is two deep. */
    private static CompanionEntity deepArena(GameTestHelper h) {
        CompanionEntity companion = arena(h, null);
        for (int x = 1; x < 127; x++) for (int z = 1; z < 127; z++) h.setBlock(new BlockPos(x, 2, z), Blocks.STONE);
        companion.teleportTo(companion.getX(), companion.getY() + 1, companion.getZ());
        owner(h, companion).teleportTo(companion.getX() - 3, companion.getY(), companion.getZ());
        return companion;
    }

    private static void lake(GameTestHelper h, int x0, int x1, int z0, int z1) {
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) for (int y = 1; y <= 2; y++) h.setBlock(new BlockPos(x, y, z), Blocks.WATER);
    }

    /** He at {@code at}, his player at {@code player} (relative), owning him. */
    private static CompanionEntity spawn(GameTestHelper h, BlockPos at, BlockPos player) {
        CompanionEntity companion = h.spawn(AICompanionMod.COMPANION.get(), at.getX(), at.getY(), at.getZ());
        var owner = h.makeMockServerPlayerInLevel();
        BlockPos stand = h.absolutePos(player);
        owner.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        companion.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        companion.setSearchRadius(60);
        return companion;
    }

    /** Where he stands, counted from the arena's corner the same way absolutePos places things. */
    private static BlockPos at(GameTestHelper h, CompanionEntity companion) { return companion.blockPosition().subtract(h.absolutePos(BlockPos.ZERO)); }

    private static ServerPlayer owner(GameTestHelper h, CompanionEntity companion) {
        return h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
    }

    /** Gives the order; {@code follows}: the player keeps three blocks behind him, as a player led does. */
    private static long lead(GameTestHelper h, CompanionEntity companion, String item, int blocks, boolean follows) {
        ServerPlayer player = owner(h, companion);
        h.assertTrue(CompanionEvents.executeAction(player, "walk_heading", item, blocks).success(), "Walk not accepted: " + companion.getLastTaskResult());
        if (follows) h.onEachTick(() -> player.teleportTo(companion.getX() - 3, companion.getY(), companion.getZ()));
        return companion.activeWorkId();
    }

    private static CompanionActionResult finished(GameTestHelper h, CompanionEntity companion, long id) {
        CompanionActionResult result = companion.workResult(id);
        h.assertTrue(result != null && !companion.isWorking(), "Still walking: " + companion.getLastTaskResult() + " at " + at(h, companion).toShortString());
        return result;
    }

    private static JsonObject message(String step) {
        JsonObject function = new JsonObject();
        function.addProperty("name", "queue_companion_plan");
        function.addProperty("arguments", "{\"steps\":[" + step + "]}");
        JsonObject call = new JsonObject();
        call.add("function", function);
        JsonArray calls = new JsonArray();
        calls.add(call);
        JsonObject message = new JsonObject();
        message.add("tool_calls", calls);
        return message;
    }

    private static boolean rejects(Runnable decode) {
        try { decode.run(); return false; }
        catch (IllegalStateException invalid) { return true; }
    }
}
