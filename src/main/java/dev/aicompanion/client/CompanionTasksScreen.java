package dev.aicompanion.client;

import dev.aicompanion.entity.CompanionAgenda;
import dev.aicompanion.entity.CompanionAgendaView;
import dev.aicompanion.entity.CompanionGoals;
import dev.aicompanion.entity.CompanionTaskBoard;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.List;

/** A live task journal, deliberately separate from the inventory that pauses work. */
public final class CompanionTasksScreen extends Screen {
    private record Row(String key, String title, String status, int color, List<String> details,
                       long queueId, int priority, Runnable cancel, Runnable resume, Runnable defer) {
        boolean isLongGoal() { return key.startsWith("agenda:"); }
    }
    private static final int FOLDED_DONE = 3;
    private CompanionTaskBoard.Snapshot snapshot;
    private List<Row> rows = List.of();
    private String selected = "";
    private int left, panelWidth, split, listTop, bottom, listOffset, detailOffset, ticks;
    private boolean reading;
    private boolean fullReport;
    private String notice = "";
    private Button cancel, resume, priority;
    private final CompanionClientSession session;

    public CompanionTasksScreen(CompanionClientSession session) { super(Component.literal("Задачи компаньона")); this.session = session; }
    @Override protected void init() {
        panelWidth = Math.min(740, width - 24); left = (width - panelWidth) / 2;
        split = left + panelWidth * 43 / 100; bottom = height - 38;
        rebuild();
        for (int i = 0; i < rows.size(); i++) if (rows.get(i).key().equals(selected)) {
            if (i < listOffset || i >= listOffset + capacity()) { listOffset = i; rebuild(); }
            break;
        }
        refresh();
    }
    @Override public void tick() {
        if (++ticks % 10 == 0) { refresh(); rebuild(); }
    }
    private void refresh() {
        var server = minecraft.getSingleplayerServer();
        if (server == null || minecraft.player == null) {
            notice = "Задачи доступны в одиночном мире."; snapshot = null; return;
        }
        if (reading) return;
        reading = true;
        var world = minecraft.level;
        var playerId = minecraft.player.getUUID();
        server.execute(() -> {
            var player = server.getPlayerList().getPlayer(playerId);
            var value = player == null ? null : CompanionTaskBoard.read(player);
            minecraft.execute(() -> {
                reading = false;
                if (minecraft.screen != this || minecraft.level != world) return;
                snapshot = value;
                notice = value == null ? "Компаньон сейчас не загружен в мире." : "";
                rebuild();
            });
        });
    }
    private void control(String command) {
        var server = minecraft.getSingleplayerServer();
        if (server == null || minecraft.player == null || snapshot == null) return;
        var shown = snapshot;
        var id = minecraft.player.getUUID();
        server.execute(() -> {
            var player = server.getPlayerList().getPlayer(id);
            if (player != null) CompanionTaskBoard.control(player, shown, command);
            minecraft.execute(this::refresh);
        });
    }
    private List<Row> collectRows() {
        List<Row> result = new ArrayList<>();
        for (var site : CompanionBuildSites.paused()) {
            String title = site.name() + " · " + site.corner().toShortString();
            result.add(new Row("site:" + site.item(), title, "На паузе", 0xE6C77C,
                    List.of("Площадка сохранена. Материалы указаны на табличке у дома.",
                            "Место: " + site.corner().toShortString() + " · поворот " + site.rotation() * 90 + "°",
                            "Продолжить — поставить в очередь. Отменить — убрать призрак и табличку. Поставленные блоки останутся."),
                    0, -1, () -> CompanionBuildSites.remove(site), () -> CompanionChatScreen.resumeBuild(site.item(), true, session), null));
        }
        var executor = session.actions();
        for (var task : executor.tasks()) {
            List<String> details = new ArrayList<>();
            boolean running = task.status() == CompanionTaskQueue.Status.RUNNING;
            boolean waiting = task.status() == CompanionTaskQueue.Status.WAITING;
            boolean queued = task.status() == CompanionTaskQueue.Status.QUEUED;
            String state = switch (task.status()) {
                case QUEUED -> "В очереди"; case RUNNING -> "Выполняется"; case CANCELLING -> "Отменяется";
                case COMPLETED -> "Завершено"; case PARTIAL -> "Выполнено частично"; case BLOCKED -> "Не выполнено"; case CANCELLED -> "Отменено"; case WAITING -> "Ждёт";
            };
            details.add(state + ((running || waiting) && task.step() >= 0 ? " · шаг " + (task.step() + 1) + " из " + task.steps().size() : ""));
            details.add("Приоритет: " + priorityName(task.priority()));
            details.add("");
            for (int i = 0; i < task.steps().size(); i++) details.add(((running || waiting) && i == task.step() ? "▶ " : "")
                    + (i + 1) + ". " + CompanionDialogue.describe(task.steps().get(i)));
            details.add("");
            details.add(queued ? "Повышенный приоритет выполняется раньше. Текущее поручение завершится первым."
                    : "Шаги одного поручения выполняются по порядку.");
            if (!task.report().isBlank()) {
                String summary = CompanionDialogue.summarize(task.steps(), task.report());
                if (summary.isBlank()) summary = CompanionDialogue.speakable(task.report());
                details.add(""); details.add("Результат: " + (fullReport && selected.equals("queue:" + task.id())
                        ? CompanionDialogue.names(task.report()) : summary));
            }
            int color = queued || waiting || task.status() == CompanionTaskQueue.Status.PARTIAL ? 0xE6C77C : running ? 0x75D9CB : task.status() == CompanionTaskQueue.Status.COMPLETED ? 0x91C998 : 0xB6A8A8;
            var first = task.steps().getFirst();
            var site = task.site();
            String title = site == null ? CompanionDialogue.describe(first) : site.name() + " · " + site.corner().toShortString();
            if (site != null) details.add("Место: " + site.corner().toShortString() + " · поворот " + site.rotation() * 90 + "°");
            if (site != null && task.open()) details.add("Отменить — убрать призрак и табличку. Поставленные блоки останутся.");
            if (CompanionFoundationOrder.ACTION.equals(first.type())) {
                var foundation = CompanionFoundationOrder.read(first.item(), first.slot(), first.location());
                if (foundation != null) {
                    details.add("Место: " + foundation.plan().corner().toShortString());
                    if (foundation.house() != null) details.add("Под постройку: " + foundation.house().name());
                }
            }
            result.add(new Row("queue:" + task.id(), title, state, color,
                    details, task.id(), queued || waiting ? task.priority() : -1,
                    running || queued || waiting ? () -> { executor.cancelTask(task.id()); rebuild(); } : null, null, null));
        }
        if (snapshot != null && snapshot.goalState() != null) {
            boolean outstanding = snapshot.goalState() != CompanionGoals.State.COMPLETED && snapshot.goalState() != CompanionGoals.State.CANCELLED;
            boolean paused = snapshot.goalState() == CompanionGoals.State.BLOCKED || snapshot.goalState() == CompanionGoals.State.PAUSED_PLAYER;
            Row goal = new Row("goal:" + snapshot.goal(), "Каменные кирки для нас обоих", goalState(snapshot.goalState()),
                    0x86BDE8, List.of("Сохранённая цель", snapshot.goalStatus(), "", "Далее: " + snapshot.goalNext()),
                    0, -1, outstanding ? () -> control("cancel_pickaxes") : null, paused ? () -> control("resume_pickaxes") : null, null);
            result.add(outstanding ? 0 : result.size(), goal);
        }
        if (snapshot != null && snapshot.agenda() != null) result.addFirst(agendaRow(snapshot.agenda()));
        if (snapshot != null && !snapshot.recovery().isBlank()) result.addFirst(new Row("recovery", "Забрать свои вещи",
                "Выполняется", 0xF2C46B, List.of(snapshot.recovery(), "",
                "Он идёт к месту своей смерти и подбирает то, что там лежит.",
                "Твоё поручение прервёт этот поход один раз; вторая просьба — отменит его."),
                0, -1, () -> control("cancel_recovery"), null, null));
        if (snapshot != null && snapshot.autonomous()) result.add(new Row("autonomy", "Самостоятельные дела", snapshot.autonomyHeld() ? "На паузе" : "Порядок и запас",
                0xB7A2DE, List.of(snapshot.autonomyTask(), "", "Проверяет запасы, готовит инструменты, собирает материалы и складывает лишнее.",
                "Твои поручения выполняются первыми. Следующее самостоятельное дело выбирается по обстановке."),
                0, -1, () -> control("cancel_autonomy"), null, null));
        return result;
    }
    /** A long goal: what he does now, the obstacle if any, and the milestones in order, each with its mark. */
    private Row agendaRow(CompanionAgendaView.View goal) {
        List<String> details = new ArrayList<>();
        details.add("Сейчас: " + goal.now());
        if (!goal.obstacle().isEmpty()) details.add("Помеха: " + goal.obstacle());
        details.add("");
        // A long run of finished milestones is one line, so the current one and what follows stay on the first screen.
        long done = goal.lines().stream().filter(line -> line.mark() == CompanionAgendaView.Mark.DONE).count();
        boolean folded = false;
        for (var line : goal.lines()) {
            if (done > FOLDED_DONE && line.mark() == CompanionAgendaView.Mark.DONE) {
                if (!folded) details.add(markGlyph(line.mark()) + " сделано этапов: " + done);
                folded = true;
            } else details.add(markGlyph(line.mark()) + " " + line.label());
        }
        details.add("");
        details.add("✔ сделано  ▶ сейчас  · дальше  + вместе с тобой  ! помеха");
        if (!goal.deferredTitle().isEmpty()) { details.add(""); details.add("Отложена цель «" + goal.deferredTitle() + "»."); }
        int color = goal.state() == CompanionAgenda.State.BLOCKED ? 0xE0907A
                : goal.deferredOnly() || goal.state() != CompanionAgenda.State.ACTIVE ? 0xE6C77C : 0x86BDE8;
        return new Row("agenda:" + goal.goal(), "Цель: " + goal.title(), agendaState(goal), color, details, 0, -1,
                () -> control("cancel_goal"), goal.canResume() ? () -> control("resume_goal") : null,
                goal.canDefer() ? () -> control("defer_goal") : null);
    }
    private static String markGlyph(CompanionAgendaView.Mark mark) {
        return switch (mark) { case DONE -> "✔"; case CURRENT -> "▶"; case LATER -> "·"; case TOGETHER -> "+"; case OBSTACLE -> "!"; };
    }
    private static String agendaState(CompanionAgendaView.View goal) {
        if (goal.deferredOnly()) return "Отложена";
        return switch (goal.state()) {
            case ACTIVE -> "Выполняется"; case INTERRUPTED -> "Отвлёкся на просьбу"; case HELD -> "На паузе";
            case PAUSED_DANGER -> "Пауза: опасность"; case BLOCKED -> "Нужна помощь"; case TOGETHER -> "Ждёт тебя";
            case COMPLETED -> "Выполнена"; case CANCELLED -> "Отменена";
        };
    }
    private static String goalState(CompanionGoals.State state) {
        return switch (state) {
            case ACTIVE -> "Выполняется"; case PAUSED_PLAYER -> "Отложено по команде";
            case PAUSED_COMBAT -> "Пауза: бой"; case BLOCKED -> "Нужна помощь";
            case COMPLETED -> "Завершено"; case CANCELLED -> "Отменено"; case UNSUPPORTED -> "Не удалось загрузить";
        };
    }
    private static String priorityName(int p) { return p == 2 ? "высокий" : p == 0 ? "низкий" : "обычный"; }
    private Row selection() { return rows.stream().filter(r -> r.key().equals(selected)).findFirst().orElse(null); }
    private boolean hasReport(Row row) {
        return row != null && row.queueId() > 0 && session.actions().tasks().stream()
                .anyMatch(task -> task.id() == row.queueId() && !task.report().isBlank());
    }
    private int capacity() { return Math.max(1, (bottom - listTop - 6) / 36); }
    private void rebuild() {
        if (font == null) return;
        // A low window gives «Нужно» its line only while there is one.
        listTop = height >= 290 ? 135 : snapshot != null && !snapshot.needs().isEmpty() ? 119 : 109;
        rows = collectRows();
        if (selection() == null && !rows.isEmpty()) { selected = rows.getFirst().key(); detailOffset = 0; fullReport = false; }
        listOffset = Math.clamp(listOffset, 0, Math.max(0, rows.size() - capacity()));
        clearWidgets();
        CompanionNavigation.tabs(this, "Задачи", left, 31, panelWidth, this::addRenderableWidget, session);
        Button stop = addRenderableWidget(Button.builder(Component.literal("Прервать дело"), b -> {
            var executor = session.actions();
            var active = executor.tasks().stream().filter(t -> t.status() == CompanionTaskQueue.Status.RUNNING).findFirst();
            if (active.isPresent()) executor.interruptTask(active.get());
            else if (snapshot != null && snapshot.work() > 0) control("cancel_work");
            else executor.tasks().stream().filter(t -> t.status() == CompanionTaskQueue.Status.WAITING).findFirst()
                    .ifPresent(executor::interruptTask);
            rebuild();
        }).bounds(left + panelWidth - 113, 65, 105, 20).build());
        stop.active = snapshot != null && snapshot.work() > 0 || session.actions().tasks().stream().anyMatch(t -> t.status() == CompanionTaskQueue.Status.RUNNING || t.status() == CompanionTaskQueue.Status.WAITING);
        stop.setTooltip(Tooltip.create(Component.literal("Прерывает текущее поручение и его оставшиеся шаги. Стройка встаёт на паузу. Остальная очередь сохраняется.")));
        for (int i = listOffset; i < Math.min(rows.size(), listOffset + capacity()); i++) {
            Row row = rows.get(i); int y = listTop + (i - listOffset) * 36;
            String name = font.plainSubstrByWidth(row.title(), split - left - 22);
            Button item = addRenderableWidget(Button.builder(Component.literal(name), b -> {
                selected = row.key(); detailOffset = 0; fullReport = false; rebuild();
            }).bounds(left + 6, y, split - left - 12, 20).build());
            item.setTooltip(Tooltip.create(Component.literal(row.title())));
        }
        int detailX = split + 10, detailWidth = left + panelWidth - detailX - 8;
        int buttonWidth = (detailWidth - 6) / 2;
        Row row = selection();
        priority = addRenderableWidget(Button.builder(Component.literal(row != null && row.isLongGoal() ? "Отложить" : row != null && row.priority() >= 0 ? "Приоритет: " + priorityName(row.priority())
                : hasReport(row) ? fullReport ? "Краткий итог" : "Полный отчёт" : "Приоритет очереди"), b -> {
            Row current = selection();
            if (current != null && current.isLongGoal()) { if (current.defer() != null) current.defer().run(); }
            else if (current != null && current.priority() >= 0) session.actions().setPriority(current.queueId(), (current.priority() + 1) % 3);
            else if (hasReport(current)) { fullReport = !fullReport; detailOffset = 0; }
            rebuild();
        }).bounds(detailX, bottom - 47, detailWidth, 20).build());
        priority.active = row != null && (row.isLongGoal() ? row.defer() != null : row.priority() >= 0 || hasReport(row));
        priority.setTooltip(Tooltip.create(Component.literal(row != null && row.isLongGoal() ? "Откладывает цель: она ждёт, пока скажешь «продолжай». Отложить можно одну цель."
                : hasReport(row) ? "Показать или скрыть подробный журнал выполнения."
                : "Нажми для смены: обычный → высокий → низкий. Меняет порядок ожидающих поручений.")));
        cancel = addRenderableWidget(Button.builder(Component.literal(row != null && row.isLongGoal() ? "Отменить цель" : "Отменить"), b -> {
            Row current = selection(); if (current != null && current.cancel() != null) current.cancel().run();
        }).bounds(detailX, bottom - 23, buttonWidth, 20).build());
        resume = addRenderableWidget(Button.builder(Component.literal("Продолжить"), b -> {
            Row current = selection(); if (current != null && current.resume() != null) current.resume().run();
        }).bounds(detailX + buttonWidth + 6, bottom - 23, buttonWidth, 20).build());
        cancel.active = row != null && row.cancel() != null; resume.active = row != null && row.resume() != null;
        Button buildings = addRenderableWidget(Button.builder(Component.literal("Постройки"), b -> CompanionGhostPlacement.show(null, session)).bounds(width / 2 + 51, height - 28, 105, 20).build());
        buildings.setTooltip(Tooltip.create(Component.literal("Выбери постройку, наведи призрак и нажми Enter. В каталоге видны размеры и нужные материалы.")));
        addRenderableWidget(Button.builder(Component.literal("Закрыть"), b -> onClose()).bounds(width / 2 - 45, height - 28, 90, 20).build());
    }
    @Override public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) { }
    @Override public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, width, height, 0x90000000);
        g.fill(left - 5, 24, left + panelWidth + 5, bottom + 2, 0xF0151C27);
        g.drawCenteredString(font, snapshot == null ? title : Component.literal(snapshot.name() + " · задачи"), width / 2, 12, 0xF1F5FA);
        g.drawString(font, "СЕЙЧАС", left + 8, 57, 0x75D9CB, false);
        // Issue #32: on stream the player opened this screen to see why he was silent, and nothing here said so.
        if (CompanionThinking.waiting()) g.drawString(font, "· думает над твоей просьбой…" + CompanionThinking.seconds(), left + 12 + font.width("СЕЙЧАС"), 57, 0xE3C26A, false);
        int activityWidth = panelWidth - 138;
        boolean tall = height >= 290;
        // Under what he does stands «Где», so it keeps two lines in a tall window and one in a low one, the rest of it in the tooltip.
        if (!tall && snapshot != null) clipped(g, snapshot.activity(), 72, activityWidth, 0xF1F5FA, mouseX, mouseY);
        else {
            g.enableScissor(left + 8, 72, left + 8 + activityWidth, snapshot == null ? listTop - 17 : 90);
            g.drawWordWrap(font, Component.literal(snapshot == null ? notice.isEmpty() ? "Ожидаю данные компаньона…" : notice : snapshot.activity()), left + 8, 72, activityWidth, 0xF1F5FA);
            g.disableScissor();
        }
        String detail = snapshot == null ? notice : CompanionDialogue.names(snapshot.detail());
        if (tall && (snapshot == null || snapshot.needs().isEmpty())) g.drawString(font, font.plainSubstrByWidth(detail.replace('\n', ' '), panelWidth - 16), left + 8, 103, 0xA6B4C6, false);
        if (snapshot != null) {
            // Both stand under the stop button, so they have the whole width.
            clipped(g, "Где: " + snapshot.where(), tall ? 92 : 85, panelWidth - 16, 0xA6B4C6, mouseX, mouseY);
            if (!snapshot.needs().isEmpty())
                clipped(g, "Нужно: " + CompanionDialogue.names(snapshot.needs()), tall ? 103 : 95, panelWidth - 16, 0xE6C77C, mouseX, mouseY);
        }
        g.drawString(font, "ПОРУЧЕНИЯ · " + rows.size() + (rows.size() > capacity() ? " ↕" : ""), left + 8, listTop - 14, 0xC6CFDC, false);
        g.drawString(font, "ПЛАН И РЕЗУЛЬТАТ", split + 10, listTop - 14, 0xC6CFDC, false);
        g.fill(split, listTop - 16, split + 1, bottom, 0xFF39465B);
        for (int i = listOffset; i < Math.min(rows.size(), listOffset + capacity()); i++) {
            Row row = rows.get(i); int y = listTop + (i - listOffset) * 36;
            if (row.key().equals(selected)) g.fill(left + 3, y - 2, left + 5, y + 30, row.color() | 0xFF000000);
            String status = row.status() + (row.priority() >= 0 ? " · " + priorityName(row.priority()) : "");
            g.drawString(font, font.plainSubstrByWidth(status, split - left - 18), left + 9, y + 23, row.color(), false);
        }
        if (rows.isEmpty()) g.drawWordWrap(font, Component.literal("Поручений пока нет. Дай задание в чате или голосом."), left + 8, listTop + 6, split - left - 18, 0xA6B4C6);
        Row row = selection();
        if (row != null) {
            int detailWidth = left + panelWidth - split - 20;
            List<FormattedCharSequence> lines = new ArrayList<>();
            for (String line : row.details()) {
                if (line.isEmpty()) lines.add(FormattedCharSequence.EMPTY);
                else lines.addAll(font.split(Component.literal(line), detailWidth));
            }
            int visible = Math.max(1, (bottom - 53 - listTop) / font.lineHeight);
            if (lines.size() > visible && visible > 1) visible--; // the last line of room is the scroll hint's
            detailOffset = Math.clamp(detailOffset, 0, Math.max(0, lines.size() - visible));
            g.enableScissor(split + 6, listTop, left + panelWidth - 4, bottom - 51);
            for (int i = detailOffset; i < Math.min(lines.size(), detailOffset + visible); i++)
                g.drawString(font, lines.get(i), split + 10, listTop + (i - detailOffset) * font.lineHeight, 0xDCE4EE);
            g.disableScissor();
            if (lines.size() > visible) g.drawString(font, "↕ колёсико: подробности", split + 10, bottom - 59, 0x8595AC, false);
        }
        super.render(g, mouseX, mouseY, partialTick);
    }
    /** One line cut to the width; the whole of it is the tooltip. */
    private void clipped(GuiGraphics g, String text, int y, int width, int color, int mouseX, int mouseY) {
        String line = font.plainSubstrByWidth(text.replace('\n', ' '), width);
        g.drawString(font, line, left + 8, y, color, false);
        if (mouseX >= left + 8 && mouseX < left + 8 + font.width(line) && mouseY >= y && mouseY < y + font.lineHeight)
            setTooltipForNextRenderPass(font.split(Component.literal(text), Math.min(300, this.width - 24)));
    }
    @Override public boolean mouseScrolled(double x, double y, double dx, double dy) {
        if (x < split) { listOffset += dy > 0 ? -1 : 1; rebuild(); }
        else detailOffset = Math.max(0, detailOffset + (dy > 0 ? -3 : 3));
        return true;
    }
    @Override public boolean keyPressed(int key, int scan, int modifiers) {
        if (AICompanionClient.interfaceKeyMatches(key, scan)) { onClose(); return true; }
        return super.keyPressed(key, scan, modifiers);
    }
    @Override public boolean isPauseScreen() { return false; }
    /** The executor this window drives; the probe takes it from the opened screen. */
    public CompanionActionExecutor actions() { return session.actions(); }
}
