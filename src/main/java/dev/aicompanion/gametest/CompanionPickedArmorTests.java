package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import static dev.aicompanion.gametest.DeathTestKit.settle;
import static dev.aicompanion.gametest.DeathTestKit.spawn;
import static dev.aicompanion.gametest.DeathTestKit.stack;
import static dev.aicompanion.gametest.DeathTestKit.yard;

/** What was on him when he died goes back on as he takes it up (ticket 294: it lay in the bag for seven minutes). */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionPickedArmorTests {
    private CompanionPickedArmorTests() { }

    private static final EquipmentSlot[] ARMOR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

    /** A full set, worn and enchanted: every piece is back on, the very stacks that fell. */
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void theSetHeDiedInGoesBackOn(GameTestHelper h) {
        CompanionEntity fallen = spawn(h);
        settle(fallen);
        BlockPos feet = yard(h, fallen, 6);
        var unbreaking = h.getLevel().registryAccess().registryOrThrow(Registries.ENCHANTMENT).getHolderOrThrow(Enchantments.UNBREAKING);
        ItemStack[] set = {new ItemStack(Items.DIAMOND_HELMET), new ItemStack(Items.IRON_CHESTPLATE), new ItemStack(Items.IRON_LEGGINGS), new ItemStack(Items.DIAMOND_BOOTS)};
        for (int i = 0; i < ARMOR.length; i++) {
            set[i].setDamageValue(30 + i);
            set[i].enchant(unbreaking, 2);
            fallen.setItemSlot(ARMOR[i], set[i].copy());
        }
        CompanionEntity c = fallenAndFound(h, fallen, feet);
        h.succeedWhen(() -> {
            for (int i = 0; i < ARMOR.length; i++) h.assertTrue(ItemStack.matches(c.getItemBySlot(ARMOR[i]), set[i]),
                    "Not back on: " + c.getEquipmentForAi() + "; bag " + c.getStoredItemsSummary());
        });
    }

    /**
     * A helmet he had taken off before he died stays in the bag, one that was never on him stays in the bag, and a better piece
     * he has on by then stays on.
     */
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void whatWasNotOnHimStaysInTheBag(GameTestHelper h) {
        CompanionEntity fallen = spawn(h);
        settle(fallen);
        BlockPos feet = yard(h, fallen, 6);
        fallen.setItem(0, new ItemStack(Items.IRON_HELMET)); // taken off before the death
        fallen.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.IRON_LEGGINGS));
        CompanionEntity c = fallenAndFound(h, fallen, feet);
        c.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.DIAMOND_LEGGINGS));
        stack(h, feet, new ItemStack(Items.DIAMOND_CHESTPLATE)); // found, never his
        h.runAfterDelay(60, () -> {
            for (var item : new net.minecraft.world.item.Item[]{Items.IRON_HELMET, Items.IRON_LEGGINGS, Items.DIAMOND_CHESTPLATE})
                h.assertTrue(c.hasAnyMatching(s -> s.is(item)), "Not in the bag: " + item + "; " + c.getStoredItemsSummary() + "; " + c.getEquipmentForAi());
            h.assertTrue(c.getItemBySlot(EquipmentSlot.HEAD).isEmpty() && c.getItemBySlot(EquipmentSlot.CHEST).isEmpty()
                    && c.getItemBySlot(EquipmentSlot.LEGS).is(Items.DIAMOND_LEGGINGS), "Put on: " + c.getEquipmentForAi());
            h.succeed();
        });
    }

    /** He dies, and another comes to where his things lie: they are put at its feet, as the walk back would bring it to them. */
    private static CompanionEntity fallenAndFound(GameTestHelper h, CompanionEntity fallen, BlockPos feet) {
        fallen.kill();
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), 16, 2, 16);
        c.setOwnerId(fallen.getOwnerId());
        c.moveTo(Vec3.atBottomCenterOf(feet));
        for (ItemEntity item : h.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(feet).inflate(8))) {
            item.setPos(c.position());
            item.setDeltaMovement(Vec3.ZERO);
        }
        return c;
    }
}
