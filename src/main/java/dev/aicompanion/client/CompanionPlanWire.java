package dev.aicompanion.client;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/** Reads a model reply in any of its wire formats (tool calls, DSML invoke, JSON envelope, plain text) into a plan and its words. */
final class CompanionPlanWire {
    /** One invoke of the plan tool: its parameters are read inside its own tags, so another invoke's repeat is not taken for this plan's. */
    private static final Pattern DSML_INVOKE = Pattern.compile("(?s)<\\|DSML\\|invoke\\s+name=\"" + Pattern.quote(CompanionPlanCodec.TOOL_NAME) + "\"[^>]*>(.*?)</\\|DSML\\|invoke>");
    private static final Pattern DSML_STEPS = Pattern.compile("(?s)<\\|DSML\\|parameter\\s+name=\"steps\"[^>]*>(.*?)</\\|DSML\\|parameter>");
    private static final Pattern DSML_REPEAT = Pattern.compile("(?s)<\\|DSML\\|parameter\\s+name=\"repeat\"[^>]*>(.*?)</\\|DSML\\|parameter>");

    private CompanionPlanWire() { }

    /** The steps, the repeat and the reply words of the message, before the plan or the reply is checked. */
    record Extraction(List<PlannedAction> actions, int repeat, String reply) { }

    static Extraction extract(JsonObject message) {
        List<PlannedAction> actions = new ArrayList<>();
        int repeat = 1;
        if (message.has("tool_calls") && message.get("tool_calls").isJsonArray()) {
            for (JsonElement element : message.getAsJsonArray("tool_calls")) {
                JsonObject function = element.getAsJsonObject().getAsJsonObject("function");
                if (!CompanionPlanCodec.TOOL_NAME.equals(function.getAsJsonPrimitive("name").getAsString())) throw CompanionPlanCodec.invalid();
                JsonElement args = function.get("arguments");
                CompanionPlanCodec.DecodedPlan plan = CompanionPlanCodec.parsePlanWithRepeat(args.isJsonPrimitive() ? JsonParser.parseString(args.getAsString()) : args);
                actions.addAll(plan.actions());
                repeat = mergedRepeat(repeat, plan.repeat());
            }
        }
        String raw = textContent(message.get("content"));
        var matcher = DSML_INVOKE.matcher(raw);
        List<PlannedAction> embedded = new ArrayList<>();
        int embeddedRepeat = 1;
        while (matcher.find()) {
            String invoke = matcher.group(1);
            var steps = DSML_STEPS.matcher(invoke);
            if (!steps.find()) continue;
            CompanionPlanCodec.DecodedPlan plan = CompanionPlanCodec.parsePlanWithRepeat(JsonParser.parseString(steps.group(1)));
            embedded.addAll(plan.actions());
            // Two invokes of one answer may not ask for different counts, as two tool calls may not.
            embeddedRepeat = mergedRepeat(embeddedRepeat, plan.repeat());
            embeddedRepeat = mergedRepeat(embeddedRepeat, dsmlRepeat(invoke));
        }
        if (actions.isEmpty()) {
            actions.addAll(embedded);
            if (!embedded.isEmpty()) repeat = mergedRepeat(repeat, embeddedRepeat);
        }
        String reply = raw.replaceAll("(?s)<\\|DSML\\|invoke\\b.*?</\\|DSML\\|invoke>", "")
                .replaceAll("</?\\|DSML\\|[^>]*>", "").trim().replaceFirst("(?i)^assistant\\s*:\\s*", "").trim();
        String json = raw.trim().replaceFirst("^```(?:json)?\\s*", "").replaceFirst("\\s*```$", "");
        if (actions.isEmpty() && json.startsWith("{")) {
            try {
                JsonObject envelope = JsonParser.parseString(json).getAsJsonObject();
                if (envelope.has("steps")) {
                    CompanionPlanCodec.DecodedPlan plan = CompanionPlanCodec.parsePlanWithRepeat(envelope);
                    actions.addAll(plan.actions());
                    repeat = mergedRepeat(repeat, plan.repeat());
                    reply = envelope.has("reply") ? textContent(envelope.get("reply")) : "";
                }
            } catch (RuntimeException exception) { throw CompanionPlanCodec.refusedOrInvalid(exception, "json answer"); }
        }
        return new Extraction(List.copyOf(actions), repeat, reply);
    }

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
