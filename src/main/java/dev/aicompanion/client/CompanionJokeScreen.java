package dev.aicompanion.client;

import dev.aicompanion.client.settings.CompanionMenuPage;
import net.minecraft.client.gui.components.FittingMultiLineTextWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** File tools live on their own screen so the behavior switch pages stay readable. */
public final class CompanionJokeScreen extends CompanionMenuPage {
    public CompanionJokeScreen(Screen parent) { super(parent, "Свои анекдоты"); }
    private FittingMultiLineTextWidget notes;
    private String lastStatus;

    @Override protected void init() {
        super.init();
        int left = frame.cardsX(), w = (frame.cardsWidth() - 4) / 2, y = frame.cardsTop();
        card(left, y, w, 20, "Открыть файл", "", -1, () -> CompanionAmbientClient.jokeFiles().reload(true));
        card(left + w + 4, y, frame.cardsWidth() - w - 4, 20, "Перезагрузить", "", -1,
                () -> CompanionAmbientClient.jokeFiles().reload(false));
        addBackButton();
        notes = null;
        updateNotes();
    }

    @Override public void tick() {
        CompanionAmbientClient.updateJokeFiles();
        if (!CompanionAmbientClient.jokeFiles().status().equals(lastStatus)) updateNotes();
    }

    private void updateNotes() {
        if (notes != null) removeWidget(notes);
        lastStatus = CompanionAmbientClient.jokeFiles().status();
        String description = "До 150 слов и 1500 знаков. UTF-8. В многострочном формате истории разделяются строкой ---. "
                + "Сохраните файл и нажмите «Перезагрузить»: выходить из мира не нужно. "
                + "Свои истории дополняют встроенные, интервал одинаков для обоих наборов.";
        int y = frame.cardsTop() + 26;
        notes = addRenderableWidget(new FittingMultiLineTextWidget(frame.cardsX(), y, frame.cardsWidth() - 6,
                frame.listBottom() - y, Component.literal(description + "\n\n" + lastStatus), font));
    }

}
