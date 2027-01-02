package dev.aicompanion.entity;

import dev.aicompanion.entity.CompanionBuildSummary.Row;
import dev.aicompanion.entity.CompanionBuildPlacement.Preview;
import dev.aicompanion.entity.CompanionBuildPlacement.Site;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Rotation;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Confirmed sites outlive queue entries. Only the live job owns tools, scaffolding and inventory. */
public final class CompanionBuildPlans {
    public static final int MIN_CHEST_RADIUS = 1, DEFAULT_CHEST_RADIUS = 64, MAX_CHEST_RADIUS = 128;
    static final String KEY = "ConstructionSites";
    private record Location(String dimension, Site site) {
        CompoundTag save() {
            CompoundTag data = new CompoundTag();
            data.putString("Dimension", dimension);
            data.putString("Site", site.item());
            return data;
        }
    }
    public record Snapshot(List<Board> boards, Map<Site, CompanionBuildStand> leftovers) { }
    public record Board(Site site, boolean active, Preview preview, List<Row> rows, Set<BlockPos> hidden) { }

    private static final class Plan {
        CompanionSiteChest chest;
        final CompanionBuildEdits edits = new CompanionBuildEdits();
        int total;
        BitSet placed = new BitSet();
        CompoundTag woods = new CompoundTag();
        Map<Item, Integer> needs;
        final CompanionBuildBrings brings = new CompanionBuildBrings();
    }

    private final Map<Location, Plan> plans = new LinkedHashMap<>();
    private final Map<Location, CompanionSiteChest> leftovers = new LinkedHashMap<>();
    private final CompanionEntity owner;
    private final CompanionBuildStorage storage;
    private String interrupted;
    private boolean restartSent;
    /** Of the building the player looks at in the catalogue. */
    final CompanionBuildBrings catalogue = new CompanionBuildBrings();
    private boolean acceptPlayerBlocks = true;
    private boolean useChests = true;
    private int chestRadius = DEFAULT_CHEST_RADIUS;
    /** The player's switch: panes and glass for windows are made of sand (CompanionHouseWindows, CompanionHouseMaterials). */
    boolean makesGlass = true;

    CompanionBuildPlans(CompanionEntity owner) {
        this.owner = owner;
        storage = new CompanionBuildStorage(owner);
    }

    private String dimension() { return owner.level().dimension().location().toString(); }
    private Location key(Site site) { return new Location(dimension(), site); }

    void confirm(Site site) { plans.putIfAbsent(key(site), new Plan()); }

    /** How often the materials of the site were planned, for the test of what a board costs. */
    int planned(Site site) { return plans.get(key(site)).brings.planned; }

    boolean contains(Site site) { return plans.containsKey(key(site)); }

    /** The sites of this dimension, the nearest to him first. A finished or cancelled building has none, so each is still to be built. */
    List<Site> unfinished() {
        return plans.keySet().stream().filter(location -> location.dimension().equals(dimension())).map(Location::site)
                .sorted(java.util.Comparator.comparingDouble(site -> site.corner().distSqr(owner.blockPosition()))).toList();
    }

    /** The client may still be waiting for its list of sites. Match solid cells, including both halves of beds and doors. */
    boolean overlaps(ServerLevel level, BlockPos corner, CompanionTemplates.Loaded read) {
        for (var entry : plans.entrySet()) {
            var location = entry.getKey();
            if (location.dimension().equals(dimension()) && entry.getValue().edits.overlaps(level, location.site(), corner, read))
                return true;
        }
        return false;
    }

    /** An incidental path light must not turn into an obstruction when a planned building resumes. */
    boolean occupied(BlockPos pos) { return occupied(pos, 1, 1, 1); }

    /** The same of a box: what is built in it would leave the planned building unfinished for good. */
    boolean occupied(BlockPos corner, int width, int height, int depth) {
        for (var location : plans.keySet())
            if (location.dimension().equals(dimension()) && location.site().intersects(corner, width, height, depth)) return true;
        return false;
    }

    public static void siteChests(CompanionEntity owner, boolean enabled, int radius) {
        var saved = owner.work.buildPlans;
        int limit = Math.clamp(radius, MIN_CHEST_RADIUS, MAX_CHEST_RADIUS);
        if (saved.useChests == enabled && saved.chestRadius == limit) return;
        saved.useChests = enabled;
        saved.chestRadius = limit;
        // Discard a pending trip if its chest may now be outside the search area.
        saved.storage.reset();
        if (!enabled) {
            for (var plan : saved.plans.values()) if (plan.chest != null) plan.chest.stopWalking();
        }
    }

    int chestRadius() { return chestRadius; }

    public static void makeGlass(CompanionEntity owner, boolean enabled) { owner.work.buildPlans.makesGlass = enabled; }

    /** The plank house has no confirmed site, so its windows take from the chests round it by the same rules. */
    CompanionHouse.Result fetchNearby(ServerLevel level, BlockPos center, Map<Item, Integer> need) {
        return useChests ? storage.fetch(level, center, need, chestRadius) : null;
    }

    void resetNearby() { storage.reset(); }

    boolean hasChest(Site site) { return useChests && contains(site); }

    boolean recordedStep(Site site, int index, BlockPos pos) {
        var plan = plans.get(key(site));
        return plan != null && plan.placed.get(index) && !plan.edits.playerBlock(pos.subtract(site.corner()));
    }

    boolean accessible(Site site, CompanionSiteChest chest) {
        var plan = plans.get(key(site));
        return useChests && (plan != null && plan.chest == chest || leftovers.get(key(site)) == chest);
    }

    boolean hasLeftovers(Site site) { return leftovers.containsKey(key(site)); }

    void closed(Site site, CompanionSiteChest chest) {
        if (chest.isEmpty()) leftovers.remove(key(site), chest);
    }

    public static boolean openChest(ServerPlayer player, Site site) {
        var owner = CompanionEvents.getOwnedCompanion(player);
        if (owner == null || player.level() != owner.level()) return false;
        var saved = owner.work.buildPlans;
        if (!saved.useChests) return false;
        var location = saved.key(site);
        var plan = saved.plans.get(location);
        if (plan == null) {
            var chest = saved.leftovers.get(location);
            return chest != null && chest.open(player);
        }
        if (plan.chest == null) plan.chest = new CompanionSiteChest(owner, site);
        return plan.chest.open(player);
    }

    boolean fetching() {
        return useChests && (storage.fetching() || plans.values().stream().anyMatch(plan -> plan.chest != null && plan.chest.approaching()));
    }

    private Map<Item, Integer> missing(CompanionHouse house) {
        var need = house.order.shipment();
        need.replaceAll((item, amount) -> amount - CompanionBuildSummary.carried(owner, item));
        need.values().removeIf(amount -> amount <= 0);
        return need;
    }

    /** A remembered bench in a previous house is irrelevant when the chest supplied finished blocks. */
    boolean needsBench(ServerLevel level, CompanionHouse house) {
        if (house.multiLoad() && !house.skipAffordable && house.order.anyBuildable()) return false;
        // Panes he is to make are no errand to a bench before their glass is in the bag.
        boolean noGlass = makesGlass && CompanionBuildSummary.carried(owner, Items.GLASS) < 6;
        return missing(house).keySet().stream().anyMatch(item -> !(noGlass && item == Items.GLASS_PANE) && CompanionCrafting.needsBench(level, item));
    }

    CompanionHouse.Result fetch(ServerLevel level, CompanionHouse house) {
        var plan = plans.get(key(house.siteId()));
        if (!useChests || plan == null) return null;
        var need = missing(house);
        if (plan.chest != null && !storage.fetching()) {
            var delivery = plan.chest.fetch(level, need);
            if (delivery != null) return delivery;
        }
        return storage.fetch(level, house, need, chestRadius);
    }

    private void finish(Site site) {
        var plan = detach(site);
        if (plan != null && owner.getOwnerId() != null) {
            var player = owner.getOwnerPlayer();
            if (player != null && player.level() == owner.level())
                dev.aicompanion.dream.Dreams.built(player, site, plan.edits.steps().cardinality());
        }
        if (plan == null || plan.chest == null) return;
        plan.chest.stopWalking();
        if (plan.chest.isEmpty()) plan.chest.release((ServerLevel) owner.level());
        else leftovers.put(key(site), plan.chest);
    }

    private Plan detach(Site site) {
        if (site.item().equals(interrupted)) interrupted = null;
        return plans.remove(key(site));
    }

    public static void acceptPlayerBlocks(CompanionEntity owner, boolean enabled) {
        var saved = owner.work.buildPlans;
        if (saved.acceptPlayerBlocks == enabled) return;
        saved.acceptPlayerBlocks = enabled;
        if (owner.level() instanceof ServerLevel level) saved.plans.forEach((location, plan) -> {
            if (location.dimension().equals(saved.dimension())) saved.refresh(level, location.site(), plan);
        });
    }

    /** BreakEvent fires before the block is gone. Invalidate now and check the world on the next board read. */
    public static void onBlockBroken(net.neoforged.neoforge.event.level.BlockEvent.BreakEvent event) {
        if (event.isCanceled() || !(event.getPlayer() instanceof ServerPlayer player)
                || player instanceof net.neoforged.neoforge.common.util.FakePlayer || !(event.getLevel() instanceof ServerLevel level)) return;
        var owner = CompanionEvents.loadedCompanion(level, player.getUUID(), null);
        if (owner != null) owner.work.buildPlans.breakingBlock(event.getPos());
    }

    public static void onBlockPlaced(net.neoforged.neoforge.event.level.BlockEvent.EntityPlaceEvent event) {
        if (event.isCanceled() || !(event.getEntity() instanceof ServerPlayer player)
                || player instanceof net.neoforged.neoforge.common.util.FakePlayer || !(event.getLevel() instanceof ServerLevel level)) return;
        var owner = CompanionEvents.loadedCompanion(level, player.getUUID(), null);
        if (owner == null) return;
        if (event instanceof net.neoforged.neoforge.event.level.BlockEvent.EntityMultiPlaceEvent multi) {
            for (var snapshot : multi.getReplacedBlockSnapshots()) owner.work.buildPlans.placed(level, snapshot.getPos());
        } else owner.work.buildPlans.placed(level, event.getPos());
    }

    void breakingBlock(BlockPos pos) {
        plans.forEach((location, plan) -> {
            if (location.dimension().equals(dimension()) && location.site().contains(pos)) {
                plan.needs = null;
            }
        });
    }

    void placed(ServerLevel level, BlockPos pos) {
        // Even in strict mode a player's stair must never be lifted as our own.
        if (plans.isEmpty() || owner.level() != level) return;
        plans.forEach((location, plan) -> {
            if (location.dimension().equals(dimension()) && plan.edits.record(level, location.site(), pos))
                refresh(level, location.site(), plan);
        });
    }

    private void refresh(ServerLevel level, Site site, Plan plan) {
        var previous = plan.edits.steps();
        if (!plan.edits.refresh(level, site, acceptPlayerBlocks)) return;
        plan.placed.andNot(previous);
        plan.placed.andNot(plan.edits.steps());
        plan.needs = null;
        var house = owner.work.building();
        if (house != null && house.sited() && site.equals(house.siteId())) house.playerEdited(previous, plan.edits.steps());
    }

    CompanionBuildEdits edits(ServerLevel level, Site site) {
        Plan plan = plans.get(key(site));
        if (plan == null) return null;
        refresh(level, site, plan);
        return plan.edits;
    }

    void pauseWork(CompanionHouse house) {
        interrupted = null;
        if (!house.sited()) return;
        storage.reset();
        var plan = plans.get(key(house.siteId()));
        if (plan != null && plan.chest != null) plan.chest.stopWalking();
        remember(house);
    }

    private void remember(CompanionHouse house) {
        if (!house.sited()) return;
        var plan = plans.get(key(house.siteId()));
        if (plan == null || house.total == 0) return;
        plan.total = house.total;
        plan.placed = (BitSet) house.placed.clone();
        plan.placed.andNot(plan.edits.steps());
        plan.woods = house.materials.save();
        plan.needs = null;
    }

    /** The normal preparation pass checks the saved cells against the real world before resuming. */
    void restore(CompanionHouse house, Site site) {
        if (site == null || house.sited() || !house.building().name().equals(site.name())) return;
        var plan = plans.get(key(site));
        if (plan == null || plan.total == 0) return;
        house.base = site.corner();
        house.rotation = Rotation.values()[site.rotation()];
        house.total = plan.total;
        house.placed.or(plan.placed);
        house.materials.load(plan.woods);
    }

    void finish(CompanionHouse house) {
        if (house.sited() && !house.blocksLeft()) finish(house.siteId());
    }

    public static boolean pause(ServerPlayer player, Site site) {
        return stop(player, site, CompanionBuildPlacement.PAUSED);
    }

    private static boolean stop(ServerPlayer player, Site site, String reason) {
        var owner = CompanionEvents.getOwnedCompanion(player);
        if (owner == null || owner.level() != player.level() || !owner.work.buildPlans.contains(site)) return false;
        if (site.item().equals(owner.work.buildPlans.interrupted)) owner.work.buildPlans.interrupted = null;
        if (site.equals(CompanionBuildPlacement.activeSite(player))) {
            owner.work.templateHouse.stopReason = reason;
            owner.stopGathering();
        }
        return true;
    }

    public static boolean remove(ServerPlayer player, Site site) {
        var owner = CompanionEvents.getOwnedCompanion(player);
        if (owner == null || !stop(player, site, dev.aicompanion.CompanionPlanText.CANCELLED)) return false;
        var saved = owner.work.buildPlans;
        owner.work.templateHouse.forgetSite(site);
        var plan = saved.detach(site);
        if (plan != null && plan.chest != null) plan.chest.release(player.serverLevel());
        return true;
    }

    public static Snapshot snapshot(ServerPlayer player, Set<Site> known) {
        var owner = CompanionEvents.getOwnedCompanion(player);
        if (owner == null || owner.level() != player.level()) return null;
        var boards = read(player, known, owner);
        var saved = owner.work.buildPlans;
        if (!saved.useChests || saved.leftovers.isEmpty()) return new Snapshot(boards, Map.of());
        Map<Site, CompanionBuildStand> nearby = new LinkedHashMap<>();
        saved.leftovers.forEach((location, chest) -> {
            var site = location.site();
            if (!location.dimension().equals(saved.dimension()) || site.corner().distSqr(player.blockPosition()) > 112 * 112
                    || !player.serverLevel().hasChunkAt(site.corner())) return;
            var stand = chest.stand(player.serverLevel());
            if (stand != null) nearby.put(site, stand);
        });
        return new Snapshot(boards, Map.copyOf(nearby));
    }

    /** One server read for all boards. Send geometry only for a client that has not baked it yet. */
    public static List<Board> read(ServerPlayer player, Set<Site> known) {
        var owner = CompanionEvents.getOwnedCompanion(player);
        return owner == null || owner.level() != player.level() ? null : read(player, known, owner);
    }

    private static List<Board> read(ServerPlayer player, Set<Site> known, CompanionEntity owner) {
        var saved = owner.work.buildPlans;
        if (saved.plans.isEmpty()) return List.of();
        var active = CompanionBuildPlacement.activeSite(player);
        List<Board> result = new ArrayList<>();
        List<Site> finished = new ArrayList<>();
        for (var entry : saved.plans.entrySet()) {
            if (!entry.getKey().dimension().equals(saved.dimension())) continue;
            Site site = entry.getKey().site();
            boolean building = site.equals(active);
            boolean nearby = site.corner().distSqr(player.blockPosition()) <= 112 * 112;
            Preview preview = !nearby || known.contains(site) ? null
                    : CompanionBuildPlacement.preview(player.serverLevel(), site.name(), site.rotation());
            List<Row> rows = null;
            if (nearby) {
                saved.refresh(player.serverLevel(), site, entry.getValue());
                var house = owner.work.building();
                if (building && !house.steps.isEmpty()) rows = CompanionBuildPlacement.remaining(player, site);
                else rows = saved.materials(player.serverLevel(), site, entry.getValue());
                if (!building && rows != null && rows.isEmpty() && saved.complete(player.serverLevel(), site, entry.getValue())) {
                    finished.add(site);
                    continue;
                }
            }
            result.add(new Board(site, building, preview, rows, entry.getValue().edits.hidden()));
        }
        finished.forEach(saved::finish);
        return List.copyOf(result);
    }

    /** A player may finish a paused site. Verify the actual building before retiring its board. */
    private boolean complete(ServerLevel level, Site site, Plan plan) {
        var read = CompanionTemplates.load(level, CompanionVillageBuildings.find(site.name()), Rotation.values()[site.rotation()]);
        if (read == null || read.cells().isEmpty()) return false;
        var materials = new CompanionHouseMaterials(owner);
        materials.load(plan.woods);
        var house = owner.work.templateHouse;
        for (int i = 0; i < read.cells().size(); i++) {
            var cell = read.cells().get(i);
            var pos = site.corner().offset(cell.rel());
            if (!level.hasChunkAt(pos)) return false;
            if (plan.edits.steps().get(i)) continue;
            var step = new CompanionHouse.Step(pos, materials.adapt(cell.state()), cell.stage());
            if (step.second() != null && !level.hasChunkAt(step.second()) || !house.site.matches(level, step)) return false;
        }
        if (house.sited() && site.equals(house.siteId())) house.placed.set(0, read.cells().size());
        return true;
    }

    private List<Row> materials(ServerLevel level, Site site, Plan plan) {
        // No forest search or recipe planning on every refresh of a waiting site's inventory.
        if (plan.needs == null) {
            var building = CompanionVillageBuildings.find(site.name());
            if (building == null) return null;
            var read = CompanionTemplates.load(level, building, Rotation.values()[site.rotation()]);
            if (read == null) return null;
            var materials = new CompanionHouseMaterials(owner);
            if (plan.total > 0) materials.load(plan.woods);
            else materials.chooseWoods(level, read.cells());
            BitSet covered = (BitSet) plan.placed.clone();
            for (int i = covered.nextSetBit(0); i >= 0 && i < read.cells().size(); i = covered.nextSetBit(i + 1)) {
                var cell = read.cells().get(i);
                var step = new CompanionHouse.Step(site.corner().offset(cell.rel()), materials.adapt(cell.state()), cell.stage());
                if (level.hasChunkAt(step.pos()) && (step.second() == null || level.hasChunkAt(step.second()))
                        && !owner.work.templateHouse.site.matches(level, step)) covered.clear(i);
            }
            covered.or(plan.edits.steps());
            plan.needs = CompanionBuildSummary.required(materials, read, covered);
        }
        return rows(site, plan.needs, plan.brings.of(level, owner, new CompanionHouseMaterials(owner), plan.needs, CompanionBuildBrings.BOARD));
    }

    /** The board of the building he is at. */
    List<Row> remaining(ServerLevel level, Site site, CompanionHouse house) {
        var needs = house.order.remainingMaterials();
        var plan = plans.get(key(site));
        return rows(site, needs, (plan == null ? new CompanionBuildBrings() : plan.brings).of(level, owner, house.materials, needs, CompanionBuildBrings.BOARD));
    }

    List<Row> rows(Site site, Map<Item, Integer> needs, Set<Item> playerBrings) {
        var plan = plans.get(key(site));
        return CompanionBuildSummary.rows(owner, needs, playerBrings, useChests && plan != null ? plan.chest : null);
    }

    private String resumeItem(CompanionHouse house) {
        if (house == null || !house.unfinished()) return null;
        if (house == owner.work.house) return "resume дом";
        var site = house.siteId();
        return contains(site) ? site.item() : null;
    }

    /** A saved blueprint alone can also mean a manual pause, missing materials or a different order. */
    boolean restoreOrder(String order) {
        if (order.isEmpty() || !(order.equals(resumeItem(owner.work.templateHouse)) || order.equals(resumeItem(owner.work.house))))
            return false;
        owner.setFollowing(true);
        interrupted = order;
        restartSent = false;
        return true;
    }

    /** Hand the build to the normal queue once, after the player's building settings arrive. */
    public static String takeInterrupted(CompanionEntity owner) {
        var saved = owner.work.buildPlans;
        String order = saved.interrupted;
        if (order == null || saved.restartSent || !owner.canWorkNow() || owner.hasActiveWorkOrder()) return null;
        // Keep the marker until work starts or is explicitly stopped. A second logout can beat the queue.
        saved.restartSent = true;
        return order;
    }

    void save(CompoundTag tag, CompanionHouse house) {
        owner.work.foundation.save(tag);
        remember(house);
        var work = owner.work;
        CompanionHouse active = work.building();
        if (active == null && work.job == CompanionWork.Job.HOUSE && work.awaitingHouse() == null) active = work.house;
        String order = interrupted != null ? interrupted : resumeItem(active);
        if (order != null) tag.putString("ActiveBuildSite", order);
        else tag.remove("ActiveBuildSite");
        ListTag list = new ListTag();
        plans.forEach((location, plan) -> {
            var data = location.save();
            data.putInt("Total", plan.total);
            data.putLongArray("Placed", plan.placed.toLongArray());
            data.put("Woods", plan.woods.copy());
            plan.edits.save(data);
            if (plan.chest != null && !plan.chest.isEmpty())
                ContainerHelper.saveAllItems(data, plan.chest.getItems(), owner.registryAccess());
            list.add(data);
        });
        leftovers.forEach((location, chest) -> {
            if (chest.isEmpty()) return;
            var data = location.save();
            data.putBoolean("Finished", true);
            ContainerHelper.saveAllItems(data, chest.getItems(), owner.registryAccess());
            list.add(data);
        });
        tag.put(KEY, list);
    }

    void load(CompoundTag tag, CompanionHouse house) {
        owner.work.foundation.load(tag);
        interrupted = null;
        plans.clear();
        leftovers.clear();
        if (!tag.contains(KEY) && house.blocksLeft()) {
            confirm(house.siteId());
            remember(house);
        }
        for (Tag entry : tag.getList(KEY, Tag.TAG_COMPOUND)) {
            CompoundTag data = (CompoundTag) entry;
            var site = Site.parse(data.getString("Site"));
            if (site == null || CompanionVillageBuildings.find(site.name()) == null) continue;
            var location = new Location(data.getString("Dimension"), site);
            CompanionSiteChest chest = null;
            if (data.contains("Items", Tag.TAG_LIST)) {
                chest = new CompanionSiteChest(owner, site);
                ContainerHelper.loadAllItems(data, chest.getItems(), owner.registryAccess());
            }
            if (data.getBoolean("Finished")) {
                if (chest != null && !chest.isEmpty()) leftovers.put(location, chest);
                continue;
            }
            Plan plan = new Plan();
            plan.chest = chest;
            plan.total = Math.max(0, data.getInt("Total"));
            plan.placed = BitSet.valueOf(data.getLongArray("Placed"));
            if (plan.placed.length() > plan.total) plan.placed.clear(plan.total, plan.placed.length());
            plan.woods = data.getCompound("Woods").copy();
            plan.edits.load(data);
            plans.put(location, plan);
        }
    }
}
