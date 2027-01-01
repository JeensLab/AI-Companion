package dev.aicompanion.gametest;

import dev.aicompanion.client.CompanionNumbers;
import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionClientNames;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionPlanRequirements;
import dev.aicompanion.client.CompanionPlanRunner;
import dev.aicompanion.client.CompanionPlanScheduler;
import dev.aicompanion.client.CompanionReply;
import dev.aicompanion.client.CompanionServerPlanPort;
import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.entity.CompanionItemLookup;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

/**
 * An order for a thing by name is work, never a sentence (owner, 24.11: «добудь тыкву» got «Ага сейчас сорву» and nothing was
 * done at all — no way_search line, no step, no item). Every phrase here goes through the player's own router, exactly as the
 * chat screen routes it, and ends with the thing in the bag. The router answers by the game's own registry
 * ({@link CompanionItemLookup}), never by a list of names in this test: a gourd, a storage block, an ore's block, a plain
 * block, a plant and a mod's own thing are the same order, and only a name the registry cannot answer is left to the model.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionItemOrderTests {
    private static final int SIDE = 48, TOP = 24, GROUND = 5, FEET = GROUND + 1;
    private static final int HOME_X = 20, HOME_Z = 16;

    // ---- the order reaches the obtain logic: the router answers with a work step, not null ----

    /** «Добудь тыкву», «добудь 1 тыкву», «добудь блок тыквы», «сорви тыкву»: one obtain step each, one pumpkin. */
    @GameTest(template = "empty")
    public static void aGourdOrderIsAWorkStep(GameTestHelper h) {
        for (String phrase : List.of("добудь тыкву", "добудь 1 тыкву", "добудь блок тыквы", "сорви тыкву", "нарви тыкву",
                "Олег, добудь тыкву", "добудь тыкву рядом")) {
            step(h, phrase, "minecraft:pumpkin", 1);
        }
        h.succeed();
    }

    /** Every kind by its own name: a storage block, a plain block, glass, wool, a plant, a barrel, planks — one obtain step each. */
    @GameTest(template = "empty")
    public static void everyKindIsAnObtainStep(GameTestHelper h) {
        step(h, "добудь блок лазурита", "minecraft:lapis_block", 1);
        step(h, "добудь золотой блок", "minecraft:gold_block", 1);
        step(h, "добудь стекло", "minecraft:glass", 1);
        step(h, "добудь белую шерсть", "minecraft:white_wool", 1);
        step(h, "сорви мак", "minecraft:poppy", 1);
        step(h, "добудь бочку", "minecraft:barrel", 1);
        step(h, "добудь 3 дубовые доски", "minecraft:oak_planks", 3);
        step(h, "добудь 2 блока лазурита", "minecraft:lapis_block", 2);
        h.succeed();
    }

    /**
     * The forms a Russian word takes name the same thing: «тыкву», «тыквы», «тыквой» are the gourd, never its seeds — the
     * whole name said is the thing said, so «Семена тыквы» is named only when the seeds are asked for. «Забора» is the
     * fence and «калитку» the game's gate.
     */
    @GameTest(template = "empty")
    public static void everyFormOfTheWordNamesTheThing(GameTestHelper h) {
        for (String phrase : List.of("добудь тыкву", "добудь тыквы", "добудь тыквой", "добудь 2 тыквы", "добудь тыкву рядом"))
            step(h, phrase, "minecraft:pumpkin", phrase.contains("2") ? 2 : 1);
        step(h, "добудь семена тыквы", "minecraft:pumpkin_seeds", 1);
        step(h, "добудь вырезанную тыкву", "minecraft:carved_pumpkin", 1);
        step(h, "добудь забора", "#minecraft:fences", 1);
        step(h, "добудь 16 забора", "#minecraft:fences", 16);
        h.succeed();
    }

    /**
     * A bare kind is the game's own group, whatever shapes its names take («Дубовый забор» beside «Забор из тёмного дуба»),
     * so any member of the kind that stands answers the order — the fence and the gate alike, and «калитка» for the gate
     * the game calls «ворота». A species said by name stays that species.
     */
    @GameTest(template = "empty")
    public static void aBareKindIsTheGamesOwnGroup(GameTestHelper h) {
        step(h, "добудь забор", "#minecraft:fences", 1);
        step(h, "добудь заборы", "#minecraft:fences", 1);
        step(h, "добудь калитку", "#minecraft:fence_gates", 1);
        step(h, "сломай калитку", "#minecraft:fence_gates", 1);
        step(h, "раздобудь калитку", "#minecraft:fence_gates", 1);
        step(h, "добудь ворота", "#minecraft:fence_gates", 1);
        step(h, "добудь доски", "#minecraft:planks", 1);
        // A species said by name is that species, not its kind.
        step(h, "добудь вишнёвый забор", "minecraft:cherry_fence", 1);
        step(h, "добудь дубовую калитку", "minecraft:oak_fence_gate", 1);
        h.succeed();
    }

    /**
     * The verb decides the work: «добудь», «раздобудь», «сломай», «принеси» take from the world (the obtain path, which
     * takes what stands and makes only what is nowhere); «сделай», «скрафти», «смастери» craft. «Принеси» hands it over.
     */
    @GameTest(template = "empty")
    public static void theVerbDecidesTakeOrMake(GameTestHelper h) {
        for (String phrase : List.of("добудь забор", "раздобудь забор", "сломай забор", "сломай 3 забора"))
            step(h, phrase, "#minecraft:fences", phrase.contains("3") ? 3 : 1);
        for (String phrase : List.of("сделай забор", "скрафти забор", "смастери забор", "сделай 2 забора", "скрафти калитку"))
            craftStep(h, phrase, phrase.contains("калитку") ? "#minecraft:fence_gates" : "#minecraft:fences",
                    phrase.contains("2") ? 2 : 1);
        String carried = CompanionLocalCommands.route("принеси калитку", "Олег", RU);
        h.assertTrue(carried != null && carried.startsWith("companion work obtain_item 1 #minecraft:fence_gates"),
                "«принеси калитку» is not an obtain of the kind: " + carried);
        var actions = CompanionLocalCommands.actions(carried);
        h.assertTrue(actions.size() == 2 && actions.getLast().type().equals("give_items")
                        && actions.getLast().item().equals("#minecraft:fence_gates"),
                "«принеси калитку» does not end with the hand-over: " + actions);
        h.succeed();
    }

    /**
     * A reply in words to an order the local router could not take is the engine's own action when the player's own word names a
     * thing of the game: that thing is obtained. The model's reply is untrusted data and names nothing by itself, so an order
     * whose word the game cannot answer gets no step, and the journal says so.
     */
    @GameTest(template = "empty")
    public static void aWordsOnlyReplyBecomesTheObtain(GameTestHelper h) {
        var known = CompanionPlanRequirements.apply("добудь 2 тыквы и вернись", new CompanionReply("Сейчас сорву", List.of()), RU);
        h.assertTrue(known.actions().size() == 1 && known.actions().getFirst().type().equals("obtain_item")
                        && known.actions().getFirst().item().equals("minecraft:pumpkin") && known.actions().getFirst().count() == 2,
                "A words-only reply to «добудь 2 тыквы и вернись» left no obtain: " + known.actions());
        // «тухлое мясо» is no name of the registry: the model's reply names the pork it meant, and that is no step — the reply
        // is untrusted data. The order stays words only, and the journal says why.
        var byReply = CompanionPlanRequirements.apply("добудь тухлое мясо", new CompanionReply("Сейчас добуду свинину", List.of()), RU);
        h.assertTrue(byReply.actions().isEmpty(),
                "A step was invented from the model's reply: " + byReply.actions());
        List<String> lines = journal("order_no_step", "добудь тухлое мясо");
        h.assertTrue(!lines.isEmpty(), "«шага нет» was not said over an order the game cannot name");
        // A talk is still a talk: no step is invented for it.
        h.assertTrue(CompanionPlanRequirements.apply("привет, как дела", new CompanionReply("Хорошо", List.of()), RU).actions().isEmpty(),
                "A talk became an order");
        h.succeed();
    }

    /** «Принеси мне 2 тыквы»: got and handed over — the same order, with the hand-over step after it. */
    @GameTest(template = "empty")
    public static void aCarryOrderEndsWithTheHandOver(GameTestHelper h) {
        String command = CompanionLocalCommands.route("принеси мне 2 тыквы", "Олег", RU);
        h.assertTrue(command != null, "«принеси мне 2 тыквы» went to the model");
        var actions = CompanionLocalCommands.actions(command);
        h.assertTrue(actions.size() == 2 && actions.getFirst().type().equals("obtain_item")
                        && actions.getFirst().count() == 2 && actions.getFirst().item().equals("minecraft:pumpkin"),
                "The carry order is not an obtain of two pumpkins: " + actions);
        h.assertTrue(actions.getLast().type().equals("give_items") && actions.getLast().item().equals("minecraft:pumpkin"),
                "The carry order does not end with the hand-over: " + actions);
        h.succeed();
    }

    /**
     * The orders that stay the model's: a compound phrase («и вернись»), a name the registry cannot answer («кура»), and the
     * orders the specific rules own («добудь обсидиан» keeps its ten, «добудь 2 железа» its ore). A local guess here would
     * lose the steps of the phrase or dig the wrong thing.
     */
    @GameTest(template = "empty")
    public static void onlyThePlainOrdersOfAKnownThingAreTaken(GameTestHelper h) {
        for (String phrase : List.of("добудь тыкву и вернись", "добудь тыкву потом домой", "принеси куру", "добудь тухлое мясо",
                "добудь дерево", "найди корову", "сломай портал", "принеси мне мой меч", "не ломай все заборы", "не сломай все двери")) {
            h.assertTrue(CompanionLocalCommands.route(phrase, "Олег", RU) == null, "«" + phrase + "» was taken by the item order");
        }
        h.assertTrue("companion work obtain_item 10 minecraft:obsidian".equals(CompanionLocalCommands.route("добудь обсидиан", "Олег", RU)),
                "«добудь обсидиан» lost its ten");
        h.assertTrue("companion work mine_ore 2 minecraft:iron_ore".equals(CompanionLocalCommands.route("добудь 2 железа", "Олег", RU)),
                "«добудь 2 железа» lost its ore");
        h.assertTrue(CompanionLocalCommands.route("добудь лазурит", "Олег", RU).startsWith("companion work mine_ore"),
                "«добудь лазурит» lost the ore's own work");
        h.assertTrue("companion work gather_stone 4 resources".equals(CompanionLocalCommands.route("добудь 4 булыжника", "Олег", RU)),
                "«добудь 4 булыжника» lost the stone order");
        h.assertTrue("companion work gather_stone 10 resources".equals(CompanionLocalCommands.route("добудь 10 камня", "Олег", RU)),
                "«добудь 10 камня» lost its ten");
        h.assertTrue("companion work gather_stone 8 resources".equals(CompanionLocalCommands.route("добудь камня", "Олег", RU)),
                "«добудь камня» lost its eight");
        h.assertTrue(CompanionLocalCommands.route("принеси воды", "Олег", RU).startsWith("companion work obtain_item 1 minecraft:water_bucket"),
                "«принеси воды» lost its water order");
        h.succeed();
    }

    /**
     * An order the engine's own step cannot take says so in the log, with the thing the registry names — and a talk is no line.
     * A taking order is turned into its step first ({@link CompanionPlanRequirements#obtainAfterWords}), so it is no «шага нет».
     */
    @GameTest(template = "empty")
    public static void anOrderWithoutAStepSaysWhy(GameTestHelper h) {
        // A taking order gets its step: no «шага нет» over it.
        var taken = CompanionPlanRequirements.apply("добудь тыкву", new CompanionReply("Ага сейчас сорву", List.of()), RU);
        h.assertTrue(taken.actions().size() == 1 && taken.actions().getFirst().type().equals("obtain_item"),
                "A words-only taking order left no step: " + taken.actions());
        h.assertTrue(journal("order_no_step", "добудь тыкву").isEmpty(), "«шага нет» was said over an order that got its step");
        CompanionPlanRequirements.apply("привет, как дела", new CompanionReply("Хорошо", List.of()));
        CompanionPlanRequirements.apply("Как думаешь, что лучше построить?", new CompanionReply("Дом", List.of()));
        // A verb the taking rule does not own, with the thing the registry names: the line says there was no step, and names it.
        CompanionPlanRequirements.apply("поставь сундук", new CompanionReply("Ага сейчас поставлю", List.of()));
        List<String> lines = journal("order_no_step", "поставь сундук");
        h.assertTrue(!lines.isEmpty(), "An order without a step was not said: " + lines);
        String line = lines.getLast();
        h.assertTrue(line.contains("поставь сундук") && line.contains("шага нет"), "The line does not name the order or say there was no step: " + line);
        h.assertTrue(line.contains("Ага сейчас поставлю"), "The line does not say what was said: " + line);
        h.assertTrue(line.contains("\"reply\":\"Ага сейчас поставлю\""), "The line does not carry the reply as a field: " + line);
        // The thing is named by the game's registry: on this server the names are en_us, so an English name proves the branch.
        CompanionPlanRequirements.apply("поставь chest", new CompanionReply("Сейчас", List.of()));
        List<String> named = journal("order_no_step", "поставь chest");
        h.assertTrue(!named.isEmpty() && named.getLast().contains("minecraft:chest")
                && named.getLast().contains("\"why\":\"предмет назван, а шага нет\""), "A named thing without a step is not said as such: " + named);
        // A name the game cannot answer: the reason is the name itself.
        CompanionPlanRequirements.apply("добудь куру", new CompanionReply("Не понял", List.of()));
        List<String> unknown = journal("order_no_step", "добудь куру");
        h.assertTrue(!unknown.isEmpty() && unknown.getLast().contains("имени нет в игре"), "An unknown name is not said as such: " + unknown);
        h.succeed();
    }


    /** «Пожалуйста, не добудь тыкву» is no order; the same phrase without «не» turns into one obtain step. */
    @GameTest(template = "empty")
    public static void aNegatedTakingOrderIsNoStep(GameTestHelper h) {
        var reply = new CompanionReply("Хорошо, оставлю её.", List.of());
        var refused = CompanionPlanRequirements.apply("Пожалуйста, не добудь тыкву", reply, RU);
        h.assertTrue(refused.actions().isEmpty(), "A negated taking order still added a step: " + refused.actions());
        var asked = CompanionPlanRequirements.apply("Пожалуйста, добудь тыкву", reply, RU);
        h.assertTrue(asked.actions().size() == 1 && asked.actions().getFirst().type().equals("obtain_item")
                && asked.actions().getFirst().item().equals("minecraft:pumpkin"),
                "An affirmed taking order left no obtain step: " + asked.actions());
        h.succeed();
    }

    // ---- the order is done, not said ----

    /**
     * His own scene: «добудь тыкву», «добудь 1 тыкву», «добудь блок тыквы» one after another, each answered by the router and
     * run by the plan runner. Every one ends with a pumpkin in the bag and its own way_search line — the work really ran.
     */
    @GameTest(template = "way_wide", timeoutTicks = 24000)
    public static void everyGourdOrderIsDoneNotSaid(GameTestHelper h) {
        flat(h, Blocks.GRASS_BLOCK);
        CompanionEntity c = spawn(h);
        c.setItem(0, new ItemStack(Items.DIAMOND_PICKAXE));
        c.setItem(1, new ItemStack(Items.DIRT, 32));
        List<String> phrases = List.of("добудь тыкву", "добудь 1 тыкву", "добудь блок тыквы");
        int[] at = {0};
        java.util.concurrent.atomic.AtomicReference<CompletableFuture<CompanionPlanRunner.Outcome>> future = new java.util.concurrent.atomic.AtomicReference<>();
        h.onEachTick(() -> {
            if (at[0] >= phrases.size()) return;
            if (future.get() == null) {
                BlockPos target = new BlockPos(HOME_X + 3 + at[0], FEET + 4, HOME_Z + 2);
                h.setBlock(target, Blocks.PUMPKIN);
                future.set(say(h, c, phrases.get(at[0])));
                return;
            }
            if (!future.get().isDone()) return;
            String report = future.get().isCompletedExceptionally() ? "exception" : future.get().join().report();
            h.assertTrue(count(c, Items.PUMPKIN) >= 1, "«" + phrases.get(at[0]) + "» left no pumpkin in the bag: " + report);
            h.assertTrue(!report.contains("С этим пока не справился"), "The old refusal came back: " + report);
            // The next order must not be answered by this pumpkin: the bag keeps only the soil and the pickaxe.
            for (int slot = 0; slot < c.getContainerSize(); slot++) {
                ItemStack stack = c.getItem(slot);
                if (!stack.is(Items.DIRT) && !stack.is(Items.DIAMOND_PICKAXE)) c.setItem(slot, ItemStack.EMPTY);
            }
            future.set(null);
            at[0]++;
        });
        h.succeedWhen(() -> {
            h.assertTrue(at[0] >= phrases.size(), "Still on «" + phrases.get(Math.min(at[0], phrases.size() - 1)) + "»: " + c.getLastTaskResult());
            List<String> lines = journal(c, "way_search");
            h.assertTrue(lines.stream().anyMatch(line -> line.contains("\"item\":\"minecraft:pumpkin\"") && line.contains("\"chosen\":\"")),
                    "No way_search line naming the chosen pumpkin: " + lines);
        });
    }

    /** A plain block the player hung himself: the order is the work, and the block is in the bag. */
    @GameTest(template = "way_wide", timeoutTicks = 16000)
    public static void aPlainBlockOrderIsWorkToo(GameTestHelper h) {
        flat(h, Blocks.GRASS_BLOCK);
        CompanionEntity c = spawn(h);
        BlockPos target = new BlockPos(HOME_X + 5, FEET + 6, HOME_Z + 3);
        placedByPlayer(h, c, target, Blocks.OAK_PLANKS);
        c.setItem(0, new ItemStack(Items.DIAMOND_AXE));
        c.setItem(1, new ItemStack(Items.DIRT, 32));
        var future = say(h, c, "добудь дубовые доски");
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Still running: " + c.getLastTaskResult());
            h.assertTrue(count(c, Items.OAK_PLANKS) >= 1, "The planks are not in the bag: " + future.join().report());
        });
    }

    /**
     * «Добудь калитку», «сломай калитку», «раздобудь калитку»: the gate that stands about him is taken — the order never
     * goes looking for wood while a gate is in sight (owner, 27.11: the gate order went into a wood chain).
     */
    @GameTest(template = "way_wide", timeoutTicks = 24000)
    public static void aGateOrderTakesTheStandingGate(GameTestHelper h) {
        flat(h, Blocks.GRASS_BLOCK);
        CompanionEntity c = spawn(h);
        c.setItem(0, new ItemStack(Items.DIAMOND_AXE));
        c.setItem(1, new ItemStack(Items.DIRT, 32));
        List<String> phrases = List.of("добудь калитку", "сломай калитку", "раздобудь калитку");
        List<BlockPos> standing = new ArrayList<>();
        inTurn(h, c, phrases,
                at -> {
                    for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(Items.SPRUCE_FENCE_GATE)) c.setItem(slot, ItemStack.EMPTY);
                    standing.clear();
                    for (int i = 0; i < 3; i++) {
                        BlockPos gate = new BlockPos(HOME_X + 3 + i, FEET, HOME_Z + 2);
                        placedByPlayer(h, c, gate, Blocks.SPRUCE_FENCE_GATE);
                        standing.add(gate);
                    }
                },
                at -> {
                    h.assertTrue(count(c, Items.SPRUCE_FENCE_GATE) >= 1, "«" + phrases.get(at) + "» left no gate in the bag: " + c.getLastTaskResult());
                    // The analogue of the bag count: the gate the order planned is gone from the world, not only counted in
                    // the bag it was already in (the owner, 28.11).
                    h.assertTrue(standing.stream().anyMatch(pos -> h.getBlockState(pos).isAir()),
                            "«" + phrases.get(at) + "» left every standing gate where it was: " + c.getLastTaskResult());
                    h.assertTrue(journal(c, "block_taken").stream().anyMatch(line -> line.contains("spruce_fence_gate")),
                            "«" + phrases.get(at) + "» has no block_taken line for a gate: " + journal(c, "block_taken"));
                    h.assertTrue(journal(c, "way_search").stream().anyMatch(line -> line.contains("fence_gate") && line.contains("\"chosen\":\"")),
                            "«" + phrases.get(at) + "» never searched for a standing gate: " + journal(c, "way_search"));
                });
    }

    /**
     * «Добудь калитку» again over a gate the order before already put in the bag: the gate that still stands on the map is
     * the next order's, and it is broken and picked up — «готово» over the bag alone left the second gate standing (the
     * owner, 28.11). The count asked was not said, so it is one more gate, never the bag's own.
     */
    @GameTest(template = "way_wide", timeoutTicks = 24000)
    public static void aSecondGateOrderTakesTheNextStandingGate(GameTestHelper h) {
        flat(h, Blocks.GRASS_BLOCK);
        CompanionEntity c = spawn(h);
        c.setItem(0, new ItemStack(Items.DIAMOND_AXE));
        c.setItem(1, new ItemStack(Items.DIRT, 32));
        // A gate of the order before is in the bag, as the owner had it when he said «добудь калитку» again.
        c.setItem(2, new ItemStack(Items.SPRUCE_FENCE_GATE));
        BlockPos first = new BlockPos(HOME_X + 3, FEET, HOME_Z + 2), second = new BlockPos(HOME_X + 4, FEET, HOME_Z + 2);
        placedByPlayer(h, c, first, Blocks.SPRUCE_FENCE_GATE);
        placedByPlayer(h, c, second, Blocks.SPRUCE_FENCE_GATE);
        var future = say(h, c, "добудь калитку");
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Still running: " + c.getLastTaskResult());
            String report = future.join().report();
            h.assertTrue(count(c, Items.SPRUCE_FENCE_GATE) == 2,
                    "The second gate order left " + count(c, Items.SPRUCE_FENCE_GATE) + " gates, not the one of before and one more: " + report);
            h.assertTrue(h.getBlockState(first).isAir() || h.getBlockState(second).isAir(),
                    "The gate on the map still stands, the order answered from the bag: " + report);
            h.assertTrue(journal(c, "block_taken").stream().anyMatch(line -> line.contains("spruce_fence_gate")),
                    "No gate was broken for the second order: " + journal(c, "block_taken"));
        });
    }

    /**
     * «Добудь золото» over gold the earlier blocks already gave: the gold block on the player's staircase is still the
     * order's, and it is broken and picked up (the owner, 28.11: he climbed the stair, broke the dirt in the way, and left
     * the gold block standing because the bag counted the gold of the blocks before).
     */
    @GameTest(template = "tall_tree", timeoutTicks = 12000)
    public static void theGoldBlockOnTheStaircaseIsMinedThoughTheBagHasGold(GameTestHelper h) {
        flat(h, Blocks.GRASS_BLOCK);
        // The staircase of the player's, a step of one block each, as the owner's L-shaped one.
        for (int step = 0; step <= 6; step++) h.setBlock(new BlockPos(HOME_X + 4 + step, FEET + step, HOME_Z), Blocks.OAK_STAIRS);
        CompanionEntity c = spawn(h);
        BlockPos target = new BlockPos(HOME_X + 9, FEET + 7, HOME_Z);
        placedByPlayer(h, c, target, Blocks.GOLD_BLOCK);
        h.assertBlockPresent(Blocks.AIR, target.below());
        c.setItem(0, new ItemStack(Items.DIAMOND_PICKAXE));
        c.setItem(1, new ItemStack(Items.DIRT, 32));
        // The gold block of the block of before: what the bag already holds is no answer for the block that stands.
        c.setItem(2, new ItemStack(Items.GOLD_BLOCK));
        int[] most = {0};
        h.onEachTick(() -> most[0] = Math.max(most[0], c.getTemporarySupportCount()));
        var future = say(h, c, "добудь золотой блок");
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Still running: " + c.getLastTaskResult());
            String report = future.join().report();
            h.assertTrue(h.getBlockState(target).isAir(), "The gold block on the staircase still stands, the bag answered for it: " + report);
            h.assertTrue(count(c, Items.GOLD_BLOCK) >= 2, "The gold block was broken but it is not in the bag: " + report);
            String at = h.absolutePos(target).toShortString();
            h.assertTrue(journal(c, "block_taken").stream().anyMatch(line -> line.contains("gold_block") && line.contains(at)),
                    "No block_taken line names the gold block at " + at + ": " + journal(c, "block_taken"));
            h.assertTrue(most[0] == 0, "A column was raised where the staircase already reached the gold: " + most[0]);
        });
    }

    /**
     * «Добудь забор», «добудь 16 забора»: the fences that stand are the order — the kind is any member of it, and an order
     * for more than stands promises what stands (the owner, 27.11: the fence order went to a wood chain).
     */
    @GameTest(template = "way_wide", timeoutTicks = 24000)
    public static void aFenceOrderTakesWhatStands(GameTestHelper h) {
        flat(h, Blocks.GRASS_BLOCK);
        CompanionEntity c = spawn(h);
        c.setItem(0, new ItemStack(Items.DIAMOND_AXE));
        c.setItem(1, new ItemStack(Items.DIRT, 32));
        List<String> phrases = List.of("добудь забор", "добудь 16 забора", "добудь 16 забора");
        int[] want = {1, 16, 4};
        int[] stand = {20, 20, 4};
        inTurn(h, c, phrases,
                at -> {
                    for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(Items.OAK_FENCE)) c.setItem(slot, ItemStack.EMPTY);
                    // Only this phrase's fences stand: the ones the order before left are cleared, so the count is the scene's.
                    for (int i = 0; i < 20; i++) h.setBlock(new BlockPos(HOME_X + 3 + i % 10, FEET + i / 10, HOME_Z + 2), Blocks.AIR);
                    for (int i = 0; i < stand[at]; i++)
                        placedByPlayer(h, c, new BlockPos(HOME_X + 3 + i % 10, FEET + i / 10, HOME_Z + 2), Blocks.OAK_FENCE);
                },
                at -> {
                    h.assertTrue(count(c, Items.OAK_FENCE) == want[at],
                            "«" + phrases.get(at) + "» left " + count(c, Items.OAK_FENCE) + " fences, not " + want[at] + ": " + c.getLastTaskResult());
                    // The analogue of the bag count: the fences the order names were broken in the world, one block_taken
                    // line for each of them (the owner, 28.11).
                    long taken = journal(c, "block_taken").stream().filter(line -> line.contains("oak_fence")).count();
                    h.assertTrue(taken >= want[at], "«" + phrases.get(at) + "» broke " + taken + " fences, not " + want[at] + ": " + journal(c, "block_taken"));
                });
    }

    /** «Сделай забор» with planks in the bag and no fence standing: the verb is the craft, and the fence is made. */
    @GameTest(template = "way_wide", timeoutTicks = 12000)
    public static void aMakeOrderCraftsWhenNothingStands(GameTestHelper h) {
        flat(h, Blocks.GRASS_BLOCK);
        CompanionEntity c = spawn(h);
        c.setItem(0, new ItemStack(Items.OAK_PLANKS, 16));
        c.setItem(1, new ItemStack(Items.STICK, 8));
        BlockPos bench = new BlockPos(HOME_X + 3, FEET, HOME_Z + 3);
        h.setBlock(bench, Blocks.CRAFTING_TABLE);
        c.rememberPlaced(h.absolutePos(bench));
        var future = say(h, c, "сделай забор");
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Still running: " + c.getLastTaskResult());
            h.assertTrue(count(c, Items.OAK_FENCE) >= 1, "No fence was made of the planks: " + future.join().report());
        });
    }

    /** «Принеси калитку»: the gate taken from the world reaches the player — in his bag or tossed at his feet. */
    @GameTest(template = "way_wide", timeoutTicks = 12000)
    public static void aCarryOrderOfAKindIsHandedOver(GameTestHelper h) {
        flat(h, Blocks.GRASS_BLOCK);
        CompanionEntity c = spawn(h);
        c.setItem(0, new ItemStack(Items.DIAMOND_AXE));
        c.setItem(1, new ItemStack(Items.DIRT, 32));
        for (int i = 0; i < 3; i++) placedByPlayer(h, c, new BlockPos(HOME_X + 3 + i, FEET, HOME_Z + 2), Blocks.SPRUCE_FENCE_GATE);
        var future = say(h, c, "принеси калитку");
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Still running: " + c.getLastTaskResult());
            var owner = (net.minecraft.server.level.ServerPlayer) h.getLevel().getPlayerByUUID(c.getOwnerId());
            h.assertTrue(owner.getInventory().countItem(Items.SPRUCE_FENCE_GATE) >= 1
                            || !h.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                            owner.getBoundingBox().inflate(8.0D), drop -> drop.getItem().is(Items.SPRUCE_FENCE_GATE)).isEmpty(),
                    "The gate never reached the player: " + future.join().report());
        });
    }

    // ---- the Russian names are the game's own, read from real packs ----

    /**
     * The names the router answers by are read from the game's own packs, never injected here: three folder packs — the
     * game's namespace, a mod's own and a second game pack — are served by the real resource manager, exactly as the
     * client's packs are, and every name is the one its own lang/ru_ru.json gives. «Тыкву» and «блок тыквы» are the
     * gourd, «забора» the fences the game's own tag holds, «калитку» the gates. A reader that looks the file up by its
     * bare name finds nothing in these packs, and every Russian word falls back to the en_us name the client shows.
     */
    @GameTest(template = "empty")
    public static void theRussianNamesAreReadFromTheGamesOwnPacks(GameTestHelper h) throws Exception {
        var root = java.nio.file.Files.createTempDirectory("aicompanion-ru");
        try {
            try (MultiPackResourceManager resources = new MultiPackResourceManager(PackType.CLIENT_RESOURCES,
                    List.of(ruPack(root, "game", "minecraft", GAME_RU), ruPack(root, "mod", "aicompanion", MOD_RU),
                            ruPack(root, "second", "minecraft", SECOND_RU)))) {
                // Both namespaces and both game packs are read: the file is lang/ru_ru.json of each namespace, and a pack
                // beside the game's own adds its names instead of hiding them.
                var read = CompanionClientNames.russianNames(resources);
                for (String key : List.of("block.minecraft.pumpkin", "entity.aicompanion.companion", "block.minecraft.jungle_fence"))
                    h.assertTrue(read.containsKey(key), "The names of the packs lack " + key + ": " + read.keySet().size() + " read");

                var names = CompanionClientNames.namesFrom(resources);
                h.assertTrue("minecraft:pumpkin".equals(CompanionItemLookup.itemFor("тыкву", names)),
                        "«тыкву» is not the gourd by the packs' own names: " + CompanionItemLookup.itemFor("тыкву", names));
                // The router answers by the same reader: the phrase is the order for the gourd, never a sentence for the model.
                String routed = CompanionLocalCommands.route("добудь тыкву", "Олег", names);
                h.assertTrue("companion work obtain_item 1 minecraft:pumpkin".equals(routed),
                        "«добудь тыкву» did not become the order for the gourd: " + routed);
                h.assertTrue(CompanionItemLookup.blockFor("тыквы", names) == null
                                && "minecraft:pumpkin".equals(CompanionItemLookup.itemFor("тыквы", names)),
                        "«блок тыквы» is not the pumpkin: block " + CompanionItemLookup.blockFor("тыквы", names)
                                + ", item " + CompanionItemLookup.itemFor("тыквы", names));
                h.assertTrue("#minecraft:fences".equals(CompanionItemLookup.groupFor("забора", names)),
                        "«забора» is not the fences the game's tag holds: " + CompanionItemLookup.groupFor("забора", names));
                h.assertTrue("#minecraft:fence_gates".equals(CompanionItemLookup.groupFor("калитку", names)),
                        "«калитку» is not the game's fence gates: " + CompanionItemLookup.groupFor("калитку", names));
            }
        } finally {
            deleteTree(root);
        }
        h.succeed();
    }

    /**
     * An ask made before the packs carry ru_ru is answered with the name the game shows, and that answer is not kept: the
     * next ask, once a pack that carries the names is there, reads them. A memo that keeps the empty read pins en_us for
     * the rest of the session, and a chat made during a pack reload is exactly that first ask.
     */
    @GameTest(template = "empty")
    public static void anEmptyReadOfTheNamesIsNotKept(GameTestHelper h) throws Exception {
        var root = java.nio.file.Files.createTempDirectory("aicompanion-ru-late");
        try {
            var memo = new CompanionClientNames.Names();
            try (MultiPackResourceManager bare = new MultiPackResourceManager(PackType.CLIENT_RESOURCES,
                    List.of(ruPack(root, "bare", "minecraft", "{}")))) {
                // The first ask: the pack carries no name yet, so the read gives no reader and the name the game shows answers.
                String first = memo.ask(() -> CompanionClientNames.readerOrNull(CompanionClientNames.russianNames(bare)))
                        .apply(Items.PUMPKIN);
                h.assertTrue("Pumpkin".equals(first), "The empty read did not answer with the name the game shows: " + first);
            }
            try (MultiPackResourceManager late = new MultiPackResourceManager(PackType.CLIENT_RESOURCES,
                    List.of(ruPack(root, "late", "minecraft", GAME_RU)))) {
                // The second ask, after the pack that carries the names: the same memo reads them.
                String second = memo.ask(() -> CompanionClientNames.readerOrNull(CompanionClientNames.russianNames(late)))
                        .apply(Items.PUMPKIN);
                h.assertTrue("Тыква".equals(second), "The empty read was kept: the next ask still answers «" + second + "»");
                // And the reader is kept once it answers: an ask that gives nothing new still answers by it.
                h.assertTrue("Тыква".equals(memo.ask(() -> null).apply(Items.PUMPKIN)), "The reader of the names was not kept");
            }
        } finally {
            deleteTree(root);
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void theStackWordIsAWordOfItsOwn(GameTestHelper h) {
        h.assertTrue(CompanionNumbers.parse("два стака").count() == 128,
                "«два стака» is not 128: " + CompanionNumbers.parse("два стака").count());
        h.assertTrue(CompanionNumbers.parse("полтора стака").count() == 96,
                "«полтора стака» is not 96: " + CompanionNumbers.parse("полтора стака").count());
        h.assertTrue(CompanionNumbers.parse("три стопки").count() == 192,
                "«три стопки» is not 192: " + CompanionNumbers.parse("три стопки").count());
        var tables = CompanionNumbers.parse("добудь 4 верстака");
        h.assertTrue(tables.count() == 4 && tables.rest().equals("добудь верстака"),
                "«добудь 4 верстака» is not four tables: " + tables.count() + ", «" + tables.rest() + "»");
        h.succeed();
    }

    /** The game's own ru_ru keys of the things ordered here, as the game's own lang file gives them. */
    private static final String GAME_RU = """
            {"block.minecraft.pumpkin":"Тыква",
             "block.minecraft.carved_pumpkin":"Вырезанная тыква",
             "item.minecraft.pumpkin_seeds":"Семена тыквы",
             "item.minecraft.pumpkin_pie":"Тыквенный пирог",
             "block.minecraft.oak_fence":"Дубовый забор",
             "block.minecraft.spruce_fence":"Еловый забор",
             "block.minecraft.dark_oak_fence":"Забор из тёмного дуба",
             "block.minecraft.cherry_fence":"Вишнёвый забор",
             "block.minecraft.bamboo_fence":"Бамбуковый забор",
             "block.minecraft.oak_fence_gate":"Дубовые ворота",
             "block.minecraft.spruce_fence_gate":"Еловые ворота",
             "block.minecraft.dark_oak_fence_gate":"Ворота из тёмного дуба"}""";

    /** A mod's own namespace: its names stand beside the game's, as the mod's own lang file gives them. */
    private static final String MOD_RU = """
            {"entity.aicompanion.companion":"Компаньон",
             "item.aicompanion.guitar":"Гитара Олега"}""";

    /** A second game pack beside the game's own: its fence is a member of the same kind, and its name must not be lost. */
    private static final String SECOND_RU = """
            {"block.minecraft.jungle_fence":"Забор из тропического дерева"}""";

    /** A real folder pack holding one namespace's lang/ru_ru.json, as the game's own packs hold it. */
    private static PackResources ruPack(java.nio.file.Path root, String id, String namespace, String json) throws java.io.IOException {
        var pack = root.resolve(id);
        var lang = pack.resolve("assets").resolve(namespace).resolve("lang").resolve("ru_ru.json");
        java.nio.file.Files.createDirectories(lang.getParent());
        java.nio.file.Files.writeString(lang, json, java.nio.charset.StandardCharsets.UTF_8);
        java.nio.file.Files.writeString(pack.resolve("pack.mcmeta"),
                "{\"pack\":{\"pack_format\":15,\"description\":\"" + id + "\"}}", java.nio.charset.StandardCharsets.UTF_8);
        return new PathPackResources(new PackLocationInfo(id, Component.literal(id), PackSource.BUILT_IN, java.util.Optional.empty()), pack);
    }

    /** Removes the packs a row wrote, so a run leaves nothing behind. */
    private static void deleteTree(java.nio.file.Path root) {
        try (var walk = java.nio.file.Files.walk(root)) {
            walk.sorted(java.util.Comparator.reverseOrder()).forEach(path -> {
                try { java.nio.file.Files.deleteIfExists(path); } catch (java.io.IOException ignored) { }
            });
        } catch (java.io.IOException ignored) { }
    }

    // ---- helpers ----

    /** Runs each phrase in turn, its scene set up first, and checks what the bag holds after it. */
    private static void inTurn(GameTestHelper h, CompanionEntity c, List<String> phrases,
                               java.util.function.IntConsumer scene, java.util.function.IntConsumer check) {
        int[] at = {0};
        java.util.concurrent.atomic.AtomicReference<CompletableFuture<CompanionPlanRunner.Outcome>> future = new java.util.concurrent.atomic.AtomicReference<>();
        h.onEachTick(() -> {
            if (at[0] >= phrases.size()) return;
            if (future.get() == null) {
                scene.accept(at[0]);
                future.set(say(h, c, phrases.get(at[0])));
                return;
            }
            if (!future.get().isDone()) return;
            check.accept(at[0]);
            future.set(null);
            at[0]++;
        });
        h.succeedWhen(() -> h.assertTrue(at[0] >= phrases.size(),
                "Still on «" + phrases.get(Math.min(at[0], phrases.size() - 1)) + "»: " + c.getLastTaskResult()));
    }

    /** The step the router answers with, and its item and count: the order is a work step of the obtain path, not a sentence. */
    private static void step(GameTestHelper h, String phrase, String id, int count) {
        String command = CompanionLocalCommands.route(phrase, "Олег", RU);
        h.assertTrue(command != null, "«" + phrase + "» went to the model instead of the obtain logic");
        h.assertTrue(command.startsWith("companion work obtain_item "), "«" + phrase + "» is not an obtain: " + command);
        var actions = CompanionLocalCommands.actions(command);
        PlannedAction action = actions.getFirst();
        h.assertTrue(action.type().equals("obtain_item"), "«" + phrase + "» is not an obtain step: " + actions);
        h.assertTrue(action.item().equals(id), "«" + phrase + "» names " + action.item() + ", not " + id);
        h.assertTrue(action.count() == count, "«" + phrase + "» asks " + action.count() + ", not " + count);
        h.assertTrue(!CompanionLocalCommands.cancelsPlans(command), "A work order cancels the queue: " + command);
    }

    /** The craft step the router answers with: «сделай» makes the thing, it does not take what stands. */
    private static void craftStep(GameTestHelper h, String phrase, String id, int count) {
        String command = CompanionLocalCommands.route(phrase, "Олег", RU);
        h.assertTrue(command != null, "«" + phrase + "» went to the model instead of the craft");
        h.assertTrue(command.startsWith("companion work craft_item "), "«" + phrase + "» is not a craft: " + command);
        var actions = CompanionLocalCommands.actions(command);
        PlannedAction action = actions.getFirst();
        h.assertTrue(action.type().equals("craft_item"), "«" + phrase + "» is not a craft step: " + actions);
        h.assertTrue(action.item().equals(id), "«" + phrase + "» makes " + action.item() + ", not " + id);
        h.assertTrue(action.count() == count, "«" + phrase + "» asks " + action.count() + ", not " + count);
    }

    /** The player's phrase through the router and the runner: a local order, no model. */
    private static CompletableFuture<CompanionPlanRunner.Outcome> say(GameTestHelper h, CompanionEntity c, String phrase) {
        String command = CompanionLocalCommands.route(phrase, "Олег", RU);
        h.assertTrue(command != null, "«" + phrase + "» went to the model");
        return CompanionPlanRunner.run(CompanionLocalCommands.actions(command),
                new CompanionServerPlanPort(new CompanionPlanScheduler(h.getLevel().getServer()), c.getOwnerId(), "gametest-item-order", () -> false));
    }

    private static CompanionEntity spawn(GameTestHelper h) {
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), HOME_X, FEET, HOME_Z);
        var owner = h.makeMockServerPlayerInLevel();
        BlockPos stand = h.absolutePos(new BlockPos(HOME_X - 2, FEET, HOME_Z));
        owner.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        owner.setInvulnerable(true);
        c.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        c.setSearchRadius(32);
        c.setLifestyle(false, false);
        return c;
    }

    private static void flat(GameTestHelper h, Block floor) {
        for (int x = 0; x < SIDE; x++) for (int z = 0; z < SIDE; z++) for (int y = 0; y < TOP; y++) {
            boolean border = x == 0 || x == SIDE - 1 || z == 0 || z == SIDE - 1;
            if (y == 0 || border) h.setBlock(new BlockPos(x, y, z), Blocks.BEDROCK);
            else if (y == GROUND) h.setBlock(new BlockPos(x, y, z), floor);
            else if (y < GROUND) h.setBlock(new BlockPos(x, y, z), Blocks.DIRT);
            else h.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        }
    }

    /** A real placement by the player: the event the game fires, the bookkeeping the mod keeps (CompanionEvents.onBlockPlaced). */
    private static void placedByPlayer(GameTestHelper h, CompanionEntity c, BlockPos cell, Block block) {
        h.setBlock(cell, block);
        var player = (net.minecraft.server.level.ServerPlayer) h.getLevel().getPlayerByUUID(c.getOwnerId());
        NeoForge.EVENT_BUS.post(new BlockEvent.EntityPlaceEvent(
                net.neoforged.neoforge.common.util.BlockSnapshot.create(h.getLevel().dimension(), h.getLevel(), h.absolutePos(cell)),
                Blocks.GRASS_BLOCK.defaultBlockState(), player));
    }

    /** The journalled lines of this companion with this event name. */
    private static List<String> journal(CompanionEntity c, String event) {
        return journal(event, c.getUUID().toString());
    }

    /** The journalled lines with this event name that name this text (the companion's id or the order itself). */
    private static List<String> journal(String event, String named) {
        dev.aicompanion.CompanionDiagnostics.flush();
        var directory = net.neoforged.fml.loading.FMLPaths.GAMEDIR.get().resolve("logs").resolve("aicompanion");
        List<String> lines = new ArrayList<>();
        for (String name : List.of("companion-3.jsonl", "companion-2.jsonl", "companion-1.jsonl", "companion-latest.jsonl")) {
            try { lines.addAll(java.nio.file.Files.readAllLines(directory.resolve(name))); } catch (java.io.IOException | java.io.UncheckedIOException ignored) { }
        }
        return lines.stream().filter(line -> line.contains(named) && line.contains("\"event\":\"" + event + "\"")).toList();
    }

    private static int count(CompanionEntity c, Item item) {
        int count = 0;
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(item)) count += c.getItem(slot).getCount();
        for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND})
            if (c.getItemBySlot(slot).is(item)) count += c.getItemBySlot(slot).getCount();
        return count;
    }

    /**
     * The names a Russian client shows, hand-picked here because the GameTest server runs en_us. They stand in for the
     * player's language: the resolver is the same one the client runs, only the names come from here. A kind is listed by
     * the shapes the game's own ru_ru gives it («Дубовый забор» beside «Забор из тёмного дуба»), so the group rule is
     * tried on the real thing, and «Семена тыквы» is here so the gourd's own forms cannot be read as its seeds.
     */
    private static final java.util.Map<String, String> RU_NAMES = java.util.Map.ofEntries(
            java.util.Map.entry("pumpkin", "Тыква"),
            java.util.Map.entry("carved_pumpkin", "Вырезанная тыква"),
            java.util.Map.entry("pumpkin_seeds", "Семена тыквы"),
            java.util.Map.entry("pumpkin_pie", "Тыквенный пирог"),
            java.util.Map.entry("lapis_block", "Лазуритовый блок"),
            java.util.Map.entry("lapis_lazuli", "Лазурит"),
            java.util.Map.entry("gold_block", "Золотой блок"),
            java.util.Map.entry("cobblestone", "Булыжник"),
            java.util.Map.entry("glass", "Стекло"),
            java.util.Map.entry("white_wool", "Белая шерсть"),
            java.util.Map.entry("poppy", "Мак"),
            java.util.Map.entry("barrel", "Бочка"),
            java.util.Map.entry("oak_planks", "Дубовые доски"),
            java.util.Map.entry("spruce_planks", "Еловые доски"),
            java.util.Map.entry("birch_planks", "Берёзовые доски"),
            java.util.Map.entry("oak_fence", "Дубовый забор"),
            java.util.Map.entry("spruce_fence", "Еловый забор"),
            java.util.Map.entry("cherry_fence", "Вишнёвый забор"),
            java.util.Map.entry("dark_oak_fence", "Забор из тёмного дуба"),
            java.util.Map.entry("bamboo_fence", "Бамбуковый забор"),
            java.util.Map.entry("oak_fence_gate", "Дубовые ворота"),
            java.util.Map.entry("spruce_fence_gate", "Еловые ворота"),
            java.util.Map.entry("cherry_fence_gate", "Вишнёвые ворота"),
            java.util.Map.entry("dark_oak_fence_gate", "Ворота из тёмного дуба"),
            java.util.Map.entry("porkchop", "Свинина"),
            java.util.Map.entry("obsidian", "Обсидиан"),
            java.util.Map.entry("iron_ore", "Железная руда"),
            java.util.Map.entry("water_bucket", "Ведро воды"),
            java.util.Map.entry("oak_wood", "Дубовая древесина"),
            java.util.Map.entry("wooden_sword", "Деревянный меч"),
            java.util.Map.entry("wooden_pickaxe", "Деревянная кирка"),
            java.util.Map.entry("wooden_axe", "Деревянный топор"),
            java.util.Map.entry("cow_spawn_egg", "Яйцо призыва коровы"),
            java.util.Map.entry("end_portal_frame", "Рамка портала Края"),
            java.util.Map.entry("wolf_armor", "Броня для волка"),
            java.util.Map.entry("golden_sword", "Золотой меч"));

    private static final Function<Item, String> RU = CompanionItemOrderTests::russianName;

    private static String russianName(Item item) {
        String name = RU_NAMES.get(BuiltInRegistries.ITEM.getKey(item).getPath());
        return name != null ? name : new ItemStack(item).getHoverName().getString();
    }
}
