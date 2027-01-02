package dev.aicompanion.client;

import dev.aicompanion.entity.CompanionItemLookup;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeType;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;

/**
 * «Создай ведро», «скрафти 3 факела», «сделай каменный меч и дай его мне» without the model, for any thing the game has a name and
 * a recipe for (stream 20.12: a small local model answered such orders with talk, and nothing was made).
 */
final class CompanionCraftOrder {
    private static final Pattern ORDER = Pattern.compile("^(?:сделай|скрафти|создай|изготовь|смастери)(?:-?ка)? (.+)$");
    private static final Pattern FOR_PLAYER = Pattern.compile("(?U)\\b(?:для меня|мне)\\b");
    /** Words that change nothing in the order: craft_item makes new ones anyway (but see {@link #AGAIN}). */
    private static final Pattern FILLER = Pattern.compile("(?U)\\b(?:для меня|мне|нам|себе|еще|нов(?:ый|ую|ое|ые|ых)|штук[иу]?)\\b");
    /** «Сделай ещё один щит»: a second single thing of his own is refused right after the first (CompanionEntity.alreadyMade), so the model hears it. */
    private static final Pattern AGAIN = Pattern.compile("(?U)\\b(?:еще|нов(?:ый|ую|ое|ые|ых))\\b");
    /** «Пару ботинок» is one item of the game, «пару факелов» two. */
    static final Pattern PAIR = Pattern.compile("(?U)\\bпар[ауы]\\b");
    /** Said of other things than the item: «сделай крюк», «дай свет», and forms that only sound like «Уголь» and «Часы». */
    static final Set<String> OTHER_SENSE = Set.of("крюк", "угол", "угла", "углы", "час", "свет");
    private static final int MOST = 64;

    private CompanionCraftOrder() { }

    /**
     * "companion work craft_item N id", with " give" when the thing is for the player («мне», «…и дай»). Short of materials, the step
     * gets them itself (CompanionPlanRunner). With no number said it is one craft of whatever recipe the materials allow, and
     * N = {@link PlannedAction#JUST_MADE} hands all of it over: «сделай мне факелы» makes and hands over four.
     * Null for the model: a name several things or none have («дверь», «пластинка»), a thing with no recipe, several orders in one
     * phrase, more than a stack.
     */
    static String route(String text, String companionName, Function<Item, String> names) {
        var order = ORDER.matcher(CompanionWorkCommands.plain(text, companionName).replaceAll("\\s+", " "));
        if (!order.matches()) return null;
        String rest = order.group(1);
        var handed = CompanionWorkCommands.BREAK_GIVE.matcher(rest);
        boolean give = handed.matches();
        if (give) rest = handed.group(1);
        give |= FOR_PLAYER.matcher(rest).find();
        String wanted = FILLER.matcher(rest).replaceAll(" ").replaceAll("\\s+", " ").trim();
        var said = CompanionNumbers.parse(wanted);
        boolean counted = !said.rest().equals(wanted);
        String noun = furnace(said.rest());
        if (OTHER_SENSE.contains(noun) || !CompanionOrderWords.NOUN.matcher(noun).matches()) return null;
        List<Item> found = CompanionItemLookup.exactly(noun, names);
        if (found.size() != 1) return null;
        Item item = found.getFirst();
        ItemStack one = new ItemStack(item);
        if (!give && AGAIN.matcher(rest).find() && one.getMaxStackSize() == 1
                || PAIR.matcher(rest).find() && (one.is(ItemTags.FOOT_ARMOR) || one.is(ItemTags.LEG_ARMOR) || one.is(Items.SHEARS))) return null;
        // A «0» or a number no order holds is the model's.
        if (!hasRecipe(item) || counted && (said.count() < 1 || said.count() > MOST)) return null;
        int count = counted ? said.count() : give ? PlannedAction.JUST_MADE : 1;
        return "companion work craft_item " + count + " " + BuiltInRegistries.ITEM.getKey(item) + (give ? " give" : "");
    }

    /** «Печку» is the furnace, which the game names «Печь». */
    static String furnace(String noun) { return noun.replaceAll("(?U)\\bпечк\\p{L}*", "печь"); }

    /** Whether a bench or a furnace makes it: a thing with no recipe («седло») is for the model to explain. */
    private static boolean hasRecipe(Item item) {
        var server = ServerLifecycleHooks.getCurrentServer();
        return server != null && server.getRecipeManager().getRecipes().stream().map(holder -> holder.value())
                .anyMatch(recipe -> (recipe.getType() == RecipeType.CRAFTING || recipe.getType() == RecipeType.SMELTING
                        || recipe instanceof net.minecraft.world.item.crafting.SmithingTransformRecipe)
                        && result(recipe, server.registryAccess()).is(item));
    }

    /** The recipe of another mod may have no result to show, or fail on asking: the chat goes on without it. */
    private static ItemStack result(Recipe<?> recipe, HolderLookup.Provider registries) {
        try {
            ItemStack result = recipe.getResultItem(registries);
            return result == null ? ItemStack.EMPTY : result;
        } catch (RuntimeException broken) { return ItemStack.EMPTY; }
    }
}
