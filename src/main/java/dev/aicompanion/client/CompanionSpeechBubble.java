package dev.aicompanion.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.aicompanion.AICompanionMod;
import dev.aicompanion.OpenRouterConfig;
import dev.aicompanion.entity.CompanionEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityAttachment;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientChatReceivedEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

import java.util.List;
import java.util.concurrent.CompletableFuture;

import static dev.aicompanion.client.CompanionBubbleTurns.*;

/**
 * His words in a bubble beside his head, with a tail to him. A line is wrapped and measured once, when said; a frame only draws the
 * ready lines. Seen while the camera sees him, within 24 blocks; drawn after the world without a depth test, like the health bar,
 * so a wall or a ceiling beside him does not cut it. Which line and for how long: {@link CompanionBubbleTurns}. Client thread only.
 */
@EventBusSubscriber(modid = AICompanionMod.MOD_ID, value = Dist.CLIENT)
public final class CompanionSpeechBubble {
    /** A longer text is cut with «…»; 40 holds any reply met so far whole. */
    private static final int MAX_LINES = 40;
    /** Wrap widths in font units: the wide one for a text over four narrow lines. */
    private static final int NARROW = 160, WIDE = 240;
    private static final float TEXT_SCALE = 0.6F, PADDING = 4;
    private static final double RANGE = 24;
    /** Ticks in a row out of sight before it goes, so a passing corner does not blink it. */
    private static final int HIDDEN_AFTER = 5;
    private static final int BACKGROUND = 0xB0101316;

    private static final CompanionBubbleTurns<Bubble> TURNS = new CompanionBubbleTurns<>();
    private static Object world;
    private static CompanionEntity companion;
    private static Line<Bubble> shown;
    private static long now;
    private static int unseen = HIDDEN_AFTER;

    /** A line laid out: its wrapped text and the body's size; {@code side} 1 right, -1 left, 0 not chosen yet. */
    private static final class Bubble {
        final List<FormattedCharSequence> lines;
        final float width, height, tip, gap;
        int side;

        Bubble(List<FormattedCharSequence> lines, float width, float height, float tip, float gap) {
            this.lines = lines; this.width = width; this.height = height; this.tip = tip; this.gap = gap;
        }
    }

    private CompanionSpeechBubble() { }

    /** A line with no voice. */
    static void said(String text) { add(Kind.REPLY, "", text, text, null); }

    /** A reply: {@code text} as in the chat, {@code spoken} what went to the voice. */
    static void said(String text, String spoken, String trace, CompletableFuture<Void> voice) { add(Kind.REPLY, trace, spoken, text, voice); }

    /** A warning, over whatever is shown. */
    static void warned(String text, String trace, CompletableFuture<Void> voice) { add(Kind.WARNING, trace, text, text, voice); }

    /** The «хм» of thinking: seen only until its sound ends and only while nothing else is. Returns {@code voice}. */
    static CompletableFuture<Void> filler(String line, CompletableFuture<Void> voice) {
        add(Kind.FILLER, "", line, line, voice);
        return voice;
    }

    /** The sound of {@code spoken} starts now. */
    static void sounding(String trace, String spoken) { TURNS.sounding(trace, spoken); }

    private static void add(Kind kind, String trace, String spoken, String text, CompletableFuture<Void> voice) {
        var client = Minecraft.getInstance();
        forgetOtherWorld(client);
        if (client.level == null || text.isBlank() || !OpenRouterConfig.SPEECH_BUBBLE.get()) return;
        var line = TURNS.add(kind, trace, spoken, text.length(), layout(client.font, text), voice != null && !voice.isDone());
        if (voice != null) voice.whenComplete((done, error) -> client.execute(() -> TURNS.ended(line)));
    }

    private static Bubble layout(Font font, String text) {
        String plain = text.replace("§", "");
        int wrap = font.width(plain) <= 4 * NARROW ? NARROW : WIDE;
        var split = font.getSplitter().splitLines(plain, wrap, Style.EMPTY).stream().map(FormattedText::getString).toList();
        var lines = fit(split, MAX_LINES).stream().map(line -> FormattedCharSequence.forward(line, Style.EMPTY)).toList();
        int widest = 0;
        for (var line : lines) widest = Math.max(widest, font.width(line));
        int name = font.width(CompanionChatScreen.companionName());
        return new Bubble(lines, 2 * PADDING + widest * TEXT_SCALE, 2 * PADDING + lines.size() * 10 * TEXT_SCALE, tip(name), gap(name));
    }

    /** His lines that come from the server, not through the chat screen: «Олег: …» as a system message. */
    @SubscribeEvent
    public static void chat(ClientChatReceivedEvent.System event) {
        if (event.isOverlay()) return;
        String text = event.getMessage().getString(), prefix = CompanionChatScreen.companionName() + ": ";
        if (text.startsWith(prefix)) said(text.substring(prefix.length()));
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        var client = Minecraft.getInstance();
        forgetOtherWorld(client);
        if (TURNS.isEmpty()) {
            shown = null;
            unseen = HIDDEN_AFTER;
            return;
        }
        if (!OpenRouterConfig.SPEECH_BUBBLE.get()) {
            clear();
            return;
        }
        if (client.isPaused()) return;
        shown = TURNS.current(++now);
        if (shown == null) unseen = HIDDEN_AFTER;
        else look(client, shown.payload());
    }

    private static void forgetOtherWorld(Minecraft client) {
        if (client.level == world) return;
        clear();
        world = client.level;
        companion = null;
    }

    private static void clear() {
        TURNS.clear();
        shown = null;
        unseen = HIDDEN_AFTER;
    }

    /** Once a tick: finds him, picks the side for a new line and asks whether the camera sees him. */
    private static void look(Minecraft client, Bubble bubble) {
        if (companion == null || companion.isRemoved() || !companion.isAlive() || companion.level() != client.level)
            companion = CompanionVoiceAudio.speaker();
        var camera = client.gameRenderer.getMainCamera();
        Vec3 from = camera.getPosition();
        if (companion == null || from.distanceToSqr(companion.position()) > RANGE * RANGE) {
            unseen = HIDDEN_AFTER;
            return;
        }
        if (bubble.side == 0) {
            // Right of him, unless he stands in the right part of the screen; kept for this line, so it does not jump.
            var way = companion.position().subtract(from).toVector3f();
            bubble.side = -way.dot(camera.getLeftVector()) > 0.25F * way.dot(camera.getLookVector()) ? -1 : 1;
        }
        boolean seen = open(companion, from, companion.getEyePosition()) || open(companion, from, companion.getBoundingBox().getCenter());
        unseen = seen ? 0 : Math.min(unseen + 1, HIDDEN_AFTER);
    }

    private static boolean open(CompanionEntity target, Vec3 from, Vec3 to) {
        return target.level().clip(new ClipContext(from, to, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, target))
                .getType() == HitResult.Type.MISS;
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (shown == null || event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL) return;
        var client = Minecraft.getInstance();
        var entity = companion;
        if (unseen >= HIDDEN_AFTER || entity == null || entity.isRemoved() || entity.level() != client.level || client.player == null
                || client.options.hideGui || client.screen instanceof CompanionInventoryScreen) return;
        var camera = event.getCamera();
        // Seen through his own eyes there is no head to put it beside.
        if (camera.getEntity() == entity && !camera.isDetached() || entity.isInvisibleTo(client.player)) return;
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(!client.level.tickRateManager().isEntityFrozen(entity));
        Vec3 anchor = entity.getAttachments().get(EntityAttachment.NAME_TAG, 0, entity.getViewYRot(partial));
        Vec3 from = camera.getPosition();
        float x = (float) (Mth.lerp(partial, entity.xOld, entity.getX()) + anchor.x - from.x);
        float y = (float) (Mth.lerp(partial, entity.yOld, entity.getY()) + anchor.y + 0.85D - from.y);
        float z = (float) (Mth.lerp(partial, entity.zOld, entity.getZ()) + anchor.z - from.z);
        var look = camera.getLookVector();
        if (x * look.x + y * look.y + z * look.z < 0.3F) return;
        float scale = 0.025F * CompanionRenderer.distanceFactor(entity);
        draw(client, new Matrix4f(event.getModelViewMatrix()).translate(x, y, z).rotate(camera.rotation()).scale(scale, -scale, scale),
                shown.payload());
    }

    private static void draw(Minecraft client, Matrix4f matrix, Bubble bubble) {
        var buffers = client.renderBuffers().bufferSource();
        var type = RenderType.textBackgroundSeeThrough();
        var back = buffers.getBuffer(type);
        boolean right = bubble.side >= 0;
        float x0 = right ? bubble.gap : -bubble.gap - bubble.width, x1 = x0 + bubble.width, y0 = BOTTOM - bubble.height;
        // The body with its corners cut, in three pieces that do not overlap: two layers of a translucent colour would show.
        quad(back, matrix, x0 + 2, y0, x1 - 2, BOTTOM);
        quad(back, matrix, x0, y0 + 2, x0 + 2, BOTTOM - 2);
        quad(back, matrix, x1 - 2, y0 + 2, x1, BOTTOM - 2);
        // The tail: a quad with two corners together, wound like the rest on either side.
        if (right) {
            vertex(back, matrix, x0, TAIL_TOP);
            vertex(back, matrix, bubble.tip, 5);
            vertex(back, matrix, x0, TAIL_BOTTOM);
            vertex(back, matrix, x0, TAIL_BOTTOM);
        } else {
            vertex(back, matrix, x1, TAIL_TOP);
            vertex(back, matrix, x1, TAIL_BOTTOM);
            vertex(back, matrix, -bubble.tip, 5);
            vertex(back, matrix, -bubble.tip, 5);
        }
        // The background reaches the screen before the text; no depth test tells them apart.
        buffers.endBatch(type);
        var text = new Matrix4f(matrix).translate(x0 + PADDING, y0 + PADDING, 0).scale(TEXT_SCALE, TEXT_SCALE, 1);
        for (int i = 0; i < bubble.lines.size(); i++) {
            client.font.drawInBatch(bubble.lines.get(i), 0, i * 10, 0xFFFFFFFF, false, text, buffers, Font.DisplayMode.SEE_THROUGH, 0,
                    LightTexture.FULL_BRIGHT);
        }
        buffers.endBatch();
    }

    private static void quad(VertexConsumer consumer, Matrix4f matrix, float x0, float y0, float x1, float y1) {
        vertex(consumer, matrix, x0, y0);
        vertex(consumer, matrix, x0, y1);
        vertex(consumer, matrix, x1, y1);
        vertex(consumer, matrix, x1, y0);
    }

    private static void vertex(VertexConsumer consumer, Matrix4f matrix, float x, float y) {
        consumer.addVertex(matrix, x, y, 0).setColor(BACKGROUND).setLight(LightTexture.FULL_BRIGHT);
    }
}
