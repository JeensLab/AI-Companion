package dev.aicompanion.entity;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.tags.ItemTags;
import java.util.HashMap;
import java.util.Map;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
/** Harvested items are normal world entities. Transfer to the bag requires physical proximity. */
public final class CompanionLoot {
    private static final String HARVESTER = "aicompanion:harvester";
    static boolean harvestedBy(ItemEntity item, CompanionEntity owner) { return item.getPersistentData().hasUUID(HARVESTER) && item.getPersistentData().getUUID(HARVESTER).equals(owner.getUUID()); }
    /** On a drop he gave up for good: not his pickup again (saved with the entity, so a reload does not restart it), only taken on contact. */
    private static final String GIVEN_UP = "aicompanion:given_up";
    final CompanionLootPatience patience = new CompanionLootPatience();
    /** How near a hostile he is fighting must be for the pickup to wait, and how near any hostile in sight is on him. */
    private static final double FOE_NEAR = 7, CONTACT = 3;
    /** How near a creeper in sight must be for the pickup to wait, whether or not he fights it: the drop may lie beside it. */
    static final double CREEPER_NEAR = 7;
    private final CompanionEntity owner;
    private final Set<UUID> pending = new HashSet<>();
    private final Set<UUID> unreachable = new HashSet<>();
    private final Map<UUID, Long> born = new HashMap<>();
    private ItemEntity target;
    private final Map<UUID, Integer> stairLanding = new HashMap<>();
    private Path path;
    private Vec3 pickupPoint;
    private long lastProgress;
    private double bestDistance;
    private int collectedLogs;
    private int collectedStone;
    private int collectedSoil;
    /** Marked belongings of a death taken up: the proof a walk back actually fetched them. */
    private int belongingsTaken;
    int belongingsTaken() { return belongingsTaken; }
    /** How many of each stack this companion itself moved into the bag: the ledger of a death walk, by entity. */
    private final Map<UUID, Integer> takenByMe = new HashMap<>();
    int takenByMe(UUID id) { return takenByMe.getOrDefault(id, 0); }
    private final int[] collectedLoose = new int[CompanionGround.values().length];
    private long rescanUntil;
    private boolean collecting;
    private long lastScan = Long.MIN_VALUE;
    private final Map<UUID, Integer> attempts = new HashMap<>();
    private final Map<UUID, Long> retryAt = new HashMap<>();
    private long nextRoute;
    private Vec3 routedItem;
    /** Where the drop lay when the chase for it began: a bob there is still the same try, a drift away is not. */
    private Vec3 chaseFrom;
    // The way to the drop is longer than one search: walked in legs, and where he was when last seen moving on.
    private boolean farRoute;
    private long farUntil;
    private Vec3 farMoved;
    private record Site(BlockPos pos, List<ItemStack> drops, long expires) { }
    private final java.util.Deque<Site> sites = new java.util.ArrayDeque<>();
    /** A leaf of a tree between him and a drop, being broken out of the way. */
    private BlockPos leaf;
    private double leafBest;
    private long leafProgress;
    private final CompanionBlockBreaking leafBreaking;
    private final Map<UUID, Integer> leavesCleared = new HashMap<>();
    CompanionLoot(CompanionEntity owner) { this.owner = owner; this.leafBreaking = new CompanionBlockBreaking(owner); }
    void drop(BlockPos pos, List<ItemStack> drops) {
        if (!(owner.level() instanceof ServerLevel level)) return;
        collecting = true;
        if (pending.isEmpty()) patience.clear();
        // Cut while helping with a tree: a log lying there later may as well be the player's, none is taken back by its place.
        boolean helping = owner.autonomy.chopHelp.helping();
        sites.addLast(new Site(pos.immutable(), drops.stream().filter(stack -> !(helping && stack.is(ItemTags.LOGS))).map(ItemStack::copy).toList(), level.getGameTime() + 20 * 300));
        while (sites.size() > 256) sites.removeFirst();
        rescanUntil = level.getGameTime() + 40;
        for (ItemStack stack : drops) if (!stack.isEmpty()) {
            ItemEntity item = new ItemEntity(level, pos.getX() + .5, pos.getY() + .35, pos.getZ() + .5, stack.copy());
            item.setDeltaMovement((level.random.nextDouble() - .5) * .08, .12, (level.random.nextDouble() - .5) * .08);
            item.setPickUpDelay(10);
            item.getPersistentData().putUUID(HARVESTER, owner.getUUID());
            if (level.addFreshEntity(item)) { pending.add(item.getUUID()); born.put(item.getUUID(), level.getGameTime()); }
        }
        owner.syncWorkState();
    }
    /** Drops of an animal he killed: tagged as his and picked up like his harvest (the hunt counts them in the bag). */
    void claim(java.util.Collection<ItemEntity> items) {
        if (!(owner.level() instanceof ServerLevel level) || items.isEmpty()) return;
        collecting = true;
        rescanUntil = level.getGameTime() + 40;
        for (ItemEntity item : items) {
            item.getPersistentData().putUUID(HARVESTER, owner.getUUID());
            item.getPersistentData().remove(CompanionPickUp.LEFT); // an order for it ends «leave it lying»
            item.getPersistentData().remove(GIVEN_UP);
            patience.restart(); patience.forget(item.getUUID());
            pending.add(item.getUUID()); born.put(item.getUUID(), level.getGameTime());
            leftToFoes.remove(item.getUUID()); // asked for: let lie no longer
            sites.addLast(new Site(item.blockPosition(), List.of(item.getItem().copy()), level.getGameTime() + 20 * 300));
        }
        while (sites.size() > 256) sites.removeFirst();
        owner.syncWorkState();
    }
    private boolean ours(ItemEntity item) {
        CompoundTag data = item.getPersistentData();
        if (data.getBoolean("aicompanion:gift")) return false; // handed to the player, never taken back
        if (data.getBoolean(CompanionPickUp.LEFT)) return false; // «всё, кроме него»: his own harvest stays lying too
        if (data.getBoolean(GIVEN_UP)) return false;
        if (data.hasUUID(HARVESTER)) return owner.getUUID().equals(data.getUUID(HARVESTER));
        if (item.getTarget() != null && !item.getTarget().equals(owner.getOwnerId())) return false;
        // Thrown by someone (the player dropping cobblestone by his pit): not his harvest (review 22.10, М3).
        if (item.getOwner() != null) return false;
        // While he helps with a tree, an untagged log is the player's, wherever it lies.
        if (owner.autonomy.chopHelp.helping() && item.getItem().is(ItemTags.LOGS)) return false;
        // Vanilla can merge our item INTO an older, untagged stack. Recover the survivor
        // from the real harvest location and type, instead of silently losing its UUID.
        for (Site site : sites) if (site.pos.getCenter().distanceToSqr(item.position()) < 9
                && site.drops.stream().anyMatch(stack -> ItemStack.isSameItemSameComponents(stack, item.getItem()))) {
            data.putUUID(HARVESTER, owner.getUUID()); return true;
        }
        return false;
    }
    void claimSampleDrop(ItemEntity drop) {
        UUID id = drop.getUUID();
        patience.forget(id);
        pending.add(id);
        born.put(id, owner.level().getGameTime());
        leftToFoes.remove(id); unreachable.remove(id); unreachableFrom.remove(id); attempts.remove(id); retryAt.remove(id);
    }
    void releaseSampleDrop(UUID id) {
        pending.remove(id); born.remove(id);
        unreachable.remove(id); unreachableFrom.remove(id); attempts.remove(id); retryAt.remove(id);
        if (target != null && target.getUUID().equals(id)) pause();
        patience.forget(id);
    }
    /** Not his harvest any more, which an order leaves lying: a plain thing, taken at a touch. */
    void disclaim(ItemEntity item) { releaseSampleDrop(item.getUUID()); item.getPersistentData().remove(HARVESTER); }
    void tickNearby() {
        if (!(owner.level() instanceof ServerLevel level) || !owner.canCollectItems()) return;
        while (!sites.isEmpty() && sites.peekFirst().expires < level.getGameTime()) sites.removeFirst();
        if (collecting && (owner.tickCount % 5 == 0 || level.getGameTime() <= rescanUntil)) discoverSurvivors(level);
        pending.removeIf(id -> gone(level, id));
        for (UUID id : Set.copyOf(pending)) {
            // The surviving entity of a vanilla item merge can have a different UUID. Keep
            // discovering our harvest for the whole task, including after walking back down.
            if (!(level.getEntity(id) instanceof ItemEntity item) || item.hasPickUpDelay()) continue;
            if (!touches(owner.position(), item)) continue;
            ItemStack offered = item.getItem().copy();
            var sample = owner.work.sample;
            boolean sampleItem = sample != null && sample.matches(offered);
            if (sampleItem) offered.limitSize(sample.missing());
            int before = offered.getCount();
            if (before == 0) { releaseSampleDrop(id); continue; }
            // What fell out of the dead player is kept apart for him, as the loose pickup does.
            if (item.getPersistentData().getBoolean(CompanionPlayersThings.MARK)) owner.playersThings.keep(offered);
            else owner.storeInCompanionInventory(offered);
            int moved = before - offered.getCount();
            if (moved == 0) continue;
            if (item.getItem().is(ItemTags.LOGS)) collectedLogs += moved;
            owner.autonomy.chopHelp.pickedUp(item.getItem(), moved);
            if (item.getItem().is(ItemTags.STONE_TOOL_MATERIALS)) collectedStone += moved;
            if (CompanionTools.soilItem(item.getItem())) collectedSoil += moved;
            for (CompanionGround ground : CompanionGround.values()) if (ground.isLoose() && ground == owner.gathering.ground && ground.counts(item.getItem())) collectedLoose[ground.ordinal()] += moved;
            if (sampleItem) {
                ItemStack remainder = item.getItem().copy();
                remainder.shrink(moved);
                if (!remainder.isEmpty()) {
                    item.getPersistentData().putBoolean(CompanionPickUp.LEFT, true);
                    item.getPersistentData().remove(HARVESTER);
                }
                takeFrom(item, remainder, moved, false);
                releaseSampleDrop(id);
            } else {
                takeFrom(item, offered, moved, false);
                if (offered.isEmpty()) pending.remove(id);
            }
        }
        if (owner.work.sample == null) collectLoose(level);
        if (owner.tickCount % 20 == 0) giveUpIfBarren(level);
        // The stair stays while a drop is still wanted: a fight or a trip to the foe pauses the chase, not the need for the drop;
        // a drop with no room or given up is no longer wanted, and a lifted one gets its bounded wait to land (the reviews, 411).
        if (owner.temporaryDescent.isActive() && !owner.temporaryDescent.isRecovering() && !stairWanted(level))
            owner.temporaryDescent.requestCleanup();
        owner.syncWorkState();
    }
    /**
     * Each drop has its own tries, and they start over after a few blocks' walk or a rescue: with a pile of them out of reach the work
     * stood behind the pickup for minutes or for ever. So the wait as a whole is bounded. A way being made does not count against it
     * (nearer to a drop than ever before, or another cell broken), nor does a time the pickup is forbidden. A drop whose turn has not
     * come outlasts one wait, never two.
     */
    void giveUpIfBarren(ServerLevel level) {
        boolean canChase = canChase();
        if (pending.isEmpty()) { patience.clear(); return; }
        // Kept while nothing is waited for: a drop given up from here and tried again four blocks on does not start the count over.
        if (!canChase || owner.temporaryDescent.isActive() || owner.temporaryDescent.isRecovering()) return;
        double near = Double.MAX_VALUE;
        for (UUID id : pending) if (level.getEntity(id) instanceof ItemEntity item && waits(level, List.of(id))) near = Math.min(near, owner.distanceTo(item));
        if (!patience.runsOut(near)) return;
        Set<BlockPos> given = new HashSet<>();
        // What waits for later (left to a creeper, behind the plug, on a trip too) stays on the list.
        for (UUID id : Set.copyOf(pending)) {
            if (!(level.getEntity(id) instanceof ItemEntity item) || !unreachable.contains(id) && !waits(level, List.of(id))
                    || underPlug(item) || !patience.givesUp(id, unreachable.contains(id))) continue;
            // A plain thing lying there from now on: not chased or waited for, still taken if it comes within reach.
            item.getPersistentData().remove(HARVESTER);
            item.getPersistentData().putBoolean(GIVEN_UP, true);
            pending.remove(id); unreachable.remove(id); unreachableFrom.remove(id); attempts.remove(id); retryAt.remove(id);
            given.add(item.blockPosition());
        }
        if (given.isEmpty()) return;
        pause();
        // Only the way to these things is dropped: a rescue towards the player or a work goes on.
        owner.recovery.cancelTowards(given);
        owner.autonomy().report("Не получается достать часть вещей, оставляю их лежать.");
        dev.aicompanion.CompanionDiagnostics.event(owner.diagnosticTrace(), "pickup_given_up", "entity", owner.getUUID());
    }
    /** A cell broken on a way (a self-rescue, a tunnel of the walk, a leaf). */
    void broke(BlockPos cell) { if (!pending.isEmpty()) patience.broke(cell); }
    private static final Map<UUID, Long> PLAYER_TOOK = new java.util.concurrent.ConcurrentHashMap<>();

    /** A player took a stack of a drop: the order waiting for it is answered in this very tick, not after the merge grace. */
    public static void onPlayerPickup(net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent.Post event) {
        ItemEntity item = event.getItemEntity();
        if (!event.getCurrentStack().isEmpty() || !(item.level() instanceof ServerLevel level)) return;
        PLAYER_TOOK.put(item.getUUID(), level.getGameTime());
        long now = level.getGameTime();
        PLAYER_TOOK.entrySet().removeIf(entry -> now - entry.getValue() > 200);
    }
    /** Whether a drop of his still to be taken lies below his feet, at rest. */
    boolean dropsBelow() {
        if (!(owner.level() instanceof ServerLevel level)) return false;
        boolean any = false;
        for (UUID id : pending) {
            if (unreachable.contains(id) || !(level.getEntity(id) instanceof ItemEntity item) || !item.isAlive() || !item.onGround()) continue;
            if (item.blockPosition().getY() >= owner.blockPosition().getY()) return false;
            any = true;
        }
        return any;
    }
    /** Whether a drop of his that these items made still lies there for the pickup. */
    boolean stillLies(java.util.Collection<Item> items) {
        if (!(owner.level() instanceof ServerLevel level)) return false;
        for (UUID id : pending) {
            if (unreachable.contains(id) || shunned.getOrDefault(id, 0L) > level.getGameTime()) continue;
            if (!(level.getEntity(id) instanceof ItemEntity item) || !item.isAlive() || !items.contains(item.getItem().getItem())) continue;
            if (owner.canStoreDrops(List.of(item.getItem().copyWithCount(1)))) return true;
        }
        return false;
    }
    /** Whether the drop still to be taken fell below his feet while his own column stands. */
    boolean waitsBelowHisColumn() { return owner.temporaryPillar.isActive() && dropsBelow(); }

    /**
     * Anything lying within reach goes into the bag as he passes, like a player's pickup: loot of a kill, what a creeper
     * blew out of the ground, crops washed away, a stack the player threw to him. Three things stay where they are: an
     * item aimed at somebody (the game lets only that one take it), a stack he threw himself, and his own harvest.
     * What fell out of the dead player is taken apart from the bag and given back to the player (CompanionPlayersThings).
     */
    private void collectLoose(ServerLevel level) {
        for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, owner.getBoundingBox().inflate(2.0D),
                found -> !found.hasPickUpDelay() && isLoose(found))) {
            if (!touches(owner.position(), item)) continue;
            ItemStack offered = item.getItem().copy();
            int before = offered.getCount();
            if (item.getPersistentData().getBoolean(CompanionPlayersThings.MARK)) owner.playersThings.keep(offered);
            else owner.storeInCompanionInventory(offered);
            int moved = before - offered.getCount();
            if (moved == 0) continue;
            if (item.getPersistentData().hasUUID(CompanionBag.BELONGINGS)
                    || item.getPersistentData().hasUUID(CompanionBag.BELONGINGS_SPOT)
                    || item.getPersistentData().getBoolean(CompanionPlayersThings.MARK)) belongingsTaken++;
            // Not counted as harvest progress: this was lying there, not gathered for a task.
            takeFrom(item, offered, moved, true);
        }
    }

    boolean isLoose(ItemEntity item) {
        return item.getTarget() == null && !pending.contains(item.getUUID()) && item.getOwner() != owner
                && !item.getPersistentData().hasUUID(HARVESTER) && !item.getPersistentData().getBoolean(CompanionBag.JUNK)
                && !item.getPersistentData().getBoolean(CompanionPickUp.LEFT) // «подбери всё, кроме лазурита» (#236): left lying until an order takes it
                // While he helps with a tree, logs lying about are the player's (his own harvest is not loose).
                && !(owner.autonomy.chopHelp.helping() && item.getItem().is(ItemTags.LOGS));
    }

    /** Hands over what was stored: the pickup sound, the note in the log, and the rest of the stack left on the floor. */
    private void takeFrom(ItemEntity item, ItemStack offered, int moved, boolean loose) {
        dev.aicompanion.CompanionDiagnostics.event(owner.diagnosticTrace(), "item_picked_up", "entity", owner.getUUID(),
                "dropEntity", item.getUUID(), "item", net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(item.getItem().getItem()),
                "count", moved, "position", item.position(), "loose", loose);
        owner.take(item, moved);
        if (item.getOwner() instanceof net.minecraft.world.entity.player.Player) owner.freeCell.gave(item.getItem().getItem(), moved);
        patience.took();
        if (owner.work.rowing != null) owner.work.rowing.pickedUp(item);
        if (owner.level() instanceof ServerLevel level) {
            level.playSound(null, owner.blockPosition(), SoundEvents.ITEM_PICKUP, SoundSource.NEUTRAL, .2F, 1.1F);
            noteBelonging(level, item, moved, offered.getCount());
            owner.equipment.putBackOn(item);
        }
        if (offered.isEmpty()) item.discard(); else item.setItem(offered);
    }

    /**
     * A stack of a death place taken by him: the walk's ledger counts what he moved, and the place's manifest loses the
     * stack (or keeps what is left of it), so nobody ever walks to it again for what is already in the bag.
     */
    private void noteBelonging(ServerLevel level, ItemEntity item, int moved, int left) {
        CompoundTag data = item.getPersistentData();
        if (!data.hasUUID(CompanionBag.BELONGINGS_SPOT)) return;
        takenByMe.merge(item.getUUID(), moved, Integer::sum);
        UUID spotId = data.getUUID(CompanionBag.BELONGINGS_SPOT);
        UUID ownerId = data.hasUUID(CompanionBag.BELONGINGS) ? data.getUUID(CompanionBag.BELONGINGS) : owner.getOwnerId();
        var places = CompanionDeathSpots.get(level.getServer());
        if (left <= 0) places.pruneEntry(ownerId, spotId, item.getUUID());
        else places.setEntryCount(ownerId, spotId, item.getUUID(), left);
    }
    /** The drop the chase is going for now, or null: the swimmer sinks to a drop under him while the pickup is active. */
    ItemEntity chaseTarget() { return target; }
    boolean hasPending() {
        if (!(owner.level() instanceof ServerLevel level)) return false;
        // Never finish a task in the gap between a vanilla merge deleting our original
        // entity and the periodic discovery finding the surviving stack.
        if (collecting && level.getGameTime() <= rescanUntil) discoverSurvivors(level);
        pending.removeIf(id -> gone(level, id));
        // A drop the pickup will not go for is no reason for the work to wait (marathon 23.10: a stone floating in the water below
        // held the store order ninety seconds). Wait for what is chased now or still settling: falling, pickup delay, a retry.
        // chaseable also invalidates an old rejection after moving four blocks. Do not filter it out before that check:
        // the last rejected drop otherwise prevents its own reconsideration forever once the rest have been collected.
        // Nor is a drop let lie (shun): it is waited for neither chased nor settling (obsidian under his water, 08.11).
        return waits(level, pending);
    }
    private boolean waits(ServerLevel level, java.util.Collection<UUID> ids) {
        return ids.stream().anyMatch(id -> !(level.getEntity(id) instanceof ItemEntity item)
                || hasRoomFor(item)
                && (chaseable(level, id) || !unreachable.contains(id) && !letLie(level, id) && settling(level, id, item)));
    }
    /**
     * Whether the stair still has a drop worth waiting for, regardless of whether the chase can go for it this tick: a foe
     * pausing the chase or a drop left to the foe keeps it wanted; a drop with no room or given up does not. A living drop
     * lifted off the ground gets its bounded wait to land.
     */
    private boolean stairWanted(ServerLevel level) {
        Set<UUID> waiting = new HashSet<>();
        for (UUID id : pending) {
            if (unreachable.contains(id)) continue;
            if (!(level.getEntity(id) instanceof ItemEntity item) || !item.isAlive() || item.getItem().isEmpty()) continue;
            if (!hasRoomFor(item)) continue;
            if (letLie(level, id) || chaseable(level, id) || settling(level, id, item)) return true;
            // What he will not walk to (far rubble, behind the plug, or a give's reach) is no reason to hold the stair.
            if (rubbleFarBelow(item) || behindThePlug(item)
                    || owner.work.job == CompanionWork.Job.GIVE && owner.distanceToSqr(item) >= GIVE_REACH * GIVE_REACH) continue;
            waiting.add(id);
        }
        stairLanding.keySet().retainAll(waiting);
        boolean held = false;
        for (UUID id : waiting) if (stairLanding.merge(id, 1, Integer::sum) <= LANDING_WAIT) held = true;
        return held;
    }

    /**
     * Whether a drop he is owed still lies in or beside this cell: the pickup has not taken it yet. A drop the pickup has given
     * up is no wait — it is not coming.
     */
    boolean pendingNear(BlockPos cell, int reach) {
        if (!(owner.level() instanceof ServerLevel level)) return false;
        for (UUID id : pending) {
            if (unreachable.contains(id)) continue;
            if (level.getEntity(id) instanceof ItemEntity item && item.isAlive() && !item.getItem().isEmpty()
                    && item.blockPosition().distSqr(cell) <= reach * reach) return true;
        }
        return false;
    }
    private boolean settling(ServerLevel level, UUID id, ItemEntity item) {
        long age = level.getGameTime() - born.getOrDefault(id, 0L);
        return item.hasPickUpDelay() && age < DELAY_LIMIT || age < SETTLE || retryAt.getOrDefault(id, 0L) > level.getGameTime();
    }
    /** A drop has this long to come to rest before «no way to it» is believed. */
    private static final int SETTLE = 40;
    /** How long a living current drop lifted off the ground may take to land before the stair is no longer held for it. */
    private static final int LANDING_WAIT = 40;
    /**
     * The longest wait for a pickup delay to run out (it is ten ticks for a harvest drop, forty for a thrown one). A drop flushed into a
     * chunk nobody ticks hangs with its delay for ever (run m4b/lava: the work and the goal stood behind it for good); a drop let go here
     * is chased again as soon as the delay does run out.
     */
    private static final int DELAY_LIMIT = 200;
    /** Where he stood when a drop was found out of reach: from four blocks away it gets another try. */
    private final Map<UUID, BlockPos> unreachableFrom = new HashMap<>();
    private void giveUpFromHere(ServerLevel level, UUID id) {
        unreachable.add(id); unreachableFrom.put(id, owner.blockPosition()); patience.tried(id);
        // By a sea of lava he moves on along his bridge, no nearer to it: not asked again every four blocks.
        if (owner.work.course.crossing.on()) shun(id, level.getGameTime() + 20 * 300);
        // The drop is no destination any more: a self-rescue must not dig towards it.
        owner.movementIntent(null);
    }
    String diagnosticState() {
        StringBuilder items = new StringBuilder();
        if (owner.level() instanceof ServerLevel level) {
            int shown = 0;
            for (UUID id : pending) {
                if (unreachable.contains(id) || shown++ >= 6) continue;
                if (!(level.getEntity(id) instanceof ItemEntity item)) { items.append("[missing]"); continue; }
                // Where the drop is relative to him, and why it is or is not chased now.
                items.append(String.format(java.util.Locale.ROOT, "[%.1f,%.1f,%.1f%s%s%s%s]", item.getX() - owner.getX(), item.getY() - owner.getY(), item.getZ() - owner.getZ(),
                        item.onGround() ? "g" : item.isInWater() ? "w" : "a", item.hasPickUpDelay() ? "d" : "", retryAt.getOrDefault(id, 0L) > level.getGameTime() ? "r" : "",
                        chaseable(level, id) ? "C" : ""));
            }
        }
        return "pending=" + pending.size() + ",unreachable=" + unreachable.size() + ",collectedLogs=" + collectedLogs + ",collectedStone=" + collectedStone + ",collectedSoil=" + collectedSoil
                + (items.isEmpty() ? "" : ",items=" + items);
    }
    private void discoverSurvivors(ServerLevel level) {
        if (lastScan == level.getGameTime()) return;
        lastScan = level.getGameTime();
        for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, owner.getBoundingBox().inflate(32))) {
            if (ours(item)) {
                pending.add(item.getUUID());
                born.putIfAbsent(item.getUUID(), level.getGameTime());
            }
        }
    }
    /** The drops he had to back off from (CompanionDanger), let lie until this game time or until those foes are no match for him. */
    private final Map<UUID, Long> leftToFoes = new HashMap<>();
    private static final int LEFT_TICKS = 20 * 30;
    private int lookedForBackOff, brokenOffAt;
    /** The drop he was after when the chase last broke off, and his tick count then. */
    private UUID wentFor;
    /** As with a tree (GatherLogsGoal.leaveToFoes): without it he walked up to the drop by the crowd and backed off again and again, and the work waited. */
    private void leaveToFoes(ServerLevel level) {
        if (owner.combat.danger.backedOffAt() > lookedForBackOff) {
            lookedForBackOff = owner.tickCount;
            boolean fromIt = owner.combat.danger.backedOffAt() == brokenOffAt;
            for (UUID id : pending) if (fromIt && id.equals(wentFor) || level.getEntity(id) instanceof ItemEntity item && owner.combat.danger.guards(item.blockPosition()))
                leftToFoes.put(id, level.getGameTime() + LEFT_TICKS);
        } else if (!leftToFoes.isEmpty() && owner.combat.danger.overcome()) leftToFoes.clear();
    }
    /** Something of this kind lies by foes he backed off from. */
    boolean leftToFoes(net.minecraft.tags.TagKey<net.minecraft.world.item.Item> kind) {
        return owner.level() instanceof ServerLevel level && pending.stream().anyMatch(id -> leftToFoes.getOrDefault(id, 0L) > level.getGameTime()
                && level.getEntity(id) instanceof ItemEntity item && item.isAlive() && item.getItem().is(kind));
    }
    boolean canChase() {
        if (owner.level() instanceof ServerLevel level) leaveToFoes(level);
        // A cave guide stays on the way he is showing. Nearby drops still go into the bag on contact.
        if (owner.work.job == CompanionWork.Job.CAVE_EXIT || owner.work.roomEntry != null) return false;
        if (!hasPending() || !owner.canCollectItems() || owner.isRecoveringSupports() || owner.getTemporarySupportCount() > 0 && !owner.temporaryPillar.leftStanding()
                || owner.isSwingingAtBlock() || foeOnHim() || owner.combat.waitsForDrops() || owner.creeperGuard.nearby(CREEPER_NEAR)
                // The back-off has the pickup's priority and cannot take his legs from it: he walked on to a drop at the feet of the crowd.
                || !owner.combat.unarmedOnTask() && owner.combat.danger.retreats(false)) return false;
        // On a trip at the cave's very low health the turn is the trip's: its danger check sends him up (a blast's drop held it ~30 ticks while a
        // skeleton came, ticket 138), or he eats and the drop waits; a chase would walk him off. Nor while the retreat is on its way up, mended by
        // a meal on it or not: the chase walked him back to the drop. Only in the trip's own phase: a trip ended in packing up its bench waits on it.
        CompanionWork w = owner.work;
        if (w.phase == CompanionWork.Phase.EXPEDITION && (w.expedition.fleeing() || w.expedition.active() && owner.getHealth() <= CompanionCaveSense.HEALTH_VERY)) return false;
        return true;
    }
    /** Something to go for now, and nothing against it. */
    boolean chases() {
        if (!canChase() || !(owner.level() instanceof ServerLevel level)) return false;
        for (UUID id : pending) if (chaseable(level, id)) return true;
        return false;
    }
    /** The pickup shares the melee goal's priority: once it runs it keeps him walking after a drop while the foe he is fighting strikes. */
    private boolean foeOnHim() {
        LivingEntity foe = owner.getTarget();
        if (foe instanceof Monster && foe.isAlive() && owner.distanceToSqr(foe) < FOE_NEAR * FOE_NEAR && !owner.work.expedition.shuns(foe)) return true;
        if (!(owner.level() instanceof ServerLevel level)) return false;
        // Series h, 21.11: zombies on him struck while he walked off after a drop. Within three blocks a hostile in sight that goes for him (bow
        // skeletons too), or that he would fight now, is on him, and the pickup starves the retreat. One that goes for nobody (an idle skeleton, a
        // zombified piglin, an enderman) is not: the pickup would wait on it for good.
        return !level.getEntitiesOfClass(Monster.class, owner.getBoundingBox().inflate(CONTACT), mob -> mob.isAlive() && !mob.isNoAi()
                && owner.distanceToSqr(mob) < CONTACT * CONTACT && owner.hasLineOfSight(mob) && owner.combat.fairTarget(mob, owner.combat.provokes(mob))
                && (mob.getTarget() == owner || owner.combat.comesForOwner(mob))).isEmpty();
    }
    void tickChase() {
        if (!(owner.level() instanceof ServerLevel level)) return;
        if (target == null || !target.isAlive() || !pending.contains(target.getUUID()) || unreachable.contains(target.getUUID())) {
            target = pending.stream().filter(id -> chaseable(level, id)).map(level::getEntity).filter(e -> e instanceof ItemEntity).map(e -> (ItemEntity)e)
                    // Those not tried yet go first: the retries of a near pile would keep the rest waiting past the whole wait.
                    .min(java.util.Comparator.<ItemEntity, Boolean>comparing(item -> patience.wasTried(item.getUUID())).thenComparingDouble(owner::distanceToSqr)).orElse(null);
            chaseFrom = target == null ? null : target.position();
            path = null; pickupPoint = null; nextRoute = 0; routedItem = null; farRoute = false; farUntil = 0; farMoved = null; lastProgress = level.getGameTime(); bestDistance = Double.MAX_VALUE;
            dropLeaf();
        }
        if (target == null) {
            // The drop the stair was built for is gone (picked, cancelled, or no longer wanted): the stair comes back; a drop
            // only paused by a foe or lifted off the ground keeps it wanted (the review, 411).
            if (owner.temporaryDescent.isActive() && !owner.temporaryDescent.isRecovering() && !stairWanted(level))
                owner.temporaryDescent.requestCleanup();
            return;
        }
        // A stair down is his way to this drop: while it stands and is not recovering, its own steps carry him down. The
        // chase's ordinary route would otherwise walk off the half-built stair onto a floor cell and skip the steps below
        // (the review, 411).
        if (owner.temporaryDescent.isActive() && !owner.temporaryDescent.isRecovering()
                && owner.temporaryDescent.isFor(target.blockPosition())) {
            owner.workStatus("Спускаюсь к выпавшему.");
            owner.getLookControl().setLookAt(target.getX(), target.getY(), target.getZ());
            if (touches(owner.position(), target)) { owner.work.route.stop(); return; }
            CompanionDescent.Outcome down = owner.temporaryDescent.tickTowardCell(target);
            if (down == CompanionDescent.Outcome.WORKING) { lastProgress = level.getGameTime(); path = null; return; }
            if (down == CompanionDescent.Outcome.READY) { path = null; owner.work.route.stop(); return; } if (down == CompanionDescent.Outcome.FAILED) { giveUpFromHere(level, target.getUUID()); target = null; path = null; owner.work.route.stop(); return; }
        }
        // The column of loose blocks above a dug cell is still coming down: whoever walks in for the drop is buried in it,
        // and so is whoever cuts across that cell on his way to a drop pushed out beside it. He waits where he stands.
        if (holdForFall(level)) { owner.work.route.stop(); lastProgress = level.getGameTime(); return; }
        // A drop in the water is waited for once, not again every four blocks; with no way to it no self-rescue takes that wait over.
        // What he fetches by order or lost at death is waited for as ever.
        boolean once = target.isInWater() && !CompanionLootRubble.ofDeath(target) && owner.work.job != CompanionWork.Job.PICK_UP;
        owner.movementIntent(once && (path == null || !path.canReach()) ? null : target.blockPosition());
        if (leaf != null) { clearLeaf(level); return; }
        owner.getLookControl().setLookAt(target.getX(), target.getY(), target.getZ());
        double distance = owner.distanceToSqr(target);
        if (distance + .05 < bestDistance || CompanionLootPatience.underway(target)) { bestDistance = Math.min(bestDistance, distance); lastProgress = level.getGameTime(); }
        // Along a route longer than one search the distance to the drop first grows: walking on is progress there.
        if (farRoute && path != null && level.getGameTime() < farUntil && (farMoved == null || owner.position().distanceToSqr(farMoved) > .7 * .7)) { farMoved = owner.position(); lastProgress = level.getGameTime(); }
        // A drop floating on the water rises to the surface and drifts with the current: while it is moving, the chase is
        // keeping up with it, not stuck, and it gets the patience of a routed drop instead of sixteen ticks.
        int limit = path == null && !target.isInWater() ? 16 : 45;
        if (level.getGameTime() - lastProgress > limit) {
            UUID id = target.getUUID();
            patience.tried(id);
            if (attempts.merge(id, 1, Integer::sum) >= 3) giveUpFromHere(level, id);
            retryAt.put(id, level.getGameTime() + 20);
            target = null; owner.work.route.stop(); return;
        }
        boolean touching = touches(owner.position(), target);
        // A drop in a hole on the bed: the float holds him over it, he dives and says so himself (CompanionDiveDig).
        if (!touching && owner.work.dive.fetch(target)) { lastProgress = level.getGameTime(); path = null; return; }
        owner.workStatus("Подбираю добытые вещи.");
        if (touching) { owner.work.route.stop(); return; }
        // Swimming after a drop in the water is walking too; only in the air no route is made.
        if (!owner.onGround() && !owner.isInWater()) return;
        // A drop floating on the water drifts with the current (and one under it rises to the surface): the chase follows
        // the drop itself, so its movement only makes the route stale. That is no progress of the chase by itself: it
        // counts while the drop still lies near where the chase began and a way to it was found — the same try goes on.
        // A drop that has drifted off, or one with no stand at all, keeps its attempts and is given up honestly
        // (judge 2: a drop bobbing in water with no stand was swum after for the whole order, «Не успел подобрать»).
        if (routedItem != null && routedItem.distanceToSqr(target.position()) > (target.isInWater() ? .0025 : .16)) {
            boolean hadWay = path != null && path.canReach();
            path = null; pickupPoint = null; routedItem = null;
            if (hadWay && chaseFrom != null && target.position().distanceToSqr(chaseFrom) <= 1) {
                lastProgress = level.getGameTime(); attempts.remove(target.getUUID());
            }
        }
        if (pickupPoint != null && path != null && path.getEndNode() != null
                && owner.blockPosition().equals(path.getTarget()) && owner.position().distanceToSqr(pickupPoint) < 2.25) {
            owner.work.route.stop();
            owner.getMoveControl().setWantedPosition(pickupPoint.x, pickupPoint.y, pickupPoint.z, owner.isInWater() ? 1D : .65); // at .65 a current held him short of the drop
            return;
        }
        if ((path == null || owner.work.route.legOver()) && level.getGameTime() >= nextRoute) {
            nextRoute = level.getGameTime() + 5; routedItem = target.position();
            Set<BlockPos> feet = new HashSet<>(); BlockPos center = target.blockPosition();
            Map<BlockPos, Vec3> points = new HashMap<>();
            // From two below (a drop on a ledge at head height) to one above (a drop in a dip). A drop in the water is
            // taken from its own cell: the swimmer's stand there, and a route from the top of the water column can reach it.
            // A cell below it is no use to the swimmer: the search starts at the surface and does not go down the water.
            for (int dy = target.isInWater() ? 0 : -2; dy <= 1; dy++) for (int ox = -1; ox <= 1; ox++) for (int oz = -1; oz <= 1; oz++) {
                BlockPos spot = center.offset(ox, dy, oz);
                // The drop pushed out of a landed block lies clear, while the cell it came from still has the rest of the
                // column in the air over it: no stand there.
                if (!CompanionMiningNavigation.pickupStand(owner, spot) || fallingInto(level, new AABB(spot), spot)) continue;
                var standing = Vec3.atBottomCenterOf(spot);
                var toward = target.position().subtract(standing).multiply(1, 0, 1).normalize().scale(.3);
                // A reachable adjacent cell can still be outside pickup range. Route to a point
                // from which the actual proximity check succeeds. At a ledge, lean toward the
                // item within the standing cell so the eye ray clears the edge above the drop.
                for (var point : new Vec3[]{standing, standing.add(toward)}) {
                    if (touches(point, target) && level.noCollision(owner, owner.getBoundingBox().move(point.subtract(owner.position())))) {
                        feet.add(spot); points.put(spot, point); break;
                    }
                }
            }
            var reach = feet.isEmpty() ? null : owner.work.course.crossing.on() ? owner.work.route.beside(feet) : owner.work.route.cells(feet, 0);
            // The tick's cells went elsewhere: asked again next tick, the drop is not given up for it.
            if (reach != null && reach.busy()) { nextRoute = level.getGameTime() + 1; return; }
            path = reach == null ? null : reach.path(); farRoute = reach != null && reach.kind() == CompanionRoute.Kind.FAR;
            if (farRoute && farUntil == 0) farUntil = level.getGameTime() + CompanionRoute.farLimit(reach.length());
            pickupPoint = path == null ? null : points.get(path.getTarget());
            // Marathon 23.10: drops in crevices of a ravine got three tries of standing a second or two each, though from here
            // there was no way to them at all. A drop at rest with no cell to take it from, or no route to one, is given up
            // from this spot at once; walking four blocks away gives it another chance.
            boolean atRest = (target.onGround() || target.isInWater()) && !target.hasPickUpDelay()
                    && level.getGameTime() - born.getOrDefault(target.getUUID(), 0L) >= SETTLE;
            if (atRest && !CompanionLootPatience.underway(target) && (!target.isInWater() || once && patience.wasTried(target.getUUID())) && (path == null || !path.canReach())) {
                // A drop in a pocket under the leaves of a bush or a crown: a player breaks a leaf or two and takes it (marathon
                // 23.10, «долина»: a log fell into a dip under a bush, the leaves shut every cell he could take it from).
                BlockPos blocking = leavesCleared.getOrDefault(target.getUUID(), 0) < LEAVES_PER_DROP ? leafInTheWay(level, target) : null;
                if (blocking != null) {
                    leaf = blocking; leavesCleared.merge(target.getUUID(), 1, Integer::sum);
                    leafBest = owner.distanceToSqr(leaf.getCenter()); leafProgress = level.getGameTime();
                    path = null; owner.work.route.stop(); return;
                }
                // A drop below him that no walk reaches is his own stair down to it (PATH7, #105): cells of his soil laid one
                // below and one aside, he steps down to the drop, and the way back takes every cell up again. Only when no stair
                // can be laid is the drop given up (the owner, 12.12: a leaf thirty below the platform was «no way to it»).
                CompanionDescent.Outcome down = owner.temporaryDescent.tickTowardCell(target);
                if (down == CompanionDescent.Outcome.WORKING) { lastProgress = level.getGameTime(); path = null; return; }
                if (down == CompanionDescent.Outcome.READY) {
                    // His body touches the drop: stay on the stair while the pickup takes it (the item has a pickup delay
                    // when it lands); once it is gone, the next tick's no-target branch brings the stair back.
                    path = null; owner.work.route.stop(); return;
                }
                giveUpFromHere(level, target.getUUID());
                target = null; path = null; owner.work.route.stop(); return;
            }
            // The zombie he struck down from the end of his stairs: its flesh is no reason to jump after it into the hall under them.
            // Nor is a way that first climbs so high that rubbleFarBelow drops the thing half way: he walked up and down one step.
            if (owner.work.expedition.active() && path != null && path.canReach() && CompanionLootRubble.rubble(target.getItem())
                    && (CompanionMiningNavigation.drops(owner, path) || !CompanionLootRubble.ofDeath(target) && CompanionLootRubble.climbsOutOfReach(path, target))) {
                giveUpFromHere(level, target.getUUID());
                target = null; path = null; owner.work.route.stop(); return;
            }
        }
        if (path != null && path.canReach()) owner.work.route.walk(path);
    }
    void pause() {
        if (target != null) { wentFor = target.getUUID(); brokenOffAt = owner.tickCount; }
        target = null; path = null; pickupPoint = null; dropLeaf();
    }
    /** Only a leaf really under way is let go: the reset also clears the mining look the other work may be showing, and the hand the tool replaced comes back. */
    private void dropLeaf() { if (leaf != null) { leaf = null; leafBreaking.reset(); owner.putToolAway(); } }

    private static final int LEAVES_PER_DROP = 6;
    /** Where a leaf in the way is broken from: within reach and sight, off its own cell. */
    private static final CompanionRoute.Need LEAF_STAND = new CompanionRoute.Need(3.5, false, true, false);
    private static final double REACH = 4.5;
    /** Leaves that grew on a tree; those a player set (persistent) are his, not in the way. */
    private static boolean naturalLeaves(net.minecraft.world.level.block.state.BlockState state) {
        return state.is(net.minecraft.tags.BlockTags.LEAVES) && state.hasProperty(net.minecraft.world.level.block.LeavesBlock.PERSISTENT)
                && !state.getValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT);
    }
    /**
     * The leaves between him and a drop: the spot from which it would be taken (feet and head cells) and the way into it from
     * one side — the side cell at the spot's level or a step above it, with room for the head (and over it, stepping down).
     * Of all such ways whose cells are free apart from natural leaves, the one with the fewest leaves and nearest to him; of its
     * leaves the nearest within reach, or the leaf that hides it from his eyes.
     */
    private BlockPos leafInTheWay(ServerLevel level, ItemEntity item) {
        BlockPos center = item.blockPosition();
        Vec3 eye = owner.getEyePosition();
        List<BlockPos> bestWay = null;
        double bestScore = Double.MAX_VALUE;
        for (int dy = -2; dy <= 1; dy++) for (int ox = -1; ox <= 1; ox++) for (int oz = -1; oz <= 1; oz++) {
            BlockPos spot = center.offset(ox, dy, oz);
            if (!level.hasChunkAt(spot) || !sturdyBelow(level, spot) || !touches(Vec3.atBottomCenterOf(spot), item)) continue;
            for (var side : net.minecraft.core.Direction.Plane.HORIZONTAL) for (int step = 0; step <= 1; step++) {
                BlockPos from = spot.relative(side).above(step);
                if (!sturdyBelow(level, from)) continue;
                List<BlockPos> way = new java.util.ArrayList<>(List.of(spot, spot.above(), from, from.above()));
                if (step == 1) { way.add(spot.above(2)); way.add(from.above(2)); }
                if (!way.stream().allMatch(cell -> open(level, cell))) continue;
                long leaves = way.stream().filter(cell -> naturalLeaves(level.getBlockState(cell))).count();
                if (leaves == 0) continue;
                double score = leaves * 16 + eye.distanceTo(Vec3.atBottomCenterOf(from));
                if (score < bestScore) { bestScore = score; bestWay = way; }
            }
        }
        if (bestWay == null) return null;
        BlockPos best = bestWay.stream().filter(cell -> naturalLeaves(level.getBlockState(cell)))
                .min(java.util.Comparator.comparingDouble(cell -> eye.distanceToSqr(cell.getCenter()))).orElse(null);
        if (best == null) return null;
        if (CompanionMiningNavigation.visible(owner, eye, best)) return best;
        // Behind other leaves: the leaf that hides it comes first, as a player breaks his way into a bush.
        var hit = level.clip(new net.minecraft.world.level.ClipContext(eye, best.getCenter(), net.minecraft.world.level.ClipContext.Block.COLLIDER,
                net.minecraft.world.level.ClipContext.Fluid.NONE, owner));
        BlockPos front = hit.getBlockPos().immutable();
        return hit.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK && naturalLeaves(level.getBlockState(front)) ? front : null;
    }
    private static boolean sturdyBelow(ServerLevel level, BlockPos cell) {
        return level.getBlockState(cell.below()).isFaceSturdy(level, cell.below(), net.minecraft.core.Direction.UP);
    }
    /** Free for the body, or only natural leaves in it. */
    private static boolean open(ServerLevel level, BlockPos cell) {
        var state = level.getBlockState(cell);
        return naturalLeaves(state) || state.getCollisionShape(level, cell).isEmpty() && level.getFluidState(cell).isEmpty();
    }
    /** The leaf is broken as any block he breaks: swings, cracks and sound; what falls from it is his harvest. */
    private void clearLeaf(ServerLevel level) {
        var state = level.getBlockState(leaf);
        if (!naturalLeaves(state)) {
            leafBreaking.reset(); owner.putToolAway(); leaf = null; path = null; return;
        }
        if (owner.getEyePosition().distanceToSqr(leaf.getCenter()) > REACH * REACH
                || !CompanionMiningNavigation.visible(owner, owner.getEyePosition(), leaf)) {
            leafBreaking.reset();
            // The swing is let go: the hand the tool replaced comes back while he walks to it.
            owner.putToolAway();
            double distance = owner.distanceToSqr(leaf.getCenter());
            if (distance + .05 < leafBest) { leafBest = distance; leafProgress = level.getGameTime(); }
            if (level.getGameTime() - leafProgress > 45) { giveUpFromHere(level, target.getUUID()); leaf = null; path = null; owner.work.route.stop(); return; }
            if (path == null || owner.work.route.legOver()) {
                var reach = owner.work.route.to(leaf, LEAF_STAND);
                if (reach.busy()) return;
                path = reach.path();
            }
            if (path == null || !path.canReach()) { giveUpFromHere(level, target.getUUID()); leaf = null; path = null; owner.work.route.stop(); return; }
            owner.workStatus("Подойду к листве, чтобы достать вещь.");
            owner.work.route.walk(path); return;
        }
        owner.work.route.stop();
        owner.getLookControl().setLookAt(leaf.getX() + .5, leaf.getY() + .5, leaf.getZ() + .5);
        owner.workStatus("Раздвигаю листву, чтобы достать вещь.");
        lastProgress = level.getGameTime();
        // The leaf is the shears' block: the tool goes into his hand before the first swing, so the cracks and the break's own time
        // are the tool's, and the leaf comes down as itself, not to a pickaxe in his hand that gives only a sapling. What it gives is
        // weighed against the bag first: the hand item the tool replaces takes a cell of its own, and a leaf with one cell free was
        // refused where it used to be broken (in game). With no room it stays, the drop under it with it, and the hand goes back.
        if (!leafBreaking.swinging()) {
            ItemStack forTheLeaf = CompanionTools.bestToolForBlock(owner, state);
            if (!owner.canStoreDrops(CompanionTools.drops(state, level, leaf, null, owner, forTheLeaf.isEmpty() ? owner.getMainHandItem() : forTheLeaf))) {
                owner.putToolAway();
                leafBreaking.reset(); leaf = null; path = null; nextRoute = 0;
                return;
            }
            owner.takeToolForBlock(state);
        }
        if (!leafBreaking.tick(level, leaf)) return;
        var tool = owner.getMainHandItem();
        var drops = CompanionTools.drops(state, level, leaf, null, owner, tool);
        if (level.destroyBlock(leaf, false, owner, 512)) {
            broke(leaf);
            CompanionTools.wearOnBreak(tool, level, state, leaf, owner);
            owner.dropHarvest(leaf, drops);
        }
        owner.putToolAway();
        leafBreaking.reset(); leaf = null; path = null; nextRoute = 0;
    }
    private boolean gone(ServerLevel level, UUID id) {
        if (PLAYER_TOOK.remove(id) != null) return true;
        var item = level.getEntity(id);
        return item == null ? level.getGameTime() - born.getOrDefault(id, 0L) > 5 : !item.isAlive() || item.getPersistentData().getBoolean(CompanionPickUp.LEFT);
    }
    /**
     * Like a player's pickup (Player.aiStep): the item touches the body widened by one block sideways and half a block up and
     * down. So a drop in a wall pocket or on the ledge at head height is taken from below it (marathon 23.10: the stone mined
     * in a ravine wall lay two blocks over his feet and was «out of reach» for a rule of a block and a half). The box is that
     * of a body standing at {@code at}; a full block between them leaves no overlap, as for the player.
     */
    /** Whether a body at this point touches this box: the pickup's own box, asked by a way that promises a cell. */
    boolean touches(Vec3 at, AABB box) {
        return owner.getBoundingBox().move(at.subtract(owner.position())).inflate(1, .5, 1).intersects(box);
    }
    /** The drop his own column was the way to, still lying on or above his feet; null when none is his now. */
    ItemEntity dropAtOrAbove() {
        return target != null && target.isAlive() && !target.getItem().isEmpty()
                && target.getBlockY() >= owner.blockPosition().getY() ? target : null;
    }
    boolean touches(Vec3 at, ItemEntity item) {
        return owner.getBoundingBox().move(at.subtract(owner.position())).inflate(1, .5, 1).intersects(item.getBoundingBox());
    }
    int collectedLogs() { return collectedLogs; }
    int collectedStone() { return collectedStone; }
    int collectedSoil() { return collectedSoil; }
    int incomingLogs() { return incoming(stack -> stack.is(ItemTags.LOGS)); }
    /** Picked up of one ground, loose or soil. */
    int collected(CompanionGround ground) { return ground == CompanionGround.SOIL ? collectedSoil : collectedLoose[ground.ordinal()]; }
    int collectedLoose() { int total = 0; for (CompanionGround ground : CompanionGround.values()) if (ground.isLoose()) total += collectedLoose[ground.ordinal()]; return total; }
    /** What a gather order counts as its progress; -1 for an order with no measurable stock. */
    int collected(String action) {
        return switch (action) {
            case "gather_wood" -> collectedLogs();
            case "gather_stone" -> collectedStone();
            case "gather_dirt" -> collectedSoil();
            case "gather_loose" -> collectedLoose();
            default -> -1;
        };
    }
    int incoming(CompanionGround ground) { return incoming(ground::counts); }
    int incoming(java.util.function.Predicate<ItemStack> matches) {
        if (!(owner.level() instanceof ServerLevel level)) return 0;
        int amount = 0;
        for (UUID id : pending) if (!unreachable.contains(id) && leftToFoes.getOrDefault(id, 0L) <= level.getGameTime() && level.getEntity(id) instanceof ItemEntity item && item.isAlive() && matches.test(item.getItem())) amount += item.getItem().getCount();
        return amount;
    }
    private static final int FALL_SCAN = 8;

    /** A tall column comes down block by block, a few seconds for a desert one; past this the wait is a false alarm and the stuck detector takes over. */
    private static final int FALL_HOLD_LIMIT = 200;
    private UUID heldTarget;
    private int heldTicks;

    /** The wait for a falling column, bounded per drop: it never holds one forever. */
    private boolean holdForFall(ServerLevel level) {
        if (!fallingOver(level, target) && !fallingNearby(level)) return false;
        if (!target.getUUID().equals(heldTarget)) { heldTarget = target.getUUID(); heldTicks = 0; }
        return ++heldTicks <= FALL_HOLD_LIMIT;
    }
    private static boolean fallingOver(ServerLevel level, ItemEntity item) {
        return fallingInto(level, item.getBoundingBox().inflate(.5, 0, .5), item.blockPosition());
    }
    private boolean fallingNearby(ServerLevel level) {
        return !level.getEntitiesOfClass(FallingBlockEntity.class, owner.getBoundingBox().inflate(1.5, 0, 1.5).expandTowards(0, FALL_SCAN, 0)).isEmpty();
    }

    /**
     * A block in the air over the box, or one about to drop: the first block over the cell is loose and has its fall already
     * scheduled. Sand and gravel that merely hang over the cell (worldgen overhangs, a ceiling) have no scheduled fall and are not waited for.
     */
    private static boolean fallingInto(ServerLevel level, AABB box, BlockPos cell) {
        if (!level.getEntitiesOfClass(FallingBlockEntity.class, box.expandTowards(0, FALL_SCAN, 0)).isEmpty()) return true;
        for (BlockPos above = cell.above(); above.getY() <= cell.getY() + FALL_SCAN; above = above.above()) {
            BlockState state = level.getBlockState(above);
            if (!state.isAir()) return state.getBlock() instanceof FallingBlock && level.getBlockTicks().hasScheduledTick(above, state.getBlock());
        }
        return false;
    }

    private boolean chaseable(ServerLevel level, UUID id) {
        if (letLie(level, id)) return false;
        if (unreachable.contains(id)) {
            // Given up from one spot only: four blocks away the drop is tried again.
            BlockPos from = unreachableFrom.get(id);
            if (from == null || owner.blockPosition().distSqr(from) < 4 * 4) return false;
            unreachable.remove(id); unreachableFrom.remove(id); attempts.remove(id);
        }
        if (retryAt.getOrDefault(id, 0L) > level.getGameTime()) return false;
        // Floating in the water is taken like one on the ground: he swims to it, as a player does.
        return level.getEntity(id) instanceof ItemEntity item && item.isAlive() && !item.hasPickUpDelay()
                && (item.onGround() || item.isInWater() || Math.abs(item.getY() - owner.getY()) < 2.3)
                && (owner.work.job != CompanionWork.Job.GIVE || owner.distanceToSqr(item) < GIVE_REACH * GIVE_REACH)
                && !rubbleFarBelow(item) && !behindThePlug(item) && !CompanionLootRubble.leftBehind(owner, item) && hasRoomFor(item);
    }
    /** What fell out of the dead player is kept apart from the bag, a full one too. */
    boolean hasRoomFor(ItemEntity item) { return item.getPersistentData().getBoolean(CompanionPlayersThings.MARK) || owner.canStoreDrops(List.of(item.getItem().copyWithCount(1))); }
    /** In the mine, a cobblestone, a lump of soil or what a zombie leaves that fell into a hole far below him is left: the way to it was once the stairs up and round (run w1a/void). */
    private boolean rubbleFarBelow(ItemEntity item) {
        return owner.work.expedition.active() && CompanionLootRubble.farBelow(item, owner.getY()) && CompanionLootRubble.rubble(item.getItem());
    }
    /**
     * The trip ended by a retreat and the plug of it still stands over his stairs: a drop of his below the plug is left lying, whatever it is. The way to it
     * is down his stairs past the mobs the plug shut out (run h2b-s7/descent, ticket 159: eighteen health again, he went down for his diorite and died).
     * The next trip takes the plug out and takes the drops up with the rest. Only in the Overworld and only what lies in the mine's own column below the
     * plug ({@link CompanionMineSite#belowPlug}): a drop elsewhere on lower ground is none of the plug's business. What he lost at death (his own things,
     * the player's things he dropped) is his to fetch all the same.
     */
    private boolean behindThePlug(ItemEntity item) {
        return !owner.work.expedition.active() && underPlug(item);
    }
    /** Below the standing plug and none of a death's things, whether or not he is on a trip. */
    private boolean underPlug(ItemEntity item) {
        if (!CompanionExpeditionRetreat.shutOut(owner, item.blockPosition())) return false;
        return !CompanionLootRubble.ofDeath(item);
    }
    /**
     * Carrying things to the player he takes up only drops within this of him: run s7/void (r4a8), out of the mine with the diamond, his harvest left
     * down the shaft led the give back down it, round and round, until he stuck there. The drops stay pending, for after the give.
     */
    private static final double GIVE_REACH = 8;
    /**
     * His own harvest lying near a spot (tagged as his) that is not on the pickup list: put back on it, each item at most once in
     * five minutes (one out of reach does not keep him busy forever). Returns how many were taken up again.
     */
    int reclaim(net.minecraft.core.BlockPos center, int radius) {
        if (!(owner.level() instanceof ServerLevel level)) return 0;
        long now = level.getGameTime();
        reclaimedAt.values().removeIf(at -> now - at > 20 * 300);
        int found = 0;
        for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, new net.minecraft.world.phys.AABB(center).inflate(radius, 8, radius))) {
            CompoundTag data = item.getPersistentData();
            if (!item.isAlive() || pending.contains(item.getUUID()) || reclaimedAt.containsKey(item.getUUID()) || data.getBoolean("aicompanion:gift")
                    || !data.hasUUID(HARVESTER) || !owner.getUUID().equals(data.getUUID(HARVESTER))
                    || !owner.canStoreDrops(List.of(item.getItem().copyWithCount(1)))) continue;
            reclaimedAt.put(item.getUUID(), now);
            pending.add(item.getUUID()); born.putIfAbsent(item.getUUID(), now);
            found++;
        }
        if (found > 0) collecting = true;
        return found;
    }
    private final Map<UUID, Long> reclaimedAt = new HashMap<>();
    /** What lies round him with his tag on it, as far off as his pickup looks. */
    List<ItemEntity> tagged() {
        return owner.level().getEntitiesOfClass(ItemEntity.class, owner.getBoundingBox().inflate(32), item -> item.getPersistentData().hasUUID(HARVESTER)
                && owner.getUUID().equals(item.getPersistentData().getUUID(HARVESTER)));
    }
    /** His tag comes off it for good. True: it was still his to go for. */
    boolean untag(ItemEntity item) {
        item.getPersistentData().remove(HARVESTER);
        return !item.getPersistentData().getBoolean(CompanionPickUp.LEFT) && !unreachable.contains(item.getUUID()) && !underPlug(item);
    }
    /** Drops left lying until the given game time (a creeper that will not leave them): not chased, and the work does not wait for them. */
    private final Map<UUID, Long> shunned = new HashMap<>();
    private boolean letLie(ServerLevel level, UUID id) { return Math.max(shunned.getOrDefault(id, 0L), leftToFoes.getOrDefault(id, 0L)) > level.getGameTime(); }
    void shun(long until) { for (UUID id : pending) shunned.put(id, until); pause(); }
    /** One drop of his left lying until the given game time; the others are his pickup as before. */
    void shun(UUID id, long until) { shunned.put(id, until); }
    void beginCollection() { collecting = true; shunned.clear(); leavesCleared.clear(); unreachable.clear(); unreachableFrom.clear(); attempts.clear(); retryAt.clear(); }
    void resumeCollection() { collecting = true; }
    void cancel() { collecting = false; shunned.clear(); leftToFoes.clear(); leavesCleared.clear(); pending.clear(); unreachable.clear(); unreachableFrom.clear(); born.clear(); attempts.clear(); retryAt.clear(); sites.clear(); rescanUntil = 0; pause(); }
}
