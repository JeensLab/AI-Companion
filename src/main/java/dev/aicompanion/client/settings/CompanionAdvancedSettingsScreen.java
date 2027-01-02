package dev.aicompanion.client.settings;

import com.google.gson.JsonObject;
import dev.aicompanion.client.CompanionAmbientClient;
import dev.aicompanion.client.CompanionPreferences;
import net.minecraft.Util;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

import static dev.aicompanion.client.settings.CompanionSettingsCatalog.SECTIONS;
import static dev.aicompanion.client.settings.CompanionSettingsLayout.GAP;
import static dev.aicompanion.client.settings.CompanionSettingsLayout.OUTER_BUTTON_HEIGHT;

final class CompanionAdvancedSettingsScreen extends CompanionMenuPage {
    private static final SystemToast.SystemToastId FILE_STATUS = new SystemToast.SystemToastId();
    private Button exportButton, importButton;
    private final CompanionSettingsTransfer transfer =
            new CompanionSettingsTransfer(new ScreenView(), CompanionSettingsTransfer::selectFile);

    CompanionAdvancedSettingsScreen(Screen parent) {
        super(parent, CompanionStartCard.Mode.ADVANCED_SETTINGS.title);
    }

    @Override protected void init() {
        super.init();
        for (int i = 0; i < SECTIONS.size(); i++) {
            var section = SECTIONS.get(i);
            card(frame.cardsX(), frame.cardsTop() + i * frame.cardStep(), frame.cardsWidth(), frame.cardStep() - 4,
                    section.title(), section.hint(), i, () -> minecraft.setScreen(CompanionSettingsPage.section(this, section)));
        }
        int h = OUTER_BUTTON_HEIGHT, y = frame.backY(), right = frame.x() + frame.width();
        String exportLabel = "Экспорт", importLabel = "Импорт";
        int exportWidth = font.width(exportLabel) + 15, importWidth = font.width(importLabel) + 15;
        int importX = right - importWidth, exportX = importX - GAP - exportWidth;
        card(frame.split(), y, Math.min(65, exportX - GAP - frame.split()), h, "Назад", "", -1, this::onClose);
        exportButton = card(exportX, y, exportWidth, h, exportLabel, "Создать JSON-файл с копией настроек и клавиш Олега. API-ключи останутся на этом компьютере.", -1, () -> transfer.export());
        importButton = card(importX, y, importWidth, h, importLabel, "Применить настройки и клавиши Олега из JSON-файла.", -1, () -> transfer.importFile());
        exportButton.active = importButton.active = !transfer.choosing();
    }

    private final class ScreenView implements CompanionSettingsTransfer.View {
        @Override public JsonObject snapshot() { return CompanionSettingsFile.snapshot(minecraft.options); }
        @Override public Path folder() { return minecraft.gameDirectory.toPath().toAbsolutePath().normalize(); }
        @Override public boolean current() { return minecraft.screen == CompanionAdvancedSettingsScreen.this; }
        @Override public void buttons(boolean enabled) { exportButton.active = importButton.active = enabled; }
        @Override public <T> CompletableFuture<T> io(Supplier<T> task) { return CompletableFuture.supplyAsync(task, Util.ioPool()); }
        @Override public void post(Runnable task) { minecraft.execute(task); }
        @Override public void report(String title, String detail) {
            SystemToast.addOrUpdate(minecraft.getToasts(), FILE_STATUS, Component.literal(title),
                    detail.isEmpty() ? null : Component.literal(detail));
        }
        @Override public CompanionSettingsFile.Import prepare(JsonObject settings) { return CompanionSettingsFile.prepare(settings, minecraft.options); }
        @Override public void apply(CompanionSettingsFile.Import prepared) { prepared.apply(minecraft.options); }
        @Override public void afterImport() {
            CompanionAmbientClient.resetFishingInvitations();
            CompanionPreferences.sync();
        }
        @Override public void confirmServer(String server, Runnable confirmed) {
            minecraft.setScreen(new ConfirmScreen(ok -> {
                minecraft.setScreen(CompanionAdvancedSettingsScreen.this);
                if (ok) confirmed.run();
            }, Component.literal("Сменить сервер модели?"), Component.literal("Сервер из файла: " + server
                    + ". При обращении к нему мод может использовать сохранённый API-ключ. Импортировать настройки?")));
        }
    }
}
