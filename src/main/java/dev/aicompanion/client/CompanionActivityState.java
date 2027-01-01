package dev.aicompanion.client;

import dev.aicompanion.CompanionActivityOfferSession;
import dev.aicompanion.entity.CompanionActivityOffers;
import dev.aicompanion.entity.CompanionActivityOffers.Offer;

/** The client's activity-offer state and decisions without a world: timing, the open question and its answer. */
public final class CompanionActivityState {
    public record Decision(boolean handled, CompanionActivityOfferSession.Answer answer, Offer offer, String command) {
        static Decision none() { return new Decision(false, CompanionActivityOfferSession.Answer.UNRELATED, null, null); }
    }

    /** One poll attempt's world, speaker, revision and plan generation, checked again on the client callback. */
    public record Attempt(Object level, Object speakerId, int revision, long plan) {}

    /** Everything the answer check needs from the client: the words and the state at that moment. */
    public record AnswerInput(String text, long now, boolean enabled, Object level, Object player, boolean alive,
                              long currentGeneration, Object speakerId, Object dimension) {}

    /** A home look is asked at night at most this often. */
    public static final int HOME_LOOK_TICKS = 100;
    private final CompanionActivityOfferSession session = new CompanionActivityOfferSession();
    private CompanionActivityOffers.Kind last;
    private Offer offered;
    private Object offeredWorld, asked;
    private long generation;
    private int revision;
    private long nextHomeLook;

    public void reset() {
        session.reset();
        last = null;
        forgetQuestion();
        nextHomeLook = 0;
        revision++;
    }

    public void forgetQuestion() {
        offered = null;
        offeredWorld = null;
        asked = null;
    }

    public void superseded() {
        forgetQuestion();
        session.cancel();
        revision++;
    }

    public int revision() { return revision; }
    public Offer offered() { return offered; }
    public Object offeredWorld() { return offeredWorld; }
    public Object asked() { return asked; }
    public CompanionActivityOffers.Kind last() { return last; }

    private static boolean samePlayer(Object player, Object asked, boolean alive) {
        return player == asked && player != null && alive;
    }

    /** The push-to-talk question id when the open question belongs to this world, player and plan generation. */
    public long question(long now, Object player, Object world, boolean alive, boolean enabled, long currentGeneration) {
        return enabled && world != null && world == offeredWorld && samePlayer(player, asked, alive)
                && generation == currentGeneration ? session.question(now) : 0;
    }

    public boolean waiting(long now, boolean enabled) { return enabled && session.waiting(now); }
    public boolean due(long now, int minutes) { return session.due(now, minutes); }
    public void checked(long now) { session.checked(now); }
    public boolean homeDue(long now, boolean night) { return now >= nextHomeLook && night; }
    public void homeChecked(long now) { nextHomeLook = now + HOME_LOOK_TICKS; }

    /** Records the accepted offer; the errands take turns among themselves and a lead home does not take a turn. */
    public void offer(Object world, Object player, Offer offer, long planGeneration, long now) {
        offered = offer;
        offeredWorld = world;
        asked = player;
        if (offer.kind() != CompanionActivityOffers.Kind.LEAD_HOME) last = offer.kind();
        generation = planGeneration;
        session.offered(now);
    }

    /** The answer to the open offer; consumes the question even when the speaker, world or plan changed. */
    public Decision answer(AnswerInput input, String companionName) {
        if (input.level() == null || !input.enabled()) return Decision.none();
        Offer offer = offered;
        Object level = offeredWorld;
        if (offer != null && !samePlayer(input.player(), asked, input.alive())) {
            superseded();
            return Decision.none();
        }
        forgetQuestion();
        var answer = session.answer(CompanionActivityOfferSession.withoutName(input.text(), companionName), input.now(),
                offer != null && offer.kind() == CompanionActivityOffers.Kind.LEAD_HOME);
        if (offer == null || answer == CompanionActivityOfferSession.Answer.UNRELATED) return Decision.none();
        if (input.level() != level || input.speakerId() == null || !input.speakerId().equals(offer.companion())
                || !input.dimension().equals(offer.dimension()) || generation != input.currentGeneration()) return Decision.none();
        String command = answer == CompanionActivityOfferSession.Answer.AGREED ? offer.steps().getFirst().type() : null;
        return new Decision(true, answer, offer, command);
    }

    /** The guard of the client callback after the server picked an offer. */
    public boolean accepts(Object worldNow, Attempt attempt, boolean enabled, long currentPlan, Object currentSpeakerId, boolean activityAllowed) {
        return worldNow == attempt.level() && revision == attempt.revision() && enabled && attempt.plan() == currentPlan
                && currentSpeakerId != null && attempt.speakerId().equals(currentSpeakerId) && activityAllowed;
    }
}
