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
import org.lwjgl.system.MemoryStack;
import org.lwjgl.util.tinyfd.TinyFileDialogs;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;

import static dev.aicompanion.client.settings.CompanionSettingsCatalog.SECTIONS;
import static dev.aicompanion.client.settings.CompanionSettingsLayout.GAP;
import static dev.aicompanion.client.settings.CompanionSettingsLayout.OUTER_BUTTON_HEIGHT;

final class CompanionAdvancedSettingsScreen extends CompanionMenuPage {
    private static final SystemToast.SystemToastId FILE_STATUS = new SystemToast.SystemToastId();
    private Button save, load;
    private boolean choosing;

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
        int saveWidth = font.width("Сохранить") + 15, loadWidth = font.width("Загрузить") + 15;
        int loadX = right - loadWidth, saveX = loadX - GAP - saveWidth;
        card(frame.split(), y, Math.min(65, saveX - GAP - frame.split()), h, "Назад", "", -1, this::onClose);
        save = card(saveX, y, saveWidth, h, "Сохранить", "Сохранить настройки и клавиши Олега в JSON. API-ключи останутся на этом компьютере.", -1, () -> choose(true));
        load = card(loadX, y, loadWidth, h, "Загрузить", "Загрузить настройки и клавиши Олега из файла JSON.", -1, () -> choose(false));
        save.active = load.active = !choosing;
    }

    private record Selection(Path path, JsonObject settings) {}

    private void choose(boolean exporting) {
        if (choosing) return;
        choosing = true;
        save.active = load.active = false;
        var client = minecraft;
        JsonObject snapshot = exporting ? CompanionSettingsFile.snapshot(client.options) : null;
        Path folder = client.gameDirectory.toPath().toAbsolutePath().normalize();
        CompletableFuture.supplyAsync(() -> selectFile(folder, snapshot), Util.ioPool()).whenCompleteAsync((file, failure) -> {
            choosing = false;
            save.active = load.active = true;
            if (failure != null) {
                report(exporting ? "Не удалось сохранить настройки" : "Не удалось прочитать файл настроек");
            } else if (file != null && client.screen == this) {
                if (exporting) report("Настройки сохранены", file.path.getFileName().toString());
                else loadFile(file);
            }
        }, client);
    }

    private static Selection selectFile(Path folder, JsonObject snapshot) {
        try (var stack = MemoryStack.stackPush()) {
            var filters = stack.pointers(stack.UTF8("*.json"));
            String defaultPath = folder.resolve("oleg-settings.json").toString();
            String selected = snapshot != null
                    ? TinyFileDialogs.tinyfd_saveFileDialog("Сохранить настройки Олега", defaultPath, filters, "JSON (*.json)")
                    : TinyFileDialogs.tinyfd_openFileDialog("Загрузить настройки Олега", defaultPath, filters, "JSON (*.json)", false);
            if (selected == null) return null;
            Path path = Path.of(selected);
            if (snapshot == null) return new Selection(path, CompanionSettingsFile.read(path));
            CompanionSettingsFile.write(path, snapshot);
            return new Selection(path, snapshot);
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    private void loadFile(Selection file) {
        CompanionSettingsFile.Import prepared;
        try {
            prepared = CompanionSettingsFile.prepare(file.settings, minecraft.options);
        } catch (RuntimeException invalid) {
            report("Файл не подходит", "Выбери JSON с настройками Олега.");
            return;
        }
        Runnable apply = () -> {
            try {
                prepared.apply(minecraft.options);
            } catch (RuntimeException failure) {
                report("Не удалось применить настройки");
                return;
            }
            CompanionAmbientClient.resetFishingInvitations();
            CompanionPreferences.sync();
            report("Настройки загружены", file.path.getFileName().toString());
        };
        if (prepared.newServer() == null) {
            apply.run();
        } else {
            minecraft.setScreen(new ConfirmScreen(ok -> {
                minecraft.setScreen(this);
                if (ok) apply.run();
            }, Component.literal("Сменить сервер модели?"), Component.literal("Сервер из файла: " + prepared.newServer()
                    + ". При обращении к нему мод может использовать сохранённый API-ключ. Загрузить настройки?")));
        }
    }

    private void report(String title) { report(title, ""); }

    private void report(String title, String message) {
        SystemToast.addOrUpdate(minecraft.getToasts(), FILE_STATUS, Component.literal(title),
                message.isEmpty() ? null : Component.literal(message));
    }
}
