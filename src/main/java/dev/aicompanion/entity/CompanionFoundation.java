package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;

/** A single level surface with shallow fill underneath wherever the ground dips. */
public final class CompanionFoundation {
    public static final String NAME = "фундамент";
    public static final int MIN_SIZE = 2, MAX_SIZE = 24;
    private static final int MAX_GRADE = 3, TREE_HEIGHT = 24, MAX_SURFACES = 32;
    private static final CompanionRoute.Need REACH = new CompanionRoute.Need(3.8, false, false, false);

    public enum Material {
        DIRT(Blocks.DIRT, "Земля"), COBBLESTONE(Blocks.COBBLESTONE, "Булыжник");

        private final Block block;
        private final String label;
        Material(Block block, String label) { this.block = block; this.label = label; }
        public String label() { return label; }
        public BlockState state() { return block.defaultBlockState(); }
        boolean matches(BlockState state) {
            return state.is(block) || this == DIRT && (state.is(Blocks.GRASS_BLOCK) || state.is(Blocks.MYCELIUM));
        }
    }

    public record Plan(BlockPos corner, int width, int depth, Material material) {
        boolean valid() {
            return corner != null && validSize(width, depth) && material != null;
        }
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
    private boolean climbing;
    private boolean enabled = true;

    CompanionFoundation(CompanionWork work, CompanionEntity owner) { this.work = work; this.owner = owner; }
    boolean enabled() { return enabled; }
    void enabled(boolean enabled) { this.enabled = enabled; }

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
            if (!sturdy(level, pos) || !sturdy(level, pos.below())) return false;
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

    /** The cost shown while aiming. The full survey is repeated on confirmation. */
    public static int estimate(ServerLevel level, Plan plan) {
        if (!plan.valid()) return 0;
        int blocks = 0;
        for (int x = 0; x < plan.width(); x++) for (int z = 0; z < plan.depth(); z++) {
            BlockPos top = plan.corner().offset(x, 0, z);
            if (!usable(level, top)) return -1;
            if (!plan.material().matches(level.getBlockState(top))) blocks++;
            int below = 1;
            while (below <= MAX_GRADE && usable(level, top.below(below)) && level.isEmptyBlock(top.below(below))) {
                below++;
                blocks++;
            }
            if (!sturdy(level, top.below(below))) return -1;
        }
        return blocks;
    }

    Survey survey(ServerLevel level, Plan candidate, int room) {
        if (!candidate.valid()) return Survey.blocked("Размер фундамента должен быть от 2 до 24 блоков по каждой стороне.");
        var buildings = CompanionPlayerBuilds.get(level.getServer());
        var player = owner.getOwnerId();
        Predicate<BlockPos> placed = player == null ? pos -> false : buildings.placedNatural(player, level);
        var clearing = work.templateHouse.clearing;
        var sites = clearing.playerSites(level);
        List<BlockPos> cut = new ArrayList<>(), blocks = new ArrayList<>();
        for (int x = 0; x < candidate.width(); x++) for (int z = 0; z < candidate.depth(); z++) {
            var top = candidate.corner().offset(x, 0, z);
            if (!usable(level, top) || !usable(level, top.above(room))) return Survey.blocked("Площадка выходит за границу мира или не загружена.");
            int below = 1;
            while (!sturdy(level, top.below(below))) {
                var pos = top.below(below);
                if (below > MAX_GRADE || !usable(level, pos) || !level.isEmptyBlock(pos))
                    return Survey.blocked("Под фундаментом нет сухой опоры в пределах " + (MAX_GRADE + 1) + " блоков у " + top.toShortString() + ".");
                below++;
            }
            for (int y = below - 1; y > 0; y--) blocks.add(top.below(y));
            if (!candidate.material().matches(level.getBlockState(top))) blocks.add(top);
            int surface = level.getHeight(Heightmap.Types.WORLD_SURFACE, top.getX(), top.getZ()) - top.getY();
            int scan = Math.max(room, Math.min(TREE_HEIGHT, surface));
            for (int y = 0; y <= scan; y++) {
                var pos = top.above(y);
                if (!usable(level, pos)) break;
                var state = level.getBlockState(pos);
                if (state.isAir() || y == 0 && candidate.material().matches(state)) continue;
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
        work.stallTicks = 0;
        work.stallAnchor = null;
        work.stallSeen.clear();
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
    }

    void tick(ServerLevel level) {
        if (!enabled) { work.finish(false, "Фундаменты выключены в настройках стройки."); return; }
        if (owner.temporaryPillar.isRecovering() || !owner.onGround() && !climbing) return;
        clear.removeIf(pos -> usable(level, pos) && level.isEmptyBlock(pos));
        boolean cutting = !clear.isEmpty();
        if (!cutting && climbing) {
            owner.temporaryPillar.requestCleanup();
            climbing = false;
            return;
        }
        if (!cutting && fill.isEmpty()) {
            Survey remaining = survey(level, plan, headroom);
            if (remaining.refusal() != null) work.finish(false, remaining.refusal());
            else if (!remaining.clear().isEmpty() || !remaining.fill().isEmpty()) use(remaining);
            else {
                remember(level);
                work.finish(true, "Фундамент " + plan.width() + "×" + plan.depth() + " готов. Место: " + plan.corner().toShortString() + ".");
            }
            return;
        }
        if (!cutting && work.items.countCarried(plan.material().block.asItem()) == 0) {
            work.finish(false, "Для фундамента осталось блоков: " + fill.size() + " (" + plan.material().label() + "). Положи их в мою сумку и подтверди ту же площадку.");
            return;
        }
        var candidates = cutting ? clear : fill;
        if (target == null || !candidates.contains(target)) {
            int lowest = cutting ? Integer.MIN_VALUE : fill.stream().mapToInt(BlockPos::getY).min().orElseThrow();
            target = candidates.stream()
                    .filter(pos -> cutting || pos.getY() == lowest)
                    .filter(pos -> cutting || sturdy(level, pos.below()) && level.noCollision(new AABB(pos)))
                    .min(Comparator.<BlockPos, Boolean>comparing(pos -> !inReach(level, pos))
                            .thenComparingDouble(pos -> owner.distanceToSqr(pos.getCenter()))).orElse(null);
            if (target == null) return;
            work.resetTarget();
        }
        if (!usable(level, target)) { work.finish(false, "Участок фундамента выгрузился."); return; }
        owner.getLookControl().setLookAt(target.getX() + .5, target.getY() + .5, target.getZ() + .5);
        if (!inReach(level, target)) {
            if (climbing || !walkToTarget(level)) {
                if (climbing && target.getY() <= owner.getY() + 3) {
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
                var climb = owner.temporaryPillar.tickToward(target, false);
                if (climb == CompanionPillar.Outcome.FAILED || climb == CompanionPillar.Outcome.READY && !inReach(level, target))
                    work.finish(false, "Не могу достать до блока у " + target.toShortString() + ". " + owner.temporaryPillar.failureReason());
            }
            return;
        }
        work.route.stop();
        if (cutting) cut(level); else place(level);
    }

    private boolean walkToTarget(ServerLevel level) {
        if (target.getY() >= plan.corner().getY()) return work.route.approach(level, target, REACH) >= 0;
        return work.approach(level, target, 4.5, feet -> !feet.equals(target),
                eye -> CompanionSight.visible(level, owner, eye, target), MAX_GRADE + 1, 1);
    }

    private boolean inReach(ServerLevel level, BlockPos pos) {
        return owner.onGround() && CompanionSight.visible(level, owner, owner.getEyePosition(), pos);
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
        if (!existing.isAir() || work.buildPlans.occupied(target) || !sturdy(level, target.below())) {
            work.finish(false, "Площадка изменилась у " + target.toShortString() + ". Подтверди место заново.");
            return;
        }
        if (!level.noCollision(new AABB(target))) { target = null; return; }
        if (!level.setBlockAndUpdate(target, plan.material().state())) {
            work.finish(false, "Не получилось уложить фундамент у " + target.toShortString() + ".");
            return;
        }
        var used = work.items.takeCarried(plan.material().block.asItem(), 1);
        owner.animateAction(1, target, used);
        owner.swing(InteractionHand.MAIN_HAND);
        var sound = plan.material().state().getSoundType();
        level.playSound(null, target, sound.getPlaceSound(), owner.getSoundSource(), (sound.getVolume() + 1) / 2, sound.getPitch() * .8F);
        complete(fill);
    }

    private void complete(List<BlockPos> pending) {
        pending.remove(target);
        target = null;
        work.breaking.reset();
        work.progressed();
    }
}
