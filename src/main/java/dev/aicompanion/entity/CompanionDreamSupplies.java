package dev.aicompanion.entity;

import dev.aicompanion.dream.DreamProject;
import dev.aicompanion.dream.DreamWorkshop;
import dev.aicompanion.dream.Dreams;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Recount the unfinished work on every trip. A recipe, a pickup or a player's repair changes the next trip. */
final class CompanionDreamSupplies {
    private CompanionDreamSupplies() { }

    private static int available(CompanionEntity owner, ItemStack stack) {
        if (stack.isEmpty() || !stack.getComponentsPatch().isEmpty() || owner.carriedForPlayer(stack)
                || owner.keptForPlayer(stack.getItem()) > 0) return 0;
        String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        return owner.forPlayer.kept(id) == 0 ? stack.getCount() : 0;
    }

    static int slot(CompanionEntity owner, Item item) {
        for (int i = 0; i < owner.getContainerSize(); i++) {
            var stack = owner.getItem(i);
            if (matches(stack, item) && available(owner, stack) > 0) return i;
        }
        return -1;
    }

    private static boolean matches(ItemStack stack, Item item) {
        if (item == Items.OAK_PLANKS) return stack.is(ItemTags.PLANKS);
        if (item == Items.OAK_FENCE) return stack.getItem() instanceof BlockItem block
                && block.getBlock().defaultBlockState().is(net.minecraft.tags.BlockTags.WOODEN_FENCES);
        if (item == Items.OAK_FENCE_GATE) return stack.getItem() instanceof BlockItem block
                && block.getBlock() instanceof net.minecraft.world.level.block.FenceGateBlock;
        return stack.is(item);
    }

    static int plank(CompanionEntity owner) { return slot(owner, Items.OAK_PLANKS); }

    static int log(CompanionEntity owner) {
        for (int i = 0; i < owner.getContainerSize(); i++) {
            var stack = owner.getItem(i);
            if (stack.is(ItemTags.LOGS) && available(owner, stack) > 0 && boards(stack) != Items.AIR) return i;
        }
        return -1;
    }

    private static Item boards(ItemStack log) {
        String path = BuiltInRegistries.ITEM.getKey(log.getItem()).getPath();
        String wood = path.replaceFirst("^stripped_", "").replaceFirst("_(log|wood|stem|hyphae)$", "");
        return BuiltInRegistries.ITEM.get(ResourceLocation.withDefaultNamespace(wood + "_planks"));
    }

    record Order(String action, int count, String note) { }

    private static Map<Item, Integer> remaining(ServerLevel level, DreamProject project, BlockPos base, boolean gift) {
        var needs = new LinkedHashMap<Item, Integer>();
        needs.put(Items.OAK_PLANKS, 1); // The carved keepsake also needs one log, covered by the normal stock.
        var origin = DreamWorkshop.origin(project, base);
        if (!gift) for (var piece : DreamWorkshop.plan(project).pieces()) {
            var pos = origin.offset(piece.offset());
            if (level.hasChunkAt(pos) && piece.matches(level.getBlockState(pos))) continue;
            needs.merge(piece.state().getBlock().asItem(), 1, Integer::sum);
        }
        return needs;
    }

    // The preview and the actual surplus delivery must set aside the same unfinished pieces.
    static void keepForDream(CompanionEntity owner, int[] keeps) {
        var player = owner.getOwnerPlayer();
        if (player == null || !owner.autonomy().staysAtWork() || !Dreams.enabled(player)
                || !(owner.level() instanceof ServerLevel level) || player.level() != level) return;
        var journal = Dreams.read(player);
        var project = DreamProject.of(journal.active());
        if (project == null || journal.gift() != null || Dreams.hasSite(player, project.dream)) return;
        var base = DreamWorkshop.base(player, project);
        if (base == null) return;
        var needs = remaining(level, project, base, journal.fulfilled());
        for (int i = 0; i < keeps.length; i++) {
            var stack = owner.getItem(i);
            if (stack.isEmpty()) continue;
            for (var need : needs.entrySet()) if (need.getValue() > 0 && matches(stack, need.getKey())) {
                int count = Math.min(available(owner, stack), need.getValue());
                keeps[i] = Math.max(keeps[i], count);
                need.setValue(need.getValue() - count);
            }
        }
    }

    static Order prepare(CompanionEntity owner, ServerLevel level, DreamProject project, BlockPos base, boolean gift) {
        var needs = remaining(level, project, base, gift);
        int planks = needs.remove(Items.OAK_PLANKS);
        if (project == DreamProject.CITY && planks > 1) {
            int soil = DreamWorkshop.origin(project, base).getY() - base.getY() + 1 - CompanionPillarPlan.soilCount(owner.temporaryPillar);
            if (soil > 0) return new Order("gather_dirt", Math.min(32, soil), "Собираю землю для временной опоры.");
        }
        return prepareTimber(owner, planks, needs);
    }

    /** Count ingredients for the remaining pieces, including the board and log reserved for the gift. */
    static Order prepareTimber(CompanionEntity owner, int planks, Map<Item, Integer> pieces) {
        var needs = new LinkedHashMap<>(pieces);
        int logs = 0, sticks = 0;
        var woodStock = new LinkedHashMap<Item, Integer>();
        for (var stack : owner.companionInventory) {
            int amount = available(owner, stack);
            if (amount == 0) continue;
            if (stack.is(ItemTags.LOGS) && boards(stack) != Items.AIR) {
                logs += amount;
                woodStock.merge(boards(stack), 4 * amount, Integer::sum);
            } else if (stack.is(ItemTags.PLANKS)) {
                planks -= amount;
                woodStock.merge(stack.getItem(), amount, Integer::sum);
            } else if (stack.is(Items.STICK)) sticks += amount;
            else for (var need : needs.entrySet()) if (matches(stack, need.getKey()))
                need.setValue(need.getValue() - amount);
        }
        needs.values().removeIf(n -> n <= 0);
        // Surplus boards and sticks from earlier projects can go straight into the next recipe.
        int fences = (needs.getOrDefault(Items.OAK_FENCE, 0) + 2) / 3;
        int gates = needs.getOrDefault(Items.OAK_FENCE_GATE, 0);
        int stickBatches = (Math.max(0, 2 * fences + 4 * gates - sticks) + 3) / 4;
        int shelves = needs.getOrDefault(Items.CHISELED_BOOKSHELF, 0);
        int timber = planks + 4 * fences + 2 * gates + 2 * stickBatches + 6 * shelves + 3 * ((shelves + 1) / 2);
        if (!needs.isEmpty() && !owner.hasCraftingTableNearby() && slot(owner, Items.CRAFTING_TABLE) < 0) timber += 4;
        int shortfall = 1 + (Math.max(0, timber) + 3) / 4 - logs;
        if (shortfall > 0) return new Order("gather_wood", Math.min(16, shortfall), "Заготавливаю дерево для мечты.");
        if (needs.isEmpty() && planks <= 0) return null;
        // The same recipe and physical workbench rules as a direct crafting order.
        if (owner.companionInventory.stream().anyMatch(s -> !s.isEmpty() && (owner.carriedForPlayer(s)
                || owner.keptForPlayer(s.getItem()) > 0 || owner.forPlayer.kept(BuiltInRegistries.ITEM.getKey(s.getItem()).toString()) > 0)))
            return new Order("wait", 0, "Сначала отдам тебе отложенные вещи.");
        Item item;
        int count;
        if (!needs.isEmpty()) {
            Map.Entry<Item, Integer> next = needs.entrySet().iterator().next();
            item = next.getKey();
            if (item == Items.OAK_FENCE || item == Items.OAK_FENCE_GATE) {
                var largest = woodStock.entrySet().stream().max(Map.Entry.comparingByValue()).orElseThrow();
                String wood = BuiltInRegistries.ITEM.getKey(largest.getKey()).getPath().replaceFirst("_planks$", "");
                item = BuiltInRegistries.ITEM.get(ResourceLocation.withDefaultNamespace(
                        wood + (item == Items.OAK_FENCE ? "_fence" : "_fence_gate")));
            }
            count = Math.min(6, next.getValue());
        } else {
            var wood = owner.getItem(log(owner));
            item = boards(wood);
            count = Math.min(32, Math.min(wood.getCount() * 4, planks));
        }
        var result = owner.craftItemResult(BuiltInRegistries.ITEM.getKey(item).toString(), count);
        // Mixed woods may cover the total but still fall short of one same-wood recipe.
        if (result.status() == CompanionActionResult.Status.SHORTAGE)
            return new Order("gather_wood", 1, "Нужна ещё древесина для крафта.");
        return result.success() ? new Order("craft", 0, "Готовлю детали на верстаке.") : new Order("wait", 0, result.message());
    }
}
