package dev.aicompanion.client;

import dev.aicompanion.OpenRouterConfig;
import dev.aicompanion.CompanionIdentity;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;

/**
 * Local settings page that masks both API credentials while they are edited.
 * <p>
 * The page is laid out from {@link CompanionSettingsLayout}: four header entries (two header rows below 418 px, so no
 * entry covers another at any auto scale), a field row every 37..48 px, and pages turned by «Ещё» when the rows do not
 * all fit above the note and the footer. A row on another page keeps its value and is saved with the rest — it is
 * hidden, never rebuilt.
 */
public final class CompanionSettingsScreen extends Screen {
    private static final int MAX_RADIUS = dev.aicompanion.entity.CompanionEntity.MAX_SEARCH_RADIUS;
    /** The colour of a field that holds no whole number in its range: the setting is not saved while it is red. */
    private static final int INVALID = 0xFF5555;
    private static final String[] LABELS = {"Имя компаньона", "Ключ API", "Модель", "Ключ голосового сервиса",
            "ID голоса", "Характер компаньона"};
    private final Screen parent;
    /** The widgets of every field row: the field, the second field of a split row, and its «Показать» button. */
    private final List<List<AbstractWidget>> rowWidgets = new ArrayList<>();
    private final EnumMap<SpeechProvider, SpeechCredentials> speechCredentials = new EnumMap<>(SpeechProvider.class);
    private EditBox openRouterKey;
    private EditBox companionName;
    private EditBox searchRadius;
    private CompanionSettingsLayout.Header header;
    /** The page of field rows shown; kept across a resize, so a page turned by «Ещё» survives the window change. */
    private int page;
    private Button pager;
    private EditBox model;
    private EditBox apiUrl;
    private SpeechProvider speechProvider;
    private EditBox speechKey;
    private Button speechKeyVisibility;
    private EditBox voiceId;
    private EditBox personality;
    private boolean showOpenRouterKey;
    private boolean showSpeechKey;

    private record SpeechCredentials(String key, String voiceId) { }

    public CompanionSettingsScreen(Screen parent) {
        super(Component.literal("Настройки AI Companion"));
        this.parent = parent;
    }

    private static Component memoryLabel() { return Component.literal("Память: " + (OpenRouterConfig.LONG_TERM_MEMORY.get() ? "вкл." : "выкл.")); }

    @Override
    protected void init() {
        rowWidgets.clear();
        for (int row = 0; row < CompanionSettingsLayout.ROW_COUNT; row++) rowWidgets.add(new ArrayList<>());
        showOpenRouterKey = showSpeechKey = false;
        speechProvider = OpenRouterConfig.SPEECH_PROVIDER.get();
        for (SpeechProvider provider : SpeechProvider.values()) {
            speechCredentials.put(provider, new SpeechCredentials(OpenRouterConfig.speechKey(provider).get(),
                    OpenRouterConfig.speechVoiceId(provider).get()));
        }
        pager = null;
        header = CompanionSettingsLayout.header(this.width);
        page = Math.clamp(page, 0, CompanionSettingsLayout.pages(this.width, this.height) - 1);

        // The header entries share the top band: below 418 px they take two rows, so no entry sits inside another and none
        // runs past the right edge. The fourth place is the «Метки» page.
        addRenderableWidget(Button.builder(Component.literal("Поведение"), b -> {
            if (saveAndClose()) minecraft.setScreen(new CompanionBehaviorScreen(this));
        }).bounds(header.behavior().x(), header.behavior().y(), header.behavior().width(), header.behavior().height()).build());
        addRenderableWidget(Button.builder(Component.literal("Вещи после смерти"), b -> {
            if (saveAndClose()) minecraft.setScreen(new CompanionDeathRecoveryScreen(this));
        }).bounds(header.death().x(), header.death().y(), header.death().width(), header.death().height()).tooltip(Tooltip.create(Component.literal(
                "Возвращаться за своими вещами после смерти: выключатель и сколько попыток он делает."))).build());
        addRenderableWidget(Button.builder(Component.literal("Метки"), b -> {
            if (saveAndClose()) minecraft.setScreen(new CompanionMarkersScreen(this));
        }).bounds(header.markers().x(), header.markers().y(), header.markers().width(), header.markers().height()).tooltip(Tooltip.create(Component.literal(
                "Запомненные места с названиями: переименовать, удалить, изменить координаты, добавить текущее место и выключатель."))).build());
        addRenderableWidget(Button.builder(memoryLabel(), b -> {
            OpenRouterConfig.LONG_TERM_MEMORY.set(!OpenRouterConfig.LONG_TERM_MEMORY.get()); OpenRouterConfig.LONG_TERM_MEMORY.save();
            b.setMessage(memoryLabel()); CompanionPreferences.sync();
        }).bounds(header.memory().x(), header.memory().y(), header.memory().width(), header.memory().height()).tooltip(Tooltip.create(Component.literal(
                "Помнить факты, обещания и недавний разговор между сессиями, подстраивать характер и заводить свои темы. Хранится в сохранении мира."))).build());

        int fieldWidth = Math.min(380, this.width - 80);
        int left = (this.width - fieldWidth) / 2;

        companionName = addRowField(0, left, fieldWidth / 2 - 8, "Имя компаньона", OpenRouterConfig.COMPANION_NAME.get(), false);
        companionName.setMaxLength(24);
        tip(companionName, "Как зовут компаньона: так он подписан над головой и так он отзывается в чате.");
        searchRadius = addRowField(0, left + fieldWidth / 2 + 8, fieldWidth / 2 - 8, "Дальность поиска",
                Integer.toString(OpenRouterConfig.SEARCH_RADIUS.get()), false);
        searchRadius.setMaxLength(3);
        tip(searchRadius, "Как далеко он сам уходит искать деревья, руду и прочее и гуляет без тебя, в блоках.");
        searchRadius.setFilter(value -> value.matches("\\d{0,3}"));
        // The one editor of the search distance: a typed number in the setting's own 16..128 (NUMIN, #105). An empty or
        // out-of-range field is not saved and is shown red until it is right.
        searchRadius.setResponder(text -> searchRadius.setTextColor(
                CompanionSwitchLayout.typedSearchRadius(text) < 0 ? INVALID : 0xE0E0E0));
        openRouterKey = addRowField(1, left, fieldWidth - 70, "Ключ API", OpenRouterConfig.API_KEY.get(), true);
        openRouterKey.setHint(Component.literal("OpenRouter или https-сервер; локальному не нужен").withStyle(ChatFormatting.GRAY));
        tip(openRouterKey, "Ключ OpenRouter (sk-or-…): через него компаньон думает и говорит, а без ключа голосового сервиса — и слышит твой микрофон. "
                + "Для своего сервера — его ключ, локальному (Ollama, LM Studio) не нужен.");
        addRowToggle(1, left + fieldWidth - 66, true);
        // The server shares the model's row: one more full row would push the last field under the buttons at small heights.
        model = addRowField(2, left, fieldWidth / 2 - 12 - CompanionSettingsLayout.PICK_WIDTH, "openrouter/auto", OpenRouterConfig.MODEL.get(), false);
        apiUrl = addRowField(2, left + fieldWidth / 2 + 8, fieldWidth / 2 - 8, "OpenRouter", OpenRouterConfig.API_URL.get(), false);
        tip(model, "Какая нейросеть отвечает за компаньона: её ID как на OpenRouter, например deepseek/deepseek-v4.1-flash. "
                + "openrouter/auto — OpenRouter выберет сам. Не знаешь, что вписать, — нажми «Выбрать».");
        // The other fields are saved first: returning from the list rebuilds this page from the settings.
        Button pick = addRenderableWidget(Button.builder(Component.literal("Выбрать"), b -> {
            saveAndClose(); minecraft.setScreen(new CompanionModelPickerScreen(this));
        }).bounds(left + fieldWidth / 2 - 8 - CompanionSettingsLayout.PICK_WIDTH, 0, CompanionSettingsLayout.PICK_WIDTH,
                CompanionSettingsLayout.FIELD_HEIGHT).build());
        tip(pick, "Проверенные нами модели и свежие дешёвые модели OpenRouter с ценой (их мы не проверяли): нажми строку — её ID встанет в поле.");
        rowWidgets.get(2).add(pick);
        tip(apiUrl, "Оставь пустым — будет OpenRouter. Заполняй для своего сервера: модели на твоём компьютере "
                + "(Ollama, LM Studio), OpenAI напрямую или другого по https.");
        speechKey = addRowField(3, left, fieldWidth - 70, LABELS[3], "", true);
        speechKeyVisibility = addRowToggle(3, left + fieldWidth - 66, false);
        voiceId = addRowField(4, left, fieldWidth / 2 - 8, "ID голоса", "", false);
        loadSpeechFields();
        Button providerButton = addRenderableWidget(Button.builder(Component.literal(speechProvider.displayName()), button -> {
            readSpeechFields();
            speechProvider = speechProvider == SpeechProvider.INWORLD ? SpeechProvider.ELEVENLABS : SpeechProvider.INWORLD;
            loadSpeechFields();
            button.setMessage(Component.literal(speechProvider.displayName()));
        }).bounds(left + fieldWidth / 2 + 8, 0, fieldWidth / 2 - 8, CompanionSettingsLayout.FIELD_HEIGHT).build());
        tip(providerButton, "Сервис голоса компаньона и распознавания микрофона: нажми, чтобы переключить. Работает, только если вписан его ключ.");
        rowWidgets.get(4).add(providerButton);
        personality = addRowField(5, left, fieldWidth, "Характер компаньона", OpenRouterConfig.PERSONALITY.get(), false);
        personality.setMaxLength(2000);
        tip(personality, "Каким компаньону быть, своими словами: весёлый, ворчливый, молчаливый, как говорит и о чём любит болтать.");

        int pages = CompanionSettingsLayout.pages(this.width, this.height);
        CompanionSettingsLayout.Footer footer = CompanionSettingsLayout.footer(this.width, this.height, pages);
        addRenderableWidget(Button.builder(Component.literal("Назад"), button -> onClose())
                .bounds(footer.back().x(), footer.back().y(), footer.back().width(), footer.back().height()).build());
        addRenderableWidget(Button.builder(Component.literal("Сохранить"), button -> saveAndClose())
                .bounds(footer.save().x(), footer.save().y(), footer.save().width(), footer.save().height()).build());
        if (footer.pager() != null) {
            pager = addRenderableWidget(Button.builder(Component.literal("Ещё"), b -> {
                setFocused(null);
                // «Ещё» turns the pages in a circle: the button never goes dead on the last one.
                showPage((page + 1) % CompanionSettingsLayout.pages(this.width, this.height));
            }).bounds(footer.pager().x(), footer.pager().y(), footer.pager().width(), footer.pager().height())
                    .tooltip(Tooltip.create(Component.literal("Остальные поля не помещаются в это окно: листай их здесь, значения сохранятся все."))).build());
        }
        showPage(page);
    }

    private EditBox addRowField(int row, int x, int width, String hint, String value, boolean secret) {
        EditBox field = new EditBox(this.font, x, 0, width, CompanionSettingsLayout.FIELD_HEIGHT, Component.literal(hint));
        field.setHint(Component.literal(hint).withStyle(ChatFormatting.GRAY));
        field.setMaxLength(secret ? 512 : 2000);
        field.setValue(value == null ? "" : value);
        if (secret) mask(field);
        addRenderableWidget(field);
        rowWidgets.get(row).add(field);
        return field;
    }

    private Button addRowToggle(int row, int x, boolean openRouter) {
        Button toggle = addRenderableWidget(Button.builder(Component.literal("Показать"), button -> {
            boolean visible = openRouter ? (showOpenRouterKey = !showOpenRouterKey)
                    : (showSpeechKey = !showSpeechKey);
            EditBox field = openRouter ? openRouterKey : speechKey;
            if (visible) field.setFormatter((text, cursor) -> FormattedCharSequence.forward(text, Style.EMPTY));
            else mask(field);
            button.setMessage(Component.literal(visible ? "Скрыть" : "Показать"));
        }).bounds(x, 0, 66, CompanionSettingsLayout.FIELD_HEIGHT).build());
        rowWidgets.get(row).add(toggle);
        return toggle;
    }

    private static void mask(EditBox field) {
        field.setFormatter((text, cursor) -> FormattedCharSequence.forward("•".repeat(text.length()), Style.EMPTY));
    }

    private void readSpeechFields() {
        speechCredentials.put(speechProvider, new SpeechCredentials(speechKey.getValue().trim(), voiceId.getValue().trim()));
    }

    private void loadSpeechFields() {
        SpeechCredentials credentials = speechCredentials.get(speechProvider);
        showSpeechKey = false;
        mask(speechKey);
        speechKeyVisibility.setMessage(Component.literal("Показать"));
        speechKey.setValue(credentials.key());
        speechKey.setHint(Component.literal(speechKeyLabel()).withStyle(ChatFormatting.GRAY));
        voiceId.setValue(credentials.voiceId());
        voiceId.setHint(Component.literal(speechProvider == SpeechProvider.ELEVENLABS ? "Нужен для озвучки" : "Ashley")
                .withStyle(ChatFormatting.GRAY));
        tip(speechKey, "Необязательно. Ключ " + speechProvider.displayName() + " — для красивого голоса компаньона и микрофона. "
                + "Без него говорит системный голос, а микрофон слушает OpenRouter (если адрес сервера модели пустой).");
        tip(voiceId, speechProvider == SpeechProvider.ELEVENLABS
                ? "ID голоса из библиотеки ElevenLabs. Нужен, только если вписан ключ ElevenLabs."
                : "Имя голоса Inworld, например Ashley. Нужен, только если вписан ключ Inworld.");
    }

    private static void tip(AbstractWidget widget, String text) { widget.setTooltip(Tooltip.create(Component.literal(text))); }

    private String speechKeyLabel() {
        return speechProvider == SpeechProvider.INWORLD ? "Ключ Inworld (Basic)" : "Ключ ElevenLabs";
    }

    /**
     * Places the rows of a page and hides the rest: a row that is not shown keeps its value in its widget, so every
     * field is saved whether it is on the page or not.
     */
    private void showPage(int page) {
        int pages = CompanionSettingsLayout.pages(this.width, this.height);
        this.page = Math.clamp(page, 0, pages - 1);
        List<CompanionSettingsLayout.Row> shown = CompanionSettingsLayout.page(this.width, this.height, this.page);
        for (int row = 0; row < rowWidgets.size(); row++) {
            int labelY = -1;
            for (CompanionSettingsLayout.Row visible : shown) if (visible.index() == row) labelY = visible.labelY();
            for (AbstractWidget widget : rowWidgets.get(row)) {
                widget.visible = labelY >= 0;
                if (labelY >= 0) widget.setY(labelY + CompanionSettingsLayout.FIELD_OFFSET);
            }
        }
        if (pager != null) pager.setMessage(Component.literal("Ещё (" + (this.page + 1) + "/" + pages + ")"));
    }

    private boolean saveAndClose() {
        // The search distance is the one field that may refuse: no whole number in 16..128 is not saved, the field stays red,
        // and the screen waits for the player to fix it instead of closing on a value nobody typed (NUMIN, #105).
        boolean saved = dev.aicompanion.CompanionSettingsSave.saveAll(dev.aicompanion.CompanionSettingsSave::writeFields, companionName.getValue(), openRouterKey.getValue(),
                model.getValue(), apiUrl.getValue(), searchRadius.getValue(), radius -> {
                    OpenRouterConfig.SEARCH_RADIUS.set(radius);
                    OpenRouterConfig.SEARCH_RADIUS.save();
                });
        readSpeechFields();
        for (SpeechProvider provider : SpeechProvider.values()) {
            SpeechCredentials credentials = speechCredentials.get(provider);
            OpenRouterConfig.speechKey(provider).set(credentials.key());
            OpenRouterConfig.speechVoiceId(provider).set(credentials.voiceId());
        }
        OpenRouterConfig.SPEECH_PROVIDER.set(speechProvider);
        OpenRouterConfig.SPEECH_PROVIDER.save();
        OpenRouterConfig.PERSONALITY.set(personality.getValue().trim());
        OpenRouterConfig.PERSONALITY.save();
        if (!saved) {
            searchRadius.setTextColor(INVALID);
            setFocused(searchRadius);
            CompanionPreferences.sync();
            return false;
        }
        CompanionPreferences.sync();
        onClose();
        return true;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        int titleWidth = font.width(title);
        int titleX = this.width / 2 - titleWidth / 2;
        // Drawn only where the header leaves it room: a narrow window would otherwise paint it over a button.
        if (titleX >= header.titleFrom() && titleX + titleWidth <= header.titleTo()) {
            graphics.drawCenteredString(font, title, this.width / 2, 18, 0xFFFFFF);
        }
        int fieldWidth = Math.min(380, this.width - 80);
        int left = (this.width - fieldWidth) / 2;
        for (CompanionSettingsLayout.Row row : CompanionSettingsLayout.page(this.width, this.height, this.page)) {
            graphics.drawString(font, row.index() == 3 ? speechKeyLabel() : LABELS[row.index()], left, row.labelY(), 0xFFFFFF);
            if (row.index() == 0)
                graphics.drawString(font, "Дальность поиска (16–" + MAX_RADIUS + ")", left + fieldWidth / 2 + 8, row.labelY(), 0xFFFFFF);
            if (row.index() == 2)
                graphics.drawString(font, "Адрес сервера модели", left + fieldWidth / 2 + 8, row.labelY(), 0xFFFFFF);
            if (row.index() == 4)
                graphics.drawString(font, font.plainSubstrByWidth("Голосовой сервис", fieldWidth / 2 - 8),
                        left + fieldWidth / 2 + 8, row.labelY(), 0xFFFFFF);
        }
        // The note has a line of its own under the fields; a narrow window cuts it instead of painting it off the edge.
        String note = "Ключи скрыты по умолчанию. Нажми «Показать» рядом с полем; данные хранятся локально.";
        graphics.drawCenteredString(font, font.plainSubstrByWidth(note, this.width - 8),
                this.width / 2, CompanionSettingsLayout.noteY(this.height), 0xB8C3D1);
    }

    @Override
    public void onClose() {
        this.minecraft.setScreen(parent);
    }
}
