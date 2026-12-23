package dev.aicompanion.client;

import dev.aicompanion.entity.CompanionItemLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.crafting.RecipeType;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

import java.util.List;
import java.util.function.Function;
import java.util.regex.Pattern;

/**
 * «Создай ведро», «скрафти 3 факела», «сделай каменный меч и дай его мне» without the model, for any thing the game has a name and
 * a recipe for (stream 20.12: a small local model answered such orders with talk, and nothing was made).
 */
final class CompanionCraftOrder {
    private static final Pattern ORDER = Pattern.compile("^(?:сделай|скрафти|создай|изготовь|смастери)(?:-?ка)? (.+)$");
    private static final Pattern FOR_PLAYER = Pattern.compile("(?U)\\b(?:для меня|мне)\\b");
    /** Words that change nothing in the order: craft_item makes new ones anyway. */
    private static final Pattern FILLER = Pattern.compile("(?U)\\b(?:для меня|мне|нам|себе|еще|нов(?:ый|ую|ое|ые|ых)|штук[иу]?)\\b");
    private static final int MOST = 64;

    private CompanionCraftOrder() { }

    /**
     * "companion work craft_item N id", with " give" when the thing is for the player («мне», «…и дай»). Short of materials, the step
     * gets them itself (CompanionPlanRunner). Null for the model: a name several things or none have («дверь», «доски»), a thing with
     * no recipe, several orders in one phrase, more than a stack.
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
        // No number taken out is one; a «0» or a number no order holds is the model's.
        int count = said.rest().equals(wanted) ? 1 : said.count();
        String noun = said.rest().replaceAll("(?U)\\bпечк\\p{L}*", "печь");
        if (count < 1 || count > MOST || !noun.matches("(?U)\\p{L}+(?: \\p{L}+)*")) return null;
        List<Item> found = CompanionItemLookup.exactly(noun, names).stream().filter(CompanionCraftOrder::made).toList();
        return found.size() != 1 ? null
                : "companion work craft_item " + count + " " + BuiltInRegistries.ITEM.getKey(found.getFirst()) + (give ? " give" : "");
    }

    /** Whether a bench or a furnace makes it: a thing with no recipe («седло») is for the model to explain. */
    private static boolean made(Item item) {
        var server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) return false;
        return server.getRecipeManager().getRecipes().stream().map(holder -> holder.value())
                .anyMatch(recipe -> (recipe.getType() == RecipeType.CRAFTING || recipe.getType() == RecipeType.SMELTING)
                        && recipe.getResultItem(server.registryAccess()).is(item));
    }
}
