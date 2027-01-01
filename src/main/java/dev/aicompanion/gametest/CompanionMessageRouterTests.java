package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionMessageRouter;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** The local message priority table: each rule claims first, and only an unclaimed line returns false for the model. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionMessageRouterTests {
    @GameTest(template = "empty")
    public static void earlyRulesClaimBeforeTheActionIsRead(GameTestHelper h) {
        var stock = new Fake();
        stock.claims.add("stock");
        stock.claims.add("clarify");
        h.assertTrue(CompanionMessageRouter.handle("всё", "t", "again", 5, stock), "A stock answer is not handled");
        h.assertTrue(stock.events.equals(List.of("stock:true", "playerSaid:null", "clarify:true")),
                "A stock answer reached an early rule: " + stock.events);
        var craft = new Fake();
        craft.claims.add("craft");
        craft.claims.add("activity");
        h.assertTrue(CompanionMessageRouter.handle("крафт", "t", "again", 5, craft) && craft.events.equals(List.of("stock:false", "craft:true")),
                "The craft reply did not claim first: " + craft.events);
        var activity = new Fake();
        activity.claims.add("activity");
        activity.claims.add("sample");
        h.assertTrue(CompanionMessageRouter.handle("давай", "t", "again", 5, activity)
                        && activity.events.equals(List.of("stock:false", "craft:false", "activity:true")),
                "The activity answer did not claim second: " + activity.events);
        var sample = new Fake();
        sample.claims.add("sample");
        sample.action = "companion come";
        h.assertTrue(CompanionMessageRouter.handle("принеси таких же", "t", "again", 5, sample)
                        && sample.events.equals(List.of("stock:false", "craft:false", "activity:false", "sample:true")),
                "The sample order did not claim third: " + sample.events);
        var stockAnswer = new Fake();
        stockAnswer.claims.add("stock");
        stockAnswer.action = "companion come";
        stockAnswer.claims.add("pickup");
        h.assertTrue(CompanionMessageRouter.handle("всё", "t", "again", 5, stockAnswer)
                        && stockAnswer.lastAction == null && !stockAnswer.events.contains("action"),
                "A stock answer was parsed as an order: " + stockAnswer.events);
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void everyLocalRuleClaimsInOrderBeforeTheNextOne(GameTestHelper h) {
        String[] order = {"clarify", "name", "dream", "clock", "memory", "abilities", "fact", "whereGoing", "goOn",
                "clarifyPlace", "placeForget"};
        for (int at = 0; at < order.length; at++) {
            var port = new Fake();
            for (int later = at; later < order.length; later++) port.claims.add(order[later]);
            h.assertTrue(CompanionMessageRouter.handle("фраза", "trace-" + at, "again", 42, port),
                    order[at] + " did not claim");
            h.assertTrue(port.lastTrace.equals("trace-" + at), order[at] + " got another trace");
            if (order[at].equals("name")) {
                h.assertTrue(port.events.getLast().equals("replyWithName:trace-" + at), "Name question did not reply");
            } else {
                h.assertTrue(port.events.getLast().equals(order[at] + ":true"), order[at] + " was not the last claim: " + port.events);
            }
            if (at + 1 < order.length) {
                String next = order[at + 1] + ":";
                h.assertTrue(port.events.stream().noneMatch(event -> event.startsWith(next)),
                        order[at] + " did not stop before " + order[at + 1] + ": " + port.events);
            }
            if (order[at].equals("goOn")) h.assertTrue(port.lastRecording == 42, "Recording time was not passed to the go-on rule");
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void anUnclaimedLineLeavesTheOrderToTheGameAndReturnsFalseForTheModel(GameTestHelper h) {
        var port = new Fake();
        port.connected = true;
        h.assertTrue(!CompanionMessageRouter.handle("непонятное", "trace-x", "again", 9, port), "A free line was claimed");
        h.assertTrue(port.lastPlayerSaid != null && port.lastAction == null, "The free line was kept in the memory flow with an order");
        h.assertTrue(port.events.contains("pickup:false") && port.events.contains("hush:false"),
                "The pickup and fight-hush checks did not run: " + port.events);
        h.assertTrue(port.lastLocalOrder == null, "An unclaimed line was run as an order");
        h.assertTrue(!CompanionMessageRouter.handle("тишина", "trace-y", "again", 9, port) && port.lastLocalOrder == null,
                "A second line without claims was handled");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void anActionRunsThroughGhostRefusalThenTheLocalOrder(GameTestHelper h) {
        var ghost = new Fake();
        ghost.action = "companion come";
        ghost.connected = true;
        ghost.claims.add("ghost");
        ghost.claims.add("refused");
        h.assertTrue(CompanionMessageRouter.handle("иди сюда", "t", null, 0, ghost) && ghost.events.getLast().equals("ghost:true"),
                "The ghost offer was not asked first: " + ghost.events);
        h.assertTrue(ghost.lastLocalOrder == null && ghost.events.stream().noneMatch(event -> event.startsWith("refused")),
                "A ghost order went further");

        var refused = new Fake();
        refused.action = "companion come";
        refused.connected = true;
        refused.claims.add("refused");
        h.assertTrue(CompanionMessageRouter.handle("иди сюда", "t", null, 7, refused)
                        && refused.events.getLast().equals("refused:true") && refused.lastRecording == 7,
                "The away refusal was not asked: " + refused.events);
        h.assertTrue(refused.lastLocalOrder == null, "A refused order ran locally");

        var local = new Fake();
        local.action = "companion come";
        local.connected = true;
        h.assertTrue(CompanionMessageRouter.handle("иди сюда", "t", null, 0, local)
                        && "companion come".equals(local.lastLocalOrder),
                "The local order was not passed on: " + local.events);
        h.assertTrue(local.events.stream().noneMatch(event -> event.startsWith("pickup") || event.startsWith("hush")),
                "A local order fell through to the model checks");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void withoutAConnectionTheOrderIsNotRunLocallyAndTheModelChecksContinue(GameTestHelper h) {
        var port = new Fake();
        port.action = "companion come";
        port.connected = false;
        h.assertTrue(!CompanionMessageRouter.handle("иди сюда", "t", null, 0, port), "An unclaimed line was handled");
        h.assertTrue(port.lastLocalOrder == null && port.events.stream().noneMatch(event -> event.startsWith("ghost")),
                "An order ran without a connection: " + port.events);
        var pickup = new Fake();
        pickup.claims.add("pickup");
        h.assertTrue(CompanionMessageRouter.handle("подбери курицу", "t", null, 0, pickup) && pickup.events.getLast().equals("pickup:true"),
                "The pickup-by-meaning rule did not claim");
        var hush = new Fake();
        hush.claims.add("hush");
        h.assertTrue(CompanionMessageRouter.handle("привет", "t", null, 0, hush) && hush.events.getLast().equals("hush:true"),
                "The fight hush did not claim last");
        h.succeed();
    }

    private static final class Fake implements CompanionMessageRouter.Port {
        final List<String> events = new ArrayList<>();
        final Set<String> claims = new HashSet<>();
        boolean connected;
        String action, lastAction, lastPlayerSaid, lastTrace, lastLocalOrder;
        long lastRecording;

        private boolean claim(String name) {
            events.add(name + ":" + claims.contains(name));
            return claims.contains(name);
        }

        @Override public boolean stockAnswer(String text) { return claim("stock"); }
        @Override public boolean craftReply() { return claim("craft"); }
        @Override public boolean activityAnswer(String text, String trace) { return claim("activity"); }
        @Override public boolean sampleOrder(String text, String trace, ItemStack sample) { return claim("sample"); }
        @Override public ItemStack sample() { return ItemStack.EMPTY; }
        @Override public String action(String text, String again) { events.add("action"); lastAction = action; return action; }
        @Override public void playerSaid(String text, String order) { lastPlayerSaid = text; lastAction = order; events.add("playerSaid:" + order); }
        @Override public boolean clarifyResources(String text, String trace) { lastTrace = trace; return claim("clarify"); }
        @Override public boolean nameQuestion(String text) { return claim("name"); }
        @Override public void replyWithName(String text, String trace) { lastTrace = trace; events.add("replyWithName:" + trace); }
        @Override public boolean answerDream(String action, String text, String trace) { lastTrace = trace; return claim("dream"); }
        @Override public boolean answerWorldClock(String action, String text, String trace) { lastTrace = trace; return claim("clock"); }
        @Override public boolean answerMemory(String action, String trace) { lastTrace = trace; return claim("memory"); }
        @Override public boolean answerAbilities(String action, String text, String trace) { lastTrace = trace; return claim("abilities"); }
        @Override public boolean answerFact(String action, String text, String trace) { lastTrace = trace; return claim("fact"); }
        @Override public boolean whereGoing(String action, String text, String trace) { lastTrace = trace; return claim("whereGoing"); }
        @Override public boolean goOn(String action, String text, String trace, long recording) {
            lastTrace = trace; lastRecording = recording; return claim("goOn");
        }
        @Override public boolean clarifyPlace(String action, String text, String trace) { lastTrace = trace; return claim("clarifyPlace"); }
        @Override public boolean placeForget(String action, String text, String trace) { lastTrace = trace; return claim("placeForget"); }
        @Override public boolean connected() { return connected; }
        @Override public boolean ghostOffer(String action) { return claim("ghost"); }
        @Override public boolean refusedAway(String text, String action, String trace, long recording) {
            lastRecording = recording; return claim("refused");
        }
        @Override public void localOrder(String action) { lastLocalOrder = action; events.add("localOrder:" + action); }
        @Override public boolean pickupByMeaning(String text, String trace) { return claim("pickup"); }
        @Override public boolean hushInFight(String text, String trace) { return claim("hush"); }
    }
}
