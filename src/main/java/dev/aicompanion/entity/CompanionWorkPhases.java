package dev.aicompanion.entity;

import net.minecraft.server.level.ServerLevel;

import java.util.EnumMap;

/** One handler per phase of the work: what the server tick does while the order stands at that stage. */
final class CompanionWorkPhases {
    interface PhaseHandler {
        void tick(CompanionWork work, ServerLevel level);
    }

    private static final EnumMap<CompanionWork.Phase, PhaseHandler> HANDLERS = handlers();

    private CompanionWorkPhases() { }

    static void tick(CompanionWork work, CompanionWork.Phase phase, ServerLevel level) {
        PhaseHandler handler = HANDLERS.get(phase);
        if (handler != null) handler.tick(work, level);
    }

    private static EnumMap<CompanionWork.Phase, PhaseHandler> handlers() {
        var map = new EnumMap<CompanionWork.Phase, PhaseHandler>(CompanionWork.Phase.class);
        map.put(CompanionWork.Phase.CRAFT, (w, level) -> w.crafting.craftRequested());
        map.put(CompanionWork.Phase.PICKAXE, (w, level) -> w.crafting.preparePickaxe());
        map.put(CompanionWork.Phase.MINE, (w, level) -> w.stoneMining.mine(level));
        map.put(CompanionWork.Phase.EXIT, (w, level) -> w.stoneMining.exitMine(level));
        map.put(CompanionWork.Phase.PACK, (w, level) -> w.handOver.packBench(level));
        map.put(CompanionWork.Phase.HAND, (w, level) -> w.handOver.handOver(level));
        map.put(CompanionWork.Phase.STORE, (w, level) -> w.chests.store(level));
        map.put(CompanionWork.Phase.SAMPLE_SEARCH, (w, level) -> w.sample.search(level));
        map.put(CompanionWork.Phase.SAMPLE_CONFIRM, (w, level) -> w.sample.waitForCraftAnswer(level));
        map.put(CompanionWork.Phase.SAMPLE_CRAFT, (w, level) -> w.sample.craft(level));
        map.put(CompanionWork.Phase.SORT, (w, level) -> w.sorting.step(level));
        map.put(CompanionWork.Phase.CLOSE, (w, level) -> w.chests.afterClose());
        map.put(CompanionWork.Phase.BUILD, (w, level) -> w.buildHouse(level));
        map.put(CompanionWork.Phase.FOUNDATION, (w, level) -> w.foundation.tick(level));
        map.put(CompanionWork.Phase.SHOVEL, (w, level) -> w.crafting.digStage(CompanionWork.Phase.SHOVEL));
        map.put(CompanionWork.Phase.DIGGING, (w, level) -> w.crafting.digStage(CompanionWork.Phase.DIGGING));
        map.put(CompanionWork.Phase.RETURN, (w, level) -> w.comeBack.tick(level));
        map.put(CompanionWork.Phase.FIGHT, (w, level) -> w.hunting.fightNearby(level));
        map.put(CompanionWork.Phase.CHASE, (w, level) -> w.hunting.hunt(level));
        map.put(CompanionWork.Phase.DROPS, (w, level) -> w.drops.tick(level));
        map.put(CompanionWork.Phase.WOOD_DONE, (w, level) -> w.finish(w.owner.didLastTaskSucceed(), w.owner.getLastTaskResult()));
        map.put(CompanionWork.Phase.FURNACE, (w, level) -> w.furnaces.prepareFurnace(level));
        map.put(CompanionWork.Phase.COOK, (w, level) -> w.furnaces.cook(level));
        map.put(CompanionWork.Phase.ORE_PICK, (w, level) -> CompanionWorkOre.prepareOrePickaxe(w));
        map.put(CompanionWork.Phase.ORE, (w, level) -> w.oreMining.mineOre(level));
        map.put(CompanionWork.Phase.IRON, (w, level) -> w.oreMining.ironStep(level));
        map.put(CompanionWork.Phase.EXPEDITION, (w, level) -> w.expedition.tick(level));
        map.put(CompanionWork.Phase.PEN, (w, level) -> w.pen.tick(level));
        map.put(CompanionWork.Phase.BREED, (w, level) -> w.breeding.tick(level));
        map.put(CompanionWork.Phase.SCOUT, (w, level) -> w.scouting.tick(level));
        map.put(CompanionWork.Phase.TRADE, (w, level) -> w.trading.tick(level));
        map.put(CompanionWork.Phase.FARM, (w, level) -> w.farming.tick(level));
        map.put(CompanionWork.Phase.SURVEY, (w, level) -> {
            String answer = w.survey.tick(w.owner);
            if (answer != null) w.finish(true, answer);
        });
        map.put(CompanionWork.Phase.COURSE, (w, level) -> { CompanionLootRubble.leads(w.owner, level); w.course.tick(level); });
        map.put(CompanionWork.Phase.GUIDE, (w, level) -> w.guide.tick(level));
        map.put(CompanionWork.Phase.CAVE_EXIT, (w, level) -> w.caveExit.tick(level));
        map.put(CompanionWork.Phase.ROW, (w, level) -> w.rowing.tick(level));
        map.put(CompanionWork.Phase.WATER, (w, level) -> w.owner.waterFill.orderTick(level));
        map.put(CompanionWork.Phase.OBSIDIAN, (w, level) -> w.obsidian.tick(level));
        map.put(CompanionWork.Phase.BLOCK, (w, level) -> w.picking.tick(level));
        map.put(CompanionWork.Phase.BREAK, (w, level) -> w.breakBlock.tick(level));
        map.put(CompanionWork.Phase.PORTAL, (w, level) -> {
            if (w.endPortal.active()) w.endPortal.tick(level);
            else w.portal.tick(level);
        });
        map.put(CompanionWork.Phase.COBBLE, (w, level) -> w.cobbleGen.tick(level));
        map.put(CompanionWork.Phase.GOLEM, (w, level) -> w.golem.tick(level));
        map.put(CompanionWork.Phase.PICKUP, (w, level) -> CompanionPickUp.tick(w, level));
        map.put(CompanionWork.Phase.PLACE, (w, level) -> CompanionWorkWay.walkToPlace(w, level));
        map.put(CompanionWork.Phase.GRIND, (w, level) -> w.grinding.tick(level));
        map.put(CompanionWork.Phase.SMITH, (w, level) -> w.smithing.tick(level));
        map.put(CompanionWork.Phase.BREW, (w, level) -> w.brewing.tick(level));
        map.put(CompanionWork.Phase.COMPOST, (w, level) -> w.composting.tick(level));
        map.put(CompanionWork.Phase.CHORE, (w, level) -> w.chores.tick(level));
        map.put(CompanionWork.Phase.ERRAND, (w, level) -> w.owner.errand.step(level));
        map.put(CompanionWork.Phase.PET, (w, level) -> w.activePet.tick(level));
        map.put(CompanionWork.Phase.HORSE, (w, level) -> w.owner.horse.tick(level));
        map.put(CompanionWork.Phase.SLEEP, (w, level) -> w.owner.sleep.approach(level));
        map.put(CompanionWork.Phase.WOOD, (w, level) -> { });
        for (CompanionWork.Phase phase : CompanionWork.Phase.values())
            if (!map.containsKey(phase)) throw new IllegalStateException("No work handler for " + phase);
        return map;
    }
}
