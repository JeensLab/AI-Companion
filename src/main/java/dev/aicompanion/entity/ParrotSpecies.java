package dev.aicompanion.entity;

import java.util.EnumSet;
import java.util.function.IntSupplier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.Parrot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** The parrot: seeds, a jungle search and a bird that flies down to the hand. */
final class ParrotSpecies extends PetSpecies {
    private static final int LURE_RADIUS = 12;
    private static final int LURE_GOAL_PRIORITY = 1;
    private static final int TAME_ROLL_BOUND = 10;
    private static final double HAND_DROP = .45;
    private static final double FLY_SPEED = .8;
    private static final String[] PRAISE = {
            "У нас уже есть свой попугай. Видел, какое у него оперение?",
            "Наш пернатый уже с нами. И слух у него получше моего!",
            "Есть у нас попугай. Отличный попутчик, особенно когда дорога длинная."
    };
    private static final CompanionPet.PetNames PET_NAMES = new CompanionPet.PetNames(
            "(?:попугай|попугайчик)", "(?:птица|птичка)", "(?:попугая|попугайчика)", "(?:птицу|птичку)");
    private static final CompanionPet.BaitWords BAIT_WORDS = new CompanionPet.BaitWords(
            "семена|семечки", "семян|семена|семечек|семечки",
            "семена|семенами|семечки|семечками", "семена|семечки|за семенами|за семечками");

    @Override String id() { return "parrot"; }
    @Override String saveKey() { return "Parrot"; }
    @Override String habitat() { return "jungle"; }
    @Override Class<? extends TamableAnimal> animal() { return Parrot.class; }
    @Override String about() { return "попугае"; }
    @Override String whom() { return "попугая"; }

    @Override boolean accepts(ItemStack stack) { return stack.is(ItemTags.PARROT_FOOD); }

    @Override Item bait(CompanionWorkItems items) {
        return items.carriedItems().stream().filter(this::accepts).map(ItemStack::getItem).findFirst().orElse(Items.AIR);
    }

    @Override int wrongBaitCount(CompanionWorkItems items) {
        return items.carriedItems().stream().filter(stack -> stack.is(ItemTags.PARROT_POISONOUS_FOOD))
                .mapToInt(ItemStack::getCount).sum();
    }

    @Override String cancelLine() { return "Ладно, займёмся попугаем потом. Семена приберегу."; }
    @Override String keptBait() { return "Семена сохранил."; }
    @Override String noPet() { return "Своего попугая у меня пока нет."; }
    @Override String foundWild() { return "дикого попугая"; }
    @Override String baitForPet() { return "семена для попугая"; }
    @Override String[] praiseLines() { return PRAISE; }

    @Override String praiseExtra(boolean justFed) {
        return justFed ? "У нас свой красавец уже есть. Только что семечки у меня клевал!"
                : "Есть у нас попугай. Никто так здорово не передразнивает мобов.";
    }

    @Override String disabledLine() { return "«Свой попугай» выключен в настройках поведения."; }

    @Override String noStrayLine(boolean onlyPets, IntSupplier emptyLine) {
        return onlyPets ? "Все попугаи поблизости уже ручные." : "Диких попугаев рядом не вижу. Они водятся в джунглях.";
    }

    @Override String destination() { return "джунгли"; }
    @Override String habitatSearchText() { return "Ищу дикого попугая в джунглях."; }
    @Override String luringText() { return "Подманиваю попугая семенами."; }
    @Override String habitatTimeout() { return "Осмотрелся в джунглях, но попугая пока не нашёл."; }
    @Override String giftTimeout() { return "Семян так и не дождался. Займёмся попугаем в другой раз."; }
    @Override String nearbyNone() { return "Рядом попугаев не вижу."; }
    @Override String wrongBaitLine() { return "Для попугая нужны семена. Печеньем его кормить опасно."; }
    @Override String foundReportedLine() { return "Ага, вижу попугая!"; }

    @Override String noBaitLine(boolean fed) {
        return fed ? "Семена кончились, а попугай ещё дичится. Попробуем в другой раз."
                : "Семян так и не нашёл. Займёмся попугаем в другой раз.";
    }

    @Override String baitQuestion(boolean fed) {
        return fed ? "Попугай пока дичится. У тебя ещё семян не осталось?"
                : "У тебя есть семена? Хочу попугая угостить.";
    }

    @Override String answerCancelled() { return "Ладно, займёмся попугаем в другой раз."; }
    @Override String habitatPlace() { return "джунгли"; }
    @Override String habitatPhrase() { return "в джунглях"; }
    @Override String giftLine() { return "Кинь мне горсть семян или положи их в мою сумку."; }
    @Override String tamedLine() { return "Смотри, уже берёт семечки с руки! Теперь у нас свой попугай."; }

    @Override String foundPetLine(boolean onShoulder) {
        return onShoulder ? "Наш попугай у меня на плече!" : "А вот и наш попугай!";
    }

    @Override CompanionPet.PetNames petNames() { return PET_NAMES; }
    @Override CompanionPet.BaitWords baitWords() { return BAIT_WORDS; }

    @Override boolean asksJungleSearch(String text, String animal) {
        return text.matches("(?:пошли|пойдем|давай) (?:в джунгли (?:искать|поискать) " + animal
                + "|(?:искать|поискать) " + animal + " в джунглях)|(?:найди|поищи) " + animal + " в джунглях");
    }

    @Override boolean asksShoulderRide(String text, String animal) {
        return text.matches("(?:позови|возьми|посади) " + animal + " (?:себе )?на плечо");
    }

    @Override boolean acceptsWishToAdopt() { return true; }

    @Override boolean atHabitat(ServerLevel level, CompanionEntity owner) {
        return level.getBiome(owner.blockPosition()).is(BiomeTags.IS_JUNGLE);
    }

    @Override int lureRadius() { return LURE_RADIUS; }
    @Override double feedReach() { return LURE_RADIUS; }
    @Override int lureGoalPriority() { return LURE_GOAL_PRIORITY; }
    @Override EnumSet<Goal.Flag> lureFlags() { return EnumSet.of(Goal.Flag.MOVE); }
    @Override int lureCanUseRadius() { return LURE_RADIUS; }
    @Override boolean requiresUpdateEveryTick() { return true; }

    @Override void lureMove(TamableAnimal animal, CompanionEntity owner) {
        // Flying paths may end in a treetop. Fly toward the visible food with the bird's own movement controller.
        var hand = owner.getEyePosition().subtract(0, HAND_DROP, 0);
        if (animal.level().noBlockCollision(animal, animal.getBoundingBox().move(hand.subtract(animal.position())))) {
            animal.getNavigation().stop();
            animal.getMoveControl().setWantedPosition(hand.x, hand.y, hand.z, FLY_SPEED);
        }
    }

    @Override void lureSound(TamableAnimal animal) { animal.playSound(SoundEvents.PARROT_EAT, 1, 1); }
    @Override int tameRollBound() { return TAME_ROLL_BOUND; }

    @Override void setSitting(CompanionEntity owner, TamableAnimal animal, boolean sit) {
        if (sit && animal.getVehicle() == owner) animal.stopRiding();
        animal.setOrderedToSit(sit);
    }
}
