package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.BoneMealItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.AttachedStemBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BonemealableBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.world.level.block.MangrovePropaguleBlock;
import net.minecraft.world.level.block.StemBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.pathfinder.Path;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * farm_crops and harvest_crops, like a player with a hoe. A field is dirt or grass within four blocks of water, the way vanilla
 * farmland is hydrated (water is never made). It is tilled with a hoe that wears, and sown from the seeds in the bag: wheat seeds
 * fall from the grass he tears out, carrots and potatoes are only the ones he carries. A harvest breaks the ripe crops only, picks
 * the drops up from the ground and sows the same farmland again. Every step is read from the world as it is, so a stopped or
 * interrupted order leaves nothing half done: farmland without a crop, or a crop, and the seeds in the bag are what is left.
 * Pumpkin and melon stems go every other row, each with free soil beside it for the fruit; their seeds are made of the pumpkin or
 * the melon slices he carries if the bag has too few.
 * use_bone_meal throws the bone meal of his bag, as a player clicks it, on the young crops about the player or on the sapling
 * nearest the player; a chain's harvest («meal:») does the same to young crops when the ripe ones are too few.
 */
final class CompanionFarming {
    /** The field is looked for this far from the player at most: the whole search radius would be a world to scan. */
    static final int SCAN_RADIUS = 32;
    /** Vanilla hydration: water this far sideways, at the level of the farmland or a block above it. */
    private static final int WET = 4;
    /** Grass is torn out for seeds within this far of the field, at most so many times and so long (a seed falls once in eight). */
    private static final int GRASS_RADIUS = 16, MAX_GRASS = 120, SEEDS_TICKS = 20 * 120;
    /** How many of the tiles nearest the player are compared on foot to find where the field begins. */
    private static final int NEAR_TILES = 48;
    /** Working ticks one tile or crop may take, walking included, before it is given up. */
    private static final int TARGET_TICKS = 20 * 20;
    /** Farther from the next tile than this he walks in legs first (CompanionTravel). */
    private static final int FAR = 12;
    /** A sapling takes two lucky throws of 45%: twelve without a tree are no bad luck (one in a hundred) but no room for it. */
    static final int TREE_MEALS = 12;
    private static final int MEAL_TICKS = 8;
    /** use_bone_meal's item for the sapling; a chain's harvest item with this before it may ripen young crops with his bone meal. */
    static final String SAPLING = "sapling", MEAL = "meal:";
    private static final String NO_MEAL = "Костной муки нет — дай мне или скажи сделать.";
    private enum Stage { LOOK, SEEDS, WORK }
    private enum Sowing { SOWN, NO_SEEDS, UNFIT }
    private record Again(Block crop, Item seed) { }

    final CompanionWork w;
    private Stage stage = Stage.LOOK;
    private boolean harvest;
    /** use_bone_meal (on a sapling), and whether young crops get his bone meal (that order, or a chain's harvest). */
    private boolean feed, tree, meal, grown, mealShort, stemFed;
    private int ripened, meals;
    private CompanionCrops.Kind kind;
    private int wanted;
    /** The farmland (or soil to be) of what is left to do; the plant stands above it. */
    private final List<BlockPos> todo = new ArrayList<>(), spare = new ArrayList<>(), grass = new ArrayList<>();
    private final Set<BlockPos> tilledNow = new HashSet<>();
    private final Map<BlockPos, Again> replant = new HashMap<>();
    private final Map<Item, Integer> bagBefore = new HashMap<>();
    private int byStems, total, found, waterCells, tilled, planted, reused, cleared, grassCut, unreachable, unfit, changed, harvested, replanted, noSeeds, growing, spent, made;
    private boolean seedShort, bagFull;
    /** Why the seeds of a stem could not be made of the fruit in the bag (no cell for them), or null. */
    private String craftWhy;
    private long seedsUntil;
    /** The soil of the tile (or of the tuft of grass) he is at now. */
    private BlockPos current;

    CompanionFarming(CompanionWork w) { this.w = w; }

    /** Checks the order and forgets the one before; the problem in words, or null. */
    String begin(String action, String item, int count) {
        harvest = "harvest_crops".equals(action);
        feed = "use_bone_meal".equals(action);
        meal = feed || item != null && item.startsWith(MEAL);
        if (item != null && item.startsWith(MEAL)) item = item.substring(MEAL.length());
        tree = feed && SAPLING.equals(item);
        kind = tree ? null : CompanionCrops.Kind.of(item);
        if (!tree && kind == null && !CompanionCrops.anyKind(item)) return feed ? "Не понял, что удобрить: грядки (пшеницу, морковь, картофель, свёклу, тыкву, арбуз) или саженец."
                : "Не понял, " + (harvest ? "какой урожай собрать" : "что сажать") + ": пшеницу, морковь, картофель, свёклу, тыкву или арбуз.";
        if (kind == null && !harvest && !feed) kind = CompanionCrops.Kind.WHEAT;
        if (!harvest && !feed && count > CompanionCrops.MAX_TILES) return "За раз вскапываю до " + CompanionCrops.MAX_TILES + " клеток.";
        if (feed && w.items.countCarried(Items.BONE_MEAL) == 0) return NO_MEAL;
        wanted = count;
        stage = Stage.LOOK;
        todo.clear(); spare.clear(); grass.clear(); tilledNow.clear(); replant.clear(); bagBefore.clear();
        total = found = waterCells = tilled = planted = reused = cleared = grassCut = unreachable = unfit = changed = harvested = replanted = noSeeds = growing = spent = made = 0;
        ripened = meals = 0;
        seedShort = bagFull = grown = mealShort = stemFed = false;
        craftWhy = null;
        current = null;
        for (ItemStack stack : w.items.carriedItems()) if (!stack.isEmpty()) bagBefore.merge(stack.getItem(), stack.getCount(), Integer::sum);
        return null;
    }

    String describe() {
        return feed ? (tree ? "растит дерево костной мукой" : "удобряет грядки, дозрело " + ripened)
                : harvest ? "собирает урожай, собрал " + harvested : "делает грядки, посадил " + planted + " из " + wanted;
    }
    String jobName() {
        return feed ? (tree ? "рост дерева костной мукой" : "удобрение грядок (" + ripened + ")")
                : harvest ? "сбор урожая (" + harvested + ")" : "посадку на грядках (" + planted + " из " + wanted + ")";
    }

    void tick(ServerLevel level) {
        if (!w.owner.onGround() && !w.owner.isInWater()) return;
        switch (stage) {
            case LOOK -> { if (tree) lookForSapling(level); else if (harvest || feed) lookForCrops(level); else lookForField(level); }
            case SEEDS -> tearGrass(level);
            case WORK -> work(level);
        }
    }

    // ---- looking round -------------------------------------------------------------------------------------------------------

    /** The tile or tuft in hand is done with or let go; the generic work resets its own target now and then (after the wood), this one is his. */
    private void next() {
        current = null;
        w.resetTarget();
    }

    private int radius() { return Math.min(w.owner.getSearchRadius(), SCAN_RADIUS); }

    /** The tiles for the field, the nearest to the player first, and what is missing for them said before anything is touched. */
    private void lookForField(ServerLevel level) {
        BlockPos centre = w.placementAnchor;
        int radius = radius();
        List<BlockPos> soil = hydratedSoil(level, centre, radius);
        if (waterCells == 0) {
            w.finish(CompanionActionResult.blocked("Воды в " + radius + " блоках от тебя нет, а без неё грядки пересохнут. Воду я не создаю: подойдём к реке или озеру — вскопаю там."));
            return;
        }
        if (soil.isEmpty()) {
            w.finish(CompanionActionResult.blocked("У воды рядом нет подходящей земли: нужна земля или трава не дальше " + WET + " блоков от воды, со свободным местом и светом над ней."
                    + (byStems > 0 ? " У стеблей тыкв и арбузов не сажаю — там вырастут плоды." : "")));
            return;
        }
        // One compact patch: round the tile he reaches first among those nearest the player, and the ones nearest to that.
        BlockPos heart = nearestOnFoot(soil, centre);
        if (kind.stem()) soil = stemRows(level, soil, heart);
        if (soil.isEmpty()) {
            w.finish(CompanionActionResult.blocked("У воды нет места под " + kind.plant + ": стеблю нужна свободная земля сбоку — там вырастет плод, а места под плод тут нет."));
            return;
        }
        List<BlockPos> nearest = soil.stream().sorted(Comparator.comparingDouble(tile -> spread(tile, heart))).toList();
        todo.addAll(nearest.subList(0, Math.min(wanted, nearest.size())));
        // The next nearest stand in for a tile that turns out unusable on the way (a bench set down on it, no route to it).
        spare.addAll(nearest.subList(todo.size(), Math.min(nearest.size(), todo.size() + CompanionCrops.MAX_TILES)));
        found = todo.size();
        int have = w.items.countCarried(kind.seed);
        dev.aicompanion.CompanionDiagnostics.event(w.owner.diagnosticTrace(), "farm_field_chosen", "entity", w.owner.getUUID(), "crop", kind,
                "tiles", found, "wanted", wanted, "water", waterCells, "seeds", have, "heart", heart);
        if (kind == CompanionCrops.Kind.WHEAT) {
            collectGrass(level, heart);
            if (have == 0 && grass.isEmpty()) {
                w.finish(CompanionActionResult.blocked("У меня нет семян пшеницы, а травы, с которой они падают, рядом не нашёл. Дай мне семена, морковь или картофель — посажу."));
                return;
            }
            if (have < todo.size()) { stage = Stage.SEEDS; seedsUntil = level.getGameTime() + SEEDS_TICKS; next(); return; }
        } else {
            if (kind.stem() && have < todo.size()) have += seedsMade(todo.size() - have);
            if (have == 0) {
                w.finish(CompanionActionResult.blocked(craftWhy != null ? craftWhy : kind.stem() ? "У меня нет ни " + kind.lacking + ", ни " + kind.produceLacking + ", чтобы их сделать. Дай одно из двух — посажу."
                        : "У меня нет " + kind.lacking + " для посадки. Дай мне их или попроси посадить пшеницу — семена возьму с травы."));
                return;
            }
            if (have < todo.size()) { todo.subList(have, todo.size()).clear(); seedShort = true; }
        }
        startWork();
    }

    /** Dirt and grass (or farmland waiting for a crop) with room above that water reaches, as vanilla farmland would be hydrated. */
    private List<BlockPos> hydratedSoil(ServerLevel level, BlockPos centre, int radius) {
        int low = Math.max(level.getMinBuildHeight(), centre.getY() - 6), high = Math.min(level.getMaxBuildHeight() - 2, centre.getY() + 4);
        int x0 = centre.getX() - radius - WET, z0 = centre.getZ() - radius - WET, side = 2 * (radius + WET) + 1, rows = high - low + 2;
        BitSet water = new BitSet(side * side * rows);
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        waterCells = byStems = 0;
        for (int dx = 0; dx < side; dx++) for (int dz = 0; dz < side; dz++) {
            if (!level.hasChunkAt(at.set(x0 + dx, low, z0 + dz))) continue;
            for (int y = low; y <= high + 1; y++) if (level.getFluidState(at.setY(y)).is(FluidTags.WATER)) { water.set((dx * side + dz) * rows + y - low); waterCells++; }
        }
        List<BlockPos> soil = new ArrayList<>();
        if (waterCells == 0) return soil;
        for (int dx = WET; dx < side - WET; dx++) for (int dz = WET; dz < side - WET; dz++) {
            long ox = x0 + dx - centre.getX(), oz = z0 + dz - centre.getZ();
            if (ox * ox + oz * oz > (long) radius * radius || !level.hasChunkAt(at.set(x0 + dx, low, z0 + dz))) continue;
            for (int y = low; y <= high; y++) {
                BlockState ground = level.getBlockState(at.setY(y));
                boolean farmland = ground.is(Blocks.FARMLAND);
                if (!farmland && !ground.is(Blocks.DIRT) && !ground.is(Blocks.GRASS_BLOCK)) continue;
                BlockPos cell = at.above();
                BlockState above = level.getBlockState(cell);
                // A crop needs light to be planted at all (CropBlock.canSurvive): no tile is chosen in a cellar or under a thick roof.
                if (!above.isAir() && (farmland || !clearable(above)) || nearFlower(level, cell) || !CropBlock.hasSufficientLight(level, cell) || !wet(water, dx, dz, y - low, side, rows)) continue;
                if (besideStem(level, cell)) { byStems++; continue; }
                soil.add(at.immutable());
            }
        }
        return soil;
    }

    /** Beside a stem is the soil its fruit grows on (an older field, the player's): nothing is sown there, a stem would lose its fruit. */
    private static boolean besideStem(ServerLevel level, BlockPos cell) {
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos at = cell.relative(side);
            if (level.isLoaded(at) && (level.getBlockState(at).getBlock() instanceof StemBlock || level.getBlockState(at).getBlock() instanceof AttachedStemBlock)) return true;
        }
        return false;
    }

    /**
     * Pumpkins and melons: every other row from the heart, a tile with room beside it (across the rows) for the fruit. The rows run
     * whichever way gives more tiles: a strip of soil along the water is sown every other block along it.
     */
    private static List<BlockPos> stemRows(ServerLevel level, List<BlockPos> soil, BlockPos heart) {
        List<BlockPos> best = List.of();
        for (Direction.Axis axis : List.of(Direction.Axis.X, Direction.Axis.Z)) {
            List<BlockPos> rows = soil.stream().filter(tile -> Math.floorMod(tile.get(axis) - heart.get(axis), 2) == 0
                    && (room(level, tile.relative(axis, -1)) || room(level, tile.relative(axis, 1)))).toList();
            if (rows.size() > best.size()) best = rows;
        }
        return best;
    }

    /** Where a ripe stem grows its fruit (vanilla StemBlock): farmland or dirt with nothing on it, or only grass he pulls out. */
    private static boolean room(ServerLevel level, BlockPos ground) {
        if (!level.isLoaded(ground)) return false;
        BlockState under = level.getBlockState(ground), cell = level.getBlockState(ground.above());
        return (under.getBlock() instanceof FarmBlock || under.is(BlockTags.DIRT)) && (cell.isAir() || clearable(cell));
    }

    /** Seeds made of the pumpkins or melon slices of the bag (a pumpkin gives four, a slice one), about as many as wanted; how many. */
    private int seedsMade(int wanted) {
        int make = Math.min(wanted, w.items.countCarried(kind.produce) * kind.seedsOfOne), before = w.items.countCarried(kind.seed);
        if (make > 0) { var crafted = w.owner.craftFromBag(kind.seedId(), make); if (!crafted.success()) craftWhy = crafted.message(); }
        made = w.items.countCarried(kind.seed) - before;
        return made;
    }

    /** The nearest tiles by the straight line are compared on foot in one route search: not the one across a river or a fence. */
    private BlockPos nearestOnFoot(List<BlockPos> soil, BlockPos centre) {
        List<BlockPos> near = soil.stream().sorted(Comparator.comparingDouble(tile -> spread(tile, centre))).limit(NEAR_TILES).toList();
        Map<BlockPos, BlockPos> standing = new HashMap<>();
        for (BlockPos tile : near) standing.putIfAbsent(tile.above(), tile);
        Path route = w.owner.getNavigation().createPath(standing.keySet(), 1);
        return route != null && route.canReach() && standing.containsKey(route.getTarget()) ? standing.get(route.getTarget()) : near.getFirst();
    }

    private static boolean wet(BitSet water, int dx, int dz, int row, int side, int rows) {
        for (int x = dx - WET; x <= dx + WET; x++) for (int z = dz - WET; z <= dz + WET; z++) {
            int column = (x * side + z) * rows + row;
            if (water.get(column) || water.get(column + 1)) return true;
        }
        return false;
    }

    private static double spread(BlockPos tile, BlockPos from) {
        double dy = tile.getY() - from.getY();
        return tile.distSqr(from) - dy * dy + 9 * dy * dy;
    }

    /** What a hand pulls out of the way of a hoe: wild grass, ferns, a dead bush — never a flower, someone may have planted it. */
    private static boolean clearable(BlockState state) {
        return state.is(Blocks.SHORT_GRASS) || state.is(Blocks.FERN) || state.is(Blocks.TALL_GRASS) || state.is(Blocks.LARGE_FERN) || state.is(Blocks.DEAD_BUSH);
    }

    /**
     * A flower on the cell or right beside it: the player's flower bed by the pond (review of PR #39). Its gaps are not dug up either,
     * the field goes to plain grass instead.
     */
    private static boolean nearFlower(ServerLevel level, BlockPos cell) {
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            BlockPos at = cell.offset(dx, 0, dz);
            if (level.hasChunkAt(at) && level.getBlockState(at).is(BlockTags.FLOWERS)) return true;
        }
        return false;
    }

    /** Grass that drops wheat seeds (one half of a tall plant). */
    private static boolean seedGrass(BlockState state) {
        if (state.is(Blocks.SHORT_GRASS) || state.is(Blocks.FERN)) return true;
        return (state.is(Blocks.TALL_GRASS) || state.is(Blocks.LARGE_FERN)) && state.getValue(DoublePlantBlock.HALF) == DoubleBlockHalf.LOWER;
    }

    private void collectGrass(ServerLevel level, BlockPos heart) {
        grass.clear();
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int dx = -GRASS_RADIUS; dx <= GRASS_RADIUS; dx++) for (int dz = -GRASS_RADIUS; dz <= GRASS_RADIUS; dz++) for (int dy = -3; dy <= 4; dy++) {
            at.set(heart.getX() + dx, heart.getY() + dy, heart.getZ() + dz);
            if (level.hasChunkAt(at) && seedGrass(level.getBlockState(at))) grass.add(new BlockPos(at.getX(), at.getY() - 1, at.getZ()));
        }
    }

    /** Every crop within reach of the player: the ripe ones to reap, the rest only counted; with his bone meal, the young ones to feed. */
    private void lookForCrops(ServerLevel level) {
        int radius = radius();
        List<BlockPos> ripe = new ArrayList<>(), young = new ArrayList<>();
        growing = crops(level, w.placementAnchor, radius, kind, ripe, young);
        // The young nearest the player first; those not taken stand in for one he cannot reach (letGo), a ripe one too.
        young.sort(Comparator.comparingDouble(cell -> cell.distSqr(w.placementAnchor)));
        if (!feed) todo.addAll(ripe);
        // use_bone_meal: as many as were named (all, unnamed); a chain's harvest: as many as the ripe ones fall short, ripened on the spot (harvestStep).
        int fed = feed ? Math.min(wanted, young.size()) : meal && w.items.countCarried(Items.BONE_MEAL) > 0 ? Math.max(0, Math.min(wanted - ripe.size(), young.size())) : 0;
        todo.addAll(young.subList(0, fed));
        if (feed || meal && w.items.countCarried(Items.BONE_MEAL) > 0) spare.addAll(young.subList(fed, Math.min(young.size(), fed + CompanionCrops.MAX_TILES)));
        found = todo.size();
        if (todo.isEmpty()) {
            // Growing and nothing young for the meal: stems at full height, whose fruit no bone meal hastens.
            w.finish(CompanionActionResult.blocked(feed && growing > 0 ? "Удобрять нечего: стебли уже в полный рост, а сами тыквы и арбузы вырастут со временем — мука их не ускорит."
                    : feed && !ripe.isEmpty() ? "Удобрять нечего: всё, что растёт рядом, уже созрело."
                    : growing > 0 ? "Пока нечего собирать: спелых нет, ещё растёт посадок: " + growing + "."
                    : "Посадок в " + radius + " блоках от тебя не нашёл."));
            return;
        }
        startWork();
    }

    /** «Вырасти дерево»: the sapling nearest the player, within the reach of the field. */
    private void lookForSapling(ServerLevel level) {
        BlockPos centre = w.placementAnchor, best = null;
        int radius = radius();
        boolean lone = false;
        for (BlockPos pos : BlockPos.betweenClosed(centre.offset(-radius, -8, -radius), centre.offset(radius, 6, radius))) {
            if (!level.isLoaded(pos) || pos.distSqr(centre) > (long) radius * radius || best != null && pos.distSqr(centre) >= best.distSqr(centre)) continue;
            BlockState state = level.getBlockState(pos);
            // A propagule hanging under the leaves only ripens to fall, a dark oak grows of four in a square: no tree of either.
            if (!state.is(BlockTags.SAPLINGS) || state.hasProperty(MangrovePropaguleBlock.HANGING) && state.getValue(MangrovePropaguleBlock.HANGING)) continue;
            if (state.is(Blocks.DARK_OAK_SAPLING) && !square(level, pos, Blocks.DARK_OAK_SAPLING)) { lone = true; continue; }
            best = pos.immutable();
        }
        if (best == null) {
            w.finish(CompanionActionResult.blocked(lone ? "Тёмный дуб растёт только из четырёх саженцев квадратом 2×2, а тут он один."
                    : "Саженцев в " + radius + " блоках от тебя не вижу."));
            return;
        }
        todo.add(best.below());
        found = 1;
        startWork();
    }

    /** Whether the sapling stands in a square of two by two of its kind, as a dark oak must to grow. */
    private static boolean square(ServerLevel level, BlockPos sapling, Block kind) {
        for (int dx = -1; dx <= 0; dx++) for (int dz = -1; dz <= 0; dz++) {
            boolean all = true;
            for (int x = 0; x <= 1 && all; x++) for (int z = 0; z <= 1 && all; z++) all = level.getBlockState(sapling.offset(dx + x, 0, dz + z)).is(kind);
            if (all) return true;
        }
        return false;
    }

    /** A tree grew from the sapling's cell: its trunk there, or (a mangrove on its roots) a few blocks above it. */
    private static boolean treeFrom(ServerLevel level, BlockPos cell) {
        for (int up = 0; up <= 7; up++) if (level.getBlockState(cell.above(up)).is(BlockTags.LOGS)) return true;
        return false;
    }

    /** «Добудь пшеницу»: whether harvest_crops would reap one round the player: a ripe crop of it, or a young one his bone meal ripens. */
    static boolean reapableNear(CompanionEntity c, ServerLevel level, Item harvest) {
        CompanionCrops.Kind kind = CompanionCrops.Kind.yielding(harvest);
        if (kind == null) return false;
        List<BlockPos> ripe = new ArrayList<>();
        int young = crops(level, c.getOwnerPlayer() == null ? c.blockPosition() : c.getOwnerPlayer().blockPosition(), Math.min(c.getSearchRadius(), SCAN_RADIUS), kind, ripe, null);
        return !ripe.isEmpty() || young > 0 && (c.countItem(Items.BONE_MEAL) > 0 || c.getMainHandItem().is(Items.BONE_MEAL) || c.getOffhandItem().is(Items.BONE_MEAL));
    }

    /**
     * The farmland of the ripe crops of the kind (of any, with none named) round the centre goes into {@code ripe}, of the young ones
     * into {@code young} if it is given; the count of those still growing. A stem's harvest is its fruit: the soil under the pumpkin
     * goes into {@code ripe}, a stem with none yet is growing.
     */
    static int crops(ServerLevel level, BlockPos centre, int radius, CompanionCrops.Kind kind, List<BlockPos> ripe, List<BlockPos> young) {
        int growing = 0;
        int low = Math.max(level.getMinBuildHeight(), centre.getY() - 8), high = Math.min(level.getMaxBuildHeight() - 1, centre.getY() + 6);
        for (int cx = (centre.getX() - radius) >> 4; cx <= (centre.getX() + radius) >> 4; cx++) for (int cz = (centre.getZ() - radius) >> 4; cz <= (centre.getZ() + radius) >> 4; cz++) {
            var chunk = level.getChunkSource().getChunkNow(cx, cz);
            if (chunk == null) continue;
            for (int index = level.getSectionIndex(low); index <= level.getSectionIndex(high); index++) {
                var section = chunk.getSection(index);
                if (section.hasOnlyAir() || !section.maybeHas(CompanionFarming::planted)) continue;
                int bottom = level.getSectionYFromSectionIndex(index) << 4;
                for (int y = Math.max(low, bottom); y <= Math.min(high, bottom + 15); y++) for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) {
                    BlockState state = section.getBlockState(x, y & 15, z);
                    Block block = state.getBlock();
                    if (!planted(state) || kind != null && block != kind.crop && block != kind.attached) continue;
                    long ox = (cx << 4) + x - centre.getX(), oz = (cz << 4) + z - centre.getZ();
                    if (ox * ox + oz * oz > (long) radius * radius) continue;
                    BlockPos soil = new BlockPos((cx << 4) + x, y - 1, (cz << 4) + z);
                    if (block instanceof AttachedStemBlock) {
                        // Two stems may hold one pumpkin: it is reaped once.
                        BlockPos fruit = soil.above().relative(state.getValue(AttachedStemBlock.FACING));
                        if (CompanionCrops.onStem(level, fruit) && !ripe.contains(fruit.below())) ripe.add(fruit.below());
                    } else if (grownUp(state)) ripe.add(soil);
                    else { growing++; if (young != null && young(state)) young.add(soil); }
                }
            }
        }
        return growing;
    }

    private static boolean planted(BlockState state) {
        return state.getBlock() instanceof CropBlock || state.getBlock() instanceof StemBlock || state.getBlock() instanceof AttachedStemBlock;
    }

    /** A crop short of ripe, a stem short of its full height: what bone meal grows (a full stem's fruit only comes in time). */
    private static boolean young(BlockState state) {
        return state.getBlock() instanceof CropBlock crop ? !crop.isMaxAge(state)
                : state.getBlock() instanceof StemBlock && state.getValue(StemBlock.AGE) < StemBlock.MAX_AGE;
    }

    /** A crop ripe to reap; for a stem, only one that bears (a full stem with no fruit yet is still growing). */
    private static boolean grownUp(BlockState state) {
        return state.getBlock() instanceof CropBlock crop && crop.isMaxAge(state) || state.getBlock() instanceof AttachedStemBlock;
    }

    // ---- wheat seeds from the grass -----------------------------------------------------------------------------------------

    /** Tears out grass one tuft at a time, the nearest first, until the seeds for the field are in the bag. */
    private void tearGrass(ServerLevel level) {
        int have = w.items.countCarried(kind.seed);
        if (have >= todo.size() || grassCut >= MAX_GRASS || level.getGameTime() > seedsUntil) { endSeeds(have); return; }
        if (current == null) {
            current = nearest(grass);
            spent = 0;
            if (current == null) { endSeeds(have); return; }
        }
        BlockPos soil = current, plant = soil.above();
        BlockState state = level.getBlockState(plant);
        if (!seedGrass(state) || ++spent > TARGET_TICKS) { next(); return; }
        int reach = w.items.reachBlock(level, soil, false);
        if (reach < 0) { next(); return; }
        if (reach == 0) { w.owner.workStatus("Иду за травой — нужны семена пшеницы."); return; }
        w.owner.workStatus("Рву траву ради семян: " + have + " из " + todo.size() + ".");
        if (!takeSeedTool(level, plant, state)) { endSeeds(have); return; }
        if (!w.breaking.tick(level, plant)) return;
        boolean plucked = pluck(level, plant, state);
        w.owner.putToolAway();
        if (!plucked) { endSeeds(have); return; }
        grassCut++; w.gathered++;
        next();
    }

    private void endSeeds(int have) {
        next();
        if (have == 0) {
            w.finish(CompanionActionResult.blocked(bagFull ? FULL_BAG : "Семян пшеницы не набрал: траву рвал (сорвано: " + grassCut + "), а семена выпадают редко. Дай мне семена или попроси позже."));
            return;
        }
        if (have < todo.size()) { todo.subList(have, todo.size()).clear(); seedShort = true; }
        startWork();
    }

    private void startWork() {
        total = harvest ? Math.min(wanted, todo.size()) : todo.size();
        stage = Stage.WORK;
    }

    // ---- the field and the harvest ------------------------------------------------------------------------------------------

    private void work(ServerLevel level) {
        if (current == null) {
            if (harvest && harvested >= wanted) { finishWork(); return; }
            current = nearest(todo);
            spent = 0;
            if (current == null) { finishWork(); return; }
        }
        BlockPos soil = current;
        // A grown tree stands in the cell of the sapling: done, before the trunk is taken for a way that is blocked (in game 16.11).
        if (tree && !level.getBlockState(soil.above()).is(BlockTags.SAPLINGS)) { feedStep(level, soil); return; }
        if (++spent > TARGET_TICKS) { unreachable++; letGo(); return; }
        if (w.owner.distanceToSqr(soil.getCenter()) > FAR * FAR) {
            var step = w.owner.travel().toward(soil, 8);
            if (step == CompanionTravel.Step.WALKING) { w.owner.workStatus(tree ? "Иду к саженцу." : harvest || feed ? "Иду к посадкам." : "Иду к воде, где будут грядки."); return; }
            w.owner.travel().reset();
            if (step == CompanionTravel.Step.FAILED) { unreachable++; letGo(); return; }
        } else if (soil.equals(w.owner.travel().goal())) w.owner.travel().arrived(); // handed over to the plain approach: told once
        // A pumpkin is a whole block on its soil: he walks up to the fruit he breaks and sees it, as gather_block does, not the soil under it.
        BlockPos aim = harvest && CompanionCrops.onStem(level, soil.above()) ? soil.above() : soil;
        int reach = w.items.reachBlock(level, aim, aim != soil);
        if (reach < 0) { unreachable++; letGo(); return; }
        if (reach == 0) { w.owner.workStatus(tree ? "Иду к саженцу." : feed ? "Иду к посадкам." : harvest ? "Иду к спелым посадкам." : "Иду к грядке."); return; }
        if (feed) feedStep(level, soil); else if (harvest) harvestStep(level, soil); else farmStep(level, soil);
    }

    /** One plant of use_bone_meal: his bone meal on it until it is ripe (a tree stands), then the next; no meal left ends the order. */
    private void feedStep(ServerLevel level, BlockPos soil) {
        BlockPos cell = soil.above();
        BlockState state = level.getBlockState(cell);
        if (tree) {
            if (!state.is(BlockTags.SAPLINGS)) { grown = treeFrom(level, cell); finishWork(); return; }
            if (meals >= TREE_MEALS) { finishWork(); return; }
        } else if (!young(state)) { next(); return; }
        w.owner.workStatus(tree ? "Сыплю костную муку на саженец." : "Сыплю костную муку на грядки: дозрело " + ripened + " из " + total + ".");
        if (!throwMeal(level, cell)) { mealShort = true; finishWork(); }
    }

    /** One tile: grass off it, the hoe in, the seed down — whichever the tile needs now. */
    private void farmStep(ServerLevel level, BlockPos soil) {
        BlockPos cell = soil.above();
        BlockState ground = level.getBlockState(soil), above = level.getBlockState(cell);
        boolean farmland = ground.is(Blocks.FARMLAND);
        if (farmland && above.is(kind.crop)) { next(); return; }
        if (!farmland && !ground.is(Blocks.DIRT) && !ground.is(Blocks.GRASS_BLOCK) || !above.isAir() && !clearable(above) || !farmland && nearFlower(level, cell)) { changed++; letGo(); return; }
        if (!farmland && !CropBlock.hasSufficientLight(level, cell)) { unfit++; letGo(); return; }
        if (!above.isAir()) {
            w.owner.workStatus("Расчищаю грядку от травы: " + planted + " из " + total + ".");
            if (!takePlantTool(level, cell, above)) { finishWork(); return; }
            if (!w.breaking.tick(level, cell)) return;
            boolean plucked = pluck(level, cell, above);
            w.owner.putToolAway();
            if (!plucked) { finishWork(); return; }
            cleared++; w.gathered++;
            return;
        }
        if (!farmland) {
            if (!w.owner.getMainHandItem().is(ItemTags.HOES)) { prepareHoe(); return; }
            w.owner.workStatus("Вскапываю грядку: " + planted + " из " + total + ".");
            till(level, soil);
            return;
        }
        // The fruit's soil beside a stem is weeded: grass on it would keep the pumpkin from growing.
        if (kind.stem()) for (Direction around : Direction.Plane.HORIZONTAL) {
            BlockPos side = cell.relative(around);
            BlockState weed = level.getBlockState(side);
            if (!clearable(weed) || !room(level, side.below())) continue;
            w.owner.workStatus("Пропалываю место под " + kind.plant + ": " + planted + " из " + total + ".");
            if (!takePlantTool(level, side, weed)) { finishWork(); return; }
            if (!w.breaking.tick(level, side)) return;
            boolean plucked = pluck(level, side, weed);
            w.owner.putToolAway();
            if (!plucked) { finishWork(); return; }
            cleared++; w.gathered++;
            return;
        }
        w.owner.workStatus("Сажу: " + planted + " из " + total + ".");
        switch (sow(level, soil, kind.crop, kind.seed)) {
            case SOWN -> { planted++; if (!tilledNow.contains(soil)) reused++; w.gathered++; next(); }
            case NO_SEEDS -> { noSeeds++; finishWork(); }
            case UNFIT -> { unfit++; letGo(); }
        }
    }

    /** A tile that cannot be worked is let go, and the next nearest one stands in for it. */
    private void letGo() {
        next();
        // Only the field, use_bone_meal and a harvest with bone meal keep spares (lookForField, lookForCrops); a harvest takes one
        // only if the ripe left fall short, so no meal goes on a young one while ripe ones will do.
        if (!spare.isEmpty() && (!harvest || harvested + todo.size() < wanted)) todo.add(spare.removeFirst());
    }

    /** One bone meal of the bag on the plant, as a player clicks it: the vanilla growth (a sapling's own chance), the green sparks, the meal gone. */
    private boolean throwMeal(ServerLevel level, BlockPos cell) {
        BlockState state = level.getBlockState(cell);
        // Asked first, so no meal is taken out of his hand for a plant it would not grow (a full bag could not take it back).
        if (!(state.getBlock() instanceof BonemealableBlock plant) || !plant.isValidBonemealTarget(level, cell, state)) { letGo(); return true; }
        ItemStack one = w.items.takeCarried(Items.BONE_MEAL, 1);
        if (one.isEmpty()) return false;
        ItemStack shown = one.copy();
        if (!BoneMealItem.applyBonemeal(one, level, cell, null)) { w.owner.storeLoot(one); letGo(); return true; }
        level.levelEvent(LevelEvent.PARTICLES_AND_SOUND_PLANT_GROWTH, cell, 15);
        w.owner.swing(InteractionHand.MAIN_HAND);
        w.owner.animateAction(1, cell, shown);
        meals++; w.gathered++;
        w.cooldown = MEAL_TICKS;
        stemFed |= state.getBlock() instanceof StemBlock;
        BlockState after = level.getBlockState(cell);
        if (!tree && planted(after) && !young(after)) ripened++;
        return true;
    }

    /** A hoe on dirt or grass makes farmland: a swing, the sound, and a notch off the hoe. */
    private void till(ServerLevel level, BlockPos soil) {
        BlockState farmland = Blocks.FARMLAND.defaultBlockState();
        level.setBlock(soil, farmland, 11);
        level.playSound(null, soil, SoundEvents.HOE_TILL, SoundSource.BLOCKS, 1.0F, 1.0F);
        level.gameEvent(GameEvent.BLOCK_CHANGE, soil, GameEvent.Context.of(w.owner, farmland));
        w.owner.swing(InteractionHand.MAIN_HAND);
        w.owner.getMainHandItem().hurtAndBreak(1, w.owner, EquipmentSlot.MAINHAND);
        tilledNow.add(soil.immutable());
        tilled++; w.gathered++;
        w.cooldown = 6;
    }

    /** A hoe into his hand: the one in the bag, else a wooden one made the usual way (bench, planks, sticks, wood if short). */
    private void prepareHoe() {
        BlockState sample = Blocks.HAY_BLOCK.defaultBlockState();
        if (CompanionTools.equip(w.owner, ItemTags.HOES, sample)) return;
        if (w.crafting.approachCraftingTable() || !w.items.moveHandMaterialsToBag()) return;
        if (CompanionTools.craft(w.owner, "hoe", sample, ItemTags.HOES)) return;
        w.owner.workStatus("Нужна мотыга, сделаю деревянную.");
        w.crafting.requestWood(CompanionWork.Phase.FARM, 2);
    }

    /** One seed of the bag into the ground above the farmland, the way a player plants: the gesture, the sound, the crop. */
    void replantSample(ServerLevel level, BlockPos cell, CompanionCrops.Kind kind) {
        sow(level, cell.below(), kind.crop, kind.seed);
    }

    private Sowing sow(ServerLevel level, BlockPos soil, Block crop, Item seed) {
        BlockPos cell = soil.above();
        BlockState sown = crop.defaultBlockState();
        if (w.items.countCarried(seed) == 0) return Sowing.NO_SEEDS;
        if (!level.getBlockState(cell).isAir() || !sown.canSurvive(level, cell)) return Sowing.UNFIT;
        ItemStack taken = w.items.takeCarried(seed, 1);
        level.setBlock(cell, sown, 3);
        var sound = sown.getSoundType();
        level.playSound(null, cell, sound.getPlaceSound(), SoundSource.BLOCKS, (sound.getVolume() + 1.0F) / 2.0F, sound.getPitch() * 0.8F);
        level.gameEvent(GameEvent.BLOCK_PLACE, cell, GameEvent.Context.of(w.owner, sown));
        w.owner.animateAction(1, cell, taken);
        return Sowing.SOWN;
    }

    /** One ripe crop: broken, its drops picked up from the ground, then the same farmland sown again from them. */
    private void harvestStep(ServerLevel level, BlockPos soil) {
        BlockPos cell = soil.above();
        BlockState state = level.getBlockState(cell);
        if (state.getBlock() instanceof CropBlock crop && crop.isMaxAge(state) && !replant.containsKey(cell)) {
            w.owner.workStatus("Собираю урожай: " + harvested + " из " + total + ".");
            if (!takePlantTool(level, cell, state)) { finishWork(); return; }
            if (!w.breaking.tick(level, cell)) return;
            Item seed = crop.getCloneItemStack(level, cell, state).getItem();
            boolean plucked = pluck(level, cell, state);
            w.owner.putToolAway();
            if (!plucked) { finishWork(); return; }
            replant.put(cell.immutable(), new Again(crop, seed));
            harvested++; w.gathered++;
            // The work waits for the pickup by itself; the next step finds the cell empty and sows it.
            return;
        }
        Again again = replant.get(cell);
        if (again != null && state.isAir()) {
            w.owner.workStatus("Сажу заново: " + replanted + " из " + harvested + ".");
            switch (sow(level, soil, again.crop, again.seed)) {
                case SOWN -> { replanted++; w.gathered++; replant.remove(cell); next(); }
                case NO_SEEDS -> { noSeeds++; replant.remove(cell); next(); }
                case UNFIT -> { unfit++; replant.remove(cell); next(); }
            }
            return;
        }
        // A pumpkin or a melon at its stem: broken and picked up like a crop, and the stem stays to bear again (nothing to sow).
        if (CompanionCrops.onStem(level, cell)) {
            w.owner.workStatus("Собираю урожай: " + harvested + " из " + total + ".");
            if (!takePlantTool(level, cell, state)) { finishWork(); return; }
            if (!w.breaking.tick(level, cell)) return;
            boolean plucked = pluck(level, cell, state);
            w.owner.putToolAway();
            if (!plucked) { finishWork(); return; }
            harvested++; w.gathered++;
            return;
        }
        // A young one taken for a chain's harvest: ripened with his bone meal, then reaped by the branch above; no meal left, it stays.
        if (meal && state.getBlock() instanceof CropBlock crop && !crop.isMaxAge(state) && again == null) {
            w.owner.workStatus("Сыплю костную муку, чтобы дозрело: " + harvested + " из " + total + ".");
            if (!throwMeal(level, cell)) { mealShort = true; next(); }
            return;
        }
        next();
    }

    /** The tool of the plant in his hand before the first swing; what it gives weighed against the bag first, as the swap takes a cell. */
    private boolean takePlantTool(ServerLevel level, BlockPos cell, BlockState state) {
        ItemStack tool = CompanionTools.bestToolForBlock(w.owner, state);
        var drops = CompanionTools.drops(state, level, cell, null, w.owner, tool.isEmpty() ? w.owner.getMainHandItem() : tool);
        if (!drops.isEmpty() && !w.items.canStore(drops)) { bagFull = true; return false; }
        w.owner.takeToolForBlock(state);
        return true;
    }

    /**
     * The hand for a seed break: grass gives its seeds to a bare hand, while shears cut the tuft and the seed roll never happens.
     * The shears leave his hand for the bag, so the grass comes down to the hand and not to the blade; this swap is made for what
     * the block gives, not for its speed, so it is made with the right-tool switch off as well.
     */
    private boolean takeSeedTool(ServerLevel level, BlockPos cell, BlockState state) {
        var drops = CompanionTools.drops(state, level, cell, null, w.owner, ItemStack.EMPTY);
        if (!drops.isEmpty() && !w.items.canStore(drops)) { bagFull = true; return false; }
        if (w.owner.getMainHandItem().is(net.neoforged.neoforge.common.Tags.Items.TOOLS_SHEAR)
                && !w.owner.unequipForSupport("mainhand").success()) { bagFull = true; return false; }
        return true;
    }

    /** Breaks a plant with the tool of the plant: the drops fall into the world to be picked up. False when the bag could not take them. */
    private boolean pluck(ServerLevel level, BlockPos cell, BlockState state) {
        var drops = CompanionTools.drops(state, level, cell, null, w.owner, w.owner.getMainHandItem());
        if (!drops.isEmpty() && !w.items.canStore(drops)) { bagFull = true; return false; }
        w.clearCracks();
        level.destroyBlock(cell, false, w.owner, 512);
        // The tool of the plant wears on it as a player's does: a tool of the four classes skips a block that comes down at once,
        // but shears wear on the grass they cut.
        ItemStack tool = w.owner.getMainHandItem();
        CompanionTools.wearOnBreak(tool, level, state, cell, w.owner);
        if (!drops.isEmpty()) w.owner.dropHarvest(cell, drops);
        return true;
    }

    /** The target nearest to him, taken off the list. */
    private BlockPos nearest(List<BlockPos> list) {
        BlockPos best = null;
        double distance = Double.MAX_VALUE;
        for (BlockPos pos : list) {
            double d = w.owner.distanceToSqr(pos.getCenter());
            if (d < distance) { distance = d; best = pos; }
        }
        if (best != null) list.remove(best);
        return best;
    }

    // ---- the report ---------------------------------------------------------------------------------------------------------

    private static final String FULL_BAG = "В сумке нет места: освободи ячейки или попроси сложить вещи в сундук.";

    private static String plots(int n, String one, String many) { return n + " " + (n % 10 == 1 && n % 100 != 11 ? one : many); }

    private void finishWork() {
        next();
        if (feed) finishFeed(); else if (harvest) finishHarvest(); else finishField();
    }

    private void finishFeed() {
        String text;
        boolean ok;
        if (tree) {
            ok = grown;
            text = grown ? "Готово: дерево выросло." : meals >= TREE_MEALS ? "Не растёт: похоже, ему мало места."
                    : mealShort ? "Костная мука кончилась, а саженец так и не вырос." : unreachable > 0 ? "До саженца не смог дойти." : "Саженца на месте больше нет.";
        } else {
            ok = ripened > 0;
            text = ripened == 0 ? "Ничего не дозрело." : (ripened >= found ? "Готово, дозрело посадок: " + ripened : "Дозрело посадок: " + ripened + " из " + found) + ".";
            if (mealShort) text += " Костная мука кончилась.";
            // Vanilla: bone meal brings a stem to its full height only, the pumpkin or the melon beside it comes by itself.
            if (stemFed) text += " Сами тыквы и арбузы вырастут у стеблей со временем — мука их не ускорит.";
            if (unreachable > 0) text += " До " + unreachable + " не смог дойти.";
        }
        w.finish(new CompanionActionResult(ok, text + " Муки ушло: " + meals + ". В сумке: " + w.owner.getStoredItemsSummary() + ".")
                .withEvidence(new CompanionActionResult.Evidence(w.taskId, "use_bone_meal", tree ? SAPLING : kind == null ? "" : kind.seedId(), tree ? (grown ? 1 : 0) : ripened, w.owner.getUUID(), null, null)));
    }

    private void finishField() {
        boolean ok = planted >= wanted;
        String text = planted == 0 ? "Ничего не посадил." : (ok ? "Готово: посадил " : "Посадил ") + kind.plant + " на " + plots(planted, "грядке", "грядках")
                + (ok ? "" : " из " + wanted) + (tilled > 0 ? " (вскопал " + tilled + ")" : "") + ".";
        if (ok) text += " Вырастет не сразу — позови собрать, когда созреет.";
        List<String> why = new ArrayList<>();
        if (bagFull) why.add(FULL_BAG);
        if (seedShort || noSeeds > 0) why.add(planted == 0 ? cap(kind.lacking) + " не хватило." : cap(kind.lacking) + " хватило только на " + planted + ".");
        if (!ok && found < wanted) why.add("Подходящей земли у воды нашлось только на " + found + "." + (byStems > 0 ? " У стеблей тыкв и арбузов не сажаю — там вырастут плоды." : ""));
        if (unreachable > 0) why.add("До " + unreachable + " не смог дойти.");
        if (unfit > 0) why.add("На " + unfit + " слишком темно: там ничего не вырастет.");
        if (changed > 0) why.add(changed + " изменились по дороге, их пропустил.");
        if (grassCut > 0) why.add("Траву рвал ради семян: " + grassCut + ".");
        if (reused > 0) why.add("Уже вскопанных грядок использовал: " + reused + ".");
        if (made > 0) why.add("Семян сделал сам: " + made + ".");
        w.finish(new CompanionActionResult(ok, text + (why.isEmpty() ? "" : " " + String.join(" ", why)) + " В сумке: " + w.owner.getStoredItemsSummary() + ".")
                .withEvidence(new CompanionActionResult.Evidence(w.taskId, "farm_crops", kind.seedId(), planted, w.owner.getUUID(), null, null)));
    }

    private void finishHarvest() {
        boolean ok = harvested > 0 && !bagFull;
        String gained = gained();
        String text = harvested == 0 ? "Ничего не собрал." : "Собрал урожай с " + plots(harvested, "грядки", "грядок")
                + (replanted > 0 ? ", заново посадил " + replanted : "") + (gained.isEmpty() ? "" : ": в сумке прибавилось " + gained) + ".";
        List<String> why = new ArrayList<>();
        if (bagFull) why.add(FULL_BAG + " Остальное осталось на грядках.");
        if (noSeeds > 0) why.add("Семян на " + noSeeds + " посадок не хватило: там пусто.");
        if (unfit > 0) why.add("На " + unfit + " посадить заново не вышло.");
        if (unreachable > 0) why.add("До " + unreachable + " спелых не смог дойти.");
        if (meals > 0) why.add("Дозрело под костной мукой: " + ripened + ", муки ушло " + meals + ".");
        if (growing > 0) why.add("Ещё не созрело: " + growing + ".");
        w.finish(new CompanionActionResult(ok, text + (why.isEmpty() ? "" : " " + String.join(" ", why)) + " В сумке: " + w.owner.getStoredItemsSummary() + ".")
                .withEvidence(new CompanionActionResult.Evidence(w.taskId, "harvest_crops", kind == null ? "" : kind.seedId(), harvested, w.owner.getUUID(), null, null)));
    }

    /** What the bag gained since the order began, item by item: «5 «Пшеница», 3 «Семена пшеницы»». */
    private String gained() {
        Map<Item, Integer> now = new LinkedHashMap<>();
        for (ItemStack stack : w.items.carriedItems()) if (!stack.isEmpty()) now.merge(stack.getItem(), stack.getCount(), Integer::sum);
        List<String> more = new ArrayList<>();
        now.forEach((item, count) -> { int plus = count - bagBefore.getOrDefault(item, 0); if (plus > 0) more.add(plus + " «" + CompanionWork.itemName(item) + "»"); });
        return String.join(", ", more);
    }

    private static String cap(String text) { return Character.toUpperCase(text.charAt(0)) + text.substring(1); }
}
