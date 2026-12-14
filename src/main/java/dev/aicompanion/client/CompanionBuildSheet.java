package dev.aicompanion.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.aicompanion.entity.CompanionBuildPlacement.Preview;
import dev.aicompanion.entity.CompanionBuildStand;
import dev.aicompanion.entity.CompanionVillageBuildings;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.IronBarsBlock;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

/** The hinged sheet shows the complete template even after parts of the ghost have been built. */
final class CompanionBuildSheet {
    private static final int W = 144, H = 186;
    private static final float UNIT = .00755F;
    static final float WIDTH = W * UNIT, HEIGHT = H * UNIT;
    private static final int PAPER = 0xffffe6b9, GRID = 0xffe8cda3, INK = 0xff243044, ENTRY = 0xffbf5417;
    private static final byte WALL = 1, WINDOW = 2, DOOR = 3;

    final Preview preview;
    private final int width, depth;
    private final byte[][] cells;
    private final String dimensions;
    private final int entryX, entryZ;

    CompanionBuildSheet(Preview preview, Direction front) {
        this.preview = preview;
        Direction right = front.getCounterClockWise();
        width = right.getStepX() != 0 ? preview.sizeX() : preview.sizeZ();
        depth = front.getStepX() != 0 ? preview.sizeX() : preview.sizeZ();
        // The footer uses the catalogue axes. Dimension lines follow the actual facade.
        dimensions = CompanionBuildingsScreen.dimensions(CompanionVillageBuildings.find(preview.name()));
        cells = new byte[depth][width];
        var door = CompanionBuildStand.door(preview);
        entryX = door == null ? -1 : project(door.rel(), right, width);
        entryZ = door == null ? -1 : project(door.rel(), front, depth);
        // Slice at window height, keeping the door towards the bottom of the paper for all four rotations.
        int cut = door == null ? 2 : door.rel().getY() + 1;
        for (var block : preview.blocks()) {
            BlockPos pos = block.rel();
            if (pos.getY() != cut) continue;
            var state = block.state();
            byte tile;
            if (state.getBlock() instanceof DoorBlock) tile = DOOR;
            else if (state.getBlock() instanceof IronBarsBlock) tile = WINDOW;
            else if (state.isCollisionShapeFullBlock(EmptyBlockGetter.INSTANCE, pos)) tile = WALL;
            else continue;
            cells[project(pos, front, depth)][project(pos, right, width)] = tile;
        }
    }

    private static int project(BlockPos p, Direction axis, int size) {
        int coordinate = p.getX() * axis.getStepX() + p.getZ() * axis.getStepZ();
        return axis.getAxisDirection() == Direction.AxisDirection.NEGATIVE ? size - 1 + coordinate : coordinate;
    }

    /** Shared by the wooden frame and the paper. Origin is the lower left corner of the page. */
    static void mount(PoseStack pose) {
        pose.translate(CompanionBuildEasel.HALF_WIDTH + .02F, .435F, .015F);
        pose.mulPose(Axis.YP.rotationDegrees(-10));
        pose.translate(.088F, 0, 0);
    }

    void draw(RenderLevelStageEvent event, PoseStack pose, MultiBufferSource.BufferSource buffers, boolean close, int light) {
        pose.pushPose();
        mount(pose);
        pose.translate(0, HEIGHT, 0);
        pose.scale(UNIT, -UNIT, UNIT);
        var ink = new CompanionBuildInk(pose.last(), buffers, light);
        ink.rect(0, 0, W, H - 12, 0, PAPER);
        ink.rect(0, H - 12, W - 12, 12, 0, PAPER);
        for (int i = 0; i < 6; i++) {
            ink.rect(W - 12, H - 12 + i * 2, 12 - 2 * i, 2, .35F, 0xfffff3d2);
        }
        if (close) {
            for (int i = 6; i < W; i += 6) ink.rect(i, 0, .52F, i < W - 12 ? H : H - 12, .1F, GRID);
            for (int i = 6; i < H; i += 6) ink.rect(0, i, i < H - 12 ? W : W - 12, .52F, .1F, GRID);
        }
        float step = Math.min(88F / width, 55F / depth);
        float left = (W - width * step) / 2, top = 131 - depth * step / 2;
        floor(ink, left, top, step);
        buffers.endBatch(CompanionBuildInk.SURFACE);
        pose.translate(0, 0, .85F);
        ink.centered("План строительства", W / 2F, 8, INK);
        ink.centered(dimensions, W / 2F, H - 14, INK);
        ink.centered(Integer.toString(width), W / 2F, top - 12, INK);
        ink.centered(Integer.toString(depth), left - 11, 127, INK);
        buffers.endBatch();
        // Compress only the relief. The thumbnail still depth-tests against the page and nearby blocks.
        var model = new Matrix4f(event.getModelViewMatrix()).mul(pose.last().pose()).translate(W / 2F, 54, 2.2F);
        CompanionBuildThumbnails.onPaper(preview, model, light);
        pose.popPose();
    }

    private void floor(CompanionBuildInk ink, float left, float top, float step) {
        float w = width * step, h = depth * step;
        ink.rect(left, top - 8.5F, w, 1, .2F, INK);
        ink.rect(left - 11.5F, top, 1, h, .2F, INK);
        for (int i = 0; i <= 1; i++) {
            ink.rect(left + w * i - .5F, top - 11, 1.3F, 6, .2F, INK);
            ink.rect(left - 14, top + h * i - .5F, 6, 1.3F, .2F, INK);
        }
        ink.rect(W / 2F - 7, top - 13, 14, 10, .4F, PAPER);
        ink.rect(left - 18, 126, 14, 10, .4F, PAPER);
        for (int row = 0; row < depth; row++) for (int col = 0; col < width; col++) {
            byte cell = cells[row][col];
            if (cell == 0 || cell == DOOR) continue;
            float x = left + step * col, y = top + step * row;
            ink.rect(x, y, step, step, .3F, INK);
            ink.rect(x + .75F, y + .75F, step - 1.5F, step - 1.5F, .45F, cell == WALL ? 0xff616778 : PAPER);
            if (cell == WINDOW) {
                if ((col > 0 && cells[row][col - 1] != 0) || (col + 1 < width && cells[row][col + 1] != 0))
                    ink.rect(x, y + step / 2 - .5F, step, 1, .6F, INK);
                else ink.rect(x + step / 2 - .5F, y, 1, step, .6F, INK);
            }
        }
        if (entryX < 0) return;
        float x = left + step * (entryX + .5F), y = top + step * (entryZ + .5F);
        if (entryX + 1 < width && cells[entryZ][entryX + 1] == DOOR) x += step / 2;
        else if (entryX > 0 && cells[entryZ][entryX - 1] == DOOR) x -= step / 2;
        ink.rect(x - 1, y, 2, 9, .65F, ENTRY);
        for (int i = 1; i <= 3; i++) {
            ink.rect(x - 1 - i, y + i, 2, 1.5F, .65F, ENTRY);
            ink.rect(x - 1 + i, y + i, 2, 1.5F, .65F, ENTRY);
        }
    }
}
