package dev.aicompanion.entity;

/** Player-facing descriptions of the current job and its stage. */
final class CompanionWorkText {
    private CompanionWorkText() { }

    static String currentDescription(CompanionWork work, CompanionLandmarkGuide guide) {
        if (work.job == CompanionWork.Job.SURVEY) return "осматривает местность";
        if (work.job == CompanionWork.Job.CAVE_EXIT) return "ведёт тебя из пещеры";
        if (work.job == CompanionWork.Job.GUIDE) return "показывает " + guide.label();
        if (work.roomEntry != null) return "идёт к игроку через дверь";
        return work.job == CompanionWork.Job.COME ? "пытается добраться до игрока" : work.job == CompanionWork.Job.HUNT ? "поручение: ближайшие монстры" : work.job == CompanionWork.Job.PICK_UP ? "подбирает лежащее рядом"
                : work.job == CompanionWork.Job.PLACE ? (work.placeHome ? "идёт домой" : "идёт к метке «" + work.placeName + "»") : work.job == CompanionWork.Job.GAME ? "охотится, добыл " + work.gameKills + " из " + work.gameWanted
                : work.job == CompanionWork.Job.SORT ? "раскладывает по сундукам" : work.job == CompanionWork.Job.FARM ? work.farming.describe() : work.job == CompanionWork.Job.PLACE_CHEST ? "устанавливает " + work.requestedItem + " (" + work.newChests + "/" + work.requestedCount + ")"
                : work.job == CompanionWork.Job.SMELT ? (work.lots.stream().anyMatch(lot -> lot.loaded) ? "плавит в печах (" + work.lots.size() + "), готово " + work.furnaces.smeltReady() + " из " + work.smeltCount : "готовит печь для плавки")
                : "выполняет работу " + work.job + ", стадия " + work.phase;
    }

    static String taskDescription(CompanionWork work) {
        if (work.job == null) return "";
        String stage = work.phase == null ? "подготовка" : switch (work.phase) {
            case CRAFT, SAMPLE_CRAFT -> "крафт";
            case SAMPLE_CONFIRM -> "ждёт разрешения на крафт";
            case PICKAXE, ORE_PICK, SHOVEL -> "подготовка инструмента";
            case WOOD, WOOD_DONE -> "заготовка дерева";
            case MINE, DIGGING, ORE, OBSIDIAN, BLOCK, BREAK, SAMPLE_SEARCH -> "добыча";
            case STORE, CLOSE, PACK, SORT -> "работа с вещами";
            case BUILD, PEN, PORTAL, COBBLE, GOLEM -> "строительство";
            case FOUNDATION -> "готовит площадку";
            case RETURN, EXIT -> "возвращение";
            case FIGHT, CHASE, DROPS -> "поиск и бой";
            case HAND -> "передача вещей";
            case FURNACE -> "подготовка печи";
            case COOK -> "плавка / готовка";
            case IRON -> "подготовка железа";
            case EXPEDITION -> "шахта";
            case BREED -> "разведение животных";
            case SCOUT -> "обход торговцев";
            case TRADE -> "обмен с торговцем";
            case FARM -> "в поле";
            case SURVEY -> "осматривается";
            case GUIDE, CAVE_EXIT, COURSE -> "в пути";
            case ROW -> "переправляется на лодке";
            case WATER -> "за водой";
            case PICKUP -> "подбор";
            case PLACE -> work.placeHome ? "в пути домой" : "в пути к метке";
            case GRIND -> "у точила";
            case SMITH -> "у кузнечного стола";
            case BREW -> "варка зелий";
            case COMPOST -> "у компостера";
            case CHORE -> "по хозяйству";
            case ERRAND -> "поход в Незер";
            case PET -> work.activePet.stageText();
            case HORSE -> "подходит к лошади или садится верхом";
            case SLEEP -> "ищет кровать";
        };
        return "Выполняет " + jobName(work) + " · " + stage;
    }
    /** The work in words for the journal of deeds. */
    static String jobName(CompanionWork work) {
        if (work.sample != null) return "поручение по образцу «" + CompanionWork.itemName(work.requestedItem) + "» ×" + work.requestedCount;
        String item = work.requestedItem.isEmpty() || work.requestedItem.equals("all") || work.requestedItem.equals("logs") ? "" : " «" + CompanionWork.itemName(work.requestedItem) + "»";
        return switch (work.job) {
            case STONE -> "добычу камня (" + work.gathered + " из " + work.wantedStone + ")";
            case CRAFT -> "крафт" + item;
            case STORE -> "складывание вещей в сундук";
            case TAKE -> "взятие вещей из сундука";
            case SORT -> "раскладку по сундукам";
            case PLACE_CHEST -> "установку" + item;
            case HOUSE -> "стройку дома";
            case FOUNDATION -> "подготовку фундамента";
            case PEN -> "постройку загона";
            case BREED -> "разведение животных";
            case SCOUT -> "обход торговцев";
            case TRADE -> "обмен с торговцем";
            case DIRT -> "добычу " + work.ground.genitive();
            case COME -> "путь к тебе";
            case HUNT -> "бой с монстрами";
            case GAME -> "охоту (" + work.gameKills + " из " + work.gameWanted + ")";
            case WOOD -> "рубку дерева";
            case GIVE -> "передачу вещей";
            case SMELT -> "плавку" + (work.smelt == null ? "" : " «" + CompanionWork.itemName(work.smelt.input()) + "»");
            case ORE -> "добычу руды «" + work.ore.oreName + "» (" + CompanionOreMining.tally(work.oreMined, work.oreWanted) + ")";
            case EXPEDITION -> work.requestedItem.startsWith(CompanionExpeditionOre.IRON_ONLY) ? "шахту за железом" : CompanionLavaTrip.trip(work) ? "поиск лавы под землёй" : "шахту за алмазами";
            case FARM -> work.farming.jobName();
            case SURVEY -> "осмотр местности";
            case GUIDE -> "путь к знакомому месту";
            case CAVE_EXIT -> "поиск выхода из пещеры";
            case ROW -> "переправу на лодке";
            case COURSE -> work.course.jobName();
            case WATER -> "набор воды в ведро";
            case OBSIDIAN -> work.obsidian.jobName();
            case BLOCK -> work.picking.jobName();
            case BREAK -> work.breakBlock.jobName();
            case PORTAL -> work.endPortal.active() ? work.endPortal.jobName() : work.portal.jobName();
            case COBBLE_GEN -> work.cobbleGen.jobName();
            case GOLEM -> work.golem.jobName();
            case PICK_UP -> "подбор" + (work.pickUp == null ? " вещей" : " «" + work.pickUp.name() + "»");
            case PLACE -> work.placeHome ? "поход домой" : "поход к метке «" + work.placeName + "»";
            case GRIND -> work.grinding.jobName();
            case SMITH -> work.smithing.jobName();
            case BREW -> work.brewing.jobName();
            case COMPOST -> work.composting.jobName();
            case CHORE -> work.chores.jobName();
            case ERRAND -> work.owner.errand.jobName();
            case PET -> "поручение о " + work.activePet.kind.about;
            case HORSE -> "поручение о лошади";
            case SLEEP -> "подготовку ко сну";
        };
    }
}
