package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.OpenRouterConfig;
import dev.aicompanion.client.CompanionAbilities;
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
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.neoforged.fml.config.ConfigTracker;
import net.neoforged.fml.config.ModConfigs;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** «Сколько до рассвета?», луна, погода, сон: answered at once from the world's clock and the player's own count, changing nothing. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionWorldClockTests {
    private static final String COMMAND = "companion world_clock ";

    private static final Map<String, List<String>> ASKED = Map.of(
                "dawn", List.of("сколько до рассвета?", "Сколько ещё до рассвета", "Олег, сколько до рассвета", "сколько до рассвета, Олег?",
                        "скажи пожалуйста, сколько там до рассвета осталось?", "когда рассвет", "скоро рассвет?", "а когда уже рассветёт?",
                        "сколько минут до рассвета", "долго ли до рассвета?", "через сколько рассвет", "когда солнце взойдёт?",
                        "не знаешь, сколько до рассвета?", "скажи, когда рассвет.", "когда рассвет?!"),
                "morning", List.of("сколько до утра?", "скоро утро"),
                "sunset", List.of("сколько до заката", "когда сядет солнце?", "когда солнце сядет?"),
                "night", List.of("сколько до ночи?", "сколько до темноты, пожалуйста", "скоро ночь?", "когда стемнеет"),
                "time", List.of("который час?", "Олег, который сейчас час", "сколько времени?", "сколько время"),
                "moon", List.of("какая сегодня луна?", "какая луна", "когда полнолуние", "сколько до полнолуния"),
                "rain", List.of("сколько до дождя?", "когда кончится дождь", "когда уже дождь закончится?", "скоро дождь?", "скоро кончится дождь?"),
                "sleep", List.of("сколько я не спал?", "сколько дней я уже не спал", "будут ли фантомы?", "Олег, скоро фантомы?", "будут ли фантомы сегодня?"));

    @GameTest(template = "empty")
    public static void wholeQuestionsAreLocal(GameTestHelper h) {
        ASKED.forEach((topic, phrases) -> {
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
                "сколько дней я тебя не видел", "веди к рассвету", "сколько до метки рассвет",
                // Said, not asked: an answer to his «Когда идём?», a remark.
                "Когда рассветёт.", "Скоро ночь!", "скоро дождь…", "когда стемнеет, Олег.", "Какая луна!"))
            h.assertTrue(!route(phrase, List.of()).startsWith(COMMAND), "«" + phrase + "» was swallowed: " + route(phrase, List.of()));
        // A marker he named «Рассвет»: the walk stays the walk, and «сколько до» it is not taken for the sky's.
        List<String> markers = List.of("рассвет");
        h.assertTrue("companion place go рассвет".equals(route("иди к рассвету", markers)), "The walk: " + route("иди к рассвету", markers));
        h.assertTrue(!route("сколько до рассвета?", markers).startsWith(COMMAND), "The marker's name was taken for the dawn");
        h.assertTrue((COMMAND + "dawn").equals(route("когда рассвет?", markers)), "«когда» is never the marker");
        h.assertTrue((COMMAND + "sunset").equals(route("сколько до заката", markers)), "Another marker's name hides the sunset");
        for (String[] pair : new String[][] {{"Закат солнца", "сколько до заката солнца?"}, {"Восход солнца", "сколько до восхода солнца"}})
            h.assertTrue(!route(pair[1], List.of(pair[0])).startsWith(COMMAND), "The marker «" + pair[0] + "» was taken for the sky");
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
        said(h, Topic.DAWN, new Facts(18000, null, false, false, Biome.Precipitation.RAIN, true, true, 0, 0, true, false),
                "Время стоит, смена дня и ночи выключена: сейчас ночь.");
        Facts nether = new Facts(1000, "В Незере", true, true, Biome.Precipitation.NONE, false, true, 0, 100, true, false);
        said(h, Topic.DAWN, nether, "В Незере нет дня и ночи: ни рассвета, ни заката тут не будет.");
        said(h, Topic.MOON, nether, "В Незере луны не видно.");
        said(h, Topic.RAIN, nether, "В Незере дождей не бывает.");
        said(h, Topic.SLEEP, nether, "Ты не спал меньше суток. В Незере фантомы не появляются.");
        said(h, Topic.DAWN, new Facts(1000, "В Краю", true, false, Biome.Precipitation.NONE, false, true, 0, 0, true, false),
                "В Краю нет дня и ночи: ни рассвета, ни заката тут не будет.");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void theMoonCountsNightsToTheFullOne(GameTestHelper h) {
        said(h, Topic.MOON, at(13000), "Луна сегодня: полнолуние.");
        said(h, Topic.MOON, at(24000 + 1000), "Луна сегодня: убывающая луна, почти полная. Полнолуние через 7 ночей.");
        said(h, Topic.MOON, at(4 * 24000), "Луна сегодня: новолуние. Полнолуние через 4 ночи.");
        said(h, Topic.MOON, at(15 * 24000), "Луна сегодня: растущая луна, почти полная. Полнолуние через 1 ночь.");
        said(h, Topic.MOON, new Facts(4 * 24000, null, false, false, Biome.Precipitation.RAIN, false, true, 0, 0, true, false),
                "Луна сегодня: новолуние. Время стоит, так что она не сменится.");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void rainGivesNoTimeAndSleepCountsDays(GameTestHelper h) {
        said(h, Topic.RAIN, at(1000), "Дождя сейчас нет. Когда пойдёт, не знаю: заранее этого не видно.");
        said(h, Topic.RAIN, new Facts(1000, null, true, true, Biome.Precipitation.RAIN, false, true, 0, 0, true, false),
                "Сейчас идёт дождь. Когда кончится, не знаю: заранее этого не видно.");
        said(h, Topic.RAIN, new Facts(14000, null, true, true, Biome.Precipitation.SNOW, true, true, 0, 0, true, false),
                "Сейчас идёт снег. Когда кончится, не знаю: заранее этого не видно. Можно переждать сном.");
        said(h, Topic.RAIN, new Facts(14000, null, true, true, Biome.Precipitation.RAIN, true, false, 0, 0, true, false),
                "Сейчас идёт дождь. Когда кончится, не знаю: заранее этого не видно.");
        said(h, Topic.RAIN, new Facts(1000, null, true, true, Biome.Precipitation.NONE, false, true, 0, 0, true, false),
                "Сейчас пасмурно, но тут не льёт. Когда кончится, не знаю: заранее этого не видно.");
        said(h, Topic.SLEEP, slept(71999, true, false),
                "Ты не спал 2 игровых дня. Фантомы прилетают с трёх суток без сна: до этого меньше минуты.");
        said(h, Topic.SLEEP, slept(72000, true, false),
                "Ты не спал 3 игровых дня. Трое суток уже прошли: ночью под открытым небом могут прилететь фантомы, пора поспать.");
        // Died and not slept since: the game reset the count at the death.
        said(h, Topic.SLEEP, new Facts(1000, null, true, false, Biome.Precipitation.RAIN, false, true, 25000, 25000, false, false),
                "После сна или смерти прошёл 1 игровой день. Фантомы в этом мире выключены.");
        said(h, Topic.SLEEP, new Facts(1000, null, true, false, Biome.Precipitation.RAIN, false, true, 100, 0, false, false),
                "После сна или смерти прошло меньше суток. Фантомы в этом мире выключены.");
        said(h, Topic.SLEEP, slept(46800, true, false), "Ты не спал 1 игровой день. Фантомы прилетают с трёх суток без сна: до этого 21 минута.");
        said(h, Topic.SLEEP, slept(130000, true, false),
                "Ты не спал 5 игровых дней. Трое суток уже прошли: ночью под открытым небом могут прилететь фантомы, пора поспать.");
        said(h, Topic.SLEEP, slept(72000, false, false), "Ты не спал 3 игровых дня. Фантомы в этом мире выключены.");
        said(h, Topic.SLEEP, slept(100, true, true), "Ты не спал меньше суток. Сложность мирная, фантомов не будет.");
        h.succeed();
    }

    /** What is read from a world: the two dimensions without a day keep their names, and the bed is open at night. */
    @GameTest(template = "empty")
    public static void theFactsComeFromTheWorld(GameTestHelper h) {
        var server = h.getLevel().getServer();
        BlockPos pos = new BlockPos(0, 64, 0);
        String nether = CompanionWorldClock.facts(server.getLevel(Level.NETHER), pos, 0, 0).noDayDimension();
        String end = CompanionWorldClock.facts(server.getLevel(Level.END), pos, 0, 0).noDayDimension();
        h.assertTrue("В Незере".equals(nether) && "В Краю".equals(end), "Dimensions: " + nether + ", " + end);
        var level = h.getLevel();
        long was = level.getDayTime();
        // Set and put back within one call: no other test sees the night.
        level.setDayTime(18000);
        level.updateSkyBrightness();
        Facts night = CompanionWorldClock.facts(level, h.absolutePos(BlockPos.ZERO), 7, 9);
        level.setDayTime(1000);
        level.updateSkyBrightness();
        Facts day = CompanionWorldClock.facts(level, h.absolutePos(BlockPos.ZERO), 7, 9);
        level.setDayTime(was);
        level.updateSkyBrightness();
        h.assertTrue(night.noDayDimension() == null && night.canSleep() && !day.canSleep(), "Bed: " + night + " / " + day);
        h.assertTrue(night.sleepless() == 7 && night.sinceDeath() == 9, "The two counts are swapped: " + night);
        h.succeed();
    }

    /** On the server, from the player's own world and statistic; reading the answers leaves the walk as it was (the queue is guarded by cancelsPlans above). */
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
        owner.getStats().setValue(owner, Stats.CUSTOM.get(Stats.TIME_SINCE_DEATH), 90000);
        h.runAfterDelay(20, () -> {
            String before = CompanionEvents.executeAction(owner, "where_going", "", 1).message();
            h.assertTrue(before.startsWith("К метке «дача», "), "Not walking yet: " + before);
            for (Topic topic : Topic.values()) h.assertTrue(!CompanionWorldClock.answer(owner, topic).isBlank(), "No answer for " + topic);
            String sleepless = CompanionWorldClock.answer(owner, Topic.SLEEP);
            h.assertTrue(sleepless.startsWith("Ты не спал 2 игровых дня."), "The player's statistic: " + sleepless);
            owner.getStats().setValue(owner, Stats.CUSTOM.get(Stats.TIME_SINCE_DEATH), 50000);
            sleepless = CompanionWorldClock.answer(owner, Topic.SLEEP);
            h.assertTrue(sleepless.startsWith("Ты не спал 2 игровых дня."), "He has never died: " + sleepless);
            owner.getStats().setValue(owner, Stats.CUSTOM.get(Stats.DEATHS), 1);
            sleepless = CompanionWorldClock.answer(owner, Topic.SLEEP);
            h.assertTrue(sleepless.startsWith("После сна или смерти прошло 2 игровых дня."), "The death reset the count: " + sleepless);
            String after = CompanionEvents.executeAction(owner, "where_going", "", 1).message();
            h.assertTrue(before.equals(after), "The question changed the walk: " + before + " -> " + after);
            h.succeed();
        });
    }

    /**
     * «Отвечать про время и погоду без модели»: off, a question is left to the model as before the feature and only its line leaves the list
     * of abilities. The client's settings are loaded for this one synchronous call, in a batch of its own.
     */
    @GameTest(template = "empty", batch = "clock_settings")
    public static void switchedOffTheQuestionsGoToTheModel(GameTestHelper h) {
        h.assertTrue(OpenRouterConfig.CLOCK_ANSWERS.getDefault(), "The switch does not open on");
        boolean loaded = OpenRouterConfig.SPEC.isLoaded();
        if (!loaded) ConfigTracker.acceptSyncedConfig(ModConfigs.getModConfigs(AICompanionMod.MOD_ID).getFirst(), new byte[0]);
        try {
            OpenRouterConfig.CLOCK_ANSWERS.set(true);
            Set<String> on = listed();
            h.assertTrue((COMMAND + "dawn").equals(route("сколько до рассвета?", List.of())), "On: " + route("сколько до рассвета?", List.of()));
            OpenRouterConfig.CLOCK_ANSWERS.set(false);
            Set<String> off = listed();
            // No local command at all is what such a question got before the feature: the model's.
            ASKED.values().forEach(phrases -> phrases.forEach(phrase -> {
                String command = CompanionLocalCommands.route(phrase, "Олег", List.of(), true);
                h.assertTrue(command == null, "Off, «" + phrase + "» went to " + command);
            }));
            Set<String> gone = new HashSet<>(on);
            gone.removeAll(off);
            h.assertTrue(on.containsAll(off) && gone.size() == 1 && gone.iterator().next().contains("до рассвета"), "The switch takes out: " + gone);
        } finally {
            OpenRouterConfig.CLOCK_ANSWERS.set(true);
            if (!loaded) OpenRouterConfig.SPEC.acceptConfig(null);
        }
        h.succeed();
    }

    /** The phrases «расскажи все умения» names now. */
    private static Set<String> listed() {
        String answer = CompanionAbilities.answer(route("расскажи все умения", List.of()));
        return CompanionAbilities.phrases().stream().filter(answer::contains).collect(Collectors.toSet());
    }

    private static String route(String phrase, List<String> markers) {
        return String.valueOf(CompanionLocalCommands.route(phrase, "Олег", markers, true));
    }

    private static Facts at(long dayTime) {
        boolean dark = Math.floorMod(dayTime, 24000L) >= 12542 && Math.floorMod(dayTime, 24000L) <= 23459;
        return new Facts(dayTime, null, true, false, Biome.Precipitation.RAIN, dark, true, 0, 0, true, false);
    }

    private static Facts slept(int ticks, boolean phantoms, boolean peaceful) {
        return new Facts(1000, null, true, false, Biome.Precipitation.RAIN, false, true, ticks, ticks + 24000, phantoms, peaceful);
    }

    private static void said(GameTestHelper h, Topic topic, Facts facts, String expected) {
        String answer = CompanionWorldClock.answer(topic, facts);
        h.assertTrue(expected.equals(answer), topic + " at " + facts.dayTime() + ": " + answer);
    }
}
