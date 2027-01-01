package dev.aicompanion;

import java.util.regex.Pattern;

/** The timing and one-shot reply to an unsolicited activity, measured in active world ticks. */
public final class CompanionActivityOfferSession {
    private static final String YES = "(?:да|ага|угу|конечно|соглас(?:ен|на)|хочу|давай|хорошо|ладно|ок|окей|можно)";
    /**
     * The whole reply is consent: such words in any number, and after one of them what he offered to do. «Собери» or «принеси» on its own
     * stays the order it is without an offer. «Да ладно» and «ага, конечно» are made of them too, but often mean «no».
     */
    private static final Pattern AGREED = Pattern.compile(
            "(?!.*(?:да ладно|(?:ага|угу) конечно))(?:" + YES + "(?: " + YES + ")*(?: (?:сходи|отнеси|собери|принеси|узнай))?|сходи)(?: тогда)?(?: пожалуйста)?");
    /** What agrees to being led somewhere besides: «пошли», «веди домой». To an errand they are other words. */
    private static final Pattern LED = Pattern.compile("(?!.*да ладно)(?:(?:" + YES + ") )*(?:(?:пошли|пойдем|идем|веди|погнали|проводи)"
            + "(?: (?:меня|нас))?(?: (?:домой|до дома))?|домой)(?: пожалуйста)?");
    public static final int ANSWER_TICKS = 20 * 60;
    /** Offers are considered every this many world ticks. */
    public static final int CHECK_TICKS = 20;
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
        // «Пошли домой», «веди домой» name the walk themselves: they go on to the router whatever question was open.
        return heard != current && classify(text, true) != Answer.UNRELATED && !CompanionConversation.normalize(text).matches("(?U).*\\bдом(?:ой|а)\\b.*");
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

    public Answer answer(String text, long now) { return answer(text, now, false); }

    /** {@code walk}: the open question offers to lead the player, so «пошли» and «веди» agree to it too. */
    public Answer answer(String text, long now, boolean walk) {
        boolean pending = waiting(now);
        answerUntil = -1;
        if (!pending) {
            missed = 0;
            return Answer.UNRELATED;
        }
        Answer result = classify(text, walk);
        missed = result == Answer.UNRELATED ? missed + 1 : 0;
        return result;
    }

    /** The reply without his name at either end: «Олег, давай», «хорошо, Олег!». */
    public static String withoutName(String text, String name) {
        String called = "(?iu)" + Pattern.quote(name.replace('ё', 'е').replace('Ё', 'Е'));
        return text.replace('ё', 'е').replace('Ё', 'Е').replaceFirst("^[^\\p{L}\\p{N}]*" + called + "[^\\p{L}\\p{N}]+", "")
                .replaceFirst("[^\\p{L}\\p{N}]+" + called + "([^\\p{L}\\p{N}]*)$", "$1");
    }

    private static Answer classify(String text, boolean walk) {
        String reply = CompanionConversation.normalize(text).replaceFirst("^ну ", "");
        if (!text.contains("?")) {
            if (AGREED.matcher(reply).matches() || walk && LED.matcher(reply).matches()) {
                return Answer.AGREED;
            }
            if (reply.matches("нет|неа|не надо|не хочу|не сейчас|да но не сейчас|потом|в другой раз|передумал(?:а)?")) {
                return Answer.REFUSED;
            }
        }
        return Answer.UNRELATED;
    }
}
