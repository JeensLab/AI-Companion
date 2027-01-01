package dev.aicompanion.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.aicompanion.CompanionDiagnostics;
import dev.aicompanion.CompanionIdentity;
import dev.aicompanion.OpenRouterConfig;
import dev.aicompanion.entity.CompanionBuildPlacement;
import dev.aicompanion.entity.CompanionFoundation;
import dev.aicompanion.entity.CompanionFoundation.Material;
import dev.aicompanion.entity.CompanionVillageBuildings;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.client.settings.KeyModifier;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;

/** The same placement session survives switching between the catalogue screen and the in-world HUD. */
final class CompanionGhostPlacement {
    private static KeyMapping key(String name, int code) {
        return new KeyMapping("key.aicompanion.placement_" + name, KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, code, "key.categories.aicompanion");
    }

    static final KeyMapping OPEN = key("open", GLFW.GLFW_KEY_B), CONFIRM = key("confirm", GLFW.GLFW_KEY_ENTER),
            CANCEL = key("cancel", GLFW.GLFW_KEY_BACKSPACE), FOLLOW = key("follow", GLFW.GLFW_KEY_H),
            ROTATE = key("rotate", GLFW.GLFW_KEY_R), RAISE = key("height_up", GLFW.GLFW_KEY_UP), LOWER = key("height_down", GLFW.GLFW_KEY_DOWN),
            FORWARD = key("nudge_forward", GLFW.GLFW_KEY_PAGE_UP), BACK = key("nudge_back", GLFW.GLFW_KEY_PAGE_DOWN),
            LEFT = key("left", GLFW.GLFW_KEY_LEFT), RIGHT = key("right", GLFW.GLFW_KEY_RIGHT);
    static final List<KeyMapping> KEYS = List.of(OPEN, CONFIRM, CANCEL, FOLLOW, ROTATE, FORWARD, BACK, LEFT, RIGHT, RAISE, LOWER);
    private static final double LOOK_DISTANCE = 64;
    private static final int POLL_TICKS = 10;
    private static CompanionBuildGhost ghost = new CompanionBuildGhost();

    private static CompanionBuildingsScreen menu;
    private static ClientLevel world;
    private static String lastChosen, hiddenRequest;
    private static CompanionBuildPlacement.Preview preview;
    private static int rotation, heightOffset, requestId, pollTicks;
    private static BlockPos spot;
    private static boolean locked, confirming, showingPreview;
    private static int foundationWidth = 5, foundationDepth = 5, foundationEstimate = -2, estimateTicks;
    private static Material foundationMaterial = Material.DIRT;
    private static CompanionFoundation.Proposal foundationFor;
    private static CompanionFoundation.Plan lastEstimate;
    private static final List<PlacedFoundation> placedFoundations = new ArrayList<>();
    private static final CompanionFoundationOrder.NextHouse nextHouse = new CompanionFoundationOrder.NextHouse();

    /** Known by its dimension: a trip through a portal and back makes a new level. */
    private static final class PlacedFoundation {
        private final ResourceKey<Level> dimension;
        private final BlockPos corner;
        private final AABB bounds;
        private final CompanionBuildPlacement.Preview preview;
        private final CompanionBuildGhost mesh;
        private final Set<BlockPos> hidden = new HashSet<>();
        private long checked = Long.MIN_VALUE;

        PlacedFoundation(ResourceKey<Level> dimension, BlockPos corner, CompanionBuildPlacement.Preview preview, CompanionBuildGhost mesh) {
            this.dimension = dimension;
            this.corner = corner;
            this.bounds = new AABB(corner).expandTowards(preview.sizeX() - 1, preview.sizeY() - 1, preview.sizeZ() - 1);
            this.preview = preview;
            this.mesh = mesh;
        }

        void draw(RenderLevelStageEvent event, ClientLevel world) {
            long now = world.getGameTime();
            if (checked != now) {
                checked = now;
                if (preview.refreshHidden(world, corner, Set.of(), hidden))
                    mesh.bake(preview.blocks().stream().filter(block -> !hidden.contains(block.rel())).toList());
            }
            mesh.draw(event, corner, OpenRouterConfig.BUILD_GHOST_TRANSPARENCY.get());
        }
    }

    private CompanionGhostPlacement() { }

    static boolean isOpen(CompanionBuildingsScreen screen) { return menu == screen; }
    static CompanionBuildingsScreen menu() { return menu; }
    static boolean confirming() { return confirming; }

    static void forgetWorld() {
        close();
        CompanionBuildSites.clear();
        CompanionBuildThumbnails.clear();
        lastChosen = hiddenRequest = null;
        placedFoundations.forEach(placed -> placed.mesh.close());
        placedFoundations.clear();
        nextHouse.forget();
    }

    private static void close() {
        requestId++;
        ghost.close();
        menu = null;
        world = null;
        preview = null;
        spot = null;
        foundationFor = null;
        lastEstimate = null;
        foundationEstimate = -2;
        rotation = heightOffset = 0;
        locked = confirming = showingPreview = false;
        pollTicks = POLL_TICKS;
    }

    /** Jobs read the integrated server's world. Only its original client level can consume the answer. */
    static <T> boolean onServer(Function<ServerPlayer, T> job, Consumer<T> done) {
        Minecraft minecraft = Minecraft.getInstance();
        var server = minecraft.getSingleplayerServer();
        if (server == null || minecraft.player == null || minecraft.level == null) return false;
        UUID id = minecraft.player.getUUID();
        var level = minecraft.level;
        var dimension = level.dimension();
        server.execute(() -> {
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            T answer = player == null || player.level().dimension() != dimension ? null : job.apply(player);
            minecraft.execute(() -> { if (minecraft.level == level) done.accept(answer); });
        });
        return true;
    }

    static void show(String name, CompanionClientSession clientSession) {
        show(name, true, clientSession);
    }

    private static void show(String name, boolean cursor, CompanionClientSession clientSession) {
        Minecraft minecraft = Minecraft.getInstance();
        if (confirming || minecraft.level == null || minecraft.player == null) return;
        if (minecraft.getSingleplayerServer() == null) {
            minecraft.gui.setOverlayMessage(Component.literal("Постройки доступны в одиночном мире."), false);
            return;
        }
        if (menu == null || name != null && !name.equals(menu.chosen())) {
            menu = new CompanionBuildingsScreen(name == null ? lastChosen : name, clientSession);
            world = minecraft.level;
            if (spot == null) follow(minecraft);
            showingPreview = OpenRouterConfig.BUILD_LIVE_PREVIEW.get();
            choose(menu.chosen());
        }
        if (cursor) CompanionNavigation.show(menu);
        else {
            var window = minecraft.getWindow();
            menu.init(minecraft, window.getGuiScaledWidth(), window.getGuiScaledHeight());
        }
        menu.revealChosen();
        menu.refreshMaterials();
    }

    static void aim() {
        Minecraft minecraft = Minecraft.getInstance();
        if (menu == null || minecraft.screen != menu) return;
        if (!showingPreview) {
            showingPreview = true;
            requestPreview();
        }
        minecraft.setScreen(null);
    }

    static void choose(String name) {
        lastChosen = name;
        preview = null;
        if (foundationSelected()) {
            foundationPreview();
        } else {
            foundationFor = null;
            requestPreview();
        }
    }

    static boolean foundationSelected() { return menu != null && CompanionFoundation.NAME.equals(menu.chosen()); }
    static boolean foundationLinked() { return foundationFor != null; }
    static int foundationWidth() { return foundationFor == null ? foundationWidth : foundationFor.plan().width(); }
    static int foundationDepth() { return foundationFor == null ? foundationDepth : foundationFor.plan().depth(); }
    static Material foundationMaterial() { return foundationMaterial; }
    static int foundationEstimate() { return foundationEstimate; }

    static void adjustFoundation(boolean width, int by) {
        if (!foundationSelected() || foundationLinked() || confirming) return;
        if (width) foundationWidth = Math.clamp(foundationWidth + by, CompanionFoundation.MIN_SIZE, CompanionFoundation.MAX_SIZE);
        else foundationDepth = Math.clamp(foundationDepth + by, CompanionFoundation.MIN_SIZE, CompanionFoundation.MAX_SIZE);
        foundationPreview();
    }

    static void changeFoundationMaterial() {
        if (!foundationSelected() || confirming) return;
        foundationMaterial = foundationMaterial == Material.DIRT ? Material.COBBLESTONE : Material.DIRT;
        foundationPreview();
    }

    private static void foundationPreview() {
        requestId++;
        estimateTicks = 0;
        lastEstimate = null;
        foundationEstimate = -2;
        preview = CompanionFoundation.preview(foundationWidth(), foundationDepth(), foundationMaterial);
        ghost.bake(preview.blocks());
    }

    private static CompanionFoundation.Plan foundationPlan() {
        return new CompanionFoundation.Plan(corner(), foundationWidth(), foundationDepth(), foundationMaterial);
    }

    private static void estimateFoundation() {
        if (estimateTicks-- > 0) return;
        var plan = foundationPlan();
        boolean moved = !plan.equals(lastEstimate);
        lastEstimate = plan;
        if (moved) foundationEstimate = -2;
        estimateTicks = moved ? 5 : 20;
        onServer(player -> CompanionFoundation.estimate(player.serverLevel(), plan), estimate -> {
            if (foundationSelected() && plan.equals(foundationPlan()) && estimate != null) foundationEstimate = estimate;
        });
    }

    private static void requestPreview() {
        if (!showingPreview) return;
        int id = ++requestId;
        String name = menu.chosen();
        int turn = rotation;
        onServer(player -> CompanionBuildPlacement.preview(player.serverLevel(), name, turn), result -> {
            if (requestId != id) return;
            preview = result;
            if (result == null) message("Не удалось прочитать постройку «" + name + "».");
            else ghost.bake(result.blocks());
        });
    }

    static void scroll(InputEvent.MouseScrollingEvent event) {
        if (Minecraft.getInstance().screen == null && wheel(event.getScrollDeltaY(), false)) event.setCanceled(true);
    }

    static boolean wheel(double delta, boolean overPanel) {
        if (menu == null) return CompanionBuildSites.scroll(delta);
        if (confirming || delta == 0) return true;
        int steps = (int) Math.copySign(Math.max(1, Math.abs(delta)), delta);
        if (Screen.hasControlDown() && foundationSelected()) {
            if (!foundationLinked() && foundationWidth != foundationDepth) {
                int width = foundationWidth;
                foundationWidth = foundationDepth;
                foundationDepth = width;
                foundationPreview();
            }
        } else if (Screen.hasControlDown()) rotate(steps);
        else if (overPanel || !CompanionBuildSites.scroll(delta)) menu.cycle(steps);
        return true;
    }

    private static void rotate(int steps) {
        if (foundationSelected()) return;
        int next = Math.floorMod(rotation + steps, 4);
        if (next == rotation) return;
        rotation = next;
        preview = null;
        requestPreview();
    }

    static boolean previewKey(int key, int scan) {
        if (ROTATE.matches(key, scan) && ROTATE.getKeyModifier().isActive(null)) rotate(1);
        else if (RAISE.matches(key, scan) && RAISE.getKeyModifier().isActive(null)) heightOffset++;
        else if (LOWER.matches(key, scan) && LOWER.getKeyModifier().isActive(null)) heightOffset--;
        else return false;
        return true;
    }

    static void keyInput(InputEvent.Key event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (OPEN.matches(event.getKey(), event.getScanCode()) && OPEN.getKeyModifier().isActive(null)) {
            // Minecraft queues clicks even for key repeats. Only a new press should free the cursor.
            if (event.getAction() == GLFW.GLFW_REPEAT && minecraft.screen == null) OPEN.consumeClick();
            if (event.getAction() == GLFW.GLFW_PRESS && menu != null && minecraft.screen == menu) hideCatalogue();
            return;
        }
        // Escape normally opens the pause screen before the client receives a key event.
        if (event.getKey() != GLFW.GLFW_KEY_ESCAPE || event.getAction() != GLFW.GLFW_PRESS) return;
        if (menu == null || !(minecraft.screen instanceof PauseScreen)) return;
        minecraft.setScreen(null);
        cancelOrder();
    }

    /** While the cursor is free the catalogue handles its own keys. */
    static void tick(ClientTickEvent.Pre event, CompanionClientSession clientSession) {
        Minecraft minecraft = Minecraft.getInstance();
        CompanionBuildSites.tick(minecraft, clientSession.actions());
        // The thumbnails too: one being read for the world left behind is never answered, and none would be read after it.
        if (menu != null && (minecraft.level != world || minecraft.player == null)) { close(); CompanionBuildThumbnails.clear(); }
        if (minecraft.level == null || minecraft.player == null) { drain(); return; }
        if (minecraft.screen == null && OPEN.consumeClick() && !confirming) show(null, menu != null || !OpenRouterConfig.BUILD_LIVE_PREVIEW.get(), clientSession);
        if (menu == null) {
            if (pollTicks-- <= 0) { pollTicks = POLL_TICKS; if (!offerNextHouse(clientSession)) poll(clientSession); }
            drain();
            return;
        }
        if (foundationSelected() && !OpenRouterConfig.BUILD_FOUNDATION.get()) { hideCatalogue(); drain(); return; }
        if (foundationSelected()) estimateFoundation();
        if (minecraft.screen == null || minecraft.screen == menu) menu.refreshMaterials();
        if (minecraft.screen != null) { drain(); return; }

        if (confirming) { drain(); return; }
        if (CANCEL.consumeClick()) { cancelOrder(); drain(); return; }
        while (ROTATE.consumeClick()) rotate(1);
        while (RAISE.consumeClick()) heightOffset++;
        while (LOWER.consumeClick()) heightOffset--;
        Direction facing = minecraft.player.getDirection();
        BlockPos nudge = BlockPos.ZERO;
        while (FORWARD.consumeClick()) nudge = nudge.relative(facing);
        while (BACK.consumeClick()) nudge = nudge.relative(facing.getOpposite());
        while (LEFT.consumeClick()) nudge = nudge.relative(facing.getCounterClockWise());
        while (RIGHT.consumeClick()) nudge = nudge.relative(facing.getClockWise());
        if (!nudge.equals(BlockPos.ZERO)) { locked = true; spot = spot.offset(nudge); }
        while (FOLLOW.consumeClick()) { locked = false; heightOffset = 0; }
        if (!locked) follow(minecraft);
        if (CONFIRM.consumeClick() && preview != null) confirm(clientSession);
        drain();
    }

    /** Closing the picker with B is purely local, even when a spoken order is waiting for a site. */
    private static void hideCatalogue() {
        if (menu == null || confirming) return;
        // The order that waits, not the building chosen by the wheel since: poll() compares with the order.
        onServer(CompanionBuildPlacement::pendingName, pending -> hiddenRequest = pending);
        if (Minecraft.getInstance().screen == menu) Minecraft.getInstance().setScreen(null);
        close();
    }

    static void cancelOrder() {
        if (menu == null || confirming) return;
        onServer(player -> {
            boolean pending = CompanionBuildPlacement.pendingName(player) != null;
            if (pending) CompanionBuildPlacement.cancel(player);
            return pending;
        }, had -> { if (Boolean.TRUE.equals(had)) message("Ладно, не строю."); });
        if (Minecraft.getInstance().screen == menu) Minecraft.getInstance().setScreen(null);
        close();
    }

    /** Direct orders for catalogue buildings go through the same selector as the tasks window and B. */
    static boolean offer(String command, CompanionClientSession clientSession) {
        Minecraft minecraft = Minecraft.getInstance();
        if (!command.startsWith("companion work build_house ") || minecraft.level == null || minecraft.player == null || minecraft.getSingleplayerServer() == null) return false;
        String item = CompanionLocalCommands.actions(command).getFirst().item();
        var building = CompanionVillageBuildings.resolve(item, minecraft.level.getBiome(minecraft.player.blockPosition()));
        if (building == null) return false;
        show(building.name(), clientSession);
        return true;
    }

    private static void drain() { for (KeyMapping key : KEYS) while (key.consumeClick()) { } }

    private static void poll(CompanionClientSession clientSession) {
        int id = requestId;
        onServer(CompanionBuildPlacement::pendingName, pending -> {
            if (menu != null || id != requestId) return;
            if (pending == null) { hiddenRequest = null; return; }
            if (pending.equals(hiddenRequest)) return;
            var screen = Minecraft.getInstance().screen;
            // Over a half-typed line it would take the text and turn the next letters into its own keys: asked again in half a second.
            if (screen == null || screen instanceof CompanionChatScreen chat && !chat.typing() || screen instanceof CompanionTasksScreen) show(pending, clientSession);
        });
    }

    private static BlockPos corner() {
        if (foundationLinked()) return foundationFor.plan().corner();
        return spot.offset(-preview.sizeX() / 2, heightOffset, -preview.sizeZ() / 2);
    }

    private static void confirm(CompanionClientSession clientSession) {
        if (CompanionBuildSites.occupied(corner(), preview)) {
            Minecraft.getInstance().gui.setOverlayMessage(Component.literal("Здесь уже запланирована постройка. Выбери другое место."), false);
            return;
        }
        if (foundationSelected()) { confirmFoundation(clientSession); return; }
        confirming = true;
        var session = menu;
        String name = menu.chosen();
        int turn = rotation;
        BlockPos at = corner();
        boolean sent = onServer(player -> CompanionBuildPlacement.settle(player, name, turn, at), answer -> {
            if (menu != session) return;
            confirming = false;
            if (answer == null) message("Не смог связаться с миром, нажми ещё раз.");
            else if (answer.foundation() != null && OpenRouterConfig.BUILD_FOUNDATION.get()) {
                message(answer.why());
                foundationFor = answer.foundation();
                show(CompanionFoundation.NAME, true, clientSession);
            } else if (answer.why() != null) message(answer.why());
            else {
                var confirmedSite = new CompanionBuildPlacement.Site(name, at, turn);
                CompanionBuildSites.add(world, confirmedSite, preview, ghost);
                ghost = new CompanionBuildGhost();
                close();
                if (!answer.order()) { message("Принято, строю здесь."); return; }
                order(confirmedSite, clientSession);
                if (answer.queued()) message("Место запомнил. Построю, как закончу то, чем занят.");
            }
        });
        if (!sent) confirming = false;
    }

    private static void confirmFoundation(CompanionClientSession clientSession) {
        if (!OpenRouterConfig.BUILD_FOUNDATION.get()) return;
        var session = menu;
        var plan = foundationPlan();
        var house = foundationFor == null ? null : foundationFor.house();
        confirming = true;
        if (!onServer(player -> Optional.ofNullable(CompanionBuildPlacement.prepareFoundation(player, plan, house)), answer -> {
            if (menu != session) return;
            confirming = false;
            if (answer == null) { message("Не смог проверить фундамент. Нажми ещё раз."); return; }
            if (answer.isPresent()) { message(answer.get()); return; }
            var order = new CompanionFoundationOrder(plan, house, world.dimension().location().toString());
            var task = clientSession.actions().executeFoundation(order);
            if (task == null) { message("Такой фундамент уже в списке задач или мир закрыт."); return; }
            var placed = new PlacedFoundation(world.dimension(), plan.corner(), preview, ghost);
            placedFoundations.add(placed);
            ghost = new CompanionBuildGhost();
            aim();
            close();
            message("Фундамент " + plan.width() + "×" + plan.depth() + " добавлен в задачи.");
            task.completion().whenComplete((report, error) -> Minecraft.getInstance().execute(() -> finishFoundation(placed, order, task, report, error, clientSession)));
        })) confirming = false;
    }

    private static void finishFoundation(PlacedFoundation placed, CompanionFoundationOrder order, CompanionTaskQueue.Task task,
                                         String report, Throwable error, CompanionClientSession clientSession) {
        if (!placedFoundations.remove(placed)) return;
        placed.mesh.close();
        if (Minecraft.getInstance().level == null) return;
        if (task.status() == CompanionTaskQueue.Status.COMPLETED && order.house() != null) {
            nextHouse.ready(order);
            if (offerNextHouse(clientSession)) return;
        }
        if (error != null) message("Поручение по фундаменту прервалось.");
        else if (report != null && !report.isBlank()) message(CompanionDialogue.summarize(List.of(order.step()), report));
    }

    private static boolean offerNextHouse(CompanionClientSession clientSession) {
        var minecraft = Minecraft.getInstance();
        var order = nextHouse.take(minecraft.level.dimension().location().toString(), menu != null || minecraft.screen != null);
        if (order == null) return false;
        var house = order.house();
        rotation = house.rotation();
        spot = house.corner().offset(order.plan().width() / 2, 0, order.plan().depth() / 2);
        heightOffset = 0;
        locked = true;
        show(house.name(), false, clientSession);
        message("Фундамент готов. Подтверди место дома.");
        return true;
    }

    /** A horizontal nudge pins the centre. Height remains relative to the ground while aiming. */
    private static void follow(Minecraft minecraft) {
        var player = minecraft.player;
        HitResult hit = player.pick(LOOK_DISTANCE, 1F, foundationSelected());
        if (hit instanceof BlockHitResult block && hit.getType() == HitResult.Type.BLOCK) spot = CompanionBuildPlacement.aimed(minecraft.level, block.getBlockPos());
        else if (spot == null) {
            Vec3 ahead = player.position().add(Vec3.directionFromRotation(0, player.getYRot()).scale(12));
            BlockPos column = BlockPos.containing(ahead);
            // Use a heightmap sent to the client; otherwise the first preview can sit below ground.
            spot = minecraft.level.hasChunkAt(column)
                    ? minecraft.level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, column).below()
                    : column.below();
        }
    }

    static void order(CompanionBuildPlacement.Site site, CompanionClientSession clientSession) {
        CompanionChatScreen.runLocalCommand("companion work build_house 1 " + site.item().replace(' ', '_'), CompanionDiagnostics.newTrace(), clientSession);
    }

    static void render(RenderLevelStageEvent event) {
        boolean terrain = event.getStage() == RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS;
        boolean solid = event.getStage() == RenderLevelStageEvent.Stage.AFTER_SOLID_BLOCKS;
        // Iris replays the terrain stages with an orthographic light view separate from the camera.
        if ((solid || terrain) && event.getProjectionMatrix().isAffine()
                && !event.getModelViewMatrix().equals(RenderSystem.getModelViewMatrix())) {
            if (solid) CompanionBuildSites.boards(event, true);
            return;
        }
        // Shader packs capture opaque depth before translucent terrain. Late boards show sky fog through the slate.
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES) {
            CompanionBuildSites.boards(event, false);
            return;
        }
        // Blend ghosts after shader pack compositing, while scene depth is still available.
        var minecraft = Minecraft.getInstance();
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_LEVEL) {
            CompanionBuildSites.render(event, menu);
            for (var placed : placedFoundations)
                if (placed.dimension == minecraft.level.dimension() && event.getFrustum().isVisible(placed.bounds)) placed.draw(event, minecraft.level);
        } else if (!terrain) return;
        if (preview == null || minecraft.level != world || minecraft.screen != null && minecraft.screen != menu) return;
        BlockPos at = corner();
        if (CompanionBuildSites.occupied(at, preview)) return;
        if (terrain) CompanionBuildGhost.outline(event, at, preview.sizeX(), preview.sizeZ());
        else ghost.draw(event, at, OpenRouterConfig.BUILD_PREVIEW_TRANSPARENCY.get());
    }

    private static void message(String text) {
        String companion = CompanionIdentity.cleanName(OpenRouterConfig.COMPANION_NAME.get());
        Minecraft.getInstance().gui.getChat().addMessage(Component.literal(companion + ": " + text).withStyle(ChatFormatting.AQUA));
        CompanionSpeechBubble.said(text);
    }

    static String keyName(KeyMapping key) {
        var bound = key.getKey();
        // Keep letter shortcuts recognizable when the OS input language changes.
        if (bound.getType() == InputConstants.Type.KEYSYM && key.getKeyModifier() == KeyModifier.NONE) {
            if (bound.getValue() == GLFW.GLFW_KEY_UP) return "↑";
            if (bound.getValue() == GLFW.GLFW_KEY_DOWN) return "↓";
            if (bound.getValue() >= GLFW.GLFW_KEY_A && bound.getValue() <= GLFW.GLFW_KEY_Z)
                return Character.toString(bound.getValue());
        }
        return key.getTranslatedKeyMessage().getString();
    }
}
