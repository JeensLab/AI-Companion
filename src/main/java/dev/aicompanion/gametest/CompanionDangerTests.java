package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.CompanionConversation;
import dev.aicompanion.OpenRouterConfig;
import dev.aicompanion.client.CompanionDangerAnswer;
import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.entity.CompanionActionResult;
import dev.aicompanion.entity.CompanionAgenda;
import dev.aicompanion.entity.CompanionAgendaData;
import dev.aicompanion.entity.CompanionAgendaWaits;
import dev.aicompanion.entity.CompanionDanger;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.entity.CompanionInstantLines.Event;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

/**
 * Fight or not (ticket 44, CompanionDanger): his reserve against the zombies he sees. Reserve with an iron sword and nothing else is 19,
 * in iron armour and with a shield 32.5; a zombie weighs 6, so five of them (30) are too many for the first and not for the second.
 * The zombies stand still (no AI) a couple of blocks off: what he does about them is the whole test.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionDangerTests {
    record Rig(CompanionEntity companion, ServerPlayer player) { }

    @AfterBatch(batch = "danger_agenda") public static void afterAgenda(net.minecraft.server.level.ServerLevel level) { CompanionFixtureCleanup.afterAtomicTests(level); }

    @GameTest(template = "empty", batch = "danger_one", timeoutTicks = 300)
    public static void aLoneZombieAndASwordAreFought(GameTestHelper h) {
        var c = rig(h, true).companion();
        crowd(h, c, 1, 2);
        h.runAfterDelay(5, () -> {
            h.assertTrue(!CompanionDanger.dangerous(c), "One zombie is dangerous to a man with an iron sword: " + java.util.Arrays.toString(CompanionDanger.scales(c)));
            h.assertTrue(CompanionDanger.scales(c)[1] == 6 && CompanionDanger.scales(c)[0] >= 6, "The zombie was not weighed against his reserve: " + java.util.Arrays.toString(CompanionDanger.scales(c)));
            h.succeed();
        });
    }

    @GameTest(template = "empty", batch = "danger_crowd", timeoutTicks = 200)
    public static void aCrowdAgainstAManInNoArmourIsNotFoughtAndHeBacksOffBehindThePlayer(GameTestHelper h) {
        var c = rig(h, true).companion();
        var zombies = crowd(h, c, 5, 2);
        var centre = zombies.get(2).position();
        double[] farthest = {0};
        h.onEachTick(() -> farthest[0] = Math.max(farthest[0], Math.hypot(c.getX() - centre.x, c.getZ() - centre.z)));
        h.runAfterDelay(5, () -> h.assertTrue(CompanionDanger.dangerous(c), "A crowd of five is no danger to a man in no armour: " + java.util.Arrays.toString(CompanionDanger.scales(c))));
        h.runAfterDelay(120, () -> {
            h.assertTrue(!hurt(zombies), "He struck a crowd that outweighs him");
            h.assertTrue(farthest[0] >= 4, "He did not back off from the crowd, farthest " + farthest[0]);
            h.succeed();
        });
    }

    @GameTest(template = "empty", batch = "danger_iron", timeoutTicks = 300)
    public static void theSameCrowdAgainstAManInIronAndAShieldIsFought(GameTestHelper h) {
        var c = rig(h, true).companion();
        iron(c);
        crowd(h, c, 5, 2);
        h.runAfterDelay(5, () -> {
            h.assertTrue(!CompanionDanger.dangerous(c), "The crowd is too much for a man in iron with a shield: " + java.util.Arrays.toString(CompanionDanger.scales(c)));
            h.assertTrue(CompanionDanger.scales(c)[1] == 30 && CompanionDanger.scales(c)[0] >= 30, "The crowd was not weighed against his reserve: " + java.util.Arrays.toString(CompanionDanger.scales(c)));
            h.succeed();
        });
    }

    @GameTest(template = "empty", batch = "danger_order", timeoutTicks = 200)
    public static void anOrderToAttackInDangerIsHeldWithALineAndNothingStarts(GameTestHelper h) {
        var rig = rig(h, true); var c = rig.companion();
        var zombies = crowd(h, c, 5, 2);
        h.runAfterDelay(5, () -> {
            var result = CompanionEvents.executeAction(rig.player(), "hunt_mobs", "", 1);
            h.assertTrue(result.status() == CompanionActionResult.Status.BLOCKED && isDangerLine(result.message()), "Not held with his line: " + result.status() + ", " + result.message());
            h.assertTrue(!c.isWorking(), "The hunt began");
        });
        h.runAfterDelay(100, () -> {
            h.assertTrue(!hurt(zombies) && !c.isWorking(), "He went for them after the order was held");
            h.succeed();
        });
    }

    @GameTest(template = "empty", batch = "danger_repeat", timeoutTicks = 300)
    public static void theSameOrderWithinFiveSecondsIsObeyed(GameTestHelper h) {
        var rig = rig(h, true); var c = rig.companion();
        var zombies = crowd(h, c, 5, 2);
        h.runAfterDelay(5, () -> h.assertTrue(CompanionEvents.executeAction(rig.player(), "hunt_mobs", "", 1).status() == CompanionActionResult.Status.BLOCKED, "The first order was not held"));
        h.runAfterDelay(5 + 60, () -> {
            var again = CompanionEvents.executeAction(rig.player(), "hunt_mobs", "", 1);
            h.assertTrue(again.success(), "The repeat after three seconds was held again: " + again.message());
        });
        h.succeedWhen(() -> h.assertTrue(hurt(zombies), "He did not go for them after the order was repeated"));
    }

    @GameTest(template = "empty", batch = "danger_late", timeoutTicks = 300)
    public static void theSameOrderSixSecondsAfterHisLineIsHeldAgain(GameTestHelper h) {
        var rig = rig(h, true); var c = rig.companion();
        var zombies = crowd(h, c, 5, 2);
        h.runAfterDelay(5, () -> h.assertTrue(CompanionEvents.executeAction(rig.player(), "hunt_mobs", "", 1).status() == CompanionActionResult.Status.BLOCKED, "The first order was not held"));
        h.runAfterDelay(5 + 120, () -> {
            var again = CompanionEvents.executeAction(rig.player(), "hunt_mobs", "", 1);
            h.assertTrue(again.status() == CompanionActionResult.Status.BLOCKED && isDangerLine(again.message()), "No line again six seconds on: " + again.status() + ", " + again.message());
            h.assertTrue(!hurt(zombies) && !c.isWorking(), "He went for them");
            h.succeed();
        });
    }

    @GameTest(template = "empty", batch = "danger_guard", timeoutTicks = 200)
    public static void theGuardOrderIsHeldTheSameWay(GameTestHelper h) {
        var rig = rig(h, true); var c = rig.companion();
        crowd(h, c, 5, 2);
        h.runAfterDelay(5, () -> {
            var result = CompanionEvents.executeAction(rig.player(), "protect", "", 1);
            h.assertTrue(result.status() == CompanionActionResult.Status.BLOCKED && isDangerLine(result.message()), "The guard order was not held: " + result.status() + ", " + result.message());
            h.assertTrue(!c.isProtecting(), "He is guarding after the order was held");
            h.succeed();
        });
    }

    /** The fight he was ordered into ends after ten seconds with no foe in sight; the next crowd is asked about again. */
    @GameTest(template = "empty", batch = "danger_over", timeoutTicks = 500)
    public static void theObeyedOrderEndsWithTheFightAndANewCrowdIsAskedAboutAgain(GameTestHelper h) {
        var rig = rig(h, true); var c = rig.companion();
        var first = crowd(h, c, 5, 2);
        h.runAfterDelay(5, () -> h.assertTrue(CompanionEvents.executeAction(rig.player(), "hunt_mobs", "", 1).status() == CompanionActionResult.Status.BLOCKED, "The first order was not held"));
        h.runAfterDelay(20, () -> h.assertTrue(CompanionEvents.executeAction(rig.player(), "hunt_mobs", "", 1).success(), "The repeat was held"));
        h.runAfterDelay(30, () -> {
            h.assertTrue(!CompanionDanger.dangerous(c), "Still holding back after the order was obeyed");
            first.forEach(Zombie::discard);
            c.stopGatheringForPlayer();
        });
        h.runAfterDelay(30 + 230, () -> crowd(h, c, 5, 2));
        h.runAfterDelay(30 + 240, () -> {
            var result = CompanionEvents.executeAction(rig.player(), "hunt_mobs", "", 1);
            h.assertTrue(result.status() == CompanionActionResult.Status.BLOCKED && isDangerLine(result.message()), "A new crowd after the fight was over got no question: " + result.status() + ", " + result.message());
            h.succeed();
        });
    }

    /** Zombies with AI but no goals: they stand (nothing strikes him), and the footwork, which skips mobs with no AI, sees them as foes. */
    @GameTest(template = "empty", batch = "danger_corner", timeoutTicks = 200)
    public static void withNowhereToStepBackToHeFightsTheCrowd(GameTestHelper h) {
        var rig = rig(h, true); var c = rig.companion();
        // The player is far off, so no spot behind him; a wall on the west, north and south, the crowd on the east. A stone sword: reserve 16, so any three zombies in sight are too many.
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_SWORD));
        rig.player().teleportTo(c.getX() - 15, c.getY(), c.getZ() - 15);
        for (int y = 1; y <= 2; y++) for (int[] cell : new int[][] {{15, 16}, {15, 15}, {15, 17}, {16, 15}, {16, 17}}) h.setBlock(new BlockPos(cell[0], y, cell[1]), Blocks.STONE);
        var zombies = crowd(h, c, 5, 2, Mode.CHASING);
        h.runAfterDelay(5, () -> h.assertTrue(CompanionDanger.scales(c)[0] < CompanionDanger.scales(c)[1] || CompanionDanger.dangerous(c), "No danger in the crowd: " + java.util.Arrays.toString(CompanionDanger.scales(c))));
        // Cornered, he does not hold off any more: the fight is the goals' own (CompanionCombat.leavesAlone), and he strikes.
        h.runAfterDelay(60, () -> h.assertTrue(!CompanionDanger.dangerous(c), "He holds off from a crowd with no step back from it"));
        h.succeedWhen(() -> h.assertTrue(hurt(zombies), "He did not strike from the corner"));
    }

    /**
     * Death in a mine series (d44on, 20261031): after a jump into a pit he «backed off» for two hundred ticks without a step while a zombie on him struck
     * him to death. A pit too deep to climb out of, three zombies in it, the player on the rim (so there is a spot «behind him» and a search that
     * answers with a way that leads nowhere): a back-off that does not move him while he is pressed is a corner, and he fights.
     */
    @GameTest(template = "empty", batch = "danger_pit", timeoutTicks = 300)
    public static void aBackOffThatGoesNowhereUnderBlowsIsACornerAndHeFights(GameTestHelper h) {
        var rig = rig(h, true); var c = rig.companion();
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_SWORD));
        for (int x = 3; x <= 29; x++) for (int z = 3; z <= 29; z++) if (x < 15 || x > 17 || z < 15 || z > 17) for (int y = 1; y <= 3; y++) h.setBlock(new BlockPos(x, y, z), Blocks.STONE);
        rig.player().teleportTo(c.getX() - 5, c.getY() + 3, c.getZ());
        var zombies = crowd(h, c, 3, 1, Mode.CHASING);
        h.runAfterDelay(5, () -> h.assertTrue(CompanionDanger.scales(c)[0] < CompanionDanger.scales(c)[1] || CompanionDanger.dangerous(c), "No danger in the crowd: " + java.util.Arrays.toString(CompanionDanger.scales(c))));
        h.succeedWhen(() -> {
            h.assertTrue(c.isAlive(), "He died in the pit");
            h.assertTrue(hurt(zombies), "He did not strike back from the pit");
            h.assertTrue(!CompanionDanger.dangerous(c), "He holds off in the pit");
        });
    }

    /** The pit's twin on open ground: the same three zombies coming and room to run, and he runs, not fights, while they have not reached him (a blow on him is a fight: CompanionDangerBlowsTests). */
    @GameTest(template = "empty", batch = "danger_run", timeoutTicks = 200)
    public static void withRoomToRunHeDoesNotFightThreeZombiesOnHim(GameTestHelper h) {
        var rig = rig(h, true); var c = rig.companion();
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_SWORD));
        rig.player().teleportTo(c.getX() - 15, c.getY(), c.getZ() - 15);
        var zombies = crowd(h, c, 3, 5, Mode.CHASING);
        h.runAfterDelay(100, () -> {
            h.assertTrue(CompanionDanger.dangerous(c), "He stopped holding off with room to run: " + java.util.Arrays.toString(CompanionDanger.scales(c)));
            h.assertTrue(!hurt(zombies), "He struck the crowd instead of running");
            h.succeed();
        });
    }

    /** The corner's twin on open ground: the same crowd, the same player far off, and he steps back and keeps holding off. */
    @GameTest(template = "empty", batch = "danger_open", timeoutTicks = 200)
    public static void withRoomToStepBackHeDoesNotFightTheSameCrowd(GameTestHelper h) {
        var rig = rig(h, true); var c = rig.companion();
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_SWORD));
        rig.player().teleportTo(c.getX() - 15, c.getY(), c.getZ() - 15);
        var zombies = crowd(h, c, 5, 2, Mode.GOALLESS);
        var centre = zombies.get(2).position();
        h.runAfterDelay(60, () -> {
            h.assertTrue(CompanionDanger.dangerous(c), "He stopped holding off with room to step back: " + java.util.Arrays.toString(CompanionDanger.scales(c)));
            h.assertTrue(Math.hypot(c.getX() - centre.x, c.getZ() - centre.z) > 3.5, "He did not step back");
            h.assertTrue(!hurt(zombies), "He struck the crowd");
            h.succeed();
        });
    }

    @GameTest(template = "empty", batch = "danger_wall", timeoutTicks = 100)
    public static void aCrowdBehindAWallIsNoDanger(GameTestHelper h) {
        var rig = rig(h, true); var c = rig.companion();
        for (int y = 1; y <= 5; y++) for (int z = 4; z <= 28; z++) h.setBlock(new BlockPos(20, y, z), Blocks.STONE);
        var zombies = crowd(h, c, 5, 7);
        h.runAfterDelay(5, () -> {
            h.assertTrue(!CompanionDanger.dangerous(c), "A crowd he cannot see is a danger: " + java.util.Arrays.toString(CompanionDanger.scales(c)));
            var result = CompanionEvents.executeAction(rig.player(), "hunt_mobs", "", 1);
            h.assertTrue(result.status() != CompanionActionResult.Status.BLOCKED, "The order was held for a crowd behind a wall: " + result.message());
            zombies.forEach(Zombie::discard);
            h.succeed();
        });
    }

    @GameTest(template = "empty", batch = "danger_off", timeoutTicks = 300)
    public static void withTheSwitchOffHeFightsAndObeysAsBefore(GameTestHelper h) {
        var rig = rig(h, false); var c = rig.companion();
        h.assertTrue(OpenRouterConfig.DANGER_SENSE.getDefault(), "The switch does not open on");
        var zombies = crowd(h, c, 5, 2);
        h.runAfterDelay(5, () -> {
            h.assertTrue(!CompanionDanger.dangerous(c), "Danger with the switch off");
            var result = CompanionEvents.executeAction(rig.player(), "hunt_mobs", "", 1);
            h.assertTrue(result.success(), "The order was held with the switch off: " + result.message());
        });
        h.succeedWhen(() -> h.assertTrue(hurt(zombies), "He did not fight with the switch off"));
    }

    /** The plan of a model reaches the server seconds after the phrase: the window counts to the moment the player asked (the plan port gives it). */
    @GameTest(template = "empty", batch = "danger_sent", timeoutTicks = 300)
    public static void aRepeatAskedWithinFiveSecondsIsObeyedEvenWhenItsPlanArrivesLate(GameTestHelper h) {
        var rig = rig(h, true); var c = rig.companion();
        crowd(h, c, 5, 2);
        long[] line = {0};
        h.runAfterDelay(5, () -> {
            line[0] = h.getLevel().getGameTime();
            h.assertTrue(CompanionEvents.executeAction(rig.player(), "hunt_mobs", "", 1).status() == CompanionActionResult.Status.BLOCKED, "The first order was not held");
        });
        // It reaches the server eight seconds on, though the player asked three seconds after the line.
        h.runAfterDelay(5 + 160, () -> {
            CompanionDanger.sentAt(line[0] + 60);
            try {
                var again = CompanionEvents.executeAction(rig.player(), "hunt_mobs", "", 1);
                h.assertTrue(again.success(), "The repeat asked in time was held because its plan came late: " + again.message());
            } finally {
                CompanionDanger.sentAt(-1);
            }
            h.succeed();
        });
    }

    @GameTest(template = "empty", batch = "danger_say", timeoutTicks = 200)
    public static void backingOffHeSaysSoOnceInAWhile(GameTestHelper h) {
        var c = rig(h, true).companion();
        crowd(h, c, 5, 2);
        var heard = new ArrayList<String>();
        int[] last = {c.socialSequence()};
        h.onEachTick(() -> {
            int now = c.socialSequence();
            if (now == last[0]) return;
            heard.add(CompanionConversation.stripLine(c.socialObservation()));
            last[0] = now;
        });
        h.runAfterDelay(150, () -> {
            long said = heard.stream().filter(line -> Event.BACK_OFF.lines().contains(line) || Event.DANGER_ARMOUR.lines().contains(line) || Event.DANGER_HEALTH.lines().contains(line)).count();
            h.assertTrue(said == 1, "Not one word as he backs off: " + heard);
            h.succeed();
        });
    }

    /** The bare yes is pure client logic: the held order is kept from the report and asked again by «да» within the window, once. */
    @GameTest(template = "empty")
    public static void aBareYesWithinTheWindowAsksTheHeldOrderAgainOnceAndNothingElseDoes(GameTestHelper h) {
        var report = "План остановлен: " + Event.DANGER.lines().get(0);
        CompanionDangerAnswer.noted(List.of(new PlannedAction("hunt_mobs", 0, 1)), report, 1000);
        h.assertTrue("companion work hunt_mobs 1 resources".equals(CompanionDangerAnswer.confirm("Олег, давай!", 1060, "Олег")), "A yes in three seconds did not ask the order again");
        h.assertTrue(CompanionDangerAnswer.confirm("да", 1061, "Олег") == null, "The yes was taken twice");
        CompanionDangerAnswer.noted(List.of(new PlannedAction("protect", 0, 1)), report, 2000);
        h.assertTrue(CompanionDangerAnswer.confirm("да", 2000 + 200, "Олег") == null, "A yes after the window was taken");
        CompanionDangerAnswer.noted(List.of(new PlannedAction("protect", 0, 1)), report, 3000);
        h.assertTrue(CompanionDangerAnswer.confirm("да ну его", 3010, "Олег") == null, "More than a bare yes was taken");
        h.assertTrue("companion guard".equals(CompanionDangerAnswer.confirm("Ну давай.", 3020, "Олег")), "The guard order was not kept");
        CompanionDangerAnswer.noted(List.of(new PlannedAction("hunt_mobs", 0, 1)), "Готово, всех перебил.", 4000);
        h.assertTrue(CompanionDangerAnswer.confirm("да", 4010, "Олег") == null, "A report with no danger line kept an order");
        h.succeed();
    }

    /** A standing guard stays in force: a crowd comes, he proposes to leave once, says no «Опасно», holds nothing off and fights. */
    @GameTest(template = "empty", batch = "danger_guard_stands", timeoutTicks = 300)
    public static void guardingACrowdHeProposesToLeaveOnceAndKeepsGuarding(GameTestHelper h) {
        var c = rig(h, true).companion();
        // His own talk is off: the proposal is a question to the player, not a remark of his, and is said all the same.
        c.setLifestyle(false, false);
        var zombies = crowd(h, c, 5, 2);
        c.setProtecting(true);
        var heard = new ArrayList<String>();
        int[] last = {c.socialSequence()};
        h.onEachTick(() -> {
            int now = c.socialSequence();
            if (now == last[0]) return;
            heard.add(CompanionConversation.stripLine(c.socialObservation()));
            last[0] = now;
        });
        h.runAfterDelay(200, () -> {
            h.assertTrue(heard.stream().filter(line -> Event.FLEE_ASK.lines().contains(line)).count() == 1, "Not one proposal to leave in the fight: " + heard);
            h.assertTrue(heard.stream().noneMatch(line -> Event.BACK_OFF.lines().contains(line) || isDangerLine(line)), "A back-off or a danger line while guarding: " + heard);
            h.assertTrue(c.isProtecting(), "The guard ended with no word from the player");
            h.assertTrue(!CompanionDanger.dangerous(c), "He held off while guarding");
            h.assertTrue(hurt(zombies), "He did not fight the crowd he guards against");
            h.succeed();
        });
    }

    /** «Стоп» ends an obeyed order: the next crowd is asked about again, not fought for the old order. */
    @GameTest(template = "empty", batch = "danger_stop", timeoutTicks = 300)
    public static void stopAfterAnObeyedOrderEndsTheObeying(GameTestHelper h) {
        var rig = rig(h, true); var c = rig.companion();
        crowd(h, c, 5, 2);
        h.runAfterDelay(5, () -> h.assertTrue(CompanionEvents.executeAction(rig.player(), "hunt_mobs", "", 1).status() == CompanionActionResult.Status.BLOCKED, "The first order was not held"));
        h.runAfterDelay(20, () -> h.assertTrue(CompanionEvents.executeAction(rig.player(), "hunt_mobs", "", 1).success(), "The repeat was held"));
        h.runAfterDelay(40, () -> CompanionEvents.executeAction(rig.player(), "stop", "", 1));
        h.runAfterDelay(50, () -> {
            h.assertTrue(CompanionDanger.dangerous(c), "Still obeying after «стоп»");
            var result = CompanionEvents.executeAction(rig.player(), "hunt_mobs", "", 1);
            h.assertTrue(result.status() == CompanionActionResult.Status.BLOCKED && isDangerLine(result.message()), "The attack order after «стоп» was not held again: " + result.status() + ", " + result.message());
            h.succeed();
        });
    }

    /** The proposal to leave is answered on the client: a yes within the window ends the guard, anything else (a «нет, давай драться») leaves him guarding; the held order's yes is another. */
    @GameTest(template = "empty")
    public static void aYesAfterHisProposalToLeaveEndsTheGuardAndAnythingElseKeepsIt(GameTestHelper h) {
        String said = Event.FLEE_ASK.lines().get(0);
        h.assertTrue(CompanionDangerAnswer.spoken(said, 5000) && !CompanionDangerAnswer.spoken(said, 5000), "The proposal was not seen once");
        // A remark of his after the proposal hides nothing: the window is the proposal's own.
        CompanionDangerAnswer.spoken("Ай! Ты чего творишь!", 5030);
        h.assertTrue("companion flee".equals(CompanionDangerAnswer.confirm("Олег, бежим!", 5060, "Олег")), "A «бежим» in three seconds did not end the guard");
        h.assertTrue(CompanionDangerAnswer.confirm("да", 5061, "Олег") == null, "The yes was taken twice");
        CompanionDangerAnswer.spoken(said, 6000);
        h.assertTrue(CompanionDangerAnswer.confirm("нет, давай драться", 6030, "Олег") == null, "A no was taken for a yes");
        h.assertTrue(CompanionDangerAnswer.confirm("да", 6040, "Олег") == null, "The yes after a no ended the guard");
        CompanionDangerAnswer.spoken(said, 7000);
        h.assertTrue(CompanionDangerAnswer.confirm("да", 7000 + 200, "Олег") == null, "A yes after the window ended the guard");
        CompanionDangerAnswer.spoken(said, 8000);
        h.assertTrue("companion flee".equals(CompanionDangerAnswer.confirm("да", 8020, "Олег")), "A bare yes did not end the guard");
        h.succeed();
    }

    /**
     * With a bow and arrows, a crowd that stands on him (set on him, not moving) is stepped away from, to beyond the bow's range (the foes the
     * bow takes are those at six blocks and more), and shot from there: no stalemate between the blade's reach and the bow's.
     */
    @GameTest(template = "empty", batch = "danger_bow", timeoutTicks = 400)
    public static void withABowInDangerHeStepsOffTheCrowdOnHimAndShootsFromThere(GameTestHelper h) {
        var rig = rig(h, true); var c = rig.companion();
        // The player far off: behind him an arrow is not loosed through him, and the way back is by the foes' middle.
        rig.player().teleportTo(c.getX() - 15, c.getY(), c.getZ() - 15);
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.BOW));
        c.setItem(0, new ItemStack(Items.ARROW, 32));
        var zombies = crowd(h, c, 5, 2.5, Mode.GOALLESS);
        var centre = zombies.get(2).position();
        h.runAfterDelay(5, () -> h.assertTrue(CompanionDanger.scales(c)[0] < CompanionDanger.scales(c)[1] || CompanionDanger.dangerous(c), "No danger in the crowd: " + java.util.Arrays.toString(CompanionDanger.scales(c))));
        // With the player far off nothing sets the crowd on his goals as a guard's target (the owner is out of the guard's range): the target is given.
        h.onEachTick(() -> { if (c.getTarget() == null || !c.getTarget().isAlive()) zombies.stream().filter(Zombie::isAlive).findFirst().ifPresent(c::setTarget); });
        h.succeedWhen(() -> {
            h.assertTrue(shot(zombies) && c.getItem(0).getCount() < 32, "No arrow of his hit the crowd: he stands " + Math.hypot(c.getX() - centre.x, c.getZ() - centre.z) + " from it");
            h.assertTrue(Math.hypot(c.getX() - centre.x, c.getZ() - centre.z) >= 6, "He shot from inside the bow's range");
        });
    }

    /** The main case: zombies running at a man in no armour with an iron sword. He walks back to the player and does not strike, and he keeps what he has. */
    @GameTest(template = "empty", batch = "danger_chase", timeoutTicks = 200)
    public static void zombiesRunningAtAManInNoArmourDoNotMeetHisSword(GameTestHelper h) {
        var rig = rig(h, true); var c = rig.companion();
        var zombies = crowd(h, c, 4, 6, Mode.CHASING);
        double[] start = {c.distanceTo(rig.player())};
        String bag = c.getStoredItemsSummary();
        h.runAfterDelay(45, () -> {
            h.assertTrue(!hurt(zombies), "He struck a crowd that outweighs him");
            h.assertTrue(c.isAlive(), "He died");
            h.assertTrue(c.distanceTo(rig.player()) < start[0] - 1, "He did not go back toward the player: " + start[0] + " -> " + c.distanceTo(rig.player()));
            h.assertTrue(bag.equals(c.getStoredItemsSummary()), "He lost something: " + bag + " -> " + c.getStoredItemsSummary());
            h.succeed();
        });
    }

    /** The player near, a bow, zombies coming at him: not behind the player (an arrow is not loosed through him), but away from the foes, and he shoots before one touches him. */
    @GameTest(template = "empty", batch = "danger_bow_near", timeoutTicks = 300)
    public static void withABowAndThePlayerNearHeShootsZombiesComingAtHimBeforeTheyTouchHim(GameTestHelper h) {
        var rig = rig(h, true); var c = rig.companion();
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.BOW));
        c.setItem(0, new ItemStack(Items.ARROW, 32));
        var zombies = crowd(h, c, 4, 9, Mode.CHASING);
        h.onEachTick(() -> {
            h.assertTrue(shot(zombies) || c.getHealth() >= c.getMaxHealth(), "He was hit before an arrow of his hit a zombie");
            h.assertTrue(rig.player().getHealth() >= rig.player().getMaxHealth(), "An arrow of his hit the player");
        });
        h.succeedWhen(() -> h.assertTrue(shot(zombies) && c.getItem(0).getCount() < 32, "No arrow of his hit a zombie"));
    }

    /** The same, with the crowd on him (standing 2.5 blocks off, set on him): behind the player the line of fire runs through him, so he must step away from the foes and shoot from there. */
    @GameTest(template = "empty", batch = "danger_bow_near_still", timeoutTicks = 300)
    public static void withABowAndThePlayerNearHeStepsAwayFromTheCrowdOnHimAndShoots(GameTestHelper h) {
        var rig = rig(h, true); var c = rig.companion();
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.BOW));
        c.setItem(0, new ItemStack(Items.ARROW, 32));
        var zombies = crowd(h, c, 5, 2.5, Mode.GOALLESS);
        h.onEachTick(() -> h.assertTrue(rig.player().getHealth() >= rig.player().getMaxHealth(), "An arrow of his hit the player"));
        h.succeedWhen(() -> h.assertTrue(shot(zombies) && c.getItem(0).getCount() < 32, "No arrow of his hit the crowd on him, with the player near"));
    }

    /** A goal's mine step that ended in the retreat from a crowd is not run again at once: the goal waits half a minute, a few times, then stops and says why. */
    @GameTest(template = "empty", batch = "danger_agenda", timeoutTicks = 200)
    public static void aMineStepEndedByACrowdIsWaitedOutAndThenTheGoalStops(GameTestHelper h) {
        var r = CompanionDiamondGoalTests.bare(h);
        CompanionDiamondGoalTests.start(h, r, 1);
        var server = h.getLevel().getServer();
        var data = CompanionAgendaData.get(server);
        var goal = CompanionDiamondGoalTests.goal(h, r);
        var mine = goal.book().milestones().stream().filter(m -> m.kind() == dev.aicompanion.entity.CompanionMilestones.Kind.EXPEDITION).findFirst().orElseThrow();
        var crowd = new dev.aicompanion.client.CompanionPlanRunner.Outcome("Прервал вылазку и отступил наверх: врагов слишком много. Отдохнул, здоровье 20.", List.of(), 0, false, List.of());
        var other = new dev.aicompanion.client.CompanionPlanRunner.Outcome("Прервал вылазку и отступил наверх: в пещере слишком опасно.", List.of(), 0, false, List.of());
        h.assertTrue(!CompanionAgendaWaits.forCrowd(data, r.p().getUUID(), goal, mine, r.c(), other, null, false), "Another retreat was taken for a crowd");
        for (int i = 0; i < 6; i++) {
            h.assertTrue(CompanionAgendaWaits.forCrowd(data, r.p().getUUID(), goal, mine, r.c(), crowd, null, false), "A crowd was not waited out, time " + i);
            h.assertTrue(goal.waitUntil() >= h.getLevel().getGameTime() + 20 * 30 - 1 && goal.state() == CompanionAgenda.State.ACTIVE, "The wait did not hold the goal, time " + i + ": " + goal.waitUntil() + " " + goal.state());
        }
        h.assertTrue(CompanionAgendaWaits.forCrowd(data, r.p().getUUID(), goal, mine, r.c(), crowd, null, false) && goal.state() == CompanionAgenda.State.BLOCKED && goal.reason().contains("врагов"), "The goal did not stop after six waits: " + goal.state() + " " + goal.reason());
        h.succeed();
    }

    /** A trip that moved the bag before the crowd turned it back was no failed one: the count of waits starts again, and the goal is not stopped for it. */
    @GameTest(template = "empty", batch = "danger_agenda", timeoutTicks = 200)
    public static void aTripThatMovedTheBagBeforeTheCrowdDoesNotCountAgainstTheGoal(GameTestHelper h) {
        var r = CompanionDiamondGoalTests.bare(h);
        CompanionDiamondGoalTests.start(h, r, 1);
        var data = CompanionAgendaData.get(h.getLevel().getServer());
        var goal = CompanionDiamondGoalTests.goal(h, r);
        var mine = goal.book().milestones().stream().filter(m -> m.kind() == dev.aicompanion.entity.CompanionMilestones.Kind.EXPEDITION).findFirst().orElseThrow();
        var crowd = new dev.aicompanion.client.CompanionPlanRunner.Outcome("Прервал вылазку и отступил наверх: врагов слишком много. Отдохнул, здоровье 20.", List.of(), 0, false, List.of());
        for (int i = 0; i < 6; i++) h.assertTrue(CompanionAgendaWaits.forCrowd(data, r.p().getUUID(), goal, mine, r.c(), crowd, null, false), "Not waited out, time " + i);
        // A seventh trip came back with ore: it waits again instead of stopping the goal, and five more empty ones fit before the stop.
        h.assertTrue(CompanionAgendaWaits.forCrowd(data, r.p().getUUID(), goal, mine, r.c(), crowd, null, true) && goal.state() == CompanionAgenda.State.ACTIVE, "A trip that brought ore stopped the goal: " + goal.state());
        for (int i = 0; i < 5; i++) h.assertTrue(CompanionAgendaWaits.forCrowd(data, r.p().getUUID(), goal, mine, r.c(), crowd, null, false) && goal.state() == CompanionAgenda.State.ACTIVE, "Stopped early, time " + i + ": " + goal.state());
        h.assertTrue(CompanionAgendaWaits.forCrowd(data, r.p().getUUID(), goal, mine, r.c(), crowd, null, false) && goal.state() == CompanionAgenda.State.BLOCKED, "Not stopped after six empty waits: " + goal.state());
        h.succeed();
    }

    /** The player on a pillar: the spot behind him cannot be walked to. He walks away from the crowd all the same, instead of standing where the crowd comes to him. */
    @GameTest(template = "empty", batch = "danger_pillar", timeoutTicks = 300)
    public static void withTheSpotBehindThePlayerOutOfReachHeWalksAwayFromTheCrowdAllTheSame(GameTestHelper h) {
        var rig = rig(h, true); var c = rig.companion();
        for (int y = 1; y <= 5; y++) h.setBlock(new BlockPos(13, y, 13), Blocks.STONE);
        rig.player().teleportTo(c.getX() - 2.5, c.getY() + 5, c.getZ() - 2.5);
        var zombies = crowd(h, c, 5, 5, Mode.GOALLESS);
        var centre = zombies.get(2).position();
        h.succeedWhen(() -> {
            h.assertTrue(Math.hypot(c.getX() - centre.x, c.getZ() - centre.z) > 8, "He stands " + Math.hypot(c.getX() - centre.x, c.getZ() - centre.z) + " from the crowd: no way away tried");
            h.assertTrue(!hurt(zombies), "He struck the crowd");
        });
    }

    /** Flying mobs (a phantom, a ghast) are not weighed: there is no stepping back from them, and the fight is his as ever. */
    @GameTest(template = "empty", batch = "danger_flying", timeoutTicks = 100)
    public static void aFlyingCrowdIsNoDangerHeCouldStepBackFrom(GameTestHelper h) {
        var c = rig(h, true).companion();
        for (int i = 0; i < 4; i++) {
            var phantom = h.spawn(EntityType.PHANTOM, 16, 1, 16);
            phantom.setNoAi(true);
            phantom.setPersistenceRequired();
            phantom.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, MobEffectInstance.INFINITE_DURATION));
            phantom.moveTo(c.getX() + 3, c.getY() + 1, c.getZ() + i - 1.5);
        }
        h.runAfterDelay(5, () -> {
            h.assertTrue(!CompanionDanger.dangerous(c) && CompanionDanger.scales(c)[1] == 0, "Phantoms were weighed: " + java.util.Arrays.toString(CompanionDanger.scales(c)));
            h.succeed();
        });
    }

    /** Standing in shallow water (not swimming) he steps back from a crowd as on land. */
    @GameTest(template = "empty", batch = "danger_shallow", timeoutTicks = 500)
    public static void inShallowWaterHeStillStepsBackFromACrowd(GameTestHelper h) {
        var c = rig(h, true).companion();
        for (int x = 13; x <= 19; x++) for (int z = 13; z <= 19; z++) h.setBlock(new BlockPos(x, 1, z), Blocks.WATER);
        var zombies = crowd(h, c, 5, 5, Mode.GOALLESS);
        var centre = zombies.get(2).position();
        h.succeedWhen(() -> {
            h.assertTrue(!c.isUnderWater(), "He swims, the test is not about shallow water");
            h.assertTrue(Math.hypot(c.getX() - centre.x, c.getZ() - centre.z) > 7, "He stands " + Math.hypot(c.getX() - centre.x, c.getZ() - centre.z) + " from the crowd");
            h.assertTrue(!hurt(zombies), "He struck the crowd");
        });
    }

    /** The question to the player is not covered by the back-off line of the same moment: the newest warning wins on the client. */
    @GameTest(template = "empty", batch = "danger_ask_heard", timeoutTicks = 300)
    public static void aBackOffRightAfterHisProposalToLeaveSaysNothingOverIt(GameTestHelper h) {
        var c = rig(h, true).companion();
        crowd(h, c, 5, 2);
        c.setProtecting(true);
        var heard = new ArrayList<String>();
        int[] last = {c.socialSequence()}, askedAt = {-1};
        h.onEachTick(() -> {
            int now = c.socialSequence();
            if (now != last[0]) { heard.add(CompanionConversation.stripLine(c.socialObservation())); last[0] = now; }
            // The moment of his question: the guard ends (as it does at the player's yes), and the back-off starts.
            if (askedAt[0] < 0 && heard.stream().anyMatch(line -> Event.FLEE_ASK.lines().contains(line))) { askedAt[0] = (int) h.getLevel().getGameTime(); c.setProtecting(false); }
        });
        h.runAfterDelay(100, () -> {
            h.assertTrue(askedAt[0] >= 0, "He did not ask: " + heard);
            h.assertTrue(heard.stream().noneMatch(line -> Event.BACK_OFF.lines().contains(line) || isDangerLine(line)), "A back-off line over his question: " + heard);
            h.succeed();
        });
    }

    /** «Бежим» after his question: the command expands to the end of the guard and a follow, and run on a guarding companion it does both. */
    @GameTest(template = "empty", batch = "danger_flee", timeoutTicks = 200)
    public static void theFleeCommandEndsTheGuardAndHasHimFollow(GameTestHelper h) {
        var rig = rig(h, true); var c = rig.companion();
        var plan = dev.aicompanion.client.CompanionLocalCommands.actions("companion flee");
        h.assertTrue(plan.size() == 2 && "stop_protect".equals(plan.get(0).type()) && "follow".equals(plan.get(1).type()), "The flee command is not stop_protect, follow: " + plan);
        c.setProtecting(true);
        c.setFollowing(false);
        dev.aicompanion.client.CompanionPlanRunner.run(plan, new dev.aicompanion.client.CompanionServerPlanPort(h.getLevel().getServer(), rig.player().getUUID(), "gametest-flee", () -> false));
        h.succeedWhen(() -> h.assertTrue(!c.isProtecting() && c.isFollowing(), "Guard " + c.isProtecting() + ", following " + c.isFollowing()));
    }

    /** A trip: a crowd of twice his reserve (six zombies, 36 against 16) in sight sends him up the stairs (the trip's retreat), not into the fight and not standing still. */
    @GameTest(template = "marathon_cave", batch = "danger_trip", timeoutTicks = 600)
    public static void onATripACrowdInSightSendsHimUpTheStairs(GameTestHelper h) {
        CompanionMineArena.mountain(h);
        var c = CompanionMineFightTests.armed(h);
        var stairs = CompanionMineArena.carveMine(h, c, 0);
        var foot = CompanionMineFightTests.chamber(h, stairs);
        CompanionMineFightTests.place(c, foot);
        CompanionDanger.configure(c, true);
        for (int k = 0; k < 6; k++) {
            var zombie = CompanionMineFightTests.zombie(h, foot.offset(3, 0, k - 3));
            zombie.setNoAi(true);
        }
        CompanionMineArena.start(h, c, 1);
        h.succeedWhen(() -> h.assertTrue("RETREAT".equals(c.expeditionStage()), "The trip did not go up from the crowd: stage " + c.expeditionStage() + " | " + CompanionMineArena.report(c)));
    }

    /** The owner's reckoning (ticket 44): three skeletons (8 each) do not outweigh a man in iron with a shield (32.5); they did at 15 each. */
    @GameTest(template = "empty", batch = "danger_weight1", timeoutTicks = 100)
    public static void threeSkeletonsAreNoDangerToAManInFullIronWithAShield(GameTestHelper h) {
        var c = rig(h, true).companion();
        iron(c);
        foes(h, c, EntityType.SKELETON, 3, 2);
        h.runAfterDelay(5, () -> {
            h.assertTrue(!CompanionDanger.dangerous(c), "Three skeletons are a danger to a man in full iron: " + java.util.Arrays.toString(CompanionDanger.scales(c)));
            h.assertTrue(CompanionDanger.scales(c)[1] == 24 && CompanionDanger.scales(c)[0] >= 30, "Three skeletons did not weigh 24 against his reserve: " + java.util.Arrays.toString(CompanionDanger.scales(c)));
            h.succeed();
        });
    }

    /** A wither skeleton is an AbstractSkeleton too, and weighs more than the common one: one is no danger to an iron sword, the other is. */
    @GameTest(template = "empty", batch = "danger_weight2", timeoutTicks = 100)
    public static void aWitherSkeletonWeighsMoreThanACommonOne(GameTestHelper h) {
        var c = rig(h, true).companion();
        var common = foes(h, c, EntityType.SKELETON, 1, 2);
        h.runAfterDelay(5, () -> {
            h.assertTrue(!CompanionDanger.dangerous(c) && CompanionDanger.scales(c)[1] == 8, "A skeleton does not weigh 8 or is a danger: " + java.util.Arrays.toString(CompanionDanger.scales(c)));
            common.forEach(net.minecraft.world.entity.Mob::discard);
            foes(h, c, EntityType.WITHER_SKELETON, 1, 2);
        });
        h.runAfterDelay(10, () -> {
            h.assertTrue(CompanionDanger.dangerous(c) && CompanionDanger.scales(c)[1] == 25, "A wither skeleton does not weigh 25 against an iron sword: " + java.util.Arrays.toString(CompanionDanger.scales(c)));
            h.succeed();
        });
    }

    /** A vindicator and an enderman weigh 24 and a ravager 60: each alone is more than an iron sword's reserve of 19. */
    @GameTest(template = "empty", batch = "danger_weight3", timeoutTicks = 100)
    public static void aVindicatorAnEndermanAndARavagerWeighAsReckoned(GameTestHelper h) {
        var c = rig(h, true).companion();
        List<net.minecraft.world.entity.Mob> placed = new ArrayList<>();
        placed.addAll(foes(h, c, EntityType.VINDICATOR, 1, 3));
        h.runAfterDelay(5, () -> {
            h.assertTrue(CompanionDanger.dangerous(c) && CompanionDanger.scales(c)[1] == 24, "A vindicator does not weigh 24: " + java.util.Arrays.toString(CompanionDanger.scales(c)));
            placed.forEach(net.minecraft.world.entity.Mob::discard);
            placed.clear();
            placed.addAll(foes(h, c, EntityType.ENDERMAN, 1, 3));
        });
        h.runAfterDelay(10, () -> {
            h.assertTrue(CompanionDanger.dangerous(c) && CompanionDanger.scales(c)[1] == 24, "An enderman does not weigh 24: " + java.util.Arrays.toString(CompanionDanger.scales(c)));
            placed.forEach(net.minecraft.world.entity.Mob::discard);
            placed.clear();
            placed.addAll(foes(h, c, EntityType.RAVAGER, 1, 4));
        });
        h.runAfterDelay(15, () -> {
            h.assertTrue(CompanionDanger.dangerous(c) && CompanionDanger.scales(c)[1] == 60, "A ravager does not weigh 60: " + java.util.Arrays.toString(CompanionDanger.scales(c)));
            h.succeed();
        });
    }

    /** A tiny slime weighs nothing: six of them and a size-two one (4) are no danger to a man with bare hands (reserve 10); at 2 each the tiny ones alone were 12. */
    @GameTest(template = "empty", batch = "danger_weight4", timeoutTicks = 100)
    public static void aTinySlimeHoldsNoDanger(GameTestHelper h) {
        var c = rig(h, true).companion();
        c.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        foes(h, c, EntityType.SLIME, 6, 3, slime -> slime.setSize(1, true));
        foes(h, c, EntityType.SLIME, 1, 2, slime -> slime.setSize(2, true));
        h.runAfterDelay(5, () -> {
            h.assertTrue(!CompanionDanger.dangerous(c), "Tiny slimes are a danger: " + java.util.Arrays.toString(CompanionDanger.scales(c)));
            h.assertTrue(CompanionDanger.scales(c)[1] == 4, "The weight is not the size-two slime's 4 alone: " + java.util.Arrays.toString(CompanionDanger.scales(c)));
            h.succeed();
        });
    }

    /** His refusals are not proposals: the player's bare yes after one asks the attack again, so no line may sound like «давай отойдём» or «сначала подлечиться». */
    @GameTest(template = "empty")
    public static void theRefusalLinesNeverProposeToRetreatOrToHeal(GameTestHelper h) {
        for (Event event : List.of(Event.DANGER, Event.DANGER_ARMOUR, Event.DANGER_HEALTH))
            for (String line : event.lines())
                for (String stem : List.of("давай", "отойд", "отход", "подлеч", "бежим", "уйд", "уход"))
                    h.assertTrue(!line.toLowerCase(java.util.Locale.ROOT).contains(stem), event + " line «" + line + "» sounds like a proposal («" + stem + "»)");
        h.succeed();
    }

    /** The name after the yes is no word of its own; a yes to a different question, or a no, is still not a yes; the drop order is kept with its item. */
    @GameTest(template = "empty")
    public static void aYesWithTheNameAfterItAsksTheHeldOrderAgainAndNoOtherPhraseDoes(GameTestHelper h) {
        CompanionDangerAnswer.reset();
        var report = "План остановлен: " + Event.DANGER.lines().get(0);
        long tick = 1000;
        for (String yes : List.of("да, Олег", "давай, олег!", "Да Олег", "ну да, Олег.", "Олег, да")) {
            CompanionDangerAnswer.noted(List.of(new PlannedAction("hunt_mobs", 0, 1)), report, tick);
            h.assertTrue("companion work hunt_mobs 1 resources".equals(CompanionDangerAnswer.confirm(yes, tick + 30, "Олег")), "«" + yes + "» was not a yes");
            tick += 1000;
        }
        // A name with a digit or a hyphen is taken off the same way.
        CompanionDangerAnswer.noted(List.of(new PlannedAction("protect", 0, 1)), report, tick);
        h.assertTrue("companion guard".equals(CompanionDangerAnswer.confirm("да, Олег-2", tick + 30, "Олег-2")), "A yes with a hyphenated name was not taken");
        for (String no : List.of("давай драться", "да ну его", "нет", "нет, Олег", "Олег", "да, не надо", "давай не надо, Олег")) {
            tick += 1000;
            CompanionDangerAnswer.noted(List.of(new PlannedAction("hunt_mobs", 0, 1)), report, tick);
            h.assertTrue(CompanionDangerAnswer.confirm(no, tick + 30, "Олег") == null, "«" + no + "» was taken for a yes");
        }
        tick += 1000;
        CompanionDangerAnswer.noted(List.of(new PlannedAction("hunt_drop", 0, 3, "minecraft:string")), report, tick);
        String command = CompanionDangerAnswer.confirm("да", tick + 30, "Олег");
        h.assertTrue("companion work hunt_drop 3 minecraft:string".equals(command), "The held drop order was kept as: " + command);
        var plan = dev.aicompanion.client.CompanionLocalCommands.actions(command);
        h.assertTrue(plan.size() == 1 && "hunt_drop".equals(plan.get(0).type()) && plan.get(0).count() == 3 && "minecraft:string".equals(plan.get(0).item()), "The command does not run the drop order again: " + plan);
        CompanionDangerAnswer.reset();
        h.succeed();
    }

    /** A hunt for a drop is an order to attack like the hunt of monsters: held once in danger with his line, obeyed when asked again, and then it mines the drop. */
    @GameTest(template = "empty", batch = "danger_drop", timeoutTicks = 600)
    public static void anOrderForADropInDangerIsHeldOnceAndTheRepeatGetsTheDrop(GameTestHelper h) {
        var rig = rig(h, true); var c = rig.companion();
        var zombies = crowd(h, c, 5, 2);
        h.runAfterDelay(5, () -> {
            var result = CompanionEvents.executeAction(rig.player(), "hunt_drop", "minecraft:rotten_flesh", 1);
            h.assertTrue(result.status() == CompanionActionResult.Status.BLOCKED && isDangerLine(result.message()), "The hunt for a drop was not held with his line: " + result.status() + ", " + result.message());
            h.assertTrue(!c.isWorking() && !hurt(zombies), "The hunt for a drop began");
        });
        h.runAfterDelay(5 + 60, () -> {
            var again = CompanionEvents.executeAction(rig.player(), "hunt_drop", "minecraft:rotten_flesh", 1);
            h.assertTrue(again.success(), "The repeat after three seconds was held again: " + again.status() + ", " + again.message());
        });
        h.runAfterDelay(5 + 80, () -> h.assertTrue(c.isWorking() && !CompanionDanger.dangerous(c), "He is not on the hunt, or he holds off from it: working " + c.isWorking()));
        h.succeedWhen(() -> h.assertTrue(hurt(zombies) && carried(c, Items.ROTTEN_FLESH) >= 1, "No flesh in his bag, hurt " + hurt(zombies)));
    }

    /** A hunt for a drop that was on foot before the crowd came is the order's fight, as a hunt of monsters is: he does not step off it. */
    @GameTest(template = "empty", batch = "danger_drop_on", timeoutTicks = 300)
    public static void aHuntForADropOnFootIsNotHeldOffWhenACrowdComes(GameTestHelper h) {
        var rig = rig(h, true); var c = rig.companion();
        crowd(h, c, 1, 2);
        h.runAfterDelay(5, () -> h.assertTrue(CompanionEvents.executeAction(rig.player(), "hunt_drop", "minecraft:rotten_flesh", 20).success(), "A lone zombie held the hunt for a drop"));
        h.runAfterDelay(10, () -> crowd(h, c, 4, 2.5));
        h.runAfterDelay(30, () -> {
            h.assertTrue(c.isWorking(), "The hunt ended");
            h.assertTrue(!CompanionDanger.dangerous(c), "He holds off from the hunt he is ordered on: " + java.util.Arrays.toString(CompanionDanger.scales(c)));
            h.assertTrue(CompanionDanger.scales(c)[0] < CompanionDanger.scales(c)[1], "The crowd does not outweigh him, the test says nothing: " + java.util.Arrays.toString(CompanionDanger.scales(c)));
            h.succeed();
        });
    }

    /** The window is for the kind of order that was held: a guard held, a hunt asked next is held in its turn, and a drop after a hunt too. */
    @GameTest(template = "empty", batch = "danger_kinds", timeoutTicks = 300)
    public static void anotherKindOfOrderWithinTheWindowIsHeldInItsTurn(GameTestHelper h) {
        var rig = rig(h, true); var c = rig.companion();
        crowd(h, c, 5, 2);
        h.runAfterDelay(5, () -> h.assertTrue(CompanionEvents.executeAction(rig.player(), "protect", "", 1).status() == CompanionActionResult.Status.BLOCKED, "The guard was not held"));
        h.runAfterDelay(25, () -> h.assertTrue(CompanionEvents.executeAction(rig.player(), "hunt_mobs", "", 1).status() == CompanionActionResult.Status.BLOCKED, "A hunt after the held guard was obeyed"));
        h.runAfterDelay(45, () -> h.assertTrue(CompanionEvents.executeAction(rig.player(), "hunt_drop", "minecraft:rotten_flesh", 1).status() == CompanionActionResult.Status.BLOCKED, "A drop after the held hunt was obeyed"));
        h.runAfterDelay(65, () -> {
            h.assertTrue(CompanionEvents.executeAction(rig.player(), "hunt_drop", "minecraft:rotten_flesh", 1).success(), "The drop asked again was held");
            h.succeed();
        });
    }

    private static boolean isDangerLine(String message) {
        return Event.DANGER.lines().contains(message) || Event.DANGER_ARMOUR.lines().contains(message) || Event.DANGER_HEALTH.lines().contains(message);
    }

    /** Some zombie was last hurt by an arrow (not by a blade). */
    private static boolean shot(List<Zombie> zombies) {
        return zombies.stream().anyMatch(zombie -> zombie.getLastDamageSource() != null && zombie.getLastDamageSource().getDirectEntity() instanceof net.minecraft.world.entity.projectile.AbstractArrow);
    }

    private static int carried(CompanionEntity c, net.minecraft.world.item.Item item) {
        int count = 0;
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(item)) count += c.getItem(slot).getCount();
        return count;
    }

    static boolean hurt(List<Zombie> zombies) { return zombies.stream().anyMatch(zombie -> zombie.getHealth() < zombie.getMaxHealth()); }

    /** The full set of iron and a shield: reserve 32.5. */
    private static void iron(CompanionEntity c) {
        c.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        c.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
        c.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.IRON_LEGGINGS));
        c.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.IRON_BOOTS));
        c.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.SHIELD));
    }

    /** {@code n} zombies standing still in a row {@code dx} blocks east of him, a block apart, in the open, not burning in the day. */
    private static List<Zombie> crowd(GameTestHelper h, CompanionEntity c, int n, double dx) { return crowd(h, c, n, dx, Mode.STILL); }

    /** STILL: no AI at all. GOALLESS: AI but no goals, set on him (they stand, and count as a foe of his). CHASING: ordinary zombies set on him. */
    enum Mode { STILL, GOALLESS, CHASING }

    static List<Zombie> crowd(GameTestHelper h, CompanionEntity c, int n, double dx, Mode mode) {
        var zombies = new ArrayList<Zombie>();
        for (int i = 0; i < n; i++) {
            var zombie = h.spawn(EntityType.ZOMBIE, 16, 1, 16);
            if (mode == Mode.GOALLESS) { zombie.goalSelector.removeAllGoals(goal -> true); zombie.targetSelector.removeAllGoals(goal -> true); }
            else if (mode == Mode.STILL) zombie.setNoAi(true);
            if (mode != Mode.STILL) zombie.setTarget(c);
            zombie.setPersistenceRequired();
            zombie.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, MobEffectInstance.INFINITE_DURATION));
            zombie.moveTo(c.getX() + dx, c.getY(), c.getZ() + i - (n - 1) / 2.0);
            zombies.add(zombie);
        }
        return zombies;
    }

    /** {@code n} mobs of a kind standing still (no AI) in a row {@code dx} blocks east of him, set on him (so a neutral one counts as a foe), not burning in the day. */
    private static <T extends net.minecraft.world.entity.Mob> List<T> foes(GameTestHelper h, CompanionEntity c, EntityType<T> type, int n, double dx) {
        return foes(h, c, type, n, dx, mob -> { });
    }

    private static <T extends net.minecraft.world.entity.Mob> List<T> foes(GameTestHelper h, CompanionEntity c, EntityType<T> type, int n, double dx, java.util.function.Consumer<T> shape) {
        var mobs = new ArrayList<T>();
        for (int i = 0; i < n; i++) {
            var mob = h.spawn(type, 16, 1, 16);
            mob.setNoAi(true);
            shape.accept(mob);
            mob.setTarget(c);
            mob.setPersistenceRequired();
            mob.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, MobEffectInstance.INFINITE_DURATION));
            mob.moveTo(c.getX() + dx, c.getY(), c.getZ() + i - (n - 1) / 2.0);
            mobs.add(mob);
        }
        return mobs;
    }

    /** Oleg with an iron sword, the player four blocks off to the south-west, the switch as given. */
    static Rig rig(GameTestHelper h, boolean sense) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        var c = h.spawn(AICompanionMod.COMPANION.get(), 16, 1, 16);
        var p = h.makeMockServerPlayerInLevel();
        p.teleportTo(c.getX() - 3, c.getY(), c.getZ() - 3);
        c.setOwnerId(p.getUUID());
        p.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(p);
        c.setFollowing(false); c.setLifestyle(false, true); c.tickCount = 300;
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        CompanionDanger.configure(c, sense);
        return new Rig(c, p);
    }
}
