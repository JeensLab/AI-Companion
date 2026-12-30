package dev.aicompanion.dream;

/** Declaration order sets the order of Oleg's projects. */
public enum DreamProject {
    LIBRARY(Dream.LIBRARIAN, "Для читального зала нужны 66 книжных полок, кафедра, стекло и дерево."),
    CITY(Dream.ARCHITECT, "Выбери площадку в обычном мире на Y от 200. После стройки убери опору под островами и мостами."),
    RESERVE(Dream.NATURALIST, "На каждом лугу оставь траву и мелкий пруд. Приведи по паре коров, овец, свиней и кур. Закрой калитки."),
    KINGDOM(Dream.KING, "В крепости есть две кровати. Помоги двум взрослым жителям поселиться внутри стен.");

    public final Dream dream;
    public final String help;

    DreamProject(Dream dream, String help) {
        this.dream = dream;
        this.help = help;
    }

    public static DreamProject of(Dream dream) {
        for (var project : values()) if (project.dream == dream) return project;
        return null;
    }
}
