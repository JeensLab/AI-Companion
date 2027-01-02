package dev.aicompanion.client;

import dev.aicompanion.entity.CompanionCrafting;
import dev.aicompanion.entity.CompanionOre;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** What the steps of an order bring to the bag, and the line that names what a craft still lacks. */
final class CompanionPlanHaul {
    /** Steps whose count is not a count of the item they name (the craft is the lack itself, a bag check, a bucket-limited fill, plants, an animal). */
    private static final Set<String> UNCOUNTED = Set.of("craft_item", "verify_item", "mine_obsidian", "harvest_crops", "hunt_animals");

    private CompanionPlanHaul() { }

    /**
     * What a craft lacks, from its order planned afresh (Port.craftLack): «Не хватает «Уголь»: нужно ещё 4.», with what the bag holds of an item
     * that is no family («…, у меня 5»), «Не хватает брёвен: нужно ещё 2.» for cobblestone and for logs of an order that takes any kind (a ladder; an
     * oak door names «Дубовое бревно»). The number is what the chain brings of it, said only when the bag with the chain's haul makes the order;
     * else the material without a number, «Не хватает «Дубовое бревно».»
     */
    static String lackLine(CompanionCrafting.Lack lack, List<PlannedAction> steps, int have) {
        int more = 0;
        if (lack.made()) for (ItemStack brought : haul(steps, lack.item())) if (brought.is(lack.item())) more += brought.getCount();
        String name = "«" + CompanionDialogue.itemName(BuiltInRegistries.ITEM.getKey(lack.item()).toString()) + "»";
        if (more == 0) return "Не хватает " + name + ".";
        String word = lack.anyKind() ? "брёвен" : lack.item() == Items.COBBLESTONE ? "булыжника" : null;
        return "Не хватает " + (word == null ? name : word) + ": нужно ещё " + more
                + (word == null && have > 0 ? ", у меня " + have : "") + ".";
    }

    /**
     * What the chain's steps bring to the bag as their counts say, for an order that lacks the item: a wood search the logs it names, else the
     * lacked log when trees give it, else oak (it cuts trees, not stems); a stone search cobblestone; ore one item a block where a block gives one;
     * a smelt what comes out of the furnace, for stone is smelted by the name of its cobblestone (CompanionSmelting.named) and charcoal does for
     * the coal lacked; any other counted step its item. Crafts are left out: the order's own plan makes them again from the rest.
     */
    static List<ItemStack> haul(List<PlannedAction> steps, Item lacked) {
        List<ItemStack> haul = new ArrayList<>();
        for (PlannedAction step : steps) {
            Item item = switch (step.type()) {
                case "gather_wood" -> step.item() != null && !step.item().isEmpty() ? item(step.item())
                        : Block.byItem(lacked).defaultBlockState().is(BlockTags.OVERWORLD_NATURAL_LOGS) ? lacked : Items.OAK_LOG;
                case "gather_stone" -> Items.COBBLESTONE;
                case "smelt_items" -> "minecraft:cobblestone".equals(step.item()) ? Items.STONE
                        : lacked == Items.COAL && "minecraft:charcoal".equals(step.item()) ? lacked : item(step.item());
                case "mine_ore" -> {
                    var kind = CompanionOre.Kind.of(step.item());
                    yield kind != null && oneDrop(kind) ? kind.drop : Items.AIR;
                }
                default -> UNCOUNTED.contains(step.type()) ? Items.AIR : item(step.item());
            };
            for (int left = step.count(); item != Items.AIR && left > 0; left -= item.getDefaultMaxStackSize())
                haul.add(new ItemStack(item, Math.min(left, item.getDefaultMaxStackSize())));
        }
        return haul;
    }

    private static Item item(String id) {
        var key = id == null ? null : ResourceLocation.tryParse(id);
        return key == null ? Items.AIR : BuiltInRegistries.ITEM.getOptional(key).orElse(Items.AIR);
    }

    /** Whether a block of the ore gives one item (copper, lapis and redstone give several: their step counts blocks, not items). */
    private static boolean oneDrop(CompanionOre.Kind kind) {
        return switch (kind) {
            case COPPER, LAPIS, REDSTONE -> false;
            case COAL, IRON, GOLD, DIAMOND, EMERALD, QUARTZ -> true;
        };
    }
}
