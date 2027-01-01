package dev.aicompanion.client;

import com.electronwill.nightconfig.core.CommentedConfig;
import dev.aicompanion.CompanionDiagnostics;
import dev.aicompanion.OpenRouterConfig;
import dev.aicompanion.entity.CompanionEntity;
import net.minecraft.SharedConstants;
import net.minecraft.client.GameNarrator;
import net.minecraft.client.InputType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.StringSplitter;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.config.IConfigSpec;
import net.neoforged.fml.loading.LoadingModList;
import org.lwjgl.glfw.GLFW;

import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * Clicks and types in the real chat window. The game round it is a stand-in made without its constructors: no game window,
 * no world, no network. A dedicated-server GameTest cannot load a screen.
 */
public final class ChatWindowCheck {
    private static Game game;
    private static World world;
    private static CompanionEntity oleg;

    public static void run() throws ReflectiveOperationException {
        start();
        lettersAfterAClickOnSendReachTheField();
        keypadEnterSends();
        inventoryTabFollowsHim();
    }

    private static void lettersAfterAClickOnSendReachTheField() {
        var chat = open();
        var send = button(chat, "Отправить");
        chat.mouseClicked(send.getX() + 5, send.getY() + 5, 0);
        type(chat, "иди сюда");
        check(field(chat).getValue().equals("иди сюда"), "after a click on «Отправить» the field took only «" + field(chat).getValue() + "»");
        check(chat.typing(), "a half-typed line does not hold the building catalogue back");
        field(chat).setValue(" ");
        check(!chat.typing(), "an empty field holds the building catalogue back");
    }

    private static void keypadEnterSends() {
        var chat = open();
        type(chat, "привет");
        world.sending = true;
        try {
            chat.keyPressed(GLFW.GLFW_KEY_KP_ENTER, 0, 0);
            throw new AssertionError("Enter on the numeric keypad did not send the line");
        } catch (Sent expected) {
            check(field(chat).getValue().isEmpty(), "the sent line stayed in the field");
        } finally {
            world.sending = false;
        }
    }

    private static void inventoryTabFollowsHim() throws ReflectiveOperationException {
        var chat = open();
        type(chat, "привет");
        for (int distance : new int[]{12, 3, 12}) {
            stand(distance);
            for (int tick = 0; tick < 20; tick++) chat.tick();
            var tab = button(chat, "Инвентарь");
            check(tab.active == distance < 8 && (tab.getTooltip() == null) == distance < 8,
                    "he stands " + distance + " blocks away, the tab «Инвентарь» is " + (tab.active ? "open" : "grey") + ", its hint: " + tab.getTooltip());
        }
        type(chat, "!");
        check(field(chat).getValue().equals("привет!"), "the tab took the line: «" + field(chat).getValue() + "»");
    }

    private static CompanionChatScreen open() {
        var session = new CompanionClientSession(
                new CompanionActionExecutor(new CompanionParkLink(), new CompanionPlanGenerations(), Minecraft::getInstance),
                WorkContext.defaults());
        var chat = new CompanionChatScreen(session);
        chat.init(game, 427, 240);
        return chat;
    }
    private static void stand(int distance) throws ReflectiveOperationException { put(Entity.class, oleg, "position", new Vec3(distance, 0, 0)); }
    private static EditBox field(CompanionChatScreen chat) {
        return chat.children().stream().filter(EditBox.class::isInstance).map(EditBox.class::cast).findFirst().orElseThrow();
    }
    private static Button button(CompanionChatScreen chat, String label) {
        return chat.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                .filter(button -> button.getMessage().getString().equals(label)).findFirst().orElseThrow();
    }
    /** The game sends a space both as a key, which presses a focused button, and as a letter. */
    private static void type(CompanionChatScreen chat, String text) {
        for (char letter : text.toCharArray()) {
            if (letter == ' ') chat.keyPressed(GLFW.GLFW_KEY_SPACE, 0, 0);
            chat.charTyped(letter, 0);
        }
    }
    private static void check(boolean right, String wrong) { if (!right) throw new AssertionError("Chat window: " + wrong); }

    private static void start() throws ReflectiveOperationException {
        LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        var defaults = CommentedConfig.inMemory();
        OpenRouterConfig.SPEC.correct(defaults);
        var loaded = Class.forName("net.neoforged.fml.config.LoadedConfig").getDeclaredConstructors()[0];
        loaded.setAccessible(true);
        OpenRouterConfig.SPEC.acceptConfig((IConfigSpec.ILoadedConfig) loaded.newInstance(defaults, null, null));

        CompanionDiagnostics.configure(false);

        game = bare(Game.class);
        put(Minecraft.class, null, "instance", game);
        Font font = bare(Font.class);
        put(Font.class, font, "splitter", new StringSplitter((letter, style) -> 6));
        put(Minecraft.class, game, "font", font);
        put(Minecraft.class, game, "singleplayerServer", bare(IntegratedServer.class));
        game.setLastInputType(InputType.NONE);
        game.level = world = bare(World.class);
        game.player = bare(LocalPlayer.class);
        put(Entity.class, game.player, "position", Vec3.ZERO);
        put(Entity.class, game.player, "bb", new AABB(0, 0, 0, 1, 2, 1));
        oleg = bare(CompanionEntity.class);
        stand(12);
    }

    private static <T> T bare(Class<T> type) throws ReflectiveOperationException {
        Class<?> unsafe = Class.forName("sun.misc.Unsafe");
        Field instance = unsafe.getDeclaredField("theUnsafe");
        instance.setAccessible(true);
        return type.cast(unsafe.getMethod("allocateInstance", Class.class).invoke(instance.get(null), type));
    }
    private static void put(Class<?> owner, Object target, String name, Object value) throws ReflectiveOperationException {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }

    private static final class Game extends Minecraft {
        private Game() { super(null); }
        @Override public SoundManager getSoundManager() { return made(Silence.class); }
        @Override public GameNarrator getNarrator() { return made(NoNarrator.class); }
        private static <T> T made(Class<T> type) {
            try { return bare(type); } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
        }
    }
    private static final class Silence extends SoundManager {
        private Silence() { super(null); }
        @Override public void play(SoundInstance sound) { }
    }
    private static final class NoNarrator extends GameNarrator {
        private NoNarrator() { super(null); }
        @Override public boolean isActive() { return false; }
    }
    /** The sent line went to the pipeline, whose first look is for Oleg in the world; the check stops there. */
    private static final class Sent extends RuntimeException { }
    private static final class World extends ClientLevel {
        private boolean sending;
        private World() { super(null, null, null, null, 0, 0, null, null, false, 0); }
        @Override public long getGameTime() { return 0; }
        @Override @SuppressWarnings("unchecked")
        public <T extends Entity> List<T> getEntitiesOfClass(Class<T> type, AABB box, Predicate<? super T> filter) {
            if (sending) throw new Sent();
            return List.of((T) oleg);
        }
    }
}
