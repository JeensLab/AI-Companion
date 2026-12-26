package dev.aicompanion.gametest;

import com.google.gson.JsonParser;
import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionDialogue;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionPlanCodec;
import dev.aicompanion.client.CompanionPlanRequirements;
import dev.aicompanion.client.CompanionReply;
import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/** Things made for the player reach the player physically, and a "make" request is not padded with unasked work. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionHandOverTests {
    private static PlannedAction craft(String item) { return new PlannedAction("craft_item", 0, 1, item, "auto", "near_player"); }

    /** Game log 22.10: the model's exact plan for «сделай себе и мне каменное оружие и инструменты». */
    @GameTest(template = "empty")
    public static void forBothOfUsMakesTwoHandsOneOverAndDropsUnaskedWork(GameTestHelper h) {
        var model = new CompanionReply("Сейчас сделаю.", List.of(craft("minecraft:stone_sword"), craft("minecraft:stone_pickaxe"), craft("minecraft:stone_axe"),
                new PlannedAction("gather_stone", 0, 64), new PlannedAction("place_block", 0, 1, "minecraft:chest", "auto", "near_player"),
                new PlannedAction("store_items", 0, 1, "stone", "auto", "near_player")));
        var plan = CompanionPlanRequirements.apply("Привет, сделай себе и мне каменное оружие и инструменты", model).actions();
        h.assertTrue(plan.stream().noneMatch(step -> step.type().startsWith("gather_") || step.type().equals("store_items") || step.type().equals("place_block")),
                "Unasked dig or chest kept: " + plan);
        for (String item : List.of("minecraft:stone_sword", "minecraft:stone_pickaxe", "minecraft:stone_axe")) {
            h.assertTrue(plan.stream().anyMatch(step -> step.type().equals("craft_item") && step.item().equals(item) && step.count() == 2), "Not two of " + item + ": " + plan);
            h.assertTrue(plan.stream().anyMatch(step -> step.type().equals("give_items") && step.item().equals(item) && step.count() == 1), "Not handed over: " + item);
        }
        var forMe = CompanionPlanRequirements.apply("Сделай мне каменную кирку", new CompanionReply("Ок", List.of(craft("minecraft:stone_pickaxe")))).actions();
        h.assertTrue(forMe.size() == 2 && forMe.get(0).count() == 1 && forMe.get(1).type().equals("give_items"), "For me not handed over: " + forMe);
        var asked = new CompanionReply("Ок", List.of(new PlannedAction("gather_stone", 0, 30), craft("minecraft:stone_pickaxe"),
                new PlannedAction("store_items", 0, 1, "stone", "auto", "near_player")));
        h.assertTrue(CompanionPlanRequirements.apply("Добудь 30 камня, сделай кирку и сложи камень в сундук", asked).actions().equals(asked.actions()), "Asked work removed");
        // The second game request was a reproach with the same intent; the model again made one set and stored all of it.
        var reproach = new CompanionReply("Сейчас сделаю.", List.of(craft("minecraft:stone_sword"), craft("minecraft:stone_pickaxe"),
                new PlannedAction("place_block", 0, 1, "minecraft:chest", "auto", "near_player"),
                new PlannedAction("store_items", 0, 1, "minecraft:stone_sword", "auto", "near_player")));
        var fixed = CompanionPlanRequirements.apply("У тебя куча булыжника, почему ты не сделал себе и мне инструменты?", reproach).actions();
        h.assertTrue(fixed.stream().noneMatch(step -> step.type().equals("store_items") || step.type().equals("place_block"))
                && fixed.stream().filter(step -> step.type().equals("craft_item")).allMatch(step -> step.count() == 2)
                && fixed.stream().filter(step -> step.type().equals("give_items")).count() == 2, "Reproach not read as the same request: " + fixed);
        h.assertTrue(CompanionPlanRequirements.apply("Не делай мне кирку", new CompanionReply("Ок", List.of(craft("minecraft:stone_pickaxe")))).actions().size() == 1, "Negation rewritten");
        h.succeed();
    }

    /** «Сруби дерево и сделай верстак» with logs in the bag: the cutting was dropped as unasked work, the tree stayed and nobody said so. */
    @GameTest(template = "empty")
    public static void theTreeAskedForBesideACraftIsStillCut(GameTestHelper h) {
        var model = List.of(new PlannedAction("gather_wood", 0, 8), craft("minecraft:crafting_table"));
        for (String cut : List.of("Сруби дерево", "Поруби деревья", "Набери дерева", "Спили дерево", "Наколи дров", "Надо срубить дерево"))
            h.assertTrue(CompanionPlanRequirements.apply(cut + " и сделай верстак", new CompanionReply("Ок", model)).actions().equals(model), "Asked cutting removed: " + cut);
        h.assertTrue(CompanionPlanRequirements.apply("Сделай верстак", new CompanionReply("Ок", model)).actions().equals(model.subList(1, 2)), "Unasked cutting kept");
        h.succeed();
    }

    /** Handing over is a real toss to the player's feet; Oleg never picks the gift back up. */
    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void handOverIsATossNotATeleport(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        CompanionEntity companion = h.spawn(AICompanionMod.COMPANION.get(), 10, 1, 10);
        var player = h.makeMockServerPlayerInLevel();
        var at = h.absoluteVec(new net.minecraft.world.phys.Vec3(20.5, 1, 20.5));
        player.teleportTo(at.x, at.y, at.z);
        companion.setOwnerId(player.getUUID());
        player.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        CompanionEvents.getOwnedCompanion(player);
        companion.setItem(0, new ItemStack(Items.STONE_PICKAXE)); companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_SWORD));
        var owner = h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
        h.assertTrue(CompanionEvents.executeAction(owner, "give_items", "minecraft:stone_pickaxe", 1).success(), "Hand-over not accepted");
        h.assertTrue(!owner.getInventory().contains(new ItemStack(Items.STONE_PICKAXE)), "Teleported into the player's inventory");
        long[] doneAt = {-1};
        h.onEachTick(() -> { if (doneAt[0] < 0 && !companion.isWorking()) doneAt[0] = h.getTick(); });
        h.succeedWhen(() -> {
            h.assertTrue(doneAt[0] >= 0 && h.getTick() - doneAt[0] > 60, "Wait for the toss and a while after it");
            h.assertTrue(companion.didLastTaskSucceed() && count(companion, Items.STONE_PICKAXE) == 0, companion.getLastTaskResult());
            h.assertTrue(companion.getMainHandItem().is(Items.STONE_SWORD), "Gave away the tool in hand instead of the bag one");
            boolean onGround = !h.getLevel().getEntitiesOfClass(ItemEntity.class, owner.getBoundingBox().inflate(4),
                    item -> item.getItem().is(Items.STONE_PICKAXE)).isEmpty();
            h.assertTrue(onGround || owner.getInventory().contains(new ItemStack(Items.STONE_PICKAXE)), "Gift neither on the ground near the player nor picked up");
        });
    }

    /**
     * «Дай два алмаза» with one in the bag (issue 479): the one is thrown, and the player hears that there are no more. Said once and with no
     * number: «дай алмазы» and «дай еды» are planned as 64, which is not the player's. Nothing is added when all asked for are thrown (a renamed
     * diamond is a stack of its own), for «всё», and where the line about his bow has said what arrows are left.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void aShortHandOverSaysItIsShort(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        CompanionEntity companion = h.spawn(AICompanionMod.COMPANION.get(), 10, 1, 10);
        var player = h.makeMockServerPlayerInLevel();
        player.teleportTo(companion.getX() + 2, companion.getY(), companion.getZ() + 2);
        companion.setOwnerId(player.getUUID());
        player.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        CompanionEvents.getOwnedCompanion(player);
        ItemStack renamed = new ItemStack(Items.DIAMOND);
        renamed.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("Мой"));
        // The first four are short.
        var bags = List.of(List.of(new ItemStack(Items.DIAMOND)), List.of(new ItemStack(Items.DIAMOND, 3)), List.of(new ItemStack(Items.BREAD, 3)),
                List.of(new ItemStack(Items.OAK_LOG), new ItemStack(Items.BIRCH_LOG, 2)),
                List.of(new ItemStack(Items.DIAMOND), renamed), List.of(new ItemStack(Items.BREAD, 3)), List.of(new ItemStack(Items.BOW), new ItemStack(Items.ARROW, 2)));
        var orders = List.of(give(2, "minecraft:diamond"), give(64, "minecraft:diamond"), give(64, "food"), give(10, "logs"),
                give(2, "minecraft:diamond"), give(PlannedAction.ALL_CARRIED, "minecraft:bread"), give(5, "minecraft:arrow"));
        var told = new java.util.ArrayList<String>();
        int[] given = {0};
        h.onEachTick(() -> {
            if (companion.isWorking() || told.size() == orders.size()) return;
            if (given[0] > told.size()) {
                h.assertTrue(companion.didLastTaskSucceed(), companion.getLastTaskResult());
                told.add(CompanionDialogue.summarize(List.of(orders.get(told.size())), companion.getLastTaskResult()));
                if (told.size() == orders.size()) return;
            }
            int next = given[0]++;
            for (int slot = 0; slot < bags.get(next).size(); slot++) companion.setItem(slot, bags.get(next).get(slot).copy());
            var order = orders.get(next);
            h.assertTrue(CompanionEvents.executeAction(player, order.type(), order.item(), order.count()).success(), "Hand-over not accepted");
        });
        h.succeedWhen(() -> {
            h.assertTrue(told.size() == orders.size(), "Still giving: " + told);
            int diamonds = player.getInventory().countItem(Items.DIAMOND) + h.getLevel().getEntitiesOfClass(ItemEntity.class, player.getBoundingBox().inflate(6),
                    e -> e.getItem().is(Items.DIAMOND)).stream().mapToInt(e -> e.getItem().getCount()).sum();
            h.assertTrue(diamonds == 6 && count(companion, Items.DIAMOND) == 0, diamonds + " of 6 diamonds thrown, in the bag " + count(companion, Items.DIAMOND));
            for (int i = 0; i < orders.size(); i++) {
                int said = told.get(i).split("Больше в сумке нет\\.", -1).length - 1;
                h.assertTrue(said == (i < 4 ? 1 : 0) && !told.get(i).contains(" из "), "Hand-over " + i + " says it " + said + " times: " + told);
            }
        });
    }

    /** The player dies while the thing is being brought: nothing is thrown to the body, and it is handed over once the player is alive again. */
    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void nothingIsThrownToADeadPlayer(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        CompanionEntity companion = h.spawn(AICompanionMod.COMPANION.get(), 10, 1, 10);
        var player = h.makeMockServerPlayerInLevel();
        player.teleportTo(companion.getX() + 2, companion.getY(), companion.getZ() + 2);
        companion.setOwnerId(player.getUUID());
        player.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        CompanionEvents.getOwnedCompanion(player);
        companion.setItem(0, new ItemStack(Items.DIAMOND, 2));
        h.assertTrue(CompanionEvents.executeAction(player, "give_items", "minecraft:diamond", 2).success(), "Hand-over not accepted");
        player.setHealth(0);
        h.onEachTick(() -> {
            if (h.getTick() > 100) return;
            h.assertTrue(count(companion, Items.DIAMOND) == 2 && companion.isWorking(), "Thrown or given up with the player dead, in the bag " + count(companion, Items.DIAMOND) + ": " + companion.getLastTaskResult());
            if (h.getTick() == 100) player.setHealth(player.getMaxHealth());
        });
        h.succeedWhen(() -> {
            h.assertTrue(h.getTick() > 100 && !companion.isWorking() && companion.didLastTaskSucceed(), "Not handed over yet: " + companion.getLastTaskResult());
            int thrown = player.getInventory().countItem(Items.DIAMOND) + h.getLevel().getEntitiesOfClass(ItemEntity.class, player.getBoundingBox().inflate(6),
                    e -> e.getItem().is(Items.DIAMOND)).stream().mapToInt(e -> e.getItem().getCount()).sum();
            h.assertTrue(thrown == 2 && count(companion, Items.DIAMOND) == 0, thrown + " of 2 diamonds thrown, in the bag " + count(companion, Items.DIAMOND));
        });
    }

    private static PlannedAction give(int count, String item) { return new PlannedAction("give_items", 0, count, item); }

    /**
     * Game 27.10: two helmets made in a mine, the player 54 blocks off on the surface; the single direct path found no way and the
     * hand-over gave up after 40 s. Here a long wall stands between them, the way round is longer than one search of the pathfinder.
     */
    @GameTest(template = "large_search", timeoutTicks = 3000)
    public static void handOverFromFarBehindAWallGoesInLegs(GameTestHelper h) {
        for (int x = 0; x < 128; x++) for (int z = 0; z < 128; z++) {
            h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
            if (x == 0 || x == 127 || z == 0 || z == 127 || (z == 90 && x >= 30)) for (int y = 1; y <= 3; y++) h.setBlock(new BlockPos(x, y, z), Blocks.BEDROCK);
        }
        CompanionEntity companion = h.spawn(AICompanionMod.COMPANION.get(), 64, 1, 64);
        var player = h.makeMockServerPlayerInLevel();
        BlockPos stand = h.absolutePos(new BlockPos(62, 1, 118));
        player.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        companion.setOwnerId(player.getUUID());
        player.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        CompanionEvents.getOwnedCompanion(player);
        companion.setSearchRadius(60);
        companion.setItem(0, new ItemStack(Items.IRON_HELMET, 2));
        var owner = h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
        h.assertTrue(CompanionEvents.executeAction(owner, "give_items", "minecraft:iron_helmet", 2).success(), "Hand-over not accepted");
        h.succeedWhen(() -> {
            h.assertTrue(!companion.isWorking() && companion.didLastTaskSucceed(), companion.getLastTaskResult());
            boolean onGround = h.getLevel().getEntitiesOfClass(ItemEntity.class, owner.getBoundingBox().inflate(6),
                    item -> item.getItem().is(Items.IRON_HELMET)).stream().mapToInt(item -> item.getItem().getCount()).sum() == 2;
            h.assertTrue(onGround || owner.getInventory().countItem(Items.IRON_HELMET) == 2, "Helmets not at the player");
            h.assertTrue(count(companion, Items.IRON_HELMET) == 0, "Kept the helmets");
        });
    }

    /**
     * Game 28.10, the same run after the walk in legs: from the mine there was no leg at all and the hand-over gave up in a second,
     * before the self-rescue could cut the steps up that it cut there the day before. Here he is shut in stone below the player.
     */
    @GameTest(template = "large_search", timeoutTicks = 3000)
    public static void handOverFromAMineClimbsOutAndWalks(GameTestHelper h) {
        for (int x = 0; x < 128; x++) for (int z = 0; z < 128; z++) {
            h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
            if (x >= 54 && x <= 74 && z >= 54 && z <= 122) for (int y = 1; y <= 3; y++) h.setBlock(new BlockPos(x, y, z), Blocks.STONE);
        }
        h.setBlock(new BlockPos(64, 1, 64), Blocks.AIR);
        h.setBlock(new BlockPos(64, 2, 64), Blocks.AIR);
        CompanionEntity companion = h.spawn(AICompanionMod.COMPANION.get(), 64, 1, 64);
        var player = h.makeMockServerPlayerInLevel();
        BlockPos stand = h.absolutePos(new BlockPos(64, 4, 118));
        player.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        companion.setOwnerId(player.getUUID());
        player.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        CompanionEvents.getOwnedCompanion(player);
        companion.setSearchRadius(60);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        companion.setItem(0, new ItemStack(Items.IRON_HELMET, 2));
        var owner = h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
        h.assertTrue(CompanionEvents.executeAction(owner, "give_items", "minecraft:iron_helmet", 2).success(), "Hand-over not accepted");
        h.succeedWhen(() -> {
            h.assertTrue(!companion.isWorking() && companion.didLastTaskSucceed(), companion.getLastTaskResult());
            boolean onGround = h.getLevel().getEntitiesOfClass(ItemEntity.class, owner.getBoundingBox().inflate(6),
                    item -> item.getItem().is(Items.IRON_HELMET)).stream().mapToInt(item -> item.getItem().getCount()).sum() == 2;
            h.assertTrue(onGround || owner.getInventory().countItem(Items.IRON_HELMET) == 2, "Helmets not at the player");
        });
    }

    /** Game 27.10: a failed hand-over was heard as «С этим пока не справился»; it must say the things are still with him. */
    @GameTest(template = "empty")
    public static void failedHandOverSaysItemsAreStillWithHim(GameTestHelper h) {
        var steps = List.of(new PlannedAction("give_items", 0, 2, "minecraft:iron_helmet"));
        String said = dev.aicompanion.client.CompanionDialogue.summarize(steps, "План остановлен: Не смог к тебе подойти, вещи остались у меня.");
        h.assertTrue(said.contains("у меня") && said.contains("дошёл") && !said.contains("не справился"), said);
        h.succeed();
    }

    /** Every stop of a hand-over says the things are still with him: «can't see you» and the stall in «Несу тебе вещи» included. */
    @GameTest(template = "empty")
    public static void everyHandOverStopSaysItemsAreStillWithHim(GameTestHelper h) {
        var steps = List.of(new PlannedAction("give_items", 0, 2, "minecraft:iron_helmet"));
        String seen = dev.aicompanion.client.CompanionDialogue.summarize(steps, "План остановлен: Не вижу тебя рядом, отдать не могу.");
        h.assertTrue(seen.equals("Не вижу тебя рядом, вещи остались у меня."), seen);
        String stalled = dev.aicompanion.client.CompanionDialogue.summarize(steps,
                "План остановлен: Полторы минуты стоял без продвижения: «Несу тебе вещи». Остановился, вещи у меня.");
        h.assertTrue(stalled.contains("вещи остались у меня") && !stalled.contains("не справился"), stalled);
        // Other messages keep their kind.
        h.assertTrue(dev.aicompanion.CompanionFailureMessages.kind("Не вижу тебя в этом измерении.") == dev.aicompanion.CompanionFailureMessages.Kind.OTHER, "dimension");
        h.succeed();
    }

    /** Game 28.10: the player shut in glass heard «С этим пока не справился» for «Не могу к тебе пройти»; no way is said as no way. */
    @GameTest(template = "empty")
    public static void noWayToThePlayerIsSaidAsSuch(GameTestHelper h) {
        String come = dev.aicompanion.client.CompanionDialogue.summarize(List.of(new PlannedAction("come", 0, 1)), "План остановлен: Не могу к тебе пройти.");
        h.assertTrue(come.equals("Не могу к тебе пройти."), come);
        String give = dev.aicompanion.client.CompanionDialogue.summarize(List.of(new PlannedAction("give_items", 0, 2, "minecraft:iron_helmet")),
                "План остановлен: Не могу к тебе пройти, вещи остались у меня.");
        h.assertTrue(give.equals("Не могу к тебе пройти, вещи остались у меня."), give);
        // Things left with him for another reason keep their kind.
        h.assertTrue(dev.aicompanion.CompanionFailureMessages.kind("Работа прервалась выходом из мира. Вещи остались у меня.") == dev.aicompanion.CompanionFailureMessages.Kind.OTHER, "world exit");
        h.succeed();
    }

    /**
     * The player is shut in a bedrock box 50 blocks off. The walk in legs gets up to the wall and stands there: that is the end, not a
     * reason to start the walk again from another spot until the ten-minute deadline (review of 28.10).
     */
    @GameTest(template = "large_search", timeoutTicks = 2400)
    public static void handOverToAnUnreachablePlayerEndsAfterTheLegsGiveUp(GameTestHelper h) {
        for (int x = 0; x < 128; x++) for (int z = 0; z < 128; z++) {
            h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
            boolean wall = x >= 59 && x <= 69 && z >= 109 && z <= 119 && !(x >= 60 && x <= 68 && z >= 110 && z <= 118);
            boolean roof = x >= 59 && x <= 69 && z >= 109 && z <= 119;
            for (int y = 1; y <= 4; y++) if (wall) h.setBlock(new BlockPos(x, y, z), Blocks.BEDROCK);
            if (roof) h.setBlock(new BlockPos(x, 5, z), Blocks.BEDROCK);
        }
        CompanionEntity companion = h.spawn(AICompanionMod.COMPANION.get(), 64, 1, 64);
        var player = h.makeMockServerPlayerInLevel();
        BlockPos stand = h.absolutePos(new BlockPos(64, 1, 114));
        player.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        companion.setOwnerId(player.getUUID());
        player.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        CompanionEvents.getOwnedCompanion(player);
        companion.setSearchRadius(60);
        companion.setItem(0, new ItemStack(Items.IRON_HELMET, 2));
        var owner = h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
        h.assertTrue(CompanionEvents.executeAction(owner, "give_items", "minecraft:iron_helmet", 2).success(), "Hand-over not accepted");
        h.succeedWhen(() -> {
            h.assertTrue(!companion.isWorking(), "Still walking: " + companion.getLastTaskResult());
            // Our search proves the box sealed (the game's could only give up): «no way» is the honest end; stuck is the other.
            h.assertTrue(!companion.didLastTaskSucceed() && (companion.getLastTaskResult().contains("Не смог к тебе подойти") || companion.getLastTaskResult().contains("Не могу к тебе пройти")), companion.getLastTaskResult());
            h.assertTrue(count(companion, Items.IRON_HELMET) == 2, "Helmets left him");
        });
    }

    /** Game log 22.10: "put the stone sword in the chest" also put away the sword Oleg uses himself. */
    @GameTest(template = "tall_tree", timeoutTicks = 500)
    public static void storingANamedToolMovesOnlyTheRequestedOne(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        BlockPos chestPos = new BlockPos(18, 1, 16); h.setBlock(chestPos, Blocks.CHEST);
        CompanionEntity companion = h.spawn(AICompanionMod.COMPANION.get(), 16, 1, 16);
        var player = h.makeMockServerPlayerInLevel();
        player.teleportTo(companion.getX() - 3, companion.getY(), companion.getZ() - 3);
        companion.setOwnerId(player.getUUID());
        player.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        CompanionEvents.getOwnedCompanion(player);
        // As in the game: both swords in the bag (the new one and his own).
        companion.setItem(0, new ItemStack(Items.STONE_SWORD)); companion.setItem(1, new ItemStack(Items.STONE_SWORD)); companion.setItem(2, new ItemStack(Items.COBBLESTONE, 10));
        var owner = h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
        h.assertTrue(CompanionEvents.executeAction(owner, "store_items", "minecraft:stone_sword", 1).success(), "Store not accepted");
        h.succeedWhen(() -> {
            h.assertTrue(!companion.isWorking() && companion.didLastTaskSucceed(), companion.getLastTaskResult());
            var chest = (net.minecraft.world.Container) h.getBlockEntity(chestPos);
            int inChest = 0; for (int slot = 0; slot < chest.getContainerSize(); slot++) if (chest.getItem(slot).is(Items.STONE_SWORD)) inChest++;
            h.assertTrue(inChest == 1 && count(companion, Items.STONE_SWORD) == 1,
                    "Expected one sword stored and his own kept: chest=" + inChest + " " + companion.getStoredItemsSummary());
            h.assertTrue(count(companion, Items.COBBLESTONE) == 10, "Stored other things too");
        });
    }

    /** «Отдай мне все свои вещи» (issue 128): a hand-over of the whole bag, said straight or written by the model, not a chest. */
    @GameTest(template = "empty")
    public static void giveEverythingIsAHandOverOfTheWholeBag(GameTestHelper h) {
        for (String said : List.of("Отдай мне все свои вещи", "скинь все предметы", "Олег, дай мне все вещи!")) {
            String command = CompanionLocalCommands.route(said, "Олег", List.of(), false);
            var steps = command == null ? List.<PlannedAction>of() : CompanionLocalCommands.actions(command);
            h.assertTrue(steps.size() == 1 && "give_items".equals(steps.get(0).type()) && "all".equals(steps.get(0).item()), said + " → " + command);
        }
        // A bare «всё» may be all of the iron just talked about, «ресурсы» are without the tools: the model's, with the talk.
        for (String said : List.of("отдай все бревна", "дай мне всё", "отдай все ресурсы")) {
            String command = CompanionLocalCommands.route(said, "Олег", List.of(), false);
            h.assertTrue(command == null || !command.endsWith(" all"), said + " read as the whole bag: " + command);
        }
        // As models write it: a number with it, or an id of its own.
        var model = CompanionPlanCodec.parsePlan(JsonParser.parseString("[{\"action\":\"give_items\",\"item\":\"all\",\"count\":300},"
                + "{\"action\":\"give_items\",\"item\":\"minecraft:all\"}]"));
        h.assertTrue(model.size() == 2 && model.stream().allMatch(step -> "all".equals(step.item()) && step.count() == 1), "Decoded as " + model);
        // A sword made for the player goes with the bag given after it; a bag given before it is no hand-over of the sword.
        var giveAll = new PlannedAction("give_items", 0, 1, "all", "auto", "near_player");
        var after = CompanionPlanRequirements.apply("Сделай мне каменный меч и отдай мне все вещи", new CompanionReply("Ок", List.of(craft("minecraft:stone_sword"), giveAll))).actions();
        h.assertTrue(after.size() == 2, "A hand-over of the sword added after the whole bag: " + after);
        var before = CompanionPlanRequirements.apply("Отдай мне все вещи и сделай мне каменный меч", new CompanionReply("Ок", List.of(giveAll, craft("minecraft:stone_sword")))).actions();
        h.assertTrue(before.size() == 3 && "minecraft:stone_sword".equals(before.get(2).item()), "The sword made after the bag was not handed over: " + before);
        h.succeed();
    }

    /** Nurik 06.12: «отдай все вещи» with a full bag. The whole bag goes to his feet, whatever count the model wrote; the sword in hand stays. */
    @GameTest(template = "tall_tree", timeoutTicks = 500)
    public static void givingEverythingThrowsTheWholeBagAndKeepsTheHand(GameTestHelper h) { giveAll(h, new ItemStack(Items.STONE_SWORD)); }

    /** An empty hand stays empty: the tool the way took out goes with the bag, and the last stack of the bag is not left for it. */
    @GameTest(template = "tall_tree", timeoutTicks = 500)
    public static void givingEverythingFromAnEmptyHandGivesTheToolTakenOnTheWay(GameTestHelper h) { giveAll(h, ItemStack.EMPTY); }

    private static void giveAll(GameTestHelper h, ItemStack hand) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        CompanionEntity companion = h.spawn(AICompanionMod.COMPANION.get(), 16, 1, 16);
        var player = h.makeMockServerPlayerInLevel();
        player.teleportTo(companion.getX() - 6, companion.getY(), companion.getZ() - 6);
        companion.setOwnerId(player.getUUID());
        player.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        CompanionEvents.getOwnedCompanion(player);
        companion.setItem(0, new ItemStack(Items.COBBLESTONE, 64)); companion.setItem(5, new ItemStack(Items.COBBLESTONE, 30));
        companion.setItem(9, new ItemStack(Items.BREAD, 2)); companion.setItem(26, new ItemStack(Items.IRON_PICKAXE));
        companion.setItem(13, new ItemStack(Items.IRON_SHOVEL));
        companion.setItemSlot(EquipmentSlot.MAINHAND, hand.copy());
        var owner = h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
        h.assertTrue(CompanionEvents.executeAction(owner, "give_items", "all", 1).success(), "Hand-over not accepted: " + companion.getLastTaskResult());
        // Once under way, as a climb up to the player would: a tool out of the bag with no hand kept for it.
        h.runAfterDelay(2, () -> {
            companion.takeToolForBlock(Blocks.DIRT.defaultBlockState());
            companion.forgetKeptHand();
            h.assertTrue(companion.isWorking() && companion.getMainHandItem().is(Items.IRON_SHOVEL), "No shovel taken out on the way: " + companion.getMainHandItem());
        });
        h.succeedWhen(() -> {
            h.assertTrue(!companion.isWorking() && companion.didLastTaskSucceed(), companion.getLastTaskResult());
            for (int slot = 0; slot < companion.getContainerSize(); slot++) h.assertTrue(companion.getItem(slot).isEmpty(), "Left in the bag: " + companion.getItem(slot));
            h.assertTrue(hand.isEmpty() ? companion.getMainHandItem().isEmpty() : companion.getMainHandItem().is(hand.getItem()),
                    "In his hand " + companion.getMainHandItem() + ", was " + hand);
            for (var expected : List.of(new ItemStack(Items.COBBLESTONE, 94), new ItemStack(Items.BREAD, 2), new ItemStack(Items.IRON_PICKAXE), new ItemStack(Items.IRON_SHOVEL))) {
                int got = owner.getInventory().countItem(expected.getItem()) + h.getLevel().getEntitiesOfClass(ItemEntity.class, owner.getBoundingBox().inflate(6),
                        e -> e.getItem().is(expected.getItem())).stream().mapToInt(e -> e.getItem().getCount()).sum();
                h.assertTrue(got == expected.getCount(), expected.getItem() + ": " + got + " of " + expected.getCount() + " reached the player");
            }
        });
    }

    private static int count(CompanionEntity companion, Item item) {
        int count = 0;
        for (int slot = 0; slot < companion.getContainerSize(); slot++) if (companion.getItem(slot).is(item)) count += companion.getItem(slot).getCount();
        for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND}) if (companion.getItemBySlot(slot).is(item)) count += companion.getItemBySlot(slot).getCount();
        return count;
    }
}
