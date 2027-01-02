package dev.aicompanion.entity;

import java.util.function.IntSupplier;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** The cat: raw fish, a village search and its own praise and refusal lines. */
final class CatSpecies extends PetSpecies {
    private static final String CAT_ALIAS = "ката";
    private static final String BAIT_EATEN = "(?:я )?(?:всю съел|все съел|рыбу съел)";
    private static final String DEFERRED_ADOPTION = "(?:ладно |давай )?потом заведем";
    private static final String[] PRAISE = {
            "Так у нас уже есть кот. Ты посмотри, какие у него усы!",
            "У нас свой есть, домашний. Я бы нашего мурлыку ни на кого не променял.",
            "А наш чем плох? По-моему, самый красивый кот во всей деревне.",
            "Есть у нас кот. Лучший, между прочим. Можешь у него самого спросить."
    };
    private static final String[] NO_CAT = {
            "Рядом не вижу бездомной кошки. Если встретишь одну, позови меня.",
            "Тут тихо, даже мяуканья не слышно. Бездомных кошек рядом не нашёл."
    };
    private static final CompanionPet.PetNames PET_NAMES = new CompanionPet.PetNames(
            "(?:кот|котик|котенок)", "(?:кошка|кошечка)", "(?:кота|котика|котенка)", "(?:кошку|кошечку)");
    private static final CompanionPet.BaitWords BAIT_WORDS = new CompanionPet.BaitWords(
            "рыба|треска|лосось", "рыбы|рыба|трески|треска|лосося|лосось",
            "рыбу|рыбой|треску|треской|лосося|лососем", "рыбу|треску|лосося|за рыбой");

    @Override String id() { return "cat"; }
    @Override String saveKey() { return "Cat"; }
    @Override String habitat() { return "village"; }
    @Override Class<? extends TamableAnimal> animal() { return Cat.class; }
    @Override String about() { return "коте"; }
    @Override String whom() { return "кота"; }

    @Override boolean accepts(ItemStack stack) { return stack.is(Items.COD) || stack.is(Items.SALMON); }

    @Override Item bait(CompanionWorkItems items) { return items.countCarried(Items.COD) > 0 ? Items.COD : Items.SALMON; }

    @Override int wrongBaitCount(CompanionWorkItems items) {
        return items.countCarried(Items.COOKED_COD) + items.countCarried(Items.COOKED_SALMON);
    }

    @Override String cancelLine() { return "Ладно, займёмся котом потом. Рыбу приберегу."; }
    @Override String keptBait() { return "Рыбу сохранил."; }
    @Override String noPet() { return "Своего кота у меня пока нет."; }
    @Override String foundWild() { return "бездомную кошку"; }
    @Override String baitForPet() { return "сырую рыбу для кота"; }
    @Override String[] praiseLines() { return PRAISE; }

    @Override String praiseExtra(boolean justFed) {
        return justFed ? "У нас свой красавец уже есть. И рыбой я его только что угостил!"
                : "Свой мурлыка у нас уже есть. Вот бы и мне так уметь хвост трубой держать.";
    }

    @Override String disabledLine() { return "«Свой кот» выключен в настройках поведения."; }

    @Override String noStrayLine(boolean onlyPets, IntSupplier emptyLine) {
        if (onlyPets) return "Тут усатые есть, но у каждого уже есть дом.";
        return NO_CAT[Math.floorMod(emptyLine.getAsInt(), NO_CAT.length)];
    }

    @Override String habitatSearchText() { return "Ищу бездомную кошку в деревне."; }
    @Override String luringText() { return "Подманиваю кота рыбой."; }
    @Override String habitatTimeout() { return "В деревне бездомной кошки пока не нашёл."; }
    @Override String giftTimeout() { return "Рыбы так и не дождался. Займёмся котом в другой раз."; }
    @Override String nearbyNone() { return "Рядом кошек не вижу."; }
    @Override String wrongBaitLine() { return "Спасибо! Для кота нужна сырая треска или сырой лосось."; }
    @Override String foundReportedLine() { return "Ага, вижу кошку!"; }

    @Override String noBaitLine(boolean fed) {
        return fed ? "Угощение кот принял, а дружить пока думает. Рыба кончилась, отложим."
                : "Сырой рыбы так и не нашёл. Займёмся котом в другой раз.";
    }

    @Override String baitQuestion(boolean fed) {
        return fed ? "Кот пока не приручился. У тебя есть ещё сырая рыба?"
                : "У тебя сырой трески или лосося не найдётся? Хочу кота угостить.";
    }

    @Override String answerCancelled() { return "Ладно, займёмся котом в другой раз."; }
    @Override String giftLine() { return "Кинь мне пару сырых рыбок или положи их в мою сумку."; }
    @Override String tamedLine() { return "Получилось! Теперь у нас свой кот."; }
    @Override String foundPetLine(boolean onShoulder) { return "Вот наш мурлыка, я его нашёл!"; }
    @Override CompanionPet.PetNames petNames() { return PET_NAMES; }
    @Override CompanionPet.BaitWords baitWords() { return BAIT_WORDS; }

    @Override String sightingExtra() { return "|" + CAT_ALIAS; }
    @Override String searchAnimal(String animal) { return "(?:" + animal + "|" + CAT_ALIAS + ")"; }
    @Override boolean saysBaitEaten(String reply) { return reply.matches(BAIT_EATEN); }
    @Override boolean cancelsWithoutNoun(String text) { return text.matches(DEFERRED_ADOPTION); }
    @Override boolean acceptsWishToAdopt() { return true; }
}
