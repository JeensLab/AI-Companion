package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.CompanionActivityOfferSession;
import dev.aicompanion.client.CompanionBreathBetClient;
import dev.aicompanion.client.CompanionBreathBetState;
import dev.aicompanion.entity.CompanionCampfire;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;
import java.util.function.BooleanSupplier;

/** The underwater-bet client decisions: every invite refusal, open-question expiry, answer mapping and the order. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionBreathBetClientTests {
    private static final UUID SPEAKER = new UUID(6, 6);
    private static final UUID OTHER = new UUID(7, 7);
    private static final long PLAN = 11;
    private static final long NOW = 1300;

    private static CompanionBreathBetState primed() {
        var state = new CompanionBreathBetState();
        state.due(100, 1);
        return state;
    }

    private static boolean invite(CompanionBreathBetState state, long now, boolean quiet, boolean playerWater,
                                  boolean speakerWater, double distanceSq, boolean busy, boolean gathering,
                                  boolean fighting, int pose, boolean pending) {
        return state.canInvite(1, new CompanionBreathBetState.Conditions(now, () -> quiet, playerWater, speakerWater, distanceSq,
                busy, gathering, fighting, pose, pending));
    }

    @GameTest(template = "empty")
    public static void everyRefusalKeepsTheOfferBack(GameTestHelper h) {
        h.assertTrue(invite(primed(), NOW, true, false, false, 144, false, false, false, CompanionCampfire.STANDING, false),
                "A valid offer is refused");
        h.assertTrue(!invite(primed(), NOW + 1, true, false, false, 144, false, false, false, CompanionCampfire.STANDING, false),
                "An offer off the 20-tick grid is allowed");
        h.assertTrue(!invite(primed(), NOW - 20, true, false, false, 144, false, false, false, CompanionCampfire.STANDING, false),
                "An offer before the interval is allowed");
        h.assertTrue(!invite(primed(), NOW, false, false, false, 144, false, false, false, CompanionCampfire.STANDING, false),
                "An offer over the conversation is allowed");
        h.assertTrue(!invite(primed(), NOW, true, true, false, 144, false, false, false, CompanionCampfire.STANDING, false),
                "An offer while the player is in water is allowed");
        h.assertTrue(!invite(primed(), NOW, true, false, true, 144, false, false, false, CompanionCampfire.STANDING, false),
                "An offer while the speaker is in water is allowed");
        h.assertTrue(!invite(primed(), NOW, true, false, false, 145, false, false, false, CompanionCampfire.STANDING, false),
                "An offer out of earshot is allowed");
        h.assertTrue(!invite(primed(), NOW, true, false, false, 144, true, false, false, CompanionCampfire.STANDING, false),
                "An offer while he is visibly busy is allowed");
        h.assertTrue(!invite(primed(), NOW, true, false, false, 144, false, true, false, CompanionCampfire.STANDING, false),
                "An offer during gathering is allowed");
        h.assertTrue(!invite(primed(), NOW, true, false, false, 144, false, false, true, CompanionCampfire.STANDING, false),
                "An offer while he is fighting is allowed");
        h.assertTrue(!invite(primed(), NOW, true, false, false, 144, false, false, false, CompanionCampfire.SITTING, false),
                "An offer while he sits is allowed");
        h.assertTrue(!invite(primed(), NOW, true, false, false, 144, false, false, false, CompanionCampfire.STANDING, true),
                "An offer while an order waits is allowed");
        var once = primed();
        h.assertTrue(invite(once, NOW, true, false, false, 144, false, false, false, CompanionCampfire.STANDING, false),
                "The first valid offer is refused");
        h.assertTrue(!invite(once, NOW + 40, true, false, false, 144, false, false, false, CompanionCampfire.STANDING, false),
                "A second offer right after the check is allowed");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void quietIsNotReadBeforeTheOfferComesDue(GameTestHelper h) {
        boolean[] asked = {false};
        BooleanSupplier quiet = () -> {
            asked[0] = true;
            return true;
        };
        var early = new CompanionBreathBetState();
        h.assertTrue(!early.canInvite(1, new CompanionBreathBetState.Conditions(NOW, quiet, false, false, 144, false, false, false,
                        CompanionCampfire.STANDING, false)),
                "An offer before the interval is allowed");
        h.assertTrue(!asked[0], "Quiet was read before the interval came due");
        var offGrid = primed();
        h.assertTrue(!offGrid.canInvite(1, new CompanionBreathBetState.Conditions(NOW + 1, quiet, false, false, 144, false, false, false,
                        CompanionCampfire.STANDING, false)),
                "An offer off the 20-tick grid is allowed");
        h.assertTrue(!asked[0], "Quiet was read off the 20-tick grid");
        var due = primed();
        h.assertTrue(due.canInvite(1, new CompanionBreathBetState.Conditions(NOW, quiet, false, false, 144, false, false, false,
                        CompanionCampfire.STANDING, false)),
                "A due offer is refused");
        h.assertTrue(asked[0], "Quiet was not read for a due offer");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void agreeAndRefuseGiveTheirCommandsAndUnrelatedWordsDoNot(GameTestHelper h) {
        var agreed = primed();
        agreed.invited(NOW, SPEAKER, PLAN);
        h.assertTrue(CompanionBreathBetClient.COMMAND.equals(agreed.answer("давай", "Олег", NOW + 10, SPEAKER, PLAN)),
                "«давай» did not agree");
        var refused = primed();
        refused.invited(NOW, SPEAKER, PLAN);
        h.assertTrue(CompanionBreathBetClient.DECLINE.equals(refused.answer("нет", "Олег", NOW + 10, SPEAKER, PLAN)),
                "«нет» did not refuse");
        var unrelated = primed();
        unrelated.invited(NOW, SPEAKER, PLAN);
        h.assertTrue(unrelated.answer("привет", "Олег", NOW + 10, SPEAKER, PLAN) == null, "Unrelated words gave a command");
        h.assertTrue(unrelated.answer("давай", "Олег", NOW + 20, SPEAKER, PLAN) == null,
                "An unrelated answer left the offer open");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void expiredCancelledStaleAndForeignAnswersGiveNoCommand(GameTestHelper h) {
        var expired = primed();
        expired.invited(NOW, SPEAKER, PLAN);
        h.assertTrue(expired.answer("давай", "Олег", NOW + CompanionActivityOfferSession.ANSWER_TICKS, SPEAKER, PLAN) == null, "An expired offer was answered");
        var cancelled = primed();
        cancelled.invited(NOW, SPEAKER, PLAN);
        cancelled.cancel();
        h.assertTrue(cancelled.answer("давай", "Олег", NOW + 10, SPEAKER, PLAN) == null, "A cancelled offer was answered");
        var foreign = primed();
        foreign.invited(NOW, SPEAKER, PLAN);
        h.assertTrue(foreign.answer("давай", "Олег", NOW + 10, OTHER, PLAN) == null, "Another speaker answered the offer");
        h.assertTrue(foreign.answer("давай", "Олег", NOW + 20, SPEAKER, PLAN) == null,
                "The mismatched speaker did not cancel the offer");
        var stale = primed();
        stale.invited(NOW, SPEAKER, PLAN);
        h.assertTrue(stale.answer("давай", "Олег", NOW + 10, SPEAKER, PLAN + 1) == null,
                "A stale plan generation answered the offer");
        h.assertTrue(stale.answer("давай", "Олег", NOW + 20, SPEAKER, PLAN) == null,
                "The stale plan did not cancel the offer");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void theOrderRunsOnlyItsCommandsAndSaysWhenHeIsNotNear(GameTestHelper h) {
        h.assertTrue(CompanionBreathBetState.runKind(CompanionBreathBetClient.DECLINE) == CompanionBreathBetState.Run.DECLINE,
                "The decline command is not recognised");
        h.assertTrue(CompanionBreathBetState.runKind(CompanionBreathBetClient.COMMAND) == CompanionBreathBetState.Run.COMMAND,
                "The bet command is not recognised");
        h.assertTrue(CompanionBreathBetState.runKind("companion stop") == CompanionBreathBetState.Run.NONE
                        && CompanionBreathBetState.runKind(null) == CompanionBreathBetState.Run.NONE,
                "Another command starts the bet");
        h.assertTrue("готов".equals(CompanionBreathBetState.companionReply(true, () -> "готов")),
                "His answer is not taken when he is near");
        boolean[] asked = {false};
        h.assertTrue("Меня рядом нет, некому засекать.".equals(CompanionBreathBetState.companionReply(false, () -> {
                    asked[0] = true;
                    return "готов";
                })) && !asked[0],
                "Without a companion his bet was still started");
        h.succeed();
    }
}
