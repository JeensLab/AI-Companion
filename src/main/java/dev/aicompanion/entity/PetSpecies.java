package dev.aicompanion.entity;

import java.util.EnumSet;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** Everything one kind of pet needs: its bait, searches, messages and lure behaviour. */
abstract class PetSpecies {
    abstract String id();

    abstract String habitat();

    abstract Class<? extends TamableAnimal> animal();

    abstract String about();

    abstract String whom();

    abstract boolean accepts(ItemStack stack);

    abstract Item bait(CompanionWorkItems items);

    abstract int wrongBaitCount(CompanionWorkItems items);

    abstract String cancelLine();

    abstract String keptBait();

    abstract String noPet();

    abstract String foundWild();

    abstract String baitForPet();

    abstract String[] praiseLines();

    abstract String praiseExtra(boolean justFed);

    abstract String disabledLine();

    abstract String noStrayLine(boolean onlyPets, int turn);

    abstract String missingPetNoun();

    abstract String habitatSearchText();

    abstract String luringText();

    abstract String habitatTimeout();

    abstract String giftTimeout();

    abstract String nearbyNone();

    abstract String wrongBaitLine();

    abstract String foundReportedLine();

    abstract String noBaitLine(boolean fed);

    abstract String baitQuestion(boolean fed);

    abstract String answerCancelled();

    abstract String habitatPlace();

    abstract String habitatPhrase();

    abstract String giftLine();

    abstract String tamedLine();

    abstract String foundPetLine(boolean onShoulder);

    abstract CompanionPet.Words words();

    String saveKey() {
        return Character.toUpperCase(id().charAt(0)) + id().substring(1);
    }

    String ourPet() {
        return "нашего " + whom();
    }

    String destination() {
        return "деревню";
    }

    String foundSelfLine() {
        return "О, сам нашёл " + foundWild() + "!";
    }

    boolean isStray(TamableAnimal pet) {
        return animal().isInstance(pet) && pet.isAlive() && !pet.isTame() && pet.getOwnerUUID() == null
                && (!(pet instanceof Wolf wolf) || !wolf.isAngry());
    }

    boolean atHabitat(ServerLevel level, CompanionEntity owner) {
        return CompanionCourse.atVillage(level, owner);
    }

    int lureRadius() {
        return 6;
    }

    double feedReach() {
        return 3.5;
    }

    int lureGoalPriority() {
        return 3;
    }

    EnumSet<Goal.Flag> lureFlags() {
        return EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK);
    }

    int lureCanUseRadius() {
        return 8;
    }

    boolean requiresUpdateEveryTick() {
        return false;
    }

    void lureTick(TamableAnimal animal, CompanionEntity owner) {
        animal.getLookControl().setLookAt(owner, 30, 30);
        if (animal.distanceToSqr(owner) <= 1.5 * 1.5) animal.getNavigation().stop();
        else if (animal.tickCount % 10 == 0 || animal.getNavigation().isDone()) animal.getNavigation().moveTo(owner, .6);
    }

    void lureSound(TamableAnimal animal) {
    }

    int tameRollBound() {
        return 3;
    }

    void setSitting(CompanionEntity owner, TamableAnimal animal, boolean sit) {
        animal.setOrderedToSit(sit);
    }
}
