package dev.aicompanion.gametest;

import com.google.gson.JsonParser;
import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionEquipmentCommands;
import dev.aicompanion.client.CompanionPlanCodec;
import dev.aicompanion.client.OpenRouterRetry;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.inventory.CompanionEquipmentContainer;
import dev.aicompanion.inventory.CompanionMenu;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;

@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionEquipmentTests {
    @GameTest(template = "empty")
    public static void equipSwapUnequipAndPersistence(GameTestHelper helper) {
        CompanionEntity companion = companion(helper);
        companion.setItem(0, new ItemStack(Items.WOODEN_SWORD));
        companion.setItem(1, new ItemStack(Items.IRON_PICKAXE));
        companion.setItem(2, new ItemStack(Items.IRON_CHESTPLATE));
        companion.setItem(3, new ItemStack(Items.SHIELD));
        helper.assertTrue(companion.equipItem("sword", "mainhand").success(), "Sword equip failed");
        helper.assertTrue(count(companion, Items.WOODEN_SWORD) == 0 && companion.getMainHandItem().is(Items.WOODEN_SWORD), "Sword duplicated or lost");
        helper.assertTrue(companion.equipItem("pickaxe", "mainhand").success(), "Pickaxe equip failed");
        helper.assertTrue(count(companion, Items.WOODEN_SWORD) == 1 && companion.getMainHandItem().is(Items.IRON_PICKAXE), "Previous weapon not returned to bag");
        helper.assertTrue(companion.equipItem("minecraft:iron_chestplate", "auto").success(), "Armor equip failed");
        helper.assertTrue(companion.equipItem("shield", "offhand").success(), "Shield equip failed");
        CompoundTag saved = new CompoundTag();
        companion.addAdditionalSaveData(saved);
        CompanionEntity restored = AICompanionMod.COMPANION.get().create(helper.getLevel());
        restored.readAdditionalSaveData(saved);
        helper.assertTrue(restored.getMainHandItem().is(Items.IRON_PICKAXE) && restored.getOffhandItem().is(Items.SHIELD)
                && restored.getItemBySlot(EquipmentSlot.CHEST).is(Items.IRON_CHESTPLATE), "Equipment not persisted");
        helper.assertTrue(restored.unequipItem("mainhand").success() && restored.getMainHandItem().isEmpty()
                && count(restored, Items.IRON_PICKAXE) == 1, "Unequip lost or copied pickaxe");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void fullBagAndWrongArmorDoNotLoseEquipment(GameTestHelper helper) {
        CompanionEntity companion = companion(helper);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.WOODEN_SWORD));
        companion.setItem(0, new ItemStack(Items.TORCH, 64));
        for (int slot = 1; slot < 27; slot++) companion.setItem(slot, new ItemStack(Items.DIRT, 64));
        // A full bag: the sword and the whole stack trade places, nothing is lost.
        helper.assertTrue(companion.equipItem("minecraft:torch", "mainhand").success(), "Swap with a full bag refused");
        helper.assertTrue(companion.getMainHandItem().is(Items.TORCH) && companion.getMainHandItem().getCount() == 64
                && companion.getItem(0).is(Items.WOODEN_SWORD) && companion.getItem(0).getCount() == 1, "The swap consumed an item");
        helper.assertTrue(!companion.unequipItem("mainhand").success() && companion.getMainHandItem().getCount() == 64, "Failed unequip lost torches");
        helper.assertTrue(!companion.equipItem("minecraft:torch", "head").success(), "Invalid armor accepted");
        helper.assertTrue(companion.equipItem("sword", "mainhand").success() && companion.getMainHandItem().is(Items.WOODEN_SWORD)
                && count(companion, Items.TORCH) == 64, "The sword did not come back: " + companion.getMainHandItem());
        // An armor slot takes one item: a stack of two cannot trade places with a helmet.
        companion.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        companion.setItem(1, new ItemStack(Items.CARVED_PUMPKIN, 2));
        helper.assertTrue(!companion.equipItem("minecraft:carved_pumpkin", "head").success(), "Two pumpkins on his head");
        helper.assertTrue(companion.getItemBySlot(EquipmentSlot.HEAD).is(Items.IRON_HELMET) && count(companion, Items.CARVED_PUMPKIN) == 2
                && count(companion, Items.IRON_HELMET) == 0, "The refused swap moved things");
        helper.succeed();
    }

    /** The eyes he held while he broke a stone come back into his hand with a full bag, all twelve. */
    @GameTest(template = "empty")
    public static void theStackHeComesBackToAfterABreakIsNotLostToAFullBag(GameTestHelper helper) {
        CompanionEntity companion = companion(helper);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.ENDER_EYE, 12));
        companion.setItem(0, new ItemStack(Items.IRON_PICKAXE));
        for (int slot = 1; slot < 27; slot++) companion.setItem(slot, new ItemStack(Items.DIRT, 64));
        companion.takeToolForBlock(Blocks.STONE.defaultBlockState());
        helper.assertTrue(companion.getMainHandItem().is(Items.IRON_PICKAXE), "No pickaxe taken: " + companion.getMainHandItem());
        companion.putToolAway();
        helper.assertTrue(companion.getMainHandItem().is(Items.ENDER_EYE) && companion.getMainHandItem().getCount() == 12
                && companion.getItem(0).is(Items.IRON_PICKAXE), "Eyes not back: " + companion.getMainHandItem() + ", " + companion.getItem(0));
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void menuMovesRealGearAndChecksOwnership(GameTestHelper helper) {
        CompanionEntity companion = companion(helper);
        var player = helper.makeMockServerPlayerInLevel();
        player.setPos(companion.position());
        companion.setOwnerId(player.getUUID());
        companion.setItem(0, new ItemStack(Items.WOODEN_SWORD));
        CompanionMenu menu = new CompanionMenu(1, player.getInventory(), companion);
        helper.assertTrue(menu.slots.size() == 69 && menu.stillValid(player), "Menu layout or ownership incorrect");
        helper.assertTrue(!menu.getSlot(0).mayPlace(new ItemStack(Items.WOODEN_SWORD)), "Sword allowed in helmet slot");
        helper.assertTrue(menu.getSlot(0).mayPlace(new ItemStack(Items.IRON_HELMET)), "Helmet rejected");
        menu.quickMoveStack(player, 6);
        helper.assertTrue(companion.getMainHandItem().is(Items.WOODEN_SWORD) && count(companion, Items.WOODEN_SWORD) == 0, "Bag-to-hand shift transfer failed");
        menu.quickMoveStack(player, 4);
        helper.assertTrue(companion.getMainHandItem().isEmpty() && player.getInventory().countItem(Items.WOODEN_SWORD) == 1, "Gear-to-player shift transfer duplicated or lost sword");
        player.getInventory().setItem(9, new ItemStack(Items.IRON_HELMET));
        menu.quickMoveStack(player, 33);
        helper.assertTrue(companion.getItemBySlot(EquipmentSlot.HEAD).is(Items.IRON_HELMET), "Player-to-armor transfer failed");
        var stranger = helper.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        stranger.setPos(companion.position());
        helper.assertTrue(!menu.stillValid(stranger), "Other player can use companion bag");
        menu.removed(player);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void weaponDamageArmorAndDurabilityAreReal(GameTestHelper helper) {
        CompanionEntity companion = companion(helper);
        companion.setItem(0, new ItemStack(Items.WOODEN_SWORD));
        companion.setItem(1, new ItemStack(Items.DIAMOND_CHESTPLATE));
        helper.assertTrue(companion.equipItem("sword", "mainhand").success(), "Equip failed");
        helper.assertTrue(companion.equipItem("chestplate", "auto").success(), "Armor failed");
        var target = helper.spawn(EntityType.PIG, 5, 1, 2);
        target.setNoAi(true);
        helper.runAfterDelay(3, () -> {
            helper.assertTrue(companion.getAttributeValue(Attributes.ATTACK_DAMAGE) >= 4, "Sword does not affect attack damage");
            helper.assertTrue(companion.getAttributeValue(Attributes.ARMOR) >= 8, "Armor does not protect companion");
            float health = target.getHealth();
            helper.assertTrue(companion.doHurtTarget(target) && target.getHealth() <= health - 4, "Sword did not deal expected damage");
            helper.assertTrue(companion.getMainHandItem().getDamageValue() == 1, "Sword durability was not consumed");
            helper.succeed();
        });
    }

    @GameTest(template = "empty")
    public static void automaticToolAndWeaponSelectionPreservesBag(GameTestHelper helper) {
        CompanionEntity companion = companion(helper);
        companion.setItem(0, new ItemStack(Items.DIAMOND_SWORD));
        companion.setItem(1, new ItemStack(Items.WOODEN_AXE));
        companion.setItem(2, new ItemStack(Items.IRON_SHOVEL));
        companion.selectToolForBlock(Blocks.OAK_LOG.defaultBlockState());
        helper.assertTrue(companion.getMainHandItem().is(Items.WOODEN_AXE), "Axe not selected for wood");
        companion.selectToolForBlock(Blocks.DIRT.defaultBlockState());
        helper.assertTrue(companion.getMainHandItem().is(Items.IRON_SHOVEL) && count(companion, Items.WOODEN_AXE) == 1, "Shovel not selected or axe lost");
        companion.selectWeaponForCombat();
        helper.assertTrue(companion.getMainHandItem().is(Items.DIAMOND_SWORD) && count(companion, Items.IRON_SHOVEL) == 1, "Combat weapon choice wrong");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aSwordBeatsAnAxeThatHitsHarderButTwiceAsRarely(GameTestHelper helper) {
        CompanionEntity companion = companion(helper);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.WOODEN_AXE));
        companion.setItem(0, new ItemStack(Items.STONE_SWORD));
        companion.selectWeaponForCombat();
        helper.assertTrue(companion.getMainHandItem().is(Items.STONE_SWORD) && count(companion, Items.WOODEN_AXE) == 1, "Fights with " + companion.getMainHandItem());
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void duplicateMergePreservesBothHandsAndArmor(GameTestHelper helper) {
        CompanionEntity canonical = companion(helper);
        CompanionEntity duplicate = companion(helper);
        canonical.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.WOODEN_SWORD));
        duplicate.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_AXE));
        duplicate.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        canonical.mergeStoredItemsFrom(duplicate);
        helper.assertTrue(canonical.getMainHandItem().is(Items.WOODEN_SWORD) && count(canonical, Items.IRON_AXE) == 1
                && canonical.getItemBySlot(EquipmentSlot.HEAD).is(Items.IRON_HELMET), "Equipment lost merging duplicate");
        helper.assertTrue(new CompanionEquipmentContainer(duplicate).isEmpty(), "Duplicate kept a copy of equipment");
        helper.succeed();
    }

    /** Stream 29.11 (#271): «надень сетик», «надевай всё» put on one piece or none; the whole set goes on, and what is missing is named. */
    @GameTest(template = "empty")
    public static void wearAllPutsOnEveryArmorPieceInTheBag(GameTestHelper helper) {
        for (String phrase : new String[] {"Надень сетик", "надевай всё", "Надень броню", "одень всю броню"})
            helper.assertTrue("companion equip armor auto".equals(dev.aicompanion.client.CompanionLocalCommands.route(phrase, "Олег")),
                    "Not the whole set: " + phrase + " -> " + dev.aicompanion.client.CompanionLocalCommands.route(phrase, "Олег"));
        for (String phrase : new String[] {"оденься в броню", "надень весь комплект"})
            helper.assertTrue("companion equip armor auto".equals(CompanionEquipmentCommands.parse(phrase, "Олег")), "Not the whole set: " + phrase);
        // Review: negations, questions, taking off, a named piece or material, armor for someone else stay off this path.
        for (String phrase : new String[] {"возьми всё", "не надевай броню", "не надо надевать броню", "сними броню, не надевай её",
                "ты надеваешь всё?", "надень железную броню", "всё, надевай шлем", "надень броню на лошадь", "одень меня во всё"})
            helper.assertTrue(!"companion equip armor auto".equals(CompanionEquipmentCommands.parse(phrase, "Олег")), "Wrongly the whole set: " + phrase);
        CompanionEntity upgrade = companion(helper);
        upgrade.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET));
        upgrade.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.ELYTRA));
        upgrade.setItem(0, new ItemStack(Items.DIAMOND_HELMET));
        upgrade.setItem(1, new ItemStack(Items.DIAMOND_CHESTPLATE));
        upgrade.setItem(2, new ItemStack(Items.CARVED_PUMPKIN));
        var upgraded = upgrade.equipItem("armor", "auto");
        helper.assertTrue(upgrade.getItemBySlot(EquipmentSlot.HEAD).is(Items.DIAMOND_HELMET) && count(upgrade, Items.LEATHER_HELMET) == 1,
                "Worse helmet not swapped for the better: " + upgraded.message());
        helper.assertTrue(upgrade.getItemBySlot(EquipmentSlot.CHEST).is(Items.ELYTRA) && count(upgrade, Items.CARVED_PUMPKIN) == 1,
                "Elytra swapped away or pumpkin taken for armor: " + upgraded.message());
        CompanionEntity pumpkinOnly = companion(helper);
        pumpkinOnly.setItem(0, new ItemStack(Items.CARVED_PUMPKIN));
        helper.assertTrue(!pumpkinOnly.equipItem("armor", "auto").success() && pumpkinOnly.getItemBySlot(EquipmentSlot.HEAD).isEmpty(), "A pumpkin is no armor");
        CompanionEntity full = companion(helper);
        full.setItem(0, new ItemStack(Items.DIAMOND_HELMET));
        full.setItem(1, new ItemStack(Items.IRON_HELMET));
        full.setItem(2, new ItemStack(Items.DIAMOND_CHESTPLATE));
        full.setItem(3, new ItemStack(Items.DIAMOND_LEGGINGS));
        full.setItem(4, new ItemStack(Items.DIAMOND_BOOTS));
        helper.assertTrue(full.equipItem("armor", "auto").success(), "Set equip failed");
        helper.assertTrue(full.getItemBySlot(EquipmentSlot.HEAD).is(Items.DIAMOND_HELMET) && full.getItemBySlot(EquipmentSlot.CHEST).is(Items.DIAMOND_CHESTPLATE)
                && full.getItemBySlot(EquipmentSlot.LEGS).is(Items.DIAMOND_LEGGINGS) && full.getItemBySlot(EquipmentSlot.FEET).is(Items.DIAMOND_BOOTS),
                "Not every slot got its best piece");
        helper.assertTrue(count(full, Items.DIAMOND_CHESTPLATE) == 0 && count(full, Items.IRON_HELMET) == 1, "Armor duplicated or lost");
        CompanionEntity half = companion(helper);
        half.setItem(0, new ItemStack(Items.IRON_HELMET));
        half.setItem(1, new ItemStack(Items.IRON_BOOTS));
        var result = half.equipItem("armor", "auto");
        helper.assertTrue(result.success() && half.getItemBySlot(EquipmentSlot.HEAD).is(Items.IRON_HELMET)
                && half.getItemBySlot(EquipmentSlot.FEET).is(Items.IRON_BOOTS), "Partial set not worn: " + result.message());
        helper.assertTrue(result.message().contains("нагрудника и поножей") && result.message().indexOf("Надел") == result.message().lastIndexOf("Надел"),
                "Missing pieces not named, or «Надел» repeated: " + result.message());
        helper.assertTrue(half.equipItem("armor", "auto").message().startsWith("Уже надето:"), "A second order must say the set is on");
        helper.assertTrue(!companion(helper).equipItem("armor", "auto").success(), "No armor at all must fail");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void localEquipmentPhrasesAndModelSlots(GameTestHelper helper) {
        helper.assertTrue("companion equip sword mainhand".equals(CompanionEquipmentCommands.parse("Хорошо, возьми меч в руки", "Олег")), "Screenshot phrase not handled locally");
        helper.assertTrue("companion equip helmet head".equals(CompanionEquipmentCommands.parse("Надень шлем", "Олег")), "Helmet phrase failed");
        helper.assertTrue("companion equip minecraft:diamond_sword mainhand".equals(CompanionEquipmentCommands.parse("Возьми алмазный меч", "Олег")), "Specific material was ignored");
        helper.assertTrue("companion unequip mainhand".equals(CompanionEquipmentCommands.parse("Убери меч", "Олег")), "Unequip phrase failed");
        helper.assertTrue(CompanionEquipmentCommands.parse("Сможешь использовать этот меч?", "Олег") == null, "Question must not equip an item");
        helper.assertTrue(CompanionEquipmentCommands.parse("Не используй меч", "Олег") == null, "Negation incorrectly equips weapon");
        helper.assertTrue(CompanionEquipmentCommands.parse("Возьми меч и защищай меня", "Олег") == null, "Compound command was partially swallowed");
        var actions = CompanionPlanCodec.parsePlan(JsonParser.parseString("[{\"action\":\"equip_item\",\"item\":\"minecraft:shield\",\"slot\":\"offhand\"}]"));
        helper.assertTrue("offhand".equals(actions.getFirst().slot()), "Offhand plan lost slot");
        boolean rejected = false;
        try { CompanionPlanCodec.parsePlan(JsonParser.parseString("[{\"action\":\"equip_item\",\"item\":\"minecraft:shield\",\"slot\":\"unknown\"}]")); }
        catch (IllegalStateException expected) { rejected = true; }
        helper.assertTrue(rejected, "Unknown slot accepted");
        helper.succeed();
    }

    /** A chest, a second step or a second thing in the phrase is a plan of the model's; the bare order for one thing stays instant. */
    @GameTest(template = "empty")
    public static void aToolOrderWithAChestOrASecondStepGoesToTheModel(GameTestHelper helper) {
        java.util.function.UnaryOperator<String> route = phrase -> dev.aicompanion.client.CompanionLocalCommands.route(phrase, "Олег");
        StringBuilder wrong = new StringBuilder();
        for (String phrase : new String[] {"Возьми кирку из сундука", "достань меч из сундука", "возьми щит из бочки", "убери меч в сундук", "Убери топор в сундук",
                "возьми топор, сруби дерево", "Возьми топор сруби дерево", "возьми лопату, накопай песка", "Возьми кирку, накопай железа",
                "Возьми кирку, добудь камень", "Олег, возьми меч, убей зомби", "убери меч, возьми кирку", "возьми меч, надень шлем", "возьми меч, щит",
                "надень броню из сундука", "надень броню, иди домой", "надень броню, возьми меч", "убери факел из рук в сундук",
                "в бочке лежит броня, надень её", "возьми еду, надень броню", "скрафти броню, надень её", "надень весь сет, сруби дерево",
                "надень броню, выпей зелье", "я забыл надеть броню", "Олег, какую броню лучше надеть", "всё, надевай элитры"})
            if (route.apply(phrase) != null) wrong.append(phrase).append(" -> ").append(route.apply(phrase)).append("; ");
        helper.assertTrue(wrong.isEmpty(), "Not the model's: " + wrong);
        String[][] local = {{"возьми железную кирку", "companion equip minecraft:iron_pickaxe mainhand"}, {"возьми кирку из железа", "companion equip minecraft:iron_pickaxe mainhand"},
                {"Олег, возьми-ка свой каменный топор, пожалуйста!", "companion equip minecraft:stone_axe mainhand"}, {"возьми меч, крипер!", "companion equip sword mainhand"}, {"возьми меч, там зомби", "companion equip sword mainhand"},
                {"ну давай, Олег, достань меч из сумки", "companion equip sword mainhand"}, {"возьми щит в левую руку", "companion equip shield offhand"},
                {"возьми топор в левую руку", "companion equip axe offhand"}, {"убери меч в инвентарь", "companion unequip mainhand"},
                {"убери всё из рук", "companion unequip mainhand"}, {"сними с себя шлем", "companion unequip head"}, {"надень всё, что у тебя есть", "companion equip armor auto"},
                {"надень лучшую броню, Олег", "companion equip armor auto"}, {"Олег, возьми ты меч", "companion equip sword mainhand"}};
        for (String[] row : local) if (!row[1].equals(route.apply(row[0]))) wrong.append(row[0]).append(" -> ").append(route.apply(row[0])).append("; ");
        // The whole set is no step of the model's, it would put on one piece (#271): any talk around the order leaves it here.
        for (String phrase : new String[] {"держи сетик, надень его", "я тебе дал броню, надень её", "надень полный сет", "надень весь сет сразу", "Олег, надень ты броню",
                "надо надеть броню", "надень всё, что я дал", "надень броню, а то умрёшь", "возьми вот эту броню, я тебе скрафтил, надень её", "там варден впереди, надевай доспехи"})
            if (!"companion equip armor auto".equals(route.apply(phrase))) wrong.append(phrase).append(" -> ").append(route.apply(phrase)).append("; ");
        helper.assertTrue(wrong.isEmpty(), "Not done at once: " + wrong);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void temporaryOpenRouterFailuresRetryWithoutReexecution(GameTestHelper helper) {
        AtomicInteger attempts = new AtomicInteger();
        ArrayList<Duration> delays = new ArrayList<>();
        int response = OpenRouterRetry.execute(() -> CompletableFuture.completedFuture(attempts.incrementAndGet() < 3 ? 429 : 200),
                value -> value, value -> "", delay -> { delays.add(delay); return CompletableFuture.completedFuture(null); }).join();
        helper.assertTrue(response == 200 && attempts.get() == 3 && delays.equals(java.util.List.of(Duration.ofSeconds(1), Duration.ofSeconds(2))), "429 retry policy failed");
        attempts.set(0);
        response = OpenRouterRetry.execute(() -> { attempts.incrementAndGet(); return CompletableFuture.completedFuture(401); },
                value -> value, value -> "", delay -> CompletableFuture.completedFuture(null)).join();
        helper.assertTrue(response == 401 && attempts.get() == 1, "Invalid credentials must not retry");
        attempts.set(0);
        response = OpenRouterRetry.execute(() -> attempts.incrementAndGet() == 1 ? CompletableFuture.<Integer>failedFuture(new IOException("offline"))
                        : CompletableFuture.completedFuture(200), value -> value, value -> "", delay -> CompletableFuture.completedFuture(null)).join();
        helper.assertTrue(response == 200 && attempts.get() == 2, "Network failures must retry");
        helper.assertTrue(OpenRouterRetry.retryDelay("9", 0).equals(Duration.ofSeconds(9)), "Retry-After ignored");
        attempts.set(0);
        response = OpenRouterRetry.execute(() -> { attempts.incrementAndGet(); return CompletableFuture.completedFuture(429); },
                value -> value, value -> "", delay -> CompletableFuture.completedFuture(null)).join();
        helper.assertTrue(response == 429 && attempts.get() == 3, "Retries must stop after three total attempts");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 150)
    public static void realMiningSelectsAxeAndConsumesDurability(GameTestHelper helper) {
        CompanionEntity companion = companion(helper);
        var owner = helper.makeMockServerPlayerInLevel();
        owner.setPos(companion.position());
        companion.setOwnerId(owner.getUUID());
        companion.setItem(0, new ItemStack(Items.WOODEN_AXE));
        helper.setBlock(new BlockPos(3, 1, 2), Blocks.OAK_LOG);
        companion.setNoAi(false);
        companion.startGatheringLogs(1);
        helper.succeedWhen(() -> {
            helper.assertTrue(!companion.isGatheringTask(), "Mining still active");
            helper.assertTrue(helper.getBlockState(new BlockPos(3, 1, 2)).isAir(), "Log not mined");
            helper.assertTrue(count(companion, Items.OAK_LOG) == 1 && companion.getMainHandItem().is(Items.WOODEN_AXE), "Axe not used or log missing");
            helper.assertTrue(companion.getMainHandItem().getDamageValue() == 1, "Mining did not use axe durability");
        });
    }

    /** A sword in hand is not in the bag, so the bag's pickaxes must not look like the only weapons (a diamond pickaxe outscored a stone sword). */
    @GameTest(template = "empty", timeoutTicks = 60)
    public static void keepsHisSwordWhenOnlyPickaxesAreInTheBag(GameTestHelper helper) {
        keepsWeaponInFight(helper, Items.STONE_SWORD, Items.DIAMOND_PICKAXE);
    }

    @GameTest(template = "empty", timeoutTicks = 60)
    public static void keepsAWoodenSwordWhenOnlyPickaxesAreInTheBag(GameTestHelper helper) {
        keepsWeaponInFight(helper, Items.WOODEN_SWORD, Items.DIAMOND_PICKAXE);
    }

    @GameTest(template = "empty", timeoutTicks = 60)
    public static void takesTheBestPickaxeInAFightWhenHeHasNoSwordOrAxe(GameTestHelper helper) {
        CompanionEntity companion = fighter(helper);
        companion.setItem(0, new ItemStack(Items.STONE_PICKAXE));
        companion.setItem(1, new ItemStack(Items.IRON_PICKAXE));
        startFight(helper, companion);
        helper.runAfterDelay(25, () -> {
            helper.assertTrue(companion.getMainHandItem().is(Items.IRON_PICKAXE), "Without a sword or axe he should take the iron pickaxe, but holds " + companion.getMainHandItem());
            helper.succeed();
        });
    }

    private static void keepsWeaponInFight(GameTestHelper helper, Item weapon, Item bagPickaxe) {
        CompanionEntity companion = fighter(helper);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(weapon));
        companion.setItem(0, new ItemStack(bagPickaxe));
        startFight(helper, companion);
        helper.onEachTick(() -> helper.assertTrue(companion.getMainHandItem().is(weapon),
                "He swapped his " + weapon + " for " + companion.getMainHandItem() + " in a fight with " + bagPickaxe + " in the bag"));
        helper.runAfterDelay(25, helper::succeed);
    }

    private static CompanionEntity fighter(GameTestHelper helper) {
        CompanionEntity companion = companion(helper);
        companion.setNoAi(false);
        return companion;
    }

    /** A helmet: the test world is in daylight, and a burning zombie is no evidence of a fight. */
    private static void startFight(GameTestHelper helper, CompanionEntity companion) {
        var zombie = helper.spawn(EntityType.ZOMBIE, 4, 1, 2);
        zombie.setNoAi(true);
        zombie.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET));
        companion.setTarget(zombie);
    }

    private static CompanionEntity companion(GameTestHelper helper) {
        for (int x = 0; x < 8; x++) for (int z = 0; z < 8; z++) helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
        CompanionEntity result = helper.spawn(AICompanionMod.COMPANION.get(), 2, 1, 2);
        result.setNoAi(true);
        result.setOwnerId(UUID.randomUUID());
        return result;
    }

    private static int count(CompanionEntity companion, Item item) {
        int count = 0;
        for (int slot = 0; slot < 27; slot++) if (companion.getItem(slot).is(item)) count += companion.getItem(slot).getCount();
        return count;
    }
}
