package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.BlastFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.BrewingStandBlockEntity;
import net.minecraft.world.level.block.entity.SmokerBlockEntity;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * What a store or take order may put things in and take things from. An order that names no block means the chests; a barrel, a shulker
 * box, a furnace, a hopper or a dispenser only when the order names it (the {@code location} of the step carries its id).
 * The sorting works on chests and, while the setting allows other containers, on barrels.
 */
public final class CompanionContainers {
    public static final String MARKER = "marker:";
    public static final String SHULKER = "minecraft:shulker_box";
    /** The blocks an order may name; a shulker box of any colour counts as {@link #SHULKER}. */
    public static final Set<String> KINDS = Set.of("minecraft:barrel", SHULKER, "minecraft:furnace", "minecraft:blast_furnace", "minecraft:smoker",
            "minecraft:brewing_stand", "minecraft:hopper", "minecraft:dispenser", "minecraft:dropper", "minecraft:chest", "minecraft:trapped_chest");
    private static final Set<String> CHESTS = Set.of("minecraft:chest", "minecraft:trapped_chest");
    /** The ids an order or the model may name for a place other than a chest: a chest, named or not, is near_player. */
    public static final Set<String> NAMEABLE = KINDS.stream().filter(kind -> !CHESTS.contains(kind)).collect(Collectors.toUnmodifiableSet());
    /** Blocks `storageAt` decides for (a closed lid or a block above means shut); every other kind is opened as it stands. */
    private static final Set<String> STORAGE_KINDS = Set.of("minecraft:chest", "minecraft:trapped_chest", "minecraft:barrel", SHULKER);
    /** The cells a store or take order may name in its {@code slot} for a block that has them (SLOTX): on top, under the fire, what is done. */
    public static final Set<String> CELLS = Set.of("input", "fuel", "result");
    /** A take order's {@code slot} for «всё»: every cell, the input and the fuel too. */
    public static final String ANY = "any";
    private static final Set<String> CELL_KINDS = Set.of("minecraft:furnace", "minecraft:blast_furnace", "minecraft:smoker", "minecraft:brewing_stand");
    /** How many chests and barrels the model's snapshot names. */
    private static final int NEARBY_NAMED = 5;
    private static final float SOUND_VOLUME = 0.5F;
    private static final float SOUND_PITCH = 1.0F;

    /** How the player's lines name a container: where to, where from, and the plain name for «нет …». */
    private record Words(String into, String from, String name) { }

    private static final Words CHEST_WORDS = new Words("в сундук", "из сундука", "сундука");
    private static final Map<String, Words> WORDS = Map.ofEntries(
            Map.entry("minecraft:barrel", new Words("в бочку", "из бочки", "бочки")),
            Map.entry(SHULKER, new Words("в шалкер", "из шалкера", "шалкера")),
            Map.entry("minecraft:furnace", new Words("в печь", "из печи", "печи")),
            Map.entry("minecraft:blast_furnace", new Words("в плавильную печь", "из плавильной печи", "плавильной печи")),
            Map.entry("minecraft:smoker", new Words("в коптильню", "из коптильни", "коптильни")),
            Map.entry("minecraft:brewing_stand", new Words("в варочную стойку", "из варочной стойки", "варочной стойки")),
            Map.entry("minecraft:hopper", new Words("в воронку", "из воронки", "воронки")),
            Map.entry("minecraft:dispenser", new Words("в раздатчик", "из раздатчика", "раздатчика")),
            Map.entry("minecraft:dropper", new Words("в выбрасыватель", "из выбрасывателя", "выбрасывателя")),
            Map.entry("minecraft:chest", CHEST_WORDS),
            Map.entry("minecraft:trapped_chest", new Words("в сундук-ловушку", "из сундука-ловушки", "сундука-ловушки")));

    private CompanionContainers() { }

    public static String into(String kind) {
        if (kind != null && kind.startsWith(MARKER)) return "в сундук у метки «" + kind.substring(MARKER.length()) + "»";
        return words(kind).into();
    }

    public static String from(String kind) { return words(kind).from(); }

    public static String nameOf(String kind) { return words(kind).name(); }

    private static Words words(String kind) { return kind == null ? CHEST_WORDS : WORDS.getOrDefault(kind, CHEST_WORDS); }

    /** A chest (a double one as a whole) or null: what an order without a named container uses. */
    static Container chestAt(ServerLevel level, BlockPos pos) {
        if (!level.hasChunkAt(pos)) return null;
        BlockState state = level.getBlockState(pos);
        return state.getBlock() instanceof ChestBlock chest ? ChestBlock.getContainer(chest, state, level, pos, false) : null;
    }

    /** A chest with something over its lid (a block, a cat): nobody opens it, the player neither. Its contents, else null. */
    static Container shutChest(ServerLevel level, BlockPos pos) {
        if (!level.hasChunkAt(pos) || chestAt(level, pos) != null) return null;
        BlockState state = level.getBlockState(pos);
        return state.getBlock() instanceof ChestBlock chest ? ChestBlock.getContainer(chest, state, level, pos, true) : null;
    }

    /**
     * «Сундуки рядом» for the model's snapshot: the chests and barrels within his chest search radius (at most 32), nearest first, a double
     * chest once (game 15.11: «сундука у нас нет» with a chest 4 blocks away). Where they stand, not what is inside: the client does not know
     * that, and a take order looks for itself. Barrels only while other containers are allowed. Nothing at all while a chunk of the radius is
     * not loaded here: «не видно» would then be a guess.
     */
    public static String nearbyLine(Level level, BlockPos center, int searchRadius, boolean barrels) {
        int radius = Math.min(32, searchRadius);
        for (int cx = (center.getX() - radius) >> 4; cx <= (center.getX() + radius) >> 4; cx++)
            for (int cz = (center.getZ() - radius) >> 4; cz <= (center.getZ() + radius) >> 4; cz++)
                if (level.getChunkSource().getChunkNow(cx, cz) == null) return "";
        List<BlockPos> found = new ArrayList<>();
        for (BlockPos pos : blockEntitiesNear(level, center, radius)) {
            Block block = level.getBlockState(pos).getBlock();
            if (block instanceof ChestBlock || barrels && block == Blocks.BARREL) found.add(pos.immutable());
        }
        found.sort(Comparator.comparingDouble(pos -> pos.distSqr(center)));
        List<String> named = new ArrayList<>();
        Set<BlockPos> seen = new HashSet<>();
        for (BlockPos pos : found) {
            if (named.size() == NEARBY_NAMED) break;
            BlockState state = level.getBlockState(pos);
            if (state.hasProperty(ChestBlock.TYPE) && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE
                    && seen.contains(pos.relative(ChestBlock.getConnectedDirection(state)))) continue;
            seen.add(pos);
            named.add((state.is(Blocks.BARREL) ? "бочка (minecraft:barrel)" : "сундук") + " " + pos.getX() + "," + pos.getY() + "," + pos.getZ()
                    + " (" + Math.round(Math.sqrt(pos.distSqr(center))) + " блоков)");
        }
        return ", сундуки рядом=" + (named.isEmpty() ? "не видно в " + radius + " блоках" : String.join(", ", named));
    }

    /** Block entities of loaded chunks within radius of center. */
    static List<BlockPos> blockEntitiesNear(Level level, BlockPos center, int radius) {
        List<BlockPos> found = new ArrayList<>();
        for (int cx = (center.getX() - radius) >> 4; cx <= (center.getX() + radius) >> 4; cx++) {
            for (int cz = (center.getZ() - radius) >> 4; cz <= (center.getZ() + radius) >> 4; cz++) {
                var chunk = level.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) continue;
                for (BlockPos pos : chunk.getBlockEntities().keySet()) if (pos.distSqr(center) <= radius * radius) found.add(pos);
            }
        }
        return found;
    }

    /** A chest (a double one as a whole), a barrel or a shulker box that can be opened now; null for any other block. */
    static Container storageAt(ServerLevel level, BlockPos pos) {
        if (!level.hasChunkAt(pos)) return null;
        BlockState state = level.getBlockState(pos);
        if (state.getBlock() instanceof ChestBlock chest) return ChestBlock.getContainer(chest, state, level, pos, false);
        boolean shulker = state.getBlock() instanceof ShulkerBoxBlock;
        if (shulker && !lidFree(level, pos, state) || !shulker && !state.is(Blocks.BARREL)) return null;
        return level.getBlockEntity(pos) instanceof Container box ? box : null;
    }

    /** The container at pos when the block is of the kind the order named (a furnace, a hopper...), else null. */
    static Container containerAt(ServerLevel level, BlockPos pos, String kind) {
        if (!level.hasChunkAt(pos) || !kind.equals(kindOf(level.getBlockState(pos)))) return null;
        if (STORAGE_KINDS.contains(kind)) return storageAt(level, pos);
        return level.getBlockEntity(pos) instanceof Container container ? container : null;
    }

    private static String kindOf(BlockState state) {
        return state.getBlock() instanceof ShulkerBoxBlock ? SHULKER : BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
    }

    /** A shulker box with a block against its lid does not open for a player either. */
    private static boolean lidFree(ServerLevel level, BlockPos pos, BlockState state) {
        BlockPos lid = pos.relative(state.getValue(ShulkerBoxBlock.FACING));
        return level.getBlockState(lid).getCollisionShape(level, lid).isEmpty();
    }

    /** The chests, and the barrels when allowed, the sorting works on: not trapped chests, and no shulker boxes (a box inside a box cannot be planned). */
    static boolean sortable(BlockState state, boolean barrels) {
        return state.is(Blocks.CHEST) || barrels && state.is(Blocks.BARREL);
    }

    /** Whether a step may name this cell of this block: a named cell only for a block with cells, «any» only for a take. */
    public static boolean cellOk(String kind, String cell, boolean take) {
        // A grindstone order carries there what the player left unsaid: no cell of a container.
        if (cell == null || "auto".equals(cell) || cell.startsWith("grind:")) return true;
        if (kind == null || !CELL_KINDS.contains(kind)) return false;
        // A furnace's result takes nothing put in; the brewing stand's «result» is its bottles, which do.
        if (!take && "result".equals(cell)) return "minecraft:brewing_stand".equals(kind);
        return CELLS.contains(cell) || take && ANY.equals(cell);
    }

    /** The slots of a cell: a furnace 0 on top, 1 under the fire, 2 done; a brewing stand 3 the ingredient, 4 blaze powder, 0–2 the bottles. Null for other blocks. */
    private static int[] cell(Container container, String cell) {
        boolean furnace = container instanceof AbstractFurnaceBlockEntity;
        if (!furnace && !(container instanceof BrewingStandBlockEntity)) return null;
        return switch (cell) {
            case "input" -> new int[] {furnace ? 0 : 3};
            case "fuel" -> new int[] {furnace ? 1 : 4};
            default -> furnace ? new int[] {2} : new int[] {0, 1, 2};
        };
    }

    /** The first slot of his bag holding this item, -1 when none. */
    static int slotOf(CompanionEntity owner, Item item) {
        for (int slot = 0; slot < owner.getContainerSize(); slot++) if (owner.getItem(slot).is(item)) return slot;
        return -1;
    }

    /** The first slot of this container holding this item, -1 when none (a null container: none). */
    static int slotOf(Container container, Item item) { return slotOf(container, item, (chest, slot) -> true); }

    /** The first slot of this container holding this item that the filter allows, -1 when none. */
    static int slotOf(Container container, Item item, java.util.function.BiPredicate<Container, Integer> allowed) {
        if (container == null) return -1;
        for (int slot = 0; slot < container.getContainerSize(); slot++)
            if (container.getItem(slot).is(item) && allowed.test(container, slot)) return slot;
        return -1;
    }

    /** Whether a take order may empty this slot without naming a cell: of a furnace or a brewing stand only what is done. */
    static boolean takeable(Container container, int slot) { return takeable(container, slot, "auto", false); }

    /**
     * Whether a take order may empty this slot: «any» every cell, a named cell its own; else of a furnace or a brewing stand only what
     * is done — or whichever cell holds a thing the order names by its id («забери уголь из печи»).
     */
    static boolean takeable(Container container, int slot, String cell, boolean namedThing) {
        if (ANY.equals(cell) || namedThing && !CELLS.contains(cell)) return true;
        int[] slots = cell(container, CELLS.contains(cell) ? cell : "result");
        if (slots == null) return true;
        for (int own : slots) if (own == slot) return true;
        return false;
    }

    /**
     * The slots a store order tries for this stack, in order: the named cell only; else plain fuel that does not cook in this block
     * only under the fire (coal waits in the bag when the fire holds another fuel, it never blocks the top), and blaze powder into the
     * stand's fuel before its ingredient. Anything else keeps the old order: a wooden pickaxe or a boat is fuel too, but is not burnt
     * unasked. Each slot still keeps its own rule ({@link #accepts}).
     */
    static int[] storeSlots(Level level, Container container, String cell, ItemStack stack) {
        int[] named = CELLS.contains(cell) ? cell(container, cell) : null;
        if (named != null) return named;
        if (container instanceof AbstractFurnaceBlockEntity furnace && plainFuel(stack) && !cooks(level, furnace, stack)) return new int[] {1};
        if (container instanceof BrewingStandBlockEntity) return new int[] {4, 3, 0, 1, 2};
        int[] all = new int[container.getContainerSize()];
        for (int slot = 0; slot < all.length; slot++) all[slot] = slot;
        return all;
    }

    // ponytail: a short list of what a player feeds a fire with; a mod's own fuel goes the old way (on top first, then the fire).
    private static boolean plainFuel(ItemStack stack) {
        return stack.is(net.minecraft.tags.ItemTags.COALS) || stack.is(net.minecraft.world.item.Items.COAL_BLOCK)
                || stack.is(net.minecraft.world.item.Items.BLAZE_ROD) || stack.is(net.minecraft.world.item.Items.LAVA_BUCKET);
    }

    private static boolean cooks(Level level, AbstractFurnaceBlockEntity furnace, ItemStack stack) {
        RecipeType<? extends net.minecraft.world.item.crafting.AbstractCookingRecipe> type = furnace instanceof BlastFurnaceBlockEntity ? RecipeType.BLASTING
                : furnace instanceof SmokerBlockEntity ? RecipeType.SMOKING : RecipeType.SMELTING;
        return level.getRecipeManager().getRecipeFor(type, new SingleRecipeInput(stack.copyWithCount(1)), level).isPresent();
    }

    /** The container's own rule for a slot (the furnace result takes nothing, its fuel slot only fuel), and no shulker box inside a shulker box. */
    static boolean accepts(Container container, int slot, ItemStack stack) {
        return container.canPlaceItem(slot, stack) && (!(container instanceof ShulkerBoxBlockEntity box) || box.canPlaceItemThroughFace(slot, stack, null));
    }

    /** Whether the open and close of this block is shown with a lid or a sound. */
    static boolean opens(BlockState state) {
        return state.getBlock() instanceof ChestBlock || state.getBlock() instanceof ShulkerBoxBlock || state.is(Blocks.BARREL);
    }

    /** A barrel shows it is open by its block state; a chest or a shulker box by the block event. */
    static void showBarrel(ServerLevel level, BlockPos pos, BlockState state, boolean open) {
        if (state.is(Blocks.BARREL)) level.setBlock(pos, state.setValue(BarrelBlock.OPEN, open), Block.UPDATE_ALL);
    }

    static void playOpen(ServerLevel level, BlockPos pos) {
        play(level, pos, SoundEvents.CHEST_OPEN, SoundEvents.BARREL_OPEN, SoundEvents.SHULKER_BOX_OPEN);
    }

    static void playClose(ServerLevel level, BlockPos pos) {
        play(level, pos, SoundEvents.CHEST_CLOSE, SoundEvents.BARREL_CLOSE, SoundEvents.SHULKER_BOX_CLOSE);
    }

    private static void play(ServerLevel level, BlockPos pos, SoundEvent chest, SoundEvent barrel, SoundEvent shulker) {
        BlockState state = level.getBlockState(pos);
        if (!opens(state)) return;
        SoundEvent sound = state.is(Blocks.BARREL) ? barrel : state.getBlock() instanceof ShulkerBoxBlock ? shulker : chest;
        level.playSound(null, pos, sound, SoundSource.BLOCKS, SOUND_VOLUME, SOUND_PITCH);
    }
}
