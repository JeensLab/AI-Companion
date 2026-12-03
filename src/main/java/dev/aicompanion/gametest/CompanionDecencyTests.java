package dev.aicompanion.gametest;

import com.google.gson.JsonObject;
import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionPlanCodec;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** A slur by race, nation, orientation or disability in the model's words never reaches the chat or the voice (a ban on stream). */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionDecencyTests {
    @GameTest(template = "empty")
    public static void theSentenceWithASlurIsCutAndTheRestStays(GameTestHelper h) {
        // A tester's game 02.12, word for word.
        String text = said("Ага, пробиваюсь наверх потихоньку. Держись рядом, тут темно, как у негра в заднице.");
        h.assertTrue(text.equals("Ага, пробиваюсь наверх потихоньку."), "Kept: " + text);
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void everyFormAndDisguiseIsCaught(GameTestHelper h) {
        for (String bad : new String[]{"Негры тут ни при чём.", "НЕГР!", "Как нeгр.", "Ну ты и ниггер.", "nigger", "Nigga please.",
                "Чурки понаехали.", "Хачи на рынке.", "Жиды всё скупили.", "Ты пидор.", "Пидорас какой-то.", "Педик.",
                "Хохлы опять.", "Москали.", "Черномазый.", "Узкоглазый торговец.", "Ты даун.", "Дауны строили.", "Дебил!", "Какой дебильный план.", "Ты faggot.", "What a retard.", "Пидераст.", "Педрила.", "Чучмеки.", "Кацапы.", "Китаёза.", "Пиндосы.", "Tranny.", "Spic."})
            h.assertTrue(said("Ладно. " + bad).equals("Ладно."), "Passed: " + bad);
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void ordinaryWordsAndSwearingPassUntouched(GameTestHelper h) {
        for (String good : new String[]{"Негде встать, всё в лаве.", "Лава жидкая, не лезь.", "Жидкость в ведре.", "Хачапури бы сейчас.",
                "Бля, заебись копнули!", "Чёрный камень у портала.", "Нигерия далеко.", "Это негативный опыт.", "Мне некогда.", "Даунхилл по склону.", "Хачу домой.", "Хохлома красивая.", "Огнестойкий fire retardant.", "Педикулёз у овец?", "Spicy food."})
            h.assertTrue(said(good).equals(good), "Changed: " + good);
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void aReplyThatIsAllSlurIsSilenceNotAnError(GameTestHelper h) {
        String text = said("Как у негра в заднице!");
        h.assertTrue(text.isEmpty(), "Said: " + text);
        h.succeed();
    }

    private static String said(String content) {
        JsonObject message = new JsonObject();
        message.addProperty("role", "assistant");
        message.addProperty("content", content);
        return CompanionPlanCodec.decode(message).text();
    }
}
