package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.CompanionActivityOfferSession;
import dev.aicompanion.CompanionActivityOfferSession.Answer;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.entity.CompanionAgenda;
import dev.aicompanion.entity.CompanionBreathBet;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/** The bet «who stays under water longer» (#105, SPOR1): the dive is timed by server ticks from the bank. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionBreathBetTests {
    private static final int FLOOR = 5;

    private record Scene(GameTestHelper h, CompanionEntity c, ServerPlayer player) {
        CompanionBreathBet bet() { return c.breathBet(); }
        void at(int x, int y, int z) {
            var pos = h.absolutePos(new BlockPos(x, y, z));
            player.teleportTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
        }
        /** Head under in the two deep pool, or back on the bank. */
        void dive() { at(15, FLOOR - 1, 16); }
        void surface() { at(12, FLOOR + 1, 16); }
        String said() { return c.autonomyLine(); }
    }

    private static Scene scene(GameTestHelper h) {
        for (int x = 1; x < 31; x++) for (int z = 1; z < 31; z++) for (int y = FLOOR - 2; y <= FLOOR; y++)
            h.setBlock(new BlockPos(x, y, z), Blocks.STONE);
        for (int x = 14; x <= 17; x++) for (int z = 15; z <= 17; z++) for (int y = FLOOR - 1; y <= FLOOR; y++)
            h.setBlock(new BlockPos(x, y, z), Blocks.WATER);
        var c = h.spawn(AICompanionMod.COMPANION.get(), 10, FLOOR + 1, 16);
        var player = h.makeMockServerPlayerInLevel();
        // The mock player is creative, which never drowns: a bet of his would count as aided.
        player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        c.setOwnerId(player.getUUID());
        player.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        var scene = new Scene(h, c, player);
        scene.surface();
        return scene;
    }

    private static void start(Scene scene) {
        var reply = scene.bet().request(scene.player());
        scene.h().assertTrue(reply.success() && scene.bet().active(), "Bet refused: " + reply.message());
    }

    /** 200 ticks under: said as 10 seconds, the first record; a shorter dive keeps it, a longer one beats it. */
    @GameTest(template = "tall_tree", timeoutTicks = 900)
    public static void theDiveIsTimedAndTheRecordKept(GameTestHelper h) {
        var s = scene(h);
        h.startSequence()
                .thenExecuteAfter(10, () -> { start(s); s.dive(); })
                .thenExecuteAfter(200, s::surface)
                .thenExecuteAfter(2, () -> {
                    h.assertTrue(!s.bet().active() && s.bet().ended().equals("surfaced"), "Not closed: " + s.bet().ended());
                    h.assertTrue(CompanionBreathBet.record(s.player()) == 10, "Record " + CompanionBreathBet.record(s.player()) + ": " + s.said());
                    h.assertTrue(s.said().contains("10 секунд") && s.said().contains("Первый"), "Said: " + s.said());
                    start(s); s.dive();
                })
                .thenExecuteAfter(80, s::surface)
                .thenExecuteAfter(2, () -> {
                    h.assertTrue(CompanionBreathBet.record(s.player()) == 10 && s.said().contains("4 секунды")
                            && s.said().contains("не дотянул"), "Shorter dive: " + s.said());
                    start(s); s.dive();
                })
                .thenExecuteAfter(260, s::surface)
                .thenExecuteAfter(2, () -> h.assertTrue(CompanionBreathBet.record(s.player()) == 13 && s.said().contains("Новый рекорд"),
                        "Longer dive: " + s.said()))
                .thenSucceed();
    }

    @GameTest(template = "tall_tree", timeoutTicks = 1400)
    public static void noDiveTakesTheBetOff(GameTestHelper h) {
        var s = scene(h);
        h.runAfterDelay(10, () -> start(s));
        h.succeedWhen(() -> h.assertTrue(s.bet().ended().equals("no_dive") && !s.bet().active()
                && CompanionBreathBet.record(s.player()) == 0, "Still waiting: " + s.bet().ended()));
    }

    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void aStopAndANewOrderCloseTheBet(GameTestHelper h) {
        var s = scene(h);
        h.startSequence()
                .thenExecuteAfter(10, () -> { start(s); s.dive(); })
                .thenExecuteAfter(30, () -> {
                    CompanionEvents.executeAction(s.player(), "stop", "", 1);
                    h.assertTrue(!s.bet().active() && s.bet().ended().equals("player_order"), "Stop left it: " + s.bet().ended());
                    s.surface(); start(s);
                    CompanionEvents.executeAction(s.player(), "follow", "", 1);
                    h.assertTrue(!s.bet().active(), "A new order left the bet on");
                    h.assertTrue(CompanionBreathBet.record(s.player()) == 0, "A dropped bet set a record");
                })
                .thenSucceed();
    }

    /** Switched off he says so and nothing starts; switching off ends a running one. */
    @GameTest(template = "tall_tree", timeoutTicks = 200)
    public static void switchedOffThereIsNoBet(GameTestHelper h) {
        var s = scene(h);
        h.runAfterDelay(10, () -> {
            start(s);
            s.bet().setEnabled(false);
            h.assertTrue(!s.bet().active(), "Switching off left the bet on");
            var reply = s.bet().request(s.player());
            h.assertTrue(!s.bet().active() && reply.message().contains("выключены"), "Said: " + reply.message());
            h.succeed();
        });
    }

    /** A splash under three seconds is no dive: the bet goes on. */
    @GameTest(template = "tall_tree", timeoutTicks = 200)
    public static void aShortHopDoesNotCloseTheBet(GameTestHelper h) {
        var s = scene(h);
        h.startSequence()
                .thenExecuteAfter(10, () -> { start(s); s.dive(); })
                .thenExecuteAfter(40, s::surface)
                .thenExecuteAfter(2, () -> h.assertTrue(s.bet().active() && s.bet().divedTicks() == 0
                        && CompanionBreathBet.record(s.player()) == 0, "A hop closed it: " + s.bet().ended()))
                .thenSucceed();
    }

    /** The air runs out by itself: he shouts while some is left, again after three seconds, and no milestone goes over it. */
    @GameTest(template = "tall_tree", timeoutTicks = 500)
    public static void theShoutComesBeforeTheAirIsOut(GameTestHelper h) {
        var s = scene(h);
        boolean[] under = {false};
        int[] serial = {0}, airAtShout = {Integer.MIN_VALUE}, shouts = {0};
        h.onEachTick(() -> {
            // The mock player is not ticked by a connection: his own base tick takes the air, as in the game.
            if (under[0]) s.player().baseTick();
            if (s.c().autonomyLineSerial() == serial[0]) return;
            serial[0] = s.c().autonomyLineSerial();
            if (!under[0]) return;
            if (s.said().matches("(?iu).*(всплывай|наверх|выныривай).*")) {
                if (shouts[0]++ == 0) airAtShout[0] = s.player().getAirSupply();
            } else h.assertTrue(shouts[0] == 0, "A line over the shout: " + s.said());
        });
        h.startSequence()
                .thenExecuteAfter(10, () -> { start(s); s.dive(); under[0] = true; })
                .thenExecuteAfter(340, () -> {
                    under[0] = false;
                    h.assertTrue(airAtShout[0] > 0 && airAtShout[0] <= 40, "First shout at air " + airAtShout[0]);
                    h.assertTrue(shouts[0] == 2, "Shouts: " + shouts[0]);
                })
                .thenSucceed();
    }

    /** A turtle shell, Respiration and a bubble column: the time is said, no record is written. */
    @GameTest(template = "tall_tree", timeoutTicks = 900)
    public static void aidsSetNoRecord(GameTestHelper h) {
        var s = scene(h);
        var enchanted = new ItemStack(Items.IRON_HELMET);
        enchanted.enchant(h.getLevel().registryAccess().holderOrThrow(net.minecraft.world.item.enchantment.Enchantments.RESPIRATION), 3);
        h.startSequence()
                .thenExecuteAfter(10, () -> {
                    s.player().setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.TURTLE_HELMET));
                    start(s); s.dive();
                })
                .thenExecuteAfter(100, s::surface)
                .thenExecuteAfter(2, () -> {
                    h.assertTrue(CompanionBreathBet.record(s.player()) == 0 && s.said().contains("панцирь")
                            && s.said().contains("5 секунд"), "Shell: " + s.said());
                    s.player().setItemSlot(EquipmentSlot.HEAD, enchanted);
                    start(s); s.dive();
                })
                .thenExecuteAfter(100, s::surface)
                .thenExecuteAfter(2, () -> {
                    h.assertTrue(CompanionBreathBet.record(s.player()) == 0 && s.said().contains("зачарован"), "Respiration: " + s.said());
                    s.player().setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
                    h.setBlock(new BlockPos(15, FLOOR - 2, 16), Blocks.SOUL_SAND);
                })
                .thenExecuteAfter(60, () -> { start(s); s.dive(); })
                .thenExecuteAfter(100, s::surface)
                .thenExecuteAfter(2, () -> h.assertTrue(CompanionBreathBet.record(s.player()) == 0 && s.said().contains("пузырьков"),
                        "Bubbles: " + s.said()))
                .thenSucceed();
    }

    /** A long goal at work forbids the bet; one that begins during it takes it off aloud, with the time counted. */
    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void aGoalForbidsAndEndsTheBetAloud(GameTestHelper h) {
        var s = scene(h);
        h.startSequence()
                .thenExecuteAfter(10, () -> { start(s); s.dive(); })
                .thenExecuteAfter(100, () -> CompanionAgenda.accept(s.player(), s.c(), "defeat_ender_dragon", 0))
                .thenExecuteAfter(2, () -> {
                    h.assertTrue(s.bet().ended().equals("work") && s.said().contains("дело зовёт") && s.said().contains("секунд"),
                            "Silent: " + s.bet().ended() + " " + s.said());
                    s.surface();
                    var reply = s.bet().request(s.player());
                    h.assertTrue(!s.bet().active() && reply.message().contains("занят"), "Bet over a goal: " + reply.message());
                    CompanionAgenda.cancel(s.player(), s.c());
                })
                .thenSucceed();
    }

    /** The /companion orders take the bet off too. */
    @GameTest(template = "tall_tree", timeoutTicks = 200)
    public static void companionCommandsCloseTheBet(GameTestHelper h) {
        var s = scene(h);
        h.runAfterDelay(10, () -> {
            var server = h.getLevel().getServer();
            for (String command : List.of("follow", "stay", "guard", "unguard", "summon")) {
                s.surface();
                start(s);
                server.getCommands().performPrefixedCommand(s.player().createCommandSourceStack(), "companion " + command);
                h.assertTrue(!s.bet().active(), "/companion " + command + " left the bet on");
            }
            h.succeed();
        });
    }

    /** Any consent forgets an offer left without a reply; two such in a row end them; the interval is the setting's. */
    @GameTest(template = "empty")
    public static void anyConsentCountsAlikeAndTheIntervalIsKept(GameTestHelper h) {
        for (int minutes : List.of(5, 30)) for (var reply : List.of("давай", "погнали", "спорим")) {
            var offer = new CompanionActivityOfferSession();
            long step = minutes * 1200L;
            offer.due(0, minutes);
            h.assertTrue(!offer.due(step - 1, minutes) && offer.due(step, minutes), "Not every " + minutes + " minutes");
            offer.offered(step); // left without a reply
            h.assertTrue(offer.due(2 * step, minutes), "Silent after one offer left without a reply");
            offer.offered(2 * step);
            h.assertTrue(CompanionBreathBet.answer(offer, reply, 2 * step + 1) == Answer.AGREED, "Missed consent: " + reply);
            h.assertTrue(offer.due(3 * step, minutes), "No offer after «" + reply + "»");
            offer.offered(3 * step); // left without a reply
            h.assertTrue(offer.due(4 * step, minutes), "«" + reply + "» did not forget the offer before it");
            offer.offered(4 * step); // the second in a row
            h.assertTrue(!offer.due(5 * step, minutes) && !offer.due(50 * step, minutes), "Offers go on after two without a reply");
        }
        h.succeed();
    }

    /** The phrases, and «давай» only for an offer that is open: it takes no other question's answer. */
    @GameTest(template = "empty")
    public static void thePhrasesAndOneShotConsent(GameTestHelper h) {
        for (String words : List.of("спорим, кто дольше под водой?", "Олег, давай спор под водой", "давай на спор, кто дольше под водой",
                "поспорим кто из нас дольше продержится под водой, Олег", "кто дольше просидит под водой", "засеки, сколько я продержусь под водой", "кто дольше продержится под водой, спорим?",
                "спорим, кто под водой дольше", "спорим, я дольше тебя продержусь под водой", "спорим, кто дольше под водой, я или ты",
                "спорим, кто дольше задержит дыхание", "засеки, сколько секунд я продержусь под водой"))
            h.assertTrue("companion underwater_bet".equals(CompanionLocalCommands.route(words, "Олег")),
                    "Missed: " + words + " -> " + CompanionLocalCommands.route(words, "Олег"));
        for (String words : List.of("не будем спорить под водой", "мы вчера спорили, кто дольше под водой", "копай под водой", "давай",
                "давай под воду за глиной", "сколько я продержусь", "кто дольше живёт под водой"))
            h.assertTrue(!"companion underwater_bet".equals(CompanionLocalCommands.route(words, "Олег")), "Became a bet: " + words);
        h.assertTrue(!CompanionLocalCommands.cancelsPlans("companion underwater_bet"), "A bet cancelled the orders");
        var offer = new CompanionActivityOfferSession();
        h.assertTrue(CompanionBreathBet.answer(offer, "давай", 100) == Answer.UNRELATED, "Consent without an offer");
        offer.due(0, 30);
        for (var reply : List.of("давай", "спорим", "да", "погнали", "го", "поехали", "а давай", "давай спор", "да спорим",
                "ок спорим", "да, давай спорим", "не слабо")) {
            offer.offered(100);
            h.assertTrue(CompanionBreathBet.answer(offer, reply, 101) == Answer.AGREED, "Missed consent: " + reply);
            h.assertTrue(CompanionBreathBet.answer(offer, "давай", 102) == Answer.UNRELATED, "Reused consent");
        }
        for (var reply : List.of("слабо", "сходи", "давай принеси")) {
            offer.offered(100);
            h.assertTrue(CompanionBreathBet.answer(offer, reply, 101) == Answer.UNRELATED, "Became consent: " + reply);
        }
        offer.offered(100);
        h.assertTrue(CompanionBreathBet.answer(offer, "нет", 101) == Answer.REFUSED, "Refusal ignored");
        offer.offered(100);
        offer.cancel();
        h.assertTrue(CompanionBreathBet.answer(offer, "давай", 101) == Answer.UNRELATED, "«давай» to a later question started the bet");
        h.assertTrue(CompanionBreathBet.seconds(1).equals("1 секунду") && CompanionBreathBet.seconds(22).equals("22 секунды")
                && CompanionBreathBet.seconds(11).equals("11 секунд") && CompanionBreathBet.seconds(25).equals("25 секунд"), "Declension");
        h.succeed();
    }
}
