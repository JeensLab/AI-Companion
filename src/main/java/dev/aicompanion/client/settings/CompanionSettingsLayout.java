package dev.aicompanion.client.settings;

/** Scaled Minecraft GUI coordinates shared by the settings hub and its detail screens. */
public record CompanionSettingsLayout(int x, int y, int width, int height) {
    public static final int GAP = 8;
    public static final int SHORTCUT_HEIGHT = 19;
    public static final int OUTER_BUTTON_HEIGHT = 17;

    public static CompanionSettingsLayout fit(int screenWidth, int screenHeight) {
        int width = Math.min(684, screenWidth - 2 * GAP);
        int sky = Math.clamp(screenHeight / 8, 24, 40);
        int height = Math.min(280, screenHeight - sky - 2 * GAP - OUTER_BUTTON_HEIGHT);
        int top = Math.max(sky, (screenHeight - height) / 2 - 5);
        return new CompanionSettingsLayout((screenWidth - width) / 2, top, width, height);
    }
    public CompanionSettingsLayout contentFrame() {
        int headerHeight = 26;
        return new CompanionSettingsLayout(x, y + headerHeight, width, height - headerHeight);
    }

    public int split() { return x + Math.min(width * 32 / 100, width - 210); }
    public float portraitScale() { return Math.min((height - 20) / 2.2F, (split() - x - 8) / 1.25F); }
    public int cardsX() { return split() + GAP; }
    public int cardsWidth() { return x + width - GAP - cardsX(); }
    public int cardsTop() { return y + GAP; }
    public int cardStep() { return (listBottom() - cardsTop() + 4) / 4; }
    public int startCardWidth() { return (cardsWidth() - GAP) / 2; }
    public int startCardHeight() { return footerY() - GAP - cardsTop(); }
    public int backY() { return y + height + GAP; }
    public int footerY() { return y + height - GAP - SHORTCUT_HEIGHT; }
    public int listTop(boolean search) { return cardsTop() + (search ? 24 : 0) - 4; }
    public int listBottom() { return y + height - 6; }
}
