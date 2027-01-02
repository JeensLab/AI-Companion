package dev.aicompanion.client;

import dev.aicompanion.CompanionActivityOfferSession;
import dev.aicompanion.entity.CompanionBreathBet;
import dev.aicompanion.entity.CompanionCampfire;

import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/** The underwater bet's client offer, answer and run decisions without a world. */
public final class CompanionBreathBetState {
    public static final String COMMAND = "companion underwater_bet";
    public static final String DECLINE = "companion underwater_bet_decline";

    public enum Run { NONE, DECLINE, COMMAND }
    /** The bet is offered only while the player is this close, in blocks. */
    public static final int OFFER_RANGE = 12;

    /**
     * The client's state when the offer is considered. {@code quiet} is read only after the cheap timing checks, so
     * the surrounding-world scan does not run every tick.
     */
    public record Conditions(long now, BooleanSupplier quiet, boolean playerInWater, boolean speakerInWater, double distanceSq,
                             boolean visiblyBusy, boolean gathering, boolean fighting, int campfirePose, boolean pendingRequests) {}

    private final CompanionActivityOfferSession session = new CompanionActivityOfferSession();
    private UUID asker;
    private long generation;

    public void reset() {
        session.reset();
        asker = null;
    }

    public void cancel() { session.cancel(); }

    public boolean due(long now, int minutes) { return session.due(now, minutes); }

    public boolean waiting(long now) { return session.waiting(now); }

    /**
     * Whether an offer may be made now: every twenty ticks, after the interval, with the partner quiet and out of the
     * water, close enough, free and standing, and no order waiting. The check marks the attempt.
     */
    public boolean canInvite(int minutes, Conditions conditions) {
        if (conditions.now() % CompanionActivityOfferSession.CHECK_TICKS != 0 || !session.due(conditions.now(), minutes)
                || !conditions.quiet().getAsBoolean() || conditions.playerInWater() || conditions.speakerInWater()
                || conditions.distanceSq() > OFFER_RANGE * OFFER_RANGE || conditions.visiblyBusy()
                || conditions.gathering() || conditions.fighting()
                || conditions.campfirePose() != CompanionCampfire.STANDING || conditions.pendingRequests()) return false;
        session.checked(conditions.now());
        return true;
    }

    /** Records the made offer and who made it for the plan generation it belongs to. */
    public void invited(long now, UUID speaker, long planGeneration) {
        session.offered(now);
        asker = speaker;
        generation = planGeneration;
    }

    /** The command an answer to his open offer gives, or null: no offer is open, stale or about something else. */
    public String answer(String text, String companionName, long now, UUID speaker, long currentGeneration) {
        if (!session.waiting(now)) return null;
        if (speaker == null || !speaker.equals(asker) || generation != currentGeneration) {
            session.cancel();
            return null;
        }
        var said = CompanionBreathBet.answer(session, CompanionActivityOfferSession.withoutName(text, companionName), now);
        return said == CompanionActivityOfferSession.Answer.AGREED ? COMMAND
                : said == CompanionActivityOfferSession.Answer.REFUSED ? DECLINE : null;
    }

    public static Run runKind(String command) {
        return DECLINE.equals(command) ? Run.DECLINE : COMMAND.equals(command) ? Run.COMMAND : Run.NONE;
    }

    /** The reply of the order: his answer when he is near, the honest refusal when he is not. */
    public static String companionReply(boolean companionPresent, Supplier<String> request) {
        return companionPresent ? request.get() : "Меня рядом нет, некому засекать.";
    }
}
