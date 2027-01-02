package dev.aicompanion.entity;

import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

public enum CompanionPet {
    CAT(new CatSpecies()),
    DOG(new DogSpecies()),
    PARROT(new ParrotSpecies());

    public enum Question { BAIT, BAIT_PERMISSION, HABITAT_PERMISSION, HABITAT_SEARCH }

    /**
     * Words the player calls this pet by, as regular-expression alternatives.
     *
     * @param male masculine nominative form, e.g. «кот»
     * @param female feminine nominative form, e.g. «кошка»
     * @param maleObject masculine object form used after a verb, e.g. «кота»
     * @param femaleObject feminine object form used after a verb, e.g. «кошку»
     */
    public record PetNames(String male, String female, String maleObject, String femaleObject) { }

    /**
     * Words a reply uses for this pet's bait, as regular-expression alternatives.
     *
     * @param bait the bait offered or given, e.g. «кости|кость»
     * @param unavailable genitive forms after «нет» or «не осталось», e.g. «костей»
     * @param supplies forms the player can hand over, e.g. «кость|кости»
     * @param search forms after «поискать» or «посмотреть», e.g. «кости|за костями»
     */
    public record BaitWords(String bait, String unavailable, String supplies, String search) { }

    public static final int MIN_SEARCH_RADIUS = 32, DEFAULT_SEARCH_RADIUS = 64, MAX_SEARCH_RADIUS = 128;

    public final String id;
    public final String habitat;
    final Class<? extends TamableAnimal> animal;
    final String about;
    final String whom;
    final PetSpecies species;

    CompanionPet(PetSpecies species) {
        this.species = species;
        this.id = species.id();
        this.habitat = species.habitat();
        this.animal = species.animal();
        this.about = species.about();
        this.whom = species.whom();
    }

    public static CompanionPet byId(String id) {
        for (CompanionPet kind : values()) if (kind.id.equals(id)) return kind;
        return null;
    }

    /** The kind whose «…_status» step this is, else null. */
    static CompanionPet ofStatusAction(String action) { return action.endsWith("_status") ? byId(action.substring(0, action.length() - "_status".length())) : null; }

    public static CompanionPet forTamingAction(String action) {
        return action != null && action.startsWith("tame_") ? byId(action.substring("tame_".length())) : null;
    }

    /** An order or a question about a pet as the list of what he is to do names it; any other action as it is. */
    public static String describe(String action) {
        if (action.equals("pet_location")) return "сказать, где питомец";
        for (CompanionPet kind : values()) {
            if (action.equals("tame_" + kind.id)) return "найти и приручить " + kind.whom;
            if (action.equals("find_" + kind.id)) return "найти " + kind.whom;
            if (action.equals("sit_" + kind.id)) return "усадить " + kind.whom;
            if (action.equals("follow_" + kind.id)) return "позвать " + kind.whom + " за собой";
            if (action.equals(kind.id + "_status")) return "рассказать о " + kind.about;
        }
        return action;
    }

    boolean accepts(ItemStack stack) {
        return species.accepts(stack);
    }

    Item bait(CompanionWorkItems items) {
        return species.bait(items);
    }

    public PetNames petNames() {
        return species.petNames();
    }

    public BaitWords baitWords() {
        return species.baitWords();
    }

    /** Extra regex alternative after the name forms when the player reports seeing the animal. */
    public String sightingExtra() {
        return species.sightingExtra();
    }

    /** The animal regex accepted in a search request. */
    public String searchAnimal(String animal) {
        return species.searchAnimal(animal);
    }

    /** Whether the reply says the whole bait was eaten. */
    public boolean saysBaitEaten(String reply) {
        return species.saysBaitEaten(reply);
    }

    /** Whether the text asks to look for this pet in the jungle. */
    public boolean asksJungleSearch(String text, String animal) {
        return species.asksJungleSearch(text, animal);
    }

    /** Whether the text cancels adoption without naming the animal. */
    public boolean cancelsWithoutNoun(String text) {
        return species.cancelsWithoutNoun(text);
    }

    /** Whether the text asks to carry this pet on the shoulder. */
    public boolean asksShoulderRide(String text, String animal) {
        return species.asksShoulderRide(text, animal);
    }

    /** Whether «хочу завести …» is understood for this pet. */
    public boolean acceptsWishToAdopt() {
        return species.acceptsWishToAdopt();
    }

    boolean isStray(TamableAnimal pet) {
        return species.isStray(pet);
    }
}
