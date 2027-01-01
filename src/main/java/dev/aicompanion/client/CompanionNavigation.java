package dev.aicompanion.client;

import dev.aicompanion.client.settings.CompanionSettingsScreen;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.inventory.CompanionMenu;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.SimpleMenuProvider;
import java.util.function.Consumer;

final class CompanionNavigation {
    private CompanionNavigation() { }
    static void tabs(Screen parent, String selected, int x, int y, int width, Consumer<Button> add, CompanionClientSession session) {
        tabs(parent, selected, x, y, width, 20, add, session);
    }

    static void tabs(Screen parent, String selected, int x, int y, int width, int height, Consumer<Button> add, CompanionClientSession session) {
        String[] labels = selected.equals("Инвентарь") ? new String[]{"Задачи", "Чат"}
                : new String[]{"Задачи", "Чат", "Инвентарь", "Настройки"};
        int tabWidth = (width - (labels.length - 1) * 3) / labels.length;
        for (int i = 0; i < labels.length; i++) {
            String label = labels[i];
            Button button = Button.builder(Component.literal(label), b -> {
                switch (label) {
                    case "Задачи" -> show(new CompanionTasksScreen(session));
                    case "Чат" -> show(new CompanionChatScreen(session));
                    case "Инвентарь" -> inventory();
                    case "Настройки" -> show(new CompanionSettingsScreen(parent instanceof CompanionInventoryScreen ? new CompanionTasksScreen(session) : parent, session));
                }
            }).bounds(x + i * (tabWidth + 3), y, i == labels.length - 1 ? width - i * (tabWidth + 3) : tabWidth, height).build();
            button.active = !label.equals(selected);
            if (label.equals("Инвентарь")) refreshInventoryTab(button);
            add.accept(button);
        }
    }

    /** For a window that stays open while he walks up or away. */
    static void refreshInventoryTab(Screen screen) {
        for (var child : screen.children()) if (child instanceof Button tab && tab.getMessage().getString().equals("Инвентарь")) refreshInventoryTab(tab);
    }

    private static void refreshInventoryTab(Button tab) {
        tab.active = inventoryReady();
        // A disabled button explains itself on hover instead of a click that silently does nothing.
        tab.setTooltip(tab.active ? null : Tooltip.create(Component.literal("Подойди к Олегу ближе чем на 8 блоков")));
    }

    /**
     * The inventory opens only when the companion is loaded and no farther than eight blocks — his own stillValid rule,
     * which the server applies after the click. Asking here first turns a silent refusal into a disabled button.
     */
    private static boolean inventoryReady() {
        var mc = Minecraft.getInstance();
        if (mc.getSingleplayerServer() == null) return true; // multiplayer: the click itself explains why
        if (mc.player == null || mc.level == null) return false;
        var companion = CompanionVoiceAudio.speaker();
        return companion != null && mc.player.distanceToSqr(companion) < 64.0D;
    }
    static void show(Screen screen) {
        var mc = Minecraft.getInstance();
        if (mc.player != null && mc.player.containerMenu != mc.player.inventoryMenu) mc.player.closeContainer();
        mc.setScreen(screen);
    }
    private static void inventory() {
        var mc = Minecraft.getInstance();
        var server = mc.getSingleplayerServer();
        if (server == null || mc.player == null) { notice("Инвентарь доступен в одиночном мире."); return; }
        var id = mc.player.getUUID();
        server.execute(() -> {
            var player = server.getPlayerList().getPlayer(id);
            var c = player == null ? null : CompanionEvents.getOwnedCompanion(player);
            if (c == null || c.level() != player.level() || !c.stillValid(player)) {
                mc.execute(() -> notice("Для обмена вещами подойди к компаньону ближе чем на 8 блоков."));
                return;
            }
            player.openMenu(new SimpleMenuProvider((menuId, bag, ignored) -> new CompanionMenu(menuId, bag, c),
                    c.getName()), buffer -> buffer.writeVarInt(c.getId()));
        });
    }
    private static void notice(String message) { Minecraft.getInstance().gui.setOverlayMessage(Component.literal(message), false); }
}
