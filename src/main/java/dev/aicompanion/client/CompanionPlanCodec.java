package dev.aicompanion.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.aicompanion.entity.CompanionCourse;
import dev.aicompanion.entity.CompanionPet;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/** Decodes model output without executing anything. Invalid plans fail as a whole. */
public final class CompanionPlanCodec {
    public static final int MAX_STEPS = 12;
    /** How many times one walking route may be walked: the written steps stay capped at {@link #MAX_STEPS}. */
    public static final int MAX_REPEAT = 100;
    public static final int WOOD_STEP = 16;
    /** The most one craft order makes, carried as one step and split by the server into stacks (Oleg 02.12: ten stacks). */
    public static final int MAX_CRAFT = 640;
    /** The model's tool for a queued plan: one name in the tool schema, the DSML fallback and the prompt. */
    public static final String TOOL_NAME = "queue_companion_plan";
    /** One namespaced item id: namespace and path, also the pattern the reply's item names are found by. */
    public static final Pattern ITEM_ID = Pattern.compile("([a-z0-9_.-]+):([a-z0-9/._-]+)");
    public static final Set<String> ACTIONS = Set.of("follow", "wait", "come", "enter_room", "protect", "stop_protect", "wander", "stop", "enter_portal", "open_end_portal", "drop_items",
            "gather_wood", "gather_dirt", "gather_loose", "gather_stone", "store_items", "take_items", "sort_chests", "build_house", "craft_item", "place_block", "give_wood", "give_items", "equip_item", "unequip_item", "hunt_mobs", "smelt_items", "mine_ore", "hunt_animals", "build_pen", "breed_animals", "scout_traders", "trade_items", "farm_crops", "harvest_crops", "use_bone_meal", "obtain_item", "pursue_goal", "walk_heading", "survey_terrain", "recall_landmark", "guide_landmark", "recall_death", "guide_death", "set_home", "build_portal", "build_cobble_gen", "build_golem", "pick_up", "remember_place", "go_to_place", "repair_item", "disenchant_item", "upgrade_gear", "compost_items", "campfire_song", "fish", "break_block", "sleep", "find_cave_exit", "row_boat", "eat_food",
            "tame_cat", "cat_status", "find_cat", "sit_cat", "follow_cat", "drink_potion",
            "tame_dog", "dog_status", "find_dog", "sit_dog", "follow_dog",
            "tame_parrot", "parrot_status", "find_parrot", "sit_parrot", "follow_parrot", "tame_horse", "ride_horse", "dismount_horse", "pet_location", "brew_potions");
    private static final Set<String> PET_ORDERS = Set.of("tame_cat", "cat_status", "find_cat", "sit_cat", "follow_cat",
            "tame_dog", "dog_status", "find_dog", "sit_dog", "follow_dog",
            "tame_parrot", "parrot_status", "find_parrot", "sit_parrot", "follow_parrot");
    /** Actions that take one count only, never a number of things to do. */
    private static final Set<String> SINGLE_COUNT = Set.of("build_house", "sort_chests", "set_home", "build_portal", "open_end_portal",
            "build_cobble_gen", "build_golem", "campfire_song", "break_block");
    /** A full stack: the largest count one step carries before the codec splits it. */
    private static final int STACK = 64;
    /** The counts the prompt promises an action that named no number. */
    private static final int DEFAULT_STONE = 8;
    private static final int DEFAULT_PEN = 4;
    private static final int DEFAULT_WAIT_SECONDS = 5;
    private static final int MAX_WAIT_SECONDS = 30;
    /** How much of a building name a refusal quotes: the model may have written a paragraph. */
    private static final int HOUSE_NAME_CHARS = 40;
    private static final String TAG_PREFIX = "#";
    private static final String AUTO = "auto";
    private static final String NEAR_PLAYER = "near_player";
    private static final String INSIDE_HOUSE = "inside_house";
    private static final String FIND_DIAMONDS = "find_diamonds";
    private static final String MINECRAFT = "minecraft:";
    private static final String MINECRAFT_ALL = MINECRAFT + "all";
    private static final String MINECRAFT_FOOD = MINECRAFT + "food";
    private static final Set<String> ALL_WORDS = Set.of("all", MINECRAFT_ALL);
    /** Actions whose item lives in a container and may be one of its stored words. */
    private static final Set<String> STORAGE_ACTIONS = Set.of("store_items", "take_items");
    private static final Set<String> STORED_WORDS = Set.of("resources", "all", "logs", "stone");
    private static final Set<String> GIVE_KINDS = Set.of("logs", "food", "all");
    private static final Set<String> SPARE_KINDS = Set.of("logs", "food", "spare");
    /** Actions whose item has to be a namespaced id; obtain_item and craft_item may also name a tag. */
    private static final Set<String> ITEM_ID_ACTIONS = Set.of("craft_item", "place_block", "equip_item", "smelt_items", "obtain_item", "pick_up", "break_block");
    private static final Set<String> HORSE_ACTIONS = Set.of("tame_horse", "ride_horse", "dismount_horse");
    private static final Set<String> SLOTS = Set.of(AUTO, "mainhand", "offhand", "head", "chest", "legs", "feet");
    private static final Set<String> DEATH_STEP_FIELDS = Set.of("action", "count", "item", "slot", "location");
    /** Flint is dug out of gravel, which drops it rarely: one step asks for at most this much. */
    static final String FLINT = "minecraft:flint";
    static final int FLINT_STEP = 8;
    static final int FLINT_DEFAULT = 2;
    /** The items a gather_loose order may name: the loose blocks the server digs with a shovel, and the flint in gravel. */
    private static final Set<String> LOOSE_ITEMS = Set.of("minecraft:sand", "minecraft:red_sand", "minecraft:gravel", FLINT);
    /** The stone dug by name where it shows (CompanionPickable): obtain_item's, not gather_stone's, which digs any stone. */
    private static final Set<String> NAMED_STONE = Set.of("minecraft:granite", "minecraft:diorite", "minecraft:andesite", "minecraft:tuff", "minecraft:calcite",
            "minecraft:cobbled_deepslate");

    private CompanionPlanCodec() { }

    public static CompanionReply decode(JsonObject message) {
        try { return decodeMessage(message); }
        catch (RuntimeException exception) {
            if (exception instanceof IllegalStateException && exception.getMessage() != null && exception.getMessage().startsWith("Модель")
                    && !exception.getMessage().startsWith(INVALID)) throw exception;
            throw refusedOrInvalid(exception, "answer");
        }
    }

    private static CompanionReply decodeMessage(JsonObject message) {
        CompanionPlanWire.Extraction extracted = CompanionPlanWire.extract(message);
        List<PlannedAction> actions = new ArrayList<>(extracted.actions());
        int repeat = extracted.repeat();
        requireValidSteps(actions);
        requireWalkOnly(actions, repeat);
        // Adjacent home saves share a spot, even across tool calls. Count both against the step limit first.
        for (int i = actions.size() - 1; i > 0; i--) {
            if ("set_home".equals(actions.get(i).type()) && "set_home".equals(actions.get(i - 1).type())) actions.remove(i);
        }
        return CompanionPlanReply.finish(extracted.reply(), actions, repeat);
    }

    /** The repeat the model wrote: a whole number 1..MAX_REPEAT, or the plan is invalid. */
    private static int repeatOf(JsonObject plan) {
        return plan.has("repeat") ? repeatValue(plan.get("repeat")) : 1;
    }

    static int repeatValue(JsonElement value) {
        int repeat;
        try { repeat = value.getAsJsonPrimitive().getAsBigDecimal().intValueExact(); }
        catch (RuntimeException exception) { throw invalid(); }
        if (repeat < 1 || repeat > MAX_REPEAT) throw invalid();
        return repeat;
    }

    /**
     * A repeat is a route over markers: every written step must be go_to_place, or a remember_place that runs once, and
     * at least one leg must be walked, or the whole plan is invalid.
     */
    private static void requireWalkOnly(List<PlannedAction> steps, int repeat) {
        if (repeat <= 1) return;
        if (steps.stream().noneMatch(step -> "go_to_place".equals(step.type()))) throw invalid();
        if (steps.stream().anyMatch(step -> !"go_to_place".equals(step.type()) && !"remember_place".equals(step.type()))) throw invalid();
    }

    /** The `location` values the model is offered: the two places and every container a store or take order may name. */
    public static final List<String> LOCATIONS = locations();

    private static List<String> locations() {
        List<String> names = new ArrayList<>(List.of(NEAR_PLAYER, INSIDE_HOUSE));
        names.addAll(dev.aicompanion.entity.CompanionContainers.NAMEABLE.stream().sorted().toList());
        return List.copyOf(names);
    }

    /** near_player for any step; inside_house for placing and storing; a container block id for store_items and take_items only. */
    private static boolean validLocation(String location, String type) {
        boolean storage = STORAGE_ACTIONS.contains(type);
        if (dev.aicompanion.entity.CompanionContainers.KINDS.contains(location)) return storage;
        return location.equals(NEAR_PLAYER) || location.equals(INSIDE_HOUSE) && (storage || type.equals("place_block"));
    }

    public static List<PlannedAction> parsePlan(JsonElement input) {
        return parsePlanWithRepeat(input).actions();
    }

    /** The written steps and how many times the walk is walked: only a route of go_to_place steps, with an optional remember_place once, may carry a repeat. */
    public static DecodedPlan parsePlanWithRepeat(JsonElement input) {
        String at = "steps";
        try {
            JsonArray steps = input.isJsonArray() ? input.getAsJsonArray() : input.getAsJsonObject().getAsJsonArray("steps");
            if (steps == null || steps.size() > MAX_STEPS) throw invalid();
            int repeat = input.isJsonArray() ? 1 : repeatOf(input.getAsJsonObject());
            List<PlannedAction> result = new ArrayList<>();
            for (int index = 0; index < steps.size(); index++) {
                JsonElement element = steps.get(index);
                at = "step " + (index + 1) + " " + clipped(element.toString());
                JsonObject step = element.getAsJsonObject();
                step.entrySet().removeIf(field -> field.getValue().isJsonNull()); // "count": null is a missing count, not a broken plan
                // Gson reads a single-element array like ["give_items"] as a scalar. No step field takes a list or object.
                if (step.entrySet().stream().anyMatch(field -> !field.getValue().isJsonPrimitive())) throw invalid();
                String type = step.get("action").getAsString();
                if (!ACTIONS.contains(type)) throw invalid();
                parseStep(result, steps, index, step, type, repeat);
            }
            at = "steps";
            requireValidSteps(result);
            requireWalkOnly(result, repeat);
            return new DecodedPlan(List.copyOf(result), repeat);
        } catch (RuntimeException exception) { throw refusedOrInvalid(exception, at); }
    }

    /** The step being read and normalized: the rules change its type, item, count and slot as they go. */
    private static final class ParsedStep {
        final JsonObject json;
        String type;
        int count;
        final int seconds;
        String item;
        String slot;
        String location;

        ParsedStep(JsonObject json, String type, int count, int seconds, String item) {
            this.json = json; this.type = type; this.count = count; this.seconds = seconds; this.item = item;
        }
    }

    /** Reads one written step: its defaults, its action family's normalization and its checks. The caller has allowlisted {@code type}. */
    private static void parseStep(List<PlannedAction> result, JsonArray steps, int index, JsonObject step, String type, int repeat) {
        String itemField = step.has("item") ? step.get("item").getAsString() : "";
        // No number from the model: what the prompt promises it (ore 4, stone 8), not a single block (game log 22.10).
        int count = step.has("count") ? step.get("count").getAsBigDecimal().intValueExact() : defaultCount(type, itemField.trim());
        // «Всё» of one named thing is count 0 (CompanionWholeStockOrder): checked as any count, then put back.
        boolean whole = count == PlannedAction.ALL_CARRIED && CompanionWholeStockOrder.takes(type) && step.has("item") && !itemField.isBlank();
        if (whole) count = 1;
        int seconds = step.has("seconds") ? step.get("seconds").getAsBigDecimal().intValueExact() : DEFAULT_WAIT_SECONDS;
        if (!countAllowed(type, count, maxCount(type, itemField.trim()))) throw invalid();

        // "Smelt the iron" names no number: all of it, not a single piece (game log 22.10).
        // «Закинь саженцы в компостер» names no number: all of them, not one (as the smelting above).
        // «Порыбачь» names no number: until he is stopped (CompanionFishing).
        if (!step.has("count") && ("smelt_items".equals(type) || "compost_items".equals(type) || "fish".equals(type))) count = PlannedAction.ALL_CARRIED;
        if (whole) count = PlannedAction.ALL_CARRIED;
        if (SINGLE_COUNT.contains(type) && count != 1) throw invalid();
        if ("wait".equals(type) && (seconds < 1 || seconds > MAX_WAIT_SECONDS)) throw invalid();

        ParsedStep parsed = new ParsedStep(step, type, count, seconds, itemField.trim());
        normalizeItem(parsed);
        validateItem(parsed);
        validateSlotAndLocation(parsed, steps.size(), repeat);
        queueSteps(result, steps, index, parsed);
    }

    /** The count the prompt promises an action that named no number. */
    private static int defaultCount(String type, String item) {
        return switch (type) {
            case "mine_ore" -> CompanionPlanRequirements.DEFAULT_ORE;
            case "gather_loose" -> FLINT.equals(item) ? FLINT_DEFAULT : DEFAULT_STONE;
            case "gather_stone" -> DEFAULT_STONE;
            case "hunt_animals" -> CompanionPlanRequirements.DEFAULT_GAME;
            case "pursue_goal" -> FIND_DIAMONDS.equals(item) ? dev.aicompanion.entity.CompanionPlaybooks.DIAMONDS_DEFAULT : 1;
            case "farm_crops" -> dev.aicompanion.entity.CompanionCrops.DEFAULT_TILES;
            case "harvest_crops", "use_bone_meal" -> dev.aicompanion.entity.CompanionCrops.MAX_HARVEST;
            case "build_pen" -> DEFAULT_PEN;
            // «Подбери» without a number takes everything of that kind lying around.
            case "pick_up" -> STACK;
            // «Забери/дай еду» without a number is all the food there is (issue 258).
            case "take_items", "give_items" -> "food".equals(item) ? STACK : 1;
            // A heading with no distance is walked until «стоп».
            case "walk_heading", "drop_items" -> 0;
            default -> 1;
        };
    }

    /** The most one step of this action may carry. */
    private static int maxCount(String type, String item) {
        return switch (type) {
            // obtain_item may ask for a few stacks («два стака», «добудь 500 листвы»): its chain splits them into steps of a
            // stack each, and the plan carries the order in the same steps below.
            case "obtain_item" -> dev.aicompanion.entity.CompanionWork.MAX_LEAVES;
            case "trade_items" -> dev.aicompanion.entity.CompanionTradeOrder.MAX_COUNT;
            case "craft_item" -> MAX_CRAFT;
            // «Отдай всё» is the whole bag whatever number the model wrote with it (issue 128).
            case "give_items" -> ALL_WORDS.contains(item) ? Integer.MAX_VALUE : MAX_CRAFT;
            // «Скрафти мне 128 досок»: the craft is handed over in one order of its count; the hand-over gives what he carries, cell by cell.
            case "drop_items" -> MAX_CRAFT;
            default -> STACK;
        };
    }

    /** Walk distances have their own bound; obtain_item alone may carry ALL_VISIBLE and farm_crops 0 is «посади всю пшеницу». */
    private static boolean countAllowed(String type, int count, int most) {
        if ("walk_heading".equals(type)) return count >= 0 && count <= dev.aicompanion.entity.CompanionCourse.MAX_BLOCKS;
        int low = "farm_crops".equals(type) || "drop_items".equals(type) ? PlannedAction.ALL_CARRIED : 1;
        boolean tooLow = count < low
                && !("farm_crops".equals(type) && count == PlannedAction.ALL_CARRIED)
                && !("obtain_item".equals(type) && count == dev.aicompanion.entity.CompanionWork.ALL_VISIBLE);
        return !tooLow && count <= most;
    }

    /** The item-side rules before the slot and location are read: they may turn the action into another one or empty its item. */
    private static void normalizeItem(ParsedStep parsed) {
        normalizeStone(parsed);
        normalizeDropAndHome(parsed);
        normalizeTrade(parsed);
        normalizeHouse(parsed);
        normalizeKinds(parsed);
        normalizeLongGoalAndGather(parsed);
    }

    /**
     * gather_stone digs any stone: granite, tuff or cobbled deepslate named there is obtain_item's, dug by name where it shows
     * (in game 17.11: «добудь 2 диорита» given to gather_stone dug two of plain stone and said done).
     */
    private static void normalizeStone(ParsedStep parsed) {
        if (!"gather_stone".equals(parsed.type)) return;
        String stoneId = parsed.item.contains(":") ? parsed.item : MINECRAFT + parsed.item;
        if (NAMED_STONE.contains(stoneId)) { parsed.type = "obtain_item"; parsed.item = stoneId; }
    }

    /** «Подбери всё» may come with no item or with a word for the whole ground: the codec's own meaning for any drop. */
    private static void normalizeDropAndHome(ParsedStep parsed) {
        String type = parsed.type;
        String item = parsed.item;
        if ("pick_up".equals(type) && (item.isEmpty() || "any".equals(item) || ALL_WORDS.contains(item)))
            parsed.item = dev.aicompanion.entity.CompanionPickUp.ANY_ITEM;
        if ("set_home".equals(type) && !item.isEmpty()) throw invalid();
        // The round of traders takes no item and no number: anything written there spoils the plan.
        if ("scout_traders".equals(type) && (!item.isEmpty() || parsed.count != 1)) throw invalid();
    }

    /** A trade names its goods (a book also its enchantment), maybe what to pay and whom, and the player's word; the fields ride in the item text. */
    private static void normalizeTrade(ParsedStep parsed) {
        if (!"trade_items".equals(parsed.type)) return;
        parsed.item = dev.aicompanion.entity.CompanionTradeOrder.read(parsed.json).pack();
        // The real number rides in the packed order; the step's own count must pass the server's one-order limit of 64.
        parsed.count = 1;
    }

    /**
     * A building is named from the catalogue (or a kind of it) or not at all («resume» goes on with the one left unfinished);
     * the name is kept as the catalogue spells it. «дом», «house», «маленький дом», «дом 5×5»: the plain house, as an empty item always was.
     */
    private static void normalizeHouse(ParsedStep parsed) {
        if (!"build_house".equals(parsed.type)) return;
        if (dev.aicompanion.entity.CompanionVillageBuildings.plankHouse(parsed.item)) parsed.item = "";
        if (dev.aicompanion.entity.CompanionVillageBuildings.resume(parsed.item) != null) {
            parsed.item = dev.aicompanion.entity.CompanionVillageBuildings.resume(parsed.item);
        } else if (!parsed.item.isEmpty()) {
            String named = dev.aicompanion.entity.CompanionVillageBuildings.named(parsed.item, false);
            // Not invalid(): the player is told what the model named and what is like it (the message is kept by decode).
            if (named == null) throw new IllegalStateException("Модель назвала постройку «" + parsed.item.substring(0, Math.min(parsed.item.length(), HOUSE_NAME_CHARS)) + "», ничего не запущено. " + dev.aicompanion.entity.CompanionVillageBuildings.refusal(parsed.item));
            parsed.item = named;
        }
    }

    /** The kind of tune, one golem, a portal, a guard's shield or the portal's side: the named kind or nothing. */
    private static void normalizeKinds(ParsedStep parsed) {
        String type = parsed.type;
        String item = parsed.item;
        // The kind of tune: none named, the saddest or a sadder one, the happiest or a happier one, or simply another one.
        if ("campfire_song".equals(type) && !dev.aicompanion.entity.CompanionCampfire.MOODS.contains(item)) throw invalid();
        // One golem a request, iron or snow (decision 12).
        if ("build_golem".equals(type) && !dev.aicompanion.entity.CompanionGolem.KINDS.contains(item)) throw invalid();
        // A new portal («построй новый»), one here («построй здесь»), or none named: then a portal near or known is enough or led to.
        if ("build_portal".equals(type) && !item.isEmpty() && !"new".equals(item) && !"here".equals(item) && !"light".equals(item)) throw invalid();
        // Which portal, when the player named it; anything else written there is the nearest.
        // The one item a guard takes: «shield» to cover with it, by whatever name the model calls it.
        if ("protect".equals(type)) parsed.item = item.contains("shield") || item.contains("щит") ? "shield" : "";
        if ("enter_portal".equals(type)) parsed.item = item.contains("nether") ? "nether" : item.contains("end") ? "end" : "";
    }

    /** A long goal's catalogue id, a compass heading's direction, the wood species and the loose block: what the model wrote or nothing. */
    private static void normalizeLongGoalAndGather(ParsedStep parsed) {
        String type = parsed.type;
        String item = parsed.item;
        // A long goal is a catalog id with a level of 1 or 2 (iron, diamond), for find_diamonds a count; the model cannot make one up.
        if ("pursue_goal".equals(type) && (!dev.aicompanion.entity.CompanionPlaybooks.IDS.contains(item)
                || parsed.count > (FIND_DIAMONDS.equals(item) ? dev.aicompanion.entity.CompanionPlaybooks.DIAMONDS_MAX : 2))) throw invalid();
        if ("walk_heading".equals(type) && !dev.aicompanion.entity.CompanionCourse.valid(item)) throw invalid();
        // A species of wood or nothing: whatever else the model wrote there («logs», a stone) names no species and is any log, as before.
        if ("gather_wood".equals(type) && dev.aicompanion.entity.CompanionWoodKind.of(item) == null) parsed.item = "";
        if ("gather_loose".equals(type) && (!LOOSE_ITEMS.contains(item) || FLINT.equals(item) && parsed.count > FLINT_STEP)) throw invalid();
        if ("place_block".equals(type) && !"minecraft:chest".equals(item) && parsed.count != 1) throw invalid();
    }

    /** The item rules of the action families; some of them also fix the count. */
    private static void validateItem(ParsedStep parsed) {
        validateFoodAndStorage(parsed);
        validateGiveAndTools(parsed);
        validateFishAndBlock(parsed);
        validatePets(parsed);
    }

    private static void validateFoodAndStorage(ParsedStep parsed) {
        String type = parsed.type;
        String item = parsed.item;
        // «Еда» for take_items: the model does not see what lies in the chests, so it cannot name the id (issue 258).
        // A live model wrote «minecraft:food» for it, an id no item has: the same word.
        if (("take_items".equals(type) || "give_items".equals(type) || "drop_items".equals(type)) && MINECRAFT_FOOD.equals(item)) {
            parsed.item = "food";
            item = parsed.item;
        }
        if (STORAGE_ACTIONS.contains(type) && !item.isEmpty() && !STORED_WORDS.contains(item)
                && !("take_items".equals(type) && "food".equals(item))
                && !validItemId(item)) throw invalid();
        if ("give_items".equals(type) && MINECRAFT_ALL.equals(item)) { parsed.item = "all"; item = parsed.item; }
        // The server takes a count of one to a stack only; «всё» sets its own.
        if ("give_items".equals(type) && "all".equals(item)) parsed.count = 1;
        if ("give_items".equals(type) && !GIVE_KINDS.contains(item) && !validItemId(item)
                && !validTaggedItemId(item)) throw invalid();
    }

    private static void validateGiveAndTools(ParsedStep parsed) {
        JsonObject step = parsed.json;
        String type = parsed.type;
        String item = parsed.item;
        // «Выброси порох»: an item, any log, the food, or what the full-bag rule calls spare; the yes of a confirmed step is not the model's to write.
        if ("drop_items".equals(type) && (!SPARE_KINDS.contains(item) && !validItemId(item)
                || step.has("slot") && !AUTO.equals(step.get("slot").getAsString()))) throw invalid();
        // «Почини кирку» / «сними чары с меча»: an item, or a kind with no material (any pickaxe of his).
        if (("repair_item".equals(type) || "disenchant_item".equals(type)) && !dev.aicompanion.entity.CompanionGrinding.KINDS.contains(item)
                && !validItemId(item)) throw invalid();
        // «Улучши броню до незерита»: the armor, all he has, a kind or an item.
        if (dev.aicompanion.entity.CompanionSmithing.ACTION.equals(type) && !dev.aicompanion.entity.CompanionSmithing.accepts(item)) throw invalid();
        // «Сделай костную муку в компостере»: plant scrap or one of its parts, or an item the player named.
        if ("compost_items".equals(type) && !item.isEmpty() && !dev.aicompanion.entity.CompanionComposting.GROUPS.contains(item)
                && !validItemId(item)) throw invalid();
        // A potion by its effect's word; one he cannot brew is answered by the server.
        if ("brew_potions".equals(type) && !item.matches("(?:minecraft:|potion:)?[a-z_]{1,40}")) throw invalid();
    }

    private static void validateFishAndBlock(ParsedStep parsed) {
        JsonObject step = parsed.json;
        String type = parsed.type;
        // fish: any fish, or one of the four the game's fishing gives.
        if ("fish".equals(type) && parsed.item.isEmpty()) parsed.item = dev.aicompanion.entity.CompanionFishing.ANY;
        String item = parsed.item;
        if ("fish".equals(type) && !dev.aicompanion.entity.CompanionFishing.NAMES.contains(item)) throw invalid();
        if (ITEM_ID_ACTIONS.contains(type) && !validItemId(item)
                // obtain_item may name a kind («#minecraft:fences»), which the server answers with the member that stands;
                // craft_item may name one too («сделай забор»), made as the member the chain can make of what he carries.
                && !(("obtain_item".equals(type) || "craft_item".equals(type)) && validTaggedItemId(item))) throw invalid();
        validateBreakBlock(step, type, item);
    }

    /** «Сломай печку»: a block the game has, never air; the model cannot make one up. */
    private static void validateBreakBlock(JsonObject step, String type, String item) {
        if (!"break_block".equals(type)) return;
        var blockId = net.minecraft.resources.ResourceLocation.parse(item);
        // Any air (cave_air, void_air too) is no block to break.
        if (!net.minecraft.core.registries.BuiltInRegistries.BLOCK.containsKey(blockId)
                || net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(blockId).defaultBlockState().isAir()) throw invalid();
        // «give» is a true or false and nothing else: a string or a number spoils the plan.
        if (step.has("give") && !(step.get("give").isJsonPrimitive() && step.get("give").getAsJsonPrimitive().isBoolean())) throw invalid();
    }

    private static void validatePets(ParsedStep parsed) {
        String type = parsed.type;
        String item = parsed.item;
        if (PET_ORDERS.contains(type)) {
            var tame = CompanionPet.forTamingAction(type);
            boolean trip = tame != null && CompanionCourse.petSearchCourse(item, tame) != null;
            if (parsed.count != 1 || !item.isEmpty() && !(type.startsWith("sit_") && item.equals("home")) && !trip) throw invalid();
        }
        // The kind of animal to tame or ride, or none: a horse to tame, his own to ride.
        if (HORSE_ACTIONS.contains(type) && (parsed.count != 1
                || !item.isEmpty() && (type.equals("dismount_horse") || dev.aicompanion.entity.CompanionMount.byItem(item) == null))) throw invalid();
        if ("pet_location".equals(type) && (parsed.count != 1
                || !"all".equals(item) && !"horse".equals(item) && CompanionPet.byId(item) == null)) throw invalid();
    }

    /** The slot and location read from one step, with the container cell set aside for a storage order. */
    private record StepPlacement(String slot, String location, boolean storage, String cell) { }

    /** The slot and location rules, including the orders that must stand alone or end the plan. */
    private static void validateSlotAndLocation(ParsedStep parsed, int stepCount, int repeat) {
        JsonObject step = parsed.json;

        // A cell of a furnace or a brewing stand (SLOTX) only on a store or take order: set aside here, decided once the location is read.
        boolean storage = STORAGE_ACTIONS.contains(parsed.type);
        String slot = step.has("slot") ? step.get("slot").getAsString() : AUTO;
        String cell = storage && (dev.aicompanion.entity.CompanionContainers.CELLS.contains(slot)
                || dev.aicompanion.entity.CompanionContainers.ANY.equals(slot)) ? slot : null;
        if (cell != null) slot = AUTO;

        slot = validateSlot(parsed, step, slot);
        String location = step.has("location") ? step.get("location").getAsString() : NEAR_PLAYER;
        StepPlacement placement = new StepPlacement(slot, location, storage, cell);
        slot = validateLocationRules(parsed, placement, stepCount, repeat);

        validateRestRules(parsed, slot, location);

        parsed.slot = slot;
        parsed.location = location;
    }

    /** The action's own slot rules; break_block carries its «give» answer in the slot. */
    private static String validateSlot(ParsedStep parsed, JsonObject step, String slot) {
        String type = parsed.type;
        String item = parsed.item;
        if ("survey_terrain".equals(type) && (parsed.count != 1 || !slot.equals(AUTO) || !dev.aicompanion.terrain.TerrainSurvey.TOPICS.contains(item))) throw invalid();
        if (("recall_landmark".equals(type) || "guide_landmark".equals(type)) &&
                (parsed.count != 1 || !slot.equals(AUTO) || !dev.aicompanion.terrain.LandmarkMemory.validQuery(item))) throw invalid();
        if (!SLOTS.contains(slot)) throw invalid();
        // «…и отдай мне»: break_block carries it in the slot, the field the step has no other use for.
        // ponytail: a boolean of PlannedAction when a second step wants one; until then the slot spares a record change in every constructor call.
        if ("break_block".equals(type)) return step.has("give") && step.get("give").getAsBoolean() ? "give" : AUTO;
        return slot;
    }

    /** The rules that bind a location to the action, and the storage slot a container order ends with. */
    private static String validateLocationRules(ParsedStep parsed, StepPlacement placement, int stepCount, int repeat) {
        JsonObject step = parsed.json;
        String type = parsed.type;
        String item = parsed.item;
        String slot = placement.slot();
        String location = placement.location();

        if (CompanionDeathCommands.ACTIONS.contains(type)
                && (!item.isEmpty() || !AUTO.equals(slot) || !NEAR_PLAYER.equals(location)
                || !DEATH_STEP_FIELDS.containsAll(step.keySet())
                || parsed.count > ("recall_death".equals(type)
                ? 1 : dev.aicompanion.entity.CompanionPlayerDeaths.LIMIT))) throw invalid();

        if (("find_cave_exit".equals(type) || "enter_room".equals(type)) && (parsed.count != 1 || !item.isEmpty() || !slot.equals(AUTO)
                || !location.equals(NEAR_PLAYER) || step.has("seconds"))) throw invalid();

        if ("row_boat".equals(type) && (stepCount != 1 || repeat != 1 || !item.startsWith("ride:")
                || item.startsWith("ride:sight:") || step.has("seconds") || !dev.aicompanion.entity.CompanionBoatCrossing.validOrder(item, parsed.count, location, slot))) throw invalid();

        if (!validLocation(location, type)) throw invalid();

        // For a block without that cell («всё из сундука», slot=any) it is the plain order, as an equipment slot on these steps always was.
        if (placement.storage()) return placement.cell() != null
                && dev.aicompanion.entity.CompanionContainers.cellOk(location, placement.cell(), "take_items".equals(type)) ? placement.cell() : AUTO;
        return slot;
    }

    /** Sleeping, eating, drinking and the marker names: the step stays by the player with no slot. */
    private static void validateRestRules(ParsedStep parsed, String slot, String location) {
        String type = parsed.type;
        String item = parsed.item;
        if (("sleep".equals(type) || "eat_food".equals(type)) && (parsed.count != 1 || !item.isEmpty() || !AUTO.equals(slot) || !NEAR_PLAYER.equals(location))) throw invalid();
        if ("drink_potion".equals(type) && (parsed.count != 1 || dev.aicompanion.entity.CompanionDrinking.Kind.byId(item) == null || !AUTO.equals(slot) || !NEAR_PLAYER.equals(location))) throw invalid();
        // A marker is named by the player's own word: 1..24 characters, never a coordinate triple.
        if (("remember_place".equals(type) || "go_to_place".equals(type))
                && (!dev.aicompanion.entity.CompanionMarkerNames.valid(item) || parsed.count != 1 || !NEAR_PLAYER.equals(location))) throw invalid();
    }

    /** Turns the validated step into the queued steps: a long obtain or craft, a field or a big gather is split as the plan has room. */
    private static void queueSteps(List<PlannedAction> result, JsonArray steps, int index, ParsedStep parsed) {
        if (splitLongOrder(result, steps, index, parsed)) return;
        normalizeMineAndHunt(parsed);
        normalizeCrops(parsed);
        // A larger field is the same field in consecutive steps of at most 16 tiles.
        if ("farm_crops".equals(parsed.type) && parsed.count != PlannedAction.ALL_CARRIED) { splitFarm(result, parsed); return; }
        normalizePen(parsed);
        splitGather(result, parsed);
    }

    /** A long obtain or craft is folded into stack-sized steps before the rest of the action is normalized. */
    private static boolean splitLongOrder(List<PlannedAction> result, JsonArray steps, int index, ParsedStep parsed) {
        if ("obtain_item".equals(parsed.type) && parsed.count > STACK) { splitObtain(result, steps, index, parsed); return true; }
        if ("craft_item".equals(parsed.type) && parsed.count > STACK) { splitCraft(result, parsed); return true; }
        return false;
    }

    private static void normalizeMineAndHunt(ParsedStep parsed) {
        if ("mine_ore".equals(parsed.type)) {
            var kind = dev.aicompanion.entity.CompanionOre.Kind.of(parsed.item);
            if (kind == null) throw invalid();
            parsed.item = MINECRAFT + kind.key() + "_ore";
        }
        if ("hunt_animals".equals(parsed.type)) {
            var game = dev.aicompanion.entity.CompanionGame.Kind.of(parsed.item);
            if (game == null && !dev.aicompanion.entity.CompanionGame.anyKind(parsed.item)) throw invalid();
            parsed.item = game == null ? parsed.item.equals("food") ? "food" : "any"
                    : (dev.aicompanion.entity.CompanionGame.foodRun(parsed.item) ? "food:" : MINECRAFT) + game.key;
        }
    }

    /**
     * Bone meal goes on the sapling nearest the player (one; «oak_sapling», «saplings» say the same), or on young crops as
     * harvest_crops names them (the meal itself named: any crop).
     */
    private static void normalizeCrops(ParsedStep parsed) {
        String type = parsed.type;
        String meal = "use_bone_meal".equals(type) ? parsed.item.toLowerCase(java.util.Locale.ROOT).replaceFirst("^" + MINECRAFT, "") : "";
        if (meal.contains("sapling") || meal.contains("propagule") || meal.equals("tree")) { parsed.item = "sapling"; parsed.count = 1; return; }
        if (!("farm_crops".equals(type) || "harvest_crops".equals(type) || "use_bone_meal".equals(type))) return;
        if (meal.equals("bone_meal")) parsed.item = "any";
        // One of the crops, a pumpkin and a melon too (each named by its seeds), or for a harvest any of them; anything else spoils the plan.
        var crop = dev.aicompanion.entity.CompanionCrops.Kind.of(parsed.item);
        // All of it (count 0) may be several kinds: «all» (also «any», «crops») and «seeds». A number, or no item, is wheat.
        String every = "farm_crops".equals(type) && parsed.count == PlannedAction.ALL_CARRIED ? parsed.item.replaceFirst("^" + MINECRAFT, "") : "";
        if (crop == null && !dev.aicompanion.entity.CompanionCrops.anyKind(parsed.item) && !"seeds".equals(every)) throw invalid();
        parsed.item = crop != null ? crop.seedId() : "seeds".equals(every) ? every : !every.isEmpty() ? "all" : "farm_crops".equals(type) ? MINECRAFT + "wheat_seeds" : "any";
    }

    private static void normalizePen(ParsedStep parsed) {
        if (!("build_pen".equals(parsed.type) || "breed_animals".equals(parsed.type))) return;
        var animal = dev.aicompanion.entity.CompanionGame.Kind.of(parsed.item);
        if (animal == null && !dev.aicompanion.entity.CompanionGame.anyKind(parsed.item) || parsed.count > dev.aicompanion.entity.CompanionGame.MAX_PEN) throw invalid();
        parsed.item = animal == null ? "any" : MINECRAFT + animal.key;
    }

    /**
     * A leaf order of several stacks is carried as growing targets of a stack each while the plan has room for them, the bag
     * checked against the whole count: «добудь 500 листвы» is targets of 64 up to 448 and the whole 500, not refused for being
     * longer than a stack. The split fits the steps the plan has left after the written steps still to come. With no room for a
     * step a stack the last one carries the rest (768 beside another step is eleven steps for twelve stacks: 64 up to 640, then
     * 768 — 128 in the last), and the plan is no refusal.
     */
    private static void splitObtain(List<PlannedAction> result, JsonArray steps, int index, ParsedStep parsed) {
        int budget = MAX_STEPS - result.size() - (steps.size() - 1 - index);
        int chunks = Math.min(budget, (parsed.count + STACK - 1) / STACK);
        if (chunks < 1) throw invalid();
        for (int part = 1; part < chunks; part++)
            result.add(new PlannedAction(parsed.type, 0, STACK * part, parsed.item, parsed.slot, parsed.location, false, part > 1));
        result.add(new PlannedAction(parsed.type, 0, parsed.count, parsed.item, parsed.slot, parsed.location, false, chunks > 1));
        if (result.size() > MAX_STEPS) throw invalid();
    }

    /** «Скрафти 128 досок»: steps of a stack each, the last one the rest, so the server plans a stack at a time as it always did — a step that falls short is the runner's «get it», with the stacks before it made. */
    private static void splitCraft(List<PlannedAction> result, ParsedStep parsed) {
        addStacks(result, new PlannedAction(parsed.type, 0, parsed.count, parsed.item, parsed.slot, parsed.location));
        if (result.size() > MAX_STEPS) throw invalid();
    }

    /** A field larger than one step is a run of steps of at most 16 tiles each. */
    private static void splitFarm(List<PlannedAction> result, ParsedStep parsed) {
        for (int left = parsed.count; left > 0; left -= dev.aicompanion.entity.CompanionCrops.MAX_TILES)
            result.add(new PlannedAction(parsed.type, 0, Math.min(dev.aicompanion.entity.CompanionCrops.MAX_TILES, left), parsed.item, parsed.slot, parsed.location));
        if (result.size() > MAX_STEPS) throw invalid();
    }

    /** One wood or ore step is time-bounded; a larger honest request becomes consecutive steps of at most 16 (or the work's own chunk). */
    private static void splitGather(List<PlannedAction> result, ParsedStep parsed) {
        if ("gather_wood".equals(parsed.type) || "mine_ore".equals(parsed.type) || "hunt_animals".equals(parsed.type)) {
            int chunk = "mine_ore".equals(parsed.type) ? dev.aicompanion.entity.CompanionWork.MAX_ORE
                    : "hunt_animals".equals(parsed.type) ? dev.aicompanion.entity.CompanionWork.MAX_GAME : WOOD_STEP;
            // The parts after the first are marked continuation: they belong to the one order and share its stock.
            int part = 0;
            for (int left = parsed.count; left > 0; left -= chunk, part++)
                result.add(new PlannedAction(parsed.type, 0, Math.min(chunk, left), parsed.item, parsed.slot, parsed.location, false, "mine_ore".equals(parsed.type) && part > 0));
        } else result.add(new PlannedAction(parsed.type, "wait".equals(parsed.type) ? parsed.seconds : 0, parsed.count, parsed.item, parsed.slot, parsed.location));
        if (result.size() > MAX_STEPS) throw invalid();
    }

    private static boolean validItemId(String item) { return ITEM_ID.matcher(item).matches(); }

    private static boolean validTaggedItemId(String item) { return item.startsWith(TAG_PREFIX) && validItemId(item.substring(TAG_PREFIX.length())); }

    /** A validated plan: the steps as the model wrote them and the repeat it asked for, 1 when it named none. */
    public record DecodedPlan(List<PlannedAction> actions, int repeat) { }

    /**
     * The written steps as the queue runs them: the go_to_place steps {@code repeat} times in order, and every other step
     * — a remembered place, a block the wording added — once before the walk; the same list when the repeat is one.
     */
    public static List<PlannedAction> repeated(List<PlannedAction> actions, int repeat) {
        if (repeat <= 1) return actions;
        List<PlannedAction> once = actions.stream().filter(step -> !"go_to_place".equals(step.type())).toList();
        List<PlannedAction> walk = actions.stream().filter(step -> "go_to_place".equals(step.type())).toList();
        List<PlannedAction> result = new ArrayList<>(once.size() + walk.size() * repeat);
        result.addAll(once);
        for (int copy = 0; copy < repeat; copy++) result.addAll(walk);
        return List.copyOf(result);
    }

    /** These rules apply to both the decoded plan and the steps produced by the player's wording. */
    static void requireValidSteps(List<PlannedAction> steps) {
        if (steps.size() > MAX_STEPS) throw invalid();
        requireStandalone(steps);
        requirePortalLast(steps);
    }

    /** A long goal, death conversation or boat order has its own execution path. */
    private static void requireStandalone(List<PlannedAction> steps) {
        if (steps.size() > 1 && steps.stream().anyMatch(step ->
                "pursue_goal".equals(step.type()) || "row_boat".equals(step.type())
                        || CompanionDeathCommands.ACTIONS.contains(step.type()))) throw invalid();
    }

    /** Any step after it would end the walk to the portal at once, or find him in another world. */
    private static void requirePortalLast(List<PlannedAction> steps) {
        for (int i = 0; i < steps.size() - 1; i++) if ("enter_portal".equals(steps.get(i).type())) throw invalid();
    }

    /**
     * A building the model named that the catalogue lacks keeps its own message (what is like it); any other fault is an
     * invalid plan that carries, for the journal, where it was refused: the step and the rule's line, or the exception.
     */
    static IllegalStateException refusedOrInvalid(RuntimeException exception, String at) {
        if (exception instanceof IllegalStateException refused && refused.getMessage() != null && refused.getMessage().startsWith("Модель назвала постройку")) return refused;
        // An inner plan already said why: the outer answer keeps that reason.
        if (exception instanceof IllegalStateException inner && reason(inner) != null) return inner;
        IllegalStateException invalid = invalid();
        invalid.addSuppressed(new Reason(at + ": " + where(exception)));
        return invalid;
    }

    /** The rule that refused (the method and line of the throw), or the class of an unexpected exception and its line. */
    private static String where(RuntimeException exception) {
        String line = java.util.Arrays.stream(exception.getStackTrace())
                .filter(frame -> (CompanionPlanCodec.class.getName().equals(frame.getClassName())
                        || CompanionPlanWire.class.getName().equals(frame.getClassName())
                        || CompanionPlanReply.class.getName().equals(frame.getClassName()))
                        && !"invalid".equals(frame.getMethodName()))
                .findFirst().map(frame -> frame.getMethodName() + " " + frame.getFileName() + ":" + frame.getLineNumber()).orElse("?");
        boolean rule = exception instanceof IllegalStateException && exception.getMessage() != null && exception.getMessage().startsWith(INVALID);
        return (rule ? "rule " : exception.getClass().getSimpleName() + " in ") + line;
    }

    private static String clipped(String text) { return text.length() <= 200 ? text : text.substring(0, 200) + "…"; }

    /** The step in steps of a stack each, the last one the rest; a count of a stack or less, «всё» too, is the step itself. */
    static void addStacks(List<PlannedAction> result, PlannedAction step) {
        if (step.count() <= STACK) result.add(step);
        else for (int left = step.count(); left > 0; left -= STACK)
            result.add(new PlannedAction(step.type(), step.seconds(), Math.min(STACK, left), step.item(), step.slot(), step.location()));
    }

    /** Why the plan was refused, for the journal only (plan_rejected); null when the error carries none. */
    public static String reason(Throwable error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause() == cause ? null : cause.getCause())
            for (Throwable attached : cause.getSuppressed()) if (attached instanceof Reason reason) return reason.getMessage();
        return null;
    }

    /** Rides on the invalid plan's exception as a suppressed one, so the player's text and {@link #rejected} stay as they were. */
    private static final class Reason extends RuntimeException {
        Reason(String message) { super(message, null, false, false); }
    }

    private static final String INVALID = "Модель передала некорректный план";

    static IllegalStateException invalid() {
        return new IllegalStateException(INVALID + ". Никакие его шаги не запущены; повтори просьбу.");
    }

    /** True when the answer was rejected as a plan (not a transport or provider failure): the local route may answer instead. */
    public static boolean rejected(Throwable error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            String message = cause.getMessage();
            if (cause instanceof IllegalStateException && message != null
                    && (message.startsWith("Модель передала некорректный план")
                        || message.startsWith("Модель вернула пустой ответ")
                        || message.startsWith("Модель ответила текстом")
                        || message.startsWith("Ответ модели оборвался")
                        || message.startsWith("Просьба содержит слишком много шагов"))) return true;
            if (cause.getCause() == cause) break;
        }
        return false;
    }
}
