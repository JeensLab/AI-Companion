package dev.aicompanion.entity;

import dev.aicompanion.CompanionTime;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;

/** A single level surface with shallow fill underneath wherever the ground dips. */
public final class CompanionFoundation {
    public static final String NAME = "фундамент";
    public static final int MIN_SIZE = 2, MAX_SIZE = 35;
    private static final int MAX_GRADE = 3, TREE_HEIGHT = 24, MAX_SURFACES = 32, SUPPLY_BATCH = 64;
    private static final CompanionRoute.Need REACH = new CompanionRoute.Need(3.8, false, false, false);

    public enum Material {
        DIRT(Blocks.DIRT, "Земля"), COBBLESTONE(Blocks.COBBLESTONE, "Булыжник");

        private final Block block;
        private final String label;
        Material(Block block, String label) { this.block = block; this.label = label; }
        public String label() { return label; }
        public BlockState state() { return block.defaultBlockState(); }
        Item item() { return block.asItem(); }
        boolean matches(BlockState state) {
            return state.is(block) || this == DIRT && (state.is(Blocks.GRASS_BLOCK) || state.is(Blocks.MYCELIUM));
        }
    }

    public record Plan(BlockPos corner, int width, int depth, Material material) {
        boolean valid() {
            return corner != null && validSize(width, depth) && material != null;
        }
    }

    public static CompanionBuildPlacement.Preview preview(int width, int depth, Material material) {
        List<CompanionBuildPlacement.Block> blocks = new ArrayList<>();
        for (int x = 0; x < width; x++) for (int z = 0; z < depth; z++)
            blocks.add(new CompanionBuildPlacement.Block(new BlockPos(x, 0, z), material.state()));
        return new CompanionBuildPlacement.Preview(NAME, width, 1, depth, List.copyOf(blocks));
    }

    public record Proposal(Plan plan, CompanionBuildPlacement.Site house) { }
    record Survey(List<BlockPos> clear, List<BlockPos> fill, String refusal) {
        static Survey blocked(String why) { return new Survey(List.of(), List.of(), why); }
    }

    private static boolean validSize(int width, int depth) {
        return width >= MIN_SIZE && width <= MAX_SIZE && depth >= MIN_SIZE && depth <= MAX_SIZE;
    }

    private record Surface(String dimension, BlockPos corner, int width, int depth) {
        boolean contains(String world, BlockPos other, int otherWidth, int otherDepth) {
            long x = (long) other.getX() - corner.getX(), z = (long) other.getZ() - corner.getZ();
            return dimension.equals(world) && corner.getY() == other.getY()
                    && x >= 0 && z >= 0 && x + otherWidth <= width && z + otherDepth <= depth;
        }
    }

    private final List<Surface> surfaces = new ArrayList<>();
    private final CompanionWork work;
    private final CompanionEntity owner;
    private Plan plan;
    private int headroom;
    private List<BlockPos> clear = List.of(), fill = List.of();
    private BlockPos target;
    private boolean climbing, exactApproach;
    boolean onScaffold() { return climbing; }
    private boolean enabled = true;
    private record Supply(Material material, boolean scaffold, int before) { }
    private Supply supply;
    private boolean noMaterial, noScaffoldSoil;
    /** Since when he waits for a cell somebody stands in; -1 when he has not since the last block. */
    private long waitSince = -1;

    static int headroom(int buildingHeight) {
        return Math.max(buildingHeight, 11) + CompanionSiteClearing.HEADROOM;
    }

    CompanionFoundation(CompanionWork work, CompanionEntity owner) { this.work = work; this.owner = owner; }
    boolean enabled() { return enabled; }
    void enabled(boolean enabled) {
        this.enabled = enabled;
        if (!enabled && work.job == CompanionWork.Job.FOUNDATION) {
            supply = null;
            work.park(CompanionActionResult.blocked("Фундаменты выключены в настройках стройки."));
        }
    }

    private static boolean usable(ServerLevel level, BlockPos pos) {
        return level.hasChunkAt(pos) && !level.isOutsideBuildHeight(pos) && level.getWorldBorder().isWithinBounds(pos);
    }

    private static boolean sturdy(ServerLevel level, BlockPos pos) {
        return usable(level, pos) && level.getFluidState(pos).isEmpty()
                && level.getBlockState(pos).isFaceSturdy(level, pos, Direction.UP);
    }

    boolean supportsHouse(ServerLevel level, BlockPos floor, int width, int depth) {
        String dimension = level.dimension().location().toString();
        if (surfaces.stream().noneMatch(surface -> surface.contains(dimension, floor, width, depth))) return false;
        for (int x = 0; x < width; x++) for (int z = 0; z < depth; z++) {
            var pos = floor.offset(x, 0, z);
            if (!sturdy(level, pos)) return false;
            var state = level.getBlockState(pos);
            if (!Material.COBBLESTONE.matches(state) && !Material.DIRT.matches(state)) return false;
        }
        return true;
    }

    void save(CompoundTag tag) {
        var list = new ListTag();
        for (var surface : surfaces) {
            var data = new CompoundTag();
            data.putString("Dimension", surface.dimension());
            data.putLong("Corner", surface.corner().asLong());
            data.putInt("Width", surface.width());
            data.putInt("Depth", surface.depth());
            list.add(data);
        }
        if (!list.isEmpty()) tag.put("Foundations", list);
    }

    void load(CompoundTag tag) {
        surfaces.clear();
        for (var value : tag.getList("Foundations", Tag.TAG_COMPOUND)) {
            if (surfaces.size() == MAX_SURFACES) break;
            var data = (CompoundTag) value;
            int width = data.getInt("Width"), depth = data.getInt("Depth");
            var dimension = data.getString("Dimension");
            if (data.contains("Corner") && validSize(width, depth) && !dimension.isEmpty())
                surfaces.add(new Surface(dimension, BlockPos.of(data.getLong("Corner")), width, depth));
        }
    }

    private void remember(ServerLevel level) {
        var dimension = level.dimension().location().toString();
        var completed = new Surface(dimension, plan.corner(), plan.width(), plan.depth());
        surfaces.remove(completed);
        if (surfaces.size() == MAX_SURFACES) surfaces.removeFirst();
        surfaces.add(completed);
    }

    private static boolean water(ServerLevel level, BlockPos pos) {
        return level.getBlockState(pos).is(Blocks.WATER);
    }

    /** One layer of snow, as the weather lays it: any block goes over it. */
    private static boolean snowfall(ServerLevel level, BlockPos pos) {
        return level.getBlockState(pos) == Blocks.SNOW.defaultBlockState();
    }

    private static boolean fillable(ServerLevel level, BlockPos pos) {
        return usable(level, pos) && (level.isEmptyBlock(pos) || water(level, pos) || snowfall(level, pos));
    }

    /** Fill shallow holes where there is a bed. Deeper gaps can be spanned by the surface itself. */
    private static int underfill(ServerLevel level, BlockPos top) {
        for (int below = 1; below <= MAX_GRADE + 1; below++) {
            var pos = top.below(below);
            if (sturdy(level, pos)) return below - 1;
            if (!usable(level, pos) || !level.isEmptyBlock(pos) && !snowfall(level, pos)) break;
        }
        return 0;
    }

    private static boolean attached(ServerLevel level, BlockPos pos) {
        if (!usable(level, pos)) return false;
        if (sturdy(level, pos.below()) || water(level, pos) || usable(level, pos.below()) && water(level, pos.below())) return true;
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            var neighbor = pos.relative(direction);
            if (usable(level, neighbor) && level.getFluidState(neighbor).isEmpty()
                    && level.getBlockState(neighbor).isFaceSturdy(level, neighbor, direction.getOpposite())) return true;
        }
        return false;
    }

    /** The cost shown while aiming. The full survey is repeated on confirmation. */
    public static int estimate(ServerLevel level, Plan plan) {
        if (!plan.valid()) return 0;
        int blocks = 0;
        for (int x = 0; x < plan.width(); x++) for (int z = 0; z < plan.depth(); z++) {
            BlockPos top = plan.corner().offset(x, 0, z);
            if (!usable(level, top)) return -1;
            if (!plan.material().matches(level.getBlockState(top))) blocks++;
            blocks += underfill(level, top);
        }
        return blocks;
    }

    Survey survey(ServerLevel level, Plan candidate, int room) {
        if (!candidate.valid()) return Survey.blocked("Размер фундамента должен быть от " + MIN_SIZE + " до " + MAX_SIZE + " блоков по каждой стороне.");
        var buildings = CompanionPlayerBuilds.get(level.getServer());
        var player = owner.getOwnerId();
        Predicate<BlockPos> placed = player == null ? pos -> false : buildings.placedNatural(player, level);
        var clearing = work.templateHouse.clearing;
        var sites = clearing.playerSites(level);
        List<BlockPos> cut = new ArrayList<>(), blocks = new ArrayList<>();
        for (int x = 0; x < candidate.width(); x++) for (int z = 0; z < candidate.depth(); z++) {
            var top = candidate.corner().offset(x, 0, z);
            if (!usable(level, top) || !usable(level, top.above(room))) return Survey.blocked("Площадка выходит за границу мира или не загружена.");
            for (int y = underfill(level, top); y > 0; y--) blocks.add(top.below(y));
            if (!candidate.material().matches(level.getBlockState(top))) blocks.add(top);
            int surface = level.getHeight(Heightmap.Types.WORLD_SURFACE, top.getX(), top.getZ()) - top.getY();
            int scan = Math.max(room, Math.min(TREE_HEIGHT, surface));
            for (int y = 0; y <= scan; y++) {
                var pos = top.above(y);
                if (!usable(level, pos)) break;
                var state = level.getBlockState(pos);
                if (state.isAir() || y == 0 && (candidate.material().matches(state) || water(level, pos))) continue;
                if (level.getFluidState(pos).is(FluidTags.WATER))
                    return Survey.blocked("Вода выше площадки у " + pos.toShortString() + ". Подними фундамент.");
                if (y > room && !state.is(BlockTags.LOGS)
                        && (y != MAX_GRADE + 1 || !CompanionSiteClearing.terrain(level.getBlockState(pos.below())))) continue;
                if (y > MAX_GRADE && CompanionSiteClearing.terrain(state)) return Survey.blocked("Слишком высокий склон у " + pos.toShortString() + ". Подними фундамент или сдвинь площадку.");
                if (work.buildPlans.occupied(pos) || placed.test(pos) || owner.placedByMe(pos))
                    return Survey.blocked("На площадке стоит блок постройки у " + pos.toShortString() + ".");
                String why = clearing.obstruction(level, pos, sites);
                if (why != null) return Survey.blocked(why);
                cut.add(pos);
            }
            for (int y = 0; y <= room; y++) if (work.buildPlans.occupied(top.above(y)))
                return Survey.blocked("Здесь уже запланирована постройка.");
        }
        var occupied = work.templateHouse.site.standingIn(level, candidate.corner(), candidate.width(), room + 1, candidate.depth());
        if (occupied != null) return Survey.blocked("На площадке мешает «" + occupied.getName().getString() + "» у " + occupied.blockPosition().toShortString() + ".");
        return new Survey(cut, blocks, null);
    }

    long start(ServerLevel level, Plan candidate, int room, Survey survey) {
        work.cancel();
        owner.stopGatheringForPlayer();
        owner.setFollowing(false);
        owner.travel().reset();
        work.route.stop();
        work.job = CompanionWork.Job.FOUNDATION;
        work.phase = CompanionWork.Phase.FOUNDATION;
        work.taskId++;
        work.deadline = level.getGameTime() + 20L * 600;
        work.requestedItem = "";
        work.requestedCount = 0;
        work.progress.reset();
        plan = candidate;
        headroom = room;
        use(survey);
        owner.retryHarvestPickup();
        owner.workStatus("Расчищаю площадку под фундамент " + plan.width() + "×" + plan.depth() + ".");
        owner.syncWorkState();
        return work.taskId;
    }

    private void use(Survey survey) {
        clear = survey.clear();
        fill = survey.fill();
        target = null;
    }

    void cancel() {
        if (climbing) owner.temporaryPillar.requestCleanup();
        climbing = false;
        plan = null;
        clear = fill = List.of();
        target = null;
        supply = null;
        noMaterial = noScaffoldSoil = false;
        waitSince = -1;
    }

    void tick(ServerLevel level) {
        if (!enabled) { work.finish(false, "Фундаменты выключены в настройках стройки."); return; }
        if (supply != null) endSupply("");
        if (owner.temporaryPillar.isRecovering() || !owner.onGround() && !owner.isInWater() && !climbing) return;
        clear.removeIf(pos -> usable(level, pos) && level.isEmptyBlock(pos));
        fill.removeIf(pos -> usable(level, pos) && plan.material().matches(level.getBlockState(pos)));
        boolean cutting = !clear.isEmpty();
        if (!cutting && climbing) {
            owner.temporaryPillar.requestCleanup();
            climbing = false;
            return;
        }
        if (!cutting && fill.isEmpty()) {
            Survey remaining = survey(level, plan, headroom);
            if (remaining.refusal() != null) work.finish(false, remaining.refusal());
            // Snow that fell on the surface meanwhile is no work left, or he would sweep it for as long as it falls.
            else if (!remaining.fill().isEmpty() || !remaining.clear().stream().allMatch(pos -> snowfall(level, pos))) use(remaining);
            else {
                remember(level);
                work.finish(true, "Фундамент " + plan.width() + "×" + plan.depth() + " готов. Место: " + plan.corner().toShortString() + ".");
            }
            return;
        }
        if (!cutting && work.items.countCarried(plan.material().item()) == 0) {
            if (noMaterial) askFor(plan.material(), fill.size(), "для фундамента");
            else startSupply(plan.material(), fill.size(), false);
            return;
        }
        var candidates = cutting ? clear : fill;
        if (target == null || !candidates.contains(target)) {
            var ready = candidates.stream().filter(pos -> cutting || attached(level, pos)).toList();
            int lowest = cutting ? Integer.MIN_VALUE : ready.stream().mapToInt(BlockPos::getY).min().orElse(Integer.MAX_VALUE);
            target = ready.stream()
                    .filter(pos -> cutting || pos.getY() == lowest && occupant(level, pos) == null)
                    .min(Comparator.<BlockPos, Boolean>comparing(pos -> !inReach(level, pos))
                            .thenComparingDouble(pos -> owner.distanceToSqr(pos.getCenter()))).orElse(null);
            if (target == null) {
                if (!cutting && ready.isEmpty()) work.finish(false, "Не нашёл, от какого края начать настил. Сдвинь площадку к берегу или к выступу.");
                else waitForRoom(level, ready.stream().filter(pos -> pos.getY() == lowest).findFirst().orElseThrow());
                return;
            }
            exactApproach = target.getY() < plan.corner().getY();
            work.resetTarget();
        }
        if (!usable(level, target)) { work.finish(false, "Участок фундамента выгрузился."); return; }
        owner.getLookControl().setLookAt(target.getX() + .5, target.getY() + .5, target.getZ() + .5);
        if (!inReach(level, target)) {
            if (climbing || !walkToTarget(level)) {
                if (climbing && owner.onGround() && target.getY() <= owner.getY() + 3) {
                    owner.temporaryPillar.requestCleanup();
                    climbing = false;
                    work.resetTarget();
                    return;
                }
                if (!cutting || target.getY() <= owner.getY() + 3) {
                    work.finish(false, "Не могу подойти к блоку площадки у " + target.toShortString() + ".");
                    return;
                }
                climbing = true;
                var climb = owner.temporaryPillar.tickToward(target, false, CompanionPillar.MAX_FOUNDATION_SUPPORTS);
                if (climb == CompanionPillar.Outcome.FAILED && owner.temporaryPillar.failureReason().contains("земли в сумке")) {
                    int height = Math.clamp(target.getY() - owner.getBlockY(), 1, CompanionPillar.MAX_FOUNDATION_SUPPORTS);
                    int needed = Math.max(1, height - CompanionTools.soil(owner));
                    if (noScaffoldSoil) askFor(Material.DIRT, needed, "для опоры под верхними блоками");
                    else startSupply(Material.DIRT, needed, true);
                } else if (climb == CompanionPillar.Outcome.FAILED || climb == CompanionPillar.Outcome.READY && !inReach(level, target))
                    work.finish(false, "Не могу достать до блока у " + target.toShortString() + ". " + owner.temporaryPillar.failureReason());
            }
            return;
        }
        work.route.stop();
        if (cutting) cut(level); else place(level);
    }

    /** Whoever stands in the cell (the fill goes into neither the player nor a mob), or null. */
    private Entity occupant(ServerLevel level, BlockPos pos) { return work.templateHouse.site.occupant(level, pos, pos); }

    /**
     * Of the lowest layer only cells somebody stands in are left: he says so and waits, five minutes at most since the last block. The layer
     * above waits too: laid round him it would make a pit he cannot get out of.
     */
    private void waitForRoom(ServerLevel level, BlockPos pos) {
        if (waitSince < 0) waitSince = level.getGameTime();
        String where = CompanionHouseRoom.where(pos, occupant(level, pos));
        if (level.getGameTime() - waitSince > CompanionHouseRoom.WAIT_TICKS) {
            work.finish(false, "Жду уже " + CompanionHouseRoom.WAIT_TICKS / CompanionTime.TICKS_PER_MINUTE + " минут, блок на " + where + ". Когда место освободится, подтверди ту же площадку.");
            return;
        }
        owner.workStatus("Жду, пока освободится место для блока на " + where + ".");
        // Neither standing idle nor worth a look over the whole layer every tick.
        work.progress.waiting();
        work.cooldown = 20;
    }

    private void startSupply(Material material, int count, boolean scaffold) {
        if (climbing) owner.temporaryPillar.requestCleanup();
        climbing = false;
        target = null;
        work.resetTarget();
        work.route.stop();
        work.woodAttempts = work.stoneTravels = work.recoveryReplans = 0;
        supply = new Supply(material, scaffold, supplyCount(material, scaffold));
        int batch = Math.min(SUPPLY_BATCH, count);
        if (material == Material.DIRT) work.crafting.requestDig(CompanionGround.SOIL, batch);
        else {
            owner.workStatus("Не хватает булыжника для фундамента. Иду добывать " + batch + " блоков.");
            work.crafting.requestStone(batch, CompanionWork.Phase.FOUNDATION);
        }
        work.progressed();
    }

    private int supplyCount(Material material, boolean scaffold) {
        return scaffold ? CompanionTools.soil(owner) : work.items.countCarried(material.item());
    }

    boolean resumeAfterGathering(CompanionActionResult result) {
        if (supply == null || result.status() == CompanionActionResult.Status.CANCELLED || result.status() == CompanionActionResult.Status.TIMEOUT)
            return false;
        if (bagFull(result.message())) return false;
        endSupply(result.message());
        return true;
    }

    void endSupply(String report) {
        if (supply == null) return;
        var round = supply;
        supply = null;
        if (bagFull(report)) { work.finish(false, report); return; }
        if (supplyCount(round.material(), round.scaffold()) <= round.before()) {
            if (round.scaffold()) noScaffoldSoil = true;
            else noMaterial = true;
        }
        work.afterStone = null;
        work.phase = CompanionWork.Phase.FOUNDATION;
        work.resetTarget();
        owner.workStatus("Возвращаюсь к фундаменту.");
    }

    private static boolean bagFull(String report) {
        String text = report.toLowerCase(java.util.Locale.ROOT);
        return text.contains("в сумке нет места") || text.contains("сумка полна");
    }

    private void askFor(Material material, int count, String purpose) {
        String name = material == Material.DIRT ? "земли" : "булыжника";
        work.finish(false, "Не смог добыть ещё " + count + " блоков " + name + " " + purpose
                + ". Положи их в мою сумку и подтверди ту же площадку.");
    }

    /** The plot under way, from the fill beneath it to the room over it: a path torch of his there would end the order as somebody's block. */
    boolean holds(BlockPos pos) {
        if (plan == null) return false;
        int x = pos.getX() - plan.corner().getX(), y = pos.getY() - plan.corner().getY(), z = pos.getZ() - plan.corner().getZ();
        return x >= 0 && x < plan.width() && z >= 0 && z < plan.depth() && y >= -MAX_GRADE && y <= headroom;
    }

    boolean allowsDig(ServerLevel level, BlockPos pos) {
        if (supply == null) return true;
        long x = (long) pos.getX() - plan.corner().getX(), z = (long) pos.getZ() - plan.corner().getZ();
        if (x >= -1 && x <= plan.width() && z >= -1 && z <= plan.depth()) return false;
        if (work.buildPlans.occupied(pos) || owner.placedByMe(pos)) return false;
        var player = owner.getOwnerId();
        return player == null || !CompanionPlayerBuilds.get(level.getServer()).placedNatural(player, level).test(pos);
    }

    boolean allowsSoil(ServerLevel level, BlockPos pos) {
        if (!allowsDig(level, pos)) return false;
        if (supply == null || supply.scaffold() || supply.material() != Material.DIRT) return true;
        var state = level.getBlockState(pos);
        return state.is(Blocks.DIRT) || state.is(Blocks.GRASS_BLOCK);
    }

    private boolean walkToTarget(ServerLevel level) {
        if (!exactApproach) {
            if (work.route.approach(level, target, REACH) >= 0) return true;
            exactApproach = true;
            work.resetTarget();
        }
        return work.approach(level, target, 4.5, feet -> !feet.equals(target),
                eye -> CompanionSight.visible(level, owner, eye, target), MAX_GRADE + 1, 1);
    }

    private boolean inReach(ServerLevel level, BlockPos pos) {
        return (owner.onGround() || owner.isInWater()) && CompanionSight.visible(level, owner, owner.getEyePosition(), pos);
    }

    private void cut(ServerLevel level) {
        var buildings = CompanionPlayerBuilds.get(level.getServer());
        var player = owner.getOwnerId();
        if (work.buildPlans.occupied(target) || owner.placedByMe(target) || player != null && buildings.placedNatural(player, level).test(target)) {
            work.finish(false, "На площадке появился блок постройки у " + target.toShortString() + ".");
            return;
        }
        var state = level.getBlockState(target);
        var why = work.templateHouse.clearing.obstruction(level, target);
        if (why != null) { work.finish(false, why); return; }
        owner.selectToolForBlock(state);
        if (!work.breaking.tick(level, target)) return;
        var tool = owner.getMainHandItem();
        var drops = CompanionTools.drops(state, level, target, null, owner, tool);
        if (!owner.canStoreDrops(drops)) { work.finish(false, "В сумке нет места для добычи с площадки."); return; }
        if (!level.destroyBlock(target, false, owner, 512)) { work.finish(false, "Не получилось расчистить блок у " + target.toShortString() + "."); return; }
        CompanionTools.wearOnBreak(tool, level, state, target, owner);
        owner.swing(InteractionHand.MAIN_HAND);
        owner.dropHarvest(target, drops);
        complete(clear);
    }

    private void place(ServerLevel level) {
        var existing = level.getBlockState(target);
        if (plan.material().matches(existing)) { complete(fill); return; }
        if (!fillable(level, target) || work.buildPlans.occupied(target) || !attached(level, target)) {
            work.finish(false, "Площадка изменилась у " + target.toShortString() + ". Подтверди место заново.");
            return;
        }
        if (occupant(level, target) != null) { target = null; return; }
        if (!level.setBlockAndUpdate(target, plan.material().state())) {
            work.finish(false, "Не получилось уложить фундамент у " + target.toShortString() + ".");
            return;
        }
        var used = work.items.takeCarried(plan.material().item(), 1);
        owner.animateAction(1, target, used);
        owner.swing(InteractionHand.MAIN_HAND);
        var sound = plan.material().state().getSoundType();
        level.playSound(null, target, sound.getPlaceSound(), owner.getSoundSource(), (sound.getVolume() + 1) / 2, sound.getPitch() * .8F);
        complete(fill);
    }

    private void complete(List<BlockPos> pending) {
        pending.remove(target);
        target = null;
        waitSince = -1;
        work.breaking.reset();
        work.progressed();
    }
}
