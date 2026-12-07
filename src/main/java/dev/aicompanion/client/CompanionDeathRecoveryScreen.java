package dev.aicompanion.client;

import dev.aicompanion.entity.CompanionDeathBoard;
import dev.aicompanion.client.settings.CompanionMenuPage;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** World-backed list of places where Oleg left his own things. */
public final class CompanionDeathRecoveryScreen extends CompanionMenuPage {
    private static final int ROW = 20;
    private final List<Button> forgetButtons = new ArrayList<>();
    private List<CompanionDeathBoard.Place> places = List.of();
    private String notice = "";
    private int offset, listTop, listBottom, ticks;
    private boolean reading;
    /** A refresh asked for while a read was in flight: it runs once that read is done, never lost. */
    private boolean refreshQueued;

    public CompanionDeathRecoveryScreen(Screen parent) {
        super(parent, "Где остались вещи Олега");
    }

    @Override protected void init() {
        super.init();
        forgetButtons.clear();
        addBackButton();
        listTop = frame.cardsTop() + 12;
        listBottom = frame.listBottom();
        rebuildRows();
        refresh();
    }

    @Override public void tick() {
        if (++ticks % 10 == 0) refresh();
    }

    /** The list comes from the server, which keeps what he remembers; the screen only draws it. */
    private void refresh() {
        var server = minecraft.getSingleplayerServer();
        if (server == null || minecraft.player == null) {
            notice = "Список мест доступен в одиночном мире.";
            setPlaces(List.of());
            return;
        }
        // A read is already in flight: ask for another one rather than dropping this request on the floor.
        if (reading) { refreshQueued = true; return; }
        reading = true;
        var playerId = minecraft.player.getUUID();
        var world = minecraft.level;
        server.execute(() -> {
            var player = server.getPlayerList().getPlayer(playerId);
            var value = player == null ? List.<CompanionDeathBoard.Place>of() : CompanionDeathBoard.places(player);
            minecraft.execute(() -> {
                reading = false;
                if (minecraft.screen != this || minecraft.level != world) { refreshQueued = false; return; }
                // A refresh queued meanwhile is the newer truth: its own read is started instead of showing this one,
                // which may already be behind a delete.
                if (refreshQueued) { refreshQueued = false; refresh(); return; }
                notice = "";
                setPlaces(value);
            });
        });
    }

    private void setPlaces(List<CompanionDeathBoard.Place> now) {
        if (now.equals(places)) return;
        places = now;
        offset = Math.clamp(offset, 0, Math.max(0, places.size() - capacity()));
        rebuildRows();
    }

    private void rebuildRows() {
        for (Button button : forgetButtons) removeWidget(button);
        forgetButtons.clear();
        offset = Math.clamp(offset, 0, Math.max(0, places.size() - capacity()));
        int left = frame.cardsX();
        for (int index = offset; index < Math.min(places.size(), offset + capacity()); index++) {
            CompanionDeathBoard.Place place = places.get(index);
            int y = listTop + (index - offset) * ROW;
            Button forget = card(left + frame.cardsWidth() - 58, y + 2, 58, 16, "Забыть",
                    "Забыть это место. В списке только то, что он ещё помнит: забранное или забытое место из него исчезает.",
                    -1, () -> forget(place.id()));
            forgetButtons.add(forget);
        }
    }

    /** Forgetting one place on the server: the list he reads comes back without it. */
    private void forget(UUID spotId) {
        var server = minecraft.getSingleplayerServer();
        if (server == null || minecraft.player == null) return;
        var playerId = minecraft.player.getUUID();
        server.execute(() -> {
            var player = server.getPlayerList().getPlayer(playerId);
            if (player != null) CompanionDeathBoard.forget(player, spotId);
            minecraft.execute(this::refresh);
        });
    }

    private int capacity() { return Math.max(1, (listBottom - listTop) / ROW); }

    @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        int left = frame.cardsX();
        graphics.drawString(this.font, "Места, которые он ещё помнит", left, listTop - 12, 0xC6CFDC);
        if (places.size() > capacity()) graphics.drawString(this.font, "↕ колёсико", left + frame.cardsWidth() - 62, listTop - 12, 0x8595AC);
        graphics.enableScissor(left, listTop, left + frame.cardsWidth(), listBottom);
        if (!notice.isEmpty()) graphics.drawWordWrap(font, Component.literal(notice), left + 4, listTop + 5, frame.cardsWidth() - 8, 0xA6B4C6);
        else if (places.isEmpty()) graphics.drawWordWrap(font, Component.literal("Пока он ничего не помнит: мест после смерти нет."), left + 4, listTop + 5, frame.cardsWidth() - 8, 0xA6B4C6);
        for (int index = offset; index < Math.min(places.size(), offset + capacity()); index++) {
            CompanionDeathBoard.Place place = places.get(index);
            String label = "№" + place.number() + " — " + place.world() + " " + place.x() + ", " + place.y() + ", " + place.z();
            graphics.drawString(this.font, this.font.plainSubstrByWidth(label, frame.cardsWidth() - 66), left + 4, listTop + (index - offset) * ROW + 6, 0xF1F5FA);
        }
        graphics.disableScissor();
    }

    @Override public boolean mouseScrolled(double x, double y, double dx, double dy) {
        if (x >= frame.cardsX() && x < frame.cardsX() + frame.cardsWidth() && y >= listTop && y <= listBottom && places.size() > capacity()) {
            offset = Math.clamp(offset + (dy > 0 ? -1 : 1), 0, Math.max(0, places.size() - capacity()));
            rebuildRows();
            return true;
        }
        return super.mouseScrolled(x, y, dx, dy);
    }

}
