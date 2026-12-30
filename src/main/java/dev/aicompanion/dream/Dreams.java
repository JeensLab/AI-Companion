package dev.aicompanion.dream;

import dev.aicompanion.entity.CompanionBuildPlacement;
import dev.aicompanion.entity.CompanionBuildPlacement.Site;
import dev.aicompanion.entity.CompanionBuildSummary;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;

/** The owner keeps the journal and completed boards in the world save, including across player deaths. */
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
        configure(player, on, player.getPersistentData().contains("aicompanion:dream_interval") ? interval(player) / 20 : 60);
    }

    public static int interval(ServerPlayer player) {
        return 20 * Math.clamp(player.getPersistentData().getInt("aicompanion:dream_interval"), 10, 600);
    }

    public static void configure(ServerPlayer player, boolean on, int seconds) {
        player.getPersistentData().putInt("aicompanion:dream_interval", seconds);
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

    private static String key(Dream dream) { return "aicompanion:dream_site_" + dream.id(); }

    /** Keep the site after the board retires. Animals, residents or the last repair may arrive later. */
    public static void built(ServerPlayer player, Site site, int helped) {
        if (!enabled(player)) return;
        for (var project : DreamProject.values()) {
            if (!project.building.equals(site.name())) continue;
            var journal = read(player);
            if (journal.received().contains(project.dream) || journal.active() == project.dream && journal.fulfilled()) return;
            var data = new CompoundTag();
            data.putString("site", site.item());
            data.putString("dimension", player.level().dimension().location().toString());
            data.putInt("helped", helped);
            player.getPersistentData().put(key(project.dream), data);
            if (journal.active() == project.dream) check(player, journal);
            return;
        }
    }

    public static boolean sheltered(ServerPlayer player, BlockPos pos) {
        if (player == null || !enabled(player)) return false;
        if (DreamWorkshop.sheltered(player, pos)) return true;
        var data = player.getPersistentData().getCompound(key(Dream.NATURALIST));
        if (!player.level().dimension().location().toString().equals(data.getString("dimension"))) return false;
        var site = Site.parse(data.getString("site"));
        return site != null && DreamProject.RESERVE.building.equals(site.name()) && site.contains(pos);
    }

    public static boolean hasSite(ServerPlayer player, Dream dream) {
        return player.getPersistentData().contains(key(dream));
    }

    public static int helpCount(ServerPlayer player, Dream dream) {
        return player.getPersistentData().getCompound(key(dream)).getInt("helped");
    }

    public static String check(ServerPlayer player, DreamJournal journal) {
        var project = DreamProject.of(journal.active());
        if (!enabled(player) || project == null || journal.fulfilled()) return "";
        var data = player.getPersistentData().getCompound(key(project.dream));
        var site = Site.parse(data.getString("site"));
        boolean joint = dev.aicompanion.entity.CompanionVillageBuildings.find(project.building) != null;
        if (site == null || !site.name().equals(project.building)) {
            boolean solo = !DreamWorkshop.plan(project).pieces().isEmpty();
            if (!solo && !joint) return "Я пока обдумываю проект. Чертежа ещё нет.";
            String hint = solo ? "Скажи «Будь самостоятельным», и я попробую сделать всё сам." : "";
            if (!joint) return hint + " Для читального зала мне нужна ровная площадка рядом с деревьями.";
            return (solo ? hint + " " : "") + "Для большой совместной стройки скажи «" + project.command
                    + "» и выбери место. " + project.help;
        }
        if (!joint) return "У меня пока нет чертежа для этой стройки.";
        if (!player.level().dimension().location().toString().equals(data.getString("dimension")))
            return "Вернёмся к стройке в " + data.getString("dimension") + ".";
        String missing = DreamSites.missing(player.serverLevel(), project, site);
        if (missing == null && journal.finish(project.dream)) save(player, journal);
        return missing == null ? "" : missing + " Место: " + site.corner().toShortString() + ".";
    }

    public static String question(String text) {
        return switch (text.strip().replaceFirst("[?!.…]+$", "").strip()) {
            case "о чем ты мечтаешь", "о чем мечтаешь", "какая у тебя мечта", "расскажи о своей мечте",
                    "как продвигается твоя мечта", "как там твоя мечта" -> QUESTION;
            case "чем помочь с мечтой", "как помочь с твоей мечтой", "что нужно для твоей мечты" -> QUESTION + " help";
            default -> null;
        };
    }

    private static String building(ServerPlayer player, DreamProject project) {
        var site = CompanionBuildPlacement.activeSite(player);
        if (site == null || !project.building.equals(site.name())) return null;
        var rows = CompanionBuildPlacement.remaining(player, site);
        String report = "Работаю над мечтой. Стройка на " + site.corner().toShortString() + ".";
        if (rows == null || rows.isEmpty()) return report;
        var help = rows.stream().filter(row -> row.who() == CompanionBuildSummary.Who.PLAYER && row.need() > row.have())
                .limit(3).map(row -> row.item().getDescription().getString() + " × " + (row.need() - row.have())).toList();
        return report + (help.isEmpty() ? " Сейчас справляюсь сам." : " Помоги собрать: " + String.join(", ", help) + ".");
    }

    public static String answer(ServerPlayer player, String command) {
        if (!enabled(player)) return "Мои мечты выключены в настройках.";
        var journal = read(player);
        var project = DreamProject.of(journal.active());
        if (project == null) return "Все четыре мечты сбылись! Спасибо, что прошёл этот путь со мной.";
        var data = player.getPersistentData().getCompound(key(project.dream));
        var site = Site.parse(data.getString("site"));
        if (journal.gift() != null) {
            var drop = player.serverLevel().getEntity(journal.gift());
            String at = drop == null ? "Вернись туда, где мы встречались." : "Он на " + drop.blockPosition().toShortString() + ".";
            return "Я уже бросил тебе подарок. Освободи ячейку и подбери его. " + at;
        }
        if (!journal.fulfilled()) {
            String report = building(player, project);
            if (report == null) report = DreamWorkshop.report(player, project);
            if (report != null) return report;
            String hint = check(player, journal);
            if (!journal.fulfilled()) return (command.equals(QUESTION + " help") ? "" : "Хочу " + project.dream.wish() + ". ") + hint;
        }
        if (DreamWorkshop.finished(player, project)) return "Мечта сбылась! Вырежу тебе подарок из дерева. Подойди и оставь свободную ячейку.";
        String where = site == null ? "" : " Место: " + site.corner().toShortString() + ".";
        return "Мечта сбылась!" + where + " Подойди ко мне. Для подарка положи мне в рюкзак осколок аметиста и "
                + project.material + ". Оставь свободную ячейку у себя.";
    }
}
