package dev.aicompanion.client;

/**
 * The geometry of the behaviour screen's switch rows. Kept out of the screen so that a GameTest can check it without a
 * client: the rows stand one under another, closer together when they would reach the note under them, and go on pages
 * when they do not all fit — every switch must stay reachable on a small GUI (854×480 is 427×240 at GUI scale 2).
 * The first row opens the model settings and the last row opens the pet settings.
 */
public final class CompanionSwitchLayout {
    public static final int ROW_WIDTH = 300, ROW_HEIGHT = 20, ROW_STEP = 30, HIGHEST_ROW = 64, NOTE_FROM_BOTTOM = 64, PAGED_STEP = 24;
    /** The first row of «Поведение»: the model entry, which opens its own screen. The screen counts its own rows (fitRows). */
    public static final int MODEL_ENTRY_ROW = 0;
    /** The rows the behaviour screen adds: the model entry first, then the gameplay switches and the entries that open other screens. */
    public static final int MODEL_ENTRY_ROW = 0, BEHAVIOUR_ROWS = 40;
    /** The label of that first row: it opens the model screen, and the screen is not loaded where a GameTest runs. */
    public static final String MODEL_ENTRY_LABEL = "Модель и ответы…";
    /**
     * The search distance's own range («Дальность поиска»): the setting is typed into its field on the settings screen, not
     * turned by a row — a number between these two is the horizon he searches, and the field refuses anything else (NUMIN, #105).
     */
    public static final int SEARCH_RADIUS_MIN = 16, SEARCH_RADIUS_MAX = dev.aicompanion.entity.CompanionEntity.MAX_SEARCH_RADIUS;
    /** The pickup radius the row beside it turns through: every step of the setting's 4..32, so 32 is reached (the old step of eight skipped 8 and 16 and never came to 32). */
    public static final int PICK_UP_RADIUS_MIN = 4, PICK_UP_RADIUS_MAX = 32, PICK_UP_RADIUS_STEP = 4;

    private CompanionSwitchLayout() { }

    /** The next pickup radius a press of that row shows: the whole range, 32 included, then round to 4. */
    public static int nextPickUpRadius(int current) {
        int next = current + PICK_UP_RADIUS_STEP;
        return next > PICK_UP_RADIUS_MAX ? PICK_UP_RADIUS_MIN : next;
    }

    /**
     * The number typed into «Дальность поиска», or -1 when the text is no whole number in the setting's own 16..128: digits
     * only, nothing typed at all and a number out of the range are refused, and the field says so instead of saving it.
     */
    public static int typedSearchRadius(String text) {
        if (text == null) return -1;
        String digits = text.trim();
        if (digits.isEmpty() || digits.length() > 3) return -1;
        for (int index = 0; index < digits.length(); index++) if (!Character.isDigit(digits.charAt(index))) return -1;
        int value = Integer.parseInt(digits);
        return value >= SEARCH_RADIUS_MIN && value <= SEARCH_RADIUS_MAX ? value : -1;
    }

    /** The y the rows would start at by the screen's own centring; never above the title and the top of the screen. */
    public static int top(int height) { return Math.max(HIGHEST_ROW, height / 2 - 90); }

    /** The lowest y a row may end at: above the note and the buttons under it. */
    public static int bottom(int height) { return height - NOTE_FROM_BOTTOM - 4; }

    /** How many rows fit on one page; at least one, so no row is lost on a very small GUI. */
    public static int perPage(int height) {
        return Math.max(1, (bottom(height) - HIGHEST_ROW - ROW_HEIGHT) / PAGED_STEP + 1);
    }

    /** The pages needed for {@code rows} rows. */
    public static int pages(int rows, int height) {
        int perPage = perPage(height);
        return Math.max(1, (rows + perPage - 1) / perPage);
    }

    /** The index of the first row of a page; a page past the last wraps to the first. */
    public static int firstRow(int rows, int height, int page) { return (page % pages(rows, height)) * perPage(height); }

    /** How many rows a page holds; the last page may hold fewer. */
    public static int rowsOnPage(int rows, int height, int page) { return Math.min(perPage(height), rows - firstRow(rows, height, page)); }

    /** The distance between rows on a page of {@code onPage} rows. */
    public static int step(int height, int onPage) {
        int gaps = Math.max(1, onPage - 1);
        return Math.max(ROW_HEIGHT, Math.min(ROW_STEP, (bottom(height) - HIGHEST_ROW - ROW_HEIGHT) / gaps));
    }

    /** The y of the first row of a page, clamped so that the last row stays above {@link #bottom(int)}. */
    public static int firstY(int top, int height, int onPage) {
        int gaps = Math.max(1, onPage - 1);
        return Math.max(HIGHEST_ROW, Math.min(top, bottom(height) - ROW_HEIGHT - step(height, onPage) * gaps));
    }
}
