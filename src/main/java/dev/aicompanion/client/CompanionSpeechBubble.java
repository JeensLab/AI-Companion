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
 * so a wall or a ceiling beside him does not cut it. Which line, for how long and where it stands: {@link CompanionBubbleTurns}.
 * Client thread only.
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
    /** Thin enough to make out what is behind: without a depth test it lies over nearer mobs and walls too. */
    private static final int BACKGROUND = 0x70101316;

    private static final CompanionBubbleTurns<Bubble> TURNS = new CompanionBubbleTurns<>();
    private static Object world;
    private static CompanionEntity companion;
    private static Line<Bubble> shown;
    private static long now;
    private static int unseen = HIDDEN_AFTER;

    /** A line laid out: its wrapped text, the body's size and his name's width; {@code side} as {@link CompanionBubbleTurns#side}. */
    private static final class Bubble {
        final List<FormattedCharSequence> lines;
        final float width, height;
        final int name;
        int side;

        Bubble(List<FormattedCharSequence> lines, float width, float height, int name) {
            this.lines = lines; this.width = width; this.height = height; this.name = name;
        }
    }

    private CompanionSpeechBubble() { }

    /** A line with no voice. */
    static void said(String text) { add(Kind.REPLY, "", text, text, null); }

    /** A reply: {@code text} as in the chat, {@code spoken} what went to the voice. */
    static void said(String text, String spoken, String trace, CompletableFuture<Void> voice) { add(Kind.REPLY, trace, spoken, text, voice); }

    /** A warning, over whatever is shown. */
    static void warned(String text, String trace, CompletableFuture<Void> voice) { add(Kind.WARNING, trace, text, text, voice); }

    /**
     * The «хм» of thinking, seen only while its sound goes on and nothing else is: the {@code mayStart} of its playback must call
     * {@code sounding("", line)} before it returns true. Returns {@code voice}.
     */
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
        return new Bubble(lines, 2 * PADDING + widest * TEXT_SCALE, 2 * PADDING + lines.size() * 10 * TEXT_SCALE,
                font.width(CompanionChatScreen.companionName()));
    }

    /** His lines that come from the server, not through the chat screen: «Олег: …» as a system message. */
    @SubscribeEvent
    public static void chat(ClientChatReceivedEvent.System event) {
        if (event.isOverlay()) return;
        String text = event.getMessage().getString(), prefix = CompanionChatScreen.companionName() + ": ";
        if (!text.startsWith(prefix)) {
            // A LAN guest's configured name does not reach his companion on the host: ask the entity itself.
            var speaker = text.contains(": ") ? CompanionVoiceAudio.speaker() : null;
            if (speaker == null || !text.startsWith(prefix = speaker.getName().getString() + ": ")) return;
        }
        said(text.substring(prefix.length()));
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

    /** Once a tick: finds him, picks the side and asks whether the camera sees him. */
    private static void look(Minecraft client, Bubble bubble) {
        if (companion == null || companion.isRemoved() || !companion.isAlive() || companion.level() != client.level)
            companion = CompanionVoiceAudio.speaker();
        var camera = client.gameRenderer.getMainCamera();
        Vec3 from = camera.getPosition();
        if (companion == null || from.distanceToSqr(companion.position()) > RANGE * RANGE) {
            unseen = HIDDEN_AFTER;
            return;
        }
        var way = companion.position().subtract(from).toVector3f();
        bubble.side = side(bubble.side, -way.dot(camera.getLeftVector()), way.dot(camera.getLookVector()));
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
        float depth = x * look.x + y * look.y + z * look.z;
        if (depth < 0.3F) return;
        float factor = CompanionRenderer.distanceFactor(entity);
        // Up close it keeps its size on screen instead of growing with him.
        float size = Math.min(factor, depth / 6), scale = 0.025F * size;
        var bubble = shown.payload();
        // The screen's upper edge, a little inside it: a tall bubble moves down so that its beginning is read.
        var up = camera.getUpVector();
        float room = 0.95F * depth / event.getProjectionMatrix().m11() - (x * up.x + y * up.y + z * up.z);
        float drop = drop(bubble.height - BOTTOM, room, scale);
        draw(client, new Matrix4f(event.getModelViewMatrix()).translate(x, y, z).rotate(camera.rotation()).scale(scale, -scale, scale),
                bubble, offset(bubble.name, factor, size, drop), tip(bubble.name) * factor / size, drop);
    }

    private static void draw(Minecraft client, Matrix4f matrix, Bubble bubble, float gap, float tip, float drop) {
        var buffers = client.renderBuffers().bufferSource();
        var type = RenderType.textBackgroundSeeThrough();
        var back = buffers.getBuffer(type);
        boolean right = bubble.side >= 0;
        float x0 = right ? gap : -gap - bubble.width, x1 = x0 + bubble.width, y1 = BOTTOM + drop, y0 = y1 - bubble.height;
        // The body with its corners cut, in three pieces that do not overlap: two layers of a translucent colour would show.
        quad(back, matrix, x0 + 2, y0, x1 - 2, y1);
        quad(back, matrix, x0, y0 + 2, x0 + 2, y1 - 2);
        quad(back, matrix, x1 - 2, y0 + 2, x1, y1 - 2);
        // The tail: a quad with two corners together, wound like the rest on either side. It stays by his head; its base slides
        // down only when the body's top has come below it.
        float slide = Math.max(0, y0 + 2 - TAIL_TOP), top = TAIL_TOP + slide, bottom = TAIL_BOTTOM + slide;
        if (right) {
            vertex(back, matrix, x0, top);
            vertex(back, matrix, tip, 5);
            vertex(back, matrix, x0, bottom);
            vertex(back, matrix, x0, bottom);
        } else {
            vertex(back, matrix, x1, top);
            vertex(back, matrix, x1, bottom);
            vertex(back, matrix, -tip, 5);
            vertex(back, matrix, -tip, 5);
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
