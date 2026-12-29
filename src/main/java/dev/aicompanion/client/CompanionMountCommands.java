package dev.aicompanion.client;

import dev.aicompanion.entity.CompanionMount;

/** «Приручи осла», «садись на верблюда», «веди ламу»: the orders about what he rides, understood whole or left to the model. */
final class CompanionMountCommands {
    private static final String HORSE = "(?:лошадь|лошадку|коня)";

    /** @param question the line ended with «?»: a horse is taken as before, the other animals are left to the model. */
    static PlannedAction parse(String text, boolean question) {
        if (text.matches("(?:приручи|найди и приручи|найди|поищи|заведи|давай заведем) (?:свою |своего |себе )?" + HORSE
                + "|(?:пойдем|пошли) искать " + HORSE))
            return order("tame_horse", "");
        if (text.matches("(?:садись|сядь|запрыгни) (?:на (?:свою )?" + HORSE + "|верхом)"
                + "|(?:поезжай|езжай|прокатись|поехали) (?:за мной )?(?:на лошади|на коне|верхом)(?: за мной)?"))
            return order("ride_horse", "");
        if (text.matches("(?:слезь|слезай|спешься)(?: с (?:лошади|коня|осла|мула|верблюда))?|отпусти ламу(?: с поводка)?"))
            return order("dismount_horse", "");
        if (text.matches("где (?:(?:твоя|моя|наша|ваша) )?(?:лошадь|лошадка|лама)|где (?:(?:твой|мой|наш) )?(?:конь|осел|мул|верблюд)"
                + "|у тебя есть (?:своя )?лошадь"))
            return new PlannedAction("pet_location", 0, 1, "horse");
        if (question) return null;
        for (var mount : CompanionMount.values()) {
            if (mount == CompanionMount.HORSE) continue;
            String animal = switch (mount) {
                case HORSE -> HORSE;
                case DONKEY -> "(?:осла|ослика)";
                case MULE -> "мула";
                case LLAMA -> "ламу";
                case CAMEL -> "верблюда";
            };
            if (text.matches("(?:приручи|найди и приручи|заведи|давай заведем) (?:своего |свою |себе )?" + animal))
                return order("tame_horse", mount.item);
            if (text.matches("(?:садись|сядь|запрыгни) на (?:своего |свою )?" + animal
                    + (mount == CompanionMount.LLAMA ? "|веди ламу(?: за мной)?|возьми ламу на поводок" : "")))
                return order("ride_horse", mount.item);
        }
        return null;
    }

    private static PlannedAction order(String action, String item) {
        return item.isEmpty() ? new PlannedAction(action, 0, 1) : new PlannedAction(action, 0, 1, item);
    }
}
