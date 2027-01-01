package dev.aicompanion.client;

import dev.aicompanion.entity.CompanionRoad;
import dev.aicompanion.entity.CompanionWhereGoing;

import java.util.function.BooleanSupplier;
import java.util.regex.Pattern;

/**
 * «Что дальше?», «что нужно для Края?»: a question about the road to the dragon, answered by {@link CompanionRoad} without the model. Only the
 * whole message counts. A bare «что дальше?» in the middle of a talk with the model, or with a plan in the queue, is about that and stays the model's.
 */
public final class CompanionRoadSpeech {
    /** This long after the model's words the next «что дальше?» goes on with them. */
    private static final long TALK_SECONDS = 60;
    private static final long TALK_NANOS = TALK_SECONDS * 1_000_000_000L;

    private static final Pattern NEXT = Pattern.compile("(?U)(?:(?:ну|и|а|так|ладно|хорошо|ок|окей)[\\s,]+)*(?:"
            + "что(?:\\s+(?:нам|мне|мы|будем|теперь|делать|делаем|сделать)){0,3}\\s+дальше(?:\\s+(?:нам|мне|мы|будем|делать|делаем|сделать)){0,3}"
            + "|что(?:\\s+(?:нам|мне|мы))?\\s+теперь(?:\\s+(?:нам|мне|мы|будем))?\\s+(?:делать|делаем)|дальше\\s+что)[\\s?!.…]*");
    private static final Pattern NEEDED = Pattern.compile("(?U)(?:(?:ну|и|а|так|скажи|подскажи)[\\s,]+)*(?=.*\\b(?:нужно|надо|не\\s+хватает|осталось)\\b)"
            + "(?:что|чего)(?:\\s+(?:нам|мне|тебе|еще|теперь|нужно|надо|не\\s+хватает|осталось|сделать|собрать|добыть))+[\\s,]+"
            + "(?:(?:для|до)\\s+(?:(?:похода|дороги|пути)\\s+(?:в|на|до)\\s+)?|(?:в|на)\\s+"
            + "|чтобы\\s+(?:(?:нам|мне|мы)\\s+)?(?:(?:попасть|пойти|сходить|войти|дойти|добраться|отправиться)\\s+(?:в|на|до)|убить|победить|завалить|одолеть)\\s+)"
            + "(?:(?<end>край|края|энда?)|(?<nether>незера?|ада?|нижний\\s+мир|нижнего\\s+мира)|(?<dragon>(?:эндер[\\s-]*)?дракона(?:\\s+края)?))[\\s?!.…]*");

    private static final CompanionRoadSpeech SHARED = new CompanionRoadSpeech(new RoadSpeechState(() -> true, System::nanoTime));

    private final RoadSpeechState state;

    private CompanionRoadSpeech(RoadSpeechState state) {
        this.state = state;
    }

    /** The one the game uses: its idle check is wired by the client, tests bring their own state instead. */
    public static CompanionRoadSpeech shared() {
        return SHARED;
    }

    /** The client's queue is empty, so a bare «что дальше?» may answer from the road. */
    public void useIdle(BooleanSupplier idle) {
        state.useIdle(idle);
    }

    /** The model has just said something ({@link CompanionMemoryFlow}). */
    public void modelSpoke() {
        state.modelSpoke();
    }

    /** As at the start of the game: tests leave no talk behind for one another. */
    public void forgetTalk() {
        state.forgotTalk(TALK_NANOS);
    }

    /** The command of the question, null for any other message. {@code said}: in lower case, without «ё» and without his name. */
    public String parse(String said) {
        return parse(said, state);
    }

    /** The same with the state the caller keeps: no static clock or queue is read here. */
    public static String parse(String said, RoadSpeechState state) {
        return parse(said, state.idle(), state.sinceModel());
    }

    /** {@code sinceModel}: seconds since the model's last words. */
    public static String parse(String said, boolean idle, long sinceModel) {
        String command = "companion " + CompanionWhereGoing.ACTION + " " + CompanionRoad.ASKED;
        if (NEXT.matcher(said).matches()) return idle && sinceModel >= TALK_SECONDS ? command : null;
        var needed = NEEDED.matcher(said);
        if (!needed.matches()) return null;
        return command + " " + (needed.group("end") != null ? CompanionRoad.END : needed.group("nether") != null ? CompanionRoad.NETHER : CompanionRoad.DRAGON);
    }
}
