package dev.aicompanion.client.settings;

import com.google.gson.JsonObject;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.util.tinyfd.TinyFileDialogs;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

/** Export and import orchestration of the advanced settings screen, with the dialogs and UI injected. */
public final class CompanionSettingsTransfer {
    public record Selection(Path path, JsonObject settings) {}

    @FunctionalInterface
    public interface FileChooser {
        Selection choose(Path folder, JsonObject snapshot) throws IOException;
    }

    public interface View {
        JsonObject snapshot();
        Path folder();
        boolean current();
        void buttons(boolean enabled);
        <T> CompletableFuture<T> io(Supplier<T> task);
        void post(Runnable task);
        void report(String title, String detail);
        CompanionSettingsFile.Import prepare(JsonObject settings);
        void apply(CompanionSettingsFile.Import prepared);
        void afterImport();
        void confirmServer(String server, Runnable confirmed);
    }

    private final View view;
    private final FileChooser chooser;
    private boolean choosing;

    public CompanionSettingsTransfer(View view, FileChooser chooser) {
        this.view = view;
        this.chooser = chooser;
    }

    public void export() { choose(true); }
    public void importFile() { choose(false); }
    public boolean choosing() { return choosing; }

    private void choose(boolean exporting) {
        if (choosing) return;
        choosing = true;
        view.buttons(false);
        JsonObject snapshot = exporting ? view.snapshot() : null;
        Path folder = view.folder();
        view.io(() -> select(folder, snapshot)).whenComplete((file, failure) -> view.post(() -> {
            choosing = false;
            view.buttons(true);
            if (failure != null) {
                view.report(exporting ? "Не удалось экспортировать настройки" : "Не удалось прочитать файл настроек", "");
            } else if (file != null && view.current()) {
                if (exporting) view.report("Настройки экспортированы", file.path().getFileName().toString());
                else load(file);
            }
        }));
    }

    private Selection select(Path folder, JsonObject snapshot) {
        try {
            return chooser.choose(folder, snapshot);
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    private void load(Selection file) {
        CompanionSettingsFile.Import prepared;
        try {
            prepared = view.prepare(file.settings());
        } catch (RuntimeException invalid) {
            view.report("Файл не подходит", "Выбери JSON с настройками Олега.");
            return;
        }
        Runnable apply = () -> {
            try {
                view.apply(prepared);
            } catch (RuntimeException failure) {
                view.report("Не удалось применить настройки", "");
                return;
            }
            view.afterImport();
            view.report("Настройки импортированы", file.path().getFileName().toString());
        };
        if (prepared.newServer() == null) apply.run();
        else view.confirmServer(prepared.newServer(), apply);
    }

    /** The native save/open dialog: export writes the snapshot, import reads the chosen file. */
    public static Selection selectFile(Path folder, JsonObject snapshot) throws IOException {
        try (var stack = MemoryStack.stackPush()) {
            var filters = stack.pointers(stack.UTF8("*.json"));
            String defaultPath = folder.resolve("oleg-settings.json").toString();
            String selected = snapshot != null
                    ? TinyFileDialogs.tinyfd_saveFileDialog("Экспорт настроек Олега", defaultPath, filters, "JSON (*.json)")
                    : TinyFileDialogs.tinyfd_openFileDialog("Импорт настроек Олега", defaultPath, filters, "JSON (*.json)", false);
            if (selected == null) return null;
            Path path = Path.of(selected);
            if (snapshot == null) return new Selection(path, CompanionSettingsFile.read(path));
            CompanionSettingsFile.write(path, snapshot);
            return new Selection(path, snapshot);
        }
    }
}
