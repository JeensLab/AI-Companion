package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.CompanionJokes;
import dev.aicompanion.client.JokeBankRepository;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;

/** The joke file repository takes its path, locale, executor and opener as instance dependencies, without static reset. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionJokeBankFilesTests {
    @GameTest(template = "empty")
    public static void theRepositoryLoadsFromItsInjectedPathAndLocale(GameTestHelper h) throws Exception {
        Path folder = Files.createTempDirectory("aicompanion-jokes-");
        try {
            Path file = folder.resolve("custom-jokes.txt");
            Files.writeString(file, "# format: blocks\nТестовая байка про шахту.\n", StandardCharsets.UTF_8);
            var russianJokes = new CompanionJokes();
            var russian = new JokeBankRepository(file, () -> Locale.forLanguageTag("ru-RU"), () -> Locale.ENGLISH, Runnable::run);
            h.assertTrue(!russian.loading() && russian.status().equals("Файл ещё не загружен"), "A new repository must start empty");
            russian.reload(false);
            russian.tick(russianJokes);
            h.assertTrue(russian.status().contains("Из файла: 1") && russian.custom().size() == 1 && russian.bundledRussian(),
                    "The Russian repository did not load the file: " + russian.status());

            var englishJokes = new CompanionJokes();
            var english = new JokeBankRepository(file, () -> Locale.ENGLISH, () -> Locale.ENGLISH, Runnable::run);
            english.reload(false);
            english.tick(englishJokes);
            h.assertTrue(english.status().contains("Из файла: 1") && !english.bundledRussian(),
                    "An English repository took the Russian bundled bank: " + english.status());
            english.playerMessage("Привет, Олег");
            english.tick(englishJokes);
            h.assertTrue(english.bundledRussian(), "A Russian player message did not enable the bundled bank");

            Files.write(file, new byte[]{(byte) 0xc3, 0x28});
            russian.reload(false);
            russian.tick(russianJokes);
            h.assertTrue(russian.status().contains("Прежний набор сохранён") && russian.custom().size() == 1,
                    "A read error did not keep the previous custom bank: " + russian.status());
            russian.reset(false);
            h.assertTrue(!russian.loading() && russian.custom().isEmpty(),
                    "Reset did not clear the instance state");

            Path missing = folder.resolve("new-jokes.txt");
            AtomicInteger opened = new AtomicInteger();
            var opener = new JokeBankRepository(missing, () -> Locale.ENGLISH, () -> Locale.ENGLISH, Runnable::run,
                    path -> { if (path.equals(missing)) opened.incrementAndGet(); });
            opener.reload(true);
            opener.tick(new CompanionJokes());
            h.assertTrue(Files.isRegularFile(missing) && opened.get() == 1 && opener.custom().isEmpty(),
                    "Opening the file did not create the template or call the injected opener");
        } finally {
            try (var files = Files.list(folder)) {
                for (Path left : files.toList()) Files.deleteIfExists(left);
            }
            Files.deleteIfExists(folder);
        }
        h.succeed();
    }
}
