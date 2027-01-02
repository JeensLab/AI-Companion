package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.Bucketable;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.entity.animal.goat.Goat;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BeehiveBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * What a player gets with a tool in hand rather than by breaking or killing, as steps of «добудь»: shear_sheep (shears on a grown
 * sheep of the colour: it lives, one to three wool fall), milk_animal (an empty bucket of his under a cow, a mooshroom or a goat),
 * collect_eggs (the eggs that lie about the hens; none is waited for), strip_log (a log of his own set down, stripped with his
 * axe, broken and picked up: what stands in the world is never stripped, and his log is not left standing when the work ends) and
 * harvest_hive (a full hive or nest: three combs to his shears or honey into his bottle, only with a campfire burning under it, so
 * the bees stay calm; none burns there: his own is set under the hive first and left, a broken one gives but charcoal) and
 * scoop_mob (a fish under open water scooped alive into his bucket of water, as a player does; one let out of somebody's
 * bucket or named is not his, a pufferfish only while he is well enough for its sting) and scoop_block (lava's own source or
 * powder snow into an empty bucket of his, from the firm ground beside it: he never steps into either; in the Nether too).
 * fish is a rod's work of its own (CompanionFishing): its order, its ticks and its end pass through here.
 */
final class CompanionChores {
    /**
     * scoop_mob: what swims into the bucket of each kind, and who is not seen about (as «Рядом нет …» says it). Fish only (the
     * player 15.11): a tadpole is always a bucket's to the game (it hatches of frogs a player bred), and an axolotl under the sky
     * is somebody's pet or its young, the wild ones keep to the caves.
     */
    record Catch(EntityType<?> kind, String whom) { }
    static final Map<Item, Catch> CATCHES = Map.of(Items.COD_BUCKET, new Catch(EntityType.COD, "трески"),
            Items.SALMON_BUCKET, new Catch(EntityType.SALMON, "лосося"), Items.TROPICAL_FISH_BUCKET, new Catch(EntityType.TROPICAL_FISH, "тропической рыбы"),
            Items.PUFFERFISH_BUCKET, new Catch(EntityType.PUFFERFISH, "иглобрюха"));
    /** Blocks above and below him the animals are looked for: the meadow he stands on. */
    private static final int DEPTH = 12;
    /** From his eye to the animal: a hand's reach, over a fence too. */
    static final double REACH = 3.0;
    /** Ticks he gets no nearer to an animal before it is passed over. */
    static final int STALL = 300;
    /** From where he stands to the hive: a nest hangs on a trunk over his head. */
    private static final double HIVE_REACH = 4.0;
    /** Blocks under a hive the smoke of a campfire rises through (CampfireBlock.isSmokeyPos). */
    private static final int SMOKE = 5;
    /** Ticks the combs at his feet are given to be picked up, walks to one hive and ticks no search for the way comes about before it is passed over. */
    static final int SETTLE = 40, LEGS = 8, WAIT = 100;
    /** Lava and powder snow passed over in one order before he says he cannot get to any: a lake of lava has many cells. */
    static final int SKIPS = 64;
    static final String LEFT = " Костёр под ульем оставил: с дымом пчёлы не злятся.";
    private static final String EGG = "minecraft:egg";
    private static final String STRIPPED = "stripped_";

    private final CompanionWork w;
    /** The work is made before it knows its owner: taken at the order. */
    private CompanionEntity c;
    private CompanionChore chore;
    private Item item;
    private int wanted, before;

    private final CompanionFishing fishing;
    private boolean fishes;

    CompanionChores(CompanionWork w) { this.w = w; fishing = new CompanionFishing(w); }

    CompanionWork w() { return w; }
    CompanionEntity c() { return c; }
    Item item() { return item; }
    int wanted() { return wanted; }

    /** The order is fish: it has its own bound of time (CompanionFishing.LIMIT_SECONDS). */
    boolean fishes() { return fishes; }

    /** The colour of a wool block, null for anything else. */
    static DyeColor fleece(Item item) {
        if (item == null || !new ItemStack(item).is(ItemTags.WOOL)) return null;
        String path = BuiltInRegistries.ITEM.getKey(item).getPath();
        for (DyeColor colour : DyeColor.values()) if (path.equals(colour.getName() + "_wool")) return colour;
        return null;
    }

    /** The block an axe makes the stripped one of (the game names them so: stripped_oak_log of oak_log), null for anything else. */
    static Block unstripped(Item item) {
        if (item == null) return null;
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(item);
        if (!(item instanceof BlockItem) || !id.getPath().startsWith(STRIPPED)) return null;
        return BuiltInRegistries.BLOCK.getOptional(id.withPath(id.getPath().substring(STRIPPED.length()))).orElse(null);
    }

    /** Who of what swims into the bucket is not seen about, null for an item that is no such bucket. */
    static String whom(Item bucket) {
        if (bucket == null) return null;
        Catch caught = CATCHES.get(bucket);
        return caught == null ? null : caught.whom();
    }

    /** scoop_block: the block an empty bucket takes for the item, null for any other. */
    static Block poured(Item bucket) {
        return bucket == Items.LAVA_BUCKET ? Blocks.LAVA : bucket == Items.POWDER_SNOW_BUCKET ? Blocks.POWDER_SNOW : null;
    }

    /** What is not seen about when none is (as «Рядом не вижу …» says it). */
    static String pouredName(Item bucket) { return bucket == Items.LAVA_BUCKET ? "лавы" : "рыхлого снега"; }

    /** Whether the item is to be had about him by one of these chores: a sheep of the colour to shear, a cow to milk, an egg that lies. */
    static boolean about(CompanionEntity c, ServerLevel level, Item wanted) {
        if (poured(wanted) != null) return pool(c, level, wanted, Set.of()) != null || wanted == Items.LAVA_BUCKET && CompanionLavaSeen.goes(c);   // or seen, for a goal
        Catch caught = CATCHES.get(wanted);
        if (caught != null) return !swimmers(c, level, caught.kind(), Set.of()).isEmpty();
        DyeColor colour = fleece(wanted);
        if (colour != null) return !herd(c, level, shorn(colour), Set.of()).isEmpty();
        if (wanted == Items.MILK_BUCKET) return !herd(c, level, CompanionChores::milked, Set.of()).isEmpty();
        if (wanted == Items.HONEYCOMB || wanted == Items.HONEY_BOTTLE) return fullHive(c, level, Set.of(), false) != null;
        // Asked of a campfire: whether one burns under a full hive already, so none of his is needed for it.
        if (wanted == Items.CAMPFIRE) return fullHive(c, level, Set.of(), true) != null;
        return wanted == Items.EGG && !lying(c, level, Set.of()).isEmpty();
    }

    static Predicate<Animal> shorn(DyeColor colour) {
        return animal -> animal instanceof Sheep sheep && sheep.readyForShearing() && sheep.getColor() == colour;
    }

    static boolean milked(Animal animal) { return animal instanceof Cow || animal instanceof Goat; }

    /** Grown animals of the kind within his search radius, where his leash lets him go. */
    static List<Animal> herd(CompanionEntity c, ServerLevel level, Predicate<Animal> fits, Set<UUID> passed) {
        int radius = c.getSearchRadius();
        return level.getEntitiesOfClass(Animal.class, new AABB(c.blockPosition()).inflate(radius, DEPTH, radius),
                animal -> animal.isAlive() && !animal.isBaby() && !passed.contains(animal.getUUID()) && c.leashAllows(animal.blockPosition()) && fits.test(animal));
    }

    /** Of the kind under open water about him (or on the bank by it), down to the floor of the sea, where his leash lets him go. */
    static List<Mob> swimmers(CompanionEntity c, ServerLevel level, EntityType<?> kind, Set<UUID> passed) {
        return level.getEntitiesOfClass(Mob.class, CompanionMobDrops.around(c), mob -> !passed.contains(mob.getUUID()) && scoopable(c, level, kind, mob));
    }

    /** Alive, nobody's (no name, not let out of a bucket, not on a lead), under open water (not a lake in a cave). */
    static boolean scoopable(CompanionEntity c, ServerLevel level, EntityType<?> kind, Mob mob) {
        return mob.getType() == kind && mob.isAlive() && !mob.hasCustomName() && mob instanceof Bucketable kept && !kept.fromBucket() && !mob.isPassenger()
                && !mob.isLeashed() && c.leashAllows(mob.blockPosition()) && CompanionMobDrops.open(level, mob);
    }

    /**
     * The nearest lava source (a flow fills no bucket) or powder snow, nowhere the player builds; a cauldron is a block of its own.
     * Only one with air over it or beside it: a pocket shut in the rock is no player's to fill from either.
     */
    static BlockPos pool(CompanionEntity c, ServerLevel level, Item bucket, Set<BlockPos> skipped) {
        Block block = poured(bucket);
        Predicate<BlockPos> site = CompanionPicking.sites(c, level);
        return CompanionObsidian.nearest(c, level, DEPTH, state -> state.is(block), pos -> !skipped.contains(pos) && c.leashAllows(pos)
                && (block != Blocks.LAVA || level.getFluidState(pos).isSource()) && !site.test(pos) && open(level, pos));
    }

    private static boolean open(ServerLevel level, BlockPos pos) {
        for (Direction side : Direction.values()) if (side != Direction.DOWN && level.getBlockState(pos.relative(side)).isAir()) return true;
        return false;
    }

    /**
     * Where it is filled from: firm ground within his reach and sight of it; never in powder snow nor with his head in it (he sinks
     * and freezes) or on magma (it burns, the shore of the Nether's lava has much of it). By lava still running he does not stand
     * either: fill() waits for it.
     */
    static Set<BlockPos> banks(CompanionEntity c, ServerLevel level, BlockPos pool) {
        Set<BlockPos> cells = CompanionWaterFill.standsFor(c, level, List.of(pool));
        cells.removeIf(cell -> level.getBlockState(cell).is(Blocks.POWDER_SNOW) || level.getBlockState(cell.above()).is(Blocks.POWDER_SNOW)
                || level.getBlockState(cell.below()).is(Blocks.POWDER_SNOW) || level.getBlockState(cell.below()).is(Blocks.MAGMA_BLOCK));
        return cells;
    }

    static boolean full(BlockState state) {
        return state.getBlock() instanceof BeehiveBlock && state.getValue(BeehiveBlock.HONEY_LEVEL) >= BeehiveBlock.MAX_HONEY_LEVELS;
    }

    /**
     * The nearest full hive or nest he may work: his hand reaches it from the ground (a nest high on a birch is not his, and no
     * campfire is spent under it), and a campfire burns under it or ({@code smoked} false) there is room for his.
     */
    static BlockPos fullHive(CompanionEntity c, ServerLevel level, Set<BlockPos> skipped, boolean smoked) {
        Predicate<BlockPos> site = CompanionPicking.sites(c, level);
        return CompanionObsidian.nearest(c, level, DEPTH, CompanionChores::full, pos -> !skipped.contains(pos) && c.leashAllows(pos)
                && (CampfireBlock.isSmokeyPos(level, pos) || !smoked && hearth(level, pos, site) != null) && !standsBy(c, pos).isEmpty());
    }

    /** The cells the hive is worked from: within his reach and in sight, never in its own column, where the campfire burns. */
    static Set<BlockPos> standsBy(CompanionEntity c, BlockPos hive) {
        Set<BlockPos> cells = new HashSet<>(CompanionMiningNavigation.standCells(c, hive, HIVE_REACH, false, true));
        cells.removeIf(cell -> cell.getX() == hive.getX() && cell.getZ() == hive.getZ());
        return cells;
    }

    /**
     * Where his campfire goes: the first free cell under the hive that has a floor, with nothing between to stop the smoke. Null when
     * there is none (a hive that stands on the ground, a flower under the nest: the player's ground is not dug up for it), where
     * the player builds (a fire in the passage of his house burns him) and on leaves (a fire in the crown of a tree).
     */
    static BlockPos hearth(ServerLevel level, BlockPos hive, Predicate<BlockPos> site) {
        for (int down = 1; down <= SMOKE; down++) {
            BlockPos cell = hive.below(down);
            BlockState state = level.getBlockState(cell), floor = level.getBlockState(cell.below());
            if (!state.canBeReplaced() || !state.getFluidState().isEmpty()) return null;
            if (floor.isFaceSturdy(level, cell.below(), Direction.UP)) return floor.is(BlockTags.LEAVES) || site.test(cell) ? null : cell;
        }
        return null;
    }

    static List<ItemEntity> lying(CompanionEntity c, ServerLevel level, Set<UUID> passed) {
        List<ItemEntity> eggs = CompanionPickUp.find(level, c.blockPosition(), c.getSearchRadius(), CompanionPickUp.of(EGG), CompanionPickUp.ALL_AT_ONCE, c.getOwnerId());
        eggs.removeIf(egg -> passed.contains(egg.getUUID()));
        return eggs;
    }

    /** {@code count} more of the item in his bag. Null when the work may start, else why not. */
    CompanionActionResult begin(String action, String id, int count) {
        c = w.owner;
        fishes = "fish".equals(action);
        if (fishes) { chore = null; return fishing.begin(id, count); }
        ResourceLocation key = ResourceLocation.tryParse(id == null ? "" : id);
        Item asked = key == null ? null : BuiltInRegistries.ITEM.getOptional(key).orElse(null);
        CompanionChore chosen = choreFor(action);
        if (asked == null || !chosen.accepts(asked)) return CompanionActionResult.failed("Такого я не умею: " + action + " " + id + ".");
        chore = chosen; item = asked; wanted = count; before = w.items.countCarried(item);
        chore.begin();
        return null;
    }

    private CompanionChore choreFor(String action) {
        return switch (action) {
            case "shear_sheep" -> new ShearChore(this);
            case "milk_animal" -> new MilkChore(this);
            case "collect_eggs" -> new EggChore(this);
            case "harvest_hive" -> new HiveChore(this);
            case "scoop_mob" -> new ScoopChore(this);
            case "scoop_block" -> new FillChore(this);
            default -> new StripChore(this);
        };
    }

    String jobName() {
        if (fishes) return fishing.jobName();
        return chore.jobName() + " (" + got() + " из " + wanted + ")";
    }

    String name() { return new ItemStack(item).getHoverName().getString(); }

    int got() { return Math.max(0, w.items.countCarried(item) - before); }

    void tick(ServerLevel level) {
        if (fishes) { fishing.tick(level); return; }
        int got = got();
        if (got >= wanted) { end(CompanionActionResult.ok("Добыл: «" + name() + "», " + got + " шт." + suffix())); return; }
        // ponytail: room is asked for before the bucket or the log leaves its slot, so a bag full but for that one slot refuses.
        if (!w.items.canStore(List.of(new ItemStack(item)))) { end(CompanionActionResult.blocked(CompanionPicking.FULL_BAG + part(got))); return; }
        chore.tick(level);
    }

    private String suffix() { return chore == null ? "" : chore.suffix(); }

    String part(int got) { return got == 0 ? "" : " Добыл «" + name() + "»: " + got + " из " + wanted + "."; }

    /** Some got: obtain_item plans the rest again and says what is missing. None: it ends here with what he says. */
    void out(int got, String none) {
        end(got > 0 ? CompanionActionResult.failed("Добыл «" + name() + "»: " + got + " из " + wanted + ", больше рядом нет." + suffix()) : CompanionActionResult.blocked(none + suffix()));
    }

    /** scoop_mob: who he swims for, so the float lets him down to it (CompanionSwimming). */
    Mob dive() { return chore == null ? null : chore.dive(); }

    void release() { if (chore != null) chore.release(); }

    /** The order is called off: his log is not left standing. */
    void cancel() { if (chore != null) chore.cancel(); fishing.cancel(); }

    void end(CompanionActionResult result) {
        release();
        if (chore != null) chore.cancel();
        w.finish(result);
    }
}
