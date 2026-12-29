package dev.aicompanion;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.random.RandomGenerator;

/**
 * Battle shouts: a very short ready exclamation after a kill of his or a sharp change of mood, no model request. The server only
 * says what happened (CompanionShouts); the words are picked here, on the client, which knows «Мат в речи». No Minecraft classes,
 * so a GameTest checks it.
 */
public final class CompanionShoutLines {
    /** Prefix of the server's shout on the observation channel, followed by the {@link Kind}; it never reaches the chat or the model. */
    public static final String MARK = "[~]";
    private static final int REMEMBERED = 8;

    public enum Kind {
        // No gender in these: «Чешуйница» and «Ведьма» get them too.
        KILL(List.of("Есть!", "Минус один!", "Отдыхай!", "Есть контакт!", "Следующий!", "Сделано!", "Так-то!", "Спи спокойно!",
                "Убрано!", "Вычеркнуто!", "Не благодари!", "Оформлено!", "Приём окончен!", "Раз и всё!", "Бац и всё!"),
                List.of("Нихуя я могу!", "Заебись вышло!", "Пиздец котёнку!")),
        CREEPER(List.of("Не бахнул!", "Шипи теперь!", "Минус фейерверк!", "Сапёр отработал!"), List.of("Хуй, а не взрыв!")),
        SKELETON(List.of("Кости врозь!", "Отстрелялся!", "Собаке косточка!", "Лучник кончился!"), List.of("Отстрелялся, блядь!")),
        SPIDER(List.of("Тапком его!", "Минус паучок!", "Ножки кончились!", "Паутина осиротела!"), List.of("Восемь ног, нихуя толку!")),
        ENDERMAN(List.of("Не смотри так!", "Допрыгался!", "Телепорт не помог!", "Длинный сложился!"), List.of("Доскакался, блядь!")),
        BLAZE(List.of("Потушен!", "Минус обогреватель!", "Отгорел своё!", "Пожарные не нужны!"), List.of("Догорел нахуй!")),
        WITCH(List.of("Зелья кончились!", "Ведьма всё!", "Метла свободна!", "Варить некому!"), List.of("Наколдовалась, блядь!")),
        BABY(List.of("Мелкий, а злой!", "Мал да удал!", "Шустрый был!", "Отбегался, шустрик!"), List.of("Мелкий, блядь, шустрый!")),
        MANY(List.of("Пачкой!", "Оптом дешевле!", "Всех разом!", "Двойная порция!", "Комбо!"), List.of("Охуеть, пачкой!")),
        LOW_HEALTH(List.of("Еле-еле!", "На зубах вытянул!", "Чуть не лёг!", "Живой, вроде!"), List.of("Бля, еле живой!")),
        SAVED(List.of("Не трогай друга!", "Руки прочь!", "Прикрыл, живи!", "Моего не бить!"), List.of("Нехуй друга бить!")),
        FIGHT_OVER(List.of("Всё, отбились!", "Ну и замес!", "Чисто, выдыхаем!", "Кто следующий? Никто!"), List.of("Ёбаный в рот, отбились!")),
        ALARM(List.of("Ой-ой-ой!", "Мамочки!", "Так, плохо дело!", "Это уже не смешно!"), List.of("Бля, бля, бля!")),
        RELIEF(List.of("Фух, пронесло!", "Ох, отпустило!", "Живём!", "Ладно, дышим!", "Было близко!"), List.of("Фух, нихуя себе!"));

        private final List<String> clean, swearing;

        Kind(List<String> clean, List<String> swearing) { this.clean = clean; this.swearing = swearing; }

        public List<String> clean() { return clean; }
        public List<String> swearing() { return swearing; }
        /** A kill has the general kill words to fall back on; a mood has only its own. */
        private boolean kill() { return switch (this) {
            case KILL, CREEPER, SKELETON, SPIDER, ENDERMAN, BLAZE, WITCH, BABY, MANY, LOW_HEALTH, SAVED -> true;
            case FIGHT_OVER, ALARM, RELIEF -> false;
        }; }
    }

    /** The last lines said, the oldest first. */
    private final Deque<String> recent = new ArrayDeque<>();

    /** The kind of a shout on the channel, or null for anything else. */
    public static Kind parse(String observation) {
        if (observation == null || !observation.startsWith(MARK)) return null;
        String name = observation.substring(MARK.length());
        for (Kind kind : Kind.values()) if (kind.name().equals(name)) return kind;
        return null;
    }

    /** A line of this kind not among the last eight; for a kill, else a general one; null when there is none. */
    public String pick(Kind kind, boolean swearing, RandomGenerator random) {
        var fresh = fresh(kind, swearing);
        if (fresh.isEmpty() && kind.kill()) fresh = fresh(Kind.KILL, swearing);
        if (fresh.isEmpty()) return null;
        String line = fresh.get(random.nextInt(fresh.size()));
        recent.addLast(line);
        while (recent.size() > REMEMBERED) recent.removeFirst();
        return line;
    }

    private List<String> fresh(Kind kind, boolean swearing) {
        var lines = new ArrayList<>(kind.clean);
        if (swearing) lines.addAll(kind.swearing);
        lines.removeAll(recent);
        return lines;
    }
}
