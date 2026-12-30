package dev.aicompanion.client;

import dev.aicompanion.entity.CompanionGestures.Kind;

import java.util.regex.Pattern;

/**
 * «Помаши зрителям», «станцуй», «сядь»: shown at once, without the model, which could only promise it. The whole phrase or nothing: «сядь в
 * лодку», «прыгни в воду» and «не танцуй» are not it. No client classes: the chat and the GameTests route a phrase the same way.
 */
public final class CompanionGestureCommands {
    public static final String PREFIX = "companion gesture ";
    /** Whom it is for. */
    private static final String FOR = "(?:\\s+(?:мне|нам|всем|им|(?:для\\s+|перед\\s+)?(?:зрител\\p{L}+|чат\\p{L}*|стрим\\p{L}*|народ\\p{L}*|публик\\p{L}+|камер\\p{L}+)|в\\s+камеру|со\\s+мной))?";
    private static final Pattern WAVE = whole("(?:помаши|маши|махни)(?:-ка)?" + FOR + "(?:\\s+(?:рукой|ручкой|лапкой))?" + FOR);
    private static final Pattern BOW = whole("(?:(?:поклонись|кланяйся|раскланяйся)(?:-ка)?|(?:сделай|отвесь)\\s+поклон)" + FOR);
    private static final Pattern DANCE = whole("(?:(?:станцуй|потанцуй|танцуй|спляши|попляши|пляши)(?:-ка)?|(?:потанцуем|танцевать|покажи\\s+танец))" + FOR + "(?:\\s+(?:что-нибудь|немного|чуть-чуть|танец))?");
    private static final Pattern JUMP = whole("(?:(?:прыгни|попрыгай|подпрыгни|прыгай|попрыгаем)(?:-ка)?)(?:\\s+(?:на\\s+месте|от\\s+радости|пару\\s+раз|несколько\\s+раз|повыше|высоко))?" + FOR);
    private static final Pattern SIT = whole("(?:сядь|садись|присядь|посиди|присаживайся)(?:-ка)?(?:\\s+(?:рядом|тут|здесь|на\\s+землю|на\\s+траву|на\\s+пол|отдохни|передохни|немного))?(?:\\s+(?:со\\s+мной|рядом))?");
    private static final Pattern STAND = whole("встань(?:-ка)?|(?:встань|вставай|поднимись)(?:-ка)?\\s+(?:на\\s+ноги|с\\s+земли|с\\s+пола)|хватит\\s+(?:сидеть|рассиживаться)");

    /** The player is in a boat: «садись» means the seat beside him, not the ground. Set by the client. */
    public static volatile java.util.function.BooleanSupplier playerInBoat = () -> false;

    /** The switch «Жесты по просьбе». GameTests, whose server has no client settings, read it as on or set their own. */
    public static volatile java.util.function.BooleanSupplier on =
            () -> !dev.aicompanion.OpenRouterConfig.SPEC.isLoaded() || dev.aicompanion.OpenRouterConfig.GESTURES.get();

    static String route(String text, String companionName) {
        if (!on.getAsBoolean()) return null;
        String said = CompanionWorkCommands.plain(text, companionName);
        Kind kind = WAVE.matcher(said).matches() ? Kind.WAVE : BOW.matcher(said).matches() ? Kind.BOW : DANCE.matcher(said).matches() ? Kind.DANCE
                : JUMP.matcher(said).matches() ? Kind.JUMP : SIT.matcher(said).matches() ? playerInBoat.getAsBoolean() ? null : Kind.SIT : STAND.matcher(said).matches() ? Kind.NONE : null;
        return kind == null ? null : PREFIX + kind;
    }

    private static Pattern whole(String order) {
        return Pattern.compile("(?U)(?:(?:а|ну|давай|теперь|лучше)[\\s,]+){0,3}(?:" + order + ")(?:[\\s,]+(?:пожалуйста|давай|что\\s+ли))?");
    }

    private CompanionGestureCommands() { }
}
