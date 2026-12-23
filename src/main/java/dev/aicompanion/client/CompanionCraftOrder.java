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
    /** «Ещё один щит»: a second single thing right after the first is refused (CompanionEntity.alreadyMade), so the model hears it. */
    private static final Pattern AGAIN = Pattern.compile("(?U)\\b(?:еще|нов(?:ый|ую|ое|ые|ых))\\b");
    /** «Пару ботинок» is one item of the game, «пару факелов» two. */
    private static final Pattern PAIR = Pattern.compile("(?U)\\bпар[ауы]\\b");
    /** Said of other things than the item: «сделай крюк», and forms that only sound like «Уголь» and «Часы». */
    private static final Set<String> OTHER_SENSE = Set.of("крюк", "угол", "час");
    private static final int MOST = 64;

    private CompanionCraftOrder() { }

    /**
     * "companion work craft_item N id", with " give" when the thing is for the player («мне», «…и дай»). Short of materials, the step
     * gets them itself (CompanionPlanRunner). With no number said it is one craft: «сделай мне факелы» makes and hands over four.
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
        String noun = said.rest().replaceAll("(?U)\\bпечк\\p{L}*", "печь");
        if (OTHER_SENSE.contains(noun) || !noun.matches("(?U)\\p{L}+(?: \\p{L}+)*")) return null;
        List<Item> found = CompanionItemLookup.exactly(noun, names);
        if (found.size() != 1) return null;
        Item item = found.getFirst();
        ItemStack one = new ItemStack(item);
        if (AGAIN.matcher(rest).find() && one.getMaxStackSize() == 1
                || PAIR.matcher(rest).find() && (one.is(ItemTags.FOOT_ARMOR) || one.is(ItemTags.LEG_ARMOR) || one.is(Items.SHEARS))) return null;
        int batch = batch(item), count = counted ? said.count() : batch;
        // A «0» or a number no order holds is the model's.
        return batch == 0 || count < 1 || count > MOST ? null
                : "companion work craft_item " + count + " " + BuiltInRegistries.ITEM.getKey(item) + (give ? " give" : "");
    }

    /**
     * How many one craft makes, 0 when neither a bench nor a furnace makes it: a thing with no recipe («седло») is for the model to
     * explain. The recipe named as the thing is its usual one (four sticks of planks, not one of bamboo); what a furnace gives comes
     * one by one, though a block of it breaks into nine.
     */
    private static int batch(Item item) {
        var server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) return 0;
        int batch = 0;
        boolean smelted = false;
        for (var holder : server.getRecipeManager().getRecipes()) {
            var recipe = holder.value();
            if (recipe.getType() != RecipeType.CRAFTING && recipe.getType() != RecipeType.SMELTING) continue;
            ItemStack result = result(recipe, server.registryAccess());
            if (!result.is(item)) continue;
            smelted |= recipe.getType() == RecipeType.SMELTING;
            batch = Math.max(batch, holder.id().equals(BuiltInRegistries.ITEM.getKey(item)) ? result.getCount() : 1);
        }
        return smelted ? 1 : batch;
    }

    /** The recipe of another mod may have no result to show, or fail on asking: the chat goes on without it. */
    private static ItemStack result(Recipe<?> recipe, HolderLookup.Provider registries) {
        try {
            ItemStack result = recipe.getResultItem(registries);
            return result == null ? ItemStack.EMPTY : result;
        } catch (RuntimeException broken) { return ItemStack.EMPTY; }
    }
}
