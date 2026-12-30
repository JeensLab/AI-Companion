package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionGestureCommands;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.entity.CompanionGestures.Kind;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.Map;

/** What he shows at the player's word: the wave, the bow, the dance, the jumps and sitting down (entity/CompanionGestures). */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionGestureTests {
    @GameTest(template = "empty")
    public static void onlyAWholeAskIsAGesture(GameTestHelper h) {
        var asked = Map.of(
                Kind.WAVE, new String[]{"Олег, помаши рукой", "помаши зрителям", "помаши зрителям ручкой", "махни рукой чату!", "ну помаши", "Помаши всем, Олег"},
                Kind.BOW, new String[]{"Олег, поклонись", "поклонись зрителям", "сделай поклон", "отвесь поклон публике"},
                Kind.DANCE, new String[]{"Олег, станцуй", "потанцуй со мной", "давай танцевать", "станцуй для зрителей", "спляши-ка", "танцуй, пожалуйста", "станцуй что-нибудь"},
                Kind.JUMP, new String[]{"Олег, прыгни", "попрыгай", "подпрыгни пару раз", "прыгай от радости"},
                Kind.SIT, new String[]{"Олег, сядь", "садись", "присядь рядом", "посиди со мной", "сядь на землю", "сядь, пожалуйста", "посиди отдохни"},
                Kind.NONE, new String[]{"Олег, встань", "встань на ноги", "поднимись с земли", "хватит сидеть"});
        asked.forEach((kind, phrases) -> {
            for (String phrase : phrases) h.assertTrue((CompanionGestureCommands.PREFIX + kind).equals(CompanionLocalCommands.route(phrase, "Олег")),
                    phrase + " -> " + CompanionLocalCommands.route(phrase, "Олег"));
            h.assertTrue(!CompanionLocalCommands.cancelsPlans(CompanionGestureCommands.PREFIX + kind), kind + " drops the player's plans");
        });
        for (String phrase : new String[]{"садись в лодку", "сядь на лошадь", "сядь у костра и сыграй", "не садись", "не танцуй", "прыгни в воду", "прыгни с горы", "помаши мечом",
                "ты умеешь танцевать?", "встань здесь", "встань у двери", "поднимись ко мне", "поднимись на гору", "сядь и жди", "станцуй и принеси дров", "помаши, когда увидишь дракона", "поднимись",
                "почему ты сел", "махни топором", "хватит прыгать", "прыгни через яму"}) {
            String route = CompanionLocalCommands.route(phrase, "Олег");
            h.assertTrue(route == null || !route.startsWith(CompanionGestureCommands.PREFIX), "Taken for a gesture: " + phrase + " -> " + route);
        }
        var boat = CompanionGestureCommands.playerInBoat;
        CompanionGestureCommands.playerInBoat = () -> true;
        try {
            String fromTheBoat = CompanionLocalCommands.route("садись", "Олег");
            h.assertTrue(fromTheBoat == null || !fromTheBoat.startsWith(CompanionGestureCommands.PREFIX), "\"Sit down\" from a boat is the ground: " + fromTheBoat);
        } finally { CompanionGestureCommands.playerInBoat = boat; }
        h.succeed();
    }

    /** «Жесты по просьбе» off: the phrase goes to the model as before, and he does not boast of the gestures. */
    @GameTest(template = "empty")
    public static void theSwitchOffLeavesThePhraseToTheModel(GameTestHelper h) {
        var on = CompanionGestureCommands.on;
        for (boolean enabled : new boolean[]{false, true}) {
            CompanionGestureCommands.on = () -> enabled;
            try {
                for (String phrase : new String[]{"помаши зрителям", "поклонись", "станцуй", "попрыгай", "сядь", "встань"}) {
                    String route = CompanionLocalCommands.route(phrase, "Олег");
                    h.assertTrue(enabled == (route != null && route.startsWith(CompanionGestureCommands.PREFIX)), phrase + " with the switch " + enabled + " -> " + route);
                }
                String can = dev.aicompanion.client.CompanionAbilities.answer("companion abilities 999");
                h.assertTrue(enabled == can.contains("танцую"), "With the switch " + enabled + " he says: " + can);
            } finally { CompanionGestureCommands.on = on; }
        }
        h.succeed();
    }

    /** The dance holds him in place, faces the player and is over by itself. */
    @GameTest(template = "empty", batch = "gesture_dance", timeoutTicks = 400)
    public static void theDanceIsOnTheSpotAndEndsByItself(GameTestHelper h) {
        CompanionNewYearTests.ground(h);
        CompanionEntity c = CompanionNewYearTests.spawn(h);
        Vec3[] from = {null};
        h.runAfterDelay(20, () -> { c.gestures().ask(CompanionNewYearTests.owner(h, c), Kind.DANCE); from[0] = c.position(); });
        h.runAfterDelay(200, () -> {
            h.assertTrue(c.gestures().kind() == Kind.DANCE, "The dance broke off: " + c.gestures().kind());
            h.assertTrue(c.position().distanceTo(from[0]) < .3, "He wandered off dancing: " + c.position().distanceTo(from[0]));
        });
        h.runAfterDelay(275, () -> { h.assertTrue(c.gestures().kind() == Kind.NONE, "Still dancing at " + c.gestures().age()); h.succeed(); });
    }

    /** He sits though he follows the player, until the player goes away; then he gets up and comes along. */
    @GameTest(template = "empty", batch = "gesture_sit", timeoutTicks = 500)
    public static void heSitsUntilThePlayerLeaves(GameTestHelper h) {
        CompanionNewYearTests.ground(h);
        CompanionEntity c = CompanionNewYearTests.spawn(h);
        c.setFollowing(true);
        Vec3[] seat = {null};
        h.runAfterDelay(20, () -> { c.gestures().ask(CompanionNewYearTests.owner(h, c), Kind.SIT); seat[0] = c.position(); });
        h.runAfterDelay(160, () -> {
            h.assertTrue(c.sitsOnTheGround() && c.position().distanceTo(seat[0]) < .3, "Not in his seat: " + c.gestures().kind() + " " + c.position().distanceTo(seat[0]));
            var away = h.absoluteVec(new Vec3(27.5, 3, 16.5));
            CompanionNewYearTests.owner(h, c).teleportTo(away.x, away.y, away.z);
        });
        h.runAfterDelay(170, () -> h.succeedWhen(() -> h.assertTrue(!c.sitsOnTheGround() && c.distanceTo(CompanionNewYearTests.owner(h, c)) < 7, "He stays behind, " + c.gestures().kind())));
    }

    /** «Встань», any order and «стоп» get him up at once. */
    @GameTest(template = "empty", batch = "gesture_order", timeoutTicks = 200)
    public static void anyOrderGetsHimUp(GameTestHelper h) {
        CompanionNewYearTests.ground(h);
        CompanionEntity c = CompanionNewYearTests.spawn(h);
        var player = CompanionNewYearTests.owner(h, c);
        h.runAfterDelay(20, () -> {
            c.gestures().ask(player, Kind.SIT);
            c.gestures().ask(player, Kind.NONE);
            h.assertTrue(!c.sitsOnTheGround(), "«Встань» left him sitting");
            for (String order : new String[]{"follow", "wait", "stop", "protect"}) {
                c.gestures().ask(player, Kind.SIT);
                h.assertTrue(c.sitsOnTheGround(), "Not sitting before " + order + ": " + c.autonomyLine());
                CompanionEvents.executeAction(player, order, "", 1);
                h.assertTrue(!c.sitsOnTheGround(), order + " left him sitting");
            }
            c.gestures().ask(player, Kind.SIT);
            h.assertTrue(c.sitsOnTheGround(), "Not sitting before the summon: " + c.autonomyLine());
            player.getServer().getCommands().performPrefixedCommand(player.createCommandSourceStack(), "companion summon");
            h.assertTrue(!c.sitsOnTheGround(), "«Олег, тп!» left him sitting");
            h.succeed();
        });
    }

    /** Real jumps, more than one. */
    @GameTest(template = "empty", batch = "gesture_jump", timeoutTicks = 200)
    public static void heReallyJumps(GameTestHelper h) {
        CompanionNewYearTests.ground(h);
        CompanionEntity c = CompanionNewYearTests.spawn(h);
        int[] jumps = {0};
        boolean[] up = {false};
        double floor = h.absolutePos(new BlockPos(0, 3, 0)).getY();
        h.runAfterDelay(20, () -> c.gestures().ask(CompanionNewYearTests.owner(h, c), Kind.JUMP));
        h.onEachTick(() -> {
            boolean now = c.getY() > floor + .9;
            if (now && !up[0]) jumps[0]++;
            up[0] = now;
        });
        h.runAfterDelay(110, () -> { h.assertTrue(jumps[0] >= 2 && jumps[0] <= 5 && c.onGround(), "Jumps: " + jumps[0]); h.succeed(); });
    }

    /** A blow ends the sitting, and with a zombie on him he dances for no one. */
    @GameTest(template = "empty", batch = "gesture_fight", timeoutTicks = 200)
    public static void aFightEndsIt(GameTestHelper h) {
        CompanionNewYearTests.ground(h);
        CompanionEntity c = CompanionNewYearTests.spawn(h);
        var player = CompanionNewYearTests.owner(h, c);
        h.runAfterDelay(20, () -> {
            c.gestures().ask(player, Kind.SIT);
            var zombie = h.spawn(EntityType.ZOMBIE, 11, 3, 16);
            zombie.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, net.minecraft.world.item.Items.IRON_HELMET.getDefaultInstance());
            c.hurt(c.damageSources().mobAttack(zombie), 1);
        });
        h.runAfterDelay(24, () -> {
            h.assertTrue(!c.sitsOnTheGround(), "He sits under the blows");
            c.gestures().ask(player, Kind.DANCE);
            h.assertTrue(c.gestures().kind() == Kind.NONE && c.autonomyLine().contains("драка"), "He dances in a fight: " + c.autonomyLine());
            h.succeed();
        });
    }

    /** At work he refuses to sit down but waves, and the work goes on. */
    @GameTest(template = "empty", batch = "gesture_work", timeoutTicks = 200)
    public static void atWorkHeOnlyWaves(GameTestHelper h) {
        CompanionNewYearTests.ground(h);
        CompanionEntity c = CompanionNewYearTests.spawn(h);
        var player = CompanionNewYearTests.owner(h, c);
        for (int x = 4; x < 9; x++) h.setBlock(new BlockPos(x, 2, 16), net.minecraft.world.level.block.Blocks.DIRT);
        h.runAfterDelay(20, () -> {
            CompanionEvents.executeAction(player, "gather_dirt", "", 4);
            h.assertTrue(c.busyForOrders(), "No work to test by: " + c.getLastTaskResult());
            c.gestures().ask(player, Kind.SIT);
            h.assertTrue(!c.sitsOnTheGround() && c.autonomyLine().contains("занят"), "He left his work to sit: " + c.autonomyLine());
            c.gestures().ask(player, Kind.WAVE);
            h.assertTrue(c.gestures().kind() == Kind.WAVE && c.busyForOrders(), "No wave at work: " + c.gestures().kind());
        });
        h.runAfterDelay(80, () -> { h.assertTrue(c.gestures().kind() == Kind.NONE, "The wave has no end"); h.succeed(); });
    }

    /** «Помаши» to one who sits: he waves from the ground and sits on. */
    @GameTest(template = "empty", batch = "gesture_wave_sitting", timeoutTicks = 200)
    public static void heWavesWithoutGettingUp(GameTestHelper h) {
        CompanionNewYearTests.ground(h);
        CompanionEntity c = CompanionNewYearTests.spawn(h);
        var player = CompanionNewYearTests.owner(h, c);
        h.runAfterDelay(20, () -> { c.gestures().ask(player, Kind.SIT); c.gestures().ask(player, Kind.WAVE); });
        h.runAfterDelay(30, () -> h.assertTrue(c.sitsOnTheGround() && c.gestures().kind() == Kind.WAVE, "Sits " + c.sitsOnTheGround() + ", shows " + c.gestures().kind()));
        h.runAfterDelay(100, () -> { h.assertTrue(c.sitsOnTheGround() && c.gestures().kind() == Kind.NONE, "After the wave: sits " + c.sitsOnTheGround() + ", shows " + c.gestures().kind()); h.succeed(); });
    }

    /** The snowball game gets him up, and so does a player who is gone from this world: he must be free to go after them. */
    @GameTest(template = "empty", batch = "gesture_gone", timeoutTicks = 200)
    public static void theGameAndAGonePlayerGetHimUp(GameTestHelper h) {
        CompanionNewYearTests.ground(h);
        CompanionEntity c = CompanionNewYearTests.spawn(h);
        c.setItem(0, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.SNOWBALL, 16));
        var player = CompanionNewYearTests.owner(h, c);
        h.runAfterDelay(20, () -> {
            c.gestures().ask(player, Kind.SIT);
            c.newYear().snowballs(player);
            h.assertTrue(c.newYear().playing() && !c.sitsOnTheGround(), "He throws sitting: " + c.autonomyLine());
            CompanionEvents.executeAction(player, "stop", "", 1);
            c.gestures().ask(player, Kind.SIT);
            h.assertTrue(c.sitsOnTheGround(), "Not sitting again: " + c.autonomyLine());
            c.setOwnerId(java.util.UUID.randomUUID());
        });
        h.runAfterDelay(25, () -> { h.assertTrue(!c.sitsOnTheGround(), "He sits on with the player gone"); h.succeed(); });
    }

    /** Asked to sit by a lit fire, he does not begin an evening with the guitar he cannot play sitting so. */
    @GameTest(template = "empty", batch = "gesture_fire", timeoutTicks = 900)
    public static void noGuitarEveningWhileHeSits(GameTestHelper h) {
        CompanionNewYearTests.ground(h);
        CompanionEntity c = CompanionNewYearTests.spawn(h);
        h.setBlock(new BlockPos(14, 3, 16), net.minecraft.world.level.block.Blocks.CAMPFIRE);
        h.runAfterDelay(20, () -> c.gestures().ask(CompanionNewYearTests.owner(h, c), Kind.SIT));
        h.runAfterDelay(800, () -> { h.assertTrue(c.gestures().sits() && !c.campfire().active(), "Sits " + c.gestures().sits() + ", evening " + c.campfire().active()); h.succeed(); });
    }

    private CompanionGestureTests() { }
}
