package dev.aicompanion.dream;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/** The playable sequence. The other display blocks remain registered for worlds that already contain them. */
public enum DreamProject {
    LIBRARY(Dream.LIBRARIAN, "библиотека", Items.BOOK, "книгу",
            "Построй библиотеку", "Для большой библиотеки нужны 66 книжных полок, кафедра, стекло и дерево.",
            "Я оставил для тебя место у окна. А эту книгу хочу подарить тебе."),
    CITY(Dream.ARCHITECT, "небесный город", Items.FEATHER, "перо",
            "Построй небесный город", "Выбери площадку в обычном мире на Y от 200. После стройки убери опору под островами и мостами.",
            "С мостов видно облака под ногами! Держи Сердце небес."),
    RESERVE(Dream.NATURALIST, "заповедник", Items.OAK_SAPLING, "саженец дуба",
            "Построй заповедник", "На каждом лугу оставь траву и мелкий пруд. Приведи по паре коров, овец, свиней и кур. Закрой калитки.",
            "Видишь, как они обжились на лугах? Пусть у тебя растёт своё Древо жизни."),
    KINGDOM(Dream.KING, "королевство", Items.GOLD_INGOT, "золотой слиток",
            "Построй королевство", "В крепости есть две кровати. Помоги двум взрослым жителям поселиться внутри стен.",
            "У нашего королевства появились первые жители. Корону рассвета я доверяю тебе.");

    public final Dream dream;
    public final String building;
    public final Item ingredient;
    public final String material;
    public final String command;
    public final String help;
    public final String thanks;

    DreamProject(Dream dream, String building, Item ingredient, String material, String command, String help, String thanks) {
        this.dream = dream;
        this.building = building;
        this.ingredient = ingredient;
        this.material = material;
        this.command = command;
        this.help = help;
        this.thanks = thanks;
    }

    public static DreamProject of(Dream dream) {
        for (var project : values()) if (project.dream == dream) return project;
        return null;
    }
}
