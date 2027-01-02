package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.PromptMemory;
import dev.aicompanion.entity.CompanionMemory;
import dev.aicompanion.entity.CompanionMemoryDigest;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class PromptMemoryTests {

    /** A companion that was never spawned, loaded from a save with two crafted deeds. */
    @GameTest(template="empty")
    public static void snapshotWithinLimitWhenMemoryAndBufferFull(GameTestHelper h) {
        List<CompanionMemory.Entry> memories = new ArrayList<>();
        for (int i = 0; i < CompanionMemory.MAX_MEMORIES; i++) {
            memories.add(new CompanionMemory.Entry(CompanionMemory.PLAYER_FACT, ("Факт " + i + " ").repeat(40).substring(0, CompanionMemory.MAX_TEXT), 1 + i % 5));
        }
        List<CompanionMemory.Talk> talk = new ArrayList<>();
        for (int i = 0; i < 6; i++) talk.add(new CompanionMemory.Talk(i % 2 == 0, "Реплика номер " + i));
        List<String> happenings = new ArrayList<>();
        for (int i = 0; i < 6; i++) happenings.add(("Давно: событие " + i + " ").repeat(20).substring(0, 170));
        happenings.add("только что: поделились едой");
        List<String> likes = new ArrayList<>(), dislikes = new ArrayList<>();
        for (int i = 0; i < CompanionMemory.MAX_PREFERENCES; i++) {
            likes.add(("нравится " + i + " ").repeat(30).substring(0, CompanionMemory.MAX_TEXT));
            dislikes.add(("не нравится " + i + " ").repeat(30).substring(0, CompanionMemory.MAX_TEXT));
        }
        var digest = new CompanionMemoryDigest.Digest(memories, "Шеф", likes, dislikes, talk, 90, "лучший друг", List.of("подарок", "общее дело"), happenings, Map.of());

        String section = PromptMemory.section(digest, "факт");
        h.assertTrue(section.length() <= 2500,
                "Section is " + section.length() + " chars, over the limit");
        h.assertTrue(section.contains("ваши отношения=лучший друг") && section.contains("подарок"), "Relationship lost: " + section);
        h.assertTrue(section.contains("только что: поделились едой"), "Latest happening lost: " + section);
        h.assertTrue(section.contains("что ты помнишь о товарище=") && section.contains("Факт"), "Memories lost entirely: " + section);
        h.assertTrue(PromptMemory.section(CompanionMemoryDigest.Digest.EMPTY, "").isEmpty(), "Empty digest adds text");
        h.succeed();
    }
}
