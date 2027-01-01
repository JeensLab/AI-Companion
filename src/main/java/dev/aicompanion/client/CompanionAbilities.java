package dev.aicompanion.client;

import dev.aicompanion.entity.CompanionAutonomy;
import dev.aicompanion.entity.CompanionNewYear;
import dev.aicompanion.entity.CompanionWorldClock;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.function.Predicate;

/**
 * The closed list of what the player can ask him to do, kept honest by the code's own closed lists: every ability names
 * plan actions the codec accepts or deeds the autonomy can take up, and every accepted action and every deed belongs to
 * an ability. A new plan action or deed without a phrase fails the abilities GameTest, naming the constant (in the game
 * it is only logged); a phrase about something the code has no action or deed for fails the same way, so the list cannot drift
 * from the code. «Что ты умеешь» and «расскажи 10 умений» are answered from it without a model request, as a random
 * selection drawn without repeats that says how many of the list it shows, so two asks do not read back the same
 * five and five lines are not taken for all of them (idea 4NTZD, issue #105).
 *
 * Scope: everything the player can ask him to do, including the local camera key, aimed block order and clock questions, the plan codec's actions
 * and the autonomy deeds ({@link CompanionAutonomy.Deed}). Passive behaviour — the health
 * bar, damage numbers, his gaze, idle murmurs, music by the fire — is not something the player asks for and is
 * deliberately not an ability.
 */
public final class CompanionAbilities {
    /**
     * One ability the player may hear about: a short phrase, the plan actions that really do it, and the autonomy deeds
     * that do it without an order.
     */
    public record Ability(String phrase, List<String> actions, List<String> deeds) { }

    /** «Что ты умеешь» names five: the headline works, one short phrase each. */
    public static final int DEFAULT_COUNT = 5;
    /** An ability is one phrase of a list, not a paragraph: a longer one is a wall of text. */
    public static final int MAX_PHRASE = 70;
    /** Bound only to a local key, never accepted from a model plan. */
    public static final String CAMERA_ACTION = "companion_camera";
    /** A phrase the chat answers itself («это тебе»), never accepted from a model plan. */
    public static final String KEEP_GIFT_ACTION = "keep_gift";
    /** A bet the chat starts itself, never accepted from a model plan. */
    public static final String BREATH_BET_ACTION = "underwater_bet";
    /** A fact the chat tells itself, never accepted from a model plan. */
    public static final String FACT_ACTION = "tell_fact";
    private static final String FACTS_PHRASE = "рассказываю факты о Minecraft: «расскажи факт»";
    private static final String RETURN_SPARE_PHRASE = "лишний подаренный инструмент бросаю тебе обратно";
    private static final String DRAGON_BLADE_PHRASE = "рублю севшего на портал дракона, когда все кристаллы разбиты";
    private static final String FORTRESS_PHRASE = "нахожу в Незере адскую крепость и веду к ней";
    private static final String BUILDINGS_PHRASE = "веду к деревне или особняку, в пустыню или джунгли, говорю, где они";
    private static final String CRYSTAL_CAGE_PHRASE = "выламываю решётку вокруг кристалла Края";
    private static final String CRYSTAL_BLOW_PHRASE = "без лука разбиваю кристаллы Края мечом со столба";

    /**
     * Headline order: what a player asks about first comes first. An action may serve two phrases (obtain_item is both the
     * gathering of a named thing and the chores a tool in hand does), and every action of the codec and every deed of the
     * autonomy is named at least once.
     */
    private static final String SAMPLE_ORDER_PHRASE = "приношу предметы по образцу из твоей руки";
    private static final String FOUNDATION_PHRASE = "расчищаю площадки и кладу фундаменты через меню стройки";
    private static final String SITE_CHEST_PHRASE = "беру материалы из сундуков на стройке и рядом с ней";
    private static final String PLAYER_BLOCKS_PHRASE = "достраиваю дом с учётом твоих замен в чертеже";
    private static final String ACTIVITY_OFFER_PHRASE = "предлагаю подходящие дела и берусь за них после твоего согласия";
    private static final String SHIELD_COVER_PHRASE = "прикрываю тебя щитом от стрел";
    private static final String BUILD_WAY_PHRASE = "строю себе столб к недоступному блоку";
    private static final String DANGER_PHRASE = "перед боем оцениваю силы: от толпы, которая мне не по силам, отхожу";
    private static final String BOW_DISTANCE_PHRASE = "с луком пячусь от медленного врага и стреляю, если сзади безопасно";
    private static final String PORTAL_ROAD_PHRASE = "вожу в Незер и обратно через портал";
    private static final String IRON_DOORS_PHRASE = "прохожу железные двери по кнопке, рычагу или плите";
    private static final String CARRY_HOME_PHRASE = "отношу добычу в домашние сундуки и возвращаюсь";
    private static final String MOVE_PHRASE = "переношу вещи из сундуков в одном месте в сундуки в другом";
    private static final String CLOCK_PHRASE = "говорю, сколько до рассвета, какая луна, идёт ли дождь и про сон";
    private static final String SNOWBALLS_PHRASE = "играю с тобой в снежки настоящими снежками";
    private static final List<Ability> DECLARED = List.of(
            new Ability("добываю дерево, камень, землю, руду и разные вещи, обтёсываю брёвна",
                    List.of("gather_wood", "gather_stone", "gather_dirt", "gather_loose", "mine_ore", "obtain_item", "pick_up"),
                    List.of("WOOD", "STONE", "COAL", "IRON")),
            new Ability(BUILD_WAY_PHRASE, List.of("obtain_item"), List.of()),
            new Ability("делаю вещи и плавлю руду в печи, себе — меч и щит", List.of("craft_item", "smelt_items"),
                    List.of("PICK", "COOK", "SMELT_IRON", "IRON_PICK", "SWORD", "SHIELD", "COLLECT")),
            new Ability("варю на зельеварке зелья лечения, огнестойкости и силы", List.of("brew_potions"), List.of()),
            new Ability("строю дом, деревенские постройки, башню, стену и загон", List.of("build_house", "build_pen"), List.of()),
            new Ability("делаю грядки, удобряю их костной мукой, собираю урожай и компост", List.of("farm_crops", "harvest_crops", "use_bone_meal", "compost_items"), List.of()),
            new Ability("раскладываю вещи в сундуки, бочки, печи и воронки, забираю их оттуда", List.of("store_items", "take_items", "sort_chests"),
                    List.of("STORE", "TAKE_WOOD", "TAKE_STONE")),
            new Ability(CARRY_HOME_PHRASE, List.of("store_items", "come"), List.of()),
            new Ability(MOVE_PHRASE, List.of("store_items", "come"), List.of()),
            new Ability("развожу животных и охочусь на них", List.of("breed_animals", "hunt_animals"), List.of("HUNT")),
            new Ability("заманиваю животных кормом в загон", List.of("build_pen"), List.of()),
            new Ability("помогаю тебе рубить: валю соседнее дерево и отдаю брёвна", List.of("gather_wood", "give_items"), List.of("HELP_CHOP", "HELP_GIVE")),
            new Ability("стригу овец, дою коров, собираю яйца и мёд", List.of("obtain_item"), List.of()),
            new Ability("бьюсь с монстрами, охраняю тебя и метки", List.of("hunt_mobs", "protect", "stop_protect"), List.of()),
            new Ability(SHIELD_COVER_PHRASE, List.of("protect"), List.of()),
            new Ability(DRAGON_BLADE_PHRASE, List.of("hunt_mobs"), List.of()),
            new Ability("хожу за тобой, жду, гуляю, прихожу на зов и по «тп ко мне»", List.of("follow", "wait", "come", "wander", "stop"), List.of()),
            new Ability("захожу к тебе в помещение и закрываю за собой дверь", List.of("enter_room"), List.of()),
            new Ability(IRON_DOORS_PHRASE, List.of("follow", "come"), List.of()),
            new Ability("подбираю то, что лежит рядом, и воткнувшиеся стрелы", List.of("pick_up"), List.of()),
            new Ability("запоминаю места и твой дом, вожу тебя туда", List.of("remember_place", "go_to_place", "set_home"), List.of()),
            new Ability(PORTAL_ROAD_PHRASE, List.of("go_to_place"), List.of()),
            new Ability("строю портал, генератор булыжника, голема и снеговика", List.of("build_portal", "build_cobble_gen", "build_golem"), List.of()),
            // The Nether trip is no plan action of its own: obtain_item sends him through a lit portal nearby and back.
            new Ability("хожу в Незер за кварцем и незераком, если рядом портал", List.of("obtain_item"), List.of()),
            new Ability("иду в нужную сторону и захожу первым в портал Незера или Края", List.of("walk_heading", "enter_portal"), List.of()),
            new Ability("сажусь за вёсла, везу тебя по заданному курсу и причаливаю по команде", List.of("row_boat"), List.of()),
            new Ability(BUILDINGS_PHRASE, List.of("walk_heading"), List.of()),
            new Ability(FORTRESS_PHRASE, List.of("walk_heading"), List.of()),
            new Ability("у большой воды по слову «обходим» веду тебя берегом вокруг", List.of("walk_heading"), List.of()),
            new Ability("помню портал, через который мы пришли, и веду к нему обратно", List.of("walk_heading"), List.of()),
            new Ability("веду по оку к крепости Края, до самого портала, и вставляю очи", List.of("walk_heading", "open_end_portal"), List.of()),
            new Ability("рыбачу удочкой и иногда ловлю рыбу сам у воды", List.of("fish"), List.of("FISH")),
            new Ability("спорю, кто дольше под водой, и засекаю время с берега", List.of(BREATH_BET_ACTION), List.of()),
            new Ability("ложусь спать в кровать, когда сон включён в настройках", List.of("sleep"), List.of()),
            new Ability("пью свои зелья лечения, огнестойкости и силы", List.of("drink_potion"), List.of()),
            new Ability("ем из своей сумки, когда ты просишь поесть", List.of("eat_food"), List.of()),
            new Ability(CLOCK_PHRASE, List.of(CompanionWorldClock.ACTION), List.of()),
            new Ability("осматриваю местность и веду к замеченной пещере, руде или лаве", List.of("survey_terrain", "recall_landmark", "guide_landmark"), List.of()),
            new Ability("помню наш спуск и вывожу из пещеры", List.of("find_cave_exit"), List.of()),
            new Ability("помню твои смерти и что там выпало, вожу к ним", List.of("recall_death", "guide_death"), List.of()),
            new Ability("ищу и приручаю кота, пса или попугая", List.of("tame_cat", "tame_dog", "tame_parrot"), List.of()),
            new Ability("рассказываю о питомцах и где их видел", List.of("cat_status", "dog_status", "parrot_status", "pet_location"), List.of()),
            new Ability("приручаю лошадь, осла, мула или верблюда и еду за тобой, ламу веду", List.of("tame_horse", "ride_horse", "dismount_horse"), List.of()),
            new Ability("нахожу своих питомцев и зову их за собой", List.of("find_cat", "find_dog", "find_parrot", "follow_cat", "follow_dog", "follow_parrot"), List.of()),
            new Ability("оставляю питомцев сидеть здесь или дома", List.of("sit_cat", "sit_dog", "sit_parrot"), List.of()),
            new Ability("надеваю снаряжение, чиню вещи и снимаю чары", List.of("equip_item", "unequip_item", "repair_item", "disenchant_item"), List.of()),
            new Ability("улучшаю алмазные вещи до незерита на кузнечном столе", List.of(dev.aicompanion.entity.CompanionSmithing.ACTION), List.of()),
            new Ability("беру подаренный инструмент в дело или в запас", List.of(KEEP_GIFT_ACTION), List.of()),
            new Ability("подаренную броню получше сразу надеваю", List.of(KEEP_GIFT_ACTION), List.of()),
            new Ability(RETURN_SPARE_PHRASE, List.of(KEEP_GIFT_ACTION), List.of()),
            new Ability(SAMPLE_ORDER_PHRASE, List.of("take_items", "give_items"), List.of()),
            new Ability("выбрасываю на землю лишнее и то, что скажешь", List.of("drop_items"), List.of()),
            new Ability("даю тебе вещи и ставлю блоки", List.of("give_items", "give_wood", "place_block"), List.of()),
            new Ability("ломаю стоящий рядом блок и отдаю тебе", List.of("break_block"), List.of()),
            new Ability("ломаю один блок под твоим прицелом и подбираю добычу", List.of(CompanionBlockOrder.ACTION), List.of()),
            new Ability("могу показать тебе мир своими глазами по клавише камеры", List.of(CAMERA_ACTION), List.of()),
            new Ability("ищу торговцев и торгую с ними", List.of("scout_traders", "trade_items"), List.of()),
            new Ability("рассказываю о мечте, сам собираю материалы и строю", List.of(dev.aicompanion.dream.Dreams.QUESTION), List.of("DREAM")),
            new Ability(FOUNDATION_PHRASE, List.of("build_house"), List.of()),
            new Ability(SITE_CHEST_PHRASE, List.of("build_house"), List.of()),
            new Ability(PLAYER_BLOCKS_PHRASE, List.of("build_house"), List.of()),
            new Ability(ACTIVITY_OFFER_PHRASE, List.of("obtain_item", "store_items", "harvest_crops", "scout_traders"), List.of()),
            new Ability("берусь за долгую цель — броня, Незер, дракон — иду, докуда смогу", List.of("pursue_goal"), List.of()),
            new Ability("подсказываю, что дальше по дороге к дракону и чего не хватает", List.of("pursue_goal"), List.of()),
            new Ability("спускаюсь в шахту за алмазами и приношу их тебе", List.of("pursue_goal"), List.of()),
            new Ability("сбиваю кристаллы Края стрелами", List.of("pursue_goal"), List.of()),
            new Ability(CRYSTAL_CAGE_PHRASE, List.of("pursue_goal"), List.of()),
            new Ability(CRYSTAL_BLOW_PHRASE, List.of("pursue_goal"), List.of()),
            new Ability(DANGER_PHRASE, List.of("hunt_mobs", "protect"), List.of()),
            new Ability(BOW_DISTANCE_PHRASE, List.of("hunt_mobs", "protect"), List.of()),
            new Ability(FACTS_PHRASE, List.of(FACT_ACTION), List.of()),
            new Ability("играю на гитаре у костра", List.of("campfire_song"), List.of()),
            new Ability("машу рукой, кланяюсь, танцую, прыгаю и сажусь рядом по просьбе", List.of(dev.aicompanion.entity.CompanionGestures.ACTION), List.of()),
            new Ability(SNOWBALLS_PHRASE, List.of(CompanionNewYear.SNOWBALLS), List.of()),
            new Ability("запускаю салют настоящими ракетами и сам их делаю", List.of(CompanionNewYear.FIREWORKS), List.of()));

    private static final List<Ability> ALL = loaded(DECLARED);

    /** The source of an answer the player did not seed: the same ask twice must not read back the same five. */
    private static final Random RANDOM = new Random();

    private CompanionAbilities() { }

    /** The registry, in its declared order; the answer draws from it in any order. */
    public static List<Ability> all() { return ALL; }

    /** The phrases alone, in that order: what the answer may say. */
    public static List<String> phrases() {
        List<String> phrases = new ArrayList<>();
        for (Ability ability : ALL) phrases.add(ability.phrase());
        return List.copyOf(phrases);
    }

    /** How many abilities there are: «расскажи все умения» shows them all. */
    public static int size() { return ALL.size(); }

    /** The answer to the local command «companion abilities <count>»: that many abilities, one short phrase each. */
    public static String answer(String command) {
        return answer(command, RANDOM, AbilitySettings.DEFAULT);
    }

    /**
     * The same answer from a given source, so a test can hold the draw still. Two asks must not read back the same
     * five: the registry is drawn at random and a phrase never appears twice in one answer.
     */
    public static String answer(String command, Random random) {
        return answer(command, random, AbilitySettings.DEFAULT);
    }

    /** The same answer with the player's switches. */
    public static String answer(String command, AbilitySettings settings) {
        return answer(command, RANDOM, settings);
    }

    public static String answer(String command, Random random, AbilitySettings settings) {
        List<Ability> available = available(settings);
        List<Ability> shown = selection(available, count(command), random);
        // The five are a sample: the header says how many there are, so the player does not take it for the whole list.
        StringBuilder text = new StringBuilder("Умею вот что (" + shown.size() + " из " + available.size() + "): ");
        for (int i = 0; i < shown.size(); i++) {
            if (i > 0) text.append("; ");
            text.append(i + 1).append(") ").append(shown.get(i).phrase());
        }
        return text.append('.').toString();
    }

    /** One way an ability can be hidden: the condition and whether the switch behind it is on. */
    private record Rule(Predicate<Ability> hides, boolean enabled) { }

    private static List<Ability> available(AbilitySettings settings) {
        List<Rule> rules = rules(settings);
        return ALL.stream().filter(ability -> rules.stream().noneMatch(rule -> !rule.enabled() && rule.hides().test(ability))).toList();
    }

    /** Every switch of the list in one table: what it hides and where its value comes from. */
    private static List<Rule> rules(AbilitySettings settings) {
        return List.of(
                new Rule(a -> a.actions().contains(dev.aicompanion.dream.Dreams.QUESTION), settings.enabled(AbilitySettings.Switch.DREAMS)),
                new Rule(a -> a.actions().contains(CAMERA_ACTION), settings.enabled(AbilitySettings.Switch.CAMERA)),
                new Rule(a -> !Collections.disjoint(a.actions(), List.of(CompanionNewYear.SNOWBALLS, CompanionNewYear.FIREWORKS)),
                        !dev.aicompanion.OpenRouterConfig.SPEC.isLoaded() || dev.aicompanion.OpenRouterConfig.NEW_YEAR.get()),
                new Rule(a -> a.actions().contains(dev.aicompanion.entity.CompanionGestures.ACTION), CompanionGestureCommands.on.getAsBoolean()),
                new Rule(a -> a.phrase().equals(CLOCK_PHRASE), CompanionClockCommands.on()),
                new Rule(a -> a.deeds().contains("HELP_CHOP"), settings.enabled(AbilitySettings.Switch.CHOP_HELP)),
                new Rule(a -> a.phrase().equals(IRON_DOORS_PHRASE), settings.enabled(AbilitySettings.Switch.IRON_DOORS)),
                new Rule(a -> a.actions().contains("enter_room"), settings.enabled(AbilitySettings.Switch.ROOM_ENTRY)),
                new Rule(a -> a.phrase().equals(FOUNDATION_PHRASE), settings.enabled(AbilitySettings.Switch.FOUNDATION)),
                new Rule(a -> a.phrase().equals(SITE_CHEST_PHRASE), settings.enabled(AbilitySettings.Switch.SITE_CHEST)),
                new Rule(a -> a.phrase().equals(PLAYER_BLOCKS_PHRASE), settings.enabled(AbilitySettings.Switch.PLAYER_BLOCKS)),
                new Rule(a -> a.phrase().equals(ACTIVITY_OFFER_PHRASE), settings.enabled(AbilitySettings.Switch.ACTIVITY_OFFERS)),
                new Rule(a -> a.phrase().equals(BUILD_WAY_PHRASE), settings.enabled(AbilitySettings.Switch.BUILD_WAY)),
                new Rule(a -> a.phrase().equals(SAMPLE_ORDER_PHRASE), settings.enabled(AbilitySettings.Switch.SAMPLE_ORDER)),
                new Rule(a -> a.phrase().equals(FORTRESS_PHRASE), settings.enabled(AbilitySettings.Switch.FINDS_BUILDINGS)),
                new Rule(a -> a.phrase().equals(BUILDINGS_PHRASE), settings.enabled(AbilitySettings.Switch.LEADS_TO_BUILDINGS)),
                new Rule(a -> a.phrase().equals(DRAGON_BLADE_PHRASE), settings.enabled(AbilitySettings.Switch.SWORD_AT_DRAGON)),
                new Rule(a -> a.phrase().equals(CRYSTAL_CAGE_PHRASE),
                        settings.enabled(AbilitySettings.Switch.BUILD_WAY) && settings.enabled(AbilitySettings.Switch.CRYSTAL_CAGES)),
                new Rule(a -> a.phrase().equals(CRYSTAL_BLOW_PHRASE),
                        settings.enabled(AbilitySettings.Switch.BUILD_WAY) && settings.enabled(AbilitySettings.Switch.CRYSTALS_BY_HAND)),
                new Rule(a -> a.phrase().equals(FACTS_PHRASE), CompanionFactCommands.on.getAsBoolean()),
                new Rule(a -> a.actions().contains(CompanionBlockOrder.ACTION), settings.enabled(AbilitySettings.Switch.BREAK_TARGET)),
                new Rule(a -> a.actions().contains("find_cave_exit"), settings.enabled(AbilitySettings.Switch.CAVE_EXIT)),
                new Rule(a -> !Collections.disjoint(a.actions(), CompanionDeathCommands.ACTIONS), settings.enabled(AbilitySettings.Switch.DEATH_PLACES)),
                new Rule(a -> a.phrase().equals(PORTAL_ROAD_PHRASE),
                        !dev.aicompanion.OpenRouterConfig.SPEC.isLoaded() || dev.aicompanion.OpenRouterConfig.PORTAL_ROAD.get()),
                new Rule(a -> a.actions().contains(BREATH_BET_ACTION),
                        !dev.aicompanion.OpenRouterConfig.SPEC.isLoaded() || dev.aicompanion.OpenRouterConfig.UNDERWATER_BET.get()),
                new Rule(a -> a.actions().contains("tame_horse"), settings.enabled(AbilitySettings.Switch.HORSE)),
                new Rule(a -> a.actions().contains("brew_potions"), CompanionBrewCommands.on()),
                new Rule(a -> a.actions().contains(dev.aicompanion.entity.CompanionSmithing.ACTION), CompanionSmithOrder.on()),
                new Rule(a -> a.phrase().equals(RETURN_SPARE_PHRASE),
                        !dev.aicompanion.OpenRouterConfig.SPEC.isLoaded() || dev.aicompanion.OpenRouterConfig.RETURN_SPARE_TOOLS.get()),
                new Rule(a -> a.actions().contains("row_boat"), settings.enabled(AbilitySettings.Switch.BOAT_CROSSING)),
                new Rule(a -> a.phrase().equals(CARRY_HOME_PHRASE), CompanionHaulCommands.on()),
                new Rule(a -> a.phrase().equals(MOVE_PHRASE), CompanionMoveCommands.on()),
                new Rule(a -> a.phrase().equals(SHIELD_COVER_PHRASE), CompanionWorkCommands.shieldCoverOn.getAsBoolean()),
                new Rule(a -> a.phrase().equals(BOW_DISTANCE_PHRASE),
                        !dev.aicompanion.OpenRouterConfig.SPEC.isLoaded() || dev.aicompanion.OpenRouterConfig.BOW_DISTANCE.get()),
                new Rule(a -> a.phrase().equals(DANGER_PHRASE), settings.enabled(AbilitySettings.Switch.DANGER_SENSE))
        );
    }

    /** That many abilities drawn from the registry without repeats: a shuffle of the whole list, cut to the count. */
    public static List<Ability> selection(int count, Random random) {
        return selection(ALL, count, random);
    }

    private static List<Ability> selection(List<Ability> available, int count, Random random) {
        List<Ability> pool = new ArrayList<>(available);
        Collections.shuffle(pool, random);
        return List.copyOf(pool.subList(0, Math.max(1, Math.min(available.size(), count))));
    }

    /**
     * A count the player said, clamped to the list: any number of digits means at most all of them, and no parse can
     * overflow on «расскажи 1000000000000 умений». «0 умений» is still one line rather than none.
     */
    public static int clampCount(String digits) {
        if (digits == null || digits.isEmpty()) return DEFAULT_COUNT;
        String significant = digits.replaceFirst("^0+(?!$)", "");
        // Longer than any count the list can hold: all of it, and Integer.parseInt never sees the long digits.
        if (significant.length() > 9) return ALL.size();
        return Math.max(1, Math.min(ALL.size(), Integer.parseInt(significant)));
    }

    private static int count(String command) {
        var matcher = java.util.regex.Pattern.compile("companion abilities\\s+(\\d+)").matcher(command == null ? "" : command);
        return matcher.find() ? clampCount(matcher.group(1)) : DEFAULT_COUNT;
    }

    /**
     * The registry as the game loads it: a mismatch with the code is written to the log, and the list stays as written. A
     * throw here failed the class, and «что ты умеешь» took the game down (review 24.11: fish merged without its phrase).
     */
    public static List<Ability> loaded(List<Ability> declared) {
        try {
            return verify(declared);
        } catch (IllegalStateException mismatch) {
            dev.aicompanion.AICompanionMod.LOGGER.error("AI Companion: {}", mismatch.getMessage());
            return List.copyOf(declared);
        }
    }

    /**
     * Both directions against the code: a phrase without a real plan action or deed, an action the codec does not accept,
     * or a deed the autonomy does not have, is a bug of this file, not a plan the codec would refuse later. The abilities
     * GameTest runs it on the shipped list and on probe lists and fails naming the constant; the game only logs it (loaded).
     */
    public static List<Ability> verify(List<Ability> declared) {
        Set<String> claimedActions = new HashSet<>();
        Set<String> claimedDeeds = new HashSet<>();
        List<String> knownDeeds = CompanionAutonomy.deedNames();
        for (Ability ability : declared) {
            if (ability.phrase().isBlank() || ability.phrase().length() > MAX_PHRASE)
                throw new IllegalStateException("CompanionAbilities: not a short phrase: «" + ability.phrase() + "»");
            if (ability.actions().isEmpty() && ability.deeds().isEmpty())
                throw new IllegalStateException("CompanionAbilities: no action or deed behind «" + ability.phrase() + "»");
            for (String action : ability.actions()) {
                if (!CompanionPlanCodec.ACTIONS.contains(action) && !CompanionBlockOrder.ACTION.equals(action) && !CAMERA_ACTION.equals(action)
                        && !dev.aicompanion.dream.Dreams.QUESTION.equals(action)
                        && !KEEP_GIFT_ACTION.equals(action) && !BREATH_BET_ACTION.equals(action) && !FACT_ACTION.equals(action) && !CompanionWorldClock.ACTION.equals(action) && !CompanionNewYear.SNOWBALLS.equals(action) && !CompanionNewYear.FIREWORKS.equals(action)
                        && !dev.aicompanion.entity.CompanionGestures.ACTION.equals(action))
                    throw new IllegalStateException("CompanionAbilities: «" + ability.phrase() + "» names an action the codec refuses: " + action);
                claimedActions.add(action);
            }
            for (String deed : ability.deeds()) {
                if (!knownDeeds.contains(deed))
                    throw new IllegalStateException("CompanionAbilities: «" + ability.phrase() + "» names a deed the autonomy does not have: " + deed);
                claimedDeeds.add(deed);
            }
        }
        for (String action : CompanionPlanCodec.ACTIONS)
            if (!claimedActions.contains(action))
                throw new IllegalStateException("CompanionAbilities: the codec accepts " + action + ", but no ability names it");
        if (!claimedActions.contains(dev.aicompanion.dream.Dreams.QUESTION))
            throw new IllegalStateException("CompanionAbilities: missing dream question");
        if (!claimedActions.contains(CAMERA_ACTION))
            throw new IllegalStateException("CompanionAbilities: no ability names " + CAMERA_ACTION);
        if (!claimedActions.contains(CompanionBlockOrder.ACTION))
            throw new IllegalStateException("CompanionAbilities: no ability names " + CompanionBlockOrder.ACTION);
        if (!claimedActions.contains(CompanionWorldClock.ACTION))
            throw new IllegalStateException("CompanionAbilities: no ability names " + CompanionWorldClock.ACTION);
        for (String deed : knownDeeds)
            if (!claimedDeeds.contains(deed))
                throw new IllegalStateException("CompanionAbilities: the autonomy has the deed " + deed + ", but no ability names it");
        return List.copyOf(declared);
    }

}
