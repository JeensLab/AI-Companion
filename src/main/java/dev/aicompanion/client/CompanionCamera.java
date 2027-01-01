package dev.aicompanion.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.math.Axis;
import dev.aicompanion.AICompanionMod;
import dev.aicompanion.OpenRouterConfig;
import dev.aicompanion.entity.CompanionCampfire;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionOrderSight;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.phys.HitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.CalculatePlayerTurnEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import org.lwjgl.glfw.GLFW;

/** A view through the owned companion's eyes. Neither entity changes position, orders or game mode. */
@EventBusSubscriber(modid = AICompanionMod.MOD_ID, value = Dist.CLIENT)
public final class CompanionCamera {
    static final KeyMapping KEY = new KeyMapping("key.aicompanion." + CompanionAbilities.CAMERA_ACTION,
            KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_Y, AICompanionClient.KEY_CATEGORY);
    private static CompanionEntity target;
    private static CameraType perspective;
    private static HitResult playerHit;
    private static Entity playerPick;
    /** What the game found in the middle of the last picture through his eyes. */
    private static HitResult seen;

    private CompanionCamera() { }

    static boolean watching() { return target != null; }
    static boolean lookingThrough(CompanionEntity entity) { return perspective != null && target == entity; }

    /** The block «этот блок» means: in the middle of the picture on the screen, his while the player looks through his eyes. */
    public static PlannedAction aimedBlock() {
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return null;
        return watching() ? CompanionBlockOrder.aimed(target, seen) : CompanionBlockOrder.aimed(mc.player, mc.hitResult);
    }

    /** The same picture for an order by sight the server resolves (CompanionOrderSight); «auto» for the player's own look, which the server reads itself. */
    public static String sight() { return watching() ? CompanionOrderSight.of(target).slot() : "auto"; }

    static void forgetWorld() {
        restore(Minecraft.getInstance());
        target = null;
        seen = null;
    }

    private static boolean available(Minecraft mc) {
        return mc.level != null && mc.player != null && mc.getCameraEntity() == mc.player && mc.screen == null
                && mc.player.isAlive() && !mc.player.isSleeping() && !mc.player.isUsingItem() && mc.player.hurtTime == 0
                && CompanionGhostPlacement.menu() == null && OpenRouterConfig.COMPANION_CAMERA.get();
    }

    private static boolean valid(Minecraft mc) {
        return available(mc) && target.level() == mc.level && target.isAlive()
                && mc.player.getUUID().equals(target.getOwnerId()) && mc.level.hasChunkAt(target.blockPosition());
    }

    @SubscribeEvent
    public static void key(InputEvent.Key event) {
        // Minecraft queues a click for every keyboard repeat.
        if (event.getAction() == GLFW.GLFW_REPEAT && KEY.matches(event.getKey(), event.getScanCode())) KEY.consumeClick();
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Pre event) {
        var mc = Minecraft.getInstance();
        boolean wasWatching = watching();
        boolean toggle = KEY.consumeClick();
        while (KEY.consumeClick()) { }
        if (wasWatching) {
            if (!valid(mc) || toggle || mc.options.keyTogglePerspective.consumeClick()) target = null;
        } else if (toggle && available(mc)) {
            target = CompanionVoiceAudio.speaker();
            seen = null;
            if (target == null || !valid(mc)) {
                target = null;
                mc.gui.setOverlayMessage(Component.literal("Компаньона нет поблизости."), false);
            }
        }
        if (!wasWatching && !watching()) return;
        // Clear held actions too, so a held mouse button cannot resume using or mining on return.
        suppress(mc.options.keyAttack);
        suppress(mc.options.keyUse);
        suppress(mc.options.keyPickItem);
        suppress(mc.options.keyDrop);
        suppress(mc.options.keySwapOffhand);
        for (var slot : mc.options.keyHotbarSlots) suppress(slot);
    }

    private static void suppress(KeyMapping key) {
        while (key.consumeClick()) { }
        key.setDown(false);
    }

    @SubscribeEvent
    public static void scroll(InputEvent.MouseScrollingEvent event) {
        if (watching() && Minecraft.getInstance().screen == null) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void movement(MovementInputUpdateEvent event) {
        if (!watching()) return;
        var input = event.getInput();
        input.forwardImpulse = input.leftImpulse = 0;
        input.up = input.down = input.left = input.right = input.jumping = input.shiftKeyDown = false;
    }

    @SubscribeEvent
    public static void turn(CalculatePlayerTurnEvent event) {
        if (!watching()) return;
        // MouseHandler scales deltas by (0.6 * sensitivity + 0.2)^3. Zero it for this event only.
        event.setMouseSensitivity(-1.0 / 3.0);
        event.setCinematicCameraEnabled(false);
    }

    @SubscribeEvent
    public static void beforeFrame(RenderFrameEvent.Pre event) {
        if (!watching()) return;
        var mc = Minecraft.getInstance();
        if (!valid(mc)) { target = null; return; }
        // LocalPlayer stops sending movement packets if it isn't the camera during ticks.
        // Swap only for rendering and avoid reloading entity post-processing shaders every frame.
        perspective = mc.options.getCameraType();
        playerHit = mc.hitResult;
        playerPick = mc.crosshairPickEntity;
        mc.options.setCameraType(CameraType.FIRST_PERSON);
        mc.cameraEntity = target;
    }

    @SubscribeEvent
    public static void afterFrame(RenderFrameEvent.Post event) {
        if (perspective != null) restore(Minecraft.getInstance());
    }

    private static void restore(Minecraft mc) {
        if (perspective == null) return;
        mc.options.setCameraType(perspective);
        if (mc.cameraEntity == target) {
            mc.cameraEntity = mc.player;
            seen = mc.hitResult;
            mc.hitResult = playerHit;
            mc.crosshairPickEntity = playerPick;
        }
        perspective = null;
        playerHit = null;
        playerPick = null;
    }

    @SubscribeEvent
    public static void hand(RenderHandEvent event) {
        if (perspective == null) return;
        event.setCanceled(true);
        if (target.campfirePose() != CompanionCampfire.STANDING) return;
        boolean main = event.getHand() == InteractionHand.MAIN_HAND;
        var stack = main && !target.actionItem().isEmpty() ? target.actionItem() : target.getItemInHand(event.getHand());
        if (stack.isEmpty()) return;
        var mc = Minecraft.getInstance();
        boolean left = (target.getMainArm() == HumanoidArm.LEFT) == main;
        int side = left ? -1 : 1;
        float swing = main ? Mth.sin(Mth.sqrt(target.getAttackAnim(event.getPartialTick())) * Mth.PI) : 0;
        var pose = event.getPoseStack();
        pose.pushPose();
        pose.translate(side * (.51F - .23F * swing), -.53F + .16F * swing, -.75F);
        pose.scale(.84F, .84F, .84F);
        pose.mulPose(Axis.YP.rotationDegrees(-side * 28 * swing));
        pose.mulPose(Axis.XP.rotationDegrees(-55 * swing));
        int light = mc.getEntityRenderDispatcher().getPackedLightCoords(target, event.getPartialTick());
        mc.getItemRenderer().renderStatic(target, stack,
                left ? ItemDisplayContext.FIRST_PERSON_LEFT_HAND : ItemDisplayContext.FIRST_PERSON_RIGHT_HAND,
                left, pose, event.getMultiBufferSource(), target.level(), light, OverlayTexture.NO_OVERLAY, target.getId());
        pose.popPose();
    }

    @SubscribeEvent
    public static void hud(RenderGuiLayerEvent.Pre event) {
        if (perspective == null) return;
        var layer = event.getName();
        if (layer.equals(VanillaGuiLayers.EXPERIENCE_BAR) || layer.equals(VanillaGuiLayers.EXPERIENCE_LEVEL)
                || layer.equals(VanillaGuiLayers.SELECTED_ITEM_NAME) || layer.equals(VanillaGuiLayers.JUMP_METER)) {
            event.setCanceled(true);
            return;
        }
        // The crosshair stays: an order by sight takes what is under it, and the game outlines no block for a camera that is not a player.
        if (!layer.equals(VanillaGuiLayers.CROSSHAIR)) return;
        var mc = Minecraft.getInstance();
        if (mc.options.hideGui) return;
        var gui = event.getGuiGraphics();
        String label = "Мир глазами Олега   [" + KEY.getTranslatedKeyMessage().getString() + "] Вернуться";
        int x = (gui.guiWidth() - mc.font.width(label)) / 2, y = gui.guiHeight() - 16;
        gui.fill(x - 5, y - 3, gui.guiWidth() - x + 5, y + 11, 0xB010141A);
        gui.drawString(mc.font, label, x, y, 0xFFFFFFFF);
    }
}
