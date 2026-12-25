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
    /** No plan of the player's is under way and the model answers nothing: the client looks at its queue; tests set their own. */
    public static volatile BooleanSupplier idle = () -> true;
    /** This long after the model's words the next «что дальше?» goes on with them. */
    private static final long TALK_SECONDS = 60;
    private static volatile long spokeAt = System.nanoTime() - TALK_SECONDS * 1_000_000_000L;

    private static final Pattern NEXT = Pattern.compile("(?U)(?:(?:ну|и|а|так|ладно|хорошо|ок|окей)[\\s,]+)*(?:"
            + "что(?:\\s+(?:нам|мне|мы|будем|теперь|делать|делаем|сделать)){0,3}\\s+дальше(?:\\s+(?:нам|мне|мы|будем|делать|делаем|сделать)){0,3}"
            + "|что(?:\\s+(?:нам|мне|мы))?\\s+теперь(?:\\s+(?:нам|мне|мы|будем))?\\s+(?:делать|делаем)|дальше\\s+что)[\\s?!.…]*");
    private static final Pattern NEEDED = Pattern.compile("(?U)(?:(?:ну|и|а|так|скажи|подскажи)[\\s,]+)*(?=.*\\b(?:нужно|надо|не\\s+хватает|осталось)\\b)"
            + "(?:что|чего)(?:\\s+(?:нам|мне|тебе|еще|теперь|нужно|надо|не\\s+хватает|осталось|сделать|собрать|добыть))+[\\s,]+"
            + "(?:(?:для|до)\\s+(?:(?:похода|дороги|пути)\\s+(?:в|на|до)\\s+)?|(?:в|на)\\s+"
            + "|чтобы\\s+(?:(?:нам|мне|мы)\\s+)?(?:(?:попасть|пойти|сходить|войти|дойти|добраться|отправиться)\\s+(?:в|на|до)|убить|победить|завалить|одолеть)\\s+)"
            + "(?:(?<end>край|края|энда?)|(?<nether>незера?|ада?|нижний\\s+мир|нижнего\\s+мира)|(?<dragon>(?:эндер[\\s-]*)?дракона(?:\\s+края)?))[\\s?!.…]*");

    private CompanionRoadSpeech() { }

    /** The model has just said something ({@link CompanionMemoryFlow}). */
    static void modelSpoke() { spokeAt = System.nanoTime(); }

    /** As at the start of the game: tests leave no talk behind for one another. */
    public static void forgetTalk() { spokeAt = System.nanoTime() - TALK_SECONDS * 1_000_000_000L; }

    /** The command of the question, null for any other message. {@code said}: in lower case, without «ё» and without his name. */
    static String parse(String said) { return parse(said, (System.nanoTime() - spokeAt) / 1_000_000_000L); }

    /** {@code sinceModel}: seconds since the model's last words. */
    public static String parse(String said, long sinceModel) {
        String command = "companion " + CompanionWhereGoing.ACTION + " " + CompanionRoad.ASKED;
        if (NEXT.matcher(said).matches()) return idle.getAsBoolean() && sinceModel >= TALK_SECONDS ? command : null;
        var needed = NEEDED.matcher(said);
        if (!needed.matches()) return null;
        return command + " " + (needed.group("end") != null ? CompanionRoad.END : needed.group("nether") != null ? CompanionRoad.NETHER : CompanionRoad.DRAGON);
    }
}
