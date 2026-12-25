package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionLocalCommands;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/** The talk on the road to the dragon: the game's own places. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionRoadGuideTests {
    /** «Пошли в ад», «идём к дракону»: a place of the game, for the model, with other markers or none; the player's own marker of the name comes first. */
    @GameTest(template = "empty")
    public static void placesOfTheGameAreNoUnknownMarkers(GameTestHelper h) {
        for (List<String> markers : List.of(List.<String>of(), List.of("дача")))
            for (String phrase : List.of("пошли в ад", "Олег, пойдём в Край", "пошли в Энд", "пойдём в Нижний мир", "идём к дракону", "пошли на дракона", "идём к эндер-дракону",
                    "дойдём до края", "иди в ад", "пошли в шахту", "пойдём в пещеру", "Пошли в ад!")) {
                String command = route(phrase, markers);
                // «Иди в край» may be the order to go in first, never a question about markers.
                h.assertTrue(command == null || command.startsWith("companion enter_portal"), "«" + phrase + "» with " + markers + " went to " + command);
            }
        h.assertTrue("companion place go шахта".equals(route("пошли в шахту", List.of("шахта"))), "His marker «шахта» is lost: " + route("пошли в шахту", List.of("шахта")));
        h.assertTrue("companion place go Край".equals(route("пойдём в край", List.of("Край"))), "His marker «Край» is lost: " + route("пойдём в край", List.of("Край")));
        for (String phrase : List.of("иди к озеру", "пошли к крайнему столбу", "иди на остров дракона", "иди к шахте 3", "отнеси вещи в шахту")) {
            String command = route(phrase, List.of("дача"));
            h.assertTrue(command != null && command.startsWith(CompanionLocalCommands.PLACE_QUESTION), "«" + phrase + "» is asked about no more: " + command);
        }
        h.succeed();
    }

    private static String route(String phrase, List<String> markers) { return CompanionLocalCommands.route(phrase, "Олег", markers, true); }
}
