package dev.aicompanion.client;

import dev.aicompanion.CompanionJokeBank;
import dev.aicompanion.CompanionJokeBank.Joke;
import dev.aicompanion.CompanionJokes;

import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Instance file loader for the local joke bank: its path, locale, executor and stored custom jokes are injected. */
public final class JokeBankRepository {
    private final Path file;
    private final Supplier<Locale> gameLocale;
    private final Supplier<Locale> systemLocale;
    private final Executor executor;
    private final Consumer<Path> opener;
    private CompletableFuture<CompanionJokeBank.Bank> loading;
    private List<Joke> custom = List.of();
    private boolean russianPlayer, bundledRussian;
    private String status = "Файл ещё не загружен";

    public JokeBankRepository(Path file, Supplier<Locale> gameLocale, Supplier<Locale> systemLocale, Executor executor) {
        this(file, gameLocale, systemLocale, executor, path -> { });
    }

    public JokeBankRepository(Path file, Supplier<Locale> gameLocale, Supplier<Locale> systemLocale,
                              Executor executor, Consumer<Path> opener) {
        this.file = file;
        this.gameLocale = gameLocale;
        this.systemLocale = systemLocale;
        this.executor = executor;
        this.opener = opener;
    }

    public boolean loading() { return loading != null; }
    public String status() { return status; }
    public List<Joke> custom() { return custom; }
    public boolean bundledRussian() { return bundledRussian; }

    public void reset(boolean inWorld) {
        loading = null;
        custom = List.of();
        russianPlayer = false;
        bundledRussian = false;
        if (inWorld) reload(false);
    }

    public void playerMessage(String text) {
        if (CompanionJokeBank.hasRussian(text)) russianPlayer = true;
    }

    private boolean wantsRussian() {
        return CompanionJokeBank.allowBundled(gameLocale.get().toString(), systemLocale.get().toString(), russianPlayer);
    }

    public void reload(boolean open) {
        status = open ? "Открываю файл…" : "Загружаю анекдоты…";
        loading = CompletableFuture.supplyAsync(() -> {
            try {
                if (open) {
                    CompanionJokeBank.createTemplate(file);
                    opener.accept(file);
                }
                return CompanionJokeBank.load(file);
            } catch (Exception error) {
                throw new CompletionException(error);
            }
        }, executor);
    }

    public void tick(CompanionJokes jokes) {
        boolean changed = false;
        if (loading != null && loading.isDone()) {
            try {
                var bank = loading.join();
                custom = bank.custom();
                var parsed = bank.parsed();
                status = "Из файла: " + custom.size() + "; пропущено: " + parsed.skipped()
                        + " (ошибки " + parsed.invalid() + ", повторы " + parsed.duplicates() + ", сверх лимита " + parsed.overflow() + ")";
                changed = true;
            } catch (CompletionException error) {
                status = "Не удалось прочитать UTF-8 файл (до 2 МиБ). Прежний набор сохранён.";
                dev.aicompanion.AICompanionMod.LOGGER.warn("Cannot reload local joke bank: {}", error.getCause().getClass().getSimpleName());
            }
            loading = null;
        }
        boolean russian = wantsRussian();
        if (changed || bundledRussian != russian) {
            bundledRussian = russian;
            jokes.reloadBank(CompanionJokeBank.combine(russian ? CompanionJokes.BUNDLED : List.of(), custom));
        }
    }
}
