package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionMemory;
import dev.aicompanion.entity.CompanionMemoryDigest;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import java.util.List;
import java.util.Map;

@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionMemoryDigestTests {

    @GameTest(template="empty")
    public static void relevantPicksTopFive(GameTestHelper h) {
        var memory = new CompanionMemory();
        memory.remember(CompanionMemory.PLAYER_FACT, "Любит железо в больших количествах");
        memory.remember(CompanionMemory.PLAYER_FACT, "Ищет железную руду на холмах");
        for (int i = 0; i < 3; i++) memory.remember(CompanionMemory.PLAYER_FACT, "Часто носит с собой яблоки");
        memory.remember(CompanionMemory.PROMISE, "Обещал построить мост");
        for (int i = 0; i < 8; i++) memory.remember(CompanionMemory.JOKE, "Смеялись над зелёным ящиком номер " + i);
        h.assertTrue(memory.entries().size() == 12, "Fixture is wrong: " + memory.entries().size());

        var top = memory.relevant("железные инструменты", 5);
        h.assertTrue(top.size() == 5, "Not five: " + top.size());
        h.assertTrue(top.subList(0, 2).stream().allMatch(e -> e.text().contains("желез")), "Matching memories not first: " + top);
        h.assertTrue(top.get(2).text().contains("яблоки"), "Heaviest memory not next: " + top);
        h.assertTrue(top.get(3).kind().equals(CompanionMemory.PROMISE), "Promise not ahead of the rest: " + top);

        var digest = new CompanionMemoryDigest.Digest(memory.entries(), "", List.of(), List.of(), List.of(), 20, "знакомый", List.of(), List.of(), Map.of());
        h.assertTrue(digest.relevant("железные инструменты", 5).equals(top), "Digest ranks differently from memory");
        h.succeed();
    }
}
