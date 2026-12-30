package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionPlanCodec;
import dev.aicompanion.dream.Dream;
import dev.aicompanion.dream.DreamProject;
import dev.aicompanion.dream.DreamWorkshop;
import dev.aicompanion.dream.Dreams;
import dev.aicompanion.entity.CompanionEvents;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionDreamTests {
    @GameTest(template = "empty")
    public static void dreamQuestionsAndSwitchRespectTheServerJournal(GameTestHelper h) {
        var player = h.makeMockServerPlayerInLevel();
        var question = CompanionLocalCommands.route("Олег, о чём ты мечтаешь?", "Олег");
        h.assertTrue(Dreams.QUESTION.equals(question) && !CompanionPlanCodec.ACTIONS.contains(question), "Local question only");
        h.assertTrue(Dreams.QUESTION.equals(CompanionLocalCommands.route("О чём ты мечтаешь, Миша?", "Миша")), "Trailing address");
        h.assertTrue(!Dreams.QUESTION.equals(CompanionLocalCommands.route("О чём ты мечтаешь и построй дом", "Олег")),
                "Keep compound requests intact");
        Dreams.configure(player, false);
        h.assertTrue(Dreams.answer(player, question).contains("выключены") && Dreams.read(player).active() == null, "Off at entry");
        Dreams.configure(player, true);
        h.assertTrue(Dreams.answer(player, question).contains("библиотеку"), "Oleg remembers his first project");
        var help = CompanionLocalCommands.route("Что нужно для твоей мечты?", "Олег");
        var hint = Dreams.answer(player, help);
        h.assertTrue((Dreams.QUESTION + " help").equals(help) && hint.contains("Будь самостоятельным"), "Missing reading room advice: " + hint);
        boolean joint = dev.aicompanion.entity.CompanionVillageBuildings.find("библиотека") != null;
        h.assertTrue(hint.contains("Построй библиотеку") == joint && hint.contains("66 книжных полок") == joint,
                "Only advertise a joint project in the catalogue: " + hint);
        Dreams.configure(player, false);
        h.assertTrue(!Dreams.enabled(player), "No progress while disabled");
        Dreams.configure(player, true);
        h.assertTrue(Dreams.read(player).active() == Dream.LIBRARIAN, "Keep the active project");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void aPausedDreamSurvivesRespawnAndStaysWithItsOwner(GameTestHelper h) {
        var original = h.makeMockServerPlayerInLevel();
        Dreams.configure(original, true);
        original.getPersistentData().getCompound("aicompanion:dreams").putString("active", Dream.ARCHITECT.id());
        Dreams.configure(original, false);
        var clone = h.makeMockServerPlayerInLevel();
        CompanionEvents.onClone(new PlayerEvent.Clone(clone, original, true));
        h.assertTrue(!Dreams.enabled(clone) && Dreams.read(clone).active() == Dream.ARCHITECT, "Lost the paused dream on respawn");
        Dreams.configure(clone, true);
        h.assertTrue(Dreams.answer(clone, Dreams.QUESTION).contains("над облаками"), "Resuming restarted the journal");
        if (DreamWorkshop.plan(DreamProject.CITY).pieces().isEmpty())
            h.assertTrue(!Dreams.answer(clone, Dreams.QUESTION).contains("Будь самостоятельным"), "Promised an unavailable project");
        h.assertTrue(!Dreams.enabled(original), "Resuming modified the original player");
        var other = h.makeMockServerPlayerInLevel();
        Dreams.configure(other, true);
        h.assertTrue(Dreams.read(other).active() == Dream.LIBRARIAN, "Another player inherited the dream");
        h.succeed();
    }
}
