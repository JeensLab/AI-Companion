package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.CompanionActivityOfferSession;
import dev.aicompanion.CompanionActivityOfferSession.Answer;
import dev.aicompanion.client.CompanionDialogue;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionParkLink;
import dev.aicompanion.entity.CompanionActivityOffers;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.entity.CompanionHomeOffer;
import dev.aicompanion.entity.CompanionMarkers;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/** Task 79: at night, far from home, he offers once to see the player home; «проводишь до дома?» leads at once. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionHomeOfferTests {
    private static final int FLOOR = 5;
    private static final long NIGHT = 14_000, NOON = 6_000;

    private record Scene(CompanionEntity companion, ServerPlayer player) { }

    @GameTest(template = "tall_tree", skyAccess = true)
    public static void offeredOnceANightWithTheWayAndTheDistance(GameTestHelper h) {
        var scene = scene(h, 10, 8);
        home(h, scene, 108, 16);
        h.runAfterDelay(5, () -> {
            h.assertTrue(at(h, NOON, () -> pick(scene)) == null, "Offered by day");
            var offer = at(h, NIGHT, () -> pick(scene));
            h.assertTrue(offer != null, "Not offered at night far from home");
            h.assertTrue(offer.question().contains("Проводить") && offer.question().contains("на восток")
                    && offer.question().contains("100 блоков"), "Question: " + offer.question());
            h.assertTrue(at(h, NIGHT, () -> pick(scene)) != null, "A look that was never spoken used up the night");
            at(h, NIGHT, () -> { CompanionHomeOffer.asked(scene.player()); return null; });
            h.assertTrue(at(h, NIGHT, () -> pick(scene)) == null, "Offered twice in one night");
            h.assertTrue(at(h, NIGHT + 8_000, () -> pick(scene)) == null, "Offered again before dawn");
            h.assertTrue(at(h, NIGHT + 24_000, () -> pick(scene)) != null, "Not offered the next night");
            home(h, scene, 8, -134);
            var north = at(h, NIGHT + 24_000, () -> pick(scene));
            h.assertTrue(north != null && north.question().contains("на север,") && north.question().contains("150 блоков"),
                    "North of the player: " + (north == null ? null : north.question()));
            h.succeed();
        });
    }

    @GameTest(template = "tall_tree", skyAccess = true, timeoutTicks = 100)
    public static void notOfferedWhenThereIsNoCallForIt(GameTestHelper h) {
        var scene = scene(h, 10, 8);
        var player = scene.player();
        var c = scene.companion();
        h.runAfterDelay(5, () -> {
            no(h, scene, "no home known");
            home(h, scene, 40, 16);
            no(h, scene, "home close");
            home(h, scene, 1308, 16);
            no(h, scene, "home farther than one walk promises");
            // The player stands at x=8 in the middle of a block, as the marker is measured: the distance is a whole number.
            home(h, scene, 8 + 63, 16);
            no(h, scene, "63 blocks from home");
            home(h, scene, 8 + 64, 16);
            no(h, scene, "64 blocks from home, not farther");
            home(h, scene, 8 + 65, 16);
            yes(h, scene, "65 blocks from home");
            home(h, scene, 8 + 1200, 16);
            yes(h, scene, "1200 blocks from home");
            home(h, scene, 8 + 1201, 16);
            no(h, scene, "1201 blocks from home");
            home(h, scene, 108, 16);
            yes(h, scene, "plain night");

            CompanionActivityOffers.setEnabled(player, false);
            no(h, scene, "offers switched off");
            CompanionActivityOffers.setEnabled(player, true);

            var roof = new BlockPos(8, FLOOR + 5, 16);
            h.setBlock(roof, Blocks.STONE);
            no(h, scene, "under a roof or underground");
            h.setBlock(roof, Blocks.AIR);
            yes(h, scene, "back under the sky");

            player.startSleeping(player.blockPosition());
            no(h, scene, "asleep");
            player.stopSleeping();

            var zombie = h.spawn(EntityType.ZOMBIE, 28, FLOOR + 1, 28);
            zombie.setNoAi(true);
            player.setLastHurtMob(zombie);
            no(h, scene, "in a fight");
            zombie.discard();
            player.setLastHurtMob(null);

            var boat = h.spawn(EntityType.BOAT, 8, FLOOR + 1, 16);
            player.startRiding(boat, true);
            no(h, scene, "in a boat");
            player.stopRiding();
            boat.discard();
            player.teleportTo(h.absolutePos(new BlockPos(8, FLOOR + 1, 16)).getX() + .5,
                    h.absolutePos(new BlockPos(8, FLOOR + 1, 16)).getY(), h.absolutePos(new BlockPos(8, FLOOR + 1, 16)).getZ() + .5);
            yes(h, scene, "back on foot");

            player.getInventory().setItem(20, new ItemStack(Items.RED_BED));
            no(h, scene, "a bed in the bag");
            player.getInventory().setItem(20, ItemStack.EMPTY);
            var bed = new BlockPos(12, FLOOR + 1, 18);
            h.setBlock(bed, Blocks.RED_BED);
            no(h, scene, "a bed beside");
            h.setBlock(bed, Blocks.AIR);
            yes(h, scene, "the bed is gone");

            h.assertTrue(c.goToPlace("дом").success(), "No errand to be busy with");
            no(h, scene, "he has an order");
            c.setFollowing(true);
            yes(h, scene, "free again");

            var block = new BlockPos(9, FLOOR + 1, 18);
            h.setBlock(block, Blocks.DIRT);
            player.gameMode.destroyBlock(h.absolutePos(block));
            no(h, scene, "the player is digging or building");
            h.succeed();
        });
    }

    @GameTest(template = "empty")
    public static void theShortAnswerBelongsToTheWalkOfferOnly(GameTestHelper h) {
        var session = new CompanionActivityOfferSession();
        for (String yes : new String[]{"да", "Пошли", "давай", "веди", "Да, веди", "ну пошли", "пошли домой", "Веди меня домой", "домой", "давай домой"}) {
            session.offered(100);
            h.assertTrue(session.answer(yes, 101, true) == Answer.AGREED, "Missed consent: " + yes);
            h.assertTrue(session.answer("да", 102, true) == Answer.UNRELATED, "Consent reused: " + yes);
        }
        for (String no : new String[]{"нет", "не надо", "Не веди"}) {
            session.offered(103);
            h.assertTrue(session.answer(no, 104, true) != Answer.AGREED, "A no became a walk: " + no);
        }
        session.offered(105);
        h.assertTrue(session.answer("веди", 106, false) == Answer.UNRELATED, "«веди» agreed to an errand that is no walk");
        for (String other : new String[]{"пошли рыбачить", "веди к даче", "пошли?", "а где мы?", "да ладно, пошли", "не хочу домой"}) {
            session.offered(107);
            h.assertTrue(session.answer(other, 108, true) == Answer.UNRELATED, "Became consent: " + other);
            h.assertTrue(session.answer("да", 109, true) == Answer.UNRELATED, "Offer survived other speech: " + other);
        }
        session.offered(110);
        h.assertTrue(session.answer("да", 110 + CompanionActivityOfferSession.ANSWER_TICKS, true) == Answer.UNRELATED, "Offer did not expire");
        session.offered(111);
        session.cancel();
        h.assertTrue(session.answer("да", 112, true) == Answer.UNRELATED, "Superseded offer answered");
        h.succeed();
    }

    @GameTest(template = "tall_tree", skyAccess = true, timeoutTicks = 200)
    public static void yesBeginsTheWalkHomeThroughTheQueue(GameTestHelper h) {
        var scene = scene(h, 10, 8);
        home(h, scene, 108, 16);
        h.runAfterDelay(5, () -> {
            var offer = at(h, NIGHT, () -> pick(scene));
            h.assertTrue(offer != null, "Not offered");
            var run = queue(h, scene).submitActivity(offer, "gametest-home-offer", () -> false);
            double from = scene.companion().getX();
            h.succeedWhen(() -> {
                var c = scene.companion();
                h.assertTrue(c.workPhase().startsWith("PLACE") && c.getX() > from + 2,
                        "No walk home: " + c.workPhase() + " " + (run.isDone() ? run.join() : ""));
                h.assertFalse(c.isProtecting(), "A guard order on the way home: he would run after every monster in sight");
                c.discard();
            });
        });
    }

    @GameTest(template = "empty")
    public static void askingToBeSeenHomeIsALocalOrder(GameTestHelper h) {
        for (String phrase : List.of("проводишь до дома?", "отведи домой", "отведи меня домой", "проводи домой", "веди домой",
                "проведи меня до дома", "Олег, проводишь меня домой?", "можешь проводить меня до дома?", "пойдём домой", "пошли домой, Олег")) {
            String routed = CompanionLocalCommands.route(phrase, "Олег", List.of("дача"), true);
            h.assertTrue("companion place lead дом".equals(routed), "«" + phrase + "»: " + routed);
        }
        h.assertTrue("companion place lead дом".equals(CompanionLocalCommands.route("отведи домой", "Олег", List.of(), false)),
                "Markers off lost the walk home");
        for (String phrase : List.of("домой", "иди домой", "вернись домой"))
            h.assertTrue("companion place go дом".equals(CompanionLocalCommands.route(phrase, "Олег", List.of(), true)),
                    "«" + phrase + "» is his own walk: " + CompanionLocalCommands.route(phrase, "Олег", List.of(), true));
        h.assertTrue("companion place lead дом у реки".equals(CompanionLocalCommands.route("проводи до дома у реки", "Олег", List.of("дом у реки"), true)),
                "A marker with a like name: " + CompanionLocalCommands.route("проводи до дома у реки", "Олег", List.of("дом у реки"), true));
        for (String phrase : List.of("не веди домой", "отведи домой и добудь дерево", "проводи меня до дачи"))
            h.assertFalse("companion place lead дом".equals(CompanionLocalCommands.route(phrase, "Олег", List.of("дача"), true)),
                    "Led home on: " + phrase);
        h.succeed();
    }

    /** By day, by the local route and the queue: he waits for a player left behind, goes on when the player catches up. */
    @GameTest(template = "tall_tree", skyAccess = true, timeoutTicks = 400)
    public static void leadingHomeHeWaitsForThePlayer(GameTestHelper h) {
        var scene = scene(h, 24, 3);
        home(h, scene, 124, 16);
        var c = scene.companion();
        double[] from = {0};
        h.runAfterDelay(5, () -> {
            from[0] = c.getX();
            String command = CompanionLocalCommands.route("проводишь до дома?", "Олег", List.of("дом"), true);
            h.assertTrue(CompanionDialogue.acknowledge(CompanionLocalCommands.actions(command)).contains("Не отставай"), "No word of leading");
            queue(h, scene).submit(CompanionLocalCommands.actions(command), "gametest-home-lead", () -> false);
        });
        h.runAfterDelay(100, () -> {
            h.assertTrue(c.workPhase().startsWith("PLACE"), "Not on the way: " + c.workPhase() + " " + c.getLastTaskResult());
            h.assertTrue(c.getX() - from[0] < 2, "He left the player behind: " + (c.getX() - from[0]));
            scene.player().teleportTo(c.getX() - 2, c.getY(), c.getZ());
            h.succeedWhen(() -> {
                h.assertTrue(c.getX() - from[0] > 3, "He does not go on: " + c.workPhase() + " " + c.getLastTaskResult());
                c.discard();
            });
        });
    }

    /** A player who ran past the home is not one who fell behind: he walks on to it. */
    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void thePlayerPastTheHomeIsNotWaitedFor(GameTestHelper h) {
        var scene = scene(h, 3, 4);
        home(h, scene, 16, 16);
        var c = scene.companion();
        lead(h, scene);
        h.runAfterDelay(15, () -> {
            h.assertTrue(c.workPhase().startsWith("PLACE"), "Not on the way: " + c.workPhase());
            stand(h, scene, 29, 16);
        });
        h.succeedWhen(() -> {
            arrived(h, c);
            c.discard();
        });
    }

    /** A monster on the way is fought, the walk goes on after it, and at home the guard of the walk ends. */
    @GameTest(template = "tall_tree", timeoutTicks = 900)
    public static void onTheWayHomeHeFightsAndGoesOn(GameTestHelper h) {
        var scene = scene(h, 6, 5);
        home(h, scene, 26, 16);
        var c = scene.companion();
        var player = scene.player();
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.DIAMOND_SWORD));
        var zombie = new net.minecraft.world.entity.monster.Zombie[1];
        h.runAfterDelay(5, () -> {
            queue(h, scene).submit(CompanionLocalCommands.actions("companion place lead дом"), "gametest-home-fight", () -> false);
            zombie[0] = h.spawn(EntityType.ZOMBIE, 14, FLOOR + 1, 17);
            zombie[0].setTarget(c);
        });
        h.onEachTick(() -> {
            // The player walks behind him, as the one he sees home.
            if (c.getX() - player.getX() > 3) player.teleportTo(c.getX() - 2, player.getY(), c.getZ());
        });
        h.succeedWhen(() -> {
            h.assertTrue(zombie[0] != null && !zombie[0].isAlive(), "The monster on the way lives");
            h.assertTrue(c.getLastTaskResult().contains("Пришёл к метке «дом»") && !c.isProtecting(),
                    "Not home: " + c.workPhase() + " " + c.getLastTaskResult());
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 900)
    public static void aDistantMonsterThatDoesNotCareIsPassedBy(GameTestHelper h) {
        var scene = armed(h, 4, 3, 26);
        var c = scene.companion();
        var zombie = still(h, 14, FLOOR + 1, 28);
        var chased = new boolean[1];
        lead(h, scene);
        h.onEachTick(() -> {
            along(scene);
            chased[0] |= c.getTarget() == zombie || c.getZ() - h.absolutePos(new BlockPos(0, 0, 20)).getZ() > 0;
            h.assertFalse(chased[0], "He left the way for a monster far off: " + c.position());
        });
        h.succeedWhen(() -> {
            h.assertTrue(zombie.isAlive(), "He went and killed it");
            arrived(h, c);
        });
    }

    /** It strikes (to him) from a pillar no blade reaches: after a while he walks on. */
    @GameTest(template = "tall_tree", timeoutTicks = 1000)
    public static void anAttackerOutOfReachDoesNotHoldTheWalk(GameTestHelper h) {
        var scene = armed(h, 6, 5, 28);
        var c = scene.companion();
        outOfReach(h, scene);
        h.onEachTick(() -> along(scene));
        h.succeedWhen(() -> arrived(h, c));
    }

    /** The one he left on its pillar comes down and strikes the player: he fights it, still on the way. */
    @GameTest(template = "tall_tree", timeoutTicks = 1200)
    public static void aFoeLeftAloneThatStrikesThePlayerIsFought(GameTestHelper h) {
        var scene = armed(h, 6, 5, 28);
        var c = scene.companion();
        var player = scene.player();
        var zombie = outOfReach(h, scene);
        var down = new boolean[1];
        var onTheWay = new boolean[1];
        h.onEachTick(() -> {
            along(scene);
            if (!down[0] && h.getTick() > 6 && !c.canAttack(zombie)) {
                down[0] = true;
                zombie.removeAllEffects();
                // On the side away from the pillar: inside it he would see no foe, and it would choke.
                zombie.teleportTo(player.getX(), player.getY(), player.getZ() + (player.getZ() < h.absolutePos(new BlockPos(12, FLOOR, 20)).getZ() + .5 ? -1 : 1));
                player.setLastHurtByMob(zombie);
            }
            onTheWay[0] |= down[0] && !zombie.isAlive() && c.hasActiveWorkOrder();
        });
        h.succeedWhen(() -> {
            h.assertTrue(down[0], "He never left the one out of reach");
            h.assertTrue(onTheWay[0] && zombie.getLastHurtByMob() == c, "He did not fight the one who came down on the way");
            arrived(h, c);
        });
    }

    /** Left for half a minute, not for the whole walk: the player stays behind, so that the walk is still on when the time is out. */
    @GameTest(template = "tall_tree", timeoutTicks = 1400)
    public static void aFoeLeftAloneIsAFoeAgainAfterAWhile(GameTestHelper h) {
        var scene = armed(h, 6, 5, 28);
        var c = scene.companion();
        var zombie = outOfReach(h, scene);
        var leftAt = new long[]{-1};
        h.onEachTick(() -> {
            if (leftAt[0] < 0 && h.getTick() > 6 && !c.canAttack(zombie)) leftAt[0] = h.getTick();
        });
        h.succeedWhen(() -> {
            h.assertTrue(leftAt[0] >= 0 && h.getTick() > leftAt[0] + 20 * 30, "The half minute is not out");
            h.assertTrue(c.hasActiveWorkOrder() && c.canAttack(zombie), "Still left alone: " + c.workPhase() + " " + c.getLastTaskResult());
        });
    }

    /** A zombie on a pillar no blade reaches strikes (to him) on the way home. */
    private static net.minecraft.world.entity.monster.Zombie outOfReach(GameTestHelper h, Scene scene) {
        for (int y = 1; y <= 3; y++) h.setBlock(new BlockPos(12, FLOOR + y, 20), Blocks.STONE);
        var zombie = still(h, 12, FLOOR + 4, 20);
        // Three high: he sees it from right below. A jump may still get a blow in, and that one must do nothing.
        zombie.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.DAMAGE_RESISTANCE, -1, 4));
        lead(h, scene);
        h.runAfterDelay(6, () -> {
            zombie.setTarget(scene.companion());
            scene.companion().setLastHurtByMob(zombie);
        });
        return zombie;
    }

    /** The player is struck by one ten blocks off the way: he goes for it, then on home. */
    @GameTest(template = "tall_tree", timeoutTicks = 900)
    public static void anAttackOnThePlayerIsAnsweredAndTheWalkGoesOn(GameTestHelper h) {
        var scene = armed(h, 6, 5, 28);
        var c = scene.companion();
        var zombie = still(h, 12, FLOOR + 1, 26);
        lead(h, scene);
        h.runAfterDelay(8, () -> scene.player().setLastHurtByMob(zombie));
        h.onEachTick(() -> along(scene));
        h.succeedWhen(() -> {
            h.assertTrue(!zombie.isAlive() && zombie.getLastHurtByMob() == c, "He did not kill the one who struck the player");
            arrived(h, c);
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 1700)
    public static void aPlayerWhoDoesNotComeIsGivenUpAfterAMinute(GameTestHelper h) {
        var scene = scene(h, 22, 21);
        home(h, scene, 124, 16);
        var c = scene.companion();
        lead(h, scene);
        h.runAfterDelay(10, () -> stand(h, scene, 1, 16));
        h.runAfterDelay(1100, () -> h.assertTrue(c.workPhase().startsWith("PLACE"), "Gave up before the minute: " + c.getLastTaskResult()));
        h.runAfterDelay(1150, () -> h.succeedWhen(() -> h.assertTrue(c.getLastTaskResult().contains("Ты отстал"), "Still: " + c.workPhase() + " " + c.getLastTaskResult())));
    }

    /** 25 blocks apart when asked: he comes to the player first and leads from there. */
    @GameTest(template = "tall_tree", timeoutTicks = 900)
    public static void askedFromAfarHeComesToThePlayerFirst(GameTestHelper h) {
        var scene = scene(h, 28, 3);
        home(h, scene, 124, 16);
        var c = scene.companion();
        var player = scene.player();
        double start = player.getX();
        var met = new boolean[1];
        lead(h, scene);
        h.onEachTick(() -> {
            met[0] |= c.distanceTo(player) <= 9;
            if (met[0]) along(scene);
        });
        h.succeedWhen(() -> {
            h.assertTrue(met[0] && c.getX() > start + 12, "Not led: met " + met[0] + " " + c.workPhase() + " " + c.getLastTaskResult());
            c.discard();
        });
    }

    /** A home in the Nether with a lit portal known: he can be sent there, but the question would name a side and a distance of the other world. */
    @GameTest(template = "tall_tree", skyAccess = true, timeoutTicks = 100)
    public static void notOfferedToAHomeBehindAPortal(GameTestHelper h) {
        var scene = scene(h, 10, 8);
        var gate = h.absolutePos(new BlockPos(20, FLOOR + 1, 24));
        h.getLevel().setBlock(gate, Blocks.NETHER_PORTAL.defaultBlockState(), 18);
        scene.companion().rememberPlaced(gate);
        CompanionMarkers.get(h.getLevel().getServer()).add(scene.player().getUUID(), "дом", net.minecraft.world.level.Level.NETHER,
                h.absolutePos(new BlockPos(108, FLOOR + 1, 16)), h.getLevel().getGameTime());
        h.runAfterDelay(5, () -> {
            no(h, scene, "home in the Nether");
            h.succeed();
        });
    }

    /** «Веди к даче» with a marker that is no home: he comes to the player first, says nothing of a home, and waits for one left behind. */
    @GameTest(template = "tall_tree", timeoutTicks = 900)
    public static void ledToAMarkerHeComesForThePlayerAndWaits(GameTestHelper h) {
        var scene = scene(h, 28, 3);
        CompanionMarkers.get(h.getLevel().getServer()).add(scene.player().getUUID(), "дача", h.getLevel().dimension(),
                h.absolutePos(new BlockPos(124, FLOOR + 1, 16)), h.getLevel().getGameTime());
        var c = scene.companion();
        var player = scene.player();
        String command = CompanionLocalCommands.route("веди к даче", "Олег", List.of("дача"), true);
        h.assertTrue("companion place lead дача".equals(command), "«веди к даче»: " + command);
        h.runAfterDelay(5, () -> queue(h, scene).submit(CompanionLocalCommands.actions(command), "gametest-led-marker", () -> false));
        boolean[] said = {false};
        h.onEachTick(() -> said[0] |= c.getLastTaskResult().contains("потом поведу"));
        long[] met = {-1};
        h.succeedWhen(() -> {
            if (met[0] < 0 && c.distanceTo(player) <= 9) met[0] = h.getTick();
            h.assertTrue(met[0] >= 0 && h.getTick() - met[0] > 200, "Not come to the player yet, or not long enough with him");
            h.assertTrue(said[0], "Nothing said on the way to the player");
            h.assertTrue(c.workPhase().startsWith("PLACE") && c.distanceTo(player) < 20, "He left the player behind: " + c.distanceTo(player) + " " + c.workPhase() + " " + c.getLastTaskResult());
            c.discard();
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 100)
    public static void askedFromTooFarHeSaysSo(GameTestHelper h) {
        var scene = scene(h, 28, 3);
        home(h, scene, 124, 16);
        var c = scene.companion();
        h.runAfterDelay(5, () -> {
            scene.player().teleportTo(c.getX() - 200, c.getY(), c.getZ());
            queue(h, scene).submit(CompanionLocalCommands.actions("companion place lead дом"), "gametest-home-far", () -> false);
            h.succeedWhen(() -> h.assertTrue(c.getLastTaskResult().contains("слишком далеко"), "Said: " + c.workPhase() + " " + c.getLastTaskResult()));
        });
    }

    /** «Стой» and «стоп» in the middle leave him as they leave an ordinary walk home: no guard, the walk over. */
    @GameTest(template = "tall_tree", timeoutTicks = 200)
    public static void stopAndStayEndTheWalkWithNothingLeftOn(GameTestHelper h) {
        var first = scene(h, 8, 7);
        home(h, first, 124, 16);
        var c = first.companion();
        lead(h, first);
        h.runAfterDelay(30, () -> {
            CompanionEvents.executeAction(first.player(), "wait", "", 1);
            h.assertTrue(!c.isWorking() && !c.isProtecting() && !c.isFollowing(), "«Стой»: " + c.workPhase() + " guard " + c.isProtecting() + " follow " + c.isFollowing());
            h.assertTrue(c.goToPlace("дом").success(), "No ordinary walk");
            CompanionEvents.executeAction(first.player(), "stop", "", 1);
            boolean following = c.isFollowing();
            c.setFollowing(true);
            queue(h, first).submit(CompanionLocalCommands.actions("companion place lead дом"), "gametest-home-again", () -> false);
            h.runAfterDelay(30, () -> {
                h.assertTrue(c.workPhase().startsWith("PLACE"), "Not on the way again: " + c.workPhase());
                CompanionEvents.executeAction(first.player(), "stop", "", 1);
                h.assertTrue(!c.isWorking() && !c.isProtecting() && c.isFollowing() == following,
                        "«Стоп»: " + c.workPhase() + " guard " + c.isProtecting() + " follow " + c.isFollowing());
                c.discard();
                h.succeed();
            });
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 200)
    public static void thePlayersDeathEndsTheWalk(GameTestHelper h) {
        walkEndsWhen(h, scene -> scene.player().setHealth(0));
    }

    @GameTest(template = "tall_tree", timeoutTicks = 200)
    public static void thePlayerGoneToAnotherDimensionEndsTheWalk(GameTestHelper h) {
        walkEndsWhen(h, scene -> scene.player().teleportTo(h.getLevel().getServer().getLevel(net.minecraft.world.level.Level.NETHER), 0.5, 90, 0.5, 0, 0));
    }

    private static void walkEndsWhen(GameTestHelper h, java.util.function.Consumer<Scene> what) {
        var scene = scene(h, 8, 7);
        home(h, scene, 124, 16);
        var c = scene.companion();
        lead(h, scene);
        h.runAfterDelay(30, () -> {
            h.assertTrue(c.workPhase().startsWith("PLACE"), "Not on the way: " + c.workPhase());
            what.accept(scene);
            h.succeedWhen(() -> {
                h.assertTrue(!c.isWorking() && !c.isProtecting(), "Still: " + c.workPhase() + " " + c.getLastTaskResult());
                c.discard();
            });
        });
    }

    @GameTest(template = "empty")
    public static void homeByItsOtherNamesAndOrdersStayApart(GameTestHelper h) {
        h.assertTrue("companion place lead дом".equals(CompanionLocalCommands.route("проводи домой", "Олег", List.of("Дом"), true)),
                "A marker typed «Дом»: " + CompanionLocalCommands.route("проводи домой", "Олег", List.of("Дом"), true));
        h.assertTrue("companion place lead дом".equals(CompanionLocalCommands.route("проведи меня до дома", "Олег", List.of("Дом"), true)),
                "«проведи меня до дома» with «Дом»: " + CompanionLocalCommands.route("проведи меня до дома", "Олег", List.of("Дом"), true));
        h.assertTrue("companion work store_items 1 resources home".equals(CompanionLocalCommands.route("отнеси домой", "Олег", List.of(), true)),
                "«отнеси домой»: " + CompanionLocalCommands.route("отнеси домой", "Олег", List.of(), true));
        h.assertTrue("companion place go дом".equals(CompanionLocalCommands.route("иди домой", "Олег", List.of(), true)), "«иди домой»");
        h.assertTrue("companion place lead дом".equals(CompanionLocalCommands.route("проводи домой", "Олег", List.of(), true)), "«проводи домой»");
        // A voice phrase that names home is an order whatever question was open when it began; only a bare answer goes stale.
        for (String phrase : new String[]{"пошли домой", "веди домой", "домой", "давай домой", "проводи до дома"})
            h.assertFalse(CompanionActivityOfferSession.staleVoiceReply(1, 2, phrase), "Thrown away: " + phrase);
        for (String answer : new String[]{"да", "пошли", "веди", "нет"})
            h.assertTrue(CompanionActivityOfferSession.staleVoiceReply(1, 2, answer), "A late answer kept: " + answer);
        h.succeed();
    }

    private static Scene armed(GameTestHelper h, int companionX, int playerX, int homeX) {
        var scene = scene(h, companionX, playerX);
        home(h, scene, homeX, 16);
        scene.companion().setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.DIAMOND_SWORD));
        return scene;
    }

    private static net.minecraft.world.entity.monster.Zombie still(GameTestHelper h, int x, int y, int z) {
        var zombie = h.spawn(EntityType.ZOMBIE, x, y, z);
        zombie.setNoAi(true);
        zombie.setBaby(false);
        // The test world may be at noon: a helmet, or the sun does the fighting.
        zombie.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        return zombie;
    }

    private static void lead(GameTestHelper h, Scene scene) {
        h.runAfterDelay(5, () -> queue(h, scene).submit(CompanionLocalCommands.actions("companion place lead дом"), "gametest-home-walk", () -> false));
    }

    /** The player walks behind him, as the one he sees home. */
    private static void along(Scene scene) {
        var c = scene.companion();
        var player = scene.player();
        if (c.getX() - player.getX() > 3) player.teleportTo(c.getX() - 2, player.getY(), c.getZ());
    }

    private static void stand(GameTestHelper h, Scene scene, int x, int z) {
        var at = h.absolutePos(new BlockPos(x, FLOOR + 1, z));
        scene.player().teleportTo(at.getX() + .5, at.getY(), at.getZ() + .5);
    }

    private static void arrived(GameTestHelper h, CompanionEntity c) {
        h.assertTrue(c.getLastTaskResult().contains("Пришёл к метке «дом»") && !c.isProtecting(),
                "Not home: " + c.workPhase() + " " + c.blockPosition() + " " + c.getLastTaskResult());
    }

    private static Scene scene(GameTestHelper h, int companionX, int playerX) {
        for (int x = 1; x < 31; x++) for (int z = 1; z < 31; z++) h.setBlock(new BlockPos(x, FLOOR, z), Blocks.GRASS_BLOCK);
        var companion = h.spawn(AICompanionMod.COMPANION.get(), companionX, FLOOR + 1, 16);
        var player = h.makeMockServerPlayerInLevel();
        var stand = h.absolutePos(new BlockPos(playerX, FLOOR + 1, 16));
        player.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        companion.setOwnerId(player.getUUID());
        player.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        return new Scene(companion, player);
    }

    private static void home(GameTestHelper h, Scene scene, int x, int z) {
        CompanionMarkers.get(h.getLevel().getServer()).add(scene.player().getUUID(), "дом", h.getLevel().dimension(),
                h.absolutePos(new BlockPos(x, FLOOR + 1, z)), h.getLevel().getGameTime());
    }

    private static CompanionActivityOffers.Offer pick(Scene scene) {
        return CompanionHomeOffer.choose(scene.player(), scene.companion().getUUID());
    }

    private static void no(GameTestHelper h, Scene scene, String why) {
        h.assertTrue(at(h, NIGHT, () -> pick(scene)) == null, "Offered: " + why);
    }

    private static void yes(GameTestHelper h, Scene scene, String why) {
        h.assertTrue(at(h, NIGHT, () -> pick(scene)) != null, "Not offered: " + why);
    }

    /** The world's clock is shared with the tests beside this one: set and put back within one tick. */
    private static <T> T at(GameTestHelper h, long time, java.util.function.Supplier<T> check) {
        var level = h.getLevel();
        long was = level.getDayTime();
        level.setDayTime(time);
        try {
            return check.get();
        } finally {
            level.setDayTime(was);
        }
    }

    private static CompanionParkLink queue(GameTestHelper h, Scene scene) {
        var link = new CompanionParkLink();
        link.bind(h.getLevel().getServer(), scene.player().getUUID());
        return link;
    }
}
