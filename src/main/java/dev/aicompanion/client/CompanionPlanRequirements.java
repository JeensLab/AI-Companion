package dev.aicompanion.client;

import dev.aicompanion.entity.CompanionContainers;
import dev.aicompanion.entity.CompanionCourse;
import dev.aicompanion.entity.CompanionPet;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** Preserve explicit placement constraints even when a provider omits fields or whole conjuncts.
 * Only a positive placement imperative enables supplementation; questions and negations never do. */
public final class CompanionPlanRequirements {
    private static final Pattern CAT_WORD = Pattern.compile("(?U)\\b(?:кот(?:а|у|ом|е|ы|ов)?|ката|котик\\p{L}*|котен\\p{L}*|котят\\p{L}*|кошк\\p{L}*|кошеч\\p{L}*)\\b");
    private static final Pattern DOG_WORD = Pattern.compile("(?U)\\b(?:пес|пс[аеуы]|псом|собак\\p{L}*|собач\\p{L}*|волк\\p{L}*|волч\\p{L}*|щен\\p{L}*)\\b");
    private static final Pattern PARROT_WORD = Pattern.compile("(?U)\\b(?:попуга[йяюе]\\p{L}*|птичк[ауи]|птиц[ау])\\b");
    private static final Pattern LOOK_FOR_PET = Pattern.compile("(?U)\\b(?:искать|поискать|поищем|ищем|найдем|найти|найди|завести|приручить|приручи)\\b");
    private static final Pattern JOINT_SEARCH = Pattern.compile("(?U)\\b(?:пойдем|пошли|идем|погнали|сходим|поищем|давай(?:те)?(?:-ка)? (?:искать|поискать))\\b");
    static final String UNCERTAIN = "(?sU).*\\b(не|почему|зачем|где|как|нельзя|или|либо)\\b.*";
    private CompanionPlanRequirements() { }

    public static CompanionReply apply(String request, CompanionReply decoded) {
        CompanionReply reply = forPlayer(asAsked(request, CompanionWorkCommands.grindAsSaid(request, decoded)));
        // A repeated route may also contain one-time steps added here, such as placing a chest.
        CompanionPlanCodec.requireValidSteps(reply.actions());
        return goOnBeside(request, reply);
    }

    /**
     * Add the player's resume in the requested order. Validate the combined plan before any step can replace parked work.
     */
    private static CompanionReply goOnBeside(String request, CompanionReply reply) {
        PlannedAction resume = CompanionLocalCommands.resumeBeside(request);
        // A side act is done beside whatever runs and replaces nothing: behind a resume it would wait in line.
        if (resume == null || reply.actions().stream().allMatch(step -> "drop_items".equals(step.type())
                || "eat_food".equals(step.type()) || "drink_potion".equals(step.type()))) return reply;
        List<PlannedAction> steps = new ArrayList<>(reply.actions());
        // Nothing may follow the walk into a portal.
        if (CompanionLocalCommands.resumeSaidLast(request) && !"enter_portal".equals(steps.getLast().type())) steps.add(resume);
        else steps.addFirst(resume);
        try { CompanionPlanCodec.requireValidSteps(steps); }
        catch (IllegalStateException incompatible) {
            return new CompanionReply("Не могу совместить эти поручения. Попроси меня продолжить отдельно.", List.of());
        }
        return new CompanionReply(reply.text(), List.copyOf(steps), reply.repeat());
    }

    /**
     * «Сделай мне ещё одну кирку» right after his own: a hand-over of a single thing the plan crafts, the model's or the one added below, is of the
     * new one, as in a craft by name (PlannedAction.FOR_PLAYER). Without it the craft was refused as a repeat and his only one given away.
     * Not of things that stack: they are never refused, and a later step of the plan may use the new ones up.
     */
    private static CompanionReply forPlayer(CompanionReply reply) {
        List<PlannedAction> steps = new ArrayList<>(reply.actions());
        for (int at = 0; at < steps.size(); at++) {
            PlannedAction give = steps.get(at);
            if (!give.type().equals("give_items") || give.count() < 1 || !single(give.item())) continue;
            int before = crafted(steps.subList(0, at), give.item());
            // «Отдай свою кирку и сделай себе новую»: what is crafted after the hand-over is his.
            if (before >= give.count() && before == crafted(steps, give.item()))
                steps.set(at, new PlannedAction(give.type(), give.seconds(), give.count(), give.item(), PlannedAction.FOR_PLAYER, give.location()));
        }
        return steps.equals(reply.actions()) ? reply : new CompanionReply(reply.text(), List.copyOf(steps), reply.repeat());
    }

    private static int crafted(List<PlannedAction> steps, String item) {
        return steps.stream().filter(step -> step.type().equals("craft_item") && step.item().equals(item)).mapToInt(PlannedAction::count).sum();
    }

    static boolean single(String item) {
        var id = net.minecraft.resources.ResourceLocation.tryParse(item);
        return id != null && net.minecraft.core.registries.BuiltInRegistries.ITEM.getOptional(id).filter(thing -> thing.getDefaultMaxStackSize() == 1).isPresent();
    }

    private static CompanionReply asAsked(String request, CompanionReply decoded) {
        // A long goal is the whole plan: the wording of the request adds no step beside it.
        if (decoded.actions().stream().anyMatch(step -> step.type().equals("pursue_goal"))) return decoded;
        String text = request.toLowerCase(Locale.ROOT).replace('ё', 'е');
        // A model must not reopen an old death conversation on an unrelated turn. Short choices are handled locally.
        if (decoded.actions().stream().anyMatch(step -> CompanionDeathCommands.ACTIONS.contains(step.type()))
                && !CompanionDeathCommands.mentionsDeath(text))
            return new CompanionReply("Не уловил, о чём ты. Скажи ещё раз.", List.of());
        decoded = protectPetTrip(text, decoded);
        decoded = recipientsAndScope(text, decoded);
        decoded = smeltEverything(text, decoded);
        decoded = harvestEverything(text, decoded);
        decoded = bareMetals(text, decoded);
        var whole = CompanionWholeStockOrder.apply(text, decoded);
        // A question about the amount is the whole answer: no later rule adds a step beside it.
        if (whole.actions().isEmpty() && !decoded.actions().isEmpty()) return whole;
        decoded = whole;
        decoded = smeltAfterOre(text, decoded);
        decoded = cookAfterHunt(text, decoded);
        var unbanned = CompanionWorkCommands.SMELT.ban(text, decoded, "smelt_items");
        // A ban that left nothing is the whole answer: no later rule adds a step.
        if (unbanned.actions().isEmpty() && !decoded.actions().isEmpty()) return unbanned;
        decoded = unbanned;
        unbanned = CompanionWorkCommands.ORE.ban(text, decoded, "mine_ore");
        if (unbanned.actions().isEmpty() && !decoded.actions().isEmpty()) return unbanned;
        decoded = unbanned;
        decoded = spokenQuantity(text, decoded);
        decoded = freshVillagerConsent(text, decoded);
        var marked = CompanionContainerCommands.storeAtMarker(text, decoded);
        if (marked != decoded && marked.actions().isEmpty()) return marked;
        decoded = marked;
        if (text.matches(UNCERTAIN)) return decoded;
        if (!text.matches("(?sU).*\\b(поставь|размести|установи)\\b.*")
                && !(text.matches("(?sU).*\\b(можешь|пожалуйста|прошу|нужно|надо|давай)\\b.*")
                && text.matches("(?sU).*\\b(поставить|разместить|установить)\\b.*")))
            return decoded;
        boolean inside = text.matches("(?sU).*(внутри.{0,20}дом|в\\s+(нашем\\s+|этом\\s+)?доме).*" );
        if (inside && text.contains("снаружи")) return decoded;
        String location = inside ? "inside_house" : "near_player";
        List<PlannedAction> result = new ArrayList<>();
        for (PlannedAction step : decoded.actions()) {
            if (inside && List.of("place_block", "store_items", "take_items").contains(step.type()) && !CompanionContainers.NAMEABLE.contains(step.location())
                    && !step.location().startsWith(CompanionContainers.MARKER))
                step = new PlannedAction(step.type(), step.seconds(), step.count(), step.item(), step.slot(), location);
            result.add(step);
        }
        String objects = placementObjects(text);
        for (String[] block : new String[][]{{"сундук", "minecraft:chest"}, {"печ", "minecraft:furnace"}, {"верстак", "minecraft:crafting_table"}}) {
            if (objects.contains(block[0]) && result.stream().noneMatch(step -> step.type().equals("place_block") && step.item().equals(block[1]))) {
                int beforeStorage = 0, end = endOf(result);
                while (beforeStorage < end && !result.get(beforeStorage).type().equals("store_items")) beforeStorage++;
                result.add(beforeStorage, new PlannedAction("place_block", 0, 1, block[1], "auto", location));
            }
        }
        if (text.matches("(?sU).*\\b(сложи|сложить|убери|убрать)\\b.*(вещ|предмет|ресурс).*")) {
            // What the model named to store stands: the wording speaks only for a step that names nothing, or for no step at all.
            String filter = text.matches("(?sU).*\\b(все|свои)\\s+(\\p{L}+\\s+)?(вещ|предмет).*") && !text.matches("(?sU).*(кроме|остальн).*") ? "all" : "resources";
            result.replaceAll(step -> step.type().equals("store_items") && step.item().isEmpty() && !CompanionContainers.NAMEABLE.contains(step.location())
                    && !step.location().startsWith(CompanionContainers.MARKER)
                    ? new PlannedAction(step.type(), step.seconds(), step.count(), filter, step.slot(), step.location()) : step);
            if (result.stream().noneMatch(step -> step.type().equals("store_items")))
                result.add(endOf(result), new PlannedAction("store_items", 0, 1, filter, "auto", location));
        }
        if (result.size() > CompanionPlanCodec.MAX_STEPS) throw new IllegalStateException("Просьба содержит слишком много шагов. Раздели ее на части.");
        // A repeat the model asked for survives the rewritten wording: the same count, spoken with the new steps.
        if (result.equals(decoded.actions())) return decoded;
        return result.isEmpty() ? decoded : new CompanionReply(CompanionDialogue.acknowledge(result, decoded.repeat()), List.copyOf(result), decoded.repeat());
    }

    private static final java.util.Map<String, java.util.regex.Pattern> BARE_METALS = java.util.Map.of(
            "minecraft:iron_ingot", java.util.regex.Pattern.compile("(?U)\\bжелез(?:о|а|у|ом)\\b"),
            "minecraft:gold_ingot", java.util.regex.Pattern.compile("(?U)\\bзолот(?:о|а|у|ом)\\b"),
            "minecraft:copper_ingot", java.util.regex.Pattern.compile("(?U)\\bмед(?:ь|и|ью)\\b"));
    /** Roots that say what to take or where from («слитки», «без сырого», «руду не бери», «плавленое», «из печи»). */
    private static final java.util.regex.Pattern KIND_SAID = java.util.regex.Pattern.compile("слит|сыр|руд|плав|готов|печ|коптил");

    /**
     * «Возьми железо»: said bare, its raw one may stand in for the ingot. Only in a plan of takes alone, so nothing spends
     * what came instead, only for a thing taken in one step, and never out of a furnace. In doubt nothing is marked.
     */
    private static CompanionReply bareMetals(String text, CompanionReply decoded) {
        if (KIND_SAID.matcher(text).find() || !decoded.actions().stream().allMatch(step -> "take_items".equals(step.type()))) return decoded;
        var steps = decoded.actions().stream().map(step -> "auto".equals(step.slot()) && BARE_METALS.containsKey(step.item())
                && !step.location().endsWith("furnace") && !step.location().endsWith("smoker")
                && decoded.actions().stream().filter(other -> other.item().equals(step.item())).count() == 1
                && BARE_METALS.get(step.item()).matcher(text).find()
                ? new PlannedAction(step.type(), step.seconds(), step.count(), step.item(), PlannedAction.RAW_TOO, step.location()) : step).toList();
        return steps.equals(decoded.actions()) ? decoded : new CompanionReply(decoded.text(), steps, decoded.repeat());
    }

    /** Where a step the wording adds goes: at the end, but before the walk into a portal, which any later order would stop. */
    private static int endOf(List<PlannedAction> steps) {
        return !steps.isEmpty() && "enter_portal".equals(steps.getLast().type()) ? steps.size() - 1 : steps.size();
    }

    private static CompanionReply protectPetTrip(String text, CompanionReply decoded) {
        var steps = decoded.actions();
        var tame = steps.stream().filter(step -> CompanionPet.forTamingAction(step.type()) != null).findFirst().orElse(null);
        CompanionPet kind;
        if (tame != null) kind = CompanionPet.forTamingAction(tame.type());
        else if (CAT_WORD.matcher(text).find()) kind = CompanionPet.CAT;
        else if (DOG_WORD.matcher(text).find()) kind = CompanionPet.DOG;
        else if (PARROT_WORD.matcher(text).find() && LOOK_FOR_PET.matcher(text).find()) kind = CompanionPet.PARROT;
        else return decoded;
        var walk = steps.stream().filter(step -> step.type().equals("walk_heading")).findFirst().orElse(null);
        if (walk == null && (tame == null || CompanionCourse.petSearchCourse(tame.item(), kind) != null || !JOINT_SEARCH.matcher(text).find()))
            return decoded;

        // A model-selected compass heading is an offer. Only the server's pending question can turn it into a walk.
        String proposal = kind.habitat;
        if (walk != null) {
            String withHeading = proposal + ":" + walk.item().split(":", 2)[0];
            if (CompanionCourse.petSearchCourse(withHeading, kind) != null) proposal = withHeading;
        }
        String petAction = "tame_" + kind.id;
        var result = new ArrayList<PlannedAction>();
        boolean placed = false;
        for (var step : steps) {
            if (step.type().equals("walk_heading") || step.type().equals(petAction)) {
                if (!placed) result.add(new PlannedAction(petAction, 0, 1, proposal));
                placed = true;
            } else result.add(step);
        }
        return new CompanionReply(CompanionDialogue.acknowledge(result), List.copyOf(result));
    }

    private static final String TOOL = ".*_(pickaxe|axe|shovel|sword|hoe|helmet|chestplate|leggings|boots)";

    /**
     * Game log 22.10: «сделай себе и мне каменное оружие и инструменты» became one set for Oleg plus an unasked
     * 64-stone dig and a chest. A plain "make" request keeps only what was asked; "for both of us" makes two and
     * hands one over; "for me" hands the made tool over. Crafting already gathers its own stone and wood.
     */
    static CompanionReply recipientsAndScope(String text, CompanionReply decoded) {
        // A reproach such as «почему ты не сделал себе и мне инструменты?» is still the same request (game log 22.10);
        // only an explicit "don't" or an either/or choice leaves the model's plan alone.
        if (decoded.actions().isEmpty() || text.matches("(?sU).*\\b(не делай|не надо|не нужно|не крафти|нельзя|или|либо)\\b.*")) return decoded;
        boolean make = text.matches("(?sU).*(сдела|скрафт|созда|изготов|смастер).*")
                && decoded.actions().stream().anyMatch(step -> step.type().equals("craft_item"));
        if (!make) return decoded;
        boolean gatherAsked = text.matches("(?sU).*(добуд|добыт|добыв|накопа|наруб|руби|набер|спили|наколи|нарой|собер|собрат|выкопа|копа|натаска|принес).*")
                || text.matches("(?sU).*\\d+\\s*(камн|бревен|бревн|блок|дерев|земл|песк|грави|кремн).*");
        boolean storeAsked = text.matches("(?sU).*(сундук|сложи|сложить|убери|положи).*");
        boolean both = text.matches("(?sU).*(себе и мне|мне и себе|нам обоим|нам двоим|для нас обоих|и мне и себе|и себе и мне).*");
        boolean forMe = !both && !text.contains("себе") && text.matches("(?sU).*\\b(мне|для меня)\\b.*");
        List<PlannedAction> result = new ArrayList<>();
        List<String> handed = new ArrayList<>();
        for (PlannedAction step : decoded.actions()) {
            if (!gatherAsked && step.type().startsWith("gather_")) continue;
            if (!storeAsked && (step.type().equals("store_items") || step.type().equals("place_block") && step.item().equals("minecraft:chest"))) continue;
            if (step.type().equals("craft_item") && step.item().matches(TOOL) && step.count() == 1 && (both || forMe)) {
                if (both) step = new PlannedAction(step.type(), step.seconds(), 2, step.item(), step.slot(), step.location());
                if (!handed.contains(step.item())) handed.add(step.item());
            }
            result.add(step);
        }
        for (String item : handed) {
            int made = java.util.stream.IntStream.range(0, result.size()).filter(at -> result.get(at).type().equals("craft_item") && result.get(at).item().equals(item)).max().orElse(-1);
            // «Сделай мне меч и отдай всё»: the sword goes with the whole bag given after it, not by a step of its own that finds nothing left.
            if (result.stream().noneMatch(step -> step.type().equals("give_items") && (step.item().equals(item) || "all".equals(step.item()) && result.indexOf(step) > made)))
                result.add(endOf(result), new PlannedAction("give_items", 0, 1, item, "auto", "near_player"));
        }
        if (result.equals(decoded.actions())) return decoded;
        if (result.size() > CompanionPlanCodec.MAX_STEPS) throw new IllegalStateException("Просьба содержит слишком много шагов. Раздели ее на части.");
        return result.isEmpty() ? decoded : new CompanionReply(CompanionDialogue.acknowledge(result, decoded.repeat()), List.copyOf(result), decoded.repeat());
    }

    static final String NUMBER = "(?sU).*(\\d|\\b(одну|один|одного|одна|пару|пара|два|две|три|четыре|пять|шесть|семь|восемь|девять|десять"
            + "|несколько|половину|кусок|штук[уи]?)\\b).*";

    /**
     * Game log 22.10: «переплавь железо» with 64 raw iron in the bag smelt one piece, the model put count=1.
     * Like a friend, a request without a number («переплавь железо», «всё железо») smelts all of that raw material he carries.
     */
    static CompanionReply smeltEverything(String text, CompanionReply decoded) {
        // Any number in the request («5 железа», «и сложи 10 камня») leaves the model's counts alone.
        if (decoded.actions().stream().noneMatch(step -> step.type().equals("smelt_items")) || text.matches(NUMBER)) return decoded;
        List<PlannedAction> result = decoded.actions().stream().map(step -> step.type().equals("smelt_items") && step.count() != PlannedAction.ALL_CARRIED
                ? new PlannedAction(step.type(), step.seconds(), PlannedAction.ALL_CARRIED, step.item(), step.slot(), step.location()) : step).toList();
        return result.equals(decoded.actions()) ? decoded : new CompanionReply(decoded.text(), result, decoded.repeat());
    }

    /** «Собери урожай», «удобри огород» name no number: everything round him, not the single crop a model's default count=1 would take. */
    static CompanionReply harvestEverything(String text, CompanionReply decoded) {
        if (decoded.actions().stream().noneMatch(CompanionPlanRequirements::wholeField) || text.matches(NUMBER)) return decoded;
        int all = dev.aicompanion.entity.CompanionCrops.MAX_HARVEST;
        List<PlannedAction> result = decoded.actions().stream().map(step -> wholeField(step) && step.count() != all
                ? new PlannedAction(step.type(), step.seconds(), all, step.item(), step.slot(), step.location()) : step).toList();
        return result.equals(decoded.actions()) ? decoded : new CompanionReply(decoded.text(), result, decoded.repeat());
    }

    private static boolean wholeField(PlannedAction step) {
        return step.type().equals("harvest_crops") || step.type().equals("use_bone_meal") && !"sapling".equals(step.item());
    }

    /**
     * Game log 22.10: «Добудь нам больше железа и пойди его переплавь в печке» became one mine_ore step, the smelting was lost.
     * Asked to smelt and given ore to dig but no furnace step: smelt all of that raw ore after digging it.
     */
    static CompanionReply smeltAfterOre(String text, CompanionReply decoded) {
        if (!text.matches("(?sU).*(переплав|расплав|переплави|в печ|пережги).*") || text.matches("(?sU).*\\b(не\\s+(переплавляй|плавь|надо)|почему|зачем)\\b.*")
                || decoded.actions().stream().anyMatch(step -> step.type().equals("smelt_items"))) return decoded;
        int last = -1;
        for (int i = 0; i < decoded.actions().size(); i++) if (decoded.actions().get(i).type().equals("mine_ore")) last = i;
        if (last < 0) return decoded;
        var kind = dev.aicompanion.entity.CompanionOre.Kind.of(decoded.actions().get(last).item());
        String raw = kind == null ? null : switch (kind) {
            case IRON -> "minecraft:raw_iron";
            case GOLD -> "minecraft:raw_gold";
            case COPPER -> "minecraft:raw_copper";
            case COAL, LAPIS, REDSTONE, DIAMOND, EMERALD, QUARTZ -> null;
        };
        if (raw == null || decoded.actions().size() >= CompanionPlanCodec.MAX_STEPS) return decoded;
        List<PlannedAction> result = new ArrayList<>(decoded.actions());
        result.add(last + 1, new PlannedAction("smelt_items", 0, PlannedAction.ALL_CARRIED, raw));
        return new CompanionReply(decoded.text(), List.copyOf(result), decoded.repeat());
    }

    /**
     * «Добудь мяса и пожарь» (the player 22.10): the meat of the hunt goes into the furnace even when the model forgot that step.
     * A named kind cooks its meat; «any» cooks the raw meat he carries most of.
     */
    static CompanionReply cookAfterHunt(String text, CompanionReply decoded) {
        if (!text.matches("(?sU).*(пожар|зажар|жарь|жарен|поджар|приготов|запеки|запечь|в печ).*") || text.matches("(?sU).*\\b(не\\s+(жарь|надо)|почему|зачем)\\b.*")
                || decoded.actions().stream().anyMatch(step -> step.type().equals("smelt_items"))) return decoded;
        int last = -1;
        for (int i = 0; i < decoded.actions().size(); i++) if (decoded.actions().get(i).type().equals("hunt_animals")) last = i;
        if (last < 0 || decoded.actions().size() >= CompanionPlanCodec.MAX_STEPS) return decoded;
        var kind = dev.aicompanion.entity.CompanionGame.Kind.of(decoded.actions().get(last).item());
        String meat = kind == null ? dev.aicompanion.entity.CompanionGame.ANY_MEAT : net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(kind.meat).toString();
        List<PlannedAction> result = new ArrayList<>(decoded.actions());
        result.add(last + 1, new PlannedAction("smelt_items", 0, PlannedAction.ALL_CARRIED, meat));
        return new CompanionReply(decoded.text(), List.copyOf(result), decoded.repeat());
    }

    /** Steps that carry no count of their own, so a number in the request can only mean the gathering. */
    private static final java.util.Set<String> COUNTLESS = java.util.Set.of("set_home", "follow", "come", "wait", "store_items", "sort_chests", "stop", "protect", "stop_protect", "remember_place", "go_to_place", "survey_terrain", "recall_landmark", "guide_landmark", "find_cave_exit", "campfire_song");
    /** «Сходи один за углём»: who goes, not how much. */
    private static final Pattern ALONE = Pattern.compile("(?U)\\b(?:сходи|иди|пойди|сбегай|сам|ты|я)\\s+(?:за\\s+\\p{L}+\\s+)?(?:один|одна)\\b");
    static final int DEFAULT_ORE = 4;
    static final int DEFAULT_GAME = 3;
    /** Unnumbered food/hunting requests make a larger, bounded food run. */
    static final int FOOD_RUN = 8;

    /**
     * Game log 22.10: «добудь пять руды», «добудь 20», «сколько сможешь», «добывай бесконечно» — every time the model sent a
     * single block, and Oleg said «готово». The amount the player said is the amount: digits or words, «сколько сможешь» is
     * the most one order allows, no number for ore is four. Only a plan with one kind of gathering is touched.
     */
    /**
     * A fresh villager's goods are fixed for good by the first trade: the model's consent stands only when the player's own words
     * answer yes. Otherwise it is dropped, and the server asks the question first (CompanionTrading). That he has asked it
     * is checked before, by CompanionTradeYes.agreed.
     */
    static CompanionReply freshVillagerConsent(String text, CompanionReply decoded) {
        return CompanionTradeYes.said(text) ? decoded : CompanionTradeYes.withoutConsent(decoded);
    }

    static CompanionReply spokenQuantity(String text, CompanionReply decoded) {
        var gathering = decoded.actions().stream().filter(step -> List.of("mine_ore", "gather_stone", "gather_loose", "gather_wood", "hunt_animals").contains(step.type())).toList();
        if (gathering.isEmpty() || gathering.stream().map(step -> step.type() + "|" + step.item()).distinct().count() != 1) return decoded;
        boolean otherCounts = decoded.actions().stream().anyMatch(step -> !gathering.contains(step) && !COUNTLESS.contains(step.type())
                && !(step.type().equals("smelt_items") && step.count() == PlannedAction.ALL_CARRIED));
        if (otherCounts || text.matches("(?sU).*\\b(не|почему|зачем|сколько\\s+у\\s+тебя)\\b.*")) return decoded;
        PlannedAction first = gathering.getFirst();
        String type = first.type();
        int asked = gathering.stream().mapToInt(PlannedAction::count).sum();
        var said = CompanionNumbers.parse(ALONE.matcher(text).replaceAll(" "));
        boolean game = type.equals("hunt_animals");
        if (said.ofSomethingElse(game)) return decoded;
        boolean stoneLike = type.equals("gather_stone") || type.equals("gather_loose");
        boolean foodRun = game && said.count() == 0
                && text.matches("(?sU).*(охот|мяс|ед[уы]|пожар|приготов).*");
        boolean flint = CompanionPlanCodec.FLINT.equals(first.item());
        int chunk = type.equals("mine_ore") ? dev.aicompanion.entity.CompanionWork.MAX_ORE : game ? dev.aicompanion.entity.CompanionWork.MAX_GAME
                : type.equals("gather_wood") ? CompanionPlanCodec.WOOD_STEP : flint ? CompanionPlanCodec.FLINT_STEP : 64;
        // A number the player said is cut only by the steps of one plan; «много», «ещё» and what the model made up have the smaller limits.
        // A hunt stays one step: a herd smaller than a step ends the plan at a second hunt, and the meat never gets to the furnace.
        int most = game ? dev.aicompanion.entity.CompanionWork.MAX_GAME
                : said.count() > 0 || said.count() == CompanionNumbers.UNCLEAR ? (CompanionPlanCodec.MAX_STEPS - decoded.actions().size() + gathering.size()) * chunk
                : type.equals("mine_ore") ? 3 * dev.aicompanion.entity.CompanionWork.MAX_ORE : flint ? 2 * CompanionPlanCodec.FLINT_STEP : 64;
        int wanted = type.equals("gather_wood") && said.trees(text) ? said.count() * CompanionNumbers.LOGS_A_TREE
                : said.count() > 0 ? said.count()
                : said.count() == CompanionNumbers.AS_MANY ? (type.equals("mine_ore") || game ? (game ? dev.aicompanion.entity.CompanionWork.MAX_GAME : dev.aicompanion.entity.CompanionWork.MAX_ORE) : stoneLike ? 64 : 32)
                : said.count() == CompanionNumbers.MORE ? (type.equals("mine_ore") ? 8 : game ? 6 : stoneLike ? 32 : 16)
                : said.count() == 0 && type.equals("mine_ore") ? DEFAULT_ORE
                : said.count() == 0 && game && text.matches("(?sU).*(охот|мяс|ед[уы]|пожар|приготов).*") ? FOOD_RUN : asked;
        int total = Math.max(1, Math.min(most, wanted));
        boolean cut = said.count() > 0 && total < wanted;
        if (total == asked && !cut && !foodRun && !(game && said.count() > 0 && dev.aicompanion.entity.CompanionGame.foodRun(first.item()))) return decoded;
        List<PlannedAction> result = new ArrayList<>();
        boolean placed = false;
        for (PlannedAction step : decoded.actions()) {
            if (!gathering.contains(step)) { result.add(step); continue; }
            if (placed) continue;
            placed = true;
            for (int left = total; left > 0; left -= chunk)
                result.add(new PlannedAction(type, step.seconds(), Math.min(chunk, left), huntItem(step.item(), game, foodRun, said.count()), step.slot(), step.location()));
        }
        if (result.size() > CompanionPlanCodec.MAX_STEPS) return decoded;
        if (result.equals(decoded.actions()) && !cut) return decoded;
        String told = cut ? (decoded.text() + " За один заказ осилю " + total + (game ? " животных." : ".")).strip() : decoded.text();
        return new CompanionReply(told, List.copyOf(result), decoded.repeat());
    }

    private static String huntItem(String item, boolean hunt, boolean foodRun, int count) {
        if (!hunt) return item;
        var kind = dev.aicompanion.entity.CompanionGame.Kind.of(item);
        if (foodRun) return kind == null ? "food" : "food:" + kind.key;
        if (count > 0 && dev.aicompanion.entity.CompanionGame.foodRun(item)) return kind == null ? "any" : "minecraft:" + kind.key;
        return item;
    }

    private static String placementObjects(String text) {
        var verbs = java.util.regex.Pattern.compile("(?U)\\b(поставь|поставить|размести|разместить|установи|установить)\\b").matcher(text);
        StringBuilder objects = new StringBuilder();
        while (verbs.find()) {
            String tail = text.substring(verbs.end()).stripLeading()
                    .replaceFirst("(?U)^(?:внутри|в)\\s+(?:нашем\\s+|нашего\\s+|этом\\s+)?дом[ае]\\s+", "");
            // References such as 'near the workbench' are destinations, not another
            // requested block. Stop the object list at the next action or location.
            objects.append(tail.split("(?U)\\b(рядом|возле|около|на|под|за|перед|к|внутри|в|с|сложи|сложить|забери|сделай|скажи|потом)\\b", 2)[0]).append(' ');
        }
        return objects.toString();
    }
}
