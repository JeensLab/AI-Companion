package dev.aicompanion.client;

import dev.aicompanion.AICompanionMod;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionShownWorldTests {
    @GameTest(template = "empty")
    public static void theChatWindowKeepsItsLinesOnlyInTheirOwnWorld(GameTestHelper h) {
        var shown = new CompanionShownWorld();
        var lines = new ArrayList<String>();
        shown.enter("A", lines);
        lines.add("Ты: добудь камень");
        shown.enter("A", lines);
        h.assertTrue(lines.equals(List.of("Ты: добудь камень")), "Coming back to the same world lost the talk: " + lines);
        shown.enter("B", lines);
        h.assertTrue(lines.isEmpty(), "Another world shows the talk of the previous one: " + lines);
        lines.add("Ты: привет");
        shown.enter(null, lines);
        h.assertTrue(lines.isEmpty(), "A world that cannot be told apart shows old lines: " + lines);
        h.succeed();
    }
}
