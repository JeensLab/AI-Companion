package dev.aicompanion.entity;

import java.util.ArrayList;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;

/** What an ore order promises: what the bag, the drops on the ground and the ore in sight really give. */
final class CompanionWorkOre {
    private CompanionWorkOre() { }

    static int orePromise(CompanionWork w, String item, int count) {
        CompanionOre.Kind kind = CompanionOre.Kind.of(item);
        if (kind == null || w == null || !(w.owner.level() instanceof ServerLevel level)) return Math.max(1, count);
        int held = w.items.countCarried(kind.drop);
        CompanionOre.Search search = new CompanionOre.Search(level, w.owner.blockPosition(), w.owner, w.owner.getSearchRadius(), kind);
        for (int share = 0; share < 64 && !search.scan(level); share++) { }
        int found = search.visibleCount(level, pos -> w.owner.errand.within(pos));
        String drop = BuiltInRegistries.ITEM.getKey(kind.drop).toString();
        int onGround = CompanionPickUp.lying(level, w.owner.blockPosition(), w.owner.pickUpRadius(), drop, w.owner.getOwnerId());
        return orePromise(w, count, held, onGround, found);
    }

    static int orePromise(CompanionWork w, int count, int held, int onGround, int available) {
        return Math.max(1, Math.min(count, held + onGround + available));
    }
    static int oreHeld(CompanionWork w) { return w.ore == null ? 0 : w.items.countCarried(w.ore.drop); }
    static String dropId(CompanionWork w) { return w.ore == null ? "" : net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(w.ore.drop).toString(); }
    static boolean orePromiseMet(CompanionWork w) {
        return w.job == CompanionWork.Job.ORE && (w.oreDone || w.oreMined >= w.oreWanted || oreOrderMet(w));
    }
    static boolean oreOrderMet(CompanionWork w) {
        if (w.ore == null) return false;
        if (w.oreBatch) return w.owner.obtainGathered(dropId(w)) >= w.oreWanted;
        return oreHeld(w) >= w.oreWanted;
    }
    static void prepareOrePickaxe(CompanionWork w) {
        w.oreMining.beginOrder();
        if (w.pickaxeSense.tick()) return;
        BlockState sample = w.ore.sampleIn(w.owner.level()).defaultBlockState();
        ItemStack best = ItemStack.EMPTY;
        float speed = -1;
        for (ItemStack stack : w.items.carriedItems())
            if (stack.is(ItemTags.PICKAXES) && stack.isCorrectToolForDrops(sample) && stack.getDestroySpeed(sample) > speed) { best = stack; speed = stack.getDestroySpeed(sample); }
        if (!best.isEmpty()) {
            if (w.owner.getOffhandItem() == best) w.owner.unequipForSupport("offhand");
            CompanionActionResult equipped = w.owner.equipForWork(BuiltInRegistries.ITEM.getKey(best.getItem()).toString());
            if (!equipped.success()) { w.finish(false, equipped.message()); return; }
            // The limit is on tries in a row: a long order for all wears out more than one pickaxe.
            w.orePickaxeAttempts = 0;
            if ((w.goalOre != null ? w.goalOreWanted : w.oreWanted) == CompanionOreMining.ALL) w.woodAttempts = 0;
            w.owner.workStatus("Кирка готова, ищу «" + w.ore.oreName + "».");
            w.phase = CompanionWork.Phase.ORE; w.resetTarget();
            return;
        }
        if (nothingToMine(w, (ServerLevel) w.owner.level())) return;
        if (++w.orePickaxeAttempts > 3) { w.finish(false, "Не получилось подготовить кирку для «" + w.ore.oreName + "». Вещи у меня."); return; }
        if (w.ore.pickaxeIn(w.owner.level()) == Items.IRON_PICKAXE && w.items.countCarried(Items.IRON_INGOT) < CompanionCraftCosts.ingotCost("minecraft:iron_pickaxe")) {
            // Like a player: iron first, smelted, then the pickaxe, then back to this ore.
            if (w.ironPrep || w.ironMines > 0) { w.finish(false, "Не получилось подготовить железную кирку для «" + w.ore.oreName + "». Вещи у меня."); return; }
            w.owner.workStatus("Для «" + w.ore.oreName + "» нужна железная кирка. Сначала добуду и переплавлю железо.");
            w.ironTool = "minecraft:iron_pickaxe"; w.ironToolCount = 1; w.ironNeeded = CompanionCraftCosts.ingotCost(w.ironTool); w.phase = CompanionWork.Phase.IRON;
            return;
        }
        w.owner.workStatus("Для «" + w.ore.oreName + "» нужна " + CompanionWork.itemName(w.ore.pickaxeIn(w.owner.level())).toLowerCase(java.util.Locale.ROOT) + ", сначала сделаю её.");
        w.requestedItem = BuiltInRegistries.ITEM.getKey(w.ore.pickaxeIn(w.owner.level())).toString(); w.requestedCount = 1; w.craftAttempts = 0;
        w.phase = CompanionWork.Phase.CRAFT;
    }

    /**
     * «Всю руду» is an order for every kind: no pickaxe is made, nor iron got for one, for a kind that is not in sight as the order
     * starts. True while the look is still going; a look that saw none leaves the order to end as any that found nothing.
     */
    private static boolean nothingToMine(CompanionWork w, ServerLevel level) {
        if (w.oreWanted != CompanionOreMining.ALL || w.goalOre != null || w.ironPrep || w.oreMined > 0 || w.oreCandidates != null) return false;
        if (w.oreSearch == null) w.oreSearch = new CompanionOre.Search(level, w.owner.blockPosition(), w.owner, w.owner.getSearchRadius(), w.ore);
        if (!w.oreSearch.scan(level)) return true;
        if (!w.oreSearch.results(level).isEmpty()) { w.oreSearch = null; return false; } // the mining takes its own look
        w.oreCandidates = new ArrayList<>();
        w.phase = CompanionWork.Phase.ORE; w.resetTarget();
        return true;
    }


}
