package dev.aicompanion.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import dev.aicompanion.entity.CompanionContainers;
import dev.aicompanion.entity.CompanionTradeOrder;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/** The JSON schema of the queue_companion_plan tool, shared by tool calls and the JSON fallback prompt. */
final class CompanionPlanTool {
    private static final String TOOL_NAME = "queue_companion_plan";
    private static final String TOOL_DESCRIPTION =
            "Проверить память о месте смерти игрока (recall_death), предложить маршрут к месту выбранной смерти (guide_death), "
            + "проверить память о руде или пещере (recall_landmark), провести к находке (guide_landmark) или составить план "
            + "из поддерживаемых действий по просьбе игрока.";
    private static final String COUNT_DESCRIPTION =
            "Количество 1–64; для walk_heading — блоки пути 1–500, без count — до «стоп»; для trade_items, craft_item и give_items — "
            + "штуки, 1–640; для farm_crops 0 — все семена этой культуры из сумки. "
            + "0 — всё: craft_item, give_items, take_items и drop_items с предметом.";
    private static final String ITEM_DESCRIPTION =
            "Для предметов — полный minecraft ID, например minecraft:oak_planks. Для recall_landmark и guide_landmark — вид "
            + "находки (например iron, ore, cave) или last для обсуждаемого места. Для pursue_goal — gear_up, prepare_nether, "
            + "defeat_ender_dragon или find_diamonds.";
    private static final String LOCATION_DESCRIPTION =
            "Место установки/хранения. Для просьбы внутри дома обязательно inside_house. Снаружи вместо внутри ставить запрещено.";
    private static final String STEPS_DESCRIPTION =
            "Порядок действий компаньона; максимум 12 шагов. Сколько раз пройти весь маршрут, задаёт поле repeat, а не новые шаги.";
    private static final String REPEAT_DESCRIPTION =
            "Сколько раз пройти весь маршрут по меткам, 1–100; только когда все шаги — go_to_place или remember_place "
            + "(он выполняется один раз). Шагов по-прежнему не больше 12.";

    private CompanionPlanTool() { }

    static JsonObject planTool() {
        JsonObject function = new JsonObject();
        function.addProperty("name", TOOL_NAME);
        function.addProperty("description", TOOL_DESCRIPTION);
        function.add("parameters", parameters());
        JsonObject tool = new JsonObject();
        tool.addProperty("type", "function");
        tool.add("function", function);
        return tool;
    }

    private static JsonObject parameters() {
        JsonObject properties = new JsonObject();
        properties.add("steps", steps());
        properties.add("repeat", repeat());
        JsonObject parameters = new JsonObject();
        parameters.addProperty("type", "object");
        parameters.add("properties", properties);
        JsonArray required = new JsonArray();
        required.add("steps");
        parameters.add("required", required);
        parameters.addProperty("additionalProperties", false);
        return parameters;
    }

    private static JsonObject steps() {
        JsonObject steps = new JsonObject();
        steps.addProperty("type", "array");
        steps.addProperty("description", STEPS_DESCRIPTION);
        steps.addProperty("maxItems", CompanionPlanCodec.MAX_STEPS);
        steps.add("items", step());
        return steps;
    }

    private static JsonObject step() {
        JsonObject step = new JsonObject();
        step.addProperty("type", "object");
        step.add("properties", stepProperties());
        JsonArray required = new JsonArray();
        required.add("action");
        step.add("required", required);
        step.addProperty("additionalProperties", false);
        return step;
    }

    private static JsonObject stepProperties() {
        JsonObject properties = new JsonObject();
        // Set.of has another order in every launch, and the schema stands before the prompt: unsorted, the provider's cache of the whole beginning missed after each start of the game.
        List<String> actions = CompanionPlanCodec.ACTIONS.stream().sorted().toList();
        properties.add("action", enumField(actions));
        JsonObject count = integerField(0, Math.max(CompanionPlanCodec.MAX_CRAFT, CompanionTradeOrder.MAX_COUNT));
        count.addProperty("description", COUNT_DESCRIPTION);
        properties.add("count", count);
        JsonObject item = stringField();
        item.addProperty("description", ITEM_DESCRIPTION);
        properties.add("item", item);
        properties.add("slot", enumField(slotNames()));
        JsonObject location = enumField(CompanionPlanCodec.LOCATIONS);
        location.addProperty("description", LOCATION_DESCRIPTION);
        properties.add("location", location);
        // trade_items only: the enchantment and level of a book, what to pay with, whom, and the player's word for a fresh villager.
        for (String field : CompanionTradeOrder.TEXT_FIELDS) properties.add(field, stringField());
        properties.add("level", integerField(1, CompanionTradeOrder.MAX_LEVEL));
        properties.add("consent", booleanField());
        // break_block only: «…и отдай мне».
        properties.add("give", booleanField());
        properties.add("seconds", integerField(1, CompanionPlanCodec.MAX_WAIT_SECONDS));
        return properties;
    }

    /** Equipment slots first, then the container cells and «any», in the order the schema has always offered them. */
    private static List<String> slotNames() {
        List<String> names = new ArrayList<>(CompanionPlanCodec.EQUIPMENT_SLOTS);
        names.addAll(CompanionContainers.CELL_NAMES);
        names.add(CompanionContainers.ANY);
        return List.copyOf(names);
    }

    private static JsonObject repeat() {
        JsonObject repeat = integerField(1, CompanionPlanCodec.MAX_REPEAT);
        repeat.addProperty("description", REPEAT_DESCRIPTION);
        return repeat;
    }

    private static JsonObject stringField() {
        JsonObject field = new JsonObject();
        field.addProperty("type", "string");
        return field;
    }

    private static JsonObject enumField(Collection<String> values) {
        JsonObject field = stringField();
        JsonArray names = new JsonArray();
        values.forEach(names::add);
        field.add("enum", names);
        return field;
    }

    private static JsonObject integerField(int minimum, int maximum) {
        JsonObject field = new JsonObject();
        field.addProperty("type", "integer");
        field.addProperty("minimum", minimum);
        field.addProperty("maximum", maximum);
        return field;
    }

    private static JsonObject booleanField() {
        JsonObject field = new JsonObject();
        field.addProperty("type", "boolean");
        return field;
    }
}
