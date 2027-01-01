package dev.aicompanion.entity;

import java.util.function.IntSupplier;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** The dog: bones, a village search and a bone meal it will not take. */
final class DogSpecies extends PetSpecies {
    private static final String[] PRAISE = {
            "У нас уже есть свой пёс. Стоит мне позвать, и он тут как тут.",
            "А наш пёс чем плох? Я бы его ни на кого не променял.",
            "Есть у нас собака. Отличный напарник для прогулок!"
    };
    private static final CompanionPet.PetNames PET_NAMES = new CompanionPet.PetNames(
            "(?:пес|песик|щенок|волк)", "(?:собака|собачка)", "(?:пса|песика|щенка|волка)", "(?:собаку|собачку)");
    private static final CompanionPet.BaitWords BAIT_WORDS = new CompanionPet.BaitWords(
            "кости|кость|косточка|косточки", "костей|кости|кость|косточки|косточек",
            "кость|кости|костями|косточку", "кости|кость|за костями");

    @Override String id() { return "dog"; }
    @Override String saveKey() { return "Dog"; }
    @Override String habitat() { return "village"; }
    @Override Class<? extends TamableAnimal> animal() { return Wolf.class; }
    @Override String about() { return "собаке"; }
    @Override String whom() { return "собаку"; }

    @Override boolean accepts(ItemStack stack) { return stack.is(Items.BONE); }
    @Override Item bait(CompanionWorkItems items) { return Items.BONE; }
    @Override int wrongBaitCount(CompanionWorkItems items) { return items.countCarried(Items.BONE_MEAL); }
    @Override String cancelLine() { return "Ладно, займёмся собакой потом. Кости приберегу."; }
    @Override String keptBait() { return "Кости сохранил."; }
    @Override String noPet() { return "Своей собаки у меня пока нет."; }
    @Override String foundWild() { return "дикого волка"; }
    @Override String baitForPet() { return "кости для собаки"; }
    @Override String[] praiseLines() { return PRAISE; }

    @Override String praiseExtra(boolean justFed) {
        return justFed ? "У нас уже есть пёс. Только что угостил его косточкой!"
                : "Свой пёс уже есть. Как меня увидит, сразу хвостом виляет.";
    }

    @Override String disabledLine() { return "«Своя собака» выключена в настройках поведения."; }

    @Override String noStrayLine(boolean onlyPets, IntSupplier emptyLine) {
        return onlyPets ? "Тут есть собаки, но все уже с хозяевами." : "Рядом не нашёл дикого волка, которого можно приручить.";
    }

    @Override String ourPet() { return "нашу " + whom(); }
    @Override String missingPetNoun() { return "собаки"; }
    @Override String habitatSearchText() { return "Ищу дикого волка у деревни."; }
    @Override String luringText() { return "Подманиваю волка костью."; }
    @Override String habitatTimeout() { return "У деревни дикого волка пока не нашёл."; }
    @Override String giftTimeout() { return "Костей так и не дождался. Займёмся собакой в другой раз."; }
    @Override String nearbyNone() { return "Рядом волков не вижу."; }
    @Override String wrongBaitLine() { return "Для волка нужны целые кости. Костную муку он не возьмёт."; }
    @Override String foundReportedLine() { return "Ага, вижу волка!"; }

    @Override String noBaitLine(boolean fed) {
        return fed ? "Кости кончились, а волк пока не приручился. Попробуем в другой раз."
                : "Костей так и не нашёл. Займёмся собакой в другой раз.";
    }

    @Override String baitQuestion(boolean fed) {
        return fed ? "Волк пока не приручился. У тебя есть ещё кости?"
                : "У тебя есть кости? Хочу волка приручить.";
    }

    @Override String answerCancelled() { return "Ладно, займёмся собакой в другой раз."; }
    @Override String giftLine() { return "Кинь мне пару костей или положи их в мою сумку."; }
    @Override String tamedLine() { return "Получилось! Теперь у нас своя собака."; }
    @Override String foundPetLine(boolean onShoulder) { return "Вот наша собака, я её нашёл!"; }
    @Override CompanionPet.PetNames petNames() { return PET_NAMES; }
    @Override CompanionPet.BaitWords baitWords() { return BAIT_WORDS; }

    @Override void setSitting(CompanionEntity owner, TamableAnimal animal, boolean sit) {
        animal.setOrderedToSit(sit);
        if (sit) animal.setTarget(null);
    }
}
