package dev.aicompanion.entity;

import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

public enum CompanionPet {
    CAT(new CatSpecies()),
    DOG(new DogSpecies()),
    PARROT(new ParrotSpecies());

    public enum Question { BAIT, BAIT_PERMISSION, HABITAT_PERMISSION, HABITAT_SEARCH }

    /** The words the player calls this pet by, and how the bait is named in an answer. */
    public record Words(String male, String female, String maleObject, String femaleObject,
                        String bait, String unavailable, String supplies, String search,
                        String catExtra, boolean cat, boolean parrot) { }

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

    public Words words() {
        return species.words();
    }

    boolean isStray(TamableAnimal pet) {
        return species.isStray(pet);
    }
}
