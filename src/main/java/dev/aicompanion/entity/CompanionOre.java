package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;

/**
 * Ore like a player mines it: the right pickaxe, only ore he can see, reached over the surface or by a short tunnel, never a shaft under the feet.
 * Kinds, their real drops and pickaxe level come from the game tags; nothing here moves the companion.
 */
public final class CompanionOre {
    public enum Kind {
        COAL("уголь", "угольная руда", "угля", BlockTags.COAL_ORES, Blocks.COAL_ORE, Items.COAL, Items.WOODEN_PICKAXE),
        IRON("железо", "железная руда", "железа", BlockTags.IRON_ORES, Blocks.IRON_ORE, Items.RAW_IRON, Items.STONE_PICKAXE),
        COPPER("медь", "медная руда", "меди", BlockTags.COPPER_ORES, Blocks.COPPER_ORE, Items.RAW_COPPER, Items.STONE_PICKAXE),
        LAPIS("лазурит", "лазуритовая руда", "лазурита", BlockTags.LAPIS_ORES, Blocks.LAPIS_ORE, Items.LAPIS_LAZULI, Items.STONE_PICKAXE),
        GOLD("золото", "золотая руда", "золота", BlockTags.GOLD_ORES, Blocks.GOLD_ORE, Items.RAW_GOLD, Items.IRON_PICKAXE),
        REDSTONE("редстоун", "редстоуновая руда", "редстоуна", BlockTags.REDSTONE_ORES, Blocks.REDSTONE_ORE, Items.REDSTONE, Items.IRON_PICKAXE),
        DIAMOND("алмазы", "алмазная руда", "алмазов", BlockTags.DIAMOND_ORES, Blocks.DIAMOND_ORE, Items.DIAMOND, Items.IRON_PICKAXE),
        EMERALD("изумруды", "изумрудная руда", "изумрудов", BlockTags.EMERALD_ORES, Blocks.EMERALD_ORE, Items.EMERALD, Items.IRON_PICKAXE),
        QUARTZ("кварц", "кварцевая руда", "кварца", net.neoforged.neoforge.common.Tags.Blocks.ORES_QUARTZ, Blocks.NETHER_QUARTZ_ORE, Items.QUARTZ, Items.WOODEN_PICKAXE);

        public final String word;
        public final String oreName;
        /** «железа», «угля»: for «накопал железа». */
        public final String genitive;
        final TagKey<Block> blocks;
        final Block sample;
        public final Item drop;
        public final Item pickaxe;
        Kind(String word, String oreName, String genitive, TagKey<Block> blocks, Block sample, Item drop, Item pickaxe) {
            this.word = word; this.oreName = oreName; this.genitive = genitive; this.blocks = blocks; this.sample = sample; this.drop = drop; this.pickaxe = pickaxe;
        }
        public boolean is(BlockState state) { return state.is(blocks); }
        /** Ore of the kind, or a storage block of its drop (a redstone block is nine redstone): what the mine may take for it. */
        boolean isSource(ServerLevel level, BlockState state) {
            if (is(state)) return true;
            for (CompanionPickable.Source source : CompanionPickable.storage(level, drop)) if (state.is(source.block())) return true;
            return false;
        }
        /** Nether gold ore breaks with any pickaxe; the iron one is for the overworld gold (review 22.10, М9). */
        private boolean netherGold(net.minecraft.world.level.Level level) { return this == GOLD && level.dimension() == net.minecraft.world.level.Level.NETHER; }
        Block sampleIn(net.minecraft.world.level.Level level) { return netherGold(level) ? Blocks.NETHER_GOLD_ORE : sample; }
        Item pickaxeIn(net.minecraft.world.level.Level level) { return netherGold(level) ? Items.WOODEN_PICKAXE : pickaxe; }
        public String key() { return name().toLowerCase(Locale.ROOT); }

        /**
         * The ore the model or player named: a kind word, the ore block, its raw drop or the smelted result.
         * Null for anything else, so a wrong id never starts digging.
         */
        public static Kind of(String item) {
            if (item == null) return null;
            String id = item.trim().toLowerCase(Locale.ROOT).replace("minecraft:", "");
            id = id.replaceFirst("^deepslate_", "").replaceFirst("^raw_", "").replaceFirst("_ore$", "")
                    .replaceFirst("_ingot$", "").replaceFirst("^nether_", "");
            return switch (id) {
                case "coal" -> COAL;
                case "iron" -> IRON;
                case "copper" -> COPPER;
                case "lapis", "lapis_lazuli" -> LAPIS;
                case "gold" -> GOLD;
                case "redstone" -> REDSTONE;
                case "diamond", "diamonds" -> DIAMOND;
                case "emerald", "emeralds" -> EMERALD;
                case "quartz" -> QUARTZ;
                default -> null;
            };
        }
    }

    /** How far below the stand a tunnel may lead, and how far sideways from it. */
    static final int MAX_DROP = 8;
    static final int MAX_REACH = 10;
    static final int MAX_CELLS = 30;
    private CompanionOre() { }
    /** Whether an ore that gives this item lies about him where the mine may dig it: the ore's own scan, never a list of names. */
    static boolean liesAbout(CompanionEntity c, ServerLevel level, Item drop) {
        for (Kind ore : Kind.values()) if (ore.drop == drop)
            return CompanionObsidian.nearest(c, level, CompanionObsidian.DEPTH, ore::is, pos -> true) != null;
        return false;
    }


    /** What lines lush and dripstone caves, and the shell of a geode: one moss block over his head shut the stairs up on every side, and the dragon goal with them (game 30.12). */
    private static final java.util.Set<net.minecraft.world.level.block.Block> CAVE_LINING = java.util.Set.of(Blocks.MOSS_BLOCK, Blocks.MOSS_CARPET, Blocks.AZALEA,
            Blocks.FLOWERING_AZALEA, Blocks.CLAY, Blocks.DRIPSTONE_BLOCK, Blocks.CALCITE, Blocks.SMOOTH_BASALT);

    /** Natural ground a tunnel may go through: stone of the world (netherrack and basalt too), soil, the lining of caves and any ore. Built blocks are never dug. */
    static boolean tunnelable(BlockState state) {
        return state.is(BlockTags.BASE_STONE_OVERWORLD) || state.is(BlockTags.BASE_STONE_NETHER) || CompanionQuarry.soil(state) || CAVE_LINING.contains(state.getBlock())
                || state.is(net.neoforged.neoforge.common.Tags.Blocks.ORES);
    }

    /** Water or lava next to the ore: the mine expedition digs without plugging, so it leaves such ore alone. */
    static boolean liquidNear(ServerLevel level, BlockPos pos) {
        for (Direction side : Direction.values()) if (!level.getFluidState(pos.relative(side)).isEmpty()) return true;
        return !level.getFluidState(pos).isEmpty();
    }

    /**
     * A cell of the own tunnel: no lava in it or under it, no sand or gravel around, no chest or furnace beside it. Lava above or
     * beside it is no bar here: it is plugged when the cell is opened (CompanionLava.plug), if he has the blocks.
     */
    static boolean safeTunnelCell(ServerLevel level, BlockPos pos) {
        if (!level.hasChunkAt(pos) || !level.getWorldBorder().isWithinBounds(pos) || level.isOutsideBuildHeight(pos)) return false;
        if (CompanionLava.at(level, pos) || level.getBlockEntity(pos) != null) return false;
        for (Direction side : Direction.values()) {
            BlockPos near = pos.relative(side);
            if (!level.hasChunkAt(near) || side == Direction.DOWN && CompanionLava.at(level, near) || level.getBlockEntity(near) != null
                    || level.getBlockState(near).is(Blocks.CRAFTING_TABLE) || CompanionBuildings.crafted(level.getBlockState(near))) return false;
            if (side != Direction.DOWN && level.getBlockState(near).getBlock() instanceof FallingBlock) return false;
        }
        return true;
    }

    /**
     * A player's tunnel from a standing cell to the ore: first stairs down (one block sideways per block down, three
     * cells high so the way back up is a walk), then two-high straight to the cell beside the ore. The ore ends up at
     * feet or head height right in front. Cells already open are skipped, except water: a flooded cell is his way too (he swims through
     * it, it is never plugged), so it is listed, but it is no cell to dig ({@link #toDig}). Null when the way is unsafe or too long.
     */
    static List<BlockPos> tunnel(ServerLevel level, BlockPos stand, BlockPos ore) {
        int foot = ore.getY() <= stand.getY() ? ore.getY() : ore.getY() - 1;
        if (foot > stand.getY() || stand.getY() - foot > MAX_DROP) return null;
        List<BlockPos> cells = new ArrayList<>();
        BlockPos at = stand;
        for (int step = 0; step < MAX_REACH + MAX_DROP; step++) {
            int dx = ore.getX() - at.getX(), dz = ore.getZ() - at.getZ();
            if (at.getY() == foot && Math.abs(dx) + Math.abs(dz) == 1) return toDig(level, cells).size() > MAX_CELLS ? null : List.copyOf(cells);
            // Each step must leave the ore in front, not underfoot: enough sideways room for the remaining descent.
            if (Math.abs(dx) + Math.abs(dz) <= at.getY() - foot) return null;
            Direction direction = Math.abs(dx) >= Math.abs(dz) ? (dx > 0 ? Direction.EAST : Direction.WEST) : (dz > 0 ? Direction.SOUTH : Direction.NORTH);
            boolean down = at.getY() > foot;
            BlockPos next = at.relative(direction).below(down ? 1 : 0);
            if (!level.getBlockState(next.below()).isFaceSturdy(level, next.below(), Direction.UP)) return null;
            BlockPos[] body = down ? new BlockPos[]{next.above(2), next.above(), next} : new BlockPos[]{next.above(), next};
            for (BlockPos cell : body) {
                BlockState state = level.getBlockState(cell);
                // A flooded cell is open like air: he swims through it.
                if (state.isAir() || state.canBeReplaced() && !state.getFluidState().is(net.minecraft.tags.FluidTags.LAVA)) {
                    if (state.getFluidState().is(net.minecraft.tags.FluidTags.WATER)) cells.add(cell.immutable());
                    continue;
                }
                if (cell.equals(ore) || !tunnelable(state) || !safeTunnelCell(level, cell)) return null;
                cells.add(cell.immutable());
            }
            at = next;
        }
        return null;
    }

    /** The cells of a tunnel that are solid now, so that really have to be dug (and open for lava or a spring to run in). */
    static List<BlockPos> toDig(ServerLevel level, List<BlockPos> cells) {
        return cells.stream().filter(cell -> !level.getBlockState(cell).isAir() && !level.getBlockState(cell).canBeReplaced()).toList();
    }

    /** Where a tunnel to this ore could start: standing cells above or level with it, nearest digging first. */
    static List<BlockPos> stands(CompanionEntity owner, BlockPos ore) {
        List<BlockPos> result = new ArrayList<>();
        for (int dy = -1; dy <= MAX_DROP; dy++) for (int dx = -MAX_REACH; dx <= MAX_REACH; dx++) for (int dz = -MAX_REACH; dz <= MAX_REACH; dz++) {
            int sideways = Math.abs(dx) + Math.abs(dz);
            BlockPos stand = ore.offset(dx, dy, dz);
            int drop = stand.getY() - (ore.getY() <= stand.getY() ? ore.getY() : ore.getY() - 1);
            if (sideways < 1 || sideways > MAX_REACH + MAX_DROP || sideways <= drop) continue;
            if (CompanionMiningNavigation.standable(owner, stand)) result.add(stand.immutable());
        }
        // Fewest cells to dig first: sideways steps plus the extra third cell of each step down.
        result.sort(Comparator.comparingInt((BlockPos stand) -> Math.abs(stand.getX() - ore.getX()) + Math.abs(stand.getZ() - ore.getZ())
                + Math.max(0, stand.getY() - ore.getY())).thenComparingDouble(stand -> stand.distSqr(owner.blockPosition())));
        return result;
    }

    /** How far a player picks out ore with his eyes. */
    static final int SIGHT = 16;
    /**
     * Sight rays one look for ore may cast: every caller looks at its candidates nearest first and stops here; what is left is not seen in
     * this look, and the next look (he moved, or mined what was in the way) starts over. No look carries anything to the next one.
     * ponytail: a block costs up to three rays, so ore behind ~20 nearer open-faced but blocked ores is missed in one look; if that shows
     * up in play, upgrade to a cached incremental look per companion.
     */
    static final int RAYS_PER_LOOK = 64;
    /** A block turns at most three faces to the eye, one per axis: a ray for each. */
    private static final int RAYS_PER_BLOCK = 3;


    /** One look for ore from one place: {@link #visible} block by block, the caller's nearest first, until {@link #RAYS_PER_LOOK} rays are cast. */
    static final class Look {
        private final ServerLevel level;
        private final Vec3 eye;
        private final int reach;
        private final int[] rays = new int[1];

        Look(ServerLevel level, Vec3 eye) { this(level, eye, SIGHT); }
        Look(ServerLevel level, Vec3 eye, int reach) { this.level = level; this.eye = eye; this.reach = Math.max(SIGHT, reach); }

        /** The rays of this look are cast: no block more is looked at. */
        boolean spent() { return rays[0] + RAYS_PER_BLOCK > RAYS_PER_LOOK; }

        /** He sees the block in this look; false too once the look is spent. */
        boolean sees(BlockPos pos) { return !spent() && visible(level, eye, pos, reach, Integer.MAX_VALUE, open -> true, rays, Integer.MAX_VALUE); }

        /** The first of the blocks he sees, the nearest to his eyes first; null when this look sees none of them. */
        BlockPos nearest(List<BlockPos> blocks) {
            List<BlockPos> sorted = new ArrayList<>(blocks);
            sorted.sort(Comparator.comparingDouble(pos -> eye.distanceToSqr(pos.getCenter())));
            for (BlockPos pos : sorted) {
                if (spent()) return null;
                if (sees(pos)) return pos;
            }
            return null;
        }
    }

    /**
     * Ore he sees: an open face turned to his eyes (a neighbour he can see through; lava is no such neighbour), and a ray to the middle of that
     * face that no block, no lava and no powder snow stops, within {@link #SIGHT}. Water is clear. Ore behind rock is not seen. {@code rays[0]} counts the rays cast.
     */
    static boolean visible(ServerLevel level, Vec3 eye, BlockPos pos, int[] rays) { return visible(level, eye, pos, SIGHT, Integer.MAX_VALUE, open -> true, rays, Integer.MAX_VALUE); }

    /**
     * The same sight for a look farther than for ore (CompanionBuildingSight): as far as {@code reach} blocks, through {@code water} cells of
     * water at most, and only at a face whose open cell passes {@code lit}. No ray is cast once {@code rays[0]} has reached {@code limit}.
     */
    static boolean visible(ServerLevel level, Vec3 eye, BlockPos pos, int reach, int water, Predicate<BlockPos> lit, int[] rays, int limit) {
        Vec3 middle = pos.getCenter();
        for (Direction side : Direction.values()) {
            BlockPos next = pos.relative(side);
            // Only a face turned to the eye can be seen; the others would be looked at through the ore itself.
            if (!level.hasChunkAt(next) || !level.getBlockState(next).getCollisionShape(level, next).isEmpty() || level.getFluidState(next).is(FluidTags.LAVA)
                    || (eye.x - middle.x) * side.getStepX() + (eye.y - middle.y) * side.getStepY() + (eye.z - middle.z) * side.getStepZ() <= .5) continue;
            // Ends just outside the face, so the ray never grazes the ore itself.
            Vec3 face = middle.add(side.getStepX() * .52, side.getStepY() * .52, side.getStepZ() * .52);
            if (eye.distanceToSqr(face) > reach * reach || !lit.test(next)) continue;
            if (rays[0] >= limit) return false;
            rays[0]++;
            if (!stopped(level, eye, face, water)) return true;
        }
        return false;
    }

    /**
     * A block with a shape on the line, or lava or powder snow (no shape for a ray, but a player sees nothing through them); water is looked
     * through, up to {@code water} cells of it.
     */
    private static boolean stopped(ServerLevel level, Vec3 from, Vec3 to, int water) {
        int[] wet = new int[1];
        return BlockGetter.traverseBlocks(from, to, level, (world, cell) -> {
            BlockState state = world.getBlockState(cell);
            if (state.getFluidState().is(FluidTags.LAVA) || state.is(Blocks.POWDER_SNOW)
                    || state.getFluidState().is(FluidTags.WATER) && ++wet[0] > water) return Boolean.TRUE;
            var shape = state.getCollisionShape(world, cell, CollisionContext.empty());
            return shape.isEmpty() || shape.clip(from, to, cell) == null ? null : Boolean.TRUE;
        }, world -> Boolean.FALSE);
    }

    /**
     * Incremental search of loaded sections for one kind of ore in sight of the companion's eyes: the sections are read a few per call, then
     * the ore is looked at nearest first, one {@link Look} per call. No ore inside the rock is ever reported. The sight limit counts from his
     * eyes, the radius (up to his sight, a work zone of autonomy up to its leash) from {@code origin}: the zone's edge is no edge of his sight.
     */
    public static final class Search {
        private record Section(int cx, int cz, int index) { }
        private final Kind kind;
        private final BlockPos origin;
        private final Entity who;
        private final int radius;
        private final int minY;
        private final int maxY;
        private final Deque<Section> pending = new ArrayDeque<>();
        /** The ore of the sections read, within his sight; nearest first once all are read, looked at up to {@code next}. */
        private final List<BlockPos> unchecked = new ArrayList<>();
        private int next = -1;
        private final List<BlockPos> found = new ArrayList<>();

        public Search(ServerLevel level, BlockPos origin, int radius, Kind kind) { this(level, origin, marker(level, origin), radius, radius, kind); }
        public Search(ServerLevel level, BlockPos origin, int radius, int cap, Kind kind) { this(level, origin, marker(level, origin), radius, cap, kind); }
        private static Entity marker(ServerLevel level, BlockPos origin) {
            Entity mark = new net.minecraft.world.entity.Marker(net.minecraft.world.entity.EntityType.MARKER, level);
            mark.setPos(origin.getX() + .5, origin.getY(), origin.getZ() + .5);
            return mark;
        }

        Search(ServerLevel level, BlockPos origin, Entity who, int radius, Kind kind) { this(level, origin, who, radius, radius, kind); }

        /** A work zone of autonomy: the radius counts from the zone's centre, up to the leash; the depth is the player's setting. */
        static Search zone(ServerLevel level, BlockPos centre, Entity who, Kind kind) {
            int depth = who instanceof CompanionEntity c ? c.getSearchRadius() : CompanionAutonomy.LEASH;
            return new Search(level, centre, who, CompanionAutonomy.LEASH, depth, kind);
        }

        private Search(ServerLevel level, BlockPos origin, Entity who, int radius, int cap, Kind kind) {
            this.kind = kind; this.origin = origin.immutable(); this.who = who;
            this.radius = Math.clamp(radius, 8, CompanionEntity.MAX_SEARCH_RADIUS);
            int depth = Math.clamp(cap, 8, CompanionEntity.MAX_SEARCH_RADIUS);
            minY = Math.max(level.getMinBuildHeight(), origin.getY() - depth);
            // Up he looks as far as his eyes reach, from the higher of the zone's centre and where he stands: a hill is no ceiling of his sight.
            maxY = Math.min(level.getMaxBuildHeight() - 1, Math.max(origin.getY(), who.getBlockY()) + depth);
            int across = this.radius + 1;
            for (int cx = (origin.getX() - across) >> 4; cx <= (origin.getX() + across) >> 4; cx++)
                for (int cz = (origin.getZ() - across) >> 4; cz <= (origin.getZ() + across) >> 4; cz++) {
                    var chunk = level.getChunkSource().getChunkNow(cx, cz);
                    if (chunk == null) continue;
                    for (int index = level.getSectionIndex(minY); index <= level.getSectionIndex(maxY); index++) {
                        var section = chunk.getSection(index);
                        if (!section.hasOnlyAir() && section.maybeHas(state -> kind.isSource(level, state))) pending.add(new Section(cx, cz, index));
                    }
                }
        }

        /** Up to four sections more; true when all are read. */
        private boolean read(ServerLevel level) {
            Vec3 eye = who.getEyePosition();
            for (int budget = 0; budget < 4 && !pending.isEmpty(); budget++) {
                Section next = pending.removeFirst();
                var chunk = level.getChunkSource().getChunkNow(next.cx, next.cz);
                if (chunk == null) continue;
                var section = chunk.getSection(next.index);
                int bottom = level.getSectionYFromSectionIndex(next.index) << 4;
                for (int y = Math.max(minY, bottom); y <= Math.min(maxY, bottom + 15); y++) for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) {
                    if (!kind.isSource(level, section.getBlockState(x, y & 15, z))) continue;
                    BlockPos pos = new BlockPos((next.cx << 4) + x, y, (next.cz << 4) + z);
                    if (covers(pos) && eye.distanceToSqr(pos.getCenter()) <= (long) reach() * reach()) unchecked.add(pos);
                }
            }
            return pending.isEmpty();
        }

        /** Within the radius of the look from its origin, and no deeper than it looks. */
        boolean covers(BlockPos pos) {
            long dx = pos.getX() - origin.getX(), dz = pos.getZ() - origin.getZ();
            return pos.getY() >= minY && dx * dx + dz * dz <= (long) radius * radius;
        }

        /** One step of the search; true when it is done. */
        public boolean scan(ServerLevel level) {
            if (!read(level)) return false;
            Vec3 eye = who.getEyePosition();
            if (next < 0) { unchecked.sort(Comparator.comparingDouble(pos -> eye.distanceToSqr(pos.getCenter()))); next = 0; }
            Look look = new Look(level, eye, reach());
            for (; next < unchecked.size() && !look.spent(); next++) {
                BlockPos pos = unchecked.get(next);
                if (kind.isSource(level, level.getBlockState(pos)) && look.sees(pos)) found.add(pos);
            }
            return next >= unchecked.size();
        }

        /** The ore found in sight that is still there, nearest the start first. */
        public List<BlockPos> results(ServerLevel level) {
            return found.stream().filter(pos -> kind.isSource(level, level.getBlockState(pos))).sorted(Comparator.comparingDouble(pos -> pos.distSqr(origin))).limit(512).toList();
        }
        public int visibleCount(ServerLevel level, java.util.function.Predicate<BlockPos> within) {
            return (int) found.stream().filter(within).filter(pos -> kind.isSource(level, level.getBlockState(pos))).count();
        }
        /** The ore of the kind in the search box, seen or not, nearest first not asked: the promise of what the world gives. */
        int boxCount(ServerLevel level, java.util.function.Predicate<BlockPos> within) {
            return (int) unchecked.stream().filter(within).filter(pos -> kind.isSource(level, level.getBlockState(pos))).count();
        }
        /** How far from the origin he looks across: the general search radius, capped by the setting. */
        public int radius() { return radius; }
        public int depth() { return origin.getY() - minY; }
        private int depthUp() { return Math.max(SIGHT, maxY - origin.getY()); }
        private int reach() { return Math.max(SIGHT, (int) Math.ceil(Math.hypot(radius, depthUp())) + 2); }
        /** Where the look began: a re-look in the same round keeps the zone and the depth of it. */
        BlockPos origin() { return origin; }

        /** Ore of the kind in sight within the radius (dry: with no liquid beside it): all sections read at once, then one look, the nearest first. */
        boolean anyInSight(ServerLevel level, boolean dry) {
            while (!read(level)) { /* the sections are few, a radius this small is read in one go */ }
            List<BlockPos> candidates = unchecked.stream().filter(pos -> kind.isSource(level, level.getBlockState(pos)) && (!dry || !liquidNear(level, pos))).toList();
            return new Look(level, who.getEyePosition(), reach()).nearest(candidates) != null;
        }
    }
}
