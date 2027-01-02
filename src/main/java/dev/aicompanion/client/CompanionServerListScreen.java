package dev.aicompanion.client;

import dev.aicompanion.client.settings.CompanionMenuPage;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;

/**
 * A menu page whose list is read from the integrated server and refreshed every half second. The singleplayer check,
 * one read at a time with a queued refresh, the screen/world check, the notice on a read and the offset clamp are
 * shared; a screen keeps only its rows, its actions and the hooks that differ.
 */
abstract class CompanionServerListScreen<T> extends CompanionMenuPage {
    protected static final int ROW = 20;
    protected final List<Button> rowButtons = new ArrayList<>();
    protected List<T> places = List.of();
    protected String notice = "";
    protected int offset, listTop, listBottom, ticks;
    private boolean reading;
    /** A refresh asked for while a read was in flight: it runs once that read is done, never lost. */
    private boolean refreshQueued;

    protected CompanionServerListScreen(Screen parent, String title) {
        super(parent, title);
    }

    /** The list for the player, read on the server thread. */
    protected abstract List<T> read(ServerPlayer player);

    /** The line shown when the list cannot be read, e.g. outside a singleplayer world. */
    protected abstract String offlineNotice();

    /** Whether a successful read clears the notice line (the markers screen keeps it). */
    protected boolean clearNoticeOnRead() { return false; }

    /** A hook after the list changed and before the rows are rebuilt. */
    protected void afterPlacesChanged() { }

    protected abstract void rebuildRows();

    @Override public void tick() {
        if (++ticks % 10 == 0) refresh();
    }

    /** The list comes from the server, which keeps it; the screen only draws it. */
    protected final void refresh() {
        var server = minecraft.getSingleplayerServer();
        if (server == null || minecraft.player == null) {
            notice = offlineNotice();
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
            var value = player == null ? List.<T>of() : read(player);
            minecraft.execute(() -> {
                reading = false;
                if (minecraft.screen != this || minecraft.level != world) { refreshQueued = false; return; }
                // A refresh queued meanwhile is the newer truth: its own read is started instead of showing this one,
                // which may already be behind a delete.
                if (refreshQueued) { refreshQueued = false; refresh(); return; }
                if (clearNoticeOnRead()) notice = "";
                setPlaces(value);
            });
        });
    }

    protected final void setPlaces(List<T> now) {
        if (now.equals(places)) return;
        places = now;
        afterPlacesChanged();
        offset = Math.clamp(offset, 0, Math.max(0, places.size() - capacity()));
        rebuildRows();
    }

    /** The widget list of the rows is cleared before the screen builds them anew at init. */
    protected final void clearRowButtons() { rowButtons.clear(); }

    protected final void removeRowButtons() {
        for (Button button : rowButtons) removeWidget(button);
        rowButtons.clear();
    }

    protected final int capacity() { return Math.max(1, (listBottom - listTop) / ROW); }
}
