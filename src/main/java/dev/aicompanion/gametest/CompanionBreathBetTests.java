package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.CompanionActivityOfferSession;
import dev.aicompanion.CompanionActivityOfferSession.Answer;
import dev.aicompanion.client.CompanionLocalCommands;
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

    /** 100 ticks under: said as 5 seconds, the first record; a shorter dive keeps it, a longer one beats it. */
    @GameTest(template = "tall_tree", timeoutTicks = 900)
    public static void theDiveIsTimedAndTheRecordKept(GameTestHelper h) {
        var s = scene(h);
        h.startSequence()
                .thenExecuteAfter(10, () -> { start(s); s.dive(); })
                .thenExecuteAfter(100, s::surface)
                .thenExecuteAfter(2, () -> {
                    h.assertTrue(!s.bet().active() && s.bet().ended().equals("surfaced"), "Not closed: " + s.bet().ended());
                    h.assertTrue(CompanionBreathBet.record(s.player()) == 5, "Record " + CompanionBreathBet.record(s.player()) + ": " + s.said());
                    h.assertTrue(s.said().contains("5 секунд") && s.said().contains("Первый"), "Said: " + s.said());
                    start(s); s.dive();
                })
                .thenExecuteAfter(45, s::surface)
                .thenExecuteAfter(2, () -> {
                    h.assertTrue(CompanionBreathBet.record(s.player()) == 5 && s.said().contains("2 секунды")
                            && s.said().contains("не дотянул"), "Shorter dive: " + s.said());
                    start(s); s.dive();
                })
                .thenExecuteAfter(145, s::surface)
                .thenExecuteAfter(2, () -> h.assertTrue(CompanionBreathBet.record(s.player()) == 7 && s.said().contains("Новый рекорд"),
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

    /** Out of air under water: he shouts to come up; a turtle shell or a potion is named and sets no record. */
    @GameTest(template = "tall_tree", timeoutTicks = 500)
    public static void drowningIsShoutedAtAndAidsSetNoRecord(GameTestHelper h) {
        var s = scene(h);
        h.startSequence()
                .thenExecuteAfter(10, () -> { start(s); s.player().setAirSupply(-5); s.dive(); })
                .thenExecuteAfter(62, () -> h.assertTrue(s.said().matches("(?iu).*(всплывай|наверх|выныривай).*"), "No shout: " + s.said()))
                .thenExecute(() -> { s.surface(); })
                .thenExecuteAfter(2, () -> {
                    s.player().setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.TURTLE_HELMET));
                    int before = CompanionBreathBet.record(s.player());
                    s.player().setAirSupply(300);
                    start(s); s.dive();
                    h.runAfterDelay(200, () -> {
                        s.surface();
                        h.runAfterDelay(2, () -> {
                            h.assertTrue(CompanionBreathBet.record(s.player()) == before && s.said().contains("панцирь")
                                    && s.said().contains("10 секунд"), "Aided dive: " + s.said());
                            h.succeed();
                        });
                    });
                });
    }

    /** The phrases, and «давай» only for an offer that is open: it takes no other question's answer. */
    @GameTest(template = "empty")
    public static void thePhrasesAndOneShotConsent(GameTestHelper h) {
        for (String words : List.of("спорим, кто дольше под водой?", "Олег, давай спор под водой", "давай на спор, кто дольше под водой",
                "поспорим кто из нас дольше продержится под водой, Олег", "кто дольше просидит под водой", "засеки, сколько я продержусь под водой"))
            h.assertTrue("companion underwater_bet".equals(CompanionLocalCommands.route(words, "Олег")),
                    "Missed: " + words + " -> " + CompanionLocalCommands.route(words, "Олег"));
        for (String words : List.of("не будем спорить под водой", "мы вчера спорили, кто дольше под водой", "копай под водой", "давай"))
            h.assertTrue(!"companion underwater_bet".equals(CompanionLocalCommands.route(words, "Олег")), "Became a bet: " + words);
        h.assertTrue(!CompanionLocalCommands.cancelsPlans("companion underwater_bet"), "A bet cancelled the orders");
        var offer = new CompanionActivityOfferSession();
        h.assertTrue(CompanionBreathBet.answer(offer, "давай", 100) == Answer.UNRELATED, "Consent without an offer");
        offer.due(0, 30);
        for (var reply : List.of("давай", "спорим", "да")) {
            offer.offered(100);
            h.assertTrue(CompanionBreathBet.answer(offer, reply, 101) == Answer.AGREED, "Missed consent: " + reply);
            h.assertTrue(CompanionBreathBet.answer(offer, "давай", 102) == Answer.UNRELATED, "Reused consent");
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
