package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

final class CompanionGathering {
    final CompanionEntity c;

    /** What the digging goal gathers now; soil unless an order says otherwise (also in saves that never knew loose ground). */
    CompanionGround ground = CompanionGround.SOIL;

    CompanionGathering(CompanionEntity c) { this.c = c; }

    private CompanionFarRange range;
    /**
     * A goal's search for wood that goes farther: for wood the step cannot do without (a shovel only speeds the digging up), and not from
     * down in the mine, whose stairs lead up first.
     */
    CompanionFarRange range() {
        if (range == null) range = new CompanionFarRange(c.work, CompanionFarRange.BOTH_WAYS, () -> c.work.afterWood != CompanionWork.Phase.SHOVEL, () -> !CompanionFacts.of(c).belowMine(),
                () -> String.valueOf(c.work.woodKind()), "Дерева рядом нет — поищу подальше.", () -> "Ищу дерево подальше.",
                () -> c.requestedLogs > c.logsRemaining ? "Возвращаюсь с дровами." : "Возвращаюсь.");
        return range;
    }

    private CompanionFarRange gravel;
    /** A goal's search for gravel for its flint that goes farther. */
    CompanionFarRange gravel() {
        if (gravel == null) gravel = CompanionFarRange.rare(c.work, "Гравия", "Ищу гравий подальше.", () -> ground == CompanionGround.FLINT);
        return gravel;
    }

    /** What the report of a wood search that found nothing says of how far he looked. */
    String farNote() { return c.level() instanceof ServerLevel level ? range().farNote(level) : ""; }

    void startGatheringLogs(int count) {
        c.work.cancel();
        startGatheringLogsForWork(count);
    }

    void startGatheringLogsForWork(int count) {
        noTreeFound = treesHeld = builtLeft = false;
        c.loot.beginCollection();
        c.woodTaskVersion++;
        c.temporaryPillar.requestCleanup();
        c.roaming = false;
        c.getEntityData().set(CompanionEntity.DATA_ROAMING, false);
        c.lastTaskSucceeded = false;
        c.gatheringDirt = false;
        c.following = false;
        c.getEntityData().set(CompanionEntity.DATA_FOLLOWING, false);
        c.protecting = false;
        c.getEntityData().set(CompanionEntity.DATA_PROTECTING, false);
        c.gatheringLogs = true;
        c.logsRemaining = Math.max(1, Math.min(64, count));
        c.requestedLogs = c.logsRemaining;
        c.getEntityData().set(CompanionEntity.DATA_GATHERING_LOGS, true);
        c.getEntityData().set(CompanionEntity.DATA_LOGS_REMAINING, c.logsRemaining);
        c.getEntityData().set(CompanionEntity.DATA_LAST_TASK_RESULT, "Ищу дерево, нужно собрать " + c.requestedLogs + " брёвен.");
        c.getNavigation().stop();
    }

    void startGatheringDirtForWork(int count) { startGatheringDirtForWork(count, CompanionGround.SOIL); }

    void startGatheringDirtForWork(int count, CompanionGround ground) {
        this.ground = ground;
        c.loot.beginCollection();
        c.dirtTaskVersion++;
        c.temporaryPillar.requestCleanup();
        c.roaming = false;
        c.getEntityData().set(CompanionEntity.DATA_ROAMING, false);
        c.lastTaskSucceeded = false;
        c.gatheringLogs = false;
        c.gatheringDirt = true;
        c.following = false;
        c.protecting = false;
        c.getEntityData().set(CompanionEntity.DATA_FOLLOWING, false);
        c.getEntityData().set(CompanionEntity.DATA_PROTECTING, false);
        c.logsRemaining = Math.max(1, Math.min(64, count));
        c.requestedLogs = c.logsRemaining;
        c.getEntityData().set(CompanionEntity.DATA_GATHERING_LOGS, true);
        c.getEntityData().set(CompanionEntity.DATA_LOGS_REMAINING, c.logsRemaining);
        c.getEntityData().set(CompanionEntity.DATA_LAST_TASK_RESULT, ground == CompanionGround.SOIL ? "Ищу землю, нужно добыть " + c.requestedLogs + " блоков."
                : ground == CompanionGround.FLINT ? "Ищу гравий, нужно добыть " + c.requestedLogs + " кремня."
                : "Ищу " + ground.accusative() + ", нужно добыть " + c.requestedLogs + " блоков.");
        c.getNavigation().stop();
    }

    void stopGathering() {
        if (c.gatheringLogs && !c.work.isActive()) c.noteDeed("Прервал рубку дерева: брёвен было нужно ещё " + c.logsRemaining + ".", false);
        if (c.gatheringDirt && !c.work.isActive()) c.noteDeed("Прервал добычу " + ground.genitive() + ": было нужно ещё " + c.logsRemaining + ".", false);
        c.lastTaskSucceeded = false;
        c.gatheringLogs = false;
        c.gatheringDirt = false;
        c.logsRemaining = 0;
        c.requestedLogs = 0;
        c.getEntityData().set(CompanionEntity.DATA_GATHERING_LOGS, false);
        c.getEntityData().set(CompanionEntity.DATA_LOGS_REMAINING, 0);
        c.getNavigation().stop();
        c.setFollowing(c.work.rowing == null);
        // After the cancel: a stopped sorting puts the player's things back, the bag is what is left.
        c.getEntityData().set(CompanionEntity.DATA_LAST_TASK_RESULT, "Предыдущую задачу остановил. В сумке: " + c.getStoredItemsSummary() + ".");
    }

    /** The last gathering of logs ended because it found no tree, not for another reason (a stop, a limit): the plan gives up wood only on that. */
    boolean noTreeFound;
    /** That gathering left logs of buildings with nothing else out of reach: said with its refusal. */
    boolean builtLeft;
    String builtNote() { return builtLeft ? " Брёвна построек не разбираю." : ""; }
    /** Its time ran out at trees with too many foes by them (CompanionDanger): said as it is, and no reason to give up wood. */
    boolean treesHeld;
    static final String TREES_HELD = "У деревьев слишком много врагов, близко не подойти.";

    /** How a wood order that brought no log ends: as the answer of «no tree» if its search found none, else as a plain failure. */
    CompanionActionResult woodEnd(boolean wood, String message) {
        if (treesHeld && !message.contains(TREES_HELD)) message = TREES_HELD + " " + message;
        return wood && noTreeFound ? CompanionActionResult.noTree(message) : CompanionActionResult.failed(message);
    }

    /**
     * The work's deadline and its guard against a stand-still; true when one of them ended the work.
     * The work's own tick runs them, but a gathering goal holds that tick off: {@link #watchWork()} runs them then.
     */
    boolean workEnded(ServerLevel level) {
        if (level.getGameTime() > c.work.deadline) {
            c.work.finish(CompanionActionResult.timeout("Не успел закончить работу. Остановился, вещи у меня."));
            return true;
        }
        return c.work.stalled();
    }

    /** An order gathering wood or soil that goes nowhere ends like any other work: the goals only know their own limits. */
    void watchWork() {
        if (!c.work.isActive() || !(c.gatheringLogs || c.gatheringDirt) || !c.canWorkNow() || !(c.level() instanceof ServerLevel level)) return;
        if (!workEnded(level) || !c.work.isActive()) return;
        // A field bench left to pick up keeps the work alive: the gathering must not keep the pick-up off.
        c.supportSoilTask = false; c.gatheringLogs = false; c.gatheringDirt = false;
        c.temporaryPillar.requestCleanup();
        c.getNavigation().stop();
    }

    /** Room for one more log: an empty slot, or a stack of logs not yet full. */
    boolean hasRoomForLogs() {
        for (ItemStack stack : c.companionInventory) if (stack.isEmpty() || stack.is(ItemTags.LOGS) && stack.getCount() < stack.getMaxStackSize()) return true;
        return false;
    }

    /** Room for a log of this very kind: a part stack of another wood holds none of it. */
    boolean hasRoomFor(BlockState log) {
        for (ItemStack stack : c.companionInventory) if (stack.isEmpty() || stack.is(log.getBlock().asItem()) && stack.getCount() < stack.getMaxStackSize()) return true;
        return false;
    }

    boolean mineLog(BlockPos pos) {
        return mineLog(pos, true);
    }

    boolean mineLog(BlockPos pos, boolean requireBagSpace) {
        if (!(c.level() instanceof ServerLevel serverLevel)) return false;
        BlockState state = serverLevel.getBlockState(pos);
        if (!state.is(BlockTags.LOGS) && !state.is(BlockTags.LEAVES)) return false;
        // The tool of the block: the axe for a trunk, the shears for a leaf of the crown in the way of it.
        c.takeToolForBlock(state);
        ItemStack tool = c.getMainHandItem();
        var drops = CompanionTools.drops(state, serverLevel, pos, serverLevel.getBlockEntity(pos), c, tool);
        if (requireBagSpace && !c.freeCell.forDrops(drops)) { c.putToolAway(); return false; }
        if (!serverLevel.destroyBlock(pos, false, c, 512)) { c.putToolAway(); return false; }
        CompanionTools.wearOnBreak(tool, serverLevel, state, pos, c);
        c.swing(InteractionHand.MAIN_HAND);
        c.dropHarvest(pos, drops);
        c.putToolAway();
        if (requireBagSpace && state.is(BlockTags.LOGS)) c.observeEvent("wood", "Срубил и увидел выпавшее бревно. Добыча дерева ещё может продолжаться.");
        return true;
    }

    boolean mineDirt(BlockPos pos) {
        if (!(c.level() instanceof ServerLevel serverLevel)) return false;
        BlockState state = serverLevel.getBlockState(pos);
        if (!ground.matches(state) || !ground.safeCell(serverLevel, pos, c)) return false;
        if (!CompanionMiningNavigation.preservesAutonomousReturn(c, pos)) return false;
        // In flint mode the hand is the plain shovel CompanionFlint.arm() chose: the tool of the block is not taken here, or a
        // Silk Touch shovel from the bag (or an equal-speed one by the wear tie-break) would turn every gravel block back into
        // gravel and never give flint.
        if (ground != CompanionGround.FLINT) c.takeToolForBlock(state);
        ItemStack tool = c.getMainHandItem();
        var drops = CompanionTools.drops(state, serverLevel, pos, serverLevel.getBlockEntity(pos), c, tool);
        if (!canStoreDrops(drops)) { c.putToolAway(); return false; }
        if (!serverLevel.destroyBlock(pos, false, c, 512)) { c.putToolAway(); return false; }
        CompanionTools.wearOnBreak(tool, serverLevel, state, pos, c);
        c.swing(InteractionHand.MAIN_HAND);
        c.dropHarvest(pos, drops);
        c.putToolAway();
        return true;
    }

    /** No room for what the next dug block gives, drops on their way to the bag counted; flint mode returns its gravel to the room it left. */
    boolean bagFull(CompanionGround ground) {
        if (!hasRoomFor(ground.item())) return true;
        return ground == CompanionGround.FLINT && CompanionGround.GRAVEL.count(c) == 0 && !hasRoomFor(Items.GRAVEL);
    }

    private boolean hasRoomFor(Item item) {
        return c.freeCell.forDrops(List.of(new ItemStack(item, 1 + c.loot.incoming(stack -> stack.is(item)))));
    }

    boolean canStoreDrops(List<ItemStack> drops) {
        var bag = c.copyBag();
        for (ItemStack offered : drops) {
            ItemStack remaining = offered.copy();
            for (ItemStack stored : bag) if (!stored.isEmpty() && ItemStack.isSameItemSameComponents(stored, remaining)) {
                int moved = Math.min(remaining.getCount(), stored.getMaxStackSize() - stored.getCount());
                if (moved > 0) { stored.grow(moved); remaining.shrink(moved); }
            }
            for (int slot = 0; slot < bag.size() && !remaining.isEmpty(); slot++) if (bag.get(slot).isEmpty()) {
                int moved = Math.min(remaining.getCount(), remaining.getMaxStackSize());
                bag.set(slot, remaining.copyWithCount(moved)); remaining.shrink(moved);
            }
            if (!remaining.isEmpty()) return false;
        }
        return true;
    }
}
