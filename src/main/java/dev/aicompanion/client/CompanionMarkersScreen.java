package dev.aicompanion.client;

import dev.aicompanion.OpenRouterConfig;
import dev.aicompanion.entity.CompanionMarkerBoard;
import dev.aicompanion.entity.CompanionMarkerNames;
import dev.aicompanion.client.settings.CompanionMenuPage;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** The named places the player asked the companion to remember: the switch, the list, renaming, deleting and coordinates. */
public final class CompanionMarkersScreen extends CompanionMenuPage {
    private static final int ROW = 20;
    private EditBox name, x, y, z;
    private final List<Button> rowButtons = new ArrayList<>();
    private final CompanionClientSession session;
    private List<CompanionMarkerBoard.Place> places = List.of();
    private UUID selected;
    private String notice = "";
    private int offset, listTop, listBottom, ticks;
    private boolean reading;
    /** A refresh asked for while a read was in flight: it runs once that read is done, never lost. */
    private boolean refreshQueued;

    public CompanionMarkersScreen(Screen parent, CompanionClientSession session) {
        super(parent, "Метки на карте");
        this.session = session;
    }

    @Override protected void init() {
        super.init();
        boolean compact = frame.height() < 185;
        int controlHeight = compact ? 16 : 20;
        int pitch = controlHeight + 2;
        int left = frame.cardsX(), top = frame.cardsTop();
        int w = frame.cardsWidth(), addWidth = Math.min(110, w / 2), half = (w - 4) / 2;
        rowButtons.clear();
        configToggle(left, top, frame.cardsWidth(), controlHeight, "Метки на карте",
                "Выключено: Олег не узнаёт названия меток и не ходит к ним; список здесь остаётся и включается обратно.",
                OpenRouterConfig.MARKERS, () -> CompanionPreferences.sync(session));
        name = new EditBox(this.font, left, top + pitch, w - addWidth - 4, controlHeight, Component.literal("Название"));
        name.setHint(Component.literal("Название метки, до 24 символов").withStyle(net.minecraft.ChatFormatting.GRAY));
        name.setMaxLength(24);
        addRenderableWidget(name);
        card(left + w - addWidth, top + pitch, addWidth, controlHeight, "Добавить здесь",
                "Запомнить место, где стоит игрок, под названием из поля слева.", -1, this::addHere);
        x = coordinate(left, top + pitch * 2, controlHeight, "X", "Координата X метки.");
        y = coordinate(left + (w + 4) / 3, top + pitch * 2, controlHeight, "Y", "Высота метки.");
        z = coordinate(left + 2 * ((w + 4) / 3), top + pitch * 2, controlHeight, "Z", "Координата Z метки.");
        card(left, top + pitch * 3, half, controlHeight, "Сохранить",
                "Применить новое название и координаты к выбранной метке. Координаты ограничены границей мира и высотой постройки.", -1, this::saveSelected);
        card(left + half + 4, top + pitch * 3, w - half - 4, controlHeight, "Удалить выбранную",
                "Удалить выбранную метку.", -1, this::deleteSelected);
        // The heading, the notice line and the list follow the controls; the list stops above the footer button.
        listTop = top + 4 * pitch + (compact ? 19 : 23);
        listBottom = frame.listBottom();
        addBackButton();
        refresh();
        // A resize clears every widget and the read may find the same list, so the rows are rebuilt from it here;
        // otherwise the markers stay without their «Изменить»/«Удалить» buttons.
        rebuildRows();
    }

    /** A resize or a return to the page builds new empty fields: what stood in the old ones is put back, as the vanilla chat does. */
    @Override protected void repositionElements() {
        String named = name.getValue(), px = x.getValue(), py = y.getValue(), pz = z.getValue();
        super.repositionElements();
        name.setValue(named);
        x.setValue(px);
        y.setValue(py);
        z.setValue(pz);
    }

    private EditBox coordinate(int x, int y, int height, String hint, String description) {
        EditBox field = new EditBox(this.font, x, y, (frame.cardsWidth() - 8) / 3, height, Component.literal(hint));
        field.setHint(Component.literal(hint).withStyle(net.minecraft.ChatFormatting.GRAY));
        field.setFilter(value -> value.matches("-?\\d{0,9}"));
        field.setTooltip(Tooltip.create(Component.literal(description)));
        addRenderableWidget(field);
        return field;
    }

    @Override public void tick() {
        if (++ticks % 10 == 0) refresh();
    }

    /** The list comes from the server, which keeps the markers; the screen only draws it and sends the changes. */
    private void refresh() {
        var server = minecraft.getSingleplayerServer();
        if (server == null || minecraft.player == null) {
            notice = "Список меток доступен в одиночном мире.";
            setPlaces(List.of());
            return;
        }
        if (reading) { refreshQueued = true; return; }
        reading = true;
        var playerId = minecraft.player.getUUID();
        var world = minecraft.level;
        server.execute(() -> {
            var player = server.getPlayerList().getPlayer(playerId);
            var value = player == null ? List.<CompanionMarkerBoard.Place>of() : CompanionMarkerBoard.places(player);
            minecraft.execute(() -> {
                reading = false;
                if (minecraft.screen != this || minecraft.level != world) { refreshQueued = false; return; }
                if (refreshQueued) { refreshQueued = false; refresh(); return; }
                setPlaces(value);
            });
        });
    }

    private void setPlaces(List<CompanionMarkerBoard.Place> now) {
        if (now.equals(places)) return;
        places = now;
        if (selected != null && places.stream().noneMatch(place -> place.id().equals(selected))) selected = null;
        offset = Math.clamp(offset, 0, Math.max(0, places.size() - capacity()));
        rebuildRows();
    }

    private void rebuildRows() {
        for (Button button : rowButtons) removeWidget(button);
        rowButtons.clear();
        // The window may have grown since the last scroll: the offset follows the room the list has now.
        offset = Math.clamp(offset, 0, Math.max(0, places.size() - capacity()));
        int left = frame.cardsX();
        for (int index = offset; index < Math.min(places.size(), offset + capacity()); index++) {
            CompanionMarkerBoard.Place place = places.get(index);
            int row = listTop + (index - offset) * ROW;
            Button edit = card(left + frame.cardsWidth() - 126, row + 2, 65, 16, "Изменить",
                    "Взять название и координаты этой метки в поля выше.", -1, () -> select(place));
            Button forget = card(left + frame.cardsWidth() - 58, row + 2, 58, 16, "Удалить",
                    "Забыть эту метку; соседние остаются.", -1, () -> forget(place.id()));
            rowButtons.add(edit);
            rowButtons.add(forget);
        }
    }

    private void select(CompanionMarkerBoard.Place place) {
        selected = place.id();
        name.setValue(place.name());
        x.setValue(Integer.toString(place.x()));
        y.setValue(Integer.toString(place.y()));
        z.setValue(Integer.toString(place.z()));
        notice = "Выбрана метка «" + place.name() + "».";
    }

    private void addHere() {
        var server = minecraft.getSingleplayerServer();
        if (server == null || minecraft.player == null) { notice = "Список меток доступен в одиночном мире."; return; }
        String wanted = name.getValue().trim();
        String refusal = CompanionMarkerNames.refusal(wanted);
        if (!refusal.isEmpty()) { notice = refusal; return; }
        var playerId = minecraft.player.getUUID();
        server.execute(() -> {
            var player = server.getPlayerList().getPlayer(playerId);
            // The board answers the cause itself: a name it refused is not «тебя нет на сервере».
            CompanionMarkerBoard.AddResult added = CompanionMarkerBoard.addHere(player, wanted);
            minecraft.execute(() -> {
                notice = added.message();
                refresh();
            });
        });
    }

    private void saveSelected() {
        if (selected == null) { notice = "Сначала выбери метку кнопкой «Изменить»."; return; }
        var server = minecraft.getSingleplayerServer();
        if (server == null || minecraft.player == null) { notice = "Список меток доступен в одиночном мире."; return; }
        BlockPos point = CompanionMarkerBoard.typed(x.getValue(), y.getValue(), z.getValue());
        if (point == null) { notice = "Впиши все три координаты."; return; }
        var playerId = minecraft.player.getUUID();
        UUID id = selected;
        String wanted = name.getValue().trim();
        server.execute(() -> {
            var player = server.getPlayerList().getPlayer(playerId);
            // The board answers with the cause: a vanished marker, a name that did not fit or a point not saved.
            CompanionMarkerBoard.Saved saved = CompanionMarkerBoard.save(player, id, wanted, point.getX(), point.getY(), point.getZ());
            minecraft.execute(() -> {
                notice = saved.message();
                refresh();
            });
        });
    }

    private void deleteSelected() {
        if (selected == null) { notice = "Сначала выбери метку кнопкой «Изменить»."; return; }
        forget(selected);
    }

    /** Deleting one marker on the server: the list he reads comes back without it. */
    private void forget(UUID markerId) {
        var server = minecraft.getSingleplayerServer();
        if (server == null || minecraft.player == null) return;
        var playerId = minecraft.player.getUUID();
        server.execute(() -> {
            var player = server.getPlayerList().getPlayer(playerId);
            boolean forgotten = player != null && CompanionMarkerBoard.forget(player, markerId);
            minecraft.execute(() -> {
                notice = forgotten ? "Метка забыта." : "Такой метки уже нет.";
                if (selected != null && selected.equals(markerId)) selected = null;
                refresh();
            });
        });
    }

    private int capacity() { return Math.max(1, (listBottom - listTop) / ROW); }

    @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        int left = frame.cardsX();
        graphics.drawString(this.font, "Места, которые он помнит", left, listTop - 20, 0xC6CFDC);
        if (places.size() > capacity()) graphics.drawString(this.font, "↕ колёсико", left + frame.cardsWidth() - 64, listTop - 20, 0x8595AC);
        // The last answer has a line of its own above the list, so it never covers a marker row.
        if (!notice.isEmpty()) graphics.drawString(this.font, this.font.plainSubstrByWidth(notice, frame.cardsWidth() - 8), left, listTop - 10, 0xA6B4C6);
        graphics.enableScissor(left, listTop, left + frame.cardsWidth(), listBottom);
        if (places.isEmpty() && notice.isEmpty()) graphics.drawString(this.font,
                this.font.plainSubstrByWidth("Пока меток нет: скажи «запомни это место, дача» или добавь здесь.", frame.cardsWidth() - 8),
                left + 4, listTop + 5, 0xA6B4C6);
        for (int index = offset; index < Math.min(places.size(), offset + capacity()); index++) {
            CompanionMarkerBoard.Place place = places.get(index);
            String label = (place.id().equals(selected) ? "▶ " : "") + place.name() + " — " + place.world() + " " + place.x() + ", " + place.y() + ", " + place.z();
            graphics.drawString(this.font, this.font.plainSubstrByWidth(label, frame.cardsWidth() - 132), left + 4, listTop + (index - offset) * ROW + 6, 0xF1F5FA);
        }
        graphics.disableScissor();
    }

    /**
     * The wheel scrolls the list only under the panel and only while a marker is out of sight; everywhere else the
     * event goes on to the screen below instead of being swallowed.
     */
    @Override public boolean mouseScrolled(double x, double y, double dx, double dy) {
        int left = frame.cardsX();
        int maximum = Math.max(0, places.size() - capacity());
        if (x < left || x >= left + frame.cardsWidth() || y < listTop || y > listBottom || maximum == 0) return super.mouseScrolled(x, y, dx, dy);
        int next = Math.clamp(offset + (dy > 0 ? -1 : 1), 0, maximum);
        if (next == offset) return super.mouseScrolled(x, y, dx, dy);
        offset = next;
        rebuildRows();
        return true;
    }

}
