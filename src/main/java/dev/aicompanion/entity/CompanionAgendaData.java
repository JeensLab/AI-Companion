package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionAgenda.State;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Long goals of each player, saved with the world rather than with the companion: a goal outlives his death (he comes back
 * with a new UUID), an unloaded chunk and a trip to another dimension. Only the outcome is kept, never a route or a step
 * number: the next step is always chosen again from the facts. Every change calls {@link #setDirty()}.
 */
public final class CompanionAgendaData extends SavedData {
    private static final Factory<CompanionAgendaData> FACTORY = new Factory<>(CompanionAgendaData::new, CompanionAgendaData::load, null);
    static final int SCHEMA = 1, MAX_RESULTS = 24, MAX_OWNERS = 64;

    /** One goal; the fields below {@code results} live only while the server runs. */
    public static final class Goal {
        final UUID id;
        final String playbook;
        final int tier;
        State state = State.ACTIVE;
        String reason = "";
        boolean fallback;
        int deaths;
        UUID companion;
        String announced = "";
        /** The lines that announced a step, already said (CompanionAgendaSaid.once). */
        final Set<String> heard = new LinkedHashSet<>();
        /** What he has said of the blazes over him (CompanionAgendaTogether), as bits. Not saved: after a reload it is said again. */
        int blazesSaid;
        int done;
        /** Where the companion died with things on him, until the one try to fetch them is made (CompanionAgendaBelongings.recover); null otherwise. */
        BlockPos deathPlace;
        ResourceKey<Level> deathDimension;
        long workTicks;
        final Map<String, int[]> counters = new LinkedHashMap<>();
        final List<CompoundTag> results = new ArrayList<>();
        int safeTicks;
        /** Time spent paused by danger since the last foe fell, so a fight that never ends stops the goal and asks for help. */
        int pausedTicks;
        /** The goal stands for a danger that did not pass within the minute: only this stop ends by itself (CompanionAgendaDanger). */
        boolean dangerStop;
        /** Until this game time the next danger stop is silent, and whether the last one was. Not saved: after a reload it is said again. */
        long dangerQuietUntil;
        boolean dangerSilent;
        /** He has asked for help in this stop, and the danger stops in a row with no milestone met since (at {@code done}). Not saved. */
        boolean dangerAsked;
        int dangerStops, dangerStopsDone;
        /** Foes he was seen fighting of late: entity id to the game time he was last on it. Not saved: a reload ends the pause. */
        final Map<Integer, Long> foes = new HashMap<>();
        /** Time the goal has waited without a step, and whether the player was already told: a goal that waits in silence looks dead. */
        long idleTicks;
        boolean idleSaid;
        /** The top-up of supplies for the mine failed (no game to hunt): the next mine step goes down with what he has, once. */
        boolean mineAsIs;
        /** The top-up for food found no game while diamonds are already in the bag: they go to the player and the goal ends with them. Not saved: a reload hunts once more. */
        boolean handOverShort;
        /** Diamonds the player has from this goal, by the confirmed throws of the hand-over and by his own hand out of the bag, and the work of the last throw counted (it counts once). */
        int handed;
        long lastThrow = -1;
        /** The player took diamonds out of the bag, or put some back, since the hand-over was planned: it is planned anew. Not saved: neither is a hand-over under way. */
        boolean bagTouched;
        /**
         * The game time the first try to hand the diamonds over began (or the walk to the home chest, once it was the way), -1 before it; and the time the
         * hand-over has used since: the seconds the goal was active with the player in his world (CompanionAgendaDiamonds.tickClock). A «стоп», a goal held
         * or paused for danger, a player away or offline use none of it. Not saved: a reload gives the hand-over its time again, the bag is whole either way.
         */
        long handOverSince = -1, handOverSpent;
        int storing;
        /** The iron is out of the ore search's reach (too far down, or none seen): the next step digs down, then the search looks again. Not saved: a reload finds out again. */
        boolean descendForOre;
        /** The last step of a trip for iron opened cells of the mine: only such a trip bars the next one. Not saved, as the stages put aside. */
        boolean ironDug;
        /** The goal has gone out once for the iron of a shield, finished or not: it does not go again, and a reload does not give it back. */
        boolean shieldTrek;
        /** The last go to the chests of the home for food: the ready food he had then, and when he may go again with no more (CompanionAgendaFood). Not saved. */
        int chestFoodHad;
        long chestFoodAfter;
        /** The step wanted wood, room for a bench or a furnace, or iron in sight, and he is under the ground, where there is none: the next step is the way up his stairs, then the step again. Not saved: a reload finds out again. */
        boolean ascendForWood;
        /** He is on his way up for food, and not up yet: his own new steps are no mine to dig on in hungry, after a stop or a reload either (CompanionAgendaWaits). */
        boolean foodClimb;
        /** The ways up made for food since he last stood on the surface with enough of it. Not saved: a reload counts anew. */
        int foodClimbs;
        /** Waits for food that a hurt goal has made, and the game time they last to. Not saved: a reload tries the step again. */
        int hungryWaits;
        long waitUntil;
        /** The wait for the morning for gravel (CompanionAgendaWaits.stillDusk). Not saved. */
        CompanionAgendaWaits.Dusk dusk;
        /** What the two of them have made together, by the keys of the milestones, and how far the goal has set out ({@link CompanionAgendaTogether}). */
        final Set<String> reached = new LinkedHashSet<>();
        /** The bow waits for what it lacks and the rest goes on without it. */
        boolean bowPutOff;
        /** The string and wood he carried, and whether a spider was about, when the bow was last put off. Not saved: a reload tries again. */
        int bowStock;
        boolean bowPrey;
        /** The line last said of the bow or of the arrows short. Not saved: a reload says it again. */
        String bowLine = "";
        /** Where the bow put off or short of arrows has had its one more try (CompanionAgendaTogether.bowOnceMore). Not saved: a reload tries again. */
        final Set<String> bowTried = new LinkedHashSet<>();
        /** The last line of the waiting together; he hunts for the eyes again from this game time. Not saved: a reload tries again. */
        String said = "";
        long restUntil;

        /** Stages put aside for want of something, by key (CompanionAgendaDetour). Not saved: a reload tries each anew. */
        final Map<String, CompanionAgendaDetour.Aside> aside = new LinkedHashMap<>();

        Goal(UUID id, String playbook, int tier) { this.id = id; this.playbook = playbook; this.tier = tier; }

        public UUID id() { return id; }
        public String playbook() { return playbook; }
        public int tier() { return tier; }
        public State state() { return state; }
        public String reason() { return reason; }
        public boolean fallback() { return fallback; }
        public boolean shieldTrek() { return shieldTrek; }
        public int deaths() { return deaths; }
        public BlockPos deathPlace() { return deathPlace; }
        public int resultCount() { return results.size(); }
        /** {attempts, failures in a row} of the milestone. */
        public int[] counter(String key) { return counters.computeIfAbsent(key, unused -> new int[2]); }
        public CompanionPlaybooks.Playbook book() { return CompanionPlaybooks.of(playbook, tier, handed).reached(reached); }
        /** The goal by what is really made: diamond gear that fell back to iron is not called diamond. */
        String title() { return fallback && playbook.equals("gear_up") ? "железное снаряжение вместо алмазного, алмазы добыть не вышло" : book().title(); }

        void thrown(CompanionActionResult result) {
            long work = result.evidence().workId();
            if (work == lastThrow) return;
            lastThrow = work; handed += result.evidence().count();
        }

        boolean handedOver() { return results.stream().anyMatch(result -> CompanionAgenda.HAND_OVER.equals(result.getString("Milestone"))); }

        /** Tests move the clock of the hand-over on instead of waiting for it. */
        public void spendHandOverTime(long ticks) { handOverSpent += ticks; }

        /** Tests give up the diamonds at once instead of two empty searches. */
        public void settleForIron() { fallback = true; }

        /** Tests leave a step's report on the goal, with a wait for food or without one, instead of working for it. */
        public void leaveReason(String why, long waitTo) { reason = why; waitUntil = waitTo; }

        /** How the diamonds reached the player (CompanionAgendaDiamonds.HAND, CHEST, MEETING); a record from before the other two ways is a hand-over. */
        public String delivery() {
            return results.stream().filter(result -> CompanionAgenda.HAND_OVER.equals(result.getString("Milestone"))).map(result -> result.getString("Way"))
                    .findFirst().map(way -> way.isEmpty() ? CompanionAgendaDiamonds.HAND : way).orElse("");
        }

        void record(String milestone, long workId, long tick, UUID companion) { record(milestone, workId, tick, companion, ""); }

        void record(String milestone, long workId, long tick, UUID companion, String way) {
            CompoundTag result = new CompoundTag();
            result.putString("Milestone", milestone); result.putLong("WorkId", workId); result.putLong("Tick", tick);
            if (!way.isEmpty()) result.putString("Way", way);
            if (companion != null) result.putUUID("Companion", companion);
            results.add(result);
            while (results.size() > MAX_RESULTS) results.removeFirst();
        }

        /** The mark counts only while the goal stands: cancelled, resumed, held or done since, it is nothing. */
        boolean stoppedByDanger() { return state == State.BLOCKED && dangerStop; }

        /** Tests end the minute's rest after a step that did not come off instead of waiting it out. */
        public void restOver() { restUntil = 0; }

        /** Tests end the silence after a spoken danger stop instead of waiting it out. */
        public void quietOver() { dangerQuietUntil = 0; }

        /** Tests count danger stops already made with no milestone met since, instead of making them. */
        public void stoppedBefore(int times) { dangerStops = times; dangerStopsDone = done; }

        CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putInt("Schema", SCHEMA); tag.putUUID("Id", id); tag.putString("Playbook", playbook); tag.putInt("Tier", tier);
            tag.putString("State", state.name()); tag.putString("Reason", reason); tag.putBoolean("Fallback", fallback);
            if (stoppedByDanger()) tag.putBoolean("DangerStop", true);
            tag.putInt("Deaths", deaths); if (companion != null) tag.putUUID("Companion", companion);
            tag.putString("Announced", announced); tag.putInt("Done", done); tag.putLong("WorkTicks", workTicks);
            if (deathPlace != null && deathDimension != null) {
                tag.putLong("DeathPos", deathPlace.asLong()); tag.putString("DeathDim", deathDimension.location().toString());
            }
            ListTag counterList = new ListTag();
            counters.forEach((key, value) -> {
                CompoundTag counter = new CompoundTag();
                counter.putString("Key", key); counter.putInt("Attempts", value[0]); counter.putInt("Failures", value[1]);
                counterList.add(counter);
            });
            tag.put("Counters", counterList);
            if (shieldTrek) tag.putBoolean("ShieldTrek", true);
            if (handed > 0) { tag.putInt("Handed", handed); tag.putLong("LastThrow", lastThrow); }
            if (bowPutOff) tag.putBoolean("BowPutOff", true);
            if (foodClimb) tag.putBoolean("FoodClimb", true);
            ListTag resultList = new ListTag();
            results.forEach(result -> resultList.add(result.copy()));
            tag.put("Results", resultList);
            ListTag reachedList = new ListTag();
            reached.forEach(key -> reachedList.add(StringTag.valueOf(key)));
            tag.put("Reached", reachedList);
            ListTag heardList = new ListTag();
            heard.forEach(line -> heardList.add(StringTag.valueOf(line)));
            tag.put("Heard", heardList);
            return tag;
        }

        /** Null for a record this version cannot run safely: an unknown schema, goal or state. */
        static Goal load(CompoundTag tag) {
            if (tag.getInt("Schema") != SCHEMA || !tag.hasUUID("Id") || !tag.contains("State", Tag.TAG_STRING)) return null;
            int tier = tag.getInt("Tier");
            var book = CompanionPlaybooks.of(tag.getString("Playbook"), tier);
            if (book == null || book.tier() != tier) return null;
            Goal goal = new Goal(tag.getUUID("Id"), book.id(), tier);
            try { goal.state = State.valueOf(tag.getString("State")); } catch (IllegalArgumentException unknown) { return null; }
            // The request that interrupted it and the fight that paused it ended with the world; the facts decide from here.
            if (goal.state == State.INTERRUPTED || goal.state == State.PAUSED_DANGER) goal.state = State.ACTIVE;
            goal.reason = tag.getString("Reason"); goal.fallback = tag.getBoolean("Fallback");
            goal.dangerStop = goal.state == State.BLOCKED && tag.getBoolean("DangerStop");
            // Stopped by a version that could not go on together: the first look finds what to wait for.
            if (goal.state == State.BLOCKED && goal.reason.startsWith("дальше пока не умею")) { goal.state = State.ACTIVE; goal.reason = ""; }
            for (Tag key : tag.getList("Reached", Tag.TAG_STRING))
                if (book.milestone(key.getAsString()) != null || CompanionAgendaTogether.SET_OUT.equals(key.getAsString())
                        || CompanionAgendaTogether.BOW_AGAIN.equals(key.getAsString()) || CompanionAgendaTogether.TWELVE.equals(key.getAsString()) || CompanionAgendaTogether.SHIELD_TRIED.equals(key.getAsString()) || CompanionAgendaDanger.RODS_SAID.equals(key.getAsString()) || CompanionAgendaSaid.STOCKED.equals(key.getAsString()) || CompanionMilestones.frames(key.getAsString()) > 0) goal.reached.add(key.getAsString());
            for (Tag line : tag.getList("Heard", Tag.TAG_STRING)) goal.heard.add(line.getAsString());
            goal.deaths = Math.max(0, Math.min(CompanionAgenda.MAX_DEATHS + 1, tag.getInt("Deaths")));
            goal.companion = tag.hasUUID("Companion") ? tag.getUUID("Companion") : null;
            goal.announced = tag.getString("Announced"); goal.done = Math.max(0, tag.getInt("Done"));
            goal.workTicks = Math.max(0, tag.getLong("WorkTicks"));
            goal.shieldTrek = tag.getBoolean("ShieldTrek");
            if (tag.contains("Handed", Tag.TAG_INT)) { goal.handed = Math.max(0, tag.getInt("Handed")); goal.lastThrow = tag.getLong("LastThrow"); }
            goal.bowPutOff = tag.getBoolean("BowPutOff");
            goal.foodClimb = tag.getBoolean("FoodClimb");
            ResourceLocation deathDimension = tag.contains("DeathPos", Tag.TAG_LONG) && tag.contains("DeathDim", Tag.TAG_STRING) ? ResourceLocation.tryParse(tag.getString("DeathDim")) : null;
            if (deathDimension != null) {
                goal.deathPlace = BlockPos.of(tag.getLong("DeathPos")); goal.deathDimension = ResourceKey.create(Registries.DIMENSION, deathDimension);
            }
            ListTag counterList = tag.getList("Counters", Tag.TAG_COMPOUND);
            for (int i = 0; i < counterList.size(); i++) {
                CompoundTag counter = counterList.getCompound(i);
                String key = counter.getString("Key");
                boolean steps = CompanionAgenda.MINE_STEPS.equals(key) || CompanionAgenda.MINE_IRON.equals(key) || CompanionLavaTrip.STEP.equals(key);
                if (book.milestone(key) == null && !CompanionAgenda.HAND_OVER.equals(key) && !CompanionAgenda.STORE_HOME.equals(key)
                        && !CompanionLavaTrip.PORTAL_ABOVE.equals(key) && !steps) continue;
                goal.counters.put(key, new int[]{Math.max(0, Math.min(steps ? CompanionAgenda.MAX_MINE_STEPS : CompanionAgenda.MAX_ATTEMPTS, counter.getInt("Attempts"))),
                        Math.max(0, Math.min(CompanionAgenda.MAX_FAILURES, counter.getInt("Failures")))});
            }
            ListTag resultList = tag.getList("Results", Tag.TAG_COMPOUND);
            for (int i = Math.max(0, resultList.size() - MAX_RESULTS); i < resultList.size(); i++) goal.results.add(resultList.getCompound(i).copy());
            return goal;
        }
    }

    private final Map<UUID, Goal> active = new LinkedHashMap<>();
    private final Map<UUID, Goal> deferred = new LinkedHashMap<>();

    /** Owners whose long goal under way, or else the one put aside, is the dragon's; for the client's thread: republished at every change and load, gone with the world. */
    static final Set<UUID> DRAGON = ConcurrentHashMap.newKeySet();

    CompanionAgendaData() { DRAGON.clear(); }

    public static void forgetPublished() { DRAGON.clear(); }

    @Override public void setDirty(boolean dirty) {
        super.setDirty(dirty);
        if (dirty) publish();
    }

    private void publish() {
        Set<UUID> owners = new LinkedHashSet<>(active.keySet()), dragon = new LinkedHashSet<>();
        owners.addAll(deferred.keySet());
        for (UUID owner : owners) {
            Goal goal = active.get(owner);
            if (goal == null || !goal.state.outstanding()) goal = deferred.get(owner);
            if (goal != null && goal.state.outstanding() && "defeat_ender_dragon".equals(goal.playbook)) dragon.add(owner);
        }
        DRAGON.retainAll(dragon);
        DRAGON.addAll(dragon);
    }

    public static CompanionAgendaData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, "aicompanion_agenda");
    }

    public Goal active(UUID owner) { return owner == null ? null : active.get(owner); }
    public Goal deferred(UUID owner) { return owner == null ? null : deferred.get(owner); }
    Set<UUID> owners() { return Set.copyOf(active.keySet()); }

    void setActive(UUID owner, Goal goal) {
        if (goal == null) active.remove(owner); else active.put(owner, goal);
        trim(active);
        setDirty();
    }

    void setDeferred(UUID owner, Goal goal) {
        if (goal == null) deferred.remove(owner); else deferred.put(owner, goal);
        trim(deferred);
        setDirty();
    }

    void handOver(UUID from, UUID to) { CompanionOtherAccount.move(active, from, to); CompanionOtherAccount.move(deferred, from, to); setDirty(); }

    /** A damaged or hand-edited file must not grow without bound: the oldest owners go first. */
    private static void trim(Map<UUID, Goal> goals) {
        while (goals.size() > MAX_OWNERS) goals.remove(goals.keySet().iterator().next());
    }

    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putInt("Schema", SCHEMA);
        tag.put("Active", saveAll(active));
        tag.put("Deferred", saveAll(deferred));
        return tag;
    }

    private static ListTag saveAll(Map<UUID, Goal> goals) {
        ListTag list = new ListTag();
        goals.forEach((owner, goal) -> {
            CompoundTag entry = goal.save();
            entry.putUUID("Owner", owner);
            list.add(entry);
        });
        return list;
    }

    public static CompanionAgendaData load(CompoundTag tag, HolderLookup.Provider registries) {
        CompanionAgendaData data = new CompanionAgendaData();
        if (tag.getInt("Schema") != SCHEMA) return data;
        loadAll(tag.getList("Active", Tag.TAG_COMPOUND), data.active);
        loadAll(tag.getList("Deferred", Tag.TAG_COMPOUND), data.deferred);
        data.publish();
        return data;
    }

    private static void loadAll(ListTag list, Map<UUID, Goal> into) {
        for (int i = Math.max(0, list.size() - MAX_OWNERS); i < list.size(); i++) {
            CompoundTag entry = list.getCompound(i);
            Goal goal = entry.hasUUID("Owner") ? Goal.load(entry) : null;
            if (goal == null) { AICompanionMod.LOGGER.warn("Skipped a long goal this version cannot read safely."); continue; }
            into.put(entry.getUUID("Owner"), goal);
        }
    }
}
