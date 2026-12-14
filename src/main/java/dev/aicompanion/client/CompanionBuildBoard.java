package dev.aicompanion.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.aicompanion.OpenRouterConfig;
import dev.aicompanion.entity.CompanionBuildStand;
import dev.aicompanion.client.CompanionBuildingsScreen.Line;
import dev.aicompanion.entity.CompanionBuildPlacement.Preview;
import dev.aicompanion.entity.CompanionBuildPlacement.Site;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

import java.util.List;

import static dev.aicompanion.client.CompanionBuildEasel.*;
import static dev.aicompanion.client.settings.CompanionMenuStyle.*;

/** The interactive slate and hit targets share the easel's fixed incline. */
record CompanionBuildBoard(Vec3 base, Direction facing) {
    enum Button {
        PAUSE(5, 40, "Пауза"), RESUME(48, 67, "Продолжить"), CANCEL(118, 51, "Отменить");

        final int x, width;
        final String label;

        Button(int x, int width, String label) {
            this.x = x;
            this.width = width;
            this.label = label;
        }

        boolean enabled(boolean paused) {
            return switch (this) {
                case PAUSE -> !paused;
                case RESUME -> paused;
                case CANCEL -> true;
            };
        }
    }

    private static final Button[] BUTTONS = Button.values();
    private static final int WIDTH = 174, HEIGHT = 174, BUTTON_Y = 149, BUTTON_H = 20;
    private static final float SCALE = SIDE / WIDTH;
    private static final double COS = Math.cos(Math.toRadians(LEAN)), SIN = Math.sin(Math.toRadians(LEAN));
    static final int VISIBLE_ROWS = 9; // One pinned group heading and eight list lines.
    private static final int WARNING = 0xffffab94;

    static CompanionBuildBoard stand(Preview model, Site site, ClientLevel level) {
        var stand = CompanionBuildStand.at(model, site, level);
        return new CompanionBuildBoard(stand.base(), stand.facing());
    }

    AABB chest() { return CompanionBuildStand.chest(base, facing); }

    void drawChest(RenderLevelStageEvent event, MultiBufferSource.BufferSource buffers, Matrix4f lightView) {
        var box = chest();
        var center = box.getCenter();
        var offset = center.subtract(event.getCamera().getPosition());
        if (offset.lengthSqr() > 96 * 96 || lightView == null && !event.getFrustum().isVisible(box)) return;
        var mc = Minecraft.getInstance();
        PoseStack pose = new PoseStack();
        if (lightView != null) pose.mulPose(lightView);
        pose.translate(offset.x, offset.y - box.getYsize() / 2, offset.z);
        pose.mulPose(Axis.YP.rotationDegrees(-facing.toYRot()));
        float scale = CompanionBuildStand.CHEST_SCALE;
        pose.scale(scale, scale, scale);
        pose.translate(-.5, 0, -.5);
        mc.getBlockRenderer().renderSingleBlock(Blocks.CHEST.defaultBlockState(), pose, buffers,
                LevelRenderer.getLightColor(mc.level, BlockPos.containing(center)), OverlayTexture.NO_OVERLAY);
        buffers.endBatch();
    }

    private double normal(Vec3 v) {
        return COS * (v.x * facing.getStepX() + v.z * facing.getStepZ()) + SIN * v.y;
    }

    /** Return the face hit even outside the buttons, so boards occlude other boards. */
    Vec3 intersect(Vec3 eye, Vec3 ray, double reach) {
        double toward = normal(ray);
        if (Math.abs(toward) < 1e-6) return null;
        double t = normal(base.subtract(eye)) / toward;
        if (t <= 0 || t > reach) return null;
        Vec3 hit = eye.add(ray.scale(t));
        double height = (hit.y - base.y) / COS;
        return Math.abs(horizontal(hit)) <= SIDE / 2 && height >= BOTTOM && height <= BOTTOM + SIDE ? hit : null;
    }

    private double horizontal(Vec3 hit) {
        return (hit.x - base.x) * facing.getStepZ() - (hit.z - base.z) * facing.getStepX();
    }

    boolean inFront(Vec3 eye) { return normal(eye.subtract(base)) > 0; }

    Button button(Vec3 hit) {
        double x = WIDTH / 2.0 + horizontal(hit) / SCALE;
        double y = HEIGHT - ((hit.y - base.y) / COS - BOTTOM) / SCALE;
        if (y < BUTTON_Y || y >= BUTTON_Y + BUTTON_H) return null;
        for (Button button : BUTTONS) if (x >= button.x && x < button.x + button.width) return button;
        return null;
    }

    PoseStack drawStand(RenderLevelStageEvent event, MultiBufferSource.BufferSource buffers, Matrix4f lightView) {
        Vec3 offset = base.subtract(event.getCamera().getPosition());
        if (offset.lengthSqr() > 96 * 96 || lightView == null && !event.getFrustum().isVisible(
                new AABB(base.x - 2.2, base.y, base.z - 2.2, base.x + 2.2, base.y + 2.05, base.z + 2.2))) return null;
        PoseStack pose = new PoseStack();
        if (lightView != null) pose.mulPose(lightView);
        pose.translate(offset.x, offset.y, offset.z);
        pose.mulPose(Axis.YP.rotationDegrees(-facing.toYRot()));
        CompanionBuildEasel.draw(pose, buffers, base, facing, offset.lengthSqr(), lightView != null);
        return pose;
    }

    void draw(RenderLevelStageEvent event, CompanionBuildSheet sheet, List<Line> rows,
              boolean paused, boolean confirm, Button hover, int first) {
        var mc = Minecraft.getInstance();
        var buffers = mc.renderBuffers().bufferSource();
        PoseStack pose = drawStand(event, buffers, null);
        if (pose == null) return;
        Vec3 offset = base.subtract(event.getCamera().getPosition());
        var font = mc.font;
        boolean supplies = OpenRouterConfig.BUILD_SITE_CHEST.get();
        if (normal(offset) >= 0) return;
        pose.mulPose(Axis.XP.rotationDegrees(-LEAN));
        var center = base.add(0, 1, 0);
        int light = LevelRenderer.getLightColor(mc.level, BlockPos.containing(center));
        int paperLight = LevelRenderer.getLightColor(mc.level, BlockPos.containing(center.relative(facing.getCounterClockWise(), 1.54)));
        sheet.draw(event, pose, buffers, offset.lengthSqr() < 32 * 32, paperLight);
        pose.translate(-SIDE / 2, BOTTOM + SIDE, 0);
        pose.scale(SCALE, -SCALE, SCALE);
        var panel = new CompanionBuildInk(pose.last(), buffers, light);
        panel.rect(0, 0, WIDTH, HEIGHT, 0, PANEL);
        panel.rect(0, 0, WIDTH, 1, .15F, ACCENT);
        panel.rect(5, 27, WIDTH - 10, 1, .15F, LINE);
        panel.rect(0, HEIGHT - 1, WIDTH, 1, .15F, LINE);
        boolean scrolling = rows != null && rows.size() > VISIBLE_ROWS;
        if (scrolling) {
            int track = BUTTON_Y - 36;
            int thumb = Math.max(6, track * VISIBLE_ROWS / rows.size());
            int y = 31 + (track - thumb) * first / (rows.size() - VISIBLE_ROWS);
            if (y > 31) panel.rect(WIDTH - 4, 31, 2, y - 31, .15F, LINE);
            if (y + thumb < 31 + track) panel.rect(WIDTH - 4, y + thumb, 2, 31 + track - y - thumb, .15F, LINE);
            panel.rect(WIDTH - 5, y, 4, thumb, .15F, ACCENT);
        }
        for (Button b : BUTTONS) {
            boolean highlighted = b == hover && b.enabled(paused) || b == Button.CANCEL && confirm;
            int border = highlighted ? b == Button.CANCEL ? WARNING : ACCENT : LINE;
            buttonFrame(panel, b.x, b.width, border);
        }
        buffers.endBatch(CompanionBuildInk.SURFACE);

        pose.translate(0, 0, .35F);
        for (Button b : BUTTONS) {
            String label = b == Button.CANCEL && confirm ? "Точно?" : b.label;
            int color = !b.enabled(paused) ? 0xff78847b : b == Button.CANCEL ? WARNING : ACCENT;
            panel.text(label, b.x + (b.width - font.width(label)) / 2, BUTTON_Y + 6, color);
        }
        String title = CompanionBuildingsScreen.display(sheet.preview.name());
        panel.text(title, (WIDTH - font.width(title)) / 2, 5, INK);
        if (rows == null || rows.isEmpty()) {
            panel.text(rows == null ? "Проверяю материалы…" : "Всё установлено", 5, 34, INK);
            buffers.endBatch();
            return;
        }
        // Repeat the current section above the list when its heading has scrolled out of view.
        int start = first + 1;
        if (start < rows.size() && rows.get(start).icon().isEmpty()) start++;
        int header = start - 1;
        while (header > 0 && !rows.get(header).icon().isEmpty()) header--;
        var group = rows.get(header);
        String heading = supplies ? "Есть / нужно" : "В сумке / нужно";
        panel.text("Материал", 5, 17, MUTED);
        panel.text(heading, WIDTH - 5 - font.width(heading), 17, MUTED);
        panel.text(font.plainSubstrByWidth(group.label(), WIDTH - 15), 5, 31, group.color());
        int rowY = 42;
        for (int i = start; i < Math.min(rows.size(), start + VISIBLE_ROWS - 1); i++) {
            var row = rows.get(i);
            if (row.icon().isEmpty()) {
                if (i == start + VISIBLE_ROWS - 2) break;
                group = row;
                panel.text(group.label(), 5, rowY + 2, group.color());
                rowY += 13;
                continue;
            }
            int countX = WIDTH - (scrolling ? 10 : 5) - font.width(row.value());
            String label = row.label();
            if (font.width(label) > countX - 24) label = font.plainSubstrByWidth(label, countX - 24 - font.width("…")) + "…";
            panel.text(label, 19, rowY + 2, INK);
            panel.text(row.value(), countX, rowY + 2, group.color());
            pose.pushPose();
            pose.translate(10, rowY + 6, 1);
            pose.scale(12, -12, 1);
            mc.getItemRenderer().renderStatic(row.icon(), ItemDisplayContext.GUI, light,
                    OverlayTexture.NO_OVERLAY, pose, buffers, mc.level, 0);
            pose.popPose();
            rowY += 13;
        }
        buffers.endBatch();
    }

    private static void buttonFrame(CompanionBuildInk ink, int x, int width, int color) {
        ink.rect(x, BUTTON_Y, width, 1, .15F, color);
        ink.rect(x, BUTTON_Y + BUTTON_H - 1, width, 1, .15F, color);
        ink.rect(x, BUTTON_Y + 1, 1, BUTTON_H - 2, .15F, color);
        ink.rect(x + width - 1, BUTTON_Y + 1, 1, BUTTON_H - 2, .15F, color);
    }
}
