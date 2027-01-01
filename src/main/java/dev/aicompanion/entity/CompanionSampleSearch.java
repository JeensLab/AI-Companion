package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

final class CompanionSampleSearch {
    static final int RADIUS = 32;
    private static final int CRAFT_ANSWER_TICKS = 20 * 60;
    private final CompanionWork work;
    private final Item item;
    final BlockPos center;
    private final Set<UUID> triedDrops = new HashSet<>();
    private UUID drop;
    private List<CompanionPickable.Source> sources;
    private Predicate<BlockPos> protectedSite;
    private BlockPos cropToReplant;
    private CompanionCrops.Kind crop;
    private CompanionOre.Kind ore;
    private Item material;
    /** The material is a log, and a log of any kind makes the craft as well (a bench, sticks), unlike oak planks. */
    private boolean anyLog;
    private Item announcedMaterial;
    private int materialStock;
    private long craftAnswerUntil;
    private String craftNote = "";

    CompanionSampleSearch(CompanionWork work, Item item, BlockPos center) {
        this.work = work;
        this.item = item;
        this.center = center.immutable();
    }

    private Item searchItem() { return material == null ? item : material; }

    boolean matches(ItemStack stack) { return material != null && anyLog ? naturalLog(stack) : stack.is(searchItem()); }

    /** A log as it grows: stripped logs and wood blocks are what a player keeps for building. */
    private static boolean naturalLog(ItemStack stack) {
        return stack.getItem() instanceof BlockItem block && block.getBlock().defaultBlockState().is(BlockTags.OVERWORLD_NATURAL_LOGS);
    }

    private int orderMissing() { return Math.max(0, work.requestedCount - work.items.countCarried(item)); }

    private int carriedMaterial() {
        if (!anyLog) return work.items.countCarried(material);
        int logs = 0;
        for (ItemStack stack : work.items.carriedItems()) if (naturalLog(stack)) logs += stack.getCount();
        return logs;
    }

    int missing() {
        return material == null ? orderMissing() : Math.max(0, materialStock - carriedMaterial());
    }

    void beginSearch() {
        work.resetTarget();
        work.phase = CompanionWork.Phase.SAMPLE_SEARCH;
        if (material == null) work.owner.autonomySay("Пойду добуду «" + CompanionWork.itemName(item) + "» ×" + missing() + ".");
    }

    void completeSearch(ServerLevel level) {
        if (material != null) {
            boolean found = missing() == 0;
            Item ingredient = material;
            releaseDrop();
            material = null;
            work.resetTarget();
            work.owner.travel().reset();
            if (found) {
                work.phase = CompanionWork.Phase.SAMPLE_CRAFT;
            } else {
                craftNote = anyLog ? "Для крафта не нашёл доступных брёвен."
                        : "Для крафта не нашёл доступный материал «" + CompanionWork.itemName(ingredient) + "».";
                deliver();
            }
            return;
        }
        if (orderMissing() == 0 || !CompanionCrafting.hasRecipe(level, item)) { deliver(); return; }
        releaseDrop();
        work.resetTarget();
        work.owner.travel().reset();
        work.owner.getNavigation().stop();
        work.phase = CompanionWork.Phase.SAMPLE_CONFIRM;
        craftAnswerUntil = level.getGameTime() + CRAFT_ANSWER_TICKS;
        work.owner.sampleCraftQuestion(work.taskId);
        work.owner.autonomySay("Не нашёл нужное количество «" + CompanionWork.itemName(item) + "». Скрафтить недостающие " + missing() + " шт.?");
    }

    boolean answerCraft(long workId, boolean craft) {
        if (work.phase != CompanionWork.Phase.SAMPLE_CONFIRM || workId != work.taskId
                || work.owner.level().getGameTime() >= craftAnswerUntil) return false;
        work.owner.sampleCraftQuestion(0);
        if (craft) {
            work.phase = CompanionWork.Phase.SAMPLE_CRAFT;
            work.owner.workStatus("Крафчу недостающее количество.");
        } else {
            craftNote = "Хорошо, крафт отменил.";
            deliver();
        }
        return true;
    }

    void waitForCraftAnswer(ServerLevel level) {
        if (level.getGameTime() < craftAnswerUntil) return;
        work.owner.sampleCraftQuestion(0);
        craftNote = "Ответа не дождался. Крафт отменил.";
        deliver();
    }

    void craft(ServerLevel level) {
        int count = Math.min(64, orderMissing());
        if (count == 0) { deliver(); return; }
        if (!work.items.moveHandMaterialsToBag()) return;
        String id = work.requestedItem;
        boolean usesBench = work.crafting.needsWorkbench(id);
        boolean table = work.owner.hasCraftingTableNearby();
        boolean knownTable = usesBench && work.owner.hasKnownCraftingTableWithin(CompanionWork.BENCH_TRIP);
        var bag = work.owner.copyBag();
        boolean cutter = work.owner.placement.inReach(Blocks.STONECUTTER) != null;
        var plan = CompanionCrafting.plan(level, bag, id, count, table || knownTable, cutter);
        if (!plan.success()) { findMaterial(plan, anyLogWill(level, bag, id, count, table || knownTable, cutter, plan)); return; }
        if (usesBench && !plan.cutter() && work.crafting.approachCraftingTable(false)) return;
        if (knownTable && !work.owner.hasCraftingTableNearby()) {
            // A remembered bench may have become unreachable during the approach.
            plan = CompanionCrafting.plan(level, bag, id, count, false, cutter);
            if (!plan.success()) { findMaterial(plan, anyLogWill(level, bag, id, count, false, cutter, plan)); return; }
        }
        CompanionActionResult result = work.owner.craftFromBag(id, count);
        if (!result.success()) {
            craftNote = result.message();
            deliver();
        } else if (orderMissing() == 0) deliver();
    }

    /**
     * Whether any log will do for the log the plan lacks: a stack of it and a stack of another kind leave the craft the same
     * (a bench, sticks), unlike oak planks, which want the oak itself. The lacking log is only the first of the planks tag; a
     * whole stack, not one log, so that a craft short of several logs still tells the kinds apart.
     * ponytail: logs only, the common shortage; another kind of material (wool, stone) is still sought as the exact item.
     */
    private static boolean anyLogWill(ServerLevel level, List<ItemStack> bag, String id, int count, boolean table, boolean cutter,
                                      CompanionCrafting.Plan plan) {
        Item lacking = plan.missingItem();
        if (!plan.shortage() || lacking == null || !naturalLog(new ItemStack(lacking))) return false;
        Item other = lacking == Items.SPRUCE_LOG ? Items.OAK_LOG : Items.SPRUCE_LOG;
        var same = CompanionCrafting.plan(level, withStack(bag, lacking), id, count, table, cutter);
        var kin = CompanionCrafting.plan(level, withStack(bag, other), id, count, table, cutter);
        return same.success() == kin.success() && same.missingItem() == kin.missingItem();
    }

    private static List<ItemStack> withStack(List<ItemStack> bag, Item log) {
        List<ItemStack> more = new java.util.ArrayList<>(bag);
        more.add(new ItemStack(log, 64));
        return more;
    }

    private void findMaterial(CompanionCrafting.Plan plan, boolean anyLog) {
        Item needed = plan.missingItem();
        if (!plan.shortage() || needed == null || needed == item || !work.items.canStore(List.of(new ItemStack(needed)))) {
            craftNote = plan.message();
            deliver();
            return;
        }
        // The dry run identified the next missing ingredient. Recheck the recipe after taking one
        // so a stack of drops or an entire tree does not become a prerequisite for one craft.
        material = needed;
        this.anyLog = anyLog;
        materialStock = carriedMaterial() + 1;
        sources = null;
        work.resetTarget();
        work.triedChests.clear();
        work.rejected.clear();
        work.trip.reset();
        work.phase = CompanionWork.Phase.STORE;
        if (announcedMaterial != needed) {
            announcedMaterial = needed;
            work.owner.autonomySay("Поищу " + (anyLog ? "брёвна" : "«" + CompanionWork.itemName(needed) + "»")
                    + " для крафта «" + CompanionWork.itemName(item) + "».");
        }
    }

    String craftNote() { return craftNote.isEmpty() ? "" : " " + craftNote; }

    void deliver() {
        releaseDrop();
        if (orderMissing() == work.requestedCount) {
            work.finish(false, craftNote.isEmpty()
                    ? "Не нашёл «" + CompanionWork.itemName(item) + "» ×" + work.requestedCount + " в сумке, сундуках и поблизости."
                    : craftNote);
            return;
        }
        work.owner.putToolAway();
        work.resetTarget();
        work.owner.travel().reset();
        work.orderProgressPosition = null;
        work.job = CompanionWork.Job.GIVE;
        work.phase = CompanionWork.Phase.HAND;
        work.owner.workStatus("Возвращаюсь к тебе с «" + CompanionWork.itemName(item) + "».");
    }

    void releaseDrop() {
        if (drop == null) return;
        work.owner.loot.releaseSampleDrop(drop);
        drop = null;
    }

    void search(ServerLevel level) {
        boolean pending = work.owner.hasPendingLoot();
        if (pending && (cropToReplant != null || missing() > 0)) return;
        if (drop != null) releaseDrop();
        if (cropToReplant != null) {
            if (work.owner.distanceToSqr(cropToReplant.getCenter()) <= CompanionSight.REACH_SQR)
                work.farming.replantSample(level, cropToReplant, crop);
            cropToReplant = null;
        }
        int needed = missing();
        if (needed == 0 || !work.items.canStore(List.of(new ItemStack(searchItem())))) {
            completeSearch(level);
            return;
        }
        if (work.target == null && claimNearbyDrop(level)) return;
        if (sources == null) {
            Item sought = searchItem();
            sources = CompanionPickable.sources(level, sought);
            String id = BuiltInRegistries.ITEM.getKey(sought).toString();
            var kind = CompanionCrops.Kind.of(id);
            crop = kind != null && !kind.stem() ? kind : null;
            var oreKind = CompanionOre.Kind.of(id);
            ore = oreKind != null && oreKind.drop == sought ? oreKind : null;
            protectedSite = CompanionPicking.sites(work.owner, level);
        }
        if (work.target == null) {
            work.target = ore != null ? oreInSight(level) : CompanionObsidian.nearest(level, center, RADIUS, RADIUS, this::mayDrop,
                    pos -> !work.rejected.contains(pos) && available(level, pos));
            work.resetApproach();
        }
        if (work.target == null) { completeSearch(level); return; }
        BlockPos at = work.target;
        if (!level.hasChunkAt(at) || !mayDrop(level.getBlockState(at)) || !available(level, at)) {
            work.rejectTarget();
            return;
        }
        int reach = work.items.reachBlock(level, at, true);
        if (reach < 0) { work.rejectTarget(); return; }
        if (reach == 0) return;
        if (!CompanionMiningNavigation.preservesAutonomousReturn(work.owner, at)) { work.rejectTarget(); return; }
        BlockState state = level.getBlockState(at);
        work.owner.getNavigation().stop();
        work.owner.selectToolForBlock(state);
        ItemStack tool = work.owner.getMainHandItem();
        // Roll the loot once, when the crack animation ends. Only a real drop of the requested item justifies the break.
        if (!work.breaking.tick(level, at)) return;
        var drops = CompanionTools.drops(state, level, at, null, work.owner, tool);
        if (drops.stream().noneMatch(this::matches) || !level.destroyBlock(at, false, work.owner, 512)) {
            work.rejectTarget();
            return;
        }
        CompanionTools.wearOnBreak(tool, level, state, at, work.owner);
        work.owner.dropHarvest(at, drops);
        if (crop != null && state.is(crop.crop)) cropToReplant = at;
        work.owner.putToolAway();
        work.resetTarget();
    }

    private boolean claimNearbyDrop(ServerLevel level) {
        var closest = level.getEntitiesOfClass(ItemEntity.class, new AABB(center).inflate(RADIUS), candidate ->
                matches(candidate.getItem()) && !triedDrops.contains(candidate.getUUID())
                        && candidate.distanceToSqr(center.getCenter()) <= RADIUS * RADIUS
                        && CompanionPickUp.pickable(candidate, work.owner.getOwnerId())
                        && !candidate.getPersistentData().getBoolean(CompanionPlayersThings.MARK)).stream()
                .min(Comparator.comparingDouble(work.owner::distanceToSqr)).orElse(null);
        if (closest == null) return false;
        drop = closest.getUUID();
        triedDrops.add(drop);
        work.owner.loot.claimSampleDrop(closest);
        return true;
    }

    private boolean mayDrop(BlockState state) {
        if (crop != null && state.is(crop.crop)) return ((CropBlock) crop.crop).isMaxAge(state);
        if (ore != null && state.is(ore.blocks)) return true;
        Item sought = searchItem();
        if (material != null && anyLog && state.is(BlockTags.OVERWORLD_NATURAL_LOGS)) return true;
        if (sought == Items.COBBLESTONE && (state.is(Blocks.STONE) || state.is(Blocks.COBBLESTONE))) return true;
        if (sought instanceof BlockItem blockItem && state.is(blockItem.getBlock())
                && (state.is(BlockTags.LOGS) || state.is(Blocks.HAY_BLOCK) || CompanionQuarry.soil(state))) return true;
        return sources.stream().anyMatch(source -> state.is(source.block()));
    }

    /**
     * Ore is a target only when he sees it: the ore of the kind in the search's radius and his sight, in one look, the nearest to his eyes
     * first. Hidden ore is not turned down: the next look, once he has moved or mined what was in the way, may see it.
     */
    private BlockPos oreInSight(ServerLevel level) {
        List<BlockPos> candidates = new ArrayList<>();
        // Only the sections are walked here: every ore of the kind is collected, none is taken as the nearest.
        CompanionObsidian.nearest(level, work.owner.blockPosition(), CompanionOre.SIGHT + 1, CompanionOre.SIGHT + 1, ore::is, pos -> {
            if (pos.distSqr(center) <= RADIUS * RADIUS && !work.rejected.contains(pos) && available(level, pos)) candidates.add(pos);
            return false;
        });
        return new CompanionOre.Look(level, work.owner.getEyePosition()).nearest(candidates);
    }

    private boolean available(ServerLevel level, BlockPos pos) {
        if (pos.equals(work.owner.blockPosition().below()) || level.getBlockEntity(pos) != null
                || work.owner.placedByMe(pos) || !level.getWorldBorder().isWithinBounds(pos)
                || !CompanionPicking.sampleSource(level, pos, protectedSite)) return false;
        return !level.getBlockState(pos).is(BlockTags.LOGS)
                || !CompanionBuildings.builtLogs(level, work.owner, CompanionLogSearch.connected(level, pos, BlockTags.LOGS));
    }
}
