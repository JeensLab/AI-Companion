package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.StructureTags;
import net.minecraft.world.Container;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.pathfinder.Path;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;

final class CompanionChests {
    final CompanionWork w;

    /** The block id a store or take order named («в бочку»); null for an order that names none, which means the chests. */
    String kind;
    /** The place a store order of the diamond goal names (CompanionAgendaDiamonds): only the chests of the home, which is {@link #homePos}. */
    static final String HOME = "home";
    boolean homeOnly;
    BlockPos homePos;
    /** What the goal under way and the one put aside keep in the bag on a store of what is left over. */
    final CompanionHaulHome.GoalWants wants = new CompanionHaulHome.GoalWants(), wantsAside = new CompanionHaulHome.GoalWants();
    /** The cell of a furnace or a brewing stand the order named («fuel», «input», «result»), «any» for «забери всё», else «auto». */
    String cell = "auto";
    /** A container with what was asked that he could not come up to, null while there is none: told, not «нужных вещей нет» (task 06). */
    BlockPos unreachable;
    private BlockPos homeChest;
    private CompanionMarkers.Marker storeMarker;
    /** A chest with what was asked that has a block over its lid, null while there is none: named in the outcome too (task 90). */
    BlockPos lidShut;
    private static final int ORDER_MAX = 64;
    /** How long «the chest I just set down» stays the target of a store order: a later request must go the old way. */
    private static final int PLACED_HINT_TICKS = 20 * 60;
    static final CompanionActionResult COUNT_REFUSED = CompanionActionResult.failed("За раз можно добыть от 1 до 64 блоков.");

    final CompanionRawStandIn raw;

    CompanionChests(CompanionWork w) { this.w = w; raw = new CompanionRawStandIn(w); }

    void resetTarget() {
        kind = null;
        cell = "auto";
        homeChest = null;
        storeMarker = null;
        homeOnly = false;
    }

    void limitStoreTo(BlockPos chest) { homeChest = chest; }

    boolean canStoreResourcesAt(ServerLevel level, BlockPos pos) {
        if (!level.hasChunkAt(pos)) return false;
        Container chest = CompanionContainers.chestAt(level, pos);
        if (chest == null) return false;
        int[] keeps = leftoverKeeps(w.owner, "resources");
        for (int slot = 0; slot < keeps.length; slot++) {
            ItemStack stack = w.owner.getItem(slot);
            if (!stack.isEmpty() && resource(stack) && stack.getCount() > keeps[slot]
                    && hasRoomFor(chest, stack, "auto")) return true;
        }
        return false;
    }

    /** The container kind a step names in its location, when the step is a store or take order. */
    static String kindFor(String action, String location) {
        if ("store_items".equals(action) && location != null && location.startsWith(CompanionContainers.MARKER)) return "minecraft:chest";
        boolean named = location != null && CompanionContainers.KINDS.contains(location);
        return named && ("store_items".equals(action) || "take_items".equals(action)) ? location : null;
    }

    /** The refusal of a store or take order that names a container other than a chest while the setting is off; null when the order may go on. */
    static CompanionActionResult switchedOff(CompanionEntity owner, String action, String location) {
        String named = kindFor(action, location);
        if (named == null || !CompanionContainers.NAMEABLE.contains(named) || owner.otherContainers()) return null;
        return CompanionActionResult.failed("Дополнительные контейнеры выключены в настройках. Могу работать только с сундуками.");
    }

    /** 1 to 64 (give_items: to MAX_CRAFT); smelt_items, fish, farm_crops, and store_items into a named container, also take ALL_CARRIED: everything (until «стоп»), no number said. */
    static boolean countOk(String action, int count, String location) {
        boolean everything = "smelt_items".equals(action) || "compost_items".equals(action) || "fish".equals(action) || "farm_crops".equals(action) || "store_items".equals(action) && kindFor(action, location) != null;
        // A hand-over may carry what a craft plan made (up to MAX_CRAFT): the throw goes stack by stack, so the count is no stack limit.
        if (count == CompanionWork.ALL_CARRIED && ("mine_ore".equals(action) || "fill_bucket".equals(action))) return true; // the ore in sight, every empty bucket
        int max = "give_items".equals(action) ? dev.aicompanion.client.CompanionPlanCodec.MAX_CRAFT : ORDER_MAX;
        if (count == CompanionWork.WHOLE_STOCK) return "smelt_items".equals(action);
        return count == CompanionWork.ALL_CARRIED && (everything || CompanionWholeStock.takesAction(action)) || count >= 1 && count <= max;
    }

    /** An explicitly named marker never falls back to the house, even when the name is «дом». */
    CompanionActionResult selectStoreMarker(ServerLevel level, String name) {
        if (!w.owner.markersEnabled()) return CompanionActionResult.failed("Метки на карте выключены.");
        String refusal = CompanionMarkerNames.refusal(name);
        if (!refusal.isEmpty()) return CompanionActionResult.failed(refusal);
        var markers = CompanionMarkers.get(level.getServer());
        var owner = w.owner.getOwnerId();
        // Here the entire name was supplied: «склад» alone must not stand for a missing «северный склад».
        var found = markers.matching(owner, name).stream().filter(m -> CompanionMarkerNames.matches(name, m.name())).toList();
        if (found.isEmpty()) return CompanionActionResult.failed(CompanionMarkers.unknown(name, markers.all(owner)));
        if (found.size() > 1) return CompanionActionResult.failed(CompanionMarkers.questionFor(found));
        var marker = found.getFirst();
        if (!marker.dimension().equals(level.dimension())) return CompanionActionResult.failed("Метка «" + marker.name() + "» в другом измерении.");
        storeMarker = marker;
        return null;
    }

    void store(ServerLevel level) {
        if (w.job == CompanionWork.Job.TAKE) { retrieve(level); return; }
        if (w.job == CompanionWork.Job.PLACE_CHEST) { placeRequestedChests(); return; }
        if (w.job == CompanionWork.Job.STORE) stowNamedShield();
        if (w.trip.walk()) return;
        if (!w.owner.onGround() && !w.owner.isInWater()) return;
        int toStore = w.job == CompanionWork.Job.STORE ? eligibleCount() : 0;
        if (homeOnly && w.job == CompanionWork.Job.STORE && w.transferred == 0 && toStore > 0 && CompanionHaulHome.onTheWay(w)) return;
        if (w.job == CompanionWork.Job.STORE && (toStore == 0 || storeQuota() <= 0)) {
            w.finish(true, homeOnly ? CompanionHaulHome.done(w) : w.transferred > 0 ? "Сложил " + w.transferred + " предметов " + into() + "." + goalNote() : "Лишних вещей для " + name() + " сейчас нет." + goalNote());
            return;
        }
        if (storeMarker != null && !readyAtMarker(level)) return;
        if (w.target == null) {
            w.target = homeChest == null ? findChest(level) : !w.triedChests.contains(homeChest)
                    && canStoreResourcesAt(level, homeChest) ? homeChest : null;
            w.resetApproach();
            if (w.target == null) {
                if (homeChest != null) {
                    w.finish(false, "Не смог сложить ресурсы в сундук дома. Они остались в сумке.");
                    return;
                }
                if (storeMarker != null) {
                    String why = "У метки «" + storeMarker.name() + "» нет доступного сундука с местом.";
                    w.finish(false, w.transferred == 0 ? why + " Вещи остались в сумке." : why);
                    return;
                }
                if (kind != null) { w.finish(w.transferred > 0, noRoomMessage()); return; }
                if (homeOnly) { CompanionHaulHome.noRoom(w, level); return; }
                if (w.newChests >= 1) { w.finish(false, "Сложил " + w.transferred + " предметов, но оставшиеся вещи не помещаются. Они остались в сумке."); return; }
                if (w.trip.toStation("minecraft:chest")) return;
                if (!hasChestItem()) {
                    if (w.crafting.approachCraftingTable()) return;
                    if (!w.items.moveHandMaterialsToBag()) return;
                    // A full bag has no cell for the planks the chest is made of: the craft itself says so, then a stack
                    // is held in a free hand (nothing of the chain's own materials) and the craft is tried again.
                    CompanionActionResult crafted = w.items.craftFromBagMakingRoom("minecraft:chest", 1);
                    if (!crafted.success()) {
                        if (crafted.message().contains("места") || crafted.message().contains("безопасное место")) w.finish(false, crafted.message());
                        else w.crafting.requestWood(CompanionWork.Phase.STORE);
                        return;
                    }
                    return; // Let the crafting/table gesture finish before placing the chest.
                }
                if (w.trip.toHome() || w.trip.backToRoom("minecraft:chest")) return;
                CompanionActionResult placed = w.trip.place("minecraft:chest");
                if (!placed.success()) { w.items.putHeldStackBack(); w.finish(false, placed.message()); return; }
                w.items.putHeldStackBack();
                w.newChests++;
                // The chest just set down is the one this order fills: searching again could pick another chest.
                BlockPos setDown = w.owner.lastPlacedPosition();
                w.target = setDown != null ? setDown : findChest(level);
                w.resetApproach();
                if (w.target == null) { w.finish(false, "Сундук поставил, но не могу его открыть. Вещи остались в сумке."); return; }
                return; // Open on the next work stage, after the placement gesture.
            }
        }
        Container chest = containerAt(level, w.target);
        if (chest == null) { w.triedChests.add(w.target); w.resetTarget(); return; }
        if (w.owner.distanceToSqr(w.target.getCenter()) > 3.2D * 3.2D || !w.items.visibleFrom(level, w.owner.getEyePosition(), w.target)) {
            if (!w.approach(level, w.target, 2.8D)) { unreachable = w.target.immutable(); w.triedChests.add(w.target); w.resetTarget(); }
            return;
        }
        w.owner.getNavigation().stop();
        w.owner.getLookControl().setLookAt(w.target.getX() + 0.5, w.target.getY() + 0.5, w.target.getZ() + 0.5);
        w.openedChest = w.target.immutable();
        w.animateChest(level, w.openedChest, 1);
        CompanionContainers.playOpen(level, w.openedChest);
        w.owner.animateAction(3, w.target, ItemStack.EMPTY);
        w.transferred += transfer(chest, level, w.target);
        chest.setChanged();
        // A player's chest he put his things in on his own is no chest «of ours»: a later «сложи всё» would fill it with anything.
        if (!w.owner.ownPlacesOnly() || w.owner.placedByMe(w.target)) w.rememberedChest = w.target.immutable();
        w.owner.rememberObserved(w.target);
        w.owner.storageStatus(w.storageForAi());
        w.triedChests.add(w.target);
        w.phase = CompanionWork.Phase.CLOSE;
        w.cooldown = 10;
        w.owner.workStatus("Складываю вещи " + into() + ".");
    }

    /** An explicit placement order always places new blocks, even if storage already exists. */
    private void placeRequestedChests() {
        if (!w.owner.onGround() && !w.owner.isInWater()) return;
        if (w.newChests >= w.requestedCount) { finishPlacedChests(); return; }
        boolean hasItem = w.items.carriedItems().stream().anyMatch(stack -> BuiltInRegistries.ITEM.getKey(stack.getItem()).toString().equals(w.requestedItem) && !stack.isEmpty())
                || w.items.gridBlockIs(w.requestedItem);
        if (!hasItem) {
            if (!CompanionCraftCosts.supportsCraft(w.requestedItem, 1)) { w.finish(false, "Нет блока " + w.requestedItem + " в сумке, его подготовку пока не умею."); return; }
            if (w.crafting.needsWorkbench(w.requestedItem) && w.crafting.approachCraftingTable()) return;
            if (!w.items.moveHandMaterialsToBag()) return;
            // A full bag has no cell for what the block is made of: the craft itself says so, then a stack is held in a
            // free hand (nothing of the chain's own materials) and the craft is tried again.
            CompanionActionResult crafted = w.items.craftFromBagMakingRoom(w.requestedItem, 1);
            if (!crafted.success()) {
                if (crafted.message().contains("места") || crafted.message().contains("безопасное место"))
                    w.finish(false, "Поставил " + w.newChests + " из " + w.requestedCount + ". " + crafted.message());
                else if (CompanionCraftCosts.stoneCost(w.requestedItem) > w.items.countStoneMaterials()) {
                    w.wantedStone = CompanionCraftCosts.stoneCost(w.requestedItem) - w.items.countStoneMaterials();
                    w.stoneCollectedBefore = w.owner.collectedStone(); w.gathered = 0; w.phase = CompanionWork.Phase.PICKAXE;
                    w.stoneSearch = null; w.stoneCandidates = null; w.rejected.clear(); w.dryAnchor = null; w.resetTarget();
                } else w.crafting.requestWood(CompanionWork.Phase.STORE);
            }
            return;
        }
        if (w.owner.distanceToSqr(w.placementAnchor.getCenter()) > 3 * 3 || w.insideHouse && !w.house.inside(w.owner.blockPosition())) {
            // Set out from home for a player far off: the plain approach below gives up after 160 ticks without coming closer.
            if (!w.owner.level().hasChunkAt(w.placementAnchor) || w.owner.distanceToSqr(w.placementAnchor.getCenter()) > CompanionHomeTrip.FAR_WALK * CompanionHomeTrip.FAR_WALK) {
                var leg = w.owner.travel().toward(w.placementAnchor, CompanionHomeTrip.FAR_WALK - 8);
                if (leg == CompanionTravel.Step.WALKING) return;
                w.owner.travel().reset();
                if (leg == CompanionTravel.Step.FAILED) { w.finish(false, "Блок есть в сумке, но не смог вернуться к месту установки на " + w.placementAnchor.toShortString() + "."); return; }
            } else if (w.placementAnchor.equals(w.owner.travel().goal())) w.owner.travel().arrived(); // handed over to the plain approach: told once
            if (!w.placementMoving) { w.resetApproach(); w.placementMoving = true; }
            w.owner.movementIntent(w.placementAnchor);
            double distance = w.owner.distanceToSqr(w.placementAnchor.getCenter());
            if (distance + .05 < w.bestDistance) { w.bestDistance = distance; w.lastProgressTick = w.owner.level().getGameTime(); }
            if (w.owner.level().getGameTime() - w.lastProgressTick > 160) {
                w.finish(false, "Блок есть в сумке, но не смог вернуться к месту установки на " + w.placementAnchor.toShortString() + "."); return;
            }
            Path route = w.route.cells(Set.of(w.placementAnchor), w.insideHouse ? 0 : 1).path();
            if (route == null) { w.owner.getNavigation().stop(); return; }
            w.route.walk(route); return;
        }
        if (w.insideHouse && !w.house.interiorAvailable((ServerLevel)w.owner.level())) { w.finish(false, "Дом изменился, место внутри больше не подтверждено."); return; }
        CompanionActionResult placed = w.owner.placeBlockNearResult(w.requestedItem, w.placementAnchor, pos -> !w.insideHouse || w.house.inside(pos));
        if (!placed.success()) { w.finish(false, "Поставил " + w.newChests + " из " + w.requestedCount + ". " + placed.message()); return; }
        // The block has left the bag: the stack held in a hand goes back into the cell it freed.
        w.items.putHeldStackBack();
        if (w.owner.lastPlacedPosition() != null) w.placedChests.add(w.owner.lastPlacedPosition());
        w.newChests++;
        if (w.newChests >= w.requestedCount) finishPlacedChests();
        else w.owner.workStatus("Поставил " + w.newChests + " из " + w.requestedCount + " блоков " + w.requestedItem + ".");
    }

    private void finishPlacedChests() {
        var block = BuiltInRegistries.BLOCK.get(ResourceLocation.parse(w.requestedItem));
        long present = w.placedChests.stream().filter(pos -> w.owner.level().hasChunkAt(pos) && w.owner.level().getBlockState(pos).is(block)
                && (!w.insideHouse || w.house.inside(pos))).count();
        if (present != w.requestedCount) {
            w.finish(false, "На месте установки сейчас " + present + " из " + w.requestedCount + " блоков " + w.requestedItem + ". Часть блоков исчезла или недоступна для проверки."); return;
        }
        w.finish(true, "Поставил " + w.requestedItem + ": " + w.newChests + (w.insideHouse ? " внутри дома" : "") + ". Координаты: " + w.placedChests.stream().map(BlockPos::toShortString).toList() + ".");
    }

    void afterClose() {
        w.closeChest();
        w.resetTarget();
        if (w.job == CompanionWork.Job.TAKE) {
            if (w.sample != null) w.phase = CompanionWork.Phase.STORE;
            else if (w.transferred >= w.requestedCount)
                w.finish(true, "Забрал " + w.transferred + " предметов " + from() + "." + raw.note() + " В сумке: " + w.owner.getStoredItemsSummary() + ".");
            else w.phase = CompanionWork.Phase.STORE;
        }
        else if (homeChest != null && w.transferred > 0) {
            String remaining = eligibleCount() > 0 ? " Остальное осталось в сумке." : "";
            w.finish(true, "Сложил дома " + w.transferred + " предметов." + remaining);
        }
        else if (eligibleCount() == 0) w.finish(true, homeOnly ? CompanionHaulHome.done(w) : "Сложил " + w.transferred + " предметов " + into() + "." + goalNote());
        else w.phase = CompanionWork.Phase.STORE;
    }

    private void retrieve(ServerLevel level) {
        if (w.sample != null && w.sample.missing() == 0) { w.sample.completeSearch(level); return; }
        if (w.trip.walk()) return;
        if (!w.owner.onGround() && !w.owner.isInWater()) return;
        if (w.target == null) {
            if (raw.looking()) raw.look(usableChests(level));
            w.target = w.sample == null ? findChest(level) : sampleChest(level);
            w.resetApproach();
        }
        if (w.target == null) {
            if (w.sample != null) {
                if (w.trip.toHome()) return;
                w.sample.beginSearch();
                return;
            }
            // «Еда», like «всё»: the model cannot know how much lies there, so all there was is the whole order (issue 258).
            boolean every = w.requestedCount == CompanionWholeStock.EVERY, whatever = every || w.requestedItem.equals("all") || w.requestedItem.equals("food");
            // «Забери всё» that has found something ends there; a chest elsewhere is for what is still missing.
            boolean seekMore = kind == null && (w.transferred == 0 || !whatever);
            if (seekMore && (w.trip.toStation("minecraft:chest") || w.trip.toHome())) return;
            if (raw.takeOver()) return;
            String nothingLeft = kind == null ? "В доступных сундуках больше нужных вещей нет." : "Больше нужных вещей там нет.";
            // What was asked and is there, but out of his hands, is named with its reason: «нужных вещей нет» would be untrue (task 90).
            // A lid shut when it was looked at may be free now (the block taken away, the cat gone, the chest opened since): asked again.
            if (lidShut != null) { Container still = CompanionContainers.shutChest(level, lidShut); if (still == null || !containsRequested(still)) lidShut = null; }
            BlockPos rest = kind != null ? null : unreachable != null ? unreachable : lidShut;
            String why = rest == null ? null : rest == unreachable ? "к нему не получается подойти"
                    : level.getBlockState(rest.above()).isRedstoneConductor(level, rest.above()) ? "его не открыть: сверху блок" : "его не открыть: крышку что-то держит";
            if (w.transferred == 0 && unreachable != null) {
                w.finish(false, "Не могу достать вещи " + from() + " " + at(unreachable) + ": не получается подойти."); return;
            }
            if (w.transferred == 0 && rest != null) { w.finish(false, "Не могу достать вещи из сундука у " + at(rest) + ", " + why + "."); return; }
            String taken = "Забрал " + w.transferred + (whatever ? " предметов" : " из " + w.requestedCount);
            boolean done = w.transferred > 0 && (whatever || w.transferred >= w.requestedCount);
            int left = every && w.transferred > 0 ? leftBehind(level) : 0;
            w.finish(done, taken + ". " + (left > 0 ? notFitting(left) : done && !every || rest == null ? nothingLeft : "Ещё есть в сундуке у " + at(rest) + ", но " + why + ".") + raw.note() + " В сумке: " + w.owner.getStoredItemsSummary() + "."); return;
        }
        Container chest = containerAt(level, w.target);
        if (chest == null) { w.triedChests.add(w.target); w.resetTarget(); return; }
        w.owner.movementIntent(w.target);
        if (w.owner.distanceToSqr(w.target.getCenter()) > 3.2 * 3.2 || !w.items.visibleFrom(level, w.owner.getEyePosition(), w.target)) {
            if (!w.approach(level, w.target, 2.8)) { unreachable = w.target.immutable(); w.triedChests.add(w.target); w.resetTarget(); }
            return;
        }
        w.owner.getNavigation().stop();
        w.openedChest = w.target.immutable(); w.animateChest(level, w.target, 1);
        CompanionContainers.playOpen(level, w.target);
        w.owner.observeEvent("chest", "Открыл сундук, чтобы взять нужные вещи.");
        ItemStack shown = ItemStack.EMPTY; int movedHere = 0;
        for (int slot = 0; slot < chest.getContainerSize(); slot++) {
            int missing = w.sample == null ? w.requestedCount - w.transferred : w.sample.missing();
            if (missing <= 0) break;
            ItemStack stack = chest.getItem(slot); if (!eligible(stack) || !takeable(chest, slot)) continue;
            ItemStack offered = stack.copyWithCount(Math.min(stack.getCount(), missing));
            int offeredCount = offered.getCount(); w.owner.storeLoot(offered);
            int moved = offeredCount - offered.getCount();
            if (moved > 0) { shown = stack.copyWithCount(1); stack.shrink(moved); chest.setItem(slot, stack.isEmpty() ? ItemStack.EMPTY : stack); w.transferred += moved; movedHere += moved; }
        }
        w.owner.animateAction(3, w.target, shown); chest.setChanged(); w.owner.setChanged();
        w.rememberedChest = w.target.immutable(); w.owner.rememberObserved(w.target); w.owner.storageStatus(w.storageForAi()); w.triedChests.add(w.target);
        if (movedHere == 0) {
            w.closeChest();
            if (w.sample != null) w.sample.completeSearch(level);
            else if (w.requestedCount == CompanionWholeStock.EVERY && w.transferred > 0)
                w.finish(true, "Забрал " + w.transferred + " предметов. " + (leftBehind(level) > 0 ? notFitting(leftBehind(level)) : "Больше нужных вещей там нет.") + raw.note() + " В сумке: " + w.owner.getStoredItemsSummary() + ".");
            else w.finish(false, "В сумке нет места для вещей " + from() + ". Предметы оставил на месте.");
            return;
        }
        w.owner.workStatus("Забираю вещи " + from() + ".");
        w.phase = CompanionWork.Phase.CLOSE; w.cooldown = 10; // ticks the lid stays up
    }

    private static String notFitting(int left) { return "Ещё " + left + " не влезло в сумку, они остались на месте."; }

    /** What of the thing he asked all of has no room in the bag, in the chests he opened and the ones he may open. */
    private int leftBehind(ServerLevel level) {
        java.util.Set<ItemStack> stacks = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>()); // a double chest is seen from both halves
        List<BlockPos> chests = new ArrayList<>(w.triedChests); chests.addAll(usableChests(level).keySet());
        for (BlockPos pos : chests) {
            Container chest = containerAt(level, pos);
            if (chest != null) for (int slot = 0; slot < chest.getContainerSize(); slot++)
                if (eligible(chest.getItem(slot)) && takeable(chest, slot) && !w.items.canStore(List.of(chest.getItem(slot).copyWithCount(1)))) stacks.add(chest.getItem(slot));
        }
        return stacks.stream().mapToInt(ItemStack::getCount).sum();
    }

    /**
     * Chests he may use now, in the old order: the one he already uses first, then the nearest to the player. A deed of his own
     * takes nothing from a chest he did not set down (the player: «не трогает мои сундуки»); putting away, such a chest is one
     * more home for a stack whose group it already keeps (#268), and only for that stack.
     */
    private LinkedHashMap<BlockPos, Container> usableChests(ServerLevel level) {
        List<BlockPos> found = new ArrayList<>();
        BlockPos center = w.owner.blockPosition();
        boolean storing = w.job == CompanionWork.Job.STORE && w.owner.ownPlacesOnly() && w.owner.autonomy.storesInPlayersChests();
        List<ItemStack> movable = storing ? movableStacks() : List.of();
        for (BlockPos pos : homeOnly ? blockEntitiesNear(level, homePos, CompanionHomeTrip.HOME_RADIUS) : blockEntitiesNear(level)) {
            if (awayFromHome(pos)) continue;
            if (w.triedChests.contains(pos) || w.insideHouse && !w.house.inside(pos)) continue;
            if (w.owner.ownPlacesOnly() && !w.owner.leashAllows(pos)) continue;
            Container chest = containerAt(level, pos);
            if (chest == null) {
                // A chest with a shut lid is named in the outcome (#350) only where it is his to take from.
                if (kind == null && lidShut == null && w.job != CompanionWork.Job.STORE && (!w.owner.ownPlacesOnly() || w.owner.placedByMe(pos))) {
                    Container shut = CompanionContainers.shutChest(level, pos);
                    if (shut != null && containsRequested(shut)) lidShut = pos.immutable();
                }
                continue;
            }
            // A deed of his own: only a chest he set down himself, near the player (the player: «не трогает мои сундуки»); putting
            // away, also a chest of the player that keeps a group he carries (#268), never one of a village.
            if (w.owner.ownPlacesOnly() && !w.owner.placedByMe(pos) && (!storing || !acceptsAnyGroup(chest, movable) || inVillage(level, pos))) continue;
            found.add(pos.immutable());
        }
        // The chest Oleg already uses is "ours": fill it before any other one nearby.
        found.sort(Comparator.comparing((BlockPos pos) -> !pos.equals(w.rememberedChest)).thenComparingDouble(pos -> pos.distSqr(center)));
        LinkedHashMap<BlockPos, Container> usable = new LinkedHashMap<>();
        for (BlockPos pos : found) usable.put(pos, containerAt(level, pos));
        return usable;
    }

    private BlockPos sampleChest(ServerLevel level) {
        var candidates = new java.util.LinkedHashSet<>(blockEntitiesNear(level, w.sample.center, CompanionSampleSearch.RADIUS));
        int radius = CompanionSampleSearch.RADIUS;
        if (w.rememberedChest != null && w.rememberedChest.distSqr(w.owner.blockPosition()) <= radius * radius) candidates.add(w.rememberedChest);
        var home = w.owner.places.home();
        BlockPos homePos = home == null ? null : home.pos();
        int homeRadius = CompanionHomeTrip.HOME_RADIUS;
        if (homePos != null && w.owner.blockPosition().distSqr(homePos) <= radius * radius)
            candidates.addAll(blockEntitiesNear(level, homePos, homeRadius));
        return candidates.stream().filter(pos -> !w.triedChests.contains(pos)
                        && (!w.owner.ownPlacesOnly() || w.owner.placedByMe(pos) && w.owner.leashAllows(pos)))
                .sorted(Comparator.comparing((BlockPos pos) -> !pos.equals(w.rememberedChest))
                        .thenComparing(pos -> homePos == null || pos.distSqr(homePos) > homeRadius * homeRadius)
                        .thenComparingDouble(pos -> pos.distSqr(w.owner.blockPosition())))
                .filter(pos -> {
                    Container chest = containerAt(level, pos);
                    return chest != null && containsRequested(chest);
                }).findFirst().orElse(null);
    }

    private boolean readyAtMarker(ServerLevel level) {
        if (!w.owner.markersEnabled() || !storeMarker.dimension().equals(level.dimension())
                || !storeMarker.equals(CompanionMarkers.get(level.getServer()).byId(w.owner.getOwnerId(), storeMarker.id()))) {
            w.finish(false, "Метка изменилась или недоступна. Оставшиеся вещи у меня.");
            return false;
        }
        if (w.target != null) return true;
        w.owner.workStatus("Иду к метке «" + storeMarker.name() + "».");
        var step = w.owner.travel().toward(storeMarker.pos(), CompanionAskedPoint.SAME_PLACE);
        if (step == CompanionTravel.Step.WALKING) return false;
        w.owner.travel().reset();
        if (step == CompanionTravel.Step.NEAR) return true;
        w.finish(false, "До метки «" + storeMarker.name() + "» не смог дойти.");
        return false;
    }

    private BlockPos findChest(ServerLevel level) {
        if (storeMarker != null) {
            // A named destination takes precedence over the remembered chest, the last placement and item groups.
            BlockPos point = storeMarker.pos();
            return blockEntitiesNear(level, point, (int) CompanionAskedPoint.SAME_PLACE).stream()
                    .filter(pos -> !w.triedChests.contains(pos) && (!w.owner.ownPlacesOnly() || w.owner.placedByMe(pos) && w.owner.leashAllows(pos)))
                    .filter(pos -> {
                        Container chest = containerAt(level, pos);
                        return chest != null && takesSomething(chest);
                    }).min(Comparator.comparingDouble(point::distSqr)).orElse(null);
        }
        LinkedHashMap<BlockPos, Container> usable = usableChests(level);
        if (w.job == CompanionWork.Job.STORE) return storeTarget(level, usable);
        for (var entry : usable.entrySet())
            if (w.job == CompanionWork.Job.TAKE ? containsRequested(entry.getValue()) : w.job == CompanionWork.Job.PLACE_CHEST || hasCapacity(entry.getValue())) return entry.getKey();
        return null;
    }

    /**
     * Where a stack goes: the nearest chest that already holds its group (issue 32), else the old order (his own chest, then the nearest
     * with room). Null when no chest has room for it. {@code affinity[0]} tells which of the two it was.
     */
    private BlockPos homeOf(ItemStack stack, LinkedHashMap<BlockPos, Container> usable, boolean[] affinity) {
        BlockPos center = storeCenter(), best = null;
        CompanionSortGroups.Group group = CompanionSortGroups.of(stack);
        boolean deed = w.owner.ownPlacesOnly();
        for (var entry : usable.entrySet()) {
            boolean foreign = deed && !w.owner.placedByMe(entry.getKey());
            if (foreign ? !keepsGroupOf(entry.getValue(), stack) : !holdsGroup(entry.getValue(), group)) continue;
            if (!hasRoomFor(entry.getValue(), stack)) continue;
            if (best == null || entry.getKey().distSqr(center) < best.distSqr(center)) best = entry.getKey();
        }
        if (best != null) { affinity[0] = true; return best; }
        affinity[0] = false;
        for (var entry : usable.entrySet()) {
            // In a deed of his own a chest he did not set down is no dump for the rest: only his own are the old order.
            if (deed && !w.owner.placedByMe(entry.getKey())) continue;
            if (hasRoomFor(entry.getValue(), stack)) return entry.getKey();
        }
        return null;
    }

    /** One point for the whole order, where the work began: the homes must not change as he walks between the chests. */
    private BlockPos storeCenter() { return w.workOrigin != null ? w.workOrigin : w.owner.blockPosition(); }

    /**
     * The chest he set down himself for this order: «поставь сундук и сложи в него вещи» fills it, not the old chest where the
     * same things already lie. Null when it is gone, out of the search radius or has no room — then the old order decides.
     */
    private BlockPos placedChest(ServerLevel level) {
        BlockPos pos = w.owner.lastPlacedPosition();
        if (pos == null) return null;
        // A chest whose walk already failed is not handed back: the old order moves on to the next one (main did).
        if (w.triedChests.contains(pos)) return null;
        // The hint is good for the request it was placed for only: an old placement must not hijack a later one.
        if (level.getGameTime() - w.owner.lastPlacedTick > PLACED_HINT_TICKS) {
            w.owner.lastPlacedPosition = null;
            return null;
        }
        int radius = Math.min(32, w.owner.getSearchRadius());
        if (pos.distSqr(w.owner.blockPosition()) > radius * radius) return null;
        if (w.owner.ownPlacesOnly() && (!w.owner.placedByMe(pos) || !w.owner.leashAllows(pos))) return null;
        // An order inside the house uses only its interior, as usableChests does.
        if (w.insideHouse && !w.house.inside(pos) || awayFromHome(pos)) return null;
        Container chest = containerAt(level, pos);
        if (chest == null) {
            // What he set down is gone or is no container this order may use: the next order goes the old way.
            if (level.hasChunkAt(pos) && CompanionContainers.storageAt(level, pos) == null) w.owner.lastPlacedPosition = null;
            return null;
        }
        return takesSomething(chest) ? pos : null;
    }

    /** A store order of the diamond goal leaves every chest that is not of the home alone, however near. */
    private boolean awayFromHome(BlockPos pos) { return homeOnly && !CompanionHaulHome.ofTheHome(w, pos); }

    /** Whether a store order would put anything of his bag into this chest now (the reserves counted down). */
    private boolean takesSomething(Container chest) {
        for (int slot : movableSlots()) if (hasRoomFor(chest, w.owner.getItem(slot))) return true;
        return false;
    }

    /** The chest to go to next: the one he set down last, else the nearest "own group" chest of anything he carries; with none, the first in the old order. */
    private BlockPos storeTarget(ServerLevel level, LinkedHashMap<BlockPos, Container> usable) {
        BlockPos placed = placedChest(level);
        if (placed != null) return placed;
        BlockPos center = storeCenter(), nearest = null, first = null;
        int firstIndex = Integer.MAX_VALUE;
        List<BlockPos> order = new ArrayList<>(usable.keySet());
        for (int slot : movableSlots()) {
            boolean[] affinity = new boolean[1];
            BlockPos home = homeOf(w.owner.getItem(slot), usable, affinity);
            if (home == null) continue;
            if (affinity[0] && (nearest == null || home.distSqr(center) < nearest.distSqr(center))) nearest = home;
            if (!affinity[0] && order.indexOf(home) < firstIndex) { firstIndex = order.indexOf(home); first = home; }
        }
        return nearest != null ? nearest : first;
    }

    /** Slots of his bag that a store order would put away now, the reserves counted down in slot order. */
    private List<Integer> movableSlots() {
        List<Integer> slots = new ArrayList<>();
        int[] keeps = keeps();
        for (int slot = 0; slot < w.owner.getContainerSize(); slot++) {
            ItemStack stack = w.owner.getItem(slot);
            if (eligible(stack) && stack.getCount() > keeps[slot]) slots.add(slot);
        }
        return slots;
    }

    private List<ItemStack> movableStacks() {
        List<ItemStack> stacks = new ArrayList<>();
        for (int slot : movableSlots()) stacks.add(w.owner.getItem(slot));
        return stacks;
    }

    /** Whether a chest not his own takes at least one of these stacks: it keeps that stack's group and has room for it. */
    private boolean acceptsAnyGroup(Container chest, List<ItemStack> stacks) {
        for (ItemStack stack : stacks) if (keepsGroupOf(chest, stack) && hasRoomFor(chest, stack)) return true;
        return false;
    }

    /**
     * Whether a chest of the player's already keeps this stack's sort group. Precious stones (diamond, emerald, netherite)
     * are kept apart from bulk ore, though all of them are of the ore group: the player's diamond chest does not become the
     * dump for coal, copper and redstone (review of #328). A chest of bulk ore may still take a precious stack.
     */
    private static boolean keepsGroupOf(Container chest, ItemStack stack) {
        CompanionSortGroups.Group group = CompanionSortGroups.of(stack);
        boolean precious = preciousOre(stack), chestGroup = false, chestPrecious = false;
        for (int slot = 0; slot < chest.getContainerSize(); slot++) {
            ItemStack in = chest.getItem(slot);
            if (in.isEmpty() || CompanionSortGroups.of(in) != group) continue;
            chestGroup = true;
            if (preciousOre(in)) chestPrecious = true;
        }
        return chestGroup && (group != CompanionSortGroups.Group.ORE || !chestPrecious || precious);
    }

    private static boolean preciousOre(ItemStack stack) {
        return stack.is(Items.DIAMOND) || stack.is(Items.EMERALD) || stack.is(Items.NETHERITE_INGOT) || stack.is(Items.NETHERITE_SCRAP);
    }

    /** A chest in a village is the villagers' loot, not a chest of the player: he puts nothing of his there on his own (review of #328). */
    private static boolean inVillage(ServerLevel level, BlockPos pos) {
        return level.structureManager().getStructureWithPieceAt(pos, StructureTags.VILLAGE).isValid();
    }

    private static boolean holdsGroup(Container chest, CompanionSortGroups.Group group) {
        for (int slot = 0; slot < chest.getContainerSize(); slot++) if (!chest.getItem(slot).isEmpty() && CompanionSortGroups.of(chest.getItem(slot)) == group) return true;
        return false;
    }

    /** Block entities of loaded chunks within the container search radius (at most 32 blocks). */
    List<BlockPos> blockEntitiesNear(ServerLevel level) {
        return blockEntitiesNear(level, w.owner.blockPosition(), Math.min(32, w.owner.getSearchRadius()));
    }

    /** The same around another centre and within another radius (sorting looks around the player, wherever Oleg stands). */
    List<BlockPos> blockEntitiesNear(ServerLevel level, BlockPos center, int radius) {
        return CompanionContainers.blockEntitiesNear(level, center, radius);
    }

    /** What this order may use at pos: a chest for an order that names no container, else the block of the kind it names, unless a smelting batch awaits it. */
    private Container containerAt(ServerLevel level, BlockPos pos) {
        if (kind == null || storeMarker != null) return CompanionContainers.chestAt(level, pos);
        Container named = CompanionContainers.containerAt(level, pos, kind);
        return named == null || w.owner.batches().reserved(level, pos) ? null : named;
    }

    private static String at(BlockPos pos) { return "(" + pos.getX() + ", " + pos.getY() + ", " + pos.getZ() + ")"; }

    private String into() { return CompanionContainers.into(storeMarker == null ? kind : CompanionContainers.MARKER + storeMarker.name()); }

    private String from() { return CompanionContainers.from(kind); }

    private String name() { return CompanionContainers.nameOf(kind); }

    private String noRoomMessage() {
        return w.transferred > 0 ? "Сложил " + w.transferred + " предметов " + into() + ", но остальное не помещается. Оно осталось в сумке."
                : "Рядом нет " + name() + " с местом для этих вещей.";
    }

    private int transfer(Container destination, ServerLevel level, BlockPos at) {
        int moved = 0;
        int[] keeps = keeps();
        // A store order takes to this chest only what belongs here: the homes are fixed before anything moves.
        // An explicit destination or a chest just placed for this order takes priority over item groups.
        boolean filling = w.job == CompanionWork.Job.STORE && (storeMarker != null || at.equals(homeChest) || at.equals(placedChest(level)));
        LinkedHashMap<BlockPos, Container> usable = w.job == CompanionWork.Job.STORE && !filling ? usableChests(level) : null;
        Set<Integer> mine = new HashSet<>();
        if (usable != null) for (int slot : movableSlots()) if (at.equals(homeOf(w.owner.getItem(slot), usable, new boolean[1]))) mine.add(slot);
        for (int source = 0; source < w.owner.getContainerSize(); source++) {
            ItemStack stack = w.owner.getItem(source);
            if (!eligible(stack)) continue;
            int keep = keeps[source];
            if (usable != null && !mine.contains(source)) continue;
            int available = Math.min(stack.getCount() - keep, storeQuota() - moved);
            for (int pass = 0; pass < 2 && available > 0; pass++) {
                for (int slot : CompanionContainers.storeSlots(level, destination, cell, stack)) {
                    if (available <= 0) break;
                    if (!CompanionContainers.accepts(destination, slot, stack)) continue;
                    ItemStack existing = destination.getItem(slot);
                    if (pass == 0 && existing.isEmpty() || pass == 1 && !existing.isEmpty()) continue;
                    if (!existing.isEmpty() && !ItemStack.isSameItemSameComponents(existing, stack)) continue;
                    int maximum = Math.min(destination.getMaxStackSize(), stack.getMaxStackSize());
                    int amount = Math.min(available, maximum - existing.getCount());
                    if (amount <= 0) continue;
                    // A bottle cell of a brewing stand holds one: the block's own rule refuses a second once the first lies there.
                    if (existing.isEmpty() && amount > 1) {
                        destination.setItem(slot, stack.copyWithCount(1));
                        if (!CompanionContainers.accepts(destination, slot, stack)) amount = 1;
                    }
                    ItemStack inserted = existing.isEmpty() ? stack.copyWithCount(amount) : existing.copyWithCount(existing.getCount() + amount);
                    destination.setItem(slot, inserted);
                    stack.shrink(amount); available -= amount; moved += amount;
                }
            }
            w.owner.setItem(source, stack.isEmpty() ? ItemStack.EMPTY : stack);
        }
        w.owner.setChanged(); destination.setChanged();
        return moved;
    }

    private boolean hasCapacity(Container chest) {
        for (int source = 0; source < w.owner.getContainerSize(); source++) {
            ItemStack stack = w.owner.getItem(source);
            if (eligible(stack) && hasRoomFor(chest, stack)) return true;
        }
        return false;
    }

    /** A take order's own cells: a thing named by its id comes from whichever cell holds it. */
    private boolean takeable(Container chest, int slot) {
        return CompanionContainers.takeable(chest, slot, cell, w.requestedItem.contains(":"));
    }

    private boolean hasRoomFor(Container chest, ItemStack stack) {
        return hasRoomFor(chest, stack, cell);
    }

    private boolean hasRoomFor(Container chest, ItemStack stack, String targetCell) {
        for (int slot : CompanionContainers.storeSlots(w.owner.level(), chest, targetCell, stack)) {
            ItemStack existing = chest.getItem(slot);
            if (CompanionContainers.accepts(chest, slot, stack) && (existing.isEmpty() || ItemStack.isSameItemSameComponents(existing, stack)
                    && existing.getCount() < Math.min(stack.getMaxStackSize(), chest.getMaxStackSize()))) return true;
        }
        return false;
    }

    private int eligibleCount() {
        int count = 0;
        int[] keeps = keeps();
        for (int slot = 0; slot < w.owner.getContainerSize(); slot++) {
            ItemStack stack = w.owner.getItem(slot);
            if (eligible(stack)) count += stack.getCount() - keeps[slot];
        }
        return count;
    }

    /** How much of each slot of the bag stays on this store order. */
    private int[] keeps() {
        int[] reserves = reserves(w.requestedItem), keeps = new int[w.owner.getContainerSize()];
        for (int slot = 0; slot < keeps.length; slot++) {
            ItemStack stack = w.owner.getItem(slot);
            if (eligible(stack)) keeps[slot] = kept(stack, reserves, CompanionWork.SURPLUS.equals(w.requestedItem));
        }
        if (CompanionHaulHome.haul(w)) CompanionHaulHome.keepMore(w.owner, keeps);
        else if (leftovers()) CompanionHaulHome.keepForGoal(w.owner, keeps);
        return keeps;
    }
    /** A store of what is left over, not of a thing named or of «всё»: the long goal's things are not part of it. */
    private boolean leftovers() {
        return w.sample == null && (w.requestedItem.isBlank() || w.requestedItem.equals("resources") || w.requestedItem.equals(CompanionWork.SURPLUS));
    }
    private String goalNote() { return leftovers() ? CompanionHaulHome.keepForGoal(w.owner, new int[w.owner.getContainerSize()]) : ""; }
    /** What stays in the bag on a store order: soil for supports (8) and, for SURPLUS, his stock of logs and stone. */
    private static int[] reserves(String requested) {
        boolean surplus = CompanionWork.SURPLUS.equals(requested);
        return new int[]{requested.isBlank() || requested.equals("resources") || surplus ? 8 : 0,
                surplus ? CompanionAutonomy.WOOD_STOCK : 0, surplus ? CompanionAutonomy.STONE_STOCK : 0,
                surplus ? CompanionAutonomy.COAL_STOCK : 0, surplus ? 16 : 0, surplus ? 8 : 0, surplus ? 8 : 0};
    }
    /** How much of this stack stays, counting the reserves down. */
    private static int kept(ItemStack stack, int[] reserves, boolean surplus) {
        int kind = CompanionTools.soilItem(stack) ? 0 : !surplus ? -1 : stack.is(ItemTags.LOGS) ? 1 : stack.is(ItemTags.STONE_TOOL_MATERIALS) ? 2
                : stack.is(ItemTags.COALS) ? 3 : stack.is(Items.TORCH) ? 4 : stack.is(Items.IRON_INGOT) ? 5 : stack.is(Items.RAW_IRON) ? 6 : -1;
        if (kind < 0) return 0;
        int keep = Math.min(stack.getCount(), reserves[kind]);
        reserves[kind] -= keep;
        return keep;
    }
    /** Not a tool, armour, food, bench or chest: a resource a store order of «resources» puts away. */
    private static boolean resource(ItemStack stack) {
        return stack.getMaxDamage() == 0 && !(stack.getItem() instanceof ArmorItem) && !stack.has(DataComponents.FOOD)
                && !stack.is(Items.CRAFTING_TABLE) && !stack.is(Items.CHEST);
    }
    /** What stays in each slot of the bag when what is left over is put away, before there is an order for it. */
    private static int[] leftoverKeeps(CompanionEntity owner, String requested) {
        int[] reserves = reserves(requested), keeps = new int[owner.getContainerSize()];
        for (int slot = 0; slot < keeps.length; slot++) if (resource(owner.getItem(slot))) keeps[slot] = kept(owner.getItem(slot), reserves, CompanionWork.SURPLUS.equals(requested));
        CompanionHaulHome.keepForGoal(owner, keeps);
        return keeps;
    }
    /** What a SURPLUS store order would put away from his bag now (CompanionAutonomy: is the order worth giving). */
    static int surplusCount(CompanionEntity owner) {
        int count = 0;
        int[] keeps = leftoverKeeps(owner, CompanionWork.SURPLUS);
        for (int slot = 0; slot < keeps.length; slot++) {
            ItemStack stack = owner.getItem(slot);
            if (!stack.isEmpty() && resource(stack)) count += stack.getCount() - keeps[slot];
        }
        return count;
    }
    private boolean containsRequested(Container chest) {
        for (int slot = 0; slot < chest.getContainerSize(); slot++) if (eligible(chest.getItem(slot)) && takeable(chest, slot)) return true;
        return false;
    }

    BlockPos petBaitChest(ServerLevel level, CompanionPet kind) {
        return w.owner.placedByMe("minecraft:chest").stream()
                .filter(pos -> pos.distSqr(w.owner.blockPosition()) <= 32 * 32 && baitAvailable(level, pos, kind))
                .min(Comparator.comparingDouble(pos -> pos.distSqr(w.owner.blockPosition()))).orElse(null);
    }

    private boolean baitAvailable(ServerLevel level, BlockPos pos, CompanionPet kind) {
        if (w.triedChests.contains(pos) || !level.hasChunkAt(pos) || w.owner.batches().reserved(level, pos)) return false;
        Container chest = CompanionContainers.chestAt(level, pos);
        if (chest == null) return false;
        for (int slot = 0; slot < chest.getContainerSize(); slot++) {
            if (kind.accepts(chest.getItem(slot)) && CompanionContainers.takeable(chest, slot)) return true;
        }
        return false;
    }

    boolean takePetBait(ServerLevel level, BlockPos pos, CompanionPet kind) {
        if (!baitAvailable(level, pos, kind)) return false;
        Container chest = CompanionContainers.chestAt(level, pos);
        for (int slot = 0; slot < chest.getContainerSize(); slot++) {
            ItemStack stack = chest.getItem(slot);
            if (!kind.accepts(stack) || !CompanionContainers.takeable(chest, slot)) continue;
            ItemStack portion = stack.copyWithCount(Math.min(3, stack.getCount()));
            int requested = portion.getCount();
            w.owner.storeLoot(portion);
            int moved = requested - portion.getCount();
            if (moved == 0) continue;
            ItemStack shown = stack.copyWithCount(moved);
            stack.shrink(moved);
            chest.setItem(slot, stack.isEmpty() ? ItemStack.EMPTY : stack);
            chest.setChanged();
            w.owner.setChanged();
            w.openedChest = pos.immutable();
            w.animateChest(level, pos, 1);
            CompanionContainers.playOpen(level, pos);
            w.owner.animateAction(3, pos, shown);
            return true;
        }
        return false;
    }

    /**
     * "Put the stone sword in the chest" means one sword, not every sword he carries: for a named tool, weapon or
     * armour piece only the requested count goes in (game log 22.10 put away his own sword too). Resources move whole.
     * An order that names a container takes the count the player said, of anything.
     */
    private int storeQuota() {
        boolean counted = w.job == CompanionWork.Job.STORE && kind != null && w.requestedCount != CompanionWork.ALL_CARRIED;
        if (counted) return w.requestedCount - w.transferred;
        if (w.job != CompanionWork.Job.STORE || w.requestedItem.isBlank() || List.of("all", "logs", "stone", "iron", "resources", CompanionWork.SURPLUS).contains(w.requestedItem)) return Integer.MAX_VALUE;
        var id = ResourceLocation.tryParse(w.requestedItem);
        if (id == null || !BuiltInRegistries.ITEM.containsKey(id) || new ItemStack(BuiltInRegistries.ITEM.get(id)).getMaxStackSize() != 1) return Integer.MAX_VALUE;
        return Math.max(1, w.requestedCount) - w.transferred;
    }

    /**
     * The shield he keeps in his left hand, named by the order («убери щит в сундук»), goes into the bag for the store, and the hand
     * stays empty after it as after «сними щит». «Сложи всё» or the surplus leaves the worn shield on.
     */
    private void stowNamedShield() {
        ItemStack hand = w.owner.getOffhandItem();
        boolean named = w.sample != null || w.requestedItem.contains(":");
        if (!named || !hand.canPerformAction(net.neoforged.neoforge.common.ItemAbilities.SHIELD_BLOCK) || !eligible(hand)) return;
        if (w.owner.unequipForSupport("offhand").success()) w.owner.ownShieldOff = true;
    }

    private boolean eligible(ItemStack stack) {
        if (stack.isEmpty()) return false;
        if (w.sample != null) return w.sample.matches(stack);
        if (w.requestedItem.equals("all")) return true;
        if (w.requestedItem.equals("logs")) return stack.is(ItemTags.LOGS);
        if (w.requestedItem.equals("food")) return CompanionEating.safeFood(stack);
        if (w.requestedItem.equals("iron")) return stack.is(Items.IRON_INGOT) || stack.is(Items.RAW_IRON);
        if (w.requestedItem.equals("stone")) return stack.is(ItemTags.STONE_TOOL_MATERIALS) || stack.is(Items.STONE);
        if (!w.requestedItem.isBlank() && !w.requestedItem.equals("resources") && !w.requestedItem.equals(CompanionWork.SURPLUS)) return w.requestedItem.equals(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
        return resource(stack) && !(homeOnly && CompanionHaulHome.gear(stack));
    }

    private boolean hasChestItem() { return w.items.carriedItems().stream().anyMatch(stack -> stack.is(Items.CHEST)) || w.items.gridBlockIs("minecraft:chest"); }
}
