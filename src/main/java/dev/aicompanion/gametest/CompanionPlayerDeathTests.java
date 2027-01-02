package dev.aicompanion.gametest;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionPlanCodec;
import dev.aicompanion.client.CompanionPlanRequirements;
import dev.aicompanion.client.CompanionPlanScheduler;
import dev.aicompanion.client.CompanionServerPlanPort;
import dev.aicompanion.entity.CompanionActionResult;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.entity.CompanionPlayerDeaths;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionPlayerDeathTests {
    @GameTest(template = "tall_tree")
    public static void oldSaveAndHistorySurviveRespawnAndNbt(GameTestHelper h) {
        var player = h.makeMockServerPlayerInLevel();
        var stranger = h.makeMockServerPlayerInLevel();
        String empty = ask(stranger, "Где я умирал?").message();
        h.assertTrue(empty.contains("нет сохранённых"), empty);

        var vanilla = GlobalPos.of(Level.NETHER, new BlockPos(-130, 41, 170));
        var oldPlace = GlobalPos.of(Level.OVERWORLD, new BlockPos(-430, 42, 270));
        player.setLastDeathLocation(Optional.of(vanilla));
        var oldData = new CompoundTag();
        oldData.put("aicompanion:death_history", GlobalPos.CODEC.listOf().encodeStart(NbtOps.INSTANCE, List.of(oldPlace)).getOrThrow());
        player.getPersistentData().put(Player.PERSISTED_NBT_TAG, oldData);
        var sameBlock = GlobalPos.of(Level.END, new BlockPos(-130, 41, 170));
        dieAt(h, player, sameBlock);
        dieAt(h, player, sameBlock);
        var restored = h.makeMockServerPlayerInLevel();
        restored.load(player.saveWithoutId(new CompoundTag()));
        var history = CompanionPlayerDeaths.recall(restored).choices();
        h.assertTrue(history.equals(List.of(sameBlock, sameBlock, vanilla, oldPlace)), "Saved positions or duplicate deaths lost: " + history);
        h.assertTrue(ask(stranger, "Где я умирал?").message().equals(empty), "Another player received the death history");

        for (int i = 0; i < 12; i++) dieAt(h, restored, GlobalPos.of(Level.OVERWORLD, new BlockPos(100 + i, 42, 500)));
        var bounded = CompanionPlayerDeaths.recall(restored).choices();
        h.assertTrue(bounded.size() == 10 && bounded.getFirst().pos().getX() == 111 && bounded.getLast().pos().getX() == 102,
                "History did not retain exactly the newest ten: " + bounded);
        h.succeed();
    }

    @GameTest(template = "tall_tree")
    public static void vanillaDeathStoresTheActualPositionAndEndExitDoesNotAddOne(GameTestHelper h) {
        var player = h.makeMockServerPlayerInLevel();
        var block = h.absolutePos(new BlockPos(14, 6, 12));
        player.teleportTo(block.getX() + 0.4, block.getY(), block.getZ() + 0.6);
        Consumer<LivingDeathEvent> cancel = event -> {
            if (event.getEntity() == player) event.setCanceled(true);
        };
        NeoForge.EVENT_BUS.addListener(cancel);
        try {
            player.die(h.getLevel().damageSources().drown());
            h.assertTrue(CompanionPlayerDeaths.recall(player).choices().isEmpty(), "A cancelled death was recorded");
        } finally {
            NeoForge.EVENT_BUS.unregister(cancel);
        }
        player.die(h.getLevel().damageSources().drown());
        var expected = List.of(GlobalPos.of(h.getLevel().dimension(), block));
        h.assertTrue(CompanionPlayerDeaths.recall(player).choices().equals(expected), "Death position was absent until respawn");
        var respawned = h.makeMockServerPlayerInLevel();
        respawned.restoreFrom(player, false);
        h.assertTrue(CompanionPlayerDeaths.recall(respawned).choices().equals(expected), "Actual death coordinates were not saved");
        var endExit = h.makeMockServerPlayerInLevel();
        endExit.restoreFrom(respawned, true);
        h.assertTrue(CompanionPlayerDeaths.recall(endExit).choices().equals(expected), "End exit recorded a second death");
        h.succeed();
    }

    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void walksToRespawnedPlayerWhileTheyAskAboutDeath(GameTestHelper h) {
        for (int x = 12; x <= 24; x++) for (int z = 9; z <= 15; z++)
            h.setBlock(new BlockPos(x, 4, z), Blocks.STONE);
        for (int x = 12; x <= 24; x++) for (int z = 9; z <= 15; z++)
            h.setBlock(new BlockPos(x, 5, z), x >= 16 && x <= 19 ? Blocks.WATER : Blocks.STONE);
        var companion = h.spawn(AICompanionMod.COMPANION.get(), 13, 6, 12);
        var player = h.makeMockServerPlayerInLevel();
        companion.setOwnerId(player.getUUID());
        player.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        companion.setFollowing(false);
        Vec3 spawn = h.absoluteVec(new Vec3(23.5, 6, 12.5));
        player.teleportTo(spawn.x, spawn.y, spawn.z);
        NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerRespawnEvent(player, true));
        h.assertTrue(!companion.hasActiveWorkOrder(), "Leaving the End started an automatic return");

        var destination = GlobalPos.of(h.getLevel().dimension(), companion.blockPosition());
        dieAt(h, player, destination);
        h.assertTrue(!companion.hasActiveWorkOrder(), "Return started before respawn");
        NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerRespawnEvent(player, false));
        long workId = companion.activeWorkId();
        h.assertTrue(workId > 0, "No automatic return started after respawn");
        var recall = ask(player, "Где я умер?");
        h.assertTrue(recall.success() && recall.message().contains("Какой раз") && companion.activeWorkId() == workId,
                "Reading death history interrupted the return to the player");
        var confirmed = CompanionLocalCommands.action(CompanionLocalCommands.deathGuideAnswer("да", "Олег", destination));
        var port = new CompanionServerPlanPort(new CompanionPlanScheduler(h.getLevel().getServer()), player.getUUID(), "respawn-guide-qa", () -> false);
        var guide = port.run(confirmed);
        h.assertTrue(!guide.isDone(), "The confirmed guide was discarded while Oleg was busy returning");
        // The nearest he came to the death place after his return to the player (he stood on it before): once there he follows the
        // player again, so where he stands at the end proves nothing.
        double[] nearest = {Double.MAX_VALUE};
        boolean[] counting = {false};
        h.onEachTick(() -> { if (counting[0]) nearest[0] = Math.min(nearest[0], companion.distanceToSqr(destination.pos().getCenter())); });
        h.startSequence()
                .thenWaitUntil(() -> {
                    var arrived = companion.workResult(workId);
                    h.assertTrue(arrived != null && arrived.status() == CompanionActionResult.Status.SUCCESS,
                            arrived == null ? "Companion has not reached the respawn point" : arrived.message());
                    h.assertTrue(companion.distanceToSqr(player) <= 9, "Companion did not rejoin the player");
                    h.assertTrue(player.position().distanceToSqr(spawn) < .01 && CompanionEvents.getOwnedCompanion(player) == companion,
                            "The automatic return moved the player or replaced the companion");
                })
                .thenExecute(() -> {
                    counting[0] = true;
                    // Beside his way, not on it: this player is never pushed aside, as a real one is, and he pressed on them for good
                    // from one start point in 32.
                    Vec3 following = h.absoluteVec(new Vec3(18.5, 6, 10.5));
                    player.teleportTo(following.x, following.y, following.z);
                })
                .thenWaitUntil(() -> {
                    h.assertTrue(guide.isDone(), "The queued guide has not finished");
                    var result = guide.join().result();
                    h.assertTrue(result.status() == CompanionActionResult.Status.SUCCESS && result.message().contains("Вот здесь ты умер"),
                            "The confirmed route did not reach the death point: " + result.message());
                    h.assertTrue(nearest[0] <= 1.6 * 1.6,
                            "The guide used the wrong death position: nearest " + Math.sqrt(nearest[0]) + ", destination=" + destination.pos().toShortString()
                                    + ", companion=" + companion.blockPosition().toShortString()
                                    + ", player=" + player.blockPosition().toShortString()
                                    + ", result=" + result.message()
                                    + ", places=" + CompanionPlayerDeaths.recall(player).choices());
                })
                .thenSucceed();
    }

    /** A house, a hunt or a craft cannot be put aside, so a respawn does not call him off it: «come» would end it for good. */
    @GameTest(template = "tall_tree")
    public static void aRespawnDoesNotEndABuilding(GameTestHelper h) { respawnDuring(h, "build_house", true); }

    @GameTest(template = "tall_tree")
    public static void aRespawnDoesNotEndAHunt(GameTestHelper h) { respawnDuring(h, "hunt_animals", true); }

    /** The dig is put aside and the walk to the respawned player starts, as before. */
    @GameTest(template = "tall_tree")
    public static void aRespawnPutsADigAsideAndHeComes(GameTestHelper h) { respawnDuring(h, "gather_stone", false); }

    /** The player wakes too far to hear him: the words come to the chat, or he would neither come nor say why. */
    @GameTest(template = "tall_tree")
    public static void aFarRespawnIsToldInTheChat(GameTestHelper h) {
        var cookie = net.minecraft.server.network.CommonListenerCookie.createInitial(new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "test-mock-player"), false);
        var player = new ServerPlayer(h.getLevel().getServer(), h.getLevel(), cookie.gameProfile(), cookie.clientInformation());
        var connection = new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND);
        var channel = new io.netty.channel.embedded.EmbeddedChannel(connection);
        h.getLevel().getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
        for (int x = 12; x <= 24; x++) for (int z = 9; z <= 15; z++) h.setBlock(new BlockPos(x, 5, z), Blocks.STONE);
        var companion = h.spawn(AICompanionMod.COMPANION.get(), 13, 6, 12);
        companion.setOwnerId(player.getUUID());
        player.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        CompanionEvents.executeAction(player, "build_house", "", 1);
        long work = companion.activeWorkId();
        h.assertTrue(work > 0, "The order did not start");
        player.teleportTo(companion.getX() + 400, companion.getY(), companion.getZ());
        NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerRespawnEvent(player, false));
        h.runAfterDelay(2, () -> {
            boolean told = channel.outboundMessages().stream().anyMatch(packet ->
                    packet instanceof net.minecraft.network.protocol.game.ClientboundSystemChatPacket chat && chat.content().getString().contains("Доделаю начатое"));
            h.assertTrue(told, "Nothing reached the far player's chat");
            companion.discard();
            h.getLevel().getServer().getPlayerList().remove(player);
            h.succeed();
        });
    }

    private static void respawnDuring(GameTestHelper h, String order, boolean goesOn) {
        for (int x = 12; x <= 24; x++) for (int z = 9; z <= 15; z++) h.setBlock(new BlockPos(x, 5, z), Blocks.STONE);
        var companion = h.spawn(AICompanionMod.COMPANION.get(), 13, 6, 12);
        var player = h.makeMockServerPlayerInLevel();
        var at = h.absoluteVec(new Vec3(23.5, 6, 12.5));
        player.teleportTo(at.x, at.y, at.z);
        companion.setOwnerId(player.getUUID());
        player.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        companion.setItem(0, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.STONE_PICKAXE));
        var result = CompanionEvents.executeAction(player, order, "", order.equals("gather_stone") ? 8 : 1);
        long work = companion.activeWorkId();
        h.assertTrue(companion.hasActiveWorkOrder() && work > 0, "The order did not start: " + result.message());
        NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerRespawnEvent(player, false));
        if (goesOn) h.assertTrue(companion.hasActiveWorkOrder() && companion.activeWorkId() == work,
                order + " was ended by the respawn: " + companion.workResult(work));
        else {
            h.assertTrue(companion.activeWorkId() != work, "He did not come to the respawned player");
            h.assertTrue(companion.getDeedsForAi().contains("Отложил"), "The dig was not put aside: " + companion.getDeedsForAi());
        }
        companion.discard();
        h.succeed();
    }

    /**
     * The switch «Места смерти игрока» off: «где я умирал» and «веди к месту смерти» are refused and no guide starts; on again, the
     * kept places are there. Without the check of the switch he answers and leads as if it were on.
     */
    @GameTest(template = "tall_tree")
    public static void switchedOffHeNeitherRecallsNorGuides(GameTestHelper h) {
        var companion = h.spawn(AICompanionMod.COMPANION.get(), 14, 6, 12);
        var player = h.makeMockServerPlayerInLevel();
        player.teleportTo(companion.getX(), companion.getY(), companion.getZ() + 1);
        companion.setOwnerId(player.getUUID());
        player.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        dieAt(h, player, GlobalPos.of(h.getLevel().dimension(), h.absolutePos(new BlockPos(20, 6, 12))));
        CompanionPlayerDeaths.setEnabled(player, false);
        var recall = ask(player, "Где я умирал?");
        h.assertTrue(recall.status() == CompanionActionResult.Status.BLOCKED, "Recalled with the switch off: " + recall.message());
        var guide = CompanionEvents.executeAction(player, "guide_death", "", 1);
        h.assertTrue(guide.status() == CompanionActionResult.Status.BLOCKED && !companion.hasActiveWorkOrder(),
                "Guided with the switch off: " + guide.message());
        CompanionPlayerDeaths.setEnabled(player, true);
        h.assertTrue(CompanionPlayerDeaths.recall(player).choices().size() == 1, "The kept place was lost while switched off");
        h.succeed();
    }

    @GameTest(template = "tall_tree", timeoutTicks = 260)
    public static void guidesToNumberedPlaceWithoutTouchingTheLatest(GameTestHelper h) {
        for (int x = 12; x <= 23; x++) for (int z = 9; z <= 15; z++)
            h.setBlock(new BlockPos(x, 5, z), Blocks.STONE);
        var companion = h.spawn(AICompanionMod.COMPANION.get(), 14, 6, 12);
        var player = h.makeMockServerPlayerInLevel();
        player.teleportTo(companion.getX(), companion.getY(), companion.getZ() + 1);
        companion.setOwnerId(player.getUUID());
        player.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        var target = h.absolutePos(new BlockPos(20, 6, 12));
        player.setLastDeathLocation(Optional.of(GlobalPos.of(h.getLevel().dimension(), target)));
        dieAt(h, player, GlobalPos.of(Level.NETHER, target));

        var wrongWorld = ask(player, "так где я умер последний раз веди туда");
        h.assertTrue(wrongWorld.status() == CompanionActionResult.Status.BLOCKED && wrongWorld.message().contains("в Незере")
                && !companion.hasActiveWorkOrder(), wrongWorld.message());
        var missing = ask(player, "Отведи меня к месту смерти номер 3");
        h.assertTrue(missing.status() == CompanionActionResult.Status.BLOCKED && !companion.hasActiveWorkOrder(), missing.message());
        var recall = CompanionPlayerDeaths.recall(player);
        h.assertTrue(recall.choices().get(1).pos().equals(target), "Wrong second death before the follow-up");
        var missingFromAnswer = ask(player, "Отведи меня на 3", recall.choices());
        h.assertTrue(missingFromAnswer.status() == CompanionActionResult.Status.BLOCKED && !companion.hasActiveWorkOrder(),
                missingFromAnswer.message());
        var latest = GlobalPos.of(Level.END, target.offset(5, 0, 0));
        dieAt(h, player, latest);
        var offer = ask(player, "предпоследний", recall.choices());
        h.assertTrue(offer.success() && offer.message().equals("Помню. Хочешь, отведу тебя туда?")
                && !companion.hasActiveWorkOrder(), offer.message());
        var answer = CompanionLocalCommands.action(CompanionLocalCommands.deathGuideAnswer("Да, веди", "Олег", recall.choices().get(1)));
        var started = CompanionEvents.executeAction(player, answer.type(), answer.item(), answer.count());
        long workId = companion.activeWorkId();
        h.assertTrue(started.status() == CompanionActionResult.Status.ACCEPTED && workId > 0, started.message());
        h.assertTrue(ask(player, "Где я умирал?").success() && companion.activeWorkId() == workId, "The question interrupted the guide");
        h.succeedWhen(() -> {
            var arrived = companion.workResult(workId);
            h.assertTrue(arrived != null && arrived.status() == CompanionActionResult.Status.SUCCESS,
                    arrived == null ? "Guide still walking" : arrived.message());
            h.assertTrue(companion.distanceToSqr(target.getCenter()) <= 1.6 * 1.6, "Guide did not reach the saved position");
            h.assertTrue(player.getLastDeathLocation().orElseThrow().equals(latest), "Guide changed the death location");
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 300)
    public static void swimsAcrossAndDivesToSavedDeath(GameTestHelper h) {
        for (int x = 12; x <= 23; x++) for (int z = 9; z <= 15; z++) for (int y = 2; y <= 9; y++) {
            boolean wall = x == 12 || x == 23 || z == 9 || z == 15;
            h.setBlock(new BlockPos(x, y, z), y == 2 || wall && y <= 7 ? Blocks.STONE : y <= 7 ? Blocks.WATER : Blocks.AIR);
        }
        var companion = h.spawn(AICompanionMod.COMPANION.get(), 12, 8, 12);
        var player = h.makeMockServerPlayerInLevel();
        player.teleportTo(companion.getX(), companion.getY(), companion.getZ() + 1);
        companion.setOwnerId(player.getUUID());
        player.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        var target = h.absolutePos(new BlockPos(20, 3, 12));
        dieAt(h, player, GlobalPos.of(h.getLevel().dimension(), target));

        var started = ask(player, "Отведи меня к месту последней смерти");
        long workId = companion.activeWorkId();
        h.assertTrue(started.status() == CompanionActionResult.Status.ACCEPTED && workId > 0, started.message());
        Vec3 surface = target.above(4).getCenter();
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(companion.distanceToSqr(surface) <= 4, "Guide is still swimming to the dive site"))
                .thenIdle(55)
                .thenExecute(() -> {
                    h.assertTrue(companion.workResult(workId) == null && companion.activeWorkId() == workId,
                            "Guide finished while the player was still on shore");
                    h.assertTrue(!companion.isEyeInFluid(FluidTags.WATER), "Guide waited under water instead of at the surface");
                    player.teleportTo(surface.x, surface.y, surface.z + 1);
                    // The mock player has no connection tick to refresh its fluid state after moving.
                    player.baseTick();
                    h.assertTrue(player.isInWater() && !player.isEyeInFluid(FluidTags.WATER), "Player is not at the surface");
                })
                .thenWaitUntil(() -> h.assertTrue(companion.distanceToSqr(target.getCenter()) <= .9 * .9
                                && companion.isEyeInFluid(FluidTags.WATER), "Guide has not dived to the bottom: " + companion.position()))
                .thenIdle(10)
                .thenExecute(() -> {
                    h.assertTrue(companion.workResult(workId) == null, "Guide finished before the player dived");
                    player.teleportTo(target.getX() + .5, target.getY() + .1, target.getZ() + 1.5);
                    player.baseTick();
                    h.assertTrue(player.isEyeInFluid(FluidTags.WATER), "Player did not dive");
                })
                .thenWaitUntil(() -> {
                    var arrived = companion.workResult(workId);
                    h.assertTrue(arrived != null && arrived.status() == CompanionActionResult.Status.SUCCESS,
                            arrived == null ? "Guide is still waiting for the diver" : arrived.message());
                    h.assertTrue(companion.distanceToSqr(target.getCenter()) <= 1.6 * 1.6 && companion.isEyeInFluid(FluidTags.WATER),
                            "Guide did not show the underwater position");
                    h.assertTrue(companion.getAirSupply() > companion.getMaxAirSupply() / 3, "Guide ran out of air");
                })
                .thenSucceed();
    }

    @GameTest(template = "tall_tree")
    public static void conversationClarifiesThenOffersGuide(GameTestHelper h) {
        var player = h.makeMockServerPlayerInLevel();
        var first = GlobalPos.of(Level.OVERWORLD, new BlockPos(101, 42, 501));
        var second = GlobalPos.of(Level.OVERWORLD, new BlockPos(102, 42, 502));
        var latest = GlobalPos.of(Level.OVERWORLD, new BlockPos(103, 42, 503));
        dieAt(h, player, first);
        dieAt(h, player, second);
        dieAt(h, player, latest);
        String question = "слушай, а ты не помнишь, где я умер?";
        String route = CompanionLocalCommands.route(question, "Олег");
        h.assertTrue("companion work recall_death 1".equals(route), question + " => " + route);
        var reply = ask(player, question);
        h.assertTrue(reply.message().equals("Помню. Какой раз тебя интересует?"), reply.message());
        var choices = CompanionPlayerDeaths.recall(player).choices();
        h.assertTrue(choices.equals(List.of(latest, second, first)), "The conversation changed the death order");
        for (String phrase : List.of("предпоследний", "второй раз", "один раз назад", "2")) {
            var choice = CompanionLocalCommands.action(CompanionLocalCommands.route(phrase, "Олег", choices));
            h.assertTrue("offer_death_guide".equals(choice.type()) && choice.item().equals(CompanionPlayerDeaths.key(second)), phrase);
        }
        for (var selection : java.util.Map.of(
                1, List.of("вот толко что", "вот только ч то", "да вот только что", "послдедний", "gjcktlybq", "самая последняя смерть",
                        "я только что утонул", "где я только что умер?"),
                2, List.of("перед последней", "та, что была перед последней", "меня интересует вторая смерть"),
                3, List.of("третий по счёту", "я про третью гибель", "две смерти назад")).entrySet()) {
            for (String phrase : selection.getValue()) {
                String command = CompanionLocalCommands.route(phrase, "Олег", choices);
                String expected = "companion work offer_death_guide " + selection.getKey() + " "
                        + CompanionPlayerDeaths.key(choices.get(selection.getKey() - 1));
                h.assertTrue(expected.equals(command), phrase + " => " + command);
            }
        }
        var twoAgo = CompanionLocalCommands.action(CompanionLocalCommands.route("два раза назад", "Олег", choices));
        h.assertTrue("offer_death_guide".equals(twoAgo.type()) && twoAgo.item().equals(CompanionPlayerDeaths.key(first)), "Wrong contextual death two occurrences back");
        h.assertTrue("companion work decline_death_guide 1".equals(CompanionLocalCommands.deathGuideAnswer("Нет, спасибо", "Олег", second)),
                "Refusal should close the offer");
        h.assertTrue(CompanionLocalCommands.deathGuideAnswer("да", "Олег", null) == null
                && CompanionLocalCommands.deathGuideAnswer("да?", "Олег", second) == null
                && CompanionLocalCommands.deathGuideAnswer("да, и выкопай землю", "Олег", second) == null,
                "Started a guide without an explicit answer to an offer");
        for (String phrase : List.of("го", "погнали", "да, погнали", "lf")) {
            String answer = CompanionLocalCommands.deathGuideAnswer(phrase, "Олег", second);
            h.assertTrue(("companion work guide_death 1 " + CompanionPlayerDeaths.key(second)).equals(answer), phrase + " => " + answer);
            h.assertTrue("companion work recall_death 1".equals(CompanionLocalCommands.route(phrase, "Олег", choices)),
                    "An affirmative answer picked a death before the player chose one: " + phrase);
        }
        h.assertTrue(("companion work guide_death 1 " + CompanionPlayerDeaths.key(second)).equals(
                CompanionLocalCommands.deathGuideAnswer("ну чё отведёшь?", "Олег", second)), "An explicit follow-up to the offer was ignored");
        h.assertTrue("companion work guide_death 3".equals(CompanionLocalCommands.route(
                "отведи меня на место, где я умер два раза назад", "Олег")), "Wrong death two occurrences back");
        h.assertTrue("companion work guide_death 1".equals(CompanionLocalCommands.route(
                "олег отведи меня туда где я умер последний разх", "Олег")), "The typo escaped local guidance");
        h.assertTrue("companion work guide_death 1".equals(CompanionLocalCommands.route(
                "слушай, отведи меня на место последней смерти, пожалуйста", "Олег")), "Direct last death request did not start guidance");
        h.succeed();
    }

    /** Game 30.12: «веди к последней смерти» was answered «Не знаю метки «последней смерти»». */
    @GameTest(template = "tall_tree")
    public static void theWayToTheDeathIsAskedInShortWords(GameTestHelper h) {
        var marks = List.of("дача", "ферма");
        for (String phrase : List.of("Олег, веди к последней смерти", "веди меня к моей смерти", "отведи меня к моей последней смерти", "проведи до точки смерти",
                "веди на точку моей гибели", "Олег, отведи меня где я умер", "веди меня где я только что сдох", "Олег, веди к моим вещам", "отведи меня к моему луту",
                "доведи до моих шмоток, пожалуйста")) {
            String route = CompanionLocalCommands.route(phrase, "Олег", marks, true);
            h.assertTrue("companion work guide_death 1".equals(route), phrase + " => " + route);
        }
        String before = CompanionLocalCommands.route("веди к предпоследней смерти", "Олег", marks, true);
        h.assertTrue("companion work guide_death 2".equals(before), "The death before the last => " + before);
        for (String phrase : List.of("не веди к последней смерти", "веди к последней смерти и копай уголь", "веди к смерти дракона", "отведи меня где ты умер",
                "веди к моим вещам в сундуке", "веди к вещам", "веди к моей даче", "веди к твоей смерти", "отведи меня где я умер?  а потом домой")) {
            String route = CompanionLocalCommands.route(phrase, "Олег", marks, true);
            h.assertTrue(route == null || !route.contains("_death"), phrase + " => " + route);
        }
        h.succeed();
    }

    @GameTest(template = "tall_tree")
    public static void deathQuestionsUseOnlyWholeLocalRequests(GameTestHelper h) {
        for (String phrase : new String[]{"Где я умирал?", "Олег, где я погибла?", "а ты помнишь где я сдох",
                "утонул да а где помнишь?", "Олег, помнишь, где я утонула?", "Где я разбилась?", "Где я подох?",
                "олег помнишь где я умер>", "ты не запоминаешь где я умер?:", "Ты записываешь, в каком месте я погиб?"}) {
            String route = CompanionLocalCommands.route(phrase, "Олег");
            h.assertTrue(route != null && CompanionLocalCommands.action(route).type().equals("recall_death")
                    && !CompanionLocalCommands.cancelsPlans(route), phrase);
        }
        for (String phrase : new String[]{"Где ты умирал?", "Я помню, где я умирал.", "Где я умирал и где дом?",
                "Не веди меня к месту смерти", "Отведи меня к месту смерти, потом возвращайся",
                "Где я умер, только не веди туда", "Отведи меня на 2", "Помнишь, где ты сдох?",
                "Ты утонул, да? А где помнишь?", "Где я чуть не утонул?", "Да, а где помнишь?",
                "Помнишь, где я сдох, и где наш дом?", "предпоследний", "два раза назад", "го", "погнали", "вот только что"}) {
            var route = CompanionLocalCommands.route(phrase, "Олег");
            h.assertTrue(route == null || !route.contains("_death"), phrase);
        }
        for (String phrase : new String[]{"так где я умер последний раз веди туда",
                "Олег, где я последний раз погибла? Веди меня туда.", "Проводи меня туда, где я умер",
                "Помнишь, где я сдох? Веди туда."}) {
            String route = CompanionLocalCommands.route(phrase, "Олег");
            h.assertTrue("companion work guide_death 1".equals(route), phrase + " => " + route);
        }
        for (String phrase : new String[]{"Где я последний раз умер?", "Где я в прошлый раз подох?",
                "Олег а где я подох послдний раз помнишь?"}) {
            String route = CompanionLocalCommands.route(phrase, "Олег");
            h.assertTrue("companion work offer_death_guide 1".equals(route) && !CompanionLocalCommands.cancelsPlans(route), phrase + " => " + route);
        }
        var shown = List.of(GlobalPos.of(Level.NETHER, BlockPos.ZERO), GlobalPos.of(Level.OVERWORLD, BlockPos.ZERO));
        for (String phrase : new String[]{"отведи меня на 2", "Олег, отведи меня на точку два", "Проведи к точке № 2"}) {
            var action = CompanionLocalCommands.action(CompanionLocalCommands.route(phrase, "Олег", shown));
            h.assertTrue(action.type().equals("guide_death") && action.count() == 2
                    && action.item().equals(CompanionPlayerDeaths.key(shown.getLast())), phrase);
        }
        for (String phrase : new String[]{"Отведи меня на -2", "Отведи меня на 2, потом добудь дерево"}) {
            var route = CompanionLocalCommands.route(phrase, "Олег", shown);
            h.assertTrue(route == null || !route.contains("_death"), phrase);
        }
        h.assertTrue("companion work guide_death 2".equals(CompanionLocalCommands.route("Олег, проведи меня к месту смерти № 2", "Олег")),
                "Explicit death point command changed");
        String possessive = "Отведи меня на место моей последней смерти";
        String route = CompanionLocalCommands.route(possessive, "Олег", List.of("место моей последней смерти"), true);
        h.assertTrue("companion work guide_death 1".equals(route), possessive + " => " + route);
        h.succeed();
    }

    @GameTest(template = "tall_tree")
    public static void modelFallbackUsesOnlySavedDeathIndices(GameTestHelper h) {
        var nativeReply = JsonParser.parseString("""
                {"tool_calls":[{"function":{"name":"queue_companion_plan","arguments":{"steps":[{"action":"guide_death","count":3}]}}}]}
                """).getAsJsonObject();
        var guide = CompanionPlanCodec.decode(nativeReply).actions().getFirst();
        h.assertTrue(guide.type().equals("guide_death") && guide.count() == 3 && guide.item().isEmpty(), "Invalid native guide step");
        var fallback = new JsonObject();
        fallback.addProperty("content", "{\"reply\":\"У меня пустой журнал\",\"steps\":[{\"action\":\"recall_death\"}]}");
        var recall = CompanionPlanCodec.decode(fallback);
        h.assertTrue(recall.actions().getFirst().type().equals("recall_death") && recall.text().isEmpty(),
                "Model text took precedence over the saved death history");
        for (String phrase : List.of("ты где сам", "ты се стоишь то", "ты че расстроился дорогой", "ну че ты застрял на этой точке")) {
            var unrelated = CompanionPlanRequirements.apply(phrase, recall);
            h.assertTrue(unrelated.actions().isEmpty() && !unrelated.text().isBlank(), "Model reopened death history after: " + phrase);
        }
        h.assertTrue(CompanionPlanRequirements.apply("олежа, ты помнишь где я умер то", recall).actions().equals(recall.actions()),
                "A conversational death question lost the ability to recall saved positions");
        for (String json : List.of(
                "[{\"action\":\"guide_death\",\"item\":\"last_death\"}]",
                "[{\"action\":\"guide_death\",\"count\":11}]",
                "[{\"action\":\"recall_death\",\"count\":2}]",
                "[{\"action\":\"guide_death\",\"x\":100}]",
                "[{\"action\":\"guide_death\"},{\"action\":\"come\"}]")) {
            boolean rejected = false;
            try { CompanionPlanCodec.parsePlan(JsonParser.parseString(json)); }
            catch (IllegalStateException expected) { rejected = true; }
            h.assertTrue(rejected, "Unsafe death-place plan was accepted: " + json);
        }
        h.succeed();
    }

    private static void dieAt(GameTestHelper h, ServerPlayer player, GlobalPos place) {
        NeoForge.EVENT_BUS.post(new LivingDeathEvent(player, h.getLevel().damageSources().generic()));
        player.setLastDeathLocation(Optional.of(place));
        CompanionPlayerDeaths.recordDeath(player);
    }

    private static CompanionActionResult ask(ServerPlayer player, String phrase) {
        return ask(player, phrase, List.of());
    }

    private static CompanionActionResult ask(ServerPlayer player, String phrase, List<GlobalPos> shown) {
        var route = CompanionLocalCommands.route(phrase, "Олег", shown);
        if (route == null) throw new IllegalStateException("No local command for: " + phrase);
        var action = CompanionLocalCommands.action(route);
        return CompanionEvents.executeAction(player, action.type(), action.item(), action.count());
    }
}
