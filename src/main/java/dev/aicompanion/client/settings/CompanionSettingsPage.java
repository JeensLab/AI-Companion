package dev.aicompanion.client.settings;

import dev.aicompanion.client.AICompanionClient;
import dev.aicompanion.client.CompanionAbilities;
import dev.aicompanion.client.CompanionActivityClient;
import dev.aicompanion.client.CompanionAmbientClient;
import dev.aicompanion.client.CompanionBreathBetClient;
import dev.aicompanion.client.CompanionClientSession;
import dev.aicompanion.client.CompanionDeathRecoveryScreen;
import dev.aicompanion.client.CompanionJokeScreen;
import dev.aicompanion.client.CompanionMarkersScreen;
import dev.aicompanion.client.CompanionModelPickerScreen;
import dev.aicompanion.client.CompanionModelScreen;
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
    private enum View { QUICK_START, SECTION, GROUP, SEARCH, GUIDE, ABILITIES, SCREENS }
    private final View view;
    private final Section section;
    private final Group group;
    private final CompanionClientSession session;
    private CompanionSettingsList list;
    private boolean refreshRows;
    private boolean revealSearchTarget;
    private String query = "";
    private CompanionMenuButton autonomyButton;
    private Entry searchTarget;

    private CompanionSettingsPage(Screen parent, View view, String title, Section section, Group group, CompanionClientSession session) {
        super(parent, title);
        this.view = view;
        this.section = section;
        this.group = group;
        this.session = session;
    }

    static CompanionSettingsPage section(Screen parent, Section section, CompanionClientSession session) {
        return new CompanionSettingsPage(parent, View.SECTION, section.title(), section, null, session);
    }
    static CompanionSettingsPage quickStart(Screen parent, CompanionClientSession session) {
        return new CompanionSettingsPage(parent, View.QUICK_START, CompanionStartCard.Mode.QUICK_START.title, null, null, session);
    }
    static CompanionSettingsPage search(Screen parent, CompanionClientSession session) {
        return new CompanionSettingsPage(parent, View.SEARCH, "Найти настройку", null, null, session);
    }
    static CompanionSettingsPage guide(Screen parent, CompanionClientSession session) {
        return new CompanionSettingsPage(parent, View.GUIDE, "Умения и игровые экраны", null, null, session);
    }

    @Override protected void init() {
        super.init();
        double scroll = list == null ? 0 : list.getScrollAmount();
        int top = frame.listTop(view == View.SEARCH);
        list = addRenderableWidget(new CompanionSettingsList(minecraft, left(), top, rowWidth(), frame.listBottom() - top, step()));
        if (view == View.SEARCH) {
            EditBox input = addRenderableWidget(new EditBox(font, left(), frame.cardsTop(), rowWidth(), 20,
                    Component.literal("Название настройки")));
            input.setHint(Component.literal("Например, микрофон или радиус"));
            input.setValue(query);
            input.setResponder(text -> { query = text; list.setScrollAmount(0); showRows(); });
            setInitialFocus(input);
        }
        addBackButton();
        showRows();
        if (view == View.QUICK_START) {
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
                var hub = new CompanionSettingsScreen(new TitleScreen(), session);
                minecraft.setScreen(new SelectWorldScreen(quickStart(hub, session)));
            }, true);
        }, Component.literal("Выйти из текущего мира?"),
                Component.literal("После выхода откроется одиночная игра."),
                Component.literal("Выйти и продолжить"), CommonComponents.GUI_CANCEL));
    }

    private int left() { return frame.cardsX(); }
    private int rowWidth() { return frame.cardsWidth(); }
    private int step() { return view == View.SECTION || view == View.SEARCH || view == View.GUIDE ? 30 : 24; }
    private void showRows() {
        var focused = list.getFocused();
        String label = focused != null && focused.getFocused() instanceof CompanionMenuButton b ? b.getMessage().getString() : null;
        list.clearRows();
        autonomyButton = null;
        switch (view) {
            case QUICK_START -> {
                editRow(SERVER_ADDRESS);
                editRow(MODEL_KEY);
                editRow(MODEL_ID);
                control("Клавиша чата", "Изменить клавишу чата с Олегом в настройках управления.",
                        AICompanionClient.chatKeyName().getString(),
                        () -> minecraft.setScreen(new KeyBindsScreen(this, minecraft.options)));
                control(VOICE.title() + " (необязательно)", VOICE.hint(), "Настроить",
                        () -> openGroup(VOICE, null)).prioritizeLabel();
            }
            case SECTION -> section.groups().forEach(g -> tile(g.title(), g.hint(), () -> openGroup(g, null)));
            case GROUP -> {
                group.entries().stream().filter(this::relevant).forEach(this::editRow);
                if (group.entries().stream().anyMatch(e -> e instanceof Link l && l.action() == Action.KEYS)) {
                    for (KeyMapping key : minecraft.options.keyMappings) {
                        if (key.getCategory().equals("key.categories.aicompanion")) {
                            String clash = CompanionKeyClash.with(key, minecraft.options.keyMappings);
                            info(Component.translatable(key.getName()).getString() + "  ·  " + key.getTranslatedKeyMessage().getString()
                                    + (clash.isEmpty() ? "" : "  ·  занята и другим: " + clash));
                        }
                    }
                }
            }
            case SEARCH -> {
                String term = query.strip().toLowerCase(Locale.ROOT);
                if (!term.isEmpty()) for (Section s : SECTIONS) for (Group g : s.groups()) for (Entry e : g.entries()) {
                    if (!supportedOnPlatform(e)) continue;
                    String keywords = s.title() + " " + g.title() + " " + e.label() + " " + e.hint();
                    if (keywords.toLowerCase(Locale.ROOT).contains(term))
                        tile(e.label(), s.title() + " / " + g.title(), () -> openGroup(g, e));
                }
                if (list.children().isEmpty() && !term.isEmpty()) info("Ничего не найдено");
            }
            case GUIDE -> {
                tile("Что умеет Олег", "Умения из игрового реестра", () -> library(View.ABILITIES, "Что умеет Олег"));
                tile("Игровые экраны", "Чат, задачи, инвентарь и постройки", () -> library(View.SCREENS, "Игровые экраны"));
            }
            case ABILITIES -> CompanionAbilities.phrases().forEach(this::info);
            case SCREENS -> {
                info("Чат — разговор с Олегом и прямые команды.");
                info("Задачи — очередь поручений, отмена и отчёты.");
                info("Инвентарь — правый клик по Олегу рядом с вами.");
                info("Постройки — выбор постройки из экрана задач.");
            }
        }
        list.clampScrollAmount();
        if (label != null) list.restoreButtonFocus(label);
    }

    private void tile(String label, String hint, Runnable open) {
        list.addRow(menuButton(left(), 0, rowWidth(), step() - 2, label, hint, -1, open));
    }

    private void info(String text) {
        var line = menuButton(left(), 0, rowWidth(), step() - 2, text, text, -1, () -> {});
        line.active = false;
        list.addRow(line);
    }
    private void library(View next, String title) {
        minecraft.setScreen(new CompanionSettingsPage(this, next, title, null, null, session));
    }
    private void openGroup(Group g, Entry target) {
        var next = new CompanionSettingsPage(this, View.GROUP, g.title(), null, g, session);
        next.searchTarget = target;
        next.revealSearchTarget = target != null;
        minecraft.setScreen(next);
    }

    private boolean relevant(Entry entry) {
        if (entry instanceof Text t && entry != searchTarget) {
            if (t.setting() == INWORLD_API_KEY || t.setting() == INWORLD_VOICE_ID)
                return SPEECH_PROVIDER.get() == SpeechProvider.INWORLD;
            if (t.setting() == ELEVENLABS_API_KEY || t.setting() == ELEVENLABS_VOICE_ID)
                return SPEECH_PROVIDER.get() == SpeechProvider.ELEVENLABS;
        }
        return supportedOnPlatform(entry);
    }

    private static boolean supportedOnPlatform(Entry entry) {
        if (entry instanceof Toggle t && t.setting() == MACOS_VOICE) return MacOsVoice.macos();
        if (entry instanceof Toggle t && t.setting() == WINDOWS_VOICE) return net.minecraft.Util.getPlatform() == net.minecraft.Util.OS.WINDOWS;
        return true;
    }
    private void editRow(Entry entry) {
        switch (entry) {
            case Toggle t -> {
                var row = toggleButton(left(), 0, rowWidth(), 21, t.label(), t.hint(), t.setting(), () -> {
                    changed(t.setting());
                    refreshRows = true;
                });
                row.active = t.requires() == null || t.requires().get();
                list.addRow(row);
            }
            case NumberOption n -> {
                var row = new CompanionNumberRow(font, left(), rowWidth(), 20, n.label(), n.setting(), n.hint(),
                        () -> changed(n.setting()));
                row.field.active = n.requires() == null || n.requires().get();
                list.addRow(row, row.field);
            }
            case Text t -> {
                String value = t.secret() ? (t.setting().get().isBlank() ? "Пусто" : "Задан") : t.setting().get();
                if (value.isBlank()) value = t == SERVER_ADDRESS ? "OpenRouter" : "Изменить";
                control(t.label(), t.hint(), value,
                        () -> minecraft.setScreen(new CompanionSettingTextScreen(this, t, session)));
            }
            case Link l -> actionRow(l);
        }
    }

    private CompanionMenuButton control(String label, String hint, String value, Runnable run) {
        CompanionMenuButton row = menuButton(left(), 0, rowWidth(), 21, label, hint, -1, run);
        row.setValue(value);
        list.addRow(row);
        return row;
    }

    private void changed(ModConfigSpec.ConfigValue<?> setting) {
        if (setting == FISHING_INVITATIONS || setting == FISHING_INVITE_MINUTES)
            CompanionAmbientClient.resetFishingInvitations();
        else {
            // A changed switch or pause of the offers starts their timing afresh, as the old behaviour screen did.
            if (setting == ACTIVITY_OFFERS || setting == ACTIVITY_OFFER_MINUTES || setting == AUTONOMOUS_SPEECH) CompanionActivityClient.reset();
            if (setting == UNDERWATER_BET || setting == UNDERWATER_BET_MINUTES) CompanionBreathBetClient.reset();
            CompanionPreferences.sync(session);
        }
    }

    private void actionRow(Link link) {
        switch (link.action()) {
            case PROVIDER -> control(link.label(), link.hint(), SPEECH_PROVIDER.get().displayName(), () -> {
                SPEECH_PROVIDER.set(SPEECH_PROVIDER.get() == SpeechProvider.INWORLD ? SpeechProvider.ELEVENLABS : SpeechProvider.INWORLD);
                SPEECH_PROVIDER.save();
                searchTarget = null;
                refreshRows = true;
            });
            case AUTONOMY -> {
                autonomyButton = control(link.label(), link.hint(), "", this::changeAutonomy);
                refreshAutonomy();
            }
            case SAMPLING -> tile(link.label(), link.hint(), () -> minecraft.setScreen(new CompanionModelScreen(this)));
            case PICK_MODEL -> tile(link.label(), link.hint(), () -> minecraft.setScreen(new CompanionModelPickerScreen(this)));
            case JOKES_FILE -> tile(link.label(), link.hint(), () -> minecraft.setScreen(new CompanionJokeScreen(this)));
            case MARKER_LIST -> tile(link.label(), link.hint(), () -> minecraft.setScreen(new CompanionMarkersScreen(this, session)));
            case DEATH_LIST -> tile(link.label(), link.hint(), () -> minecraft.setScreen(new CompanionDeathRecoveryScreen(this)));
            case MICROPHONE_KEY -> control(link.label(), link.hint(), AICompanionClient.microphoneKeyName().getString(),
                    () -> minecraft.setScreen(new KeyBindsScreen(this, minecraft.options)));
            case KEYS -> tile(link.label(), link.hint(), () -> minecraft.setScreen(new KeyBindsScreen(this, minecraft.options)));
        }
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
