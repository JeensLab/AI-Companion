package dev.aicompanion.client;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.aicompanion.entity.CompanionBuildPlacement;
import dev.aicompanion.entity.CompanionBuildStand;
import dev.aicompanion.entity.CompanionFoundation;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import org.joml.Matrix4f;

import java.util.HashMap;
import java.util.Map;

/** A single cached isometric model per catalogue row. */
final class CompanionBuildThumbnails {
    private record Model(CompanionBuildGhost mesh, Matrix4f transform, float paperSize) { }
    private static final Map<String, Model> models = new HashMap<>();
    private static boolean reading;

    private CompanionBuildThumbnails() { }

    static void clear() {
        for (var model : models.values()) if (model != null) model.mesh.close();
        models.clear();
        reading = false;
    }

    static void draw(GuiGraphics graphics, String name, int x, int y, int size) {
        if (CompanionFoundation.NAME.equals(name)) {
            models.computeIfAbsent(name, unused -> bake(CompanionFoundation.preview(3, 3, CompanionFoundation.Material.COBBLESTONE)));
        } else if (!reading && !models.containsKey(name)) {
            reading = CompanionGhostPlacement.onServer(player -> CompanionBuildPlacement.preview(player.serverLevel(), name, 0), preview -> {
                reading = false;
                if (!models.containsKey(name)) models.put(name, preview == null ? null : bake(preview));
            });
        }
        Model model = models.get(name);
        if (model == null) return;
        graphics.flush();
        var matrix = new Matrix4f(RenderSystem.getModelViewMatrix()).mul(graphics.pose().last().pose())
                .translate(x + size / 2F, y + size / 2F, 80).scale(size, -size, size).mul(model.transform);
        model.mesh.thumbnail(matrix, LightTexture.FULL_BRIGHT);
    }

    static void onPaper(CompanionBuildPlacement.Preview preview, Matrix4f matrix, int light) {
        Model model = models.computeIfAbsent(preview.name(), name -> bake(preview));
        model.mesh.thumbnail(matrix.scale(model.paperSize, -model.paperSize, 3).mul(model.transform), light);
    }

    private static Model bake(CompanionBuildPlacement.Preview preview) {
        var mesh = new CompanionBuildGhost();
        mesh.bake(preview.blocks());
        var front = CompanionBuildStand.front(preview);
        var rotation = new Matrix4f().rotateX((float) Math.toRadians(24)).rotateY((float) Math.toRadians(front.toYRot() - 32));
        float w = preview.sizeX(), h = preview.sizeY(), d = preview.sizeZ();
        float wide = Math.abs(rotation.m00()) * w + Math.abs(rotation.m20()) * d;
        float tall = Math.abs(rotation.m01()) * w + Math.abs(rotation.m11()) * h + Math.abs(rotation.m21()) * d;
        // The menu icons are square. Wide buildings can use the spare space on both sides of the drawing.
        float size = Math.max(wide, tall);
        return new Model(mesh, rotation.scale(1 / size).translate(-w / 2, -h / 2, -d / 2),
                size * Math.min(106 / wide, 74 / tall));
    }
}
