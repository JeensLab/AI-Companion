package dev.aicompanion.entity;

import java.util.EnumSet;
import java.util.function.IntSupplier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** Everything one kind of pet needs: its bait, searches, messages and lure behaviour. */
abstract class PetSpecies {
    private static final int DEFAULT_LURE_RADIUS = 6;
    private static final double DEFAULT_FEED_REACH = 3.5;
    private static final int DEFAULT_LURE_GOAL_PRIORITY = 3;
    private static final int DEFAULT_LURE_CAN_USE_RADIUS = 8;
    private static final int DEFAULT_TAME_ROLL_BOUND = 3;
    private static final float LOOK_TURN_SPEED = 30f;
    private static final double LURE_STOP_DISTANCE = 1.5;
    private static final int LURE_MOVE_EVERY_TICKS = 10;
    private static final double LURE_MOVE_SPEED = .6;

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

    /** The refusal when no stray is found; only a rotating answer may consume the line supplier. */
    abstract String noStrayLine(boolean onlyPets, IntSupplier emptyLine);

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

    abstract String giftLine();

    abstract String tamedLine();

    abstract String foundPetLine(boolean onShoulder);

    /** The words the player calls this pet by. */
    abstract CompanionPet.PetNames petNames();

    /** The words a reply uses for this pet's bait. */
    abstract CompanionPet.BaitWords baitWords();

    String saveKey() {
        return Character.toUpperCase(id().charAt(0)) + id().substring(1);
    }

    String ourPet() {
        return "нашего " + whom();
    }

    String destination() {
        return "деревню";
    }

    String missingPetNoun() {
        return whom();
    }

    String habitatPlace() {
        return "деревня";
    }

    String habitatPhrase() {
        return "в деревне";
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

    /** Extra regex alternative added to the sighting's animal words; a cat also hears «ката». */
    String sightingExtra() {
        return "";
    }

    /** The animal regex accepted in a search request; a cat also hears «ката». */
    String searchAnimal(String animal) {
        return animal;
    }

    /** Whether the reply says the whole bait was eaten, as the cat's «рыбу съел». */
    boolean saysBaitEaten(String reply) {
        return false;
    }

    /** Whether the text asks to look for this pet in the jungle. */
    boolean asksJungleSearch(String text, String animal) {
        return false;
    }

    /** Whether the text cancels adoption without naming the animal. */
    boolean cancelsWithoutNoun(String text) {
        return false;
    }

    /** Whether the text asks to carry this pet on the shoulder. */
    boolean asksShoulderRide(String text, String animal) {
        return false;
    }

    /** Whether «хочу завести …» is understood for this pet. */
    boolean acceptsWishToAdopt() {
        return false;
    }

    int lureRadius() {
        return DEFAULT_LURE_RADIUS;
    }

    double feedReach() {
        return DEFAULT_FEED_REACH;
    }

    int lureGoalPriority() {
        return DEFAULT_LURE_GOAL_PRIORITY;
    }

    EnumSet<Goal.Flag> lureFlags() {
        return EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK);
    }

    int lureCanUseRadius() {
        return DEFAULT_LURE_CAN_USE_RADIUS;
    }

    boolean requiresUpdateEveryTick() {
        return false;
    }

    void lureTick(TamableAnimal animal, CompanionEntity owner) {
        animal.getLookControl().setLookAt(owner, LOOK_TURN_SPEED, LOOK_TURN_SPEED);
        if (animal.distanceToSqr(owner) <= LURE_STOP_DISTANCE * LURE_STOP_DISTANCE) {
            animal.getNavigation().stop();
            return;
        }
        lureMove(animal, owner);
    }

    /** How the animal moves toward the owner while it is out of reach of the bait. */
    void lureMove(TamableAnimal animal, CompanionEntity owner) {
        if (animal.tickCount % LURE_MOVE_EVERY_TICKS == 0 || animal.getNavigation().isDone())
            animal.getNavigation().moveTo(owner, LURE_MOVE_SPEED);
    }

    void lureSound(TamableAnimal animal) {
    }

    int tameRollBound() {
        return DEFAULT_TAME_ROLL_BOUND;
    }

    void setSitting(CompanionEntity owner, TamableAnimal animal, boolean sit) {
        animal.setOrderedToSit(sit);
    }
}
