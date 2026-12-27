package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * His own fighting kit (owner 02.12, 03.12): a shield of his is kept in his left hand as a player keeps one, until he is told to take
 * it off; a sword and a shield are deeds of his own, iron spent on the pickaxe first, then the shield, then an iron sword.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionOwnShieldTests {
    private CompanionOwnShieldTests() { }

    /** A shield lying in his bag goes into his empty left hand by itself. */
    @GameTest(template = "tall_tree", timeoutTicks = 100)
    public static void hisShieldInTheBagGoesIntoHisLeftHand(GameTestHelper h) {
        CompanionEntity c = CompanionShieldGuardTests.setup(h, false, false);
        c.setItem(0, new ItemStack(Items.SHIELD));
        h.succeedWhen(() -> h.assertTrue(c.getOffhandItem().is(Items.SHIELD) && count(c, Items.SHIELD) == 1,
                "Left hand " + c.getOffhandItem() + ", bag " + c.getStoredItemsSummary()));
    }

    /**
     * The switch «Свой щит в левой руке» off: the shield in his bag stays there, and with spare iron he makes none. Without the check of
     * the switch it is in his hand within a second and the shield is his next deed.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 100)
    public static void switchedOffHeNeitherWearsNorMakesHisShield(GameTestHelper h) {
        CompanionEntity c = CompanionShieldGuardTests.setup(h, false, false);
        c.setOwnShield(false);
        c.autonomy().setEnabled(true);
        c.setItem(0, new ItemStack(Items.OAK_LOG, 16));
        c.setItem(1, new ItemStack(Items.IRON_PICKAXE));
        c.setItem(3, new ItemStack(Items.STONE_SWORD));
        c.setItem(4, new ItemStack(Items.IRON_INGOT, 2));
        expect(h, c, null, "switched off: no shield made");
        c.setItem(5, new ItemStack(Items.SHIELD));
        h.runAfterDelay(60, () -> {
            h.assertTrue(c.getOffhandItem().isEmpty() && count(c, Items.SHIELD) == 1, "Wore the shield with the switch off: " + c.getOffhandItem());
            h.succeed();
        });
    }

    /** «Сними щит»: it stays in the bag, after a reload too, until he is told to take it again. */
    @GameTest(template = "tall_tree", timeoutTicks = 200)
    public static void toldToTakeItOffHeKeepsItInTheBag(GameTestHelper h) {
        CompanionEntity c = CompanionShieldGuardTests.setup(h, true, false);
        var owner = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
        h.assertTrue(CompanionEvents.executeAction(owner, "unequip_item", "", 1, "offhand").success(), "Unequip refused");
        h.runAfterDelay(60, () -> {
            h.assertTrue(c.getOffhandItem().isEmpty() && count(c, Items.SHIELD) == 1, "Put the shield back: " + c.getOffhandItem());
            CompoundTag saved = new CompoundTag();
            c.addAdditionalSaveData(saved);
            CompanionEntity reloaded = AICompanionMod.COMPANION.get().create(h.getLevel());
            reloaded.readAdditionalSaveData(saved);
            h.assertTrue(reloaded.ownShieldOff(), "The refusal was lost on reload");
            h.assertTrue(CompanionEvents.executeAction(owner, "equip_item", "shield", 1, "offhand").success(), "Equip refused");
            h.assertTrue(c.getOffhandItem().is(Items.SHIELD) && !c.ownShieldOff(), "Told to take it, he still keeps it off");
            h.succeed();
        });
    }

    /** «Сними щит», and he dies: back with the player, he leaves a shield in the bag as he was told. */
    @GameTest(template = "tall_tree", timeoutTicks = 1000)
    public static void toldToTakeItOffHeKeepsItInTheBagAfterHisDeathToo(GameTestHelper h) {
        CompanionEntity[] c = {CompanionShieldGuardTests.setup(h, true, false)};
        var owner = h.getLevel().getServer().getPlayerList().getPlayer(c[0].getOwnerId());
        h.assertTrue(CompanionEvents.executeAction(owner, "unequip_item", "", 1, "offhand").success(), "Unequip refused");
        c[0].clearContent();
        c[0].kill();
        h.startSequence().thenWaitUntil(() -> {
            c[0] = CompanionEvents.getOwnedCompanion(owner);
            h.assertTrue(c[0] != null && c[0].isAlive(), "Not back yet");
        }).thenExecute(() -> c[0].setItem(0, new ItemStack(Items.SHIELD)))
                .thenExecuteAfter(60, () -> h.assertTrue(c[0].getOffhandItem().isEmpty() && count(c[0], Items.SHIELD) == 1, "Put the shield on again: " + c[0].getOffhandItem()))
                .thenSucceed();
    }

    /** «Дай мне щит» with his shield in his left hand: the shield is tossed to the player, not «у меня нет». */
    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void askedForTheShieldHeGivesTheOneInHisLeftHand(GameTestHelper h) {
        CompanionEntity c = CompanionShieldGuardTests.setup(h, true, false);
        var owner = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
        h.assertTrue(c.startWork("give_items", "minecraft:shield", 1).success(), "Hand-over not accepted: " + c.getLastTaskResult());
        h.succeedWhen(() -> {
            h.assertTrue(!c.isGatheringTask() && c.didLastTaskSucceed(), c.getLastTaskResult());
            int thrown = h.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, owner.getBoundingBox().inflate(6)).stream()
                    .filter(e -> e.getItem().is(Items.SHIELD)).mapToInt(e -> e.getItem().getCount()).sum();
            h.assertTrue(count(c, Items.SHIELD) == 0 && thrown + owner.getInventory().countItem(Items.SHIELD) == 1, "Shield not given: " + c.getLastTaskResult());
        });
    }

    /** «Убери щит в сундук» with his shield in his left hand: it goes into the chest and he does not take another one into the hand. */
    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void toldToPutTheShieldInAChestHeTakesItFromHisHand(GameTestHelper h) {
        CompanionEntity c = CompanionShieldGuardTests.setup(h, true, false);
        net.minecraft.core.BlockPos at = new net.minecraft.core.BlockPos(19, 1, 16);
        h.setBlock(at, net.minecraft.world.level.block.Blocks.CHEST);
        var chest = (net.minecraft.world.Container) h.getBlockEntity(at);
        h.assertTrue(c.startWork("store_items", "minecraft:shield", 1).success(), "Store not accepted: " + c.getLastTaskResult());
        h.succeedWhen(() -> {
            h.assertTrue(!c.isGatheringTask() && c.didLastTaskSucceed(), c.getLastTaskResult());
            h.assertTrue(chest.countItem(Items.SHIELD) == 1 && count(c, Items.SHIELD) == 0 && c.ownShieldOff(),
                    "Chest " + chest.countItem(Items.SHIELD) + ", his " + count(c, Items.SHIELD) + ": " + c.getLastTaskResult());
        });
    }

    /** The next deed of his own, by what he carries: a stone sword, then a shield after the iron pickaxe, then an iron sword. */
    @GameTest(template = "tall_tree")
    public static void ironGoesToThePickaxeThenTheShieldThenTheSword(GameTestHelper h) {
        CompanionEntity c = CompanionShieldGuardTests.setup(h, false, false);
        c.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        c.autonomy().setEnabled(true);
        c.setItem(0, new ItemStack(Items.OAK_LOG, 16));
        c.setItem(1, new ItemStack(Items.IRON_PICKAXE));
        c.setItem(2, new ItemStack(Items.COBBLESTONE, 2));
        expect(h, c, "сделать меч", "no blade: a stone sword");
        c.setItem(3, new ItemStack(Items.STONE_SWORD));
        c.setItem(4, new ItemStack(Items.IRON_INGOT, 1));
        expect(h, c, null, "the last ingot is kept");
        c.setItem(4, new ItemStack(Items.IRON_INGOT, 2));
        expect(h, c, "сделать щит", "a spare ingot: the shield");
        c.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.SHIELD));
        var owner = h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
        CompanionEvents.executeAction(owner, "unequip_item", "", 1, "offhand");
        // The shield he took off is gone (given away, broken): he does not make another one he would not wear.
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(Items.SHIELD)) c.setItem(slot, ItemStack.EMPTY);
        expect(h, c, null, "told to take his shield off: no new shield");
        c.setItem(1, new ItemStack(Items.STONE_PICKAXE));
        expect(h, c, null, "no iron pickaxe yet: the ingots wait for it");
        c.setItem(1, new ItemStack(Items.IRON_PICKAXE));
        c.setItem(5, new ItemStack(Items.SHIELD));
        expect(h, c, null, "two ingots with a shield: an iron sword would take the last one");
        c.setItem(4, new ItemStack(Items.IRON_INGOT, 3));
        expect(h, c, "сделать меч", "three ingots with the shield: an iron sword");
        c.setItem(3, new ItemStack(Items.IRON_SWORD));
        expect(h, c, null, "the iron sword is there");
        h.succeed();
    }

    /** Asked to find something to do, with spare iron and planks: he makes his own shield and it ends up in his left hand. */
    @GameTest(template = "tall_tree", timeoutTicks = 1200)
    public static void withSpareIronHeMakesHisShieldAndWearsIt(GameTestHelper h) {
        CompanionEntity c = CompanionShieldGuardTests.setup(h, false, false);
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_SWORD));
        c.setItem(0, new ItemStack(Items.OAK_LOG, 16));
        c.setItem(1, new ItemStack(Items.IRON_PICKAXE));
        c.setItem(2, new ItemStack(Items.IRON_INGOT, 2));
        c.setItem(3, new ItemStack(Items.CRAFTING_TABLE));
        c.autonomy().setEnabled(true);
        h.succeedWhen(() -> h.assertTrue(c.getOffhandItem().is(Items.SHIELD) && count(c, Items.IRON_INGOT) == 1,
                "Left hand " + c.getOffhandItem() + ", bag " + c.getStoredItemsSummary() + ", " + c.getLastTaskResult()));
    }

    private static void expect(GameTestHelper h, CompanionEntity c, String deed, String why) {
        String preview = c.autonomy().taskPreview();
        boolean ok = deed == null ? !preview.contains("сделать меч") && !preview.contains("сделать щит") : preview.contains("Далее: " + deed);
        h.assertTrue(ok, why + " — " + preview + ", bag " + c.getStoredItemsSummary());
    }

    private static int count(CompanionEntity c, Item item) {
        int n = c.getOffhandItem().is(item) ? c.getOffhandItem().getCount() : 0;
        if (c.getMainHandItem().is(item)) n += c.getMainHandItem().getCount();
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(item)) n += c.getItem(slot).getCount();
        return n;
    }
}
