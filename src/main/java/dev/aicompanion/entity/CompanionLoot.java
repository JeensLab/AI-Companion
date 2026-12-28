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
final class CompanionLoot {
    static final String HARVESTER = "aicompanion:harvester";
    static boolean harvestedBy(ItemEntity item, CompanionEntity owner) { return item.getPersistentData().hasUUID(HARVESTER) && item.getPersistentData().getUUID(HARVESTER).equals(owner.getUUID()); }
    /** On a drop he gave up for good: not his pickup again (saved with the entity, so a reload does not restart it), only taken on contact. */
    static final String GIVEN_UP = "aicompanion:given_up";
    final CompanionLootPatience patience = new CompanionLootPatience();
    /** How near a hostile he is fighting must be for the pickup to wait, and how near any hostile in sight is on him. */
    static final double FOE_NEAR = 7, CONTACT = 3;
    /** How near a creeper in sight must be for the pickup to wait, whether or not he fights it: the drop may lie beside it. */
    static final double CREEPER_NEAR = 7;
    final CompanionEntity owner;
    final Set<UUID> pending = new HashSet<>();
    final Set<UUID> unreachable = new HashSet<>();
    final Map<UUID, Long> born = new HashMap<>();
    ItemEntity target;
    Path path;
    Vec3 pickupPoint;
    long lastProgress;
    double bestDistance;
    int collectedLogs;
    int collectedStone;
    int collectedSoil;
    /** Marked belongings of a death taken up: the proof a walk back actually fetched them. */
    int belongingsTaken;
    int belongingsTaken() { return belongingsTaken; }
    /** How many of each stack this companion itself moved into the bag: the ledger of a death walk, by entity. */
    final Map<UUID, Integer> takenByMe = new HashMap<>();
    int takenByMe(UUID id) { return takenByMe.getOrDefault(id, 0); }
    final int[] collectedLoose = new int[CompanionGround.values().length];
    long rescanUntil;
    boolean collecting;
    long lastScan = Long.MIN_VALUE;
    final Map<UUID, Integer> attempts = new HashMap<>();
    final Map<UUID, Long> retryAt = new HashMap<>();
    long nextRoute;
    Vec3 routedItem;
    /** Where the drop lay when the chase for it began: a bob there is still the same try, a drift away is not. */
    Vec3 chaseFrom;
    // The way to the drop is longer than one search: walked in legs, and where he was when last seen moving on.
    boolean farRoute;
    long farUntil;
    Vec3 farMoved;
    record Site(BlockPos pos, List<ItemStack> drops, long expires) { }
    final java.util.Deque<Site> sites = new java.util.ArrayDeque<>();
    /** A leaf of a tree between him and a drop, being broken out of the way. */
    BlockPos leaf;
    double leafBest;
    long leafProgress;
    final CompanionBlockBreaking leafBreaking;
    final Map<UUID, Integer> leavesCleared = new HashMap<>();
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
    boolean ours(ItemEntity item) {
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
        // The soil the column asked for is dug: the dig is over — it is no dirt order and waits for no other drop — and the pickup
        // raises the column. The wood gather the dig interrupted goes on after it.
        if (diggingForWay && (!owner.gatheringDirt || owner.temporaryPillar.soilCarried() >= waySoilNeeded)) {
            if (owner.gatheringDirt) { owner.gatheringDirt = false; owner.supportSoilTask = false; }
            diggingForWay = false; wayDigFor = null;
            if (woodWasRunning) { owner.gatheringLogs = true; owner.requestedLogs = woodRequested; owner.logsRemaining = woodRemaining; woodWasRunning = false; }
        }
        // A way raised for a drop that is already in his bag (or gone) comes down at once, whichever goal runs.
        if (wayFor != null && (!pending.contains(wayFor)
                || level.getEntity(wayFor) instanceof ItemEntity found && !found.blockPosition().equals(wayCell))) CompanionLootWay.finishWay(this);
        // gather_block and mine_obsidian take the drop of what they broke after stepping down their own column, dismantling it
        // behind them (PATH7): the chase walks to nothing while the column stands or comes down (canChase), so a drop below him
        // waits for the ground. What lies at his own level is taken from where he stands: a crown's leaf that fell on the trunk's
        // top is out of reach once he is down, and waiting for the descent would lose it (the owner, 19.11).
        while (!sites.isEmpty() && sites.peekFirst().expires < level.getGameTime()) sites.removeFirst();
        if (collecting && (owner.tickCount % 5 == 0 || level.getGameTime() <= rescanUntil)) discoverSurvivors(level);
        pending.removeIf(id -> gone(level, id));
        for (UUID id : Set.copyOf(pending)) {
            // The surviving entity of a vanilla item merge can have a different UUID. Keep
            // discovering our harvest for the whole task, including after walking back down.
            if (!(level.getEntity(id) instanceof ItemEntity item) || item.hasPickUpDelay()) continue;
            if (!touches(owner.position(), item)) continue;
            // A drop still falling falls to the ground and is taken from there; one resting on his own column falls with it.
            // A drop at rest on a block beside the column is no column's: a crown's leaf on the trunk's top is out of reach
            // once he is down, so it comes now (19.11).
            if (owner.work.holdsDropsForItsColumn()
                    && (!item.onGround() || owner.temporaryPillar.carries(item.getBoundingBox()) || !restsOnABlock(level, item))) continue;
            ItemStack offered = item.getItem().copy();
            // A sample order takes only the part it still lacks of the kind it names; the rest stays lying for anybody.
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
        if (owner.tickCount % 20 == 0) CompanionLootWay.giveUpIfBarren(this, level);
        // The drop a stair was built for is in the bag (or gone): the stair comes back now, even when no other drop keeps
        // the pickup goal running (the review, 411).
        if (owner.temporaryDescent.isActive() && !owner.temporaryDescent.isRecovering() && pending.isEmpty())
            owner.temporaryDescent.requestCleanup();
        owner.syncWorkState();
    }
    /**
     * Anything lying within reach goes into the bag as he passes, like a player's pickup: loot of a kill, what a creeper
     * blew out of the ground, crops washed away, a stack the player threw to him. Three things stay where they are: an
     * item aimed at somebody (the game lets only that one take it), a stack he threw himself, and his own harvest.
     * What fell out of the dead player is taken apart from the bag and given back to the player (CompanionPlayersThings).
     */
    void collectLoose(ServerLevel level) {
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
    /**
     * What may be taken as he passes: nothing aimed at somebody, not a stack he threw himself, not his own harvest, not the junk he
     * let go, and nothing an order said to leave lying («подбери всё, кроме лазурита», #236) — it waits for an order that names it.
     */
    void giveUpIfBarren(ServerLevel level) { CompanionLootWay.giveUpIfBarren(this, level); }
    /** A cell broken on a way (a self-rescue, a tunnel of the walk, a leaf). */
    void broke(BlockPos cell) { CompanionLootWay.broke(this, cell); }
    boolean isLoose(ItemEntity item) { return CompanionLootWay.isLoose(this, item); }
    /** Hands over what was stored: the pickup sound, the note in the log, and the rest of the stack left on the floor. */
    void takeFrom(ItemEntity item, ItemStack offered, int moved, boolean loose) {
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
    void noteBelonging(ServerLevel level, ItemEntity item, int moved, int left) {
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
    boolean hasPending() { return CompanionLootWay.hasPending(this); }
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
    boolean settling(ServerLevel level, UUID id, ItemEntity item) {
        long age = level.getGameTime() - born.getOrDefault(id, 0L);
        return item.hasPickUpDelay() && age < DELAY_LIMIT || age < SETTLE || retryAt.getOrDefault(id, 0L) > level.getGameTime();
    }
    /** Whether a drop is at rest on a block: its box may sit on a block's corner, not only in the cell it is over. */
    static boolean restsOnABlock(ServerLevel level, ItemEntity item) {
        var box = item.getBoundingBox();
        int below = (int)Math.floor(box.minY) - 1;
        if (Math.abs(box.minY - (below + 1)) > 0.2D) return false;
        for (int x = (int)Math.floor(box.minX); x <= (int)Math.floor(box.maxX); x++)
            for (int z = (int)Math.floor(box.minZ); z <= (int)Math.floor(box.maxZ); z++) {
                BlockPos pos = new BlockPos(x, below, z);
                if (level.getBlockState(pos).isFaceSturdy(level, pos, net.minecraft.core.Direction.UP)) return true;
            }
        return false;
    }
    /** A drop has this long to come to rest before «no way to it» is believed. */
    static final int SETTLE = 40;
    /**
     * The longest wait for a pickup delay to run out (it is ten ticks for a harvest drop, forty for a thrown one). A drop flushed into a
     * chunk nobody ticks hangs with its delay for ever (run m4b/lava: the work and the goal stood behind it for good); a drop let go here
     * is chased again as soon as the delay does run out.
     */
    static final int DELAY_LIMIT = 200;
    /** Where he stood when a drop was found out of reach: from four blocks away it gets another try. */
    final Map<UUID, BlockPos> unreachableFrom = new HashMap<>();
    /** The drop a way is being raised for and its cell, the shape of that way, and how many ways this drop has already been given. */
    UUID wayFor;
    BlockPos wayCell;
    boolean wayBridge;
    /** The way is a stair down of his own soil, not a column or a floor. */
    boolean wayDown;
    int wayTries;
    long wayAt;
    /** The drops whose way was a jump over a gap, said once each: a hop the route takes needs no block, and it is said as such. */
    final Set<UUID> jumpSaid = new HashSet<>();
    /** When another work's way first held the chase back: a way that stands too long must not hold the pickup for ever. */
    long wayBlockedAt;
    /** Ticks a way to one drop may take before it is given up, and how many ways one drop may be given (a column that came short). */
    static final int WAY_PATIENCE = 600, WAY_TRIES = 3;
    /** The soil for the column is being dug: the pickup waits for it, and what the dig interrupted comes back after it. */
    boolean diggingForWay;
    int waySoilNeeded;
    /** The drop the dug soil is for: the dig's own drops are fetched meanwhile, this one waits for the soil. */
    UUID wayDigFor;
    boolean woodWasRunning;
    int woodRequested, woodRemaining;

    /** Whether the pickup itself is raising a column or a floor to a drop: the chase goes on while it stands (canChase). */
    boolean raisingWay() { return wayFor != null; }

    /**
     * The drop still to be taken that lies on or above his feet: a column standing under him is the way to it, not in its way —
     * its top puts his body level with the drop (CompanionPillar.tickHeld). Null when every drop still to be taken lies below him:
     * that one waits for the ground, as before.
     */
    ItemEntity dropAtOrAbove() {
        if (!(owner.level() instanceof ServerLevel level)) return null;
        ItemEntity nearest = null;
        double best = Double.MAX_VALUE;
        for (UUID id : pending) {
            if (unreachable.contains(id) || !(level.getEntity(id) instanceof ItemEntity item) || !item.isAlive()) continue;
            if (item.blockPosition().getY() < owner.blockPosition().getY()) continue;
            double distance = owner.distanceToSqr(item);
            if (distance < best) { best = distance; nearest = item; }
        }
        return nearest;
    }

    /**
     * Whether a drop of his still to be taken lies below his feet, at rest: no column or floor brings it up to him where he stands —
     * it is taken from the ground below, and the way down is his own column's.
     */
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

    /**
     * Whether a drop of his that these items made still lies there for the pickup: pending, alive, not given up and not let lie,
     * and storable. What a work that broke a block asks before it takes the next one — a player picks up what he cut free first
     * (the owner, 1.12: «должен как сломает сразу идти подбирать»). A drop the pickup gave up, or one there is no room for, is
     * no reason to wait.
     */
    boolean stillLies(java.util.Collection<Item> items) {
        if (!(owner.level() instanceof ServerLevel level)) return false;
        for (UUID id : pending) {
            if (unreachable.contains(id) || shunned.getOrDefault(id, 0L) > level.getGameTime()) continue;
            if (!(level.getEntity(id) instanceof ItemEntity item) || !item.isAlive() || !items.contains(item.getItem().getItem())) continue;
            if (owner.canStoreDrops(List.of(item.getItem().copyWithCount(1)))) return true;
        }
        return false;
    }

    /**
     * Whether the drop still to be taken fell below his feet while his own column stands: nothing brings it to him here, so the
     * column is no obstacle — it is the way down to the drop, and comes down at once (the owner, 27.11: half a minute standing on
     * the column over a drop that lay below it).
     */
    boolean waitsBelowHisColumn() { return owner.temporaryPillar.isActive() && dropsBelow(); }

    void giveUpFromHere(ServerLevel level, UUID id) {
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
    void discoverSurvivors(ServerLevel level) {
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
        if (owner.level() instanceof ServerLevel level) leaveToFoes(level);
        if (!hasPending() || !owner.canCollectItems() || owner.isRecoveringSupports() || owner.isRecoveringBridge()
                || owner.isRecoveringDescent()) return false;
        if (!(owner.level() instanceof ServerLevel level)) return false;
        // The soil for the column is dug: the drops the dig leaves are fetched meanwhile, the column's own drop waits for the soil.
        if (diggingForWay) {
            for (UUID id : pending) if (!id.equals(wayDigFor) && chaseable(level, id)) return true;
            return false;
        }
        // A floor across a gap stands under his feet: the drops on the far bank are walked to over it (PATH7, #105).
        // A column the pickup itself raised for a drop is no reason to stop the chase: it is the way to it (owner, 24.11).
        boolean ownWay = raisingWay();
        // A column that stands under a drop it was the way to keeps the chase off (the pickup takes it from the top); a column
        // that stands too long, as after a mine whose drop fell below it, gives the drop to the chase, walked to from where it
        // lies (the owner, 27.11: five minutes on top of a column over a drop below it). A column that was only planned for a
        // block the walk came at is no column at all (CompanionPillar.forgetPlan), so it is no wait either.
        // A floor of his own under him is his way, not another work's: the chase walks over it at once (the owner, 3.12: half a
        // minute standing on the last cell of his own floor while the pickup read it as somebody else's way still being laid).
        // A floor being taken back is the one way that still holds the chase off — and that is the gate above, isRecoveringBridge.
        boolean otherWay = !ownWay && owner.temporaryPillar.isActive() && !owner.temporaryPillar.leftStanding()
                && owner.temporaryPillar.isUnderHim();
        // A drop that fell below his feet while his own column stands is no reason to wait: the column is the way down to it, and
        // comes down now — the drop is taken from the ground (the owner, 27.11: half a minute standing over a drop below him).
        if (otherWay && owner.temporaryPillar.isActive() && dropsBelow()) {
            if (!owner.temporaryPillar.isRecovering()) owner.temporaryPillar.requestCleanup();
            return false;
        }
        if (otherWay) {
            if (wayBlockedAt == 0) wayBlockedAt = level.getGameTime();
            if (level.getGameTime() - wayBlockedAt <= WAY_PATIENCE) return false;
        } else wayBlockedAt = 0;
        if (owner.isSwingingAtBlock() || foeOnHim() || owner.combat.waitsForDrops() || owner.creeperGuard.nearby(CREEPER_NEAR)
                || !owner.combat.unarmedOnTask() && owner.combat.danger.retreats(false)) return false;
        // On a trip at the cave's very low health the turn is the trip's: its danger check sends him up (a blast's drop held it ~30 ticks while a
        // skeleton came, ticket 138), or he eats and the drop waits; a chase would walk him off. Nor while the retreat is on its way up, mended by
        // a meal on it or not: the chase walked him back to the drop. Only in the trip's own phase: a trip ended in packing up its bench waits on it.
        CompanionWork w = owner.work;
        if (w.phase == CompanionWork.Phase.EXPEDITION && (w.expedition.fleeing() || w.expedition.active() && owner.getHealth() <= CompanionCaveSense.HEALTH_VERY)) return false;
        return true;
    }
    /** Something to go for now, and nothing against it. */
    boolean chases() { return CompanionLootWay.chases(this); }

    /** The pickup shares the melee goal's priority: once it runs it keeps him walking after a drop while the foe he is fighting strikes. */
    boolean foeOnHim() {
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
            // The drop the stair was built for is gone (picked on the way or touched): the stair comes back, never stays
            // standing with him counted busy (the review, 411).
            if (owner.temporaryDescent.isActive() && !owner.temporaryDescent.isRecovering()) owner.temporaryDescent.requestCleanup();
            return;
        }
        // A stair down is his way to this drop: while it stands and is not recovering, its own steps carry him down. The
        // chase's ordinary route would otherwise walk off the half-built stair onto a floor cell and skip the steps below
        // (the review, 411).
        if (owner.temporaryDescent.isActive() && !owner.temporaryDescent.isRecovering()) {
            owner.workStatus("Спускаюсь к выпавшему.");
            owner.getLookControl().setLookAt(target.getX(), target.getY(), target.getZ());
            if (touches(owner.position(), target)) { owner.work.route.stop(); return; }
            CompanionDescent.Outcome down = owner.temporaryDescent.tickTowardCell(target.blockPosition());
            if (down == CompanionDescent.Outcome.WORKING) { lastProgress = level.getGameTime(); path = null; return; }
            if (down == CompanionDescent.Outcome.READY) { path = null; owner.work.route.stop(); return; }
        }
        // The drop the way was raised for is in his bag (or gone): the column comes down and the soil with it.
        if (wayFor != null && !pending.contains(wayFor)) CompanionLootWay.finishWay(this);
        // The way the pickup raised for this drop is ticked every tick — a column's jump and a floor's cells are per-tick work — and
        // its climb is progress: the chase does not drop the drop for standing under the column.
        if (wayFor != null && wayCell != null && wayCell.equals(target.blockPosition())) {
            lastProgress = level.getGameTime(); attempts.remove(target.getUUID());
            if (CompanionLootWay.raiseWay(this, level, target)) { path = null; pickupPoint = null; return; }
            giveUpFromHere(level, target.getUUID());
            target = null; path = null; owner.work.route.stop(); return;
        }
        // The column of loose blocks above a dug cell is still coming down: whoever walks in for the drop is buried in it,
        // and so is whoever cuts across that cell on his way to a drop pushed out beside it. He waits where he stands.
        if (holdForFall(level)) { owner.work.route.stop(); lastProgress = level.getGameTime(); return; }
        owner.movementIntent(target.blockPosition());
        if (leaf != null) { CompanionLootWay.clearLeaf(this, level); return; }
        owner.workStatus("Подбираю добытые вещи.");
        owner.getLookControl().setLookAt(target.getX(), target.getY(), target.getZ());
        double distance = owner.distanceToSqr(target);
        if (distance + .05 < bestDistance) { bestDistance = distance; lastProgress = level.getGameTime(); }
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
        if (touches(owner.position(), target)) { owner.work.route.stop(); return; }
        // A drop in a hole on the bed: the float holds him over it, he dives (CompanionDiveDig).
        if (owner.work.dive.fetch(target)) { lastProgress = level.getGameTime(); path = null; return; }
        // A drop resting above him is reached at the top of a jump, as a player does: at the apex his hand is at it, and the
        // drop is his — no column raised for the gold ore of a portal's top corner on the obsidian under it (30.11).
        if (jumpFor(owner.position(), target.getBoundingBox())) {
            if (owner.onGround()) owner.getJumpControl().jump();
            else { owner.work.route.stop(); return; }
        }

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
            owner.getMoveControl().setWantedPosition(pickupPoint.x, pickupPoint.y, pickupPoint.z, .65);
            return;
        }
        if ((path == null || owner.work.route.legOver()) && level.getGameTime() >= nextRoute) {
            nextRoute = level.getGameTime() + 5; routedItem = target.position();
            Set<BlockPos> feet = new HashSet<>(); BlockPos center = target.blockPosition();
            Map<BlockPos, Vec3> points = new HashMap<>();
            // From two below (a drop on a ledge at head height) to one above (a drop in a dip). A drop in the water is
            // taken from its own cell: the swimmer's stand there, and a route from the top of the water column can reach it.
            // A cell below it is no use to the swimmer: the search starts at the surface and does not go down the water.
            // Three below too: the drop of a portal's top corner rests on the obsidian three over the ground, and the ground cell
            // is the stand he jumps from for it (the owner, 1.12: «подойти ближе и прыгнуть, чтобы блок засосался»). Only the
            // cells the jump or the touch really reaches are kept below, so a drop higher than a jump still gets its own way.
            for (int dy = target.isInWater() ? 0 : -3; dy <= 1; dy++) for (int ox = -1; ox <= 1; ox++) for (int oz = -1; oz <= 1; oz++) {
                BlockPos spot = center.offset(ox, dy, oz);
                // The drop pushed out of a landed block lies clear, while the cell it came from still has the rest of the
                // column in the air over it: no stand there.
                if (!CompanionMiningNavigation.pickupStand(owner, spot) || CompanionLootWay.fallingInto(this, level, new AABB(spot), spot)) continue;
                var standing = Vec3.atBottomCenterOf(spot);
                var toward = target.position().subtract(standing).multiply(1, 0, 1).normalize().scale(.3);
                // A reachable adjacent cell can still be outside pickup range. Route to a point
                // from which the actual proximity check succeeds. At a ledge, lean toward the
                // item within the standing cell so the eye ray clears the edge above the drop.
                for (var point : new Vec3[]{standing, standing.add(toward)}) {
                    // A stand he can jump from is a stand: a drop resting three above the ground is taken at the top of a jump,
                    // not by raising a column for it (the gold ore of a portal's top corner on the obsidian under it, 30.11).
                    if ((touches(point, target) || jumpFor(point, target.getBoundingBox()))
                            && level.noCollision(owner, owner.getBoundingBox().move(point.subtract(owner.position())))) {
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
            // A hop over a pit is a way of its own, and it is said as such: no block is laid for a drop beyond the corner of his
            // own floor, and the player reads the jump instead of a silent walk (the owner, 3.12). Said once for the drop.
            if (path != null && path.canReach() && !jumpSaid.contains(target.getUUID()) && CompanionLootWay.jumped(this, level, path)) {
                jumpSaid.add(target.getUUID());
                CompanionLootWay.sayWay(this, target, "jump", 0, 0, "прыжок через провал");
            }
            // Marathon 23.10: drops in crevices of a ravine got three tries of standing a second or two each, though from here
            // there was no way to them at all. A drop at rest with no cell to take it from, or no route to one, is given up
            // from this spot at once; walking four blocks away gives it another chance.
            boolean atRest = (target.onGround() || target.isInWater()) && !target.hasPickUpDelay()
                    && level.getGameTime() - born.getOrDefault(target.getUUID(), 0L) >= SETTLE;
            // A drop in the water may still be rising to the surface or drifting with the current: no cell to take it
            // from now is no verdict on it yet — the attempts above give it up only if it really stays out of reach.
            dev.aicompanion.AICompanionMod.LOGGER.debug("pickup route target={} feet={} path={} reach={} atRest={} me={} d={} why={} cells={}",
                    target.blockPosition().toShortString(), feet.size(), path != null, path != null && path.canReach(), atRest,
                    owner.blockPosition().toShortString(), Math.sqrt(owner.distanceToSqr(target)), reach == null ? "-" : reach.reason(), feet);
            if (atRest && !target.isInWater() && (path == null || !path.canReach())) {
                // A drop in a pocket under the leaves of a bush or a crown: a player breaks a leaf or two and takes it (marathon
                // 23.10, «долина»: a log fell into a dip under a bush, the leaves shut every cell he could take it from).
                BlockPos blocking = leavesCleared.getOrDefault(target.getUUID(), 0) < LEAVES_PER_DROP ? CompanionLootWay.leafInTheWay(this, level, target) : null;
                if (blocking != null) {
                    leaf = blocking; leavesCleared.merge(target.getUUID(), 1, Integer::sum);
                    leafBest = owner.distanceToSqr(leaf.getCenter()); leafProgress = level.getGameTime();
                    path = null; owner.work.route.stop(); return;
                }
                // A drop below him that no walk reaches is his own stair down to it (PATH7, #105): cells of his soil laid one
                // below and one aside, he steps down to the drop, and the way back takes every cell up again. Only when no stair
                // can be laid is the drop given up (the owner, 12.12: a leaf thirty below the platform was «no way to it»).
                CompanionDescent.Outcome down = owner.temporaryDescent.tickTowardCell(target.blockPosition());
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
            if (owner.work.expedition.active() && path != null && path.canReach() && CompanionLootWay.rubble(target.getItem()) && CompanionMiningNavigation.drops(owner, path)) {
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
    void dropLeaf() { if (leaf != null) { leaf = null; leafBreaking.reset(); owner.putToolAway(); } }

    static final int LEAVES_PER_DROP = 6;
    /** Where a leaf in the way is broken from: within reach and sight, off its own cell. */
    static final CompanionRoute.Need LEAF_STAND = new CompanionRoute.Need(3.5, false, true, false);
    /** Leaves that grew on a tree; those a player set (persistent) are his, not in the way. */
    static boolean naturalLeaves(net.minecraft.world.level.block.state.BlockState state) {
        return state.is(net.minecraft.tags.BlockTags.LEAVES) && state.hasProperty(net.minecraft.world.level.block.LeavesBlock.PERSISTENT)
                && !state.getValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT);
    }
    static boolean sturdyBelow(ServerLevel level, BlockPos cell) {
        return level.getBlockState(cell.below()).isFaceSturdy(level, cell.below(), net.minecraft.core.Direction.UP);
    }
    /** Free for the body, or only natural leaves in it. */
    static boolean open(ServerLevel level, BlockPos cell) {
        var state = level.getBlockState(cell);
        return naturalLeaves(state) || state.getCollisionShape(level, cell).isEmpty() && level.getFluidState(cell).isEmpty();
    }
    boolean gone(ServerLevel level, UUID id) {
        var item = level.getEntity(id);
        return item == null ? level.getGameTime() - born.getOrDefault(id, 0L) > 5 : !item.isAlive() || item.getPersistentData().getBoolean(CompanionPickUp.LEFT);
    }
    /**
     * Like a player's pickup (Player.aiStep): the item touches the body widened by one block sideways and half a block up and
     * down. So a drop in a wall pocket or on the ledge at head height is taken from below it (marathon 23.10: the stone mined
     * in a ravine wall lay two blocks over his feet and was «out of reach» for a rule of a block and a half). The box is that
     * of a body standing at {@code at}; a full block between them leaves no overlap, as for the player.
     */
    boolean touches(Vec3 at, ItemEntity item) { return touches(at, item.getBoundingBox()); }

    /** The same box against a cell: a way that promises a cell promises a pickup ({@link CompanionMiningNavigation#touchesCell}). */
    boolean touches(Vec3 at, AABB box) {
        return owner.getBoundingBox().move(at.subtract(owner.position())).inflate(1, .5, 1).intersects(box);
    }

    /**
     * A drop resting above him — the gold ore of a portal's top corner falls onto the obsidian under it, three over the
     * ground — is reached by a jump, as a player does, not by waiting for it to be sucked in (the owner's two portals, 30.11).
     * True when it is above his feet and within the hand's reach one across at most; the jump lifts him into it.
     */
    boolean jumpFor(Vec3 at, AABB box) {
        double up = box.minY - at.y;
        if (up <= .5 || up > 3.2) return false;
        return Math.abs(box.getCenter().x - at.x) <= 1.2 && Math.abs(box.getCenter().z - at.z) <= 1.2;
    }
    int collectedLogs() { return collectedLogs; }
    int collectedStone() { return collectedStone; }
    int collectedSoil() { return collectedSoil; }
    int incomingLogs() { return incoming(stack -> stack.is(ItemTags.LOGS)); }
    int incomingSoil() { return incoming(CompanionTools::soilItem); }
    /** Picked up of one ground, loose or soil. */
    int collected(CompanionGround ground) { return ground == CompanionGround.SOIL ? collectedSoil : collectedLoose[ground.ordinal()]; }
    /** What a gather order counts as its progress; -1 for an order with no measurable stock. */
    int collected(String action) { return CompanionLootWay.collected(this, action); }
    int collectedLoose() { int total = 0; for (CompanionGround ground : CompanionGround.values()) if (ground.isLoose()) total += collectedLoose[ground.ordinal()]; return total; }
    int incoming(CompanionGround ground) { return incoming(ground::counts); }
    int incoming(java.util.function.Predicate<ItemStack> matches) {
        if (!(owner.level() instanceof ServerLevel level)) return 0;
        int amount = 0;
        for (UUID id : pending) if (!unreachable.contains(id) && leftToFoes.getOrDefault(id, 0L) <= level.getGameTime() && level.getEntity(id) instanceof ItemEntity item && item.isAlive() && matches.test(item.getItem())) amount += item.getItem().getCount();
        return amount;
    }
    static final int FALL_SCAN = 8;

    /** A tall column comes down block by block, a few seconds for a desert one; past this the wait is a false alarm and the stuck detector takes over. */
    static final int FALL_HOLD_LIMIT = 200;
    UUID heldTarget;
    int heldTicks;

    /** The wait for a falling column, bounded per drop: it never holds one forever. */
    boolean holdForFall(ServerLevel level) {
        if (!fallingOver(level, target) && !CompanionLootWay.fallingNearby(this, level)) return false;
        if (!target.getUUID().equals(heldTarget)) { heldTarget = target.getUUID(); heldTicks = 0; }
        return ++heldTicks <= FALL_HOLD_LIMIT;
    }

    boolean fallingOver(ServerLevel level, ItemEntity item) {
        return CompanionLootWay.fallingInto(this, level, item.getBoundingBox().inflate(.5, 0, .5), item.blockPosition());
    }




    boolean chaseable(ServerLevel level, UUID id) {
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
                && !CompanionLootWay.rubbleFarBelow(this, item) && !CompanionLootWay.behindThePlug(this, item)
                && hasRoomFor(item);
    }
    static final int RUBBLE_DEPTH = 3;
    /** What fell out of the dead player is kept apart from the bag, a full one too. */
    boolean hasRoomFor(ItemEntity item) { return item.getPersistentData().getBoolean(CompanionPlayersThings.MARK) || owner.canStoreDrops(List.of(item.getItem().copyWithCount(1))); }
    /**
     * Carrying things to the player he takes up only drops within this of him: run s7/void (r4a8), out of the mine with the diamond, his harvest left
     * down the shaft led the give back down it, round and round, until he stuck there. The drops stay pending, for after the give.
     */
    static final double GIVE_REACH = 8;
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
    final Map<UUID, Long> reclaimedAt = new HashMap<>();
    /** What lies round him with his tag on it, as far off as his pickup looks. */
    List<ItemEntity> tagged() {
        return owner.level().getEntitiesOfClass(ItemEntity.class, owner.getBoundingBox().inflate(32), item -> item.getPersistentData().hasUUID(HARVESTER)
                && owner.getUUID().equals(item.getPersistentData().getUUID(HARVESTER)));
    }
    /** His tag comes off it for good. True: it was still his to go for. */
    boolean untag(ItemEntity item) {
        item.getPersistentData().remove(HARVESTER);
        return !item.getPersistentData().getBoolean(CompanionPickUp.LEFT) && !unreachable.contains(item.getUUID()) && !CompanionLootWay.underPlug(this, item);
    }
    /** Drops left lying until the given game time (a creeper that will not leave them): not chased, and the work does not wait for them. */
    final Map<UUID, Long> shunned = new HashMap<>();
    boolean letLie(ServerLevel level, UUID id) { return Math.max(shunned.getOrDefault(id, 0L), leftToFoes.getOrDefault(id, 0L)) > level.getGameTime(); }
    void shun(long until) { for (UUID id : pending) shunned.put(id, until); pause(); }
    /** One drop of his left lying until the given game time; the others are his pickup as before. */
    void shun(UUID id, long until) { shunned.put(id, until); }
    void beginCollection() { collecting = true; shunned.clear(); leavesCleared.clear(); unreachable.clear(); unreachableFrom.clear(); attempts.clear(); retryAt.clear(); jumpSaid.clear(); wayTries = 0; }
    void resumeCollection() { collecting = true; }
    void cancel() { collecting = false; shunned.clear(); leftToFoes.clear(); leavesCleared.clear(); pending.clear(); unreachable.clear(); unreachableFrom.clear(); born.clear(); attempts.clear(); retryAt.clear(); jumpSaid.clear(); sites.clear(); rescanUntil = 0; wayTries = 0; diggingForWay = false; wayDigFor = null; CompanionLootWay.finishWay(this); pause(); }
}
