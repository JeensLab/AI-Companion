package dev.aicompanion.gametest;

import com.google.gson.JsonParser;
import dev.aicompanion.CompanionDiagnostics;
import dev.aicompanion.entity.CompanionEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.loading.FMLPaths;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Ore inside rock is not seen, so a test of the tunnel to an ore needs the ore in sight first: a thin peephole, the solid cells his sight
 * ray to the middle of one face of the ore crosses set to air. Inside the rock such a line is one block high, or a pocket closed off by
 * one-high cells: no way he can walk. Where it goes into the ground the open sky would make each cut cell a trench he steps into and walks
 * down, so every other cut cell under the open sky gets a lid of what was cut, a block on the ground beside the line: no two such cells in
 * a row are open, so the trench is no way, and the open one leaves the head room to climb out of a step under it. Where the line drops two
 * cells in one column, the upper one is lidded whatever its turn: open, the two would be a pit to start the stairs from. Fluids and open
 * cells on the line are left as they are.
 * <p>
 * A cut cell under a step of his stairs would leave the step without a floor, and the planner takes another column: a test whose stairs must
 * run down one column keeps the line above their floors (the top face of a buried ore) or walls the column in.
 */
final class CompanionOreSight {
    private CompanionOreSight() { }

    /** The cells a peephole cut and the lids it laid, absolute positions. */
    record Peep(Set<BlockPos> cut, Set<BlockPos> lids) { }

    /** Opens a line of sight from the companion's eyes now to the ore (a position relative to the test arena). */
    static Peep peep(GameTestHelper h, CompanionEntity companion, BlockPos ore) {
        Vec3 eye = companion.getEyePosition();
        Vec3 middle = h.absolutePos(ore).getCenter();
        return peep(h, companion, ore, Direction.getNearest(eye.x - middle.x, eye.y - middle.y, eye.z - middle.z));
    }

    /** The same, to a chosen face of the ore (when the face nearest to him is a block the test needs to keep). */
    static Peep peep(GameTestHelper h, CompanionEntity companion, BlockPos ore, Direction face) {
        var level = h.getLevel();
        BlockPos at = h.absolutePos(ore);
        Vec3 end = at.getCenter().add(face.getStepX() * .52, face.getStepY() * .52, face.getStepZ() * .52);
        // The very cells the sight ray crosses (CompanionOre.visible walks the same line).
        Set<BlockPos> line = new LinkedHashSet<>();
        BlockGetter.traverseBlocks(companion.getEyePosition(), end, line, (cells, cell) -> { cells.add(cell.immutable()); return null; }, cells -> null);
        Map<BlockPos, BlockState> was = new LinkedHashMap<>();
        for (BlockPos cell : line) {
            BlockState state = level.getBlockState(cell);
            if (cell.equals(at) || state.getCollisionShape(level, cell).isEmpty()) continue;
            level.setBlock(cell, Blocks.AIR.defaultBlockState(), 3);
            was.put(cell, state);
        }
        Set<BlockPos> lids = new LinkedHashSet<>();
        boolean lidded = false;
        for (var cut : was.entrySet()) {
            BlockPos above = cut.getKey().above();
            boolean underSky = !line.contains(above) && level.getBlockState(above).isAir() && level.canSeeSky(above) && !companion.getBoundingBox().intersects(new AABB(above));
            // Every other cell under the sky: a lid breaks the trench, and the open cell beside it leaves him the head room to climb out of a step
            // there. A cell with a cut cell under it is lidded always: open, the two are a pit two deep.
            boolean lid = underSky && (!lidded || was.containsKey(cut.getKey().below()));
            if (lid) {
                level.setBlock(above, cut.getValue(), 3);
                lids.add(above);
            }
            lidded = lid;
        }
        return new Peep(was.keySet(), lids);
    }

    /**
     * What he dug himself: the cells open now in the box (corners relative to the arena, a box that was solid; air or water that ran in) that
     * the peephole did not cut, and the lids that are open now.
     */
    static int dug(GameTestHelper h, Peep peep, BlockPos from, BlockPos to) {
        int dug = 0;
        for (BlockPos cell : BlockPos.betweenClosed(from, to)) if (!peep.cut().contains(h.absolutePos(cell)) && open(h, h.absolutePos(cell))) dug++;
        for (BlockPos lid : peep.lids()) if (open(h, lid)) dug++;
        return dug;
    }

    /**
     * The height, relative to the arena, of the stand his first ore tunnel was planned from, as the diagnostics keep it ({@code ore_tunnel_planned});
     * null when he planned none. Stairs dug from the surface begin at its height, or one lower: the first cell the line cuts in the ground lies under
     * the line's own air and cannot be lidded, a step one deep. Begun in a pit the peephole left open, lower still.
     */
    static Integer firstStandY(GameTestHelper h, CompanionEntity companion) {
        CompanionDiagnostics.flush();
        Path directory = FMLPaths.GAMEDIR.get().resolve("logs").resolve("aicompanion");
        String entity = "\"entity\":\"" + companion.getUUID() + "\"";
        // The older file first: a long run may have rolled the first plan into it.
        for (String name : List.of("companion-1.jsonl", "companion-latest.jsonl")) {
            Path file = directory.resolve(name);
            if (!Files.exists(file)) continue;
            try {
                for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                    if (!line.contains("\"event\":\"ore_tunnel_planned\"") || !line.contains(entity)) continue;
                    Matcher y = Pattern.compile("y=(-?\\d+)").matcher(JsonParser.parseString(line).getAsJsonObject().get("stand").getAsString());
                    if (y.find()) return Integer.parseInt(y.group(1)) - h.absolutePos(BlockPos.ZERO).getY();
                }
            } catch (IOException error) {
                h.fail("The diagnostics could not be read: " + error);
            }
        }
        return null;
    }

    /** For the messages of the asserts: the cells of the box cut by the peephole (c), open of his own (o), and the lids still lying (s). */
    static String cells(GameTestHelper h, Peep peep, BlockPos from, BlockPos to) {
        StringBuilder text = new StringBuilder();
        for (BlockPos cell : BlockPos.betweenClosed(from, to)) {
            BlockPos at = h.absolutePos(cell);
            String mark = peep.cut().contains(at) ? "c" : open(h, at) ? "o" : null;
            if (mark != null) text.append(' ').append(mark).append(cell.toShortString().replace(" ", ""));
        }
        BlockPos zero = h.absolutePos(BlockPos.ZERO);
        for (BlockPos lid : peep.lids()) if (!open(h, lid)) text.append(" s").append(lid.subtract(zero).toShortString().replace(" ", ""));
        return text.toString();
    }

    private static boolean open(GameTestHelper h, BlockPos at) { return h.getLevel().getBlockState(at).getCollisionShape(h.getLevel(), at).isEmpty(); }
}
