package dev.aicompanion.entity;

import dev.aicompanion.CompanionDiagnostics;
import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.entity.CompanionAgendaData.Goal;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.properties.ChestType;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * A trip to the mine as a long goal (task 103, spec 1, 8–11): «сходи в шахту» for any ore, and the trip an order for ore he does not see turns into.
 * Its one milestone is the mine step for the ore ({@link CompanionMilestones#trip}); the trip is over when that step goes home ({@link
 * CompanionExpeditionTrip}), when a game day has passed since it began, or when the player calls him home; then every ore he carries is
 * handed over the way the diamonds are ({@link CompanionAgendaDiamonds}) and the goal ends with what the trip brought and why it ended.
 */
final class CompanionAgendaTrip {
    static final String ANY_ID = "mine_trip", PREFIX = "mine:";
    static final int NORM_DEFAULT = 8, NORM_ANY = 64, NORM_MAX = 64;
    /** The climb out of the mine when the trip brought nothing to hand over. */
    static final String UP = "trip:up";
    private static final String WHY = "Why", SINCE = "Since", GAINS = "Gains", BROUGHT = "Brought";
    /** What the bag gets from the home chests before a trip, below which he takes more (the mine step's own stock is the rest of the kit). */
    private static final int TORCHES = 64, STONE_PICKAXES = 2, FOOD = 4, IRON_PICKAXE_INGOTS = 3;

    private CompanionAgendaTrip() { }

    static boolean trip(String playbook) { return ANY_ID.equals(playbook) || playbook.startsWith(PREFIX); }

    /** A goal whose ore goes to the player at its end: the diamond goal and the trips. */
    static boolean mine(String playbook) { return "find_diamonds".equals(playbook) || trip(playbook); }

    static String id(CompanionOre.Kind kind) { return PREFIX + kind.key(); }

    /** The ore a trip is for; null for any ore or an id that is no trip. Emeralds and quartz have no floor of the mine. */
    static CompanionOre.Kind kind(String playbook) {
        if (!playbook.startsWith(PREFIX)) return null;
        CompanionOre.Kind kind = CompanionOre.Kind.of(playbook.substring(PREFIX.length()));
        return kind == CompanionOre.Kind.EMERALD || kind == CompanionOre.Kind.QUARTZ ? null : kind;
    }

    /** The playbook of a trip for one ore, {@code tier} its norm (none said: 8); null for any id that is no such trip. */
    static CompanionPlaybooks.Playbook playbook(String id, int tier) {
        CompanionOre.Kind kind = kind(id);
        if (kind == null) return null;
        int norm = tier < 1 ? NORM_DEFAULT : Math.min(tier, NORM_MAX);
        return new CompanionPlaybooks.Playbook(id(kind), norm, "поход в шахту за " + instrumental(kind), List.of(CompanionMilestones.trip(kind, norm)));
    }

    /** «за железом»: the ore after «за». */
    static String instrumental(CompanionOre.Kind kind) {
        return switch (kind) {
            case COAL -> "углём";
            case IRON -> "железом";
            case COPPER -> "медью";
            case LAPIS -> "лазуритом";
            case GOLD -> "золотом";
            case REDSTONE -> "редстоуном";
            case DIAMOND -> "алмазами";
            case EMERALD -> "изумрудами";
            case QUARTZ -> "кварцем";
        };
    }

    /** The goal is taken, or comes back after it was held or put aside: the trip's day starts now. */
    static void begin(Goal goal, CompanionEntity c) { if (trip(goal.playbook())) goal.trip.putLong(SINCE, c.level().getGameTime()); }

    /** What he says when he takes it (spec 11): he goes alone, wherever the player is. */
    static String accepted(Goal goal) {
        CompanionOre.Kind kind = kind(goal.playbook());
        return "Пошёл в шахту за " + (kind == null ? "рудой" : instrumental(kind)) + ".";
    }

    static boolean ended(Goal goal) { return goal.trip.contains(WHY); }

    /** The trip is over: why, and the ore he carries now, which is what goes to the player (what he had before the trip too). */
    static void end(CompanionAgendaData data, Goal goal, CompanionEntity c, String why) {
        goal.trip.putString(WHY, why);
        CompoundTag gains = new CompoundTag();
        for (CompanionOre.Kind kind : CompanionOre.Kind.values()) {
            int carried = CompanionFacts.of(c).carried(kind.drop);
            if (carried > 0) gains.putInt(kind.key(), carried);
        }
        goal.trip.put(GAINS, gains);
        data.setDirty();
        CompanionDiagnostics.event(c.diagnosticTrace(), "trip_ended", "goal", goal.playbook(), "why", why, "gains", gains.toString());
    }

    /** The ore a trip hands over, the ordered first: every ore of the bag, whatever floor it came from. */
    static List<Item> ores(Goal goal) {
        List<Item> items = new ArrayList<>();
        CompanionOre.Kind ordered = kind(goal.playbook());
        if (ordered != null) items.add(ordered.drop);
        for (CompanionOre.Kind kind : CompanionOre.Kind.values()) if (kind != ordered) items.add(kind.drop);
        return items;
    }

    /**
     * The player said «домой» or «стоп» while the trip is down in the mine: the trip is over, he climbs and hands over (spec 9, 11). True when it was
     * such a trip; the step under way is cancelled by the order itself.
     */
    static boolean calledHome(MinecraftServer server, UUID owner, CompanionEntity c, String why) {
        Goal goal = CompanionAgenda.goal(server, owner);
        // A held or blocked trip is not under way: «домой» is then the ordinary walk home.
        if (goal == null || !trip(goal.playbook()) || !goal.state().suppressesDeeds() || ended(goal) || !CompanionFacts.of(c).belowMine()) return false;
        end(CompanionAgendaData.get(server), goal, c, why);
        return true;
    }

    /**
     * The trip's mine step is over: the ore blocks it broke count to the norm, and when it went home, or the steps together broke the norm, the trip
     * is over. True when the step was the trip's own climb, which counts for nothing.
     */
    static boolean stepEnded(CompanionAgendaData data, Goal goal, CompanionEntity c, String milestone, long workId) {
        if (!trip(goal.playbook())) return false;
        if (UP.equals(milestone)) return true;
        if (ended(goal) || goal.book().milestone(milestone) == null) return false;
        goal.trip.putInt(BROUGHT, goal.trip.getInt(BROUGHT) + c.work.expedition.trip.broke(workId, kind(goal.playbook())));
        data.setDirty();
        String why = c.work.expedition.trip.endedHome(workId);
        if (why == null && goal.trip.getInt(BROUGHT) >= goal.book().tier()) why = "набрал, сколько нужно.";
        if (why == null) return false;
        end(data, goal, c, why);
        return true;
    }

    /**
     * The boundary of a trip's steps once it is over (or its day is): the ore goes to the player; with none, he climbs out of the mine and the goal ends.
     * False while the trip goes on: the milestone's mine step is the next one.
     */
    static boolean reconcile(MinecraftServer server, CompanionAgendaData data, UUID owner, Goal goal, CompanionEntity c, CompanionFacts facts) {
        if (!trip(goal.playbook())) return false;
        if (!ended(goal) && goal.trip.contains(SINCE) && c.level().getGameTime() - goal.trip.getLong(SINCE) >= CompanionShaftPlan.FLOOR_TICKS)
            end(data, goal, c, CompanionExpeditionTrip.DAY);
        if (!ended(goal)) return false;
        if (CompanionAgendaDiamonds.dueCount(goal, c) > 0) { CompanionAgendaDiamonds.handOver(server, data, owner, goal, c); return true; }
        if (facts.belowMine() && goal.counter(UP)[0] == 0) {
            goal.counter(UP)[0]++;
            data.setDirty();
            CompanionAgenda.start(server, owner, goal, c, UP, null, List.of(new PlannedAction("dig_for_diamonds", 0, 1, CompanionExpedition.SURFACE)));
            return true;
        }
        CompanionAgenda.complete(data, owner, goal, c);
        return true;
    }

    /**
     * The end of a trip, said: the ore he gave away and how (all the ore of the bag, what he had before the trip too, so it is not called the trip's
     * own), why the trip ended.
     */
    static String done(Goal goal) {
        Map<CompanionOre.Kind, Integer> gains = new EnumMap<>(CompanionOre.Kind.class);
        CompoundTag saved = goal.trip.getCompound(GAINS);
        for (CompanionOre.Kind kind : CompanionOre.Kind.values()) gains.put(kind, saved.getInt(kind.key()));
        String way = goal.delivery();
        String prefix = CompanionAgendaDiamonds.HAND.equals(way) ? "Отдал тебе: " : CompanionAgendaDiamonds.CHEST.equals(way) ? "Положил в сундук дома: " : "Держу для тебя: ";
        return CompanionExpeditionTrip.gains(gains, kind(goal.playbook()), prefix) + " Ушёл из шахты: " + goal.trip.getString(WHY);
    }

    /**
     * Before the mine step of a trip, on the surface (spec 7, 8): from the chests of the home what the bag lacks of torches, stone pickaxes and food, and
     * for an ore the stone pickaxe does not break an iron pickaxe — taken from there, or made of ingots of the bag and those chests. With no iron for it
     * he goes with the pickaxe he has (the chain for iron is task 105). The rest of the kit is the milestone's own.
     */
    static List<PlannedAction> kit(Goal goal, CompanionEntity c, CompanionFacts facts, List<PlannedAction> plan) {
        if (!trip(goal.playbook())) return plan;
        // Each mine step goes for what the trip still lacks of its norm, not for the whole of it again.
        int lack = Math.max(1, goal.book().tier() - goal.trip.getInt(BROUGHT));
        plan = plan.stream().map(step -> "dig_for_diamonds".equals(step.type()) ? new PlannedAction(step.type(), 0, lack, step.item(), step.slot()) : step).toList();
        if (facts.belowMine() || !(c.level() instanceof ServerLevel level)) return plan;
        var home = c.places.home();
        Map<Item, Integer> chests = home == null ? Map.of() : homeChests(level, home.pos());
        List<PlannedAction> kit = new ArrayList<>();
        take(kit, chests, Items.TORCH, TORCHES - facts.carried(Items.TORCH));
        take(kit, chests, Items.STONE_PICKAXE, STONE_PICKAXES - facts.carried(Items.STONE_PICKAXE));
        int food = 0;
        for (var entry : chests.entrySet()) if (CompanionEating.safeFood(new ItemStack(entry.getKey()))) food += entry.getValue();
        int hungry = FOOD - facts.carried(item -> CompanionEating.safeFood(new ItemStack(item)));
        if (hungry > 0 && food > 0) kit.add(new PlannedAction("take_items", 0, Math.min(hungry, food), "food", "auto", CompanionChests.HOME));
        CompanionOre.Kind kind = kind(goal.playbook());
        if (kind != null && kind.pickaxe == Items.IRON_PICKAXE && facts.carried(Items.IRON_PICKAXE) == 0) {
            int ingots = facts.carried(Items.IRON_INGOT), stored = chests.getOrDefault(Items.IRON_INGOT, 0);
            if (chests.getOrDefault(Items.IRON_PICKAXE, 0) > 0) take(kit, chests, Items.IRON_PICKAXE, 1);
            else if (ingots + stored >= IRON_PICKAXE_INGOTS) {
                take(kit, chests, Items.IRON_INGOT, IRON_PICKAXE_INGOTS - ingots);
                kit.add(new PlannedAction("obtain_item", 0, 1, "minecraft:iron_pickaxe"));
            }
        }
        if (kit.isEmpty()) return plan;
        kit.addAll(plan);
        return kit;
    }

    private static void take(List<PlannedAction> kit, Map<Item, Integer> chests, Item item, int lack) {
        int there = chests.getOrDefault(item, 0);
        if (lack > 0 && there > 0) kit.add(new PlannedAction("take_items", 0, Math.min(lack, there), BuiltInRegistries.ITEM.getKey(item).toString(), "auto", CompanionChests.HOME));
    }

    /** What the chests of the home hold, by item: the chests a take order of the home may open; a double chest once, not once for each half. */
    static Map<Item, Integer> homeChests(ServerLevel level, BlockPos home) {
        Map<Item, Integer> held = new java.util.HashMap<>();
        java.util.Set<BlockPos> seen = new java.util.HashSet<>();
        for (BlockPos pos : CompanionContainers.blockEntitiesNear(level, home, CompanionHomeTrip.HOME_RADIUS)) {
            seen.add(pos);
            var state = level.getBlockState(pos);
            if (state.hasProperty(ChestBlock.TYPE) && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE && seen.contains(pos.relative(ChestBlock.getConnectedDirection(state)))) continue;
            Container chest = CompanionContainers.chestAt(level, pos);
            if (chest == null) continue;
            for (int slot = 0; slot < chest.getContainerSize(); slot++) {
                ItemStack stack = chest.getItem(slot);
                if (!stack.isEmpty()) held.merge(stack.getItem(), stack.getCount(), Integer::sum);
            }
        }
        return held;
    }

    /** A goal's step needs iron no ore search sees (gear_up, prepare_nether): a trip down for it, the kit of a trip included, then the step again. */
    static List<PlannedAction> ironTrip(CompanionFacts facts) {
        return CompanionMilestones.trip(CompanionOre.Kind.IRON, NORM_DEFAULT * 2).method(facts, false, List.of()).stream()
                .map(step -> new PlannedAction(step.type(), 0, step.count(), step.item(), step.slot())).toList();
    }
}
