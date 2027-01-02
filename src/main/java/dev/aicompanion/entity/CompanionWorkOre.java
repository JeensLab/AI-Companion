package dev.aicompanion.entity;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** What an ore order promises: what the bag, the drops on the ground and the ore in the world really give. */
final class CompanionWorkOre {
    private CompanionWorkOre() { }

    static void beginOrder(CompanionWork w) {
        // The autonomy's deed, a chain step and the rest of a split ore order count only what they bring (CompanionWork#oreBatch).
        w.oreBatch = CompanionEvents.autonomousDispatch() || CompanionEvents.planOreGaining();
        // The stock counts once for the whole player's order: a later part of a split order gets what its earlier parts left.
        int split = CompanionEvents.planOreSplitBefore();
        w.oreMining.stockCarried = w.oreBatch && split < 0 ? 0
                : Math.max(0, oreHeld(w) - oreGained(w) - Math.max(0, split));
        w.orePromised = false;
    }

    /** «3 из 5»; with no number ordered, only what is mined. */
    static String tally(int mined, int wanted) { return wanted == CompanionOreMining.ALL ? "добыто " + mined : mined + " из " + wanted; }
    static int wanted(int count) { return count == CompanionWork.ALL_CARRIED ? CompanionOreMining.ALL : count; }

    static int orePromise(CompanionWork w, String item, int count) {
        CompanionOre.Kind kind = CompanionOre.Kind.of(item);
        if (kind == null || w == null || !(w.owner.level() instanceof ServerLevel level)) return Math.max(1, count);
        int held = held(w, level, kind.drop);
        CompanionOre.Search search = new CompanionOre.Search(level, w.owner.blockPosition(), w.owner, w.owner.getSearchRadius(), CompanionOre.MAX_DROP + 1, kind);
        for (int share = 0; share < 64 && !search.scan(level); share++) { }
        int found = search.visibleCount(level, pos -> w.owner.errand.within(pos));
        String drop = BuiltInRegistries.ITEM.getKey(kind.drop).toString();
        int onGround = CompanionPickUp.lying(level, w.owner.blockPosition(), w.owner.pickUpRadius(), drop, w.owner.getOwnerId());
        return orePromise(w, count, held, onGround, found);
    }

    static int orePromise(CompanionWork w, int count, int held, int onGround, int available) {
        // Nothing in the bag, on the ground or in the box: keep the count asked, so the refusal names it honestly.
        return promise(count, held + onGround + available);
    }
    /** The same promise over what is already known to be available, ground drops counted in: bag stock, blocks mined, visible ore. */
    static int orePromise(CompanionWork w, int count, int known, int available) {
        return promise(count, known + available);
    }
    private static int promise(int count, int total) {
        return total == 0 ? Math.max(1, count) : Math.max(1, Math.min(count, total));
    }
    private static int held(CompanionWork w, ServerLevel level, Item drop) {
        int held = w.items.countCarried(drop);
        for (CompanionPickable.Source source : CompanionPickable.storage(level, drop))
            held += w.items.countCarried(source.block().asItem()) * source.yield();
        return held;
    }
    static int oreHeld(CompanionWork w) {
        if (w.ore == null) return 0;
        return w.owner.level() instanceof ServerLevel level ? held(w, level, w.ore.drop) : w.items.countCarried(w.ore.drop);
    }
    /** What this order itself brought of its drop: the bag now less what it held at the order's start. */
    static int oreGained(CompanionWork w) {
        return w.ore == null ? 0 : Math.max(0, w.items.countCarried(w.ore.drop) - w.oreDropsBefore);
    }
    /**
     * What this order's own ore blocks have delivered, counted in ore units: the raw drop that came of them (a fortune or a
     * multi-drop ore can give more than one per block) or, where the drop is another item (Silk Touch, nether gold), the blocks
     * mined themselves. One block is one unit; nuggets and ore blocks are no second count of the same block.
     */
    static int oreDelivered(CompanionWork w) {
        if (w.ore == null) return 0;
        return Math.max(w.oreMined, oreGained(w));
    }
    /**
     * The count this stage must bring: the missing ingots while iron is prepared (raw iron only — an ore block under Silk
     * Touch is no ingot), else the player's own number from the drops and blocks the order gave, with the stock it began with.
     */
    static boolean requestMet(CompanionWork w) {
        int target = w.ironPrep ? w.oreWanted : w.oreRequested;
        if (w.oreWanted == CompanionOreMining.ALL || target <= 0) return false;
        if (w.ironPrep) return w.items.countCarried(w.ore.drop) >= target;
        return w.oreMining.stockCarried + oreDelivered(w) >= target;
    }
    /** Re-counts the promise from what the order gave, the stock, drops on the ground and visible ore; true when the bag meets it. */
    static boolean recountPromise(CompanionWork w, int onGround, int available) {
        int gained = oreGained(w);
        int stock = w.oreMining.stockCarried;
        int delivered = oreDelivered(w);
        int bag = stock + Math.max(delivered, gained);
        int known = stock + Math.max(delivered, gained + onGround);
        int promised = bag + onGround + available == 0 && w.orePromised ? w.oreWanted
                : orePromise(w, w.oreRequested, known, available);
        w.oreWanted = w.orePromised ? Math.max(w.oreWanted, promised) : promised;
        w.orePromised = true;
        return bag >= w.oreWanted;
    }
    /**
     * What the ore's drops put into the bag, as the player reads it: the raw item when it came, else the items the ore really
     * gave — the block itself under Silk Touch, the nuggets of nether gold. The zero of the usual item stays when nothing came.
     */
    static String dropsGainedText(CompanionWork w, int gained, Map<Item, Integer> oreDrops) {
        if (gained > 0 || oreDrops.isEmpty()) return rawGainedText(w, gained);
        List<String> parts = new ArrayList<>();
        for (var drop : oreDrops.entrySet()) {
            int gain = Math.max(0, w.items.countCarried(drop.getKey()) - drop.getValue());
            if (gain > 0) parts.add(gain + " «" + CompanionWork.itemName(drop.getKey()) + "»");
        }
        return parts.isEmpty() ? rawGainedText(w, gained)
                : "«" + w.ore.oreName + "»: в сумке прибавилось " + String.join(", ", parts) + ".";
    }
    private static String rawGainedText(CompanionWork w, int gained) {
        return "«" + w.ore.oreName + "»: в сумке прибавилось " + gained + " «" + CompanionWork.itemName(w.ore.drop) + "».";
    }
    /**
     * The opening of a successful answer: a numbered order short of its number in the world says the shortfall («Добыл 1 из 16»),
     * and a multi-drop ore names the items it gave («Добыл 4 из 8 редстоуна»), not blocks of different units.
     */
    static String takenText(CompanionWork w, int have) {
        boolean numbered = w.oreRequested > CompanionWork.DEFAULT_ORE && w.oreWanted < w.oreRequested;
        if (numbered && CompanionObtain.perOre(w.ore) > 1)
            return have < w.oreRequested ? "Добыл " + have + " из " + w.oreRequested + " " + w.ore.genitive
                    : "Добыл " + CompanionWorkItems.blocks(w.oreMined);
        return numbered ? "Добыл " + w.oreMined + " из " + CompanionWorkItems.blocks(w.oreRequested)
                : "Добыл " + CompanionWorkItems.blocks(w.oreMined);
    }
    /** The opening of a refusal: the shortfall against the number asked, never against the promise or the blocks hidden in the world. */
    static String shortfallText(CompanionWork w, boolean lost, boolean all, int have) {
        if (lost || all) return "Добыл " + CompanionWorkItems.blocks(w.oreMined);
        return CompanionObtain.perOre(w.ore) > 1 ? "Добыл " + have + " из " + w.oreRequested + " " + w.ore.genitive
                : "Добыл " + w.oreMined + " из " + CompanionWorkItems.blocks(w.oreRequested);
    }
    /** Keeps blocks already known across a re-look (the rest of a vein the break opened); returns how many the new look did not see. */
    static int keepKnownOre(CompanionWork w, List<BlockPos> candidates, List<BlockPos> kept, ServerLevel level) {
        if (kept == null) return 0;
        Set<BlockPos> seen = new HashSet<>(candidates);
        int extra = 0;
        for (BlockPos pos : kept) {
            if (!w.ore.is(level.getBlockState(pos)) || !w.owner.errand.within(pos) || w.oreRejected.contains(pos) || !seen.add(pos)) continue;
            candidates.add(pos); extra++;
        }
        return extra;
    }
    static String dropId(CompanionWork w) { return w.ore == null ? "" : BuiltInRegistries.ITEM.getKey(w.ore.drop).toString(); }
    /** A way column built to a block that is gone and no remaining ore of the order can use from its top: it must come down. */
    static boolean wayColumnAbandoned(CompanionWork w, ServerLevel level) {
        var pillar = w.owner.temporaryPillar;
        if (!pillar.isWayActive() || pillar.isRecovering() || pillar.cellWay || pillar.target == null
                || !level.getBlockState(pillar.target).isAir()) return false;
        if (w.oreCandidates == null && w.target == null) return false;
        BlockPos top = pillar.base.above(pillar.supports.size());
        Vec3 stand = new Vec3(top.getX() + .5, top.getY(), top.getZ() + .5), eye = stand.add(0, w.owner.getEyeHeight(), 0);
        for (BlockPos pos : w.oreCandidates == null ? List.<BlockPos>of() : w.oreCandidates) {
            if (pos.equals(pillar.target) || !w.ore.is(level.getBlockState(pos)) || w.oreRejected.contains(pos)) continue;
            if (CompanionMiningNavigation.swingReach(eye, stand, pos)) return false;
        }
        return w.target == null || !w.ore.is(level.getBlockState(w.target)) || !CompanionMiningNavigation.swingReach(eye, stand, w.target);
    }
    static boolean orePromiseMet(CompanionWork w) {
        return w.job == CompanionWork.Job.ORE && (w.oreDone || w.oreMined >= w.oreWanted || oreOrderMet(w));
    }
    static boolean oreOrderMet(CompanionWork w) {
        if (w.ore == null) return false;
        if (w.oreBatch) return w.oreMining.stockCarried + oreGained(w) >= w.oreWanted;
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
            if (!w.owner.batches().on()) {
                w.finish(false, "Для «" + w.ore.oreName + "» нужна железная кирка, а плавка у меня выключена в настройках. Вещи у меня.");
                return;
            }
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
        if (w.oreSearch == null) w.oreSearch = new CompanionOre.Search(level, w.owner.blockPosition(), w.owner, w.owner.getSearchRadius(), CompanionOre.MAX_DROP + 1, w.ore);
        if (!w.oreSearch.scan(level)) return true;
        if (!w.oreSearch.results(level).isEmpty()) { w.oreSearch = null; return false; } // the mining takes its own look
        w.oreCandidates = new ArrayList<>();
        w.phase = CompanionWork.Phase.ORE; w.resetTarget();
        return true;
    }


}
