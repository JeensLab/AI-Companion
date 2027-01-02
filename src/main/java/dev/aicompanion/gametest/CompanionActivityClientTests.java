package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.CompanionActivityOfferSession;
import dev.aicompanion.client.CompanionActivityState;
import dev.aicompanion.entity.CompanionActivityOffers;
import dev.aicompanion.entity.CompanionActivityOffers.Kind;
import dev.aicompanion.entity.CompanionActivityOffers.Offer;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

/** The client activity-offer state: timing, the open question's answer and the server-callback guard. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionActivityClientTests {
    private static final UUID COMPANION = new UUID(3, 3);
    private static final long PLAN = 7;
    private static final Object WORLD = new Object();
    private static final Object PLAYER = new Object();

    private static Offer offer(Kind kind) {
        return new Offer(kind, COMPANION, Level.OVERWORLD, BlockPos.ZERO, 0);
    }

    private static CompanionActivityState opened(long now) {
        var state = new CompanionActivityState();
        state.offer(WORLD, PLAYER, offer(Kind.WATER), PLAN, now);
        return state;
    }

    @GameTest(template = "empty")
    public static void theQuestionBelongsToTheWorldPlayerPlanAndTime(GameTestHelper h) {
        long now = 100;
        var state = opened(now);
        h.assertTrue(state.question(now + 10, PLAYER, WORLD, true, true, PLAN) == 1, "The open question has no id");
        h.assertTrue(state.question(now + 10, PLAYER, new Object(), true, true, PLAN) == 0, "Another world sees the question");
        h.assertTrue(state.question(now + 10, new Object(), WORLD, true, true, PLAN) == 0, "Another player sees the question");
        h.assertTrue(state.question(now + 10, PLAYER, WORLD, false, true, PLAN) == 0, "A dead player sees the question");
        h.assertTrue(state.question(now + 10, PLAYER, WORLD, true, false, PLAN) == 0, "The switched-off question is offered");
        h.assertTrue(state.question(now + 10, PLAYER, WORLD, true, true, PLAN + 1) == 0, "An old plan generation sees the question");
        h.assertTrue(state.waiting(now + 10, true) && !state.waiting(now + 10, false), "Waiting ignores the switch");
        h.assertTrue(state.question(now + CompanionActivityOfferSession.ANSWER_TICKS, PLAYER, WORLD, true, true, PLAN) == 0,
                "The question never expires");
        h.assertTrue(!state.waiting(now + CompanionActivityOfferSession.ANSWER_TICKS, true), "The expired question still waits");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void theTimingStartsTheErrandAndHomeLooksAfresh(GameTestHelper h) {
        var state = new CompanionActivityState();
        h.assertTrue(!state.due(100, 1), "An errand is due before its first interval");
        state.checked(100);
        h.assertTrue(!state.due(650, 1), "The checked errand is due too early");
        h.assertTrue(state.due(700, 1), "The errand is not due after its retry");
        h.assertTrue(!state.homeDue(100, false), "A home look is due in the daytime");
        h.assertTrue(state.homeDue(100, true), "No home look at night");
        state.homeChecked(100);
        h.assertTrue(!state.homeDue(150, true) && state.homeDue(200, true), "The home look interval is not 100 ticks");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void anAgreedAnswerReturnsTheFirstStepAndARefusalNull(GameTestHelper h) {
        var agreed = opened(100);
        var yes = answer(agreed, "давай", 110, true, PLAYER, true, PLAN, COMPANION, Level.OVERWORLD);
        h.assertTrue(yes.handled() && yes.answer() == CompanionActivityOfferSession.Answer.AGREED, "«давай» did not agree");
        h.assertTrue("fill_bucket".equals(yes.command()), "The agreed command is " + yes.command());
        h.assertTrue(agreed.offered() == null, "The answered offer is still open");

        var refused = opened(100);
        var no = answer(refused, "нет", 110, true, PLAYER, true, PLAN, COMPANION, Level.OVERWORLD);
        h.assertTrue(no.handled() && no.answer() == CompanionActivityOfferSession.Answer.REFUSED && no.command() == null,
                "«нет» did not refuse: " + no);

        var other = opened(100);
        var unrelated = answer(other, "привет", 110, true, PLAYER, true, PLAN, COMPANION, Level.OVERWORLD);
        h.assertTrue(!unrelated.handled() && unrelated.command() == null, "Unrelated words were handled");
        h.assertTrue(other.offered() == null, "Unrelated words left the offer open");
        h.assertTrue(!answer(other, "давай", 120, true, PLAYER, true, PLAN, COMPANION, Level.OVERWORLD).handled(),
                "A closed question was answered");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void aChangedPlayerSpeakerWorldPlanOrSwitchDropsTheAnswer(GameTestHelper h) {
        long now = 110;
        var dead = opened(100);
        var decision = answer(dead, "давай", now, true, PLAYER, false, PLAN, COMPANION, Level.OVERWORLD);
        h.assertTrue(!decision.handled() && dead.offered() == null, "A dead player's answer was handled");

        var stranger = opened(100);
        int revision = stranger.revision();
        h.assertTrue(!answer(stranger, "давай", now, true, new Object(), true, PLAN, COMPANION, Level.OVERWORLD).handled(),
                "A stranger's answer was handled");
        h.assertTrue(stranger.revision() > revision && stranger.offered() == null, "Another player did not supersede the question");

        var noSpeaker = opened(100);
        h.assertTrue(!answer(noSpeaker, "давай", now, true, PLAYER, true, PLAN, null, Level.OVERWORLD).handled(),
                "An answer without the speaking companion was handled");
        var wrongSpeaker = opened(100);
        h.assertTrue(!answer(wrongSpeaker, "давай", now, true, PLAYER, true, PLAN, new UUID(4, 4), Level.OVERWORLD).handled(),
                "Another companion's answer was handled");
        var wrongDimension = opened(100);
        h.assertTrue(!answer(wrongDimension, "давай", now, true, PLAYER, true, PLAN, COMPANION, Level.NETHER).handled(),
                "An answer in another dimension was handled");
        var wrongPlan = opened(100);
        h.assertTrue(!answer(wrongPlan, "давай", now, true, PLAYER, true, PLAN + 1, COMPANION, Level.OVERWORLD).handled(),
                "An answer from an old plan generation was handled");
        var disabled = opened(100);
        h.assertTrue(!answer(disabled, "давай", now, false, PLAYER, true, PLAN, COMPANION, Level.OVERWORLD).handled(),
                "An answer with the switch off was handled");
        h.assertTrue(disabled.offered() != null, "The switched-off answer closed the question");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void theServerCallbackNeedsTheSameWorldRevisionPlanAndSpeaker(GameTestHelper h) {
        var state = new CompanionActivityState();
        int revision = state.revision();
        h.assertTrue(accepts(state, WORLD, WORLD, revision, COMPANION, COMPANION, true, PLAN, PLAN, true),
                "A fresh offer is refused");
        h.assertTrue(!accepts(state, new Object(), WORLD, revision, COMPANION, COMPANION, true, PLAN, PLAN, true),
                "An offer of another world is accepted");
        h.assertTrue(!accepts(state, WORLD, WORLD, revision + 1, COMPANION, COMPANION, true, PLAN, PLAN, true),
                "An offer of an old revision is accepted");
        h.assertTrue(!accepts(state, WORLD, WORLD, revision, COMPANION, COMPANION, false, PLAN, PLAN, true),
                "An offer with the switch off is accepted");
        h.assertTrue(!accepts(state, WORLD, WORLD, revision, COMPANION, COMPANION, true, PLAN + 1, PLAN, true),
                "An offer of an old plan is accepted");
        h.assertTrue(!accepts(state, WORLD, WORLD, revision, COMPANION, null, true, PLAN, PLAN, true),
                "An offer without a speaker is accepted");
        h.assertTrue(!accepts(state, WORLD, WORLD, revision, COMPANION, new UUID(5, 5), true, PLAN, PLAN, true),
                "An offer for another speaker is accepted");
        h.assertTrue(!accepts(state, WORLD, WORLD, revision, COMPANION, COMPANION, true, PLAN, PLAN, false),
                "An offer while the companion is busy is accepted");
        h.succeed();
    }

    private static CompanionActivityState.Decision answer(CompanionActivityState state, String text, long now, boolean enabled,
                                                           Object player, boolean alive, long generation, Object speaker, Object dimension) {
        return state.answer(new CompanionActivityState.AnswerInput(text, now, enabled, WORLD, player, alive, generation, speaker, dimension), "Олег");
    }

    private static boolean accepts(CompanionActivityState state, Object worldNow, Object level, int revision, Object speaker,
                                   Object currentSpeaker, boolean enabled, long plan, long currentPlan, boolean activityAllowed) {
        return state.accepts(worldNow, new CompanionActivityState.Attempt(level, speaker, revision, plan), enabled, currentPlan,
                currentSpeaker, activityAllowed);
    }

    @GameTest(template = "empty")
    public static void errandsTakeTurnsAndAResetClearsTheQuestion(GameTestHelper h) {
        var state = new CompanionActivityState();
        state.offer(WORLD, PLAYER, offer(Kind.WATER), PLAN, 100);
        h.assertTrue(state.last() == Kind.WATER, "The errand kind was not remembered");
        state.offer(WORLD, PLAYER, offer(Kind.LEAD_HOME), PLAN, 200);
        h.assertTrue(state.last() == Kind.WATER, "A lead home took an errand's turn");
        state.offer(WORLD, PLAYER, offer(Kind.HARVEST), PLAN, 300);
        h.assertTrue(state.last() == Kind.HARVEST, "A new errand did not take its turn");
        int revision = state.revision();
        state.reset();
        h.assertTrue(state.last() == null && state.offered() == null && state.revision() > revision,
                "Reset kept the errand or the question");
        h.assertTrue(!state.waiting(310, true), "Reset kept the question waiting");
        state.offer(WORLD, PLAYER, offer(Kind.HOME), PLAN, 400);
        state.superseded();
        h.assertTrue(state.offered() == null && !state.waiting(410, true), "Superseded kept the question");
        h.succeed();
    }
}
