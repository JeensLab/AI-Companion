package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.entity.CompanionMarkers;
import dev.aicompanion.entity.CompanionWorldClock;
import dev.aicompanion.entity.CompanionWorldClock.Facts;
import dev.aicompanion.entity.CompanionWorldClock.Topic;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.level.biome.Biome;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Map;

/** «Сколько до рассвета?», луна, погода, сон: answered at once from the world's clock and the player's own count, changing nothing. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionWorldClockTests {
    private static final String COMMAND = "companion world_clock ";

    @GameTest(template = "empty")
    public static void wholeQuestionsAreLocal(GameTestHelper h) {
        Map<String, List<String>> asked = Map.of(
                "dawn", List.of("сколько до рассвета?", "Сколько ещё до рассвета", "Олег, сколько до рассвета", "сколько до рассвета, Олег?",
                        "скажи пожалуйста, сколько там до рассвета осталось?", "когда рассвет", "скоро рассвет?", "а когда уже рассветёт?"),
                "morning", List.of("сколько до утра?", "скоро утро"),
                "sunset", List.of("сколько до заката", "когда сядет солнце?"),
                "night", List.of("сколько до ночи?", "сколько до темноты, пожалуйста", "скоро ночь?", "когда стемнеет"),
                "time", List.of("который час?", "Олег, который сейчас час", "сколько времени?"),
                "moon", List.of("какая сегодня луна?", "какая луна", "когда полнолуние", "сколько до полнолуния"),
                "rain", List.of("сколько до дождя?", "когда кончится дождь", "когда уже дождь закончится?", "скоро дождь?"),
                "sleep", List.of("сколько я не спал?", "сколько дней я уже не спал", "будут ли фантомы?", "Олег, скоро фантомы?"));
        asked.forEach((topic, phrases) -> {
            for (String phrase : phrases) {
                String command = route(phrase, List.of());
                h.assertTrue((COMMAND + topic).equals(command), "«" + phrase + "» went to " + command);
                h.assertTrue(!CompanionLocalCommands.cancelsPlans(command), "A question drops the plans in the queue: " + command);
            }
        });
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void longerAndLookAlikePhrasesAreNotTheQuestion(GameTestHelper h) {
        for (String phrase : List.of("разбуди до рассвета", "разбуди меня перед рассветом", "жди до рассвета", "подожди до утра", "копай до заката",
                "сколько до рассвета и добудь дерево", "когда рассвет, пойдем копать", "скоро ночь, иди домой", "сколько до деревни?",
                "не говори, сколько до рассвета", "я не спрашивал, когда рассвет", "не скоро ночь", "сколько до рассвета блоков",
                "сколько времени плавить железо", "какая луна красивая", "когда кончится дождь, пойдем в шахту", "сколько я не спал бы",
                "сколько дней я тебя не видел", "веди к рассвету", "сколько до метки рассвет"))
            h.assertTrue(!route(phrase, List.of()).startsWith(COMMAND), "«" + phrase + "» was swallowed: " + route(phrase, List.of()));
        // A marker he named «Рассвет»: the walk stays the walk, and «сколько до» it is not taken for the sky's.
        List<String> markers = List.of("рассвет");
        h.assertTrue("companion place go рассвет".equals(route("иди к рассвету", markers)), "The walk: " + route("иди к рассвету", markers));
        h.assertTrue(!route("сколько до рассвета?", markers).startsWith(COMMAND), "The marker's name was taken for the dawn");
        h.assertTrue((COMMAND + "dawn").equals(route("когда рассвет?", markers)), "«когда» is never the marker");
        h.assertTrue((COMMAND + "sunset").equals(route("сколько до заката", markers)), "Another marker's name hides the sunset");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void theClockCountsRealMinutes(GameTestHelper h) {
        said(h, Topic.DAWN, at(1000), "Сейчас день. До рассвета 18 минут.");
        said(h, Topic.DAWN, at(22999), "Сейчас ночь. До рассвета меньше минуты.");
        said(h, Topic.DAWN, at(23000), "Уже рассвет.");
        // Past midnight of the fifth day: the next dawn is a whole day off but for what has gone.
        said(h, Topic.DAWN, at(5 * 24000 + 18000), "Сейчас ночь. До рассвета 4 минуты.");
        said(h, Topic.MORNING, at(0), "Уже утро.");
        said(h, Topic.MORNING, at(23999), "Сейчас рассвет. До утра меньше минуты.");
        said(h, Topic.NIGHT, at(11800), "Сейчас день. До ночи 1 минута.");
        said(h, Topic.NIGHT, at(13000), "Уже ночь. До рассвета 8 минут. Лечь спать уже можно.");
        said(h, Topic.SUNSET, at(12000), "Уже закат. До ночи меньше минуты.");
        said(h, Topic.SUNSET, at(13000), "Сейчас ночь. До заката 19 минут.");
        said(h, Topic.TIME, at(8000), "Сейчас 14:00 по игровым часам, день. До заката 3 минуты.");
        said(h, Topic.TIME, at(18000), "Сейчас 0:00 по игровым часам, ночь. До рассвета 4 минуты.");
        said(h, Topic.DAWN, new Facts(18000, null, false, false, Biome.Precipitation.RAIN, true, 0, true, false),
                "Время стоит, смена дня и ночи выключена: сейчас ночь.");
        Facts nether = new Facts(1000, "В Незере", true, true, Biome.Precipitation.NONE, false, 0, true, false);
        said(h, Topic.DAWN, nether, "В Незере нет дня и ночи: ни рассвета, ни заката тут не будет.");
        said(h, Topic.MOON, nether, "В Незере луны не видно.");
        said(h, Topic.RAIN, nether, "В Незере дождей не бывает.");
        said(h, Topic.SLEEP, nether, "Ты не спал меньше суток. В Незере фантомы не появляются.");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void theMoonCountsNightsToTheFullOne(GameTestHelper h) {
        said(h, Topic.MOON, at(13000), "Луна сегодня: полнолуние.");
        said(h, Topic.MOON, at(24000 + 1000), "Луна сегодня: убывающая луна, почти полная. Полнолуние через 7 ночей.");
        said(h, Topic.MOON, at(4 * 24000), "Луна сегодня: новолуние. Полнолуние через 4 ночи.");
        said(h, Topic.MOON, at(15 * 24000), "Луна сегодня: растущая луна, почти полная. Полнолуние через 1 ночь.");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void rainGivesNoTimeAndSleepCountsDays(GameTestHelper h) {
        said(h, Topic.RAIN, at(1000), "Дождя сейчас нет. Когда пойдёт, не знаю: заранее этого не видно.");
        said(h, Topic.RAIN, new Facts(1000, null, true, true, Biome.Precipitation.RAIN, false, 0, true, false),
                "Сейчас идёт дождь. Когда кончится, не знаю: заранее этого не видно.");
        said(h, Topic.RAIN, new Facts(14000, null, true, true, Biome.Precipitation.SNOW, true, 0, true, false),
                "Сейчас идёт снег. Когда кончится, не знаю: заранее этого не видно. Можно переждать сном.");
        said(h, Topic.SLEEP, slept(46800, true, false), "Ты не спал 1 игровой день. Фантомы прилетают с трёх суток без сна: до этого 21 минута.");
        said(h, Topic.SLEEP, slept(130000, true, false),
                "Ты не спал 5 игровых дней. Трое суток уже прошли: ночью под открытым небом могут прилететь фантомы, пора поспать.");
        said(h, Topic.SLEEP, slept(72000, false, false), "Ты не спал 3 игровых дня. Фантомы в этом мире выключены.");
        said(h, Topic.SLEEP, slept(100, true, true), "Ты не спал меньше суток. Сложность мирная, фантомов не будет.");
        h.succeed();
    }

    /** On the server, from the player's own world and statistic, with a walk under way: it goes on. */
    @GameTest(template = "large_search", timeoutTicks = 600)
    public static void askingLeavesTheOrderRunning(GameTestHelper h) {
        for (int x = 1; x <= 95; x++) for (int z = 1; z <= 15; z++) h.setBlock(new BlockPos(x, 0, z), net.minecraft.world.level.block.Blocks.STONE);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), 8, 1, 8);
        ServerPlayer owner = h.makeMockServerPlayerInLevel();
        BlockPos stand = h.absolutePos(new BlockPos(5, 1, 8));
        owner.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        c.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        CompanionMarkers.get(h.getLevel().getServer()).add(owner.getUUID(), "дача", h.getLevel().dimension(), h.absolutePos(new BlockPos(80, 1, 8)), 1);
        h.assertTrue(CompanionEvents.executeAction(owner, "go_to_place", "даче", 1).success(), "The walk was refused");
        owner.getStats().setValue(owner, Stats.CUSTOM.get(Stats.TIME_SINCE_REST), 50000);
        h.runAfterDelay(20, () -> {
            String before = CompanionEvents.executeAction(owner, "where_going", "", 1).message();
            h.assertTrue(before.startsWith("К метке «дача», "), "Not walking yet: " + before);
            for (Topic topic : Topic.values()) h.assertTrue(!CompanionWorldClock.answer(owner, topic).isBlank(), "No answer for " + topic);
            String sleepless = CompanionWorldClock.answer(owner, Topic.SLEEP);
            h.assertTrue(sleepless.startsWith("Ты не спал 2 игровых дня."), "The player's statistic: " + sleepless);
            String after = CompanionEvents.executeAction(owner, "where_going", "", 1).message();
            h.assertTrue(before.equals(after), "The question changed the walk: " + before + " -> " + after);
            h.succeed();
        });
    }

    private static String route(String phrase, List<String> markers) {
        return String.valueOf(CompanionLocalCommands.route(phrase, "Олег", markers, true));
    }

    private static Facts at(long dayTime) {
        boolean dark = Math.floorMod(dayTime, 24000L) >= 12542 && Math.floorMod(dayTime, 24000L) <= 23459;
        return new Facts(dayTime, null, true, false, Biome.Precipitation.RAIN, dark, 0, true, false);
    }

    private static Facts slept(int ticks, boolean phantoms, boolean peaceful) {
        return new Facts(1000, null, true, false, Biome.Precipitation.RAIN, false, ticks, phantoms, peaceful);
    }

    private static void said(GameTestHelper h, Topic topic, Facts facts, String expected) {
        String answer = CompanionWorldClock.answer(topic, facts);
        h.assertTrue(expected.equals(answer), topic + " at " + facts.dayTime() + ": " + answer);
    }
}
