package dev.aicompanion.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import dev.aicompanion.AICompanionMod;
import dev.aicompanion.OpenRouterConfig;
import dev.aicompanion.client.CompanionAbilities;
import dev.aicompanion.client.CompanionActionExecutor;
import dev.aicompanion.client.CompanionCamera;
import dev.aicompanion.client.CompanionClientSession;
import dev.aicompanion.client.CompanionParkLink;
import dev.aicompanion.client.CompanionPlanGenerations;
import dev.aicompanion.client.CompanionVoiceAudio;
import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.client.WorkContext;
import dev.aicompanion.client.settings.CompanionSettingsScreen;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.registries.Registries;
import net.minecraft.util.Mth;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

import java.util.Arrays;

/** Offline render check. Run with -Daicompanion.cameraProbe=true in a disposable client directory. */
@EventBusSubscriber(modid = AICompanionMod.MOD_ID, value = Dist.CLIENT)
public final class CompanionCameraClientProbe {
    private static final boolean ENABLED = Boolean.getBoolean("aicompanion.cameraProbe");
    private static final CompanionClientSession CLIENT = new CompanionClientSession(
            new CompanionActionExecutor(new CompanionParkLink(), new CompanionPlanGenerations(), Minecraft::getInstance),
            WorkContext.defaults());
    private static KeyMapping key;
    private static int ticks, stage, since, frames;
    private static Vec3 origin, start;
    private static boolean crosshair;

    private CompanionCameraClientProbe() { }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (!ENABLED) return;
        Minecraft mc = Minecraft.getInstance();
        if (++ticks > 1200) throw new IllegalStateException("Camera probe timeout at stage " + stage);
        if (stage == 0 && mc.screen instanceof TitleScreen && mc.getOverlay() == null) {
            check(OpenRouterConfig.API_KEY.get().isBlank() && OpenRouterConfig.INWORLD_API_KEY.get().isBlank()
                    && OpenRouterConfig.ELEVENLABS_API_KEY.get().isBlank(), "Use an offline profile");
            OpenRouterConfig.AUTONOMOUS_SPEECH.set(false);
            OpenRouterConfig.WINDOWS_VOICE.set(false);
            OpenRouterConfig.MACOS_VOICE.set(false);
            OpenRouterConfig.JOKES.set(false);
            mc.options.pauseOnLostFocus = false;
            key = Arrays.stream(mc.options.keyMappings).filter(k -> k.getName().equals("key.aicompanion." + CompanionAbilities.CAMERA_ACTION))
                    .findFirst().orElseThrow();
            check(!key.isUnbound() && OpenRouterConfig.COMPANION_CAMERA.get(), "Missing default binding or switch");
            mc.setScreen(new CompanionSettingsScreen(mc.screen, CLIENT));
            button(mc.screen, "Поиск").onPress();
            var search = mc.screen.children().stream().filter(EditBox.class::isInstance).map(EditBox.class::cast)
                    .findFirst().orElseThrow();
            String label = "Мир глазами Олега";
            search.setValue("глазами");
            check(button(mc.screen, label) != null, "Missing camera title in search");
            search.setValue("камера");
            button(mc.screen, label).onPress();
            var toggle = button(mc.screen, label);
            toggle.onPress();
            check(!OpenRouterConfig.COMPANION_CAMERA.get(), "Search result did not switch off");
            toggle.onPress();
            check(OpenRouterConfig.COMPANION_CAMERA.get(), "Switch did not turn back on");
            advance();
        } else if (stage == 1 && ticks - since >= 12) {
            shot(mc, "camera-settings");
            mc.setScreen(new TitleScreen());
            mc.createWorldOpenFlows().createFreshLevel("Camera-" + System.currentTimeMillis(),
                    new LevelSettings("Camera QA", GameType.SURVIVAL, false, Difficulty.PEACEFUL, true,
                            new GameRules(), WorldDataConfiguration.DEFAULT), new WorldOptions(0L, false, false),
                    registry -> registry.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT)
                            .value().createWorldDimensions(), mc.screen);
            advance();
        }
        var server = mc.getSingleplayerServer();
        if (stage < 2 || mc.level == null || mc.player == null || server == null || mc.screen != null) return;
        var owner = mc.player.getUUID();
        var oleg = CompanionVoiceAudio.speaker();
        if (stage == 2 && oleg != null && mc.player.onGround()) {
            server.execute(() -> {
                var player = server.getPlayerList().getPlayer(owner);
                var companion = CompanionEvents.getOwnedCompanion(player);
                companion.setFollowing(false);
                companion.moveTo(player.getX(), player.getY(), player.getZ() + 10, 180, 0);
                companion.setYHeadRot(180);
                companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_AXE));
                player.serverLevel().setBlockAndUpdate(companion.blockPosition().offset(0, 1, -4), Blocks.GLASS.defaultBlockState());
            });
            mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
            advance();
        } else if (stage == 3 && ticks - since > 35 && oleg != null && oleg.distanceTo(mc.player) > 8) {
            origin = mc.player.position();
            start = oleg.position();
            KeyMapping.click(key.getKey());
            advance();
        // An order by sight is about the glass before him, not the air before the player's own body.
        } else if (stage == 4 && frames >= 8 && CompanionCamera.aimedBlock() instanceof PlannedAction order && "minecraft:glass".equals(order.item())) {
            check(CompanionCamera.sight().startsWith("eyes:"), "A boat or marker order does not carry the picture");
            check(crosshair, "No crosshair over his view");
            shot(mc, "companion-view");
            mc.options.keyUp.setDown(true);
            mc.options.keyAttack.setDown(true);
            server.execute(() -> CompanionEvents.getOwnedCompanion(server.getPlayerList().getPlayer(owner)).setFollowing(true));
            advance();
        } else if (stage == 5 && frames >= 8 && oleg != null && oleg.distanceToSqr(start) > 4) {
            check(mc.player.position().distanceToSqr(origin) < .01 && !mc.options.keyAttack.isDown(), "Player input leaked");
            mc.options.keyUp.setDown(false);
            KeyMapping.click(key.getKey());
            advance();
        } else if (stage == 6 && frames >= 3) {
            check("auto".equals(CompanionCamera.sight()), "An order still carries his picture");
            shot(mc, "player-view");
            key.setKey(InputConstants.Type.MOUSE.getOrCreate(4));
            KeyMapping.resetMapping();
            OpenRouterConfig.COMPANION_CAMERA.set(false);
            KeyMapping.click(key.getKey());
            advance();
        } else if (stage == 7 && frames >= 3) {
            OpenRouterConfig.COMPANION_CAMERA.set(true);
            KeyMapping.click(key.getKey());
            advance();
        } else if (stage == 8 && frames >= 3) {
            key.setKey(key.getDefaultKey());
            KeyMapping.resetMapping();
            OpenRouterConfig.COMPANION_CAMERA.set(false);
            advance();
        } else if (stage == 9 && frames >= 3) {
            OpenRouterConfig.COMPANION_CAMERA.set(true);
            KeyMapping.click(key.getKey());
            advance();
        } else if (stage == 10 && frames >= 3) {
            KeyMapping.click(mc.options.keyTogglePerspective.getKey());
            advance();
        } else if (stage == 11 && frames >= 3) {
            KeyMapping.click(key.getKey());
            advance();
        } else if (stage == 12 && frames >= 3 && mc.player.tickCount > 100) {
            server.execute(() -> {
                var player = server.getPlayerList().getPlayer(owner);
                check(player.hurt(player.damageSources().generic(), 6), "Player did not take damage");
            });
            advance();
        } else if (stage == 13 && mc.player.hurtTime == 0 && frames >= 3) {
            KeyMapping.click(key.getKey());
            advance();
        } else if (stage == 14 && frames >= 3) {
            server.execute(() -> CompanionEvents.getOwnedCompanion(server.getPlayerList().getPlayer(owner)).discard());
            advance();
        } else if (stage == 15 && frames >= 3) {
            AICompanionMod.LOGGER.info("CAMERA_CLIENT_PASS: search, toggle, first person, order by sight, crosshair, motion, input, restore, rebind, disabled, F5, damage, removal");
            mc.stop();
            advance();
        }
    }

    /** Posted only for a layer nobody cancelled; the game draws the cross in the first person alone. */
    @SubscribeEvent
    public static void layer(RenderGuiLayerEvent.Post event) {
        if (ENABLED && event.getName().equals(VanillaGuiLayers.CROSSHAIR)) crosshair = Minecraft.getInstance().options.getCameraType().isFirstPerson();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void rendered(RenderFrameEvent.Post event) {
        if (!ENABLED || stage < 4 || stage > 15 || ticks - since < 2) return;
        var mc = Minecraft.getInstance();
        var camera = mc.gameRenderer.getMainCamera();
        var oleg = CompanionVoiceAudio.speaker();
        check(mc.getCameraEntity() == mc.player && mc.options.getCameraType() == CameraType.THIRD_PERSON_FRONT,
                "Player camera state leaked beyond frame");
        if ((stage == 13 && frames == 0 && mc.player.getHealth() >= 20) || (stage == 15 && oleg != null)) return;
        if (stage == 4 || stage == 5 || stage == 8 || stage == 10 || stage == 12 || stage == 14) {
            check(oleg != null && camera.getEntity() == oleg && !camera.isDetached(), "Not looking through companion");
            float partial = camera.getPartialTickTime();
            check(camera.getPosition().distanceTo(oleg.getEyePosition(partial)) < .12, "Incorrect eye position");
            check(Mth.degreesDifferenceAbs(camera.getYRot(), oleg.getViewYRot(partial)) < .1
                    && Math.abs(camera.getXRot() - oleg.getViewXRot(partial)) < .1, "Wrong head direction");
        } else check(camera.getEntity() == mc.player && camera.isDetached(), "Did not restore player view");
        frames++;
    }

    private static Button button(ContainerEventHandler parent, String name) {
        for (var child : parent.children()) {
            if (child instanceof Button b && b.getMessage().getString().equals(name)) return b;
            if (child instanceof ContainerEventHandler nested) {
                var found = button(nested, name);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static void shot(Minecraft mc, String name) {
        Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(), message -> { });
    }

    private static void advance() { stage++; since = ticks; frames = 0; }
    private static void check(boolean ok, String reason) {
        if (!ok) throw new IllegalStateException("Camera probe stage " + stage + ": " + reason);
    }
}
