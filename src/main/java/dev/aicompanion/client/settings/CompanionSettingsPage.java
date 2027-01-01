package dev.aicompanion.client.settings;

import dev.aicompanion.client.AICompanionClient;
import dev.aicompanion.client.CompanionAbilities;
import dev.aicompanion.client.CompanionActivityClient;
import dev.aicompanion.client.CompanionAmbientClient;
import dev.aicompanion.client.CompanionBreathBetClient;
import dev.aicompanion.client.CompanionPreferences;
import dev.aicompanion.client.CompanionVoiceAudio;
import dev.aicompanion.client.MacOsVoice;
import dev.aicompanion.client.OpenRouterClient;
import dev.aicompanion.client.SpeechProvider;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.options.controls.KeyBindsScreen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.common.ModConfigSpec;
import org.lwjgl.glfw.GLFW;

import java.util.Locale;

import static dev.aicompanion.OpenRouterConfig.*;
import static dev.aicompanion.client.settings.CompanionSettingsCatalog.*;

final class CompanionSettingsPage extends CompanionMenuPage {
    /** Each view knows its row layout: a new view is one strategy, not another case of the page. */
    private enum View {
        QUICK_START(24) {
            @Override void showRows(CompanionSettingsPage page) {
                page.editRow(SERVER_ADDRESS);
                page.editRow(MODEL_KEY);
                page.editRow(MODEL_ID);
                page.control("Клавиша чата", "Изменить клавишу чата с Олегом в настройках управления.",
                        AICompanionClient.chatKeyName().getString(), page::openKeyBinds);
                page.control(VOICE.title() + " (необязательно)", VOICE.hint(), "Настроить",
                        () -> page.openGroup(VOICE, null)).prioritizeLabel();
            }
        },
        SECTION(30) {
            @Override void showRows(CompanionSettingsPage page) {
                page.section.groups().forEach(g -> page.tile(g.title(), g.hint(), () -> page.openGroup(g, null)));
            }
        },
        GROUP(24) {
            @Override void showRows(CompanionSettingsPage page) {
                page.group.entries().stream().filter(page::relevant).forEach(page::editRow);
                if (page.group.entries().stream().anyMatch(Entry::showsKeyClashes)) page.showKeyClashes();
            }
        },
        SEARCH(30) {
            @Override void showRows(CompanionSettingsPage page) {
                String term = page.query.strip().toLowerCase(Locale.ROOT);
                if (!term.isEmpty()) for (Section s : SECTIONS) for (Group g : s.groups()) for (Entry e : g.entries()) {
                    if (!e.supportedOnPlatform(page.macOs(), page.windows())) continue;
                    String keywords = s.title() + " " + g.title() + " " + e.label() + " " + e.hint();
                    if (keywords.toLowerCase(Locale.ROOT).contains(term))
                        page.tile(e.label(), s.title() + " / " + g.title(), () -> page.openGroup(g, e));
                }
                if (page.list.children().isEmpty() && !term.isEmpty()) page.info("Ничего не найдено");
            }
        },
        GUIDE(30) {
            @Override void showRows(CompanionSettingsPage page) {
                page.tile("Что умеет Олег", "Умения из игрового реестра", () -> page.library(View.ABILITIES, "Что умеет Олег"));
                page.tile("Игровые экраны", "Чат, задачи, инвентарь и постройки", () -> page.library(View.SCREENS, "Игровые экраны"));
            }
        },
        ABILITIES(24) {
            @Override void showRows(CompanionSettingsPage page) {
                CompanionAbilities.phrases().forEach(page::info);
            }
        },
        SCREENS(24) {
            @Override void showRows(CompanionSettingsPage page) {
                page.info("Чат — разговор с Олегом и прямые команды.");
                page.info("Задачи — очередь поручений, отмена и отчёты.");
                page.info("Инвентарь — правый клик по Олегу рядом с вами.");
                page.info("Постройки — выбор постройки из экрана задач.");
            }
        };

        private final int step;

        View(int step) { this.step = step; }
        int step() { return step; }
        boolean search() { return this == SEARCH; }
        boolean quickStart() { return this == QUICK_START; }
        abstract void showRows(CompanionSettingsPage page);
    }

    private final View view;
    private final Section section;
    private final Group group;
    private CompanionSettingsList list;
    private boolean refreshRows;
    private boolean revealSearchTarget;
    private String query = "";
    private CompanionMenuButton autonomyButton;
    private Entry searchTarget;

    private CompanionSettingsPage(Screen parent, View view, String title, Section section, Group group) {
        super(parent, title);
        this.view = view;
        this.section = section;
        this.group = group;
    }

    static CompanionSettingsPage section(Screen parent, Section section) {
        return new CompanionSettingsPage(parent, View.SECTION, section.title(), section, null);
    }
    static CompanionSettingsPage quickStart(Screen parent) {
        return new CompanionSettingsPage(parent, View.QUICK_START, CompanionStartCard.Mode.QUICK_START.title, null, null);
    }
    static CompanionSettingsPage search(Screen parent) {
        return new CompanionSettingsPage(parent, View.SEARCH, "Найти настройку", null, null);
    }
    static CompanionSettingsPage guide(Screen parent) {
        return new CompanionSettingsPage(parent, View.GUIDE, "Умения и игровые экраны", null, null);
    }

    @Override protected void init() {
        super.init();
        double scroll = list == null ? 0 : list.getScrollAmount();
        int top = frame.listTop(view.search());
        list = addRenderableWidget(new CompanionSettingsList(minecraft, left(), top, rowWidth(), frame.listBottom() - top, step()));
        if (view.search()) {
            EditBox input = addRenderableWidget(new EditBox(font, left(), frame.cardsTop(), rowWidth(), 20,
                    Component.literal("Название настройки")));
            input.setHint(Component.literal("Например, микрофон или радиус"));
            input.setValue(query);
            input.setResponder(text -> { query = text; list.setScrollAmount(0); showRows(); });
            setInitialFocus(input);
        }
        addBackButton();
        showRows();
        if (view.quickStart()) {
            var guide = CompanionQuickStartGuide.lines(font, left() + 7, rowWidth() - 14,
                    AICompanionClient.chatKeyName(), this::confirmLink);
            list.addGuide(guide, frame.y() + frame.height(), this::addRenderableWidget);
            int playWidth = 80;
            boolean ready = quickStartReady();
            var play = menuButton(frame.x() + frame.width() - playWidth, frame.backY(), playWidth, CompanionSettingsLayout.OUTER_BUTTON_HEIGHT,
                    "Играть", ready ? "Чат настроен. Открыть одиночную игру" : "Открыть одиночную игру", -1, this::openSingleplayer);
            play.setReadyOutline(ready);
            addRenderableWidget(play);
        }
        if (revealSearchTarget) {
            int index = group.entries().stream().filter(this::relevant).toList().indexOf(searchTarget);
            list.setScrollAmount(index * step());
            revealSearchTarget = false;
        } else list.setScrollAmount(scroll);
    }

    private static boolean quickStartReady() {
        if (!AICompanionClient.hasChatKey()) return false;
        try {
            var endpoint = OpenRouterClient.endpoint(API_URL.get());
            String key = API_KEY.get().trim();
            return OpenRouterClient.missingKeyNote(endpoint, key).isEmpty()
                    && OpenRouterClient.withheldKeyNote(endpoint, key).isEmpty()
                    && OpenRouterClient.modelNote(endpoint, MODEL.get()).isEmpty();
        } catch (IllegalStateException invalidAddress) {
            return false;
        }
    }

    private void openSingleplayer() {
        if (minecraft.level == null) {
            minecraft.setScreen(new SelectWorldScreen(this));
            return;
        }
        minecraft.setScreen(new ConfirmScreen(leave -> {
            if (!leave) {
                minecraft.setScreen(this);
                return;
            }
            minecraft.getReportingContext().draftReportHandled(minecraft, this, () -> {
                minecraft.level.disconnect();
                minecraft.disconnect();
                var hub = new CompanionSettingsScreen(new TitleScreen());
                minecraft.setScreen(new SelectWorldScreen(quickStart(hub)));
            }, true);
        }, Component.literal("Выйти из текущего мира?"),
                Component.literal("После выхода откроется одиночная игра."),
                Component.literal("Выйти и продолжить"), CommonComponents.GUI_CANCEL));
    }

    private int left() { return frame.cardsX(); }
    private int rowWidth() { return frame.cardsWidth(); }
    private int step() { return view.step(); }
    private boolean macOs() { return MacOsVoice.macos(); }
    private boolean windows() { return net.minecraft.Util.getPlatform() == net.minecraft.Util.OS.WINDOWS; }
    private void showRows() {
        var focused = list.getFocused();
        String label = focused != null && focused.getFocused() instanceof CompanionMenuButton b ? b.getMessage().getString() : null;
        list.clearRows();
        autonomyButton = null;
        view.showRows(this);
        list.clampScrollAmount();
        if (label != null) list.restoreButtonFocus(label);
    }

    private void showKeyClashes() {
        for (KeyMapping key : minecraft.options.keyMappings) {
            if (key.getCategory().equals(AICompanionClient.KEY_CATEGORY)) {
                String clash = CompanionKeyClash.with(key, minecraft.options.keyMappings);
                info(Component.translatable(key.getName()).getString() + "  ·  " + key.getTranslatedKeyMessage().getString()
                        + (clash.isEmpty() ? "" : "  ·  занята и другим: " + clash));
            }
        }
    }

    void tile(String label, String hint, Runnable open) {
        list.addRow(menuButton(left(), 0, rowWidth(), step() - 2, label, hint, -1, open));
    }

    private void info(String text) {
        var line = menuButton(left(), 0, rowWidth(), step() - 2, text, text, -1, () -> {});
        line.active = false;
        list.addRow(line);
    }
    private void library(View next, String title) {
        minecraft.setScreen(new CompanionSettingsPage(this, next, title, null, null));
    }
    private void openGroup(Group g, Entry target) {
        var next = new CompanionSettingsPage(this, View.GROUP, g.title(), null, g);
        next.searchTarget = target;
        next.revealSearchTarget = target != null;
        minecraft.setScreen(next);
    }
    void openScreen(Screen screen) { minecraft.setScreen(screen); }
    void openKeyBinds() { minecraft.setScreen(new KeyBindsScreen(this, minecraft.options)); }

    private boolean relevant(Entry entry) {
        return entry.relevant(searchTarget, SPEECH_PROVIDER.get(), macOs(), windows());
    }

    private void editRow(Entry entry) { entry.render(this); }

    void toggleRow(Toggle t) {
        var row = toggleButton(left(), 0, rowWidth(), 21, t.label(), t.hint(), t.setting(), () -> {
            changed(t.setting());
            refreshRows = true;
        });
        row.active = t.requires() == null || t.requires().get();
        list.addRow(row);
    }

    void numberRow(NumberOption n) {
        var row = new CompanionNumberRow(font, left(), rowWidth(), 20, n.label(), n.setting(), n.hint(),
                () -> changed(n.setting()));
        row.field.active = n.requires() == null || n.requires().get();
        list.addRow(row, row.field);
    }

    void textRow(Text t) {
        String value = t.secret() ? (t.setting().get().isBlank() ? "Пусто" : "Задан") : t.setting().get();
        if (value.isBlank()) value = t == SERVER_ADDRESS ? "OpenRouter" : "Изменить";
        control(t.label(), t.hint(), value,
                () -> minecraft.setScreen(new CompanionSettingTextScreen(this, t)));
    }

    CompanionMenuButton control(String label, String hint, String value, Runnable run) {
        CompanionMenuButton row = menuButton(left(), 0, rowWidth(), 21, label, hint, -1, run);
        row.setValue(value);
        list.addRow(row);
        return row;
    }

    private static void changed(ModConfigSpec.ConfigValue<?> setting) {
        if (setting == FISHING_INVITATIONS || setting == FISHING_INVITE_MINUTES)
            CompanionAmbientClient.resetFishingInvitations();
        else {
            // A changed switch or pause of the offers starts their timing afresh, as the old behaviour screen did.
            if (setting == ACTIVITY_OFFERS || setting == ACTIVITY_OFFER_MINUTES || setting == AUTONOMOUS_SPEECH) CompanionActivityClient.reset();
            if (setting == UNDERWATER_BET || setting == UNDERWATER_BET_MINUTES) CompanionBreathBetClient.reset();
            CompanionPreferences.sync();
        }
    }

    void providerRow(Link link) {
        control(link.label(), link.hint(), SPEECH_PROVIDER.get().displayName(), () -> {
            SPEECH_PROVIDER.set(SPEECH_PROVIDER.get() == SpeechProvider.INWORLD ? SpeechProvider.ELEVENLABS : SpeechProvider.INWORLD);
            SPEECH_PROVIDER.save();
            searchTarget = null;
            refreshRows = true;
        });
    }

    void autonomyRow(Link link) {
        autonomyButton = control(link.label(), link.hint(), "", this::changeAutonomy);
        refreshAutonomy();
    }

    private void changeAutonomy() {
        var server = minecraft.getSingleplayerServer();
        if (server == null || minecraft.player == null) return;
        var id = minecraft.player.getUUID();
        server.execute(() -> {
            var player = server.getPlayerList().getPlayer(id);
            var companion = player == null ? null : CompanionEvents.getOwnedCompanion(player);
            if (companion == null) return;
            companion.autonomy().setEnabled(!companion.autonomy().enabled());
        });
    }
    @Override public void tick() {
        if (refreshRows) {
            refreshRows = false;
            showRows();
        }
        if (autonomyButton != null) refreshAutonomy();
    }

    private void refreshAutonomy() {
        var speaker = CompanionVoiceAudio.speaker();
        if (speaker == null) autonomyButton.setValue("Нужен Олег");
        else autonomyButton.setToggle(speaker.autonomyEnabled());
        autonomyButton.active = speaker != null && minecraft.getSingleplayerServer() != null;
    }

    @Override public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (super.keyPressed(key, scanCode, modifiers)) return true;
        if (key != GLFW.GLFW_KEY_PAGE_UP && key != GLFW.GLFW_KEY_PAGE_DOWN) return false;
        int distance = Math.max(step(), list.getHeight() - step());
        list.setScrollAmount(list.getScrollAmount() + (key == GLFW.GLFW_KEY_PAGE_DOWN ? distance : -distance));
        return true;
    }

}
