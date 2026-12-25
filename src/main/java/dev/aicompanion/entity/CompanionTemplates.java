package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.WallSignBlock;
import net.minecraft.world.level.block.WallTorchBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Reads a building from the game's structure templates (no file of ours) as the cells to build, without air, voids, jigsaws, entities and
 * the plants and snow the template's ground carries: those are no part of the building, and their cells count as its air.
 */
final class CompanionTemplates {
    /** A block to place, relative to the building's corner; {@code stage} orders the work from the floor up. */
    record Cell(BlockPos rel, BlockState state, int stage) { }
    record Loaded(int sizeX, int sizeY, int sizeZ, List<Cell> cells) { }

    /** Doors and beds come last, like a player's: a door closes the way in, a bed stands on a floor he still has to walk. */
    private static final int BEDS = 1000, DOORS = 1001, LATE = 500;

    /** What was read, by the template it was read of: a datapack reload brings other templates. Server thread only. */
    private static final Map<StructureTemplate, Map<Rotation, Loaded>> READ = new WeakHashMap<>();

    private CompanionTemplates() { }

    /** The template of the building turned {@code rotation} (by the game's own rules for a template), or null when the game has none by that id. */
    static Loaded load(ServerLevel level, CompanionVillageBuildings.Building building, Rotation rotation) {
        var template = level.getServer().getStructureManager().get(building.template()).orElse(null);
        return template == null ? null : READ.computeIfAbsent(template, any -> new EnumMap<>(Rotation.class)).computeIfAbsent(rotation, turn -> read(level, building, template, turn));
    }

    private static Loaded read(ServerLevel level, CompanionVillageBuildings.Building building, StructureTemplate template, Rotation rotation) {
        // The template's saved form is the public view of its palette and blocks. Block entities (the «nbt» of a block) are never read: they stand empty.
        CompoundTag tag = template.save(new CompoundTag());
        ListTag size = tag.getList("size", Tag.TAG_INT);
        List<BlockState> palette = new ArrayList<>();
        for (Tag entry : tag.getList("palette", Tag.TAG_COMPOUND)) palette.add(NbtUtils.readBlockState(level.holderLookup(Registries.BLOCK), (CompoundTag) entry));
        Map<BlockPos, BlockState> solid = new HashMap<>();
        for (Tag entry : tag.getList("blocks", Tag.TAG_COMPOUND)) {
            CompoundTag block = (CompoundTag) entry;
            BlockState state = palette.get(block.getInt("state"));
            ListTag at = block.getList("pos", Tag.TAG_INT);
            if (!state.isAir() && !state.is(Blocks.STRUCTURE_VOID) && !state.is(Blocks.JIGSAW) && !groundCover(state)) solid.put(new BlockPos(at.getInt(0), at.getInt(1), at.getInt(2)), state);
        }
        // What overhangs (eaves), and what stands on it, comes after the layers beside it: put up first it hides their faces from the ground
        // (the 5×5 house's roof is ordered the same way by hand).
        Set<BlockPos> late = new HashSet<>();
        List<BlockPos> bottomUp = solid.keySet().stream().sorted(Comparator.comparingInt(BlockPos::getY)).toList();
        // Upper floors must be walkable before the next storey closes around them.
        if (!CompanionVillageBuildings.HOMES.contains(building))
            for (BlockPos rel : bottomUp) if (rel.getY() > 0 && (!solid.containsKey(rel.below()) || late.contains(rel.below()))) late.add(rel);
        List<Cell> cells = new ArrayList<>();
        for (BlockPos rel : bottomUp) if (!secondHalf(solid.get(rel))) cells.add(new Cell(rel, solid.get(rel), stage(solid.get(rel), rel, late.contains(rel))));
        return turn(new Loaded(size.getInt(0), size.getInt(1), size.getInt(2), List.copyOf(cells)), rotation);
    }

    /** Grass, ferns, flowers, a dead bush, a layer of snow: they grow or fall on the ground, and he cannot pick them up whole (nor does a building need them). */
    static boolean groundCover(BlockState state) {
        return state.is(BlockTags.FLOWERS) || state.is(Blocks.SHORT_GRASS) || state.is(Blocks.TALL_GRASS) || state.is(Blocks.FERN) || state.is(Blocks.LARGE_FERN)
                || state.is(Blocks.DEAD_BUSH) || state.is(Blocks.SNOW);
    }

    /** The building turned the way StructureTemplate turns a template (cells and block states), its footprint's lowest corner kept at the origin. */
    private static Loaded turn(Loaded read, Rotation rotation) {
        if (rotation == Rotation.NONE) return read;
        // The footprint's other corner decides how far the turn pushed it below zero (its first corner, the origin, stays).
        BlockPos far = StructureTemplate.transform(new BlockPos(read.sizeX() - 1, 0, read.sizeZ() - 1), Mirror.NONE, rotation, BlockPos.ZERO);
        int shiftX = -Math.min(0, far.getX()), shiftZ = -Math.min(0, far.getZ());
        List<Cell> cells = new ArrayList<>();
        for (Cell cell : read.cells()) {
            BlockPos at = StructureTemplate.transform(cell.rel(), Mirror.NONE, rotation, BlockPos.ZERO).offset(shiftX, 0, shiftZ);
            cells.add(new Cell(at, cell.state().rotate(rotation), cell.stage()));
        }
        boolean swap = rotation == Rotation.CLOCKWISE_90 || rotation == Rotation.COUNTERCLOCKWISE_90;
        return new Loaded(swap ? read.sizeZ() : read.sizeX(), read.sizeY(), swap ? read.sizeX() : read.sizeZ(), List.copyOf(cells));
    }

    /** The upper half of a door and the head of a bed are put down with the lower half and the foot. */
    private static boolean secondHalf(BlockState state) {
        return state.getBlock() instanceof DoorBlock && state.getValue(DoorBlock.HALF) == DoubleBlockHalf.UPPER
                || state.getBlock() instanceof BedBlock && state.getValue(BedBlock.PART) == BedPart.HEAD;
    }

    /** A layer at a time; in a layer what hangs on a wall (a torch, a ladder) after the wall, so it finds its wall. */
    private static int stage(BlockState state, BlockPos rel, boolean late) {
        if (state.getBlock() instanceof DoorBlock) return DOORS;
        if (state.getBlock() instanceof BedBlock) return BEDS;
        boolean hangs = state.getBlock() instanceof WallTorchBlock || state.getBlock() instanceof LadderBlock || state.getBlock() instanceof WallSignBlock;
        return (late ? LATE : 0) + rel.getY() * 2 + (hangs ? 1 : 0);
    }
}
