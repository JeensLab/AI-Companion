package dev.aicompanion.dream;

import net.minecraft.server.level.ServerPlayer;

/** The owner's persistent data follows the player across saves and respawns. */
public final class Dreams {
    private static final String JOURNAL = "aicompanion:dreams";
    private static final String ENABLED = "aicompanion:dreams_enabled";
    public static final String QUESTION = "companion dreams";

    private Dreams() { }

    public static boolean enabled(ServerPlayer player) {
        return player.getPersistentData().getBoolean(ENABLED);
    }

    public static DreamJournal read(ServerPlayer player) {
        return DreamJournal.read(player.getPersistentData().getCompound(JOURNAL));
    }

    public static void configure(ServerPlayer player, boolean on) {
        var data = player.getPersistentData();
        if (data.contains(ENABLED) && enabled(player) == on && (!on || data.contains(JOURNAL))) return;
        data.putBoolean(ENABLED, on);
        if (!on) return;
        var journal = read(player);
        journal.next();
        save(player, journal);
    }

    public static void save(ServerPlayer player, DreamJournal journal) {
        player.getPersistentData().put(JOURNAL, journal.save());
        DreamRewards.sync(player, journal);
    }

    public static String question(String text) {
        return switch (text.strip().replaceFirst("[?!.…]+$", "").strip()) {
            case "о чем ты мечтаешь", "о чем мечтаешь", "какая у тебя мечта", "расскажи о своей мечте",
                    "как продвигается твоя мечта", "как там твоя мечта" -> QUESTION;
            case "чем помочь с мечтой", "как помочь с твоей мечтой", "что нужно для твоей мечты" -> QUESTION + " help";
            default -> null;
        };
    }

    public static String answer(ServerPlayer player, String command) {
        if (!enabled(player)) return "Мои мечты выключены в настройках.";
        var journal = read(player);
        var project = DreamProject.of(journal.active());
        if (project == null) return "Я ещё думаю, о чём мечтаю.";
        return command.equals(QUESTION + " help") ? project.help : "Хочу " + project.dream.wish() + ".";
    }
}
