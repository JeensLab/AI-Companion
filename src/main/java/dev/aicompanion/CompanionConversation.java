package dev.aicompanion;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Pattern;

/** Local admission/deduplication policy, shared by the client and deterministic tests. No model call to decide to talk. */
public final class CompanionConversation {
    public static final int MIN_GAP = 20 * 60, MAX_GAP = 20 * 120;
    public static final int MIN_PAUSE = 20 * 15, MAX_PAUSE = 20 * 30;
    public static final int ANSWER_WAIT = 20 * 90;
    /** What is going on sets how soon he opens a topic of his own: never in a fight, soon on the road or in a mine. */
    public enum Scene { FIGHT, TRAVEL, MINE, IDLE, WORK }
    /** What becomes of an idle murmur: nothing, a line in chat only, or a line in chat and in his voice. */
    public enum Delivery { DROP, CHAT, VOICE }
    /** An idle murmur is a short remark, not a speech. */
    public static final int MURMUR_WORDS = 15;
    private static final Pattern DIGIT = Pattern.compile("\\p{N}");
    private static final Pattern SENTENCE = Pattern.compile("[^.!?…]+[.!?…]*");
    private long nextOpportunity;
    private int intervalPercent = 100;
    private long quietUntil;
    private boolean awaitingAnswer;
    private long answerUntil;
    private boolean unansweredQuestion;
    private long lastTalk;
    private int talkJitter;
    private long revision;
    private int observation;
    private int urgentSerial;
    private long urgentSince;
    private int takenSerial, retriedSerial;
    private long takenSince;
    private final Deque<String> recent = new ArrayDeque<>();
    private record JokeTopic(long tick, Set<String> words) {}
    private final Deque<JokeTopic> jokes = new ArrayDeque<>();
    private static final Pattern JOKE = Pattern.compile("(?U)\\b(?:анекдот|шутк|шуток|байк|прикол)\\p{L}*");

    /** Prefix the server puts on a HIGH event so the client can tell it from ordinary observations; it never reaches the model. */
    public static final String URGENT_MARK = "[!]";
    /** How long an urgent remark may wait for the player to be able to hear it, and how old one may be when first seen. */
    public static final int URGENT_TTL = 20 * 60, URGENT_FRESH = 400;

    /** Prefix of his own ready words (instant lines): said as they are, never sent to the model. A warning has both marks, urgent first. */
    public static final String LINE_MARK = "[=]";
    /** How old a warning may be when the client first sees it: a creeper's fuse is a second and a half. */
    public static final int WARNING_FRESH = 40;

    public static boolean isUrgent(String text) { return text != null && text.startsWith(URGENT_MARK); }
    public static String stripUrgent(String text) { return isUrgent(text) ? text.substring(URGENT_MARK.length()).stripLeading() : text; }
    public static boolean isLine(String text) { return text != null && stripUrgent(text).startsWith(LINE_MARK); }
    /** A warning (creeper, TNT) is said at once, over pauses, a fight and an open question; never held like an urgent fact. */
    public static boolean isWarning(String text) { return isUrgent(text) && isLine(text); }
    public static String stripLine(String text) { return isLine(text) ? stripUrgent(text).substring(LINE_MARK.length()).stripLeading() : stripUrgent(text); }
    /** A murmur out of earshot is not lost, only unvoiced; the player can still read it. */
    public static Delivery decide(boolean safe, boolean audible, boolean screenOpen, boolean paused) {
        return decide(safe, audible, screenOpen, paused, true);
    }
    /** With short murmurs off the line is voiced within earshot and lost out of it, as before the murmur limit. */
    public static Delivery decide(boolean safe, boolean audible, boolean screenOpen, boolean paused, boolean shortMurmurs) {
        if (!safe || screenOpen || paused) return Delivery.DROP;
        return audible ? Delivery.VOICE : shortMurmurs ? Delivery.CHAT : Delivery.DROP;
    }
    /** At most {@link #MURMUR_WORDS} words and no digit anywhere, which also rules out coordinates. */
    public static boolean fitsMurmur(String text) {
        if (text == null || text.isBlank() || DIGIT.matcher(text).find()) return false;
        return text.strip().split("\\s+").length <= MURMUR_WORDS;
    }
    /** The murmur as it is, or its longest opening of whole sentences that fits; null when not even the first sentence does. */
    public static String fitMurmur(String text, boolean shortMurmurs) {
        if (shortMurmurs) return fitMurmur(text);
        return text == null || text.isBlank() ? null : text.strip();
    }
    public static String fitMurmur(String text) {
        if (fitsMurmur(text)) return text.strip();
        if (text == null) return null;
        StringBuilder kept = new StringBuilder();
        var sentences = SENTENCE.matcher(text);
        while (sentences.find()) {
            String candidate = kept + sentences.group();
            if (!fitsMurmur(candidate)) break;
            kept.setLength(0); kept.append(candidate);
        }
        return kept.isEmpty() ? null : kept.toString().strip();
    }
    public static int gap(int jitter) { return MIN_GAP + Math.floorMod(jitter, MAX_GAP - MIN_GAP + 1); }
    /** The pause between his own remarks scaled by the player's setting; 100 percent is the pause as designed. */
    public static int gap(int jitter, int percent) { return scaled(gap(jitter), percent); }
    private static int scaled(int ticks, int percent) { return (int) Math.min(Integer.MAX_VALUE, (long) ticks * percent / 100); }
    public static Scene scene(boolean fighting, boolean underground, boolean travelling, boolean working, long idleTicks) {
        if (fighting) return Scene.FIGHT;
        if (underground) return Scene.MINE;
        if (travelling) return Scene.TRAVEL;
        // Idle for a long while is when a friend starts talking; a minute of standing still is not yet.
        return working || idleTicks < 20 * 60 ? Scene.WORK : Scene.IDLE;
    }
    /** The pause before a topic of his own: the scene's minimum and up to a minute more. */
    public static int topicGap(Scene scene, int jitter, int percent) { return scaled(topicGap(scene, jitter), percent); }
    public static int topicGap(Scene scene, int jitter) {
        int minimum = switch (scene) {
            case FIGHT -> Integer.MAX_VALUE;
            case TRAVEL -> 20 * 60;
            case MINE -> 20 * 75;
            case IDLE -> 20 * 90;
            // At work the work itself gives remarks every one to two minutes; a topic of his own comes rarely.
            case WORK -> 20 * 180;
        };
        return scene == Scene.FIGHT ? minimum : minimum + Math.floorMod(jitter, MAX_GAP - MIN_GAP + 1);
    }
    public void setIntervalPercent(int percent) { intervalPercent = percent; }
    public void reset(long now, int jitter) {
        recent.clear(); jokes.clear(); awaitingAnswer = false; unansweredQuestion = false; answerUntil = 0; observation = 0;
        urgentSerial = 0; takenSerial = 0; retriedSerial = 0; nextOpportunity = now + gap(jitter, intervalPercent); talked(now, jitter); activity(now, jitter);
    }
    // Normal conversation needs a short pause, not another full initiative interval after every answer.
    public void activity(long now, int jitter) { revision++; quietUntil = now + MIN_PAUSE + Math.floorMod(jitter, MAX_PAUSE - MIN_PAUSE + 1); }
    public void playerMessage(long now, int jitter) { awaitingAnswer = false; unansweredQuestion = false; talked(now, jitter); activity(now, jitter); }
    /** The player's word or a topic of his own starts the pause before his next topic; remarks on events do not. */
    public void talked(long now, int jitter) { lastTalk = now; talkJitter = jitter; }
    public boolean ready(long now) {
        expireJokes(now);
        if (awaitingAnswer && now >= answerUntil) awaitingAnswer = false;
        return now >= nextOpportunity && now >= quietUntil && !awaitingAnswer;
    }
    public boolean awaitingAnswer() { return awaitingAnswer; }
    public boolean canAskQuestion() { return !unansweredQuestion; }
    /**
     * Once the scene's pause since the last word of the player or his last topic is over, a topic of his own takes the next free
     * initiative slot, shared with remarks on events: these come every one to two minutes and would never leave a pause of silence.
     * Never in a fight. Over a question the player has not answered he asks nothing, as in remarks on events, but goes on sharing:
     * the topic is then one without a question (review of PR #28: one question in a remark on chests silenced his topics for good).
     */
    public boolean topicReady(long now, Scene scene) {
        return scene != Scene.FIGHT && ready(now) && now >= lastTalk + topicGap(scene, talkJitter, intervalPercent);
    }
    public long nextOpportunity() { return nextOpportunity; }
    public long revision() { return revision; }
    public void trackObservation(int serial) { observation = serial; }
    public boolean newObservation(int serial) { return serial != 0 && serial != observation; }
    /** Consume skipped events too. A busy player never leaves a deferred conversation backlog. */
    public boolean takeObservation(int serial, long age, long now, boolean safe, boolean busy, int jitter) {
        if (!newObservation(serial)) return false;
        observation = serial;
        // Entity metadata can arrive a few client ticks ahead of the next world-time update.
        if (age < -20 || age > 400 || !safe || busy || !ready(now)) return false;
        nextOpportunity = now + gap(jitter, intervalPercent); activity(now, jitter); return true;
    }
    /** An urgent remark ignores the quiet window and an open question, and stays pending until it can be spoken or expires. */
    public boolean takeObservation(int serial, long age, long now, boolean safe, boolean busy, int jitter, boolean urgent) {
        if (!urgent) return takeObservation(serial, age, now, safe, busy, jitter);
        if (!newObservation(serial)) return false;
        observation = serial;
        if (age < -20 || age > URGENT_TTL) return false;
        urgentSerial = serial; urgentSince = now - age;
        return takePendingUrgent(now, safe, busy, jitter);
    }
    /** A warning is taken while fresh, whatever else is waiting; a pending urgent fact stays pending. */
    public boolean takeWarning(int serial, long age) {
        if (!newObservation(serial)) return false;
        observation = serial;
        return age >= -20 && age <= WARNING_FRESH;
    }
    public int urgentPending() { return urgentSerial; }
    /** The pending urgent remark, forgotten once it is older than {@link #URGENT_TTL}; takePendingUrgent is not reached while nobody can hear it. */
    public int urgentPending(long now) {
        if (urgentSerial != 0 && now - urgentSince > URGENT_TTL) urgentSerial = 0;
        return urgentSerial;
    }
    /** Never touches awaitingAnswer: an open question stays open while the urgent line is spoken. */
    public boolean takePendingUrgent(long now, boolean safe, boolean busy, int jitter) {
        if (urgentSerial == 0) return false;
        if (now - urgentSince > URGENT_TTL) { urgentSerial = 0; return false; }
        if (!safe || busy) return false;
        takenSerial = urgentSerial; takenSince = urgentSince;
        urgentSerial = 0; nextOpportunity = now + gap(jitter, intervalPercent); activity(now, jitter); return true;
    }
    /** A lost urgent reply (failed request, empty answer, nobody to hear it) gets one more try per remark while the remark is fresh; a newer pending remark wins. */
    public boolean retryUrgent(long now) {
        if (takenSerial == 0 || takenSerial == retriedSerial || urgentSerial != 0 || now - takenSince > URGENT_TTL) return false;
        urgentSerial = takenSerial; urgentSince = takenSince; retriedSerial = takenSerial; return true;
    }
    /** The first snapshot after entering the world is not replayed, except a fresh urgent remark. */
    public void firstSight(int serial, long age, long now, boolean urgent) {
        observation = serial;
        if (urgent && serial != 0 && age >= -20 && age <= URGENT_FRESH) { urgentSerial = serial; urgentSince = now - age; }
    }
    public boolean acceptReply(long capturedRevision, String text, boolean safe, boolean busy) {
        return acceptReply(capturedRevision, text, safe, busy, false);
    }
    public boolean acceptReply(long capturedRevision, String text, boolean safe, boolean busy, boolean urgent) {
        return rejection(capturedRevision, text, safe, busy, urgent).isEmpty();
    }
    /** The first reason a reply is refused, in the order the checks run; empty when it is accepted. */
    public String rejection(long capturedRevision, String text, boolean safe, boolean busy, boolean urgent) {
        if (revision != capturedRevision) return "conversation_changed";
        if (!safe) return "not_allowed";
        if (busy) return "busy";
        if (!urgent && awaitingAnswer) return "awaiting_answer";
        // Punctuation-only text is as empty as a blank one: fresh() refuses both, and neither is a repeat.
        if (text == null || normalize(text).isBlank()) return "empty";
        if (text.length() > 260) return "too_long";
        // PR #19 review: after a death the model asked «…рухнул? Живой хоть?» twice and both were dropped; an urgent line is
        // answered anyway, its prompt asks for one question at most.
        if (!urgent && text.chars().filter(c -> c == '?').count() > 1) return "too_many_questions";
        // An ignored question must not silence an urgent line either; its prompt still asks it to ask none.
        if (!urgent && !canAskQuestion() && text.contains("?")) return "unanswered_question";
        if (!urgent && repeatsJoke(text)) return "repeat";
        return fresh(text) ? "" : "repeat";
    }

    private void expireJokes(long now) {
        while (!jokes.isEmpty() && now - jokes.getFirst().tick() > dev.aicompanion.entity.CompanionJokeContext.RECENT_TICKS)
            jokes.removeFirst();
    }

    // Match inflections such as «шахтёра» / «шахтёр» and «факелы» / «факелами».
    // Require a joke cue on both lines so an ordinary tip about mining remains a tip.
    private static Set<String> jokeWords(String normalized) {
        if (!JOKE.matcher(normalized).find()) return Set.of();
        Set<String> keys = new HashSet<>();
        for (String word : normalized.split(" ")) {
            if (word.length() >= 5 && !JOKE.matcher(word).matches()) keys.add(word.substring(0, 5));
        }
        return keys;
    }

    private boolean repeatsJoke(String text) {
        if (jokes.isEmpty()) return false;
        var keys = jokeWords(normalize(text));
        if (keys.size() < 2) return false;
        for (var joke : jokes) if (joke.words().stream().filter(keys::contains).limit(2).count() == 2) return true;
        return false;
    }

    public boolean fresh(String text) {
        String normalized = normalize(text);
        if (normalized.isBlank()) return false;
        for (String old : recent) if (similar(old, normalized)) return false;
        return true;
    }
    /** The same words in another order or with other punctuation: a repeat. Both texts already normalized. */
    static boolean similar(String one, String other) {
        if (one.equals(other)) return true;
        Set<String> words = words(one), previous = words(other), common = new HashSet<>(words);
        common.retainAll(previous);
        return common.size() >= 3 && common.size() >= Math.max(words.size(), previous.size()) * .75;
    }
    public void delivered(String text, long now, int jitter) {
        delivered(text, now, jitter, true);
    }
    private void delivered(String text, long now, int jitter, boolean trackQuestion) {
        if (text == null || text.isBlank()) return;
        String normalized = normalize(text);
        expireJokes(now);
        var keys = jokeWords(normalized);
        if (keys.size() >= 2) {
            jokes.addLast(new JokeTopic(now, keys));
            while (jokes.size() > 12) jokes.removeFirst();
        }
        recent.addLast(normalized);
        while (recent.size() > 12) recent.removeFirst();
        // Silence abandons the topic, never grants consent or invites another question.
        if (trackQuestion && text.contains("?")) { awaitingAnswer = true; unansweredQuestion = true; answerUntil = now + ANSWER_WAIT; }
        activity(now, jitter);
    }
    public void initiativeDelivered(String text, long now, int jitter) {
        delivered(text, now, jitter); nextOpportunity = now + gap(jitter, intervalPercent);
    }
    public void activityOffered(String text, long now, int jitter) {
        delivered(text, now, jitter, false); nextOpportunity = now + gap(jitter, intervalPercent);
    }
    static String normalize(String text) {
        return text.toLowerCase(java.util.Locale.ROOT).replace('ё', 'е').replaceAll("[^\\p{L}\\p{N}]+", " ").strip();
    }
    private static Set<String> words(String text) { return new HashSet<>(java.util.List.of(text.split("\\s+"))); }
}
