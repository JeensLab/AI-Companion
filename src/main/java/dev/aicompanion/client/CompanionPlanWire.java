package dev.aicompanion.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/** Reads a model reply in any of its wire formats (tool calls, DSML invoke, JSON envelope, plain text) into a plan and its words. */
final class CompanionPlanWire {
    /** The DSML markup that wraps a fallback tool call; the rest of each pattern reads one invoke or parameter. */
    private static final String DSML_TAG = "\\|DSML\\|";
    /** One invoke of the plan tool: its parameters are read inside its own tags, so another invoke's repeat is not taken for this plan's. */
    private static final Pattern DSML_INVOKE = Pattern.compile("(?s)<" + DSML_TAG + "invoke\\s+name=\\\"" + Pattern.quote(CompanionPlanCodec.TOOL_NAME) + "\\\"[^>]*>(.*?)</" + DSML_TAG + "invoke>");
    private static final Pattern DSML_STEPS = Pattern.compile("(?s)<" + DSML_TAG + "parameter\\s+name=\\\"steps\\\"[^>]*>(.*?)</" + DSML_TAG + "parameter>");
    private static final Pattern DSML_REPEAT = Pattern.compile("(?s)<" + DSML_TAG + "parameter\\s+name=\\\"repeat\\\"[^>]*>(.*?)</" + DSML_TAG + "parameter>");

    private CompanionPlanWire() { }

    /** The steps, the repeat and the reply words of the message, before the plan or the reply is checked. */
    record Extraction(List<PlannedAction> actions, int repeat, String reply) { }

    static Extraction extract(JsonObject message) {
        List<PlannedAction> actions = new ArrayList<>();
        int repeat = 1;

        if (message.has("tool_calls") && message.get("tool_calls").isJsonArray()) {
            Planned calls = toolPlans(message.getAsJsonArray("tool_calls"));
            actions.addAll(calls.actions());
            repeat = mergedRepeat(repeat, calls.repeat());
        }

        String raw = textContent(message.get("content"));
        Planned embedded = embeddedPlans(raw);
        if (actions.isEmpty()) {
            actions.addAll(embedded.actions());
            if (!embedded.actions().isEmpty()) repeat = mergedRepeat(repeat, embedded.repeat());
        }

        String reply = plainReply(raw);
        if (actions.isEmpty()) {
            Extraction envelope = jsonEnvelope(raw, repeat);
            if (envelope != null) return envelope;
        }

        return new Extraction(List.copyOf(actions), repeat, reply);
    }

    /** One or more plan tool calls of the answer and their merged repeat. */
    private static Planned toolPlans(JsonArray calls) {
        List<PlannedAction> actions = new ArrayList<>();
        int repeat = 1;
        for (JsonElement element : calls) {
            JsonObject function = element.getAsJsonObject().getAsJsonObject("function");
            if (!CompanionPlanCodec.TOOL_NAME.equals(function.getAsJsonPrimitive("name").getAsString())) throw CompanionPlanCodec.invalid();
            JsonElement args = function.get("arguments");
            CompanionPlanCodec.DecodedPlan plan = CompanionPlanCodec.parsePlanWithRepeat(args.isJsonPrimitive() ? JsonParser.parseString(args.getAsString()) : args);
            actions.addAll(plan.actions());
            repeat = mergedRepeat(repeat, plan.repeat());
        }
        return new Planned(List.copyOf(actions), repeat);
    }

    /** The plans embedded as DSML invoke parameters in the reply text, with their merged repeat. */
    private static Planned embeddedPlans(String raw) {
        var matcher = DSML_INVOKE.matcher(raw);
        List<PlannedAction> actions = new ArrayList<>();
        int repeat = 1;
        while (matcher.find()) {
            String invoke = matcher.group(1);
            var steps = DSML_STEPS.matcher(invoke);
            if (!steps.find()) continue;
            CompanionPlanCodec.DecodedPlan plan = CompanionPlanCodec.parsePlanWithRepeat(JsonParser.parseString(steps.group(1)));
            actions.addAll(plan.actions());
            // Two invokes of one answer may not ask for different counts, as two tool calls may not.
            repeat = mergedRepeat(repeat, plan.repeat());
            repeat = mergedRepeat(repeat, dsmlRepeat(invoke));
        }
        return new Planned(List.copyOf(actions), repeat);
    }

    /** The reply words with the DSML markup and a leading assistant label stripped. */
    private static String plainReply(String raw) {
        return raw.replaceAll("(?s)<" + DSML_TAG + "invoke\\b.*?</" + DSML_TAG + "invoke>", "")
                .replaceAll("</?" + DSML_TAG + "[^>]*>", "").trim().replaceFirst("(?i)^assistant\\s*:\\s*", "").trim();
    }

    /** A JSON envelope reply, or null when the text is no envelope with steps. */
    private static Extraction jsonEnvelope(String raw, int repeat) {
        String json = raw.trim().replaceFirst("^```(?:json)?\\s*", "").replaceFirst("\\s*```$", "");
        if (!json.startsWith("{")) return null;
        try {
            JsonObject envelope = JsonParser.parseString(json).getAsJsonObject();
            if (!envelope.has("steps")) return null;
            CompanionPlanCodec.DecodedPlan plan = CompanionPlanCodec.parsePlanWithRepeat(envelope);
            return new Extraction(plan.actions(), mergedRepeat(repeat, plan.repeat()),
                    envelope.has("reply") ? textContent(envelope.get("reply")) : "");
        } catch (RuntimeException exception) { throw CompanionPlanCodec.refusedOrInvalid(exception, "json answer"); }
    }

    /** The actions and repeat read from one wire format. */
    private record Planned(List<PlannedAction> actions, int repeat) { }

    /** A repeat covers the whole answer: two plans of one message may not ask for different counts. */
    private static int mergedRepeat(int current, int declared) {
        if (declared == 1) return current;
        if (current != 1 && current != declared) throw CompanionPlanCodec.invalid();
        return declared;
    }

    /** The repeat named beside the steps inside one invoke, or 1 when it names none. */
    private static int dsmlRepeat(String invoke) {
        var matcher = DSML_REPEAT.matcher(invoke);
        return matcher.find() ? CompanionPlanCodec.repeatValue(JsonParser.parseString(matcher.group(1).trim())) : 1;
    }

    private static String textContent(JsonElement content) {
        if (content == null || content.isJsonNull()) return "";
        if (content.isJsonPrimitive()) return content.getAsString().trim();
        StringBuilder result = new StringBuilder();
        if (content.isJsonArray()) for (JsonElement part : content.getAsJsonArray()) {
            if (part.isJsonObject() && part.getAsJsonObject().has("text")) result.append(part.getAsJsonObject().get("text").getAsString()).append('\n');
        }
        return result.toString().trim();
    }
}
