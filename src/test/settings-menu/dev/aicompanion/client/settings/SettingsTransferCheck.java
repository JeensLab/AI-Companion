package dev.aicompanion.client.settings;

import com.google.gson.JsonObject;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

/** Export/import orchestration of the advanced settings screen with a fake dialog, view and file work. */
public final class SettingsTransferCheck {
    private SettingsTransferCheck() {}

    public static void run() {
        cancellingTheDialogOnlyRestoresTheButtons();
        dialogAndFileFailuresAreReportedAndButtonsReturn();
        aBadJsonFileIsRefusedWithoutApplying();
        aGoodFileAppliesThenSyncsAndReportsItsName();
        aNewServerWaitsForConfirmationAndCancelKeepsTheSettings();
        aFailedApplyReportsAndDoesNotSync();
        theDialogRunsOnceAndButtonsAreDisabledWhileChoosing();
    }

    private static void check(boolean right, String wrong) { if (!right) throw new AssertionError("Settings transfer: " + wrong); }

    private static void cancellingTheDialogOnlyRestoresTheButtons() {
        FakeView view = new FakeView();
        var transfer = new CompanionSettingsTransfer(view, (folder, snapshot) -> null);
        transfer.export();
        check(view.events.equals(List.of("buttons:false", "buttons:true")), "Export cancel did more: " + view.events);
        check(view.snapshot != null && view.reported.isEmpty(), "Export cancel reported or did not take a snapshot");
        view.events.clear();
        transfer.importFile();
        check(view.events.equals(List.of("buttons:false", "buttons:true")) && view.reported.isEmpty(),
                "Import cancel did more: " + view.events);
    }

    private static void dialogAndFileFailuresAreReportedAndButtonsReturn() {
        FakeView readError = new FakeView();
        new CompanionSettingsTransfer(readError, (folder, snapshot) -> { throw new IOException("no access"); }).importFile();
        check(readError.reported.equals(List.of("Не удалось прочитать файл настроек|")), "A read error reported " + readError.reported);
        check(readError.events.contains("buttons:true"), "The buttons stayed disabled after a read error");
        FakeView exportError = new FakeView();
        new CompanionSettingsTransfer(exportError, (folder, snapshot) -> { throw new IOException("disk full"); }).export();
        check(exportError.reported.equals(List.of("Не удалось экспортировать настройки|")), "An export error reported " + exportError.reported);
    }

    private static void aBadJsonFileIsRefusedWithoutApplying() {
        FakeView view = new FakeView();
        view.prepareFailure = new IllegalArgumentException("Unknown settings format");
        var transfer = new CompanionSettingsTransfer(view, (folder, snapshot) -> new CompanionSettingsTransfer.Selection(Path.of("bad.json"), new JsonObject()));
        transfer.importFile();
        check(view.reported.equals(List.of("Файл не подходит|Выбери JSON с настройками Олега.")), "A bad file reported " + view.reported);
        check(!view.events.contains("apply") && !view.events.contains("afterImport"), "A bad file was applied: " + view.events);
    }

    private static void aGoodFileAppliesThenSyncsAndReportsItsName() {
        FakeView view = new FakeView();
        view.prepared = new CompanionSettingsFile.Import(List.of(), null);
        var transfer = new CompanionSettingsTransfer(view, (folder, snapshot) -> new CompanionSettingsTransfer.Selection(Path.of("good.json"), new JsonObject()));
        transfer.importFile();
        check(view.events.contains("prepare") && view.events.indexOf("prepare") < view.events.indexOf("apply")
                        && view.events.indexOf("apply") < view.events.indexOf("afterImport"),
                "Import order changed: " + view.events);
        check(view.reported.equals(List.of("Настройки импортированы|good.json")), "Import reported " + view.reported);
    }

    private static void aNewServerWaitsForConfirmationAndCancelKeepsTheSettings() {
        FakeView view = new FakeView();
        view.prepared = new CompanionSettingsFile.Import(List.of(), "other.example:8443");
        var transfer = new CompanionSettingsTransfer(view, (folder, snapshot) -> new CompanionSettingsTransfer.Selection(Path.of("server.json"), new JsonObject()));
        transfer.importFile();
        check(view.confirmedServer.equals("other.example:8443"), "The new server was not confirmed: " + view.confirmedServer);
        check(!view.events.contains("apply") && view.reported.isEmpty(), "A new server applied before confirmation: " + view.events);
        view.confirmedAction.run();
        check(view.events.contains("apply") && view.events.contains("afterImport")
                        && view.reported.equals(List.of("Настройки импортированы|server.json")),
                "The confirmed import did not finish: " + view.events + " " + view.reported);
    }

    private static void aFailedApplyReportsAndDoesNotSync() {
        FakeView view = new FakeView();
        view.prepared = new CompanionSettingsFile.Import(List.of(), null);
        view.applyFailure = new IllegalStateException("config refused");
        var transfer = new CompanionSettingsTransfer(view, (folder, snapshot) -> new CompanionSettingsTransfer.Selection(Path.of("good.json"), new JsonObject()));
        transfer.importFile();
        check(view.reported.equals(List.of("Не удалось применить настройки|")), "A failed apply reported " + view.reported);
        check(!view.events.contains("afterImport"), "The settings synced after a failed apply: " + view.events);
    }

    private static void theDialogRunsOnceAndButtonsAreDisabledWhileChoosing() {
        FakeView view = new FakeView();
        view.deferIo = true;
        var transfer = new CompanionSettingsTransfer(view, (folder, snapshot) -> {
            view.events.add("choose");
            return null;
        });
        transfer.export();
        transfer.export();
        check(view.events.equals(List.of("buttons:false")), "A second dialog was started while choosing: " + view.events);
        view.finishIo();
        check(view.events.equals(List.of("buttons:false", "choose", "buttons:true")),
                "The dialog or buttons order changed: " + view.events);
        FakeView elsewhere = new FakeView();
        elsewhere.current = false;
        var stale = new CompanionSettingsTransfer(elsewhere, (folder, snapshot) -> new CompanionSettingsTransfer.Selection(Path.of("good.json"), new JsonObject()));
        stale.importFile();
        check(elsewhere.reported.isEmpty() && !elsewhere.events.contains("prepare"),
                "A completed dialog on a former screen did work: " + elsewhere.events);
    }

    private static final class FakeView implements CompanionSettingsTransfer.View {
        final JsonObject snapshot = new JsonObject();
        final List<String> events = new ArrayList<>();
        final List<String> reported = new ArrayList<>();
        boolean current = true;
        boolean deferIo;
        RuntimeException prepareFailure, applyFailure;
        CompanionSettingsFile.Import prepared;
        String confirmedServer;
        Runnable confirmedAction;
        Supplier<Object> pending;
        CompletableFuture<Object> gate = new CompletableFuture<>();

        @Override public JsonObject snapshot() { return snapshot; }
        @Override public Path folder() { return Path.of("."); }
        @Override public boolean current() { return current; }
        @Override public void buttons(boolean enabled) { events.add("buttons:" + enabled); }
        @Override @SuppressWarnings("unchecked")
        public <T> CompletableFuture<T> io(Supplier<T> task) {
            if (!deferIo) {
                try {
                    return CompletableFuture.completedFuture(task.get());
                } catch (RuntimeException failure) {
                    return CompletableFuture.failedFuture(failure);
                }
            }
            pending = () -> task.get();
            return (CompletableFuture<T>) (CompletableFuture<?>) gate;
        }
        @Override public void post(Runnable task) { task.run(); }
        @Override public void report(String title, String detail) { reported.add(title + "|" + detail); events.add("report"); }
        @Override public CompanionSettingsFile.Import prepare(JsonObject settings) {
            events.add("prepare");
            if (prepareFailure != null) throw prepareFailure;
            return prepared;
        }
        @Override public void apply(CompanionSettingsFile.Import prepared) {
            events.add("apply");
            if (applyFailure != null) throw applyFailure;
        }
        @Override public void afterImport() { events.add("afterImport"); }
        @Override public void confirmServer(String server, Runnable confirmed) {
            confirmedServer = server;
            confirmedAction = confirmed;
            events.add("confirm");
        }

        void finishIo() {
            try {
                gate.complete(pending.get());
            } catch (RuntimeException failure) {
                gate.completeExceptionally(failure);
            }
        }
    }
}
