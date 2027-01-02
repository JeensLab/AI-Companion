package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.CompanionJokeBank;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import java.nio.file.Files;

@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionJokeBankTests {
    @GameTest(template = "empty")
    public static void oldLinesAndMultilineBlocksNormalizeAndCountRejections(GameTestHelper h) {
        var old = CompanionJokeBank.parse("\uFEFF# comment\r\nБайка 123.\r\nБайка  123.\nПлохо\u0000.\n" + "я ".repeat(151));
        h.assertTrue(old.jokes().size() == 1 && old.duplicates() == 1 && old.invalid() == 2, "Legacy validation/counts");
        var blocks = CompanionJokeBank.parse("# format: blocks\nПервая строка.\n\nВторая строка.\n---\nИстория 2.\n");
        h.assertTrue(blocks.jokes().size() == 2 && blocks.jokes().getFirst().text().equals("Первая строка. Вторая строка."), "Blocks were split into lines");
        h.assertTrue(CompanionJokeBank.valid("я ".repeat(149) + "я"), "150 words rejected");
        h.assertTrue(!CompanionJokeBank.valid("я ".repeat(150) + "я"), "151 words accepted");
        h.assertTrue(CompanionJokeBank.valid("я".repeat(1500)) && !CompanionJokeBank.valid("я".repeat(1501)), "Character boundary");
        h.assertTrue(CompanionJokeBank.combine(blocks.jokes(), blocks.jokes()).size() == 2, "Merge duplicates");
        var many = new StringBuilder();
        for (int i = 0; i < 10002; i++) many.append("История ").append(i).append('\n');
        var parsed = CompanionJokeBank.parse(many.toString());
        h.assertTrue(parsed.jokes().size() == 10000 && parsed.overflow() == 2, "Bank limit");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void optionalFileIsStrictBoundedAndNeverOverwritten(GameTestHelper h) throws Exception {
        var directory = Files.createTempDirectory("aicompanion-jokes-"); var file = directory.resolve("jokes.txt");
        try {
            h.assertTrue(CompanionJokeBank.load(file).custom().isEmpty() && !Files.exists(file), "Missing file changed");
            CompanionJokeBank.createTemplate(file);
            h.assertTrue(CompanionJokeBank.load(file).custom().isEmpty(), "Commented template became a story");
            Files.writeString(file, "История 123."); CompanionJokeBank.createTemplate(file);
            h.assertTrue(Files.readString(file).equals("История 123."), "Owner file overwritten");
            h.assertTrue(CompanionJokeBank.load(file).custom().size() == 1, "File not read");
            Files.write(file, new byte[]{(byte)0xc3, 0x28});
            boolean rejected = false;
            try { CompanionJokeBank.load(file); } catch (java.io.IOException expected) { rejected = true; }
            h.assertTrue(rejected, "Invalid UTF-8 accepted");
            Files.write(file, new byte[CompanionJokeBank.MAX_BYTES + 1]); rejected = false;
            try { CompanionJokeBank.load(file); } catch (java.io.IOException expected) { rejected = true; }
            h.assertTrue(rejected, "Oversized file accepted");
        } finally { Files.deleteIfExists(file); Files.delete(directory); }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void bundledJokesAreAllowedByLanguagePair(GameTestHelper h) {
        h.assertTrue(CompanionJokeBank.allowBundled("ru_ru", "en", false)
                && CompanionJokeBank.allowBundled("en_us", "ru", false)
                && CompanionJokeBank.allowBundled("en_us", "en", true)
                && !CompanionJokeBank.allowBundled("en_us", "en", false), "Language signals");
        h.succeed();
    }
}
