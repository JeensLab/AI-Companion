package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;

final class CompanionWorkCrafting {
    /** Ticks a bench with no walk to it waits for the self-rescue to begin (30 s). */
    private static final int CUT_PATIENCE = 600;
    final CompanionWork w;
    final CompanionWholeStock whole;

    CompanionWorkCrafting(CompanionWork w) { this.w = w; whole = new CompanionWholeStock(w); }

    void digStage(CompanionWork.Phase phase) {
        if (phase == CompanionWork.Phase.SHOVEL) prepareShovel();
        else if (w.job == CompanionWork.Job.FOUNDATION) w.foundation.endSupply(w.owner.getLastTaskResult());
        else if (w.job == CompanionWork.Job.HOUSE) { w.phase = CompanionWork.Phase.BUILD; w.resetTarget(); }
        else w.finish(w.owner.didLastTaskSucceed(), w.owner.getLastTaskResult());
    }

    private void prepareShovel() {
        if (CompanionTools.equip(w.owner, ItemTags.SHOVELS, Blocks.DIRT.defaultBlockState())) { startDigging(); return; }
        if (approachCraftingTable()) return;
        if (!w.items.moveHandMaterialsToBag()) return;
        // The wooden one only when no cell makes the stone one possible.
        if (!w.owner.freeCell.forCraft("minecraft:stone_shovel", 1, w.owner.hasCraftingTableNearby())) w.owner.freeCell.forCraft("minecraft:wooden_shovel", 1, w.owner.hasCraftingTableNearby());
        if (CompanionTools.craft(w.owner, "shovel", Blocks.DIRT.defaultBlockState(), ItemTags.SHOVELS)) startDigging();
        // Only here: the craft may free the slot, while a walk for wood with no room for the dig is a wasted one.
        else if (w.owner.gathering.bagFull(w.ground)) w.finish(false, w.ground.bagFullReport(0, w.requestedCount));
        else requestWood(CompanionWork.Phase.SHOVEL, 2);
    }

    /** Also for bare hands: a shovel only speeds the dig up, so ground needs none when no wood was found for one. */
    void startDigging() {
        w.phase = CompanionWork.Phase.DIGGING; w.owner.startGatheringDirtForWork(w.requestedCount, w.ground);
    }

    void craftRequested() {
        if (w.cutter != null && approachCutter()) return;
        // At the stonecutter the order counted on, the bench of the plain recipe is not walked to.
        if (w.cutter == null && needsWorkbench(w.requestedItem) && approachCraftingTable(!w.craftOnly)) return;
        if (!w.items.moveHandMaterialsToBag()) return;
        if (w.requestedCount == CompanionWork.ALL_CARRIED) { whole.craft(); return; }
        int remainder = w.owner.goals().craftRemainder(w.taskId);
        if (remainder == 0) { w.finish(true, "Нужные пригодные кирки уже есть."); return; }
        if (remainder > 0) w.requestedCount = remainder;
        if (++w.craftAttempts > 6) { w.finish(false, "Для этой вещи пока не хватает доступных материалов."); return; }
        w.owner.freeCell.forCraft(w.requestedItem, w.requestedCount, w.owner.hasCraftingTableNearby());
        CompanionActionResult result = w.owner.forPlayer.making(() -> w.owner.craftFromBag(w.requestedItem, w.requestedCount));
        if (result.success()) {
            String report = result.message().split(" В сумке:")[0];
            // The pickaxe was only preparation for ore: take it and go on to the ore.
            if (w.job == CompanionWork.Job.ORE || w.ironPrep) { w.owner.equipForWork(w.requestedItem); w.phase = CompanionWork.Phase.ORE_PICK; w.resetTarget(); return; }
            if (w.requestedItem.matches(".*_(pickaxe|axe|shovel|hoe|sword)")) report += " " + w.owner.equipForWork(w.requestedItem).message();
            w.finish(CompanionActionResult.ok(report + " В сумке: " + w.owner.getStoredItemsSummary() + ".")
                    .withEvidence(new CompanionActionResult.Evidence(w.taskId, "craft_item", w.requestedItem, w.requestedCount, w.owner.getUUID(), null, null)));
            return;
        }
        if (w.craftOnly || result.message().contains("места") || result.message().contains("безопасное место")) { w.finish(false, result.message()); return; }
        int required = CompanionCraftCosts.stoneCost(w.requestedItem) * w.requestedCount;
        if (required > 0 && w.items.countStoneMaterials() < required) {
            w.wantedStone = Math.min(64, required - w.items.countStoneMaterials());
            if (required - w.items.countStoneMaterials() > 64) { w.finish(false, "Слишком большой заказ, давай сделаем меньше предметов за раз."); return; }
            w.gathered = 0; w.afterStone = CompanionWork.Phase.CRAFT;
            w.phase = CompanionWork.Phase.PICKAXE;
            return;
        }
        requestWood(CompanionWork.Phase.CRAFT);
    }

    void preparePickaxe() {
        boolean stone = w.items.holdStoneOverDiamond();
        if (!stone && (w.job == CompanionWork.Job.STONE || w.job == CompanionWork.Job.ORE) && w.items.keepingOrderStone(() -> w.pickaxeSense.tick(w.items.reservedStone()))) return;
        ItemStack best = ItemStack.EMPTY;
        double score = -1;
        for (ItemStack stack : stone ? java.util.List.of(w.owner.getMainHandItem()) : w.items.carriedItems()) {
            if (!w.items.usablePickaxe(stack)) continue;
            double speed = stack.getDestroySpeed(Blocks.STONE.defaultBlockState());
            if (speed > score) { score = speed; best = stack; }
        }
        if (best.isEmpty()) {
            if (approachCraftingTable()) return;
            if (!w.items.moveHandMaterialsToBag()) return;
            // The wooden one only when no cell makes the stone one possible.
            if (!w.owner.freeCell.forCraft("minecraft:stone_pickaxe", 1, w.owner.hasCraftingTableNearby())) w.owner.freeCell.forCraft("minecraft:wooden_pickaxe", 1, w.owner.hasCraftingTableNearby());
            // A worn-out pickaxe with mined cobblestone in the bag is replaced by the better stone one.
            String replacement = w.items.countStoneMaterials() - w.buildingStone() >= 3 && w.items.keepingOrderStone(() -> w.owner.craftFromBag("minecraft:stone_pickaxe", 1).success())
                    ? "minecraft:stone_pickaxe" : "minecraft:wooden_pickaxe";
            CompanionActionResult crafted = replacement.equals("minecraft:stone_pickaxe")
                    ? CompanionActionResult.ok("") : w.owner.craftFromBag(replacement, 1);
            if (!crafted.success()) {
                if (crafted.message().contains("места") || crafted.message().contains("безопасное место")) w.finish(false, crafted.message());
                else requestWood(CompanionWork.Phase.PICKAXE);
                return;
            }
            w.owner.equipForWork(replacement);
        } else {
            String id = BuiltInRegistries.ITEM.getKey(best.getItem()).toString();
            if (w.owner.getOffhandItem() == best) w.owner.unequipForSupport("offhand");
            CompanionActionResult equipped = w.owner.equipForWork(id);
            if (!equipped.success()) { w.finish(false, equipped.message()); return; }
        }
        if (!w.items.usablePickaxe(w.owner.getMainHandItem())) {
            w.finish(false, "Не получилось взять подходящую кирку."); return;
        }
        w.owner.workStatus("Кирка готова, ищу доступный камень.");
        if (w.stoneSearch == null && w.owner.level() instanceof ServerLevel level) {
            w.stoneSearch = new CompanionStoneSearch(level, w.owner.blockPosition(), w.owner.getSearchRadius(), CompanionQuarry.mineFloors(w.owner), pos -> w.dive.under(level, pos));
            // Game log 22.10 (efc17045): the place of the order, 54 blocks back up the hill before the wood trip, stood for
            // «where mining started»; no route back there ended the work without a stone. The way back is from where mining starts.
            w.workOrigin = w.stoneMining.miningOrigin(); w.returnRouteBlocked = false; w.nextReturnCheck = w.returnBlockedSince = 0; w.returnMisses = 0;
        }
        w.phase = CompanionWork.Phase.MINE;
        w.resetTarget();
    }

    void requestWood(CompanionWork.Phase resume) {
        requestWood(resume, 4);
    }

    /** A building's round: the stone it lacks, a pickaxe made first if he has none; the work goes back to the building once it is mined. */
    void requestStone(int count) { requestStone(count, CompanionWork.Phase.BUILD); }

    void requestStone(int count, CompanionWork.Phase resume) {
        w.wantedStone = count; w.gathered = 0; w.stoneCollectedBefore = w.owner.collectedStone(); w.stoneLootRetried = false;
        w.stoneSearch = null; w.stoneCandidates = null; w.rejected.clear(); w.quarrySoil.clear(); w.quarryTried = w.selectingStone = false; w.exitCell = null; w.stairs = 0;
        w.afterStone = resume; w.phase = CompanionWork.Phase.PICKAXE;
    }

    /** A building's round: soil, sand or gravel dug where it lies. */
    void requestDig(CompanionGround ground, int count) {
        w.phase = CompanionWork.Phase.DIGGING; w.owner.startGatheringDirtForWork(count, ground);
    }

    void requestWood(CompanionWork.Phase resume, int count) {
        if (++w.woodAttempts > (w.job == CompanionWork.Job.HOUSE ? 4 : 2)) {
            w.finish(false, "Не хватает доступного дерева для подготовки. Вещи сохранил." + (w.job == CompanionWork.Job.HOUSE ? " Начатый дом можно достроить позже." : "")); return;
        }
        w.afterWood = resume;
        w.phase = CompanionWork.Phase.WOOD;
        w.woodBeforeRequest = w.owner.collectedLogs();
        w.owner.startGatheringLogsForWork(count);
    }

    /** cutter_craft: to the stonecutter first; with no way there the item is crafted as without one. */
    private boolean approachCutter() {
        // In the air no way is searched at all, which is no evidence of none (as for the bench). In water he goes on, as to a
        // furnace: waiting there for firm ground stood him still until the stall check ended the order (game 10.11, at the shore).
        if (!w.owner.onGround() && !w.owner.isInWater()) return true;
        if (!(w.owner.level() instanceof ServerLevel level) || w.owner.placement.inReach(Blocks.STONECUTTER) != null) return false;
        if (level.getBlockState(w.cutter).is(Blocks.STONECUTTER)) {
            if (!w.cutter.equals(w.heading)) { w.heading = w.cutter; w.resetApproach(); }
            w.owner.movementIntent(w.cutter);
            if (w.approach(level, w.cutter, 2.8D)) { w.owner.workStatus("Иду к камнерезу на " + w.cutter.toShortString() + "."); return true; }
        }
        BlockPos missed = w.cutter;
        w.cutter = null; w.heading = null; w.resetApproach();
        // Without it the item cannot be made at all: say why, not «not enough materials» (game 10.11, a cutter walled in by a hill).
        if (!CompanionCrafting.plan(level, w.owner.companionInventory, w.requestedItem, Math.max(1, w.requestedCount), true).success()) {
            boolean there = level.getBlockState(missed).is(Blocks.STONECUTTER);
            w.finish(false, (there ? "Не смог подойти к камнерезу на " + missed.toShortString() : "Камнереза на " + missed.toShortString() + " больше нет")
                    + ", а без него на " + Math.max(1, w.requestedCount) + " «" + CompanionWork.itemName(w.requestedItem) + "» материалов не хватает. Материалы у меня.");
            return true;
        }
        return false;
    }

    /** Reuse a reachable workbench before spending more wood on another one; one rule with CompanionCrafting.plan. */
    boolean needsWorkbench(String item) {
        if (!(w.owner.level() instanceof ServerLevel level)) return true;
        var id = ResourceLocation.tryParse(item);
        if (id == null) return true;
        var targetItem = BuiltInRegistries.ITEM.getOptional(id).orElse(null);
        if (targetItem == null) return true;
        return CompanionCrafting.needsBench(level, targetItem);
    }

    boolean approachCraftingTable() { return approachCraftingTable(true); }

    /** {@code woodFollows}: the order goes for wood after this (a craft only from the bag, a composter or a grindstone do not, so a tree in sight is no wood for them). */
    boolean approachCraftingTable(boolean woodFollows) {
        // Afloat he goes on, as to the stonecutter (game 15.11, a pit under dark oak crowns: 90 s of «Сейчас подготовлюсь»).
        if (!w.owner.onGround() && !w.owner.isInWater()) return true;
        if (!(w.owner.level() instanceof ServerLevel level) || w.owner.hasCraftingTableNearby()) return false;
        if (w.benchHere) return ashore(level, Blocks.CRAFTING_TABLE, "верстак");
        BlockPos above = null;
        if (w.craftingStation == null || !level.hasChunkAt(w.craftingStation) || !level.getBlockState(w.craftingStation).is(Blocks.CRAFTING_TABLE)) {
            w.craftingStation = null;
            w.benchCutRescues = -1;
            for (BlockPos pos : w.owner.knownCraftingTables()) {
                // Farther than a short trip, the travelling bench is set down here instead of a long walk back.
                if (pos.distSqr(w.owner.blockPosition()) > CompanionWork.BENCH_TRIP * CompanionWork.BENCH_TRIP) continue;
                var reach = w.route.to(pos, CompanionToolSense.BENCH);
                // No cells left this tick: ask again next tick, no verdict on the bench yet.
                if (reach.busy()) return true;
                // The walk to it is at most twice the straight trip; a longer one costs more than a new bench.
                if (reach.found() && reach.length() <= 2 * CompanionWork.BENCH_TRIP) { w.craftingStation = pos; break; }
                // The self-rescue starts only for a way that is missing and a bench out of arm's reach: its stall counts nothing else.
                if (above == null && !reach.found() && !CompanionRoute.NOT_SEARCHED.equals(reach.reason()) && pos.getY() > w.owner.getY() + 1.5 && w.owner.getEyePosition().distanceToSqr(pos.getCenter()) > 4.5 * 4.5) above = pos;
            }
            w.resetApproach();
        }
        if (w.craftingStation == null) {
            if (w.owner.hasKnownCraftingTableWithin(CompanionWork.BENCH_TRIP)) {
                boolean atHand = w.owner.hasKnownCraftingTableWithin(BENCH_AT_HAND);
                // A bench a couple of steps away is never replaced: the player sees it right there, and a second one beside it is
                // the duplication of game log 22.10. Farther off with no way to it, the bag's own wood makes one here, as a player
                // would, rather than refusing a craft the bag can do (the owner, 20.11: «сделай лопату мне» over a bench
                // remembered across a wall and two logs in the bag). With the bag empty, a tree in sight does the same: he cuts it
                // first (a bench seen over the edge of the next GameTest arena ended the house order with the oak beside him).
                if (!atHand && (hasWoodForABench() || carriesABench() || woodFollows && woodInSight(level))) return useOwnBench("к известному верстаку сейчас нет пути");
                // No walk to a bench up over him (down in a cut under a cliff) and no wood for one here: before the order gives up he climbs
                // out to it, the way a player cuts steps up (series w, seed 7: «пройти к нему сейчас не могу» five times over with the bench on the cliff).
                // By a building (the bench on a roof or an upper floor) the refusal stays: the way cut up would go through the house and its yard.
                if (above == null || !w.allowsRouteRecovery() || byABuilding(level, above)) {
                    if (atHand) { w.finish(false, "Помню верстак в двух шагах, но пройти к нему сейчас не могу. Вещи сохранил."); return true; }
                    w.finish(false, "Помню верстак неподалёку, но пройти к нему сейчас не могу, а дерева на новый не хватает."); return true;
                }
                w.craftingStation = above; w.benchCutRescues = w.owner.recovery.begun(); w.benchCutWait = 0;
            } else return ashore(level, Blocks.CRAFTING_TABLE, "верстак");
        }
        w.owner.movementIntent(w.craftingStation);
        // A bench with no walk to it: he stands still for the self-rescue to cut the way up (it begins on a standstill; the walk of the
        // approach kept it from ever starting), then walks to the bench as to any other.
        if (w.benchCutRescues >= 0) {
            if (w.owner.isSelfRescuing()) { w.owner.workStatus("Выбираюсь наверх, к верстаку."); return true; }
            if (w.owner.recovery.begun() == w.benchCutRescues && w.owner.canRecoverRoute() && w.benchCutWait++ < CUT_PATIENCE) {
                w.owner.getNavigation().stop(); w.owner.workStatus("Ищу, как выбраться к верстаку."); return true;
            }
            w.benchCutRescues = -1;
            w.resetApproach();
        }
        if (!w.approach(level, w.craftingStation, 2.8D)) {
            // Down in a cut below the bench with no walk up: first out, the way a player cuts steps up the wall, then the bench
            // (marathon 23.10, «долина»: back down the quarry for more stone, the order ended «не смог добраться до верстака»
            // seven blocks from it, before the self-rescue had a chance to begin).
            if (w.owner.isSelfRescuing()) { w.owner.workStatus("Выбираюсь наверх, к верстаку."); return true; }
            if (w.craftingStation.getY() > w.owner.getY() + 1.5 && w.benchClimbs++ < 2) {
                w.resetApproach(); w.owner.workStatus("Выбираюсь наверх, к верстаку."); return true;
            }
            // Walked at and not reached: the way found is none his legs can take, and a bench of his own in the bag is set down (ticket 272).
            if (canMakeBench() || carriesABench() && !w.owner.hasKnownCraftingTableWithin(BENCH_AT_HAND)) return useOwnBench("до верстака на " + w.craftingStation.toShortString() + " не дошёл");
            w.finish(false, "Не смог добраться до верстака на " + w.craftingStation.toShortString() + ". Вещи сохранил."); return true;
        }
        w.owner.workStatus("Возвращаюсь к верстаку на " + w.craftingStation.toShortString() + ".");
        return true;
    }

    /**
     * A bench this close is never replaced, even when no way leads to it right now: the player sees it two steps off, and a second
     * one beside it was the duplication of game log 22.10. Farther off, another is worth setting down.
     */
    private static final int BENCH_AT_HAND = 3;

    /**
     * A block of the player's within reach of the way the self-rescue would cut: the box between where he stands and the bench, padded by
     * BUILT_NEAR (and as far above his feet as before). A crafted-looking block or a chest (CompanionShaftPlan.built), a building the game
     * learned from his placing (CompanionPlayerBuilds.sites) or raw stone he set down (placedStone) counts; the bench itself is none.
     */
    private boolean byABuilding(ServerLevel level, BlockPos bench) {
        BlockPos at = w.owner.blockPosition();
        var site = CompanionPicking.sites(w.owner, level);
        var stone = w.owner.getOwnerId() == null ? (java.util.function.Predicate<BlockPos>) pos -> false : CompanionPlayerBuilds.get(level.getServer()).placedStone(w.owner.getOwnerId(), level);
        BlockPos min = new BlockPos(Math.min(at.getX(), bench.getX()) - BUILT_NEAR, Math.min(at.getY(), bench.getY()) - BUILT_NEAR, Math.min(at.getZ(), bench.getZ()) - BUILT_NEAR);
        BlockPos max = new BlockPos(Math.max(at.getX(), bench.getX()) + BUILT_NEAR, Math.max(at.getY() + BUILT_NEAR + 3, bench.getY() + BUILT_NEAR), Math.max(at.getZ(), bench.getZ()) + BUILT_NEAR);
        for (BlockPos pos : BlockPos.betweenClosed(min, max)) {
            if (pos.equals(bench) || !level.hasChunkAt(pos)) continue;
            if (CompanionShaftPlan.built(level, pos) || site.test(pos) || stone.test(pos)) return true;
        }
        return false;
    }
    private static final int BUILT_NEAR = 4;

    /** Like a player far down a slope from his bench: one log buys a new bench here instead of giving up the order. */
    boolean canMakeBench() {
        // A bench a few steps away is never replaced: it is walked to, or the order honestly stops.
        if (w.owner.hasKnownCraftingTableWithin(CompanionWork.NEAR_BENCH)) return false;
        return hasWoodForABench();
    }

    private boolean carriesABench() { return w.items.countCarried(net.minecraft.world.item.Items.CRAFTING_TABLE) > 0; }

    /** Four planks, or the log that makes them: what a bench of his own costs. */
    private boolean hasWoodForABench() {
        return CompanionTools.count(w.owner, ItemTags.LOGS) * 4 + CompanionTools.count(w.owner, ItemTags.PLANKS) >= 4;
    }

    private boolean woodInSight(ServerLevel level) {
        return !CompanionLogSearch.find(level, w.owner.blockPosition(), w.owner.getSearchRadius()).isEmpty();
    }

    boolean useOwnBench(String why) {
        dev.aicompanion.CompanionDiagnostics.event(w.owner.diagnosticTrace(), "bench_replaced", "entity", w.owner.getUUID(),
                "remembered", w.craftingStation, "reason", why);
        w.benchHere = true; w.craftingStation = null; w.resetApproach();
        w.owner.allowNewBench(true);
        w.owner.workStatus("Ладно, " + why + " — поставлю новый верстак здесь.");
        return w.owner.level() instanceof ServerLevel level && ashore(level, Blocks.CRAFTING_TABLE, "верстак");
    }

    /** How far off a shore is looked for, each way: out of the sea he has fled into (ticket 328). */
    private static final int SHORE = 12;

    /**
     * A bench (or furnace) of his own is set down on land: afloat (game 15.11, a pit of water) with no bank in reach for it, he first climbs out
     * onto a dry cell up to SHORE blocks off that a way leads to, as a player would. With none, the craft is tried where he is and says so.
     */
    boolean ashore(ServerLevel level, net.minecraft.world.level.block.Block block, String what) {
        if (!w.owner.isInWater()) { leaveShore(); return roomFor(block); }
        // A bank within reach takes the bench from where he floats: no walk. A cell in the corner of the placement square is
        // farther than the bench is used from (15.11, the pen afloat: the fences made, the gate refused «я сейчас не у него»).
        BlockPos bank = w.shore == null ? w.owner.placement.findPlacementPosition(level, block, w.owner.blockPosition(), pos -> true) : null;
        if (bank != null && w.owner.distanceToSqr(bank.getCenter()) <= 3.2 * 3.2) return false;
        // A cell from an earlier round of this order (he went for wood meanwhile) is no bank near him now.
        if (w.shore == null || w.shore.distSqr(w.owner.blockPosition()) > 4 * SHORE * SHORE) {
            BlockPos here = w.owner.blockPosition();
            java.util.Set<BlockPos> dry = new java.util.HashSet<>();
            for (BlockPos pos : BlockPos.betweenClosed(here.offset(-SHORE, -1, -SHORE), here.offset(SHORE, 2, SHORE)))
                if (level.getFluidState(pos).isEmpty() && CompanionMiningNavigation.standable(w.owner, pos)) dry.add(pos.immutable());
            // The nearest dry cell may be leaves over the water or a ledge two blocks up: only one a way leads to.
            var way = w.route.cells(dry, 0);
            if (way.busy()) return true;
            if (way.path() == null || !way.path().canReach()) { leaveShore(); return false; }
            w.shore = way.path().getTarget();
        }
        if (w.owner.travel().toward(w.shore, .8D) == CompanionTravel.Step.WALKING) { w.owner.workStatus("Выбираюсь из воды: " + what + " ставят на суше."); return true; }
        leaveShore();
        return false;
    }

    /**
     * On dry land with no free cell on the one-wide stairs of his mine, a niche is cut in the wall first (ticket 170; he waits while he cuts): only for a block he
     * has, or the wood for a bench, and not for the spare furnaces of a big batch (the first one is set down, the rest go where there is room).
     */
    private boolean roomFor(net.minecraft.world.level.block.Block block) {
        boolean have = block == Blocks.CRAFTING_TABLE ? w.items.countCarried(net.minecraft.world.item.Items.CRAFTING_TABLE) > 0 || hasWoodForABench() : w.lots.isEmpty();
        if (!have) { w.owner.placement.niche.stop(); return false; }
        return w.owner.placement.niche.step(block);
    }

    private void leaveShore() {
        if (w.shore == null) return;
        w.shore = null; w.owner.travel().reset();
    }
}
