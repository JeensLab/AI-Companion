package dev.aicompanion.entity;

import dev.aicompanion.CompanionTime;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;

/**
 * «Сколько до рассвета?», «какая луна?», «когда кончится дождь?», «сколько я не спал?»: answered on the server from what the player
 * could see or count himself, with no model and nothing changed. The world's weather countdown is never read.
 */
public final class CompanionWorldClock {
    /** The plan-step name of the local command «companion world_clock <topic>»; the model never asks it. */
    public static final String ACTION = "world_clock";

    public enum Topic { DAWN, MORNING, SUNSET, NIGHT, TIME, MOON, RAIN, SLEEP }

    private static final long DAY = 24000;
    /** Where the parts of the day begin; GameContext.timeOfDay names them by the same numbers. */
    private static final long SUNSET = 12000, NIGHT = 13000, DAWN = 23000;
    /** «Уже утро» until noon, later the question is about the next one. */
    private static final long NOON = 6000;
    /** PhantomSpawner: none before three whole days without sleep. */
    private static final int PHANTOMS_AFTER = 72000;
    private static final String[] MOONS = {"полнолуние", "убывающая луна, почти полная", "последняя четверть", "убывающий серп",
            "новолуние", "растущий серп", "первая четверть", "растущая луна, почти полная"};

    /**
     * What the answer is made of. {@code noDayDimension}: «в Незере», «в Краю»… where the sky has no day and night, null elsewhere;
     * {@code canSleep}: the bed would take him right now; {@code sky}: what falls here when the weather is bad;
     * {@code weatherCycle}: a night slept through ends the rain only with it on.
     */
    public record Facts(long dayTime, String noDayDimension, boolean clockRuns, boolean raining, Biome.Precipitation sky,
                        boolean canSleep, boolean weatherCycle, int sleepless, int sinceDeath, boolean phantomsOn, boolean peaceful) { }

    private CompanionWorldClock() { }

    public static String timeOfDay(long dayTime) {
        long tick = Math.floorMod(dayTime, DAY);
        return tick < SUNSET ? "день" : tick < NIGHT ? "закат" : tick < DAWN ? "ночь" : "рассвет";
    }

    /** Called on the server thread. */
    public static String answer(ServerPlayer player, Topic topic) {
        var stats = player.getStats();
        // Never dead: both counts run from the first tick, and only a bed could have reset the one of sleep.
        int sinceDeath = stats.getValue(Stats.CUSTOM.get(Stats.DEATHS)) == 0 ? Integer.MAX_VALUE : stats.getValue(Stats.CUSTOM.get(Stats.TIME_SINCE_DEATH));
        return answer(topic, facts(player.serverLevel(), player.blockPosition(), stats.getValue(Stats.CUSTOM.get(Stats.TIME_SINCE_REST)), sinceDeath));
    }

    public static Facts facts(ServerLevel level, BlockPos pos, int sleepless, int sinceDeath) {
        String noDay = !level.dimensionType().hasFixedTime() ? null
                : level.dimension() == Level.NETHER ? "В Незере" : level.dimension() == Level.END ? "В Краю" : "Здесь";
        return new Facts(level.getDayTime(), noDay, level.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT),
                level.isRaining(), level.getBiome(pos).value().getPrecipitationAt(pos), noDay == null && !level.isDay(),
                level.getGameRules().getBoolean(GameRules.RULE_WEATHER_CYCLE), sleepless, sinceDeath,
                level.getGameRules().getBoolean(GameRules.RULE_DOINSOMNIA), level.getDifficulty() == Difficulty.PEACEFUL);
    }

    public static String answer(Topic topic, Facts facts) {
        return switch (topic) {
            case DAWN, MORNING, SUNSET, NIGHT, TIME -> clock(topic, facts);
            case MOON -> moon(facts);
            case RAIN -> weather(facts);
            case SLEEP -> sleepless(facts);
        };
    }

    private static String clock(Topic topic, Facts facts) {
        if (facts.noDayDimension() != null) return facts.noDayDimension() + " нет дня и ночи: ни рассвета, ни заката тут не будет.";
        long tick = Math.floorMod(facts.dayTime(), DAY);
        String now = timeOfDay(tick);
        if (!facts.clockRuns()) return "Время стоит, смена дня и ночи выключена: сейчас " + now + ".";
        // The clock of the game: tick 0 is six in the morning, a thousand ticks an hour.
        String hour = String.format(java.util.Locale.ROOT, "%d:%02d", (tick / 1000 + 6) % 24, tick % 1000 * 60 / 1000);
        return switch (topic) {
            case DAWN -> tick >= DAWN ? "Уже рассвет." : "Сейчас " + now + ". " + until("рассвета", DAWN, tick);
            case MORNING -> tick < NOON ? "Уже утро." : "Сейчас " + now + ". " + until("утра", DAY, tick);
            case SUNSET -> tick >= SUNSET && tick < NIGHT ? "Уже закат. " + until("ночи", NIGHT, tick)
                    : "Сейчас " + now + ". " + until("заката", SUNSET, tick);
            case NIGHT -> (tick >= NIGHT && tick < DAWN ? "Уже ночь. " + until("рассвета", DAWN, tick)
                    : "Сейчас " + now + ". " + until("ночи", NIGHT, tick)) + (facts.canSleep() ? " Лечь спать уже можно." : "");
            case TIME -> "Сейчас " + hour + " по игровым часам, " + now + ". " + (tick < SUNSET ? until("заката", SUNSET, tick)
                    : tick < NIGHT ? until("ночи", NIGHT, tick) : tick < DAWN ? until("рассвета", DAWN, tick) : until("утра", DAY, tick));
            case MOON, RAIN, SLEEP -> throw new IllegalArgumentException(topic.name());
        };
    }

    /** «До рассвета 5 минут.»: real minutes to the next time the clock shows {@code at}. */
    private static String until(String event, long at, long tick) {
        return "До " + event + " " + minutes(Math.floorMod(at - tick, DAY)) + ".";
    }

    // ponytail: the usual twenty ticks a second and a day of 24000; «/tick rate» or a mod's longer day would want the level's own pace.
    private static String minutes(long ticks) {
        if (ticks < CompanionTime.TICKS_PER_MINUTE) return "меньше минуты";
        long minutes = (ticks + CompanionTime.TICKS_PER_MINUTE / 2) / CompanionTime.TICKS_PER_MINUTE;
        return minutes + " " + plural(minutes, "минута", "минуты", "минут");
    }

    private static String moon(Facts facts) {
        if (facts.noDayDimension() != null) return facts.noDayDimension() + " луны не видно.";
        int phase = (int) Math.floorMod(Math.floorDiv(facts.dayTime(), DAY), 8L);
        int nights = (8 - phase) % 8;
        String said = "Луна сегодня: " + MOONS[phase] + ".";
        if (!facts.clockRuns()) return said + " Время стоит, так что она не сменится.";
        return nights == 0 ? said : said + " Полнолуние через " + nights + " " + plural(nights, "ночь", "ночи", "ночей") + ".";
    }

    private static String weather(Facts facts) {
        if (facts.noDayDimension() != null) return facts.noDayDimension() + " дождей не бывает.";
        if (!facts.raining()) return "Дождя сейчас нет. Когда пойдёт, не знаю: заранее этого не видно.";
        String now = switch (facts.sky()) {
            case RAIN -> "Сейчас идёт дождь.";
            case SNOW -> "Сейчас идёт снег.";
            case NONE -> "Сейчас пасмурно, но тут не льёт.";
        };
        return now + " Когда кончится, не знаю: заранее этого не видно." + (facts.canSleep() && facts.weatherCycle() ? " Можно переждать сном." : "");
    }

    private static String sleepless(Facts facts) {
        long days = facts.sleepless() / DAY;
        String count = days + " " + plural(days, "игровой день", "игровых дня", "игровых дней") + ".";
        // Player.die resets the count too: unless he has lived longer than it, the last reset may be a death and not a bed.
        String said = facts.sinceDeath() > facts.sleepless() ? "Ты не спал " + (days == 0 ? "меньше суток." : count)
                : "После сна или смерти " + (days == 0 ? "прошло меньше суток." : plural(days, "прошёл ", "прошло ", "прошло ") + count);
        if (facts.noDayDimension() != null) return said + " " + facts.noDayDimension() + " фантомы не появляются.";
        if (!facts.phantomsOn()) return said + " Фантомы в этом мире выключены.";
        if (facts.peaceful()) return said + " Сложность мирная, фантомов не будет.";
        if (facts.sleepless() < PHANTOMS_AFTER)
            return said + " Фантомы прилетают с трёх суток без сна: до этого " + minutes(PHANTOMS_AFTER - facts.sleepless()) + ".";
        return said + " Трое суток уже прошли: ночью под открытым небом могут прилететь фантомы, пора поспать.";
    }

    private static String plural(long count, String one, String few, String many) {
        long last = count % 10, two = count % 100;
        return last == 1 && two != 11 ? one : last >= 2 && last <= 4 && (two < 12 || two > 14) ? few : many;
    }
}
