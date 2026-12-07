package dev.aicompanion;

/** The timing and one-shot reply to an unsolicited activity, measured in active world ticks. */
public final class CompanionActivityOfferSession {
    public static final int ANSWER_TICKS = 20 * 60;
    private static final int RETRY_TICKS = 20 * 30;
    private long dueAt, answerUntil = -1;
    private int interval, missed;
    private long sequence;

    public enum Answer { AGREED, REFUSED, UNRELATED }

    public void reset() {
        dueAt = 0;
        interval = missed = 0;
        answerUntil = -1;
    }

    public void cancel() { answerUntil = -1; }

    /** Identifies the question which was open when push-to-talk began. Zero means none. */
    public long question(long now) { return waiting(now) ? sequence : 0; }

    public static boolean staleVoiceReply(long heard, long current, String text) {
        return heard != current && classify(text) != Answer.UNRELATED;
    }

    public boolean due(long now, int minutes) {
        if (minutes != interval) {
            interval = minutes;
            dueAt = now + minutes * 1200L;
            answerUntil = -1;
        }
        return !waiting(now) && missed < 2 && now >= dueAt;
    }

    public boolean waiting(long now) {
        if (answerUntil < 0) return false;
        if (now < answerUntil) return true;
        answerUntil = -1;
        missed++;
        return false;
    }

    public void checked(long now) { dueAt = now + RETRY_TICKS; }

    public void offered(long now) {
        sequence++;
        dueAt = now + interval * 1200L;
        answerUntil = now + ANSWER_TICKS;
    }

    public Answer answer(String text, long now) {
        boolean pending = waiting(now);
        answerUntil = -1;
        if (!pending) {
            missed = 0;
            return Answer.UNRELATED;
        }
        Answer result = classify(text);
        missed = result == Answer.UNRELATED ? missed + 1 : 0;
        return result;
    }

    private static Answer classify(String text) {
        String reply = CompanionConversation.normalize(text).replaceFirst("^ну ", "").replaceFirst(" олег$", "");
        if (!text.contains("?")) {
            if (reply.matches("да|да да|ага|угу|конечно|соглас(?:ен|на)|(?:да )?давай|давай тогда")) {
                return Answer.AGREED;
            }
            if (reply.matches("нет|неа|не надо|не хочу|не сейчас|да но не сейчас|потом|в другой раз|передумал(?:а)?")) {
                return Answer.REFUSED;
            }
        }
        return Answer.UNRELATED;
    }
}
