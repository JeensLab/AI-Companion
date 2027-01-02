package dev.aicompanion.gametest;

import dev.aicompanion.entity.CompanionInstantLines;
import dev.aicompanion.client.CompanionMemoryFlow;
import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionDangerAnswer;
import dev.aicompanion.client.CompanionDialogue;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionPlanCodec;
import dev.aicompanion.client.CompanionPlanRunner;
import dev.aicompanion.client.CompanionServerPlanPort;
import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.entity.CompanionActionResult;
import dev.aicompanion.entity.CompanionAgenda;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.entity.CompanionThrowOut;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** #271: «выброси порох» without the model: on the ground, not taken back by him; what is the player's or needed asks first. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionThrowOutTests {
    /** The game's Russian names of what the phrases are about; the test server runs en_us. */
    private static final Map<String, String> RU = Map.ofEntries(Map.entry("gunpowder", "Порох"), Map.entry("dirt", "Земля"), Map.entry("feather", "Перо"),
            Map.entry("iron_pickaxe", "Железная кирка"), Map.entry("stone_pickaxe", "Каменная кирка"), Map.entry("bread", "Хлеб"), Map.entry("diamond", "Алмаз"),
            Map.entry("bone", "Кость"), Map.entry("torch", "Факел"), Map.entry("string", "Нить"), Map.entry("iron_helmet", "Железный шлем"), Map.entry("rotten_flesh", "Гнилая плоть"), Map.entry("cobblestone", "Булыжник"), Map.entry("fishing_rod", "Удочка"));

    private static String route(String phrase) {
        return CompanionLocalCommands.route(phrase, "Олег", item -> RU.getOrDefault(BuiltInRegistries.ITEM.getKey(item).getPath(), "?"), List.of(), false);
    }

    @GameTest(template = "empty")
    public static void thePhrasesOfThrowingOutNeedNoModel(GameTestHelper h) {
        for (String[] said : new String[][]{
                {"выброси порох", "minecraft:gunpowder"}, {"Олег, выбрось порох!", "minecraft:gunpowder"}, {"выкинь землю и перья", "minecraft:dirt,minecraft:feather"},
                {"порох выкинь", "minecraft:gunpowder"}, {"можешь выкинуть порох?", "minecraft:gunpowder"}, {"ну выкинь-ка всю землю из сумки", "minecraft:dirt"},
                {"выброси 10 земли", "minecraft:dirt*10"}, {"выброси пару перьев и порох", "minecraft:feather*2,minecraft:gunpowder"},
                {"выброси кирку", "pickaxe*1"}, {"выброси железную кирку", "minecraft:iron_pickaxe*1"}, {"выбрось гнилую плоть", "minecraft:rotten_flesh*1"},
                {"выброси лишнее", "spare"}, {"выброси всё лишнее", "spare"}, {"выкинь весь мусор", "spare"}, {"выброси лишние вещи, пожалуйста", "spare"},
                {"выброси лишнее, кроме пороха", "spare,-minecraft:gunpowder"}, {"выброси землю и всё лишнее", "minecraft:dirt,spare"},
                {"освободи место в сумке", "spare"}, {"Олег, освободи ячейку в инвентаре", "spare"}}) {
            String command = route(said[0]);
            h.assertTrue(("companion work drop_items 0 " + said[1]).equals(command), "«" + said[0] + "» became " + command);
        }
        List<PlannedAction> plan = CompanionLocalCommands.actions(route("выброси порох"));
        h.assertTrue(plan.size() == 1 && plan.getFirst().type().equals("drop_items") && plan.getFirst().slot().equals("auto"), "Plan: " + plan);
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void whatIsNoOrderToThrowOutIsNotOne(GameTestHelper h) {
        for (String phrase : new String[]{"не выбрасывай порох", "не выкидывай землю", "порох не выбрасывай", "зачем ты выбросил порох?", "зачем ты выбросил порох",
                "ты выбросил порох?", "выбросил порох", "выкинуть порох?", "выброси порох потом", "потом выброси порох", "выброси порох и иди домой",
                "выброси порох, а землю оставь", "Вася, выброси порох", "выброси всё", "выброси всё кроме алмазов", "выброси что-нибудь", "выброси это", "выброси",
                "выброси из головы", "освободи место", "освободи сумку", "не освобождай место в сумке", "выброси мой порох", "если найдёшь, выброси порох", "он сказал выброси порох", "выброси порох в сундук", "выброси снежок в крипера"}) {
            String command = route(phrase);
            h.assertTrue(command == null || !command.contains("drop_items"), "«" + phrase + "» became " + command);
        }
        String give = route("выбрось мне порох");
        h.assertTrue("companion work give_items 64 minecraft:gunpowder".equals(give), "«выбрось мне порох» became " + give);
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void theModelMayThrowOutButNotSayTheYes(GameTestHelper h) {
        var plan = CompanionPlanCodec.parsePlan(com.google.gson.JsonParser.parseString(
                "[{\"action\":\"drop_items\",\"item\":\"minecraft:gunpowder\"},{\"action\":\"drop_items\",\"item\":\"spare\",\"count\":0},{\"action\":\"drop_items\",\"item\":\"minecraft:dirt\",\"count\":100}]"));
        h.assertTrue(plan.size() == 3 && plan.getFirst().count() == 0 && plan.getLast().count() == 100, "Plan: " + plan);
        for (String bad : new String[]{"[{\"action\":\"drop_items\",\"item\":\"spare\",\"slot\":\"confirm\"}]", "[{\"action\":\"drop_items\"}]",
                "[{\"action\":\"drop_items\",\"item\":\"all\"}]", "[{\"action\":\"drop_items\",\"item\":\"minecraft:dirt,minecraft:diamond\"}]",
                "[{\"action\":\"drop_items\",\"item\":\"minecraft:dirt\",\"count\":-1}]"}) {
            try {
                CompanionPlanCodec.parsePlan(com.google.gson.JsonParser.parseString(bad));
                h.fail("Accepted: " + bad);
            } catch (IllegalStateException refused) { }
        }
        h.succeed();
    }

    /** Thrown to the side, he never takes it back; the player does. */
    @GameTest(template = "large_search", timeoutTicks = 600)
    public static void thrownOutStaysOnTheGroundForHimAndGoesToThePlayer(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        c.setItem(0, new ItemStack(Items.DIRT, 30));
        c.setItem(1, new ItemStack(Items.FEATHER, 3));
        c.setItem(2, new ItemStack(Items.DIAMOND, 2));
        var result = say(h, c, "выкинь землю и перья");
        h.assertTrue(result.success(), result.message());
        h.assertTrue(result.message().contains("×30") && result.message().contains("×3"), "Said: " + result.message());
        h.assertTrue(count(c, Items.DIRT) == 0 && count(c, Items.FEATHER) == 0 && count(c, Items.DIAMOND) == 2, c.getStoredItemsSummary());
        h.runAtTickTime(100, () -> {
            var all = CompanionEvents.executeAction(owner(h, c), "pick_up", "minecraft:any", 64);
            h.assertTrue(!all.success() && count(c, Items.DIRT) == 0, "«Подбери всё» took it back: " + all.message());
        });
        h.runAtTickTime(300, () -> {
            h.assertTrue(count(c, Items.DIRT) == 0 && count(c, Items.FEATHER) == 0 && lying(h, c, Items.DIRT) == 30, "He took it back: " + c.getStoredItemsSummary());
            ServerPlayer owner = owner(h, c);
            for (ItemEntity drop : h.getLevel().getEntitiesOfClass(ItemEntity.class, around(c), e -> e.getItem().is(Items.DIRT))) drop.playerTouch(owner);
            h.assertTrue(owner.getInventory().countItem(Items.DIRT) == 30, "The player could not take it: " + owner.getInventory().countItem(Items.DIRT));
            h.succeed();
        });
    }

    @GameTest(template = "large_search")
    public static void theNumberSaidAndNothingMore(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        c.setItem(0, new ItemStack(Items.DIRT, 30));
        h.assertTrue(say(h, c, "выброси 10 земли").success() && count(c, Items.DIRT) == 20 && lying(h, c, Items.DIRT) == 10, c.getStoredItemsSummary());
        var none = say(h, c, "выброси порох");
        h.assertTrue(!none.success() && none.message().contains("нет"), "Said: " + none.message());
        h.succeed();
    }

    /** «Лишнее» is what the full-bag rule says, the ordered and the given stay, and «кроме» too. */
    @GameTest(template = "large_search")
    public static void theSpareOnesGoByTheRuleOfTheFullBag(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        c.setItem(0, new ItemStack(Items.ROTTEN_FLESH, 7));
        c.setItem(1, new ItemStack(Items.GUNPOWDER, 2));
        c.setItem(2, new ItemStack(Items.DIAMOND, 2));
        c.setItem(3, new ItemStack(Items.IRON_PICKAXE));
        c.setItem(4, new ItemStack(Items.WOODEN_PICKAXE));
        c.setItem(5, new ItemStack(Items.COBBLESTONE, 64));
        c.setItem(6, new ItemStack(Items.STRING, 4));
        var result = say(h, c, "выброси всё лишнее, кроме пороха");
        h.assertTrue(result.success(), result.message());
        h.assertTrue(count(c, Items.ROTTEN_FLESH) == 0 && count(c, Items.WOODEN_PICKAXE) == 0 && count(c, Items.GUNPOWDER) == 2, c.getStoredItemsSummary());
        h.assertTrue(count(c, Items.DIAMOND) == 2 && count(c, Items.IRON_PICKAXE) == 1 && count(c, Items.COBBLESTONE) == 64, c.getStoredItemsSummary());
        h.succeed();
    }

    /** A pickaxe he needs: one question, nothing thrown, «да» throws the whole order. */
    @GameTest(template = "large_search")
    public static void gearIsAskedAboutAndGoesAfterTheYes(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        c.setItem(0, new ItemStack(Items.DIRT, 5));
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_PICKAXE));
        String command = route("выброси землю и кирку");
        PlannedAction step = CompanionLocalCommands.actions(command).getFirst();
        var asked = run(h, c, step);
        h.assertTrue(asked.status() == CompanionActionResult.Status.BLOCKED && asked.message().endsWith(CompanionThrowOut.ASK), asked.message());
        h.assertTrue(count(c, Items.DIRT) == 5 && count(c, Items.IRON_PICKAXE) == 1 && lying(h, c, Items.DIRT) == 0, "Thrown before the yes: " + c.getStoredItemsSummary());
        String spoken = CompanionDialogue.summarize(List.of(step), "План остановлен: " + asked.message());
        h.assertTrue(spoken.equals(asked.message()), "Spoken: " + spoken);
        // «Стоп», another talk: the question is gone.
        for (String other : new String[]{"стоп", "не надо", "что там?"}) {
            CompanionDangerAnswer.noted(step, asked.message(), 1000);
            h.assertTrue(CompanionDangerAnswer.confirm(other, 1020, "Олег") == null && CompanionDangerAnswer.confirm("да", 1040, "Олег") == null, "Kept after " + other);
        }
        CompanionDangerAnswer.noted(step, asked.message(), 2000);
        String yes = CompanionDangerAnswer.confirm("да, выбрасывай", 2000 + 400, "Олег");
        h.assertTrue(yes != null, "The yes was not heard");
        var done = run(h, c, CompanionLocalCommands.actions(yes).getFirst());
        h.assertTrue(done.success() && count(c, Items.DIRT) == 0 && count(c, Items.IRON_PICKAXE) == 0, done.message() + " | " + c.getStoredItemsSummary());
        h.succeed();
    }

    /**
     * A «да» answers his latest question: one he asks after «Точно выбросить?» (the water, fishing, where to row, his proposal to leave) ends it,
     * a line that asks nothing does not.
     */
    @GameTest(template = "large_search", timeoutTicks = 100)
    public static void aNewQuestionEndsTheAskedOne(GameTestHelper h) {
        var step = new PlannedAction("drop_items", 0, 0, "minecraft:iron_pickaxe");
        String asked = "Это твой подарок. " + CompanionThrowOut.ASK;
        CompanionDangerAnswer.reset();
        for (String line : new String[]{"Дальше на север большая вода. Обойти тут негде. Плывём?", "Эх, сейчас бы порыбачить. Составишь компанию?", "Куда плывём?"}) {
            CompanionDangerAnswer.noted(step, asked, 1000);
            CompanionMemoryFlow.companionSaid("engine_summary", line);
            h.assertTrue(CompanionDangerAnswer.confirm("да", 1040, "Олег") == null, "The yes to «" + line + "» threw the thing out");
        }
        CompanionDangerAnswer.noted(step, asked, 2000);
        CompanionDangerAnswer.spoken(CompanionInstantLines.Event.FLEE_ASK.lines().get(0), 2010);
        h.assertTrue(CompanionDangerAnswer.confirm("да", 2400, "Олег") == null, "A late yes to leaving threw the thing out");
        for (String line : new String[]{asked, "Начался дождь."}) {
            CompanionDangerAnswer.noted(step, asked, 3000);
            CompanionMemoryFlow.companionSaid("engine_summary", line);
            h.assertTrue(CompanionDangerAnswer.confirm("да", 3040, "Олег") != null, "The question was lost after «" + line + "»");
        }
        CompanionDangerAnswer.reset();
        h.succeed();
    }

    /** «Выброси лишнее и продолжай работу» is two orders: not the bare «продолжай», which would drop the first in silence. */
    @GameTest(template = "large_search", timeoutTicks = 100)
    public static void aThrowBesideGoOnIsNotLost(GameTestHelper h) {
        for (String two : new String[]{"выброси лишнее и продолжай работу", "продолжай работу и выкинь мусор",
                "можешь выбросить землю, и продолжай что делал", "Олег, выбрось порох и продолжай заказ"})
            h.assertTrue(CompanionLocalCommands.route(two, "Олег") == null, "«" + two + "» -> " + CompanionLocalCommands.route(two, "Олег"));
        for (String one : new String[]{"продолжай работу", "ничего не выбрасывай, продолжай работу"})
            h.assertTrue("companion goal resume".equals(CompanionLocalCommands.route(one, "Олег")), "«" + one + "» -> " + CompanionLocalCommands.route(one, "Олег"));
        h.succeed();
    }

    /** Through the plan port, as the chat runs it: the question is held by the port's refusal, «да» runs the order. */
    @GameTest(template = "large_search", timeoutTicks = 600)
    public static void thePlanPortHoldsTheQuestionForTheYes(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        c.setItem(0, new ItemStack(Items.DIAMOND_SWORD));
        var actions = CompanionLocalCommands.actions(route("выброси меч"));
        String trace = "gametest-throw-out";
        var told = CompanionDangerAnswer.whenHeard(trace, CompanionPlanRunner.run(actions,
                new CompanionServerPlanPort(h.getLevel().getServer(), c.getOwnerId(), trace, () -> false)).thenApply(CompanionPlanRunner.Outcome::report));
        boolean[] answered = {false};
        h.succeedWhen(() -> {
            h.assertTrue(told.isDone() && !told.isCompletedExceptionally(), "Plan still running or broken: " + told);
            String spoken = CompanionDialogue.summarize(actions, told.join());
            h.assertTrue(spoken.endsWith(CompanionThrowOut.ASK), "Said: " + spoken);
            if (!answered[0]) {
                answered[0] = true;
                String yes = CompanionDangerAnswer.confirm("да", h.getLevel().getGameTime() + 5, "Олег");
                h.assertTrue(yes != null, "The yes was not heard");
                h.assertTrue(run(h, c, CompanionLocalCommands.actions(yes).getFirst()).success(), "Not thrown");
            }
            h.assertTrue(count(c, Items.DIAMOND_SWORD) == 0, "The sword stayed");
        });
    }

    /** What the player gave him and the food he keeps: asked; a spare tool is not. */
    @GameTest(template = "large_search", timeoutTicks = 400)
    public static void theGiftAndTheFoodAreAskedAbout(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        ServerPlayer owner = owner(h, c);
        c.setItem(0, new ItemStack(Items.BREAD, 3));
        var bread = say(h, c, "выброси хлеб");
        h.assertTrue(bread.status() == CompanionActionResult.Status.BLOCKED && bread.message().contains("запас"), bread.message());
        c.setItem(1, new ItemStack(Items.WOODEN_PICKAXE));
        c.setItem(2, new ItemStack(Items.STONE_PICKAXE));
        h.assertTrue(say(h, c, "выброси кирку").success() && count(c, Items.STONE_PICKAXE) == 1 && count(c, Items.WOODEN_PICKAXE) == 0, c.getStoredItemsSummary());
        var at = c.position();
        ItemEntity gift = new ItemEntity(h.getLevel(), at.x, at.y + .2, at.z, new ItemStack(Items.GUNPOWDER, 4), 0, 0, 0);
        gift.setThrower(owner);
        gift.setNoPickUpDelay();
        h.getLevel().addFreshEntity(gift);
        boolean[] done = {false};
        h.succeedWhen(() -> {
            h.assertTrue(count(c, Items.GUNPOWDER) == 4, "Not taken yet");
            var gunpowder = say(h, c, "выброси порох");
            h.assertTrue(gunpowder.status() == CompanionActionResult.Status.BLOCKED && gunpowder.message().contains("от тебя"), gunpowder.message());
            var spare = say(h, c, "выброси лишнее");
            h.assertTrue(count(c, Items.GUNPOWDER) == 4, "The given went as spare: " + spare.message());
        });
    }

    /** Thrown out while he digs: the work is not stopped. */
    @GameTest(template = "large_search", timeoutTicks = 1200)
    public static void throwingOutDoesNotStopTheWork(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        c.setItem(0, new ItemStack(Items.FEATHER, 5));
        for (int x = 11; x <= 13; x++) h.setBlock(new BlockPos(x, 1, 8), Blocks.STONE);
        h.assertTrue(CompanionEvents.executeAction(owner(h, c), "gather_stone", "", 2).success(), "The stone order was not taken");
        long work = c.activeWorkId();
        h.assertTrue(say(h, c, "выброси перья").success() && c.activeWorkId() == work && c.hasActiveWorkOrder(), "The work stopped");
        h.succeedWhen(() -> h.assertTrue(count(c, Items.COBBLESTONE) >= 2 && count(c, Items.FEATHER) == 0, c.getStoredItemsSummary()));
    }

    /** #271's own day: the bag is full, the long goal stands for it; thrown out, it goes on by itself. */
    @GameTest(template = "marathon_cave", batch = "diamond_goal_ends", timeoutTicks = 900)
    public static void theGoalGoesOnOnceThingsAreThrownOut(GameTestHelper h) {
        List<ItemStack> bag = new java.util.ArrayList<>(List.of(CompanionDiamondGoalTests.supplies(32, 4)));
        bag.removeIf(stack -> stack.is(Items.BREAD));
        bag.add(new ItemStack(Items.CHICKEN));
        var rig = CompanionDiamondGoalTests.rig(h, false, bag.toArray(new ItemStack[0]));
        CompanionEntity c = rig.c();
        for (int slot = bag.size(); slot < c.getContainerSize(); slot++) c.setItem(slot, new ItemStack(Items.FEATHER, 64));
        var pig = h.spawn(EntityType.PIG, CompanionDiamondGoalTests.CENTER + 3, CompanionDiamondGoalTests.GROUND + 1, CompanionDiamondGoalTests.CENTER);
        pig.setNoAi(true);
        CompanionDiamondGoalTests.start(h, rig, 1);
        boolean[] thrown = {false};
        h.succeedWhen(() -> {
            if (!thrown[0]) {
                h.assertTrue(CompanionDiamondGoalTests.state(h, rig) == CompanionAgenda.State.BLOCKED, "Not blocked yet");
                var result = say(h, c, "выброси перья");
                h.assertTrue(result.success() && result.message().contains("Продолжаю цель"), result.message());
                thrown[0] = true;
            }
            h.assertTrue(!pig.isAlive(), "The goal did not go on | " + CompanionDiamondGoalTests.report(h, rig));
        });
    }

    /** Review 1: «стой», «за мной» or a thing that frees no cell do not start a goal that stands for a full bag. */
    @GameTest(template = "marathon_cave", batch = "diamond_goal_ends", timeoutTicks = 900)
    public static void theGoalWaitsForTheWordAfterAHaltAndForARealCell(GameTestHelper h) {
        var rig = blockedForTheBag(h);
        CompanionEntity c = rig.c();
        boolean[] done = {false};
        h.succeedWhen(() -> {
            h.assertTrue(CompanionDiamondGoalTests.state(h, rig) == CompanionAgenda.State.BLOCKED, "Not blocked");
            if (done[0]) return;
            var one = say(h, c, "выброси 1 перо");
            h.assertTrue(one.success() && !one.message().contains("Продолжаю") && CompanionDiamondGoalTests.state(h, rig) == CompanionAgenda.State.BLOCKED, "No cell, yet: " + one.message());
            for (String halt : new String[]{"wait", "follow"}) {
                CompanionEvents.executeAction(owner(h, c), halt, "", 1);
                c.setItem(20, new ItemStack(Items.FEATHER, 64));
                c.setItem(21, new ItemStack(Items.STRING, 3));
                var result = say(h, c, "выброси нити");
                h.assertTrue(result.success() && result.message().contains("«продолжай»") && !result.message().contains("Продолжаю")
                        && CompanionDiamondGoalTests.state(h, rig) == CompanionAgenda.State.BLOCKED, halt + ": " + result.message());
            }
            done[0] = true;
        });
    }

    /** Review 2: a house under way keeps its material. */
    @GameTest(template = "large_search", timeoutTicks = 400)
    public static void nothingSpareGoesWhileAHouseIsBuilt(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        c.setItem(0, new ItemStack(Items.OAK_PLANKS, 64));
        c.setItem(1, new ItemStack(Items.OAK_PLANKS, 64));
        c.setItem(2, new ItemStack(Items.ROTTEN_FLESH, 7));
        var house = CompanionEvents.executeAction(owner(h, c), "build_house", "", 1);
        h.assertTrue(house.success() && c.hasActiveWorkOrder(), "No house: " + house.message());
        var result = say(h, c, "выброси лишнее");
        h.assertTrue(!result.success() && result.message().contains("строй"), result.message());
        h.assertTrue(count(c, Items.ROTTEN_FLESH) == 7, c.getStoredItemsSummary());
        h.succeed();
    }

    /** Review 3: one of a thing named in the singular; a valuable and a filled container are asked about. */
    @GameTest(template = "large_search")
    public static void oneOfTheSingularAndValuablesAreAsked(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        c.setItem(0, new ItemStack(Items.TORCH, 10));
        h.assertTrue(say(h, c, "выброси факел").success() && count(c, Items.TORCH) == 9, c.getStoredItemsSummary());
        c.setItem(1, new ItemStack(Items.DIAMOND, 5));
        var diamond = say(h, c, "выброси алмаз");
        h.assertTrue(diamond.status() == CompanionActionResult.Status.BLOCKED && count(c, Items.DIAMOND) == 5, diamond.message());
        ItemStack box = new ItemStack(Items.SHULKER_BOX);
        box.set(net.minecraft.core.component.DataComponents.CONTAINER, net.minecraft.world.item.component.ItemContainerContents.fromItems(List.of(new ItemStack(Items.DIRT))));
        c.setItem(2, box);
        var full = CompanionEvents.executeAction(owner(h, c), "drop_items", "minecraft:shulker_box", 0);
        h.assertTrue(full.status() == CompanionActionResult.Status.BLOCKED && count(c, Items.SHULKER_BOX) == 1, full.message());
        h.succeed();
    }

    /** Review 4: the worse tool goes first, and the yes is for the thing asked about, not for another that took its place. */
    @GameTest(template = "large_search")
    public static void theYesIsForTheThingAskedAbout(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        ItemStack worn = new ItemStack(Items.DIAMOND_PICKAXE);
        worn.setDamageValue(500);
        c.setItem(0, worn);
        c.setItem(1, new ItemStack(Items.IRON_PICKAXE));
        var step = CompanionLocalCommands.actions(route("выброси кирку")).getFirst();
        var asked = run(h, c, step);
        String iron = new ItemStack(Items.IRON_PICKAXE).getHoverName().getString();
        h.assertTrue(asked.message().contains(iron), "The worse one first: " + asked.message());
        c.setItem(1, ItemStack.EMPTY);
        var again = CompanionEvents.executeAction(owner(h, c), step.type(), step.item(), step.count(), CompanionThrowOut.CONFIRMED);
        h.assertTrue(again.status() == CompanionActionResult.Status.BLOCKED && count(c, Items.DIAMOND_PICKAXE) == 1, "Another thing went: " + again.message());
        var yes = CompanionEvents.executeAction(owner(h, c), step.type(), step.item(), step.count(), CompanionThrowOut.CONFIRMED);
        h.assertTrue(yes.success() && count(c, Items.DIAMOND_PICKAXE) == 0, yes.message());
        h.succeed();
    }

    /** Review 5 and 6: the question names every thing it is about and reaches the player whole, however long the names. */
    @GameTest(template = "large_search")
    public static void theQuestionNamesAllAndIsHeardWhole(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        ItemStack sword = new ItemStack(Items.IRON_SWORD);
        String name = "Очень длинное имя меча ".repeat(10).trim();
        sword.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal(name));
        c.setItem(0, sword);
        c.setItem(1, new ItemStack(Items.BREAD, 3));
        var actions = List.of(new PlannedAction("wait", 1, 1), new PlannedAction("drop_items", 0, 0, "minecraft:iron_sword"), new PlannedAction("drop_items", 0, 0, "minecraft:bread"));
        var both = CompanionEvents.executeAction(owner(h, c), "drop_items", "minecraft:iron_sword,minecraft:bread", 0);
        h.assertTrue(both.message().contains(name) && both.message().contains(new ItemStack(Items.BREAD).getHoverName().getString()), both.message());
        String spoken = CompanionDialogue.summarize(actions, "Подождал.\nПлан остановлен: " + both.message());
        h.assertTrue(spoken.equals(both.message()), "Spoken: " + spoken);
        h.succeed();
    }

    /** Ticket 340: «выброси диорит, туф, порох и семена» — every throw of the plan is named, not the last step alone. */
    @GameTest(template = "large_search", timeoutTicks = 200)
    public static void everyThrowOfThePlanIsNamed(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        Item[] items = {Items.DIORITE, Items.TUFF, Items.GUNPOWDER, Items.WHEAT_SEEDS};
        int[] counts = {12, 7, 3, 5};
        List<PlannedAction> actions = new java.util.ArrayList<>();
        for (int i = 0; i < items.length; i++) {
            c.setItem(i, new ItemStack(items[i], counts[i]));
            actions.add(new PlannedAction("drop_items", 0, 0, BuiltInRegistries.ITEM.getKey(items[i]).toString()));
        }
        var told = CompanionPlanRunner.run(actions, new CompanionServerPlanPort(h.getLevel().getServer(), c.getOwnerId(), "gametest-throw-all", () -> false))
                .thenApply(CompanionPlanRunner.Outcome::report);
        h.succeedWhen(() -> {
            h.assertTrue(told.isDone() && !told.isCompletedExceptionally(), "Plan still running or broken: " + told);
            String spoken = CompanionDialogue.summarize(actions, told.join());
            for (int i = 0; i < items.length; i++)
                h.assertTrue(spoken.contains("«" + new ItemStack(items[i]).getHoverName().getString() + "» ×" + counts[i]), "Said: " + spoken);
            h.assertTrue(spoken.startsWith("Выбросил: ") && spoken.lastIndexOf("Выбросил") == 0, "Not one line: " + spoken);
        });
    }

    /** A step that did not throw, refused or asked about, is said as such after what did go; one step alone is said as it was. */
    @GameTest(template = "large_search")
    public static void aThrowNotDoneIsNotSaidAsDone(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        c.setItem(0, new ItemStack(Items.DIORITE, 12));
        c.setItem(1, new ItemStack(Items.DIAMOND, 2));
        var diorite = new PlannedAction("drop_items", 0, 0, "minecraft:diorite");
        var tuff = new PlannedAction("drop_items", 0, 0, "minecraft:tuff");
        var diamond = new PlannedAction("drop_items", 0, 0, "minecraft:diamond");
        var done = run(h, c, diorite);
        var none = run(h, c, tuff);
        var asked = run(h, c, diamond);
        h.assertTrue(done.success() && !none.success() && asked.message().endsWith(CompanionThrowOut.ASK), done.message() + none.message() + asked.message());
        String spoken = CompanionDialogue.summarize(List.of(diorite, tuff, diamond), done.message() + "\nПлан остановлен: " + none.message() + "\nНе выполнено: выбросить вещи");
        h.assertTrue(spoken.equals(done.message() + " " + none.message() + " Остальное пока не выбрасывал."), "Said: " + spoken);
        spoken = CompanionDialogue.summarize(List.of(diorite, diamond), done.message() + "\nПлан остановлен: " + asked.message());
        h.assertTrue(spoken.equals(done.message() + " " + asked.message()), "Said: " + spoken);
        h.assertTrue(CompanionDialogue.summarize(List.of(diorite), done.message()).equals(done.message()), "One step: " + done.message());
        h.succeed();
    }

    /** Review 7: what is worn is said so, as a hand-over says it. */
    @GameTest(template = "large_search")
    public static void theWornHelmetIsNotNothing(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        c.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        var result = say(h, c, "выброси шлем");
        h.assertTrue(!result.success() && result.message().startsWith("Это надето на мне") && count(c, Items.IRON_HELMET) == 1, result.message());
        h.succeed();
    }

    /** Review 9 and 10. */
    @GameTest(template = "large_search")
    public static void exceptStoneUnneededAndTheFoodId(GameTestHelper h) {
        for (String phrase : new String[]{"выброси ненужное", "выкинь ненужные вещи"})
            h.assertTrue("companion work drop_items 0 spare".equals(route(phrase)), phrase + " -> " + route(phrase));
        h.assertTrue(route("выброси лишние кирки") == null, "" + route("выброси лишние кирки"));
        CompanionEntity c = spawn(h);
        c.setItem(0, new ItemStack(Items.COBBLED_DEEPSLATE, 64));
        c.setItem(1, new ItemStack(Items.ROTTEN_FLESH, 7));
        var result = say(h, c, "выброси лишнее, кроме камня");
        h.assertTrue(result.success() && count(c, Items.COBBLED_DEEPSLATE) == 64 && count(c, Items.ROTTEN_FLESH) == 0, result.message() + c.getStoredItemsSummary());
        var plan = CompanionPlanCodec.parsePlan(com.google.gson.JsonParser.parseString("[{\"action\":\"drop_items\",\"item\":\"minecraft:food\"}]"));
        h.assertTrue("food".equals(plan.getFirst().item()), "Plan: " + plan);
        h.succeed();
    }

    private static CompanionDiamondGoalTests.Rig blockedForTheBag(GameTestHelper h) {
        List<ItemStack> bag = new java.util.ArrayList<>(List.of(CompanionDiamondGoalTests.supplies(32, 4)));
        bag.removeIf(stack -> stack.is(Items.BREAD));
        bag.add(new ItemStack(Items.CHICKEN));
        var rig = CompanionDiamondGoalTests.rig(h, false, bag.toArray(new ItemStack[0]));
        for (int slot = bag.size(); slot < rig.c().getContainerSize(); slot++) rig.c().setItem(slot, new ItemStack(Items.FEATHER, 64));
        var pig = h.spawn(EntityType.PIG, CompanionDiamondGoalTests.CENTER + 3, CompanionDiamondGoalTests.GROUND + 1, CompanionDiamondGoalTests.CENTER);
        pig.setNoAi(true);
        CompanionDiamondGoalTests.start(h, rig, 1);
        return rig;
    }

    private static CompanionActionResult say(GameTestHelper h, CompanionEntity c, String phrase) {
        String command = route(phrase);
        h.assertTrue(command != null, "No command for " + phrase);
        return run(h, c, CompanionLocalCommands.actions(command).getFirst());
    }

    private static CompanionActionResult run(GameTestHelper h, CompanionEntity c, PlannedAction step) {
        return CompanionEvents.executeAction(owner(h, c), step.type(), step.item(), step.count(), step.slot());
    }

    private static ServerPlayer owner(GameTestHelper h, CompanionEntity c) { return h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId()); }

    private static int count(CompanionEntity c, Item item) {
        int count = 0;
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(item)) count += c.getItem(slot).getCount();
        for (EquipmentSlot slot : EquipmentSlot.values()) if (c.getItemBySlot(slot).is(item)) count += c.getItemBySlot(slot).getCount();
        return count;
    }

    private static AABB around(CompanionEntity c) { return new AABB(c.blockPosition()).inflate(12); }

    private static int lying(GameTestHelper h, CompanionEntity c, Item item) {
        return h.getLevel().getEntitiesOfClass(ItemEntity.class, around(c), drop -> drop.getItem().is(item)).stream()
                .mapToInt(drop -> drop.getItem().getCount()).sum();
    }

    private static CompanionEntity spawn(GameTestHelper h) {
        for (int x = 0; x < 24; x++) for (int z = 0; z < 24; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        CompanionEntity companion = h.spawn(AICompanionMod.COMPANION.get(), 8, 1, 8);
        var owner = h.makeMockServerPlayerInLevel();
        BlockPos stand = h.absolutePos(new BlockPos(5, 1, 8));
        owner.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        companion.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        companion.setSearchRadius(16);
        companion.setFollowing(false);
        return companion;
    }
}
