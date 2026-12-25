package dev.aicompanion.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import dev.aicompanion.OpenRouterConfig;
import dev.aicompanion.entity.CompanionBuildPlans;
import dev.aicompanion.client.CompanionBuildingsScreen.Line;
import dev.aicompanion.entity.CompanionBuildPlacement.Preview;
import dev.aicompanion.entity.CompanionBuildPlacement.Site;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Each accepted order owns its mesh until completion or explicit removal, independently of the live selector. */
final class CompanionBuildSites {
    private static final List<Placed> sites = new ArrayList<>();
    private static final Map<Site, CompanionBuildBoard> chests = new LinkedHashMap<>();
    private static ClientLevel world;
    private static ByteBufferBuilder shadowBytes;
    private static MultiBufferSource.BufferSource shadowBuffers;
    private static List<Site> paused = List.of();
    private static int ticks;
    private static boolean checking;
    private record Target(Placed placed, CompanionBuildBoard.Button button, Screen screen, Site chest) { }
    private static Target pointed;

    private static final class Placed {
        final Site site;
        CompanionBuildGhost mesh;
        final Preview preview;
        final Set<BlockPos> hidden = new HashSet<>();
        Set<BlockPos> replacements = Set.of();
        long checkedAt = Long.MIN_VALUE;
        final AABB bounds;
        final Set<BlockPos> cells = new HashSet<>();
        final CompanionBuildBoard board;
        final CompanionBuildSheet sheet;
        List<Line> rows;
        int first;
        long confirmUntil, busyUntil;

        void draw(RenderLevelStageEvent event, int transparency) {
            // Inspect only visible sites, at most once per world tick. Camera movement needs no new buffer.
            if (checkedAt != world.getGameTime()) {
                checkedAt = world.getGameTime();
                boolean changed = preview.refreshHidden(world, site.corner(), replacements, hidden);
                if (mesh == null || changed) {
                    if (mesh == null) mesh = new CompanionBuildGhost();
                    mesh.bake(preview.blocks().stream().filter(block -> !hidden.contains(block.rel())).toList());
                }
            }
            mesh.draw(event, site.corner(), transparency);
        }

        void close() {
            if (mesh != null) mesh.close();
        }

        int maxScroll() {
            return rows == null ? 0 : Math.max(0, rows.size() - CompanionBuildBoard.VISIBLE_ROWS);
        }

        Placed(Site site, Preview preview, CompanionBuildGhost mesh) {
            this.site = site;
            this.mesh = mesh;
            this.preview = preview;
            bounds = bounds(site.corner(), preview);
            board = CompanionBuildBoard.stand(preview, site, world);
            sheet = new CompanionBuildSheet(preview, board.facing());
            for (var block : preview.blocks()) cells.add(site.corner().offset(block.rel()));
        }
    }

    private CompanionBuildSites() { }

    static void add(ClientLevel level, Site site, Preview preview, CompanionBuildGhost mesh) {
        world = level;
        var placed = new Placed(site, preview, mesh);
        sites.add(placed);
        chests.put(site, placed.board);
        ticks = 0;
    }

    static void clear() {
        for (var placed : sites) placed.close();
        sites.clear();
        chests.clear();
        if (shadowBytes != null) {
            shadowBytes.close();
            shadowBytes = null;
            shadowBuffers = null;
        }
        pointed = null;
        paused = List.of();
        world = null;
        checking = false;
        ticks = 0;
    }

    private static AABB bounds(BlockPos at, Preview preview) {
        return new AABB(at.getX(), at.getY(), at.getZ(),
                at.getX() + preview.sizeX(), at.getY() + preview.sizeY(), at.getZ() + preview.sizeZ());
    }

    static boolean occupied(BlockPos at, Preview preview) {
        if (sites.isEmpty()) return false;
        AABB area = bounds(at, preview);
        for (var placed : sites) {
            if (!area.intersects(placed.bounds)) continue;
            for (var block : preview.blocks()) if (placed.cells.contains(at.offset(block.rel()))) return true;
        }
        return false;
    }

    static List<Site> paused() { return paused; }

    static void remove(Site site) {
        CompanionGhostPlacement.onServer(player -> CompanionBuildPlans.remove(player, site), removed -> ticks = 0);
    }

    /** Stops the work and keeps the site, its chest and the memory of the walls for «Продолжить». */
    static void pause(Site site) {
        CompanionActionExecutor.stopBuild(site, false);
        CompanionGhostPlacement.onServer(player -> CompanionBuildPlans.pause(player, site), stopped -> ticks = 0);
    }

    static void tick(Minecraft mc) {
        if (world != mc.level || mc.player == null) clear();
        if (mc.level == null || mc.player == null || mc.getSingleplayerServer() == null || checking || ticks-- > 0) return;
        world = mc.level;
        ticks = sites.isEmpty() && chests.isEmpty() ? 30 : 10;
        Set<Site> known = new HashSet<>();
        for (var placed : sites) known.add(placed.site);
        checking = CompanionGhostPlacement.onServer(player -> CompanionBuildPlans.snapshot(player, known), snapshot -> {
            checking = false;
            if (snapshot == null) return;
            Set<String> queued = new HashSet<>();
            for (var task : CompanionActionExecutor.tasks()) {
                if (task.status() != CompanionTaskQueue.Status.RUNNING && task.status() != CompanionTaskQueue.Status.QUEUED
                        && task.status() != CompanionTaskQueue.Status.WAITING) continue;
                for (var step : task.steps()) if ("build_house".equals(step.type())) queued.add(step.item());
            }
            List<Site> stopped = new ArrayList<>();
            for (var data : snapshot.boards()) {
                var site = data.site();
                boolean waiting = queued.contains(site.item());
                if (!data.active() && !waiting) stopped.add(site);
                known.remove(site);
                Placed placed = sites.stream().filter(p -> p.site.equals(site)).findFirst().orElse(null);
                if (placed == null && data.preview() != null) {
                    placed = new Placed(site, data.preview(), null);
                    sites.add(placed);
                }
                if (placed == null) continue;
                placed.replacements = data.hidden();
                placed.rows = data.rows() == null ? null : CompanionBuildingsScreen.materialLines(data.rows(), OpenRouterConfig.BUILD_SITE_CHEST.get());
                placed.first = Math.min(placed.first, placed.maxScroll());
            }
            paused = List.copyOf(stopped);
            // Only discard a mesh that was known when this request was made.
            sites.removeIf(placed -> {
                if (!known.contains(placed.site)) return false;
                placed.close();
                return true;
            });
            chests.clear();
            for (var placed : sites) chests.put(placed.site, placed.board);
            snapshot.leftovers().forEach((site, stand) -> chests.put(site, new CompanionBuildBoard(stand.base(), stand.facing())));
        });
    }

    static void boards(RenderLevelStageEvent event, boolean shadow) {
        if (!shadow) pointed = null;
        Minecraft mc = Minecraft.getInstance();
        if ((sites.isEmpty() && chests.isEmpty()) || mc.level != world || mc.player == null || mc.options.hideGui) return;
        // Buffered models already receive the global model-view. Supply only the missing light transform.
        Matrix4f lightView = shadow ? new Matrix4f(RenderSystem.getModelViewMatrix()).invert().mul(event.getModelViewMatrix()) : null;
        // The shared entity buffer may defer the draw until the camera pass.
        if (shadow && shadowBuffers == null) {
            shadowBytes = new ByteBufferBuilder(1 << 17);
            shadowBuffers = MultiBufferSource.immediate(shadowBytes);
        }
        var buffers = shadow ? shadowBuffers : mc.renderBuffers().bufferSource();
        if (OpenRouterConfig.BUILD_SITE_CHEST.get()) for (var board : chests.values()) board.drawChest(event, buffers, lightView);
        boolean showBoard = OpenRouterConfig.BUILD_SHOW_BOARD.get();
        if (shadow) {
            if (showBoard) for (var placed : sites) placed.board.drawStand(event, buffers, lightView);
            return;
        }
        var menu = CompanionGhostPlacement.menu();
        if (!CompanionCamera.watching() && (mc.screen == null || mc.screen == menu)) {
            Vec3 ray = pointer(event, mc, menu);
            if (ray != null) pointed = target(mc, event.getCamera().getPosition(), ray);
        }
        if (showBoard) for (var placed : sites) {
            var hover = pointed != null && pointed.placed == placed ? pointed.button : null;
            placed.board.draw(event, placed.sheet, placed.rows, paused.contains(placed.site),
                    placed.confirmUntil > world.getGameTime(), hover, placed.first);
        }
    }

    /** Use the same ray for the HUD crosshair and the free cursor in the build menu. */
    private static Vec3 pointer(RenderLevelStageEvent event, Minecraft mc, CompanionBuildingsScreen menu) {
        var window = mc.getWindow();
        float x = mc.screen == null ? 0 : (float) (2 * mc.mouseHandler.xpos() / window.getScreenWidth() - 1);
        float y = mc.screen == null ? 0 : (float) (1 - 2 * mc.mouseHandler.ypos() / window.getScreenHeight());
        if (mc.screen != null && (x + 1) * window.getGuiScaledWidth() / 2 < menu.panelWidth()) return null;
        var projection = new Matrix4f(event.getProjectionMatrix()).mul(event.getModelViewMatrix());
        Vector3f ray = projection.invert().transformProject(new Vector3f(x, y, 0)).normalize();
        return new Vec3(ray.x, ray.y, ray.z);
    }

    private static Target target(Minecraft mc, Vec3 eye, Vec3 ray) {
        double reach = 8;
        Placed nearest = null;
        Vec3 hit = null;
        Site chest = null;
        if (OpenRouterConfig.BUILD_SHOW_BOARD.get()) for (var placed : sites) {
            Vec3 point = placed.board.intersect(eye, ray, reach);
            if (point != null) {
                reach = eye.distanceTo(point);
                nearest = placed;
                hit = point;
            }
        }
        if (mc.screen == null && OpenRouterConfig.BUILD_SITE_CHEST.get()) for (var entry : chests.entrySet()) {
            var box = entry.getValue().chest();
            if (mc.player.getEyePosition().distanceToSqr(box.getCenter()) > 36) continue;
            var lid = box.clip(eye, eye.add(ray.scale(reach)));
            if (lid.isPresent()) {
                hit = lid.get();
                reach = eye.distanceTo(hit);
                chest = entry.getKey();
            }
        }
        if (hit == null || mc.player.getEyePosition().distanceToSqr(hit) > 64) return null;
        var wall = world.clip(new ClipContext(eye, hit, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
        if (wall.getType() != HitResult.Type.MISS) return null;
        if (chest != null) return new Target(null, null, mc.screen, chest);
        if (nearest == null || !nearest.board.inFront(eye)) return null;
        return new Target(nearest, nearest.board.button(hit), mc.screen, null);
    }

    private static boolean pointing() {
        var mc = Minecraft.getInstance();
        return pointed != null && mc.level == world && mc.screen == pointed.screen && !mc.options.hideGui
                && (pointed.chest != null ? chests.containsKey(pointed.chest) : OpenRouterConfig.BUILD_SHOW_BOARD.get() && sites.contains(pointed.placed));
    }

    static boolean scroll(double delta) {
        if (!pointing() || pointed.chest != null || delta == 0) return false;
        var placed = pointed.placed;
        int step = Math.max(1, (int) Math.abs(delta));
        int direction = delta > 0 ? -1 : 1;
        int max = placed.maxScroll();
        placed.first = Math.clamp(placed.first + direction * step, 0, max);
        // Skip an orphaned heading when the previous section's last item scrolls out.
        if (placed.first > 0 && placed.first < max && placed.rows.get(placed.first + 1).icon().isEmpty())
            placed.first += direction;
        return true;
    }

    static void click(InputEvent.MouseButton.Pre event) {
        if (event.getAction() == GLFW.GLFW_PRESS && event.getButton() == GLFW.GLFW_MOUSE_BUTTON_RIGHT
                && pointing() && pointed.chest != null && OpenRouterConfig.BUILD_SITE_CHEST.get()) {
            Site site = pointed.chest;
            CompanionGhostPlacement.onServer(player -> CompanionBuildPlans.openChest(player, site), opened -> ticks = 0);
            event.setCanceled(true);
            return;
        }
        if (Minecraft.getInstance().screen == null && event.getAction() == GLFW.GLFW_PRESS
                && (event.getButton() == GLFW.GLFW_MOUSE_BUTTON_LEFT || event.getButton() == GLFW.GLFW_MOUSE_BUTTON_RIGHT)
                && clickButton()) event.setCanceled(true);
    }

    static boolean clickButton() {
        if (!pointing() || pointed.button == null) return false;
        var placed = pointed.placed;
        var site = placed.site;
        if (placed.busyUntil > world.getGameTime() || !pointed.button.enabled(paused.contains(site))) return true;
        boolean cancel = pointed.button == CompanionBuildBoard.Button.CANCEL;
        if (cancel && placed.confirmUntil <= world.getGameTime()) {
            placed.confirmUntil = world.getGameTime() + 60;
            return true;
        }
        placed.confirmUntil = 0;
        placed.busyUntil = world.getGameTime() + 8;
        if (pointed.button == CompanionBuildBoard.Button.RESUME) {
            CompanionChatScreen.resumeBuild(site.item(), true);
        } else if (cancel) {
            CompanionActionExecutor.stopBuild(site, true);
            remove(site);
        } else pause(site);
        ticks = 0;
        return true;
    }

    static void render(RenderLevelStageEvent event, CompanionBuildingsScreen menu) {
        Placed hovered = null;
        Minecraft mc = Minecraft.getInstance();
        if (sites.isEmpty() || mc.level != world || mc.screen != null && mc.screen != menu) return;
        int transparency = OpenRouterConfig.BUILD_GHOST_TRANSPARENCY.get();
        for (var placed : sites) {
            if (event.getFrustum().isVisible(placed.bounds)) placed.draw(event, transparency);
        }
        if (menu == null || mc.player == null) return;
        Vec3 ray = pointer(event, mc, menu);
        if (ray == null || pointed != null) return;
        Vec3 eye = event.getCamera().getPosition();
        Vec3 end = eye.add(ray.scale(96));
        double closest = Double.MAX_VALUE;
        for (var placed : sites) {
            if (!placed.bounds.contains(eye) && placed.bounds.clip(eye, end).isEmpty()) continue;
            BlockPos cell = BlockGetter.traverseBlocks(eye, end, placed.cells,
                    (blocks, pos) -> blocks.contains(pos) ? pos.immutable() : null, blocks -> null);
            if (cell == null) continue;
            Vec3 hit = new AABB(cell).clip(eye, end).orElse(eye);
            double distance = eye.distanceToSqr(hit);
            if (distance >= closest) continue;
            var wall = world.clip(new ClipContext(eye, hit, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
            if (wall.getType() != HitResult.Type.MISS && !wall.getBlockPos().equals(cell)
                    && eye.distanceToSqr(wall.getLocation()) + .01 < distance) continue;
            closest = distance;
            hovered = placed;
        }
        if (hovered == null) return;
        var box = hovered.bounds;
        CompanionBuildGhost.outline(event, hovered.site.corner(), (int) box.getXsize(), (int) box.getZsize());
    }
}
