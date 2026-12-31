package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionAgenda;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.function.Consumer;

/** In game 31.12 the dragon goal took him to the blazes with no shield: he burned twice. One is made before the way there, and no goal stops for it. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionNetherShieldTests {
    private static final String BATCH = "shield_for_the_nether", WORDS = "Перед Незером сделаю щит";

    private CompanionNetherShieldTests() { }

    /** An ingot in the bag, the wood on a tree: he fells it, makes the shield, wears it and waits to be led. */
    @GameTest(template = "tall_tree", batch = BATCH, timeoutTicks = 2400)
    public static void aShieldIsMadeBeforeTheNether(GameTestHelper h) {
        run(h, s -> {
            for (int y = 1; y <= 5; y++) h.setBlock(new BlockPos(20, y, 16), Blocks.OAK_LOG);
            s.c().setItem(9, new ItemStack(Items.IRON_INGOT, 1));
        }, true, 1);
    }

    /** No wood anywhere: tried once, and he goes on without it. */
    @GameTest(template = "tall_tree", batch = BATCH, timeoutTicks = 2400)
    public static void withNoWoodTheGoalGoesOnWithoutAShield(GameTestHelper h) {
        run(h, s -> s.c().setItem(9, new ItemStack(Items.IRON_INGOT, 1)), false, 1);
    }

    @GameTest(template = "tall_tree", batch = BATCH, timeoutTicks = 2400)
    public static void withNoIronTheGoalGoesOnWithoutAShield(GameTestHelper h) {
        run(h, s -> s.c().setItem(9, new ItemStack(Items.OAK_PLANKS, 12)), false, 0);
    }

    @GameTest(template = "tall_tree", batch = BATCH, timeoutTicks = 2400)
    public static void withTheSwitchOffNoShieldIsMade(GameTestHelper h) {
        run(h, s -> { makings(s); s.c().setOwnShield(false); }, false, 0);
    }

    /** «Сними щит» was said, and that shield is gone: he makes no other. */
    @GameTest(template = "tall_tree", batch = BATCH, timeoutTicks = 2400)
    public static void toldToTakeItOffHeMakesNone(GameTestHelper h) {
        run(h, s -> {
            s.c().setItemSlot(net.minecraft.world.entity.EquipmentSlot.OFFHAND, new ItemStack(Items.SHIELD));
            dev.aicompanion.entity.CompanionEvents.executeAction(s.p(), "unequip_item", "", 1, "offhand");
            h.assertTrue(s.c().ownShieldOff(), "«Сними щит» was not taken: " + s.c().getLastTaskResult());
            for (int i = 0; i < s.c().getContainerSize(); i++) if (s.c().getItem(i).is(Items.SHIELD)) s.c().setItem(i, ItemStack.EMPTY);
            makings(s);
        }, false, 0);
    }

    private static void makings(CompanionDragonGoalTests.Scene s) {
        s.c().setItem(9, new ItemStack(Items.IRON_INGOT, 1)); s.c().setItem(10, new ItemStack(Items.OAK_PLANKS, 12));
    }

    /** The kit and a lit portal; ten seconds of waiting to be led after it, saved and read back in the middle, bring no second try. */
    private static void run(GameTestHelper h, Consumer<CompanionDragonGoalTests.Scene> before, boolean worn, int tries) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        h.setBlock(new BlockPos(15, 1, 14), Blocks.CRAFTING_TABLE);
        var s = CompanionDragonGoalTests.in(h, h.getLevel(), h.absolutePos(new BlockPos(9, 0, 5)));
        s.kit();
        CompanionPortalBuildTests.litPortal(h, 2, 1, 2);
        before.accept(s);
        long[] n = {0, -1, 0};
        h.onEachTick(() -> {
            // The hand is still at the shield he took off.
            if (h.getTick() == 40) s.start();
            if (h.getTick() <= 40) return;
            h.assertTrue(s.goal().state() != CompanionAgenda.State.BLOCKED, "The goal stopped: " + s.told());
            if (s.c().autonomyLine().startsWith(WORDS) && s.c().autonomyLineSerial() != n[1]) { n[0]++; n[1] = s.c().autonomyLineSerial(); }
            if (!s.state().equals("TOGETHER")) return;
            if (++n[2] == 100) { s.reload(); s.order("stop"); s.order("goal_resume"); }
        });
        h.succeedWhen(() -> {
            h.assertTrue(h.getTick() > 40, "Not begun");
            h.assertTrue(n[2] >= 300, "Waiting " + n[2] + ": " + s.told());
            h.assertTrue(n[0] == tries, "Tried " + n[0] + " times: " + s.told());
            h.assertTrue(s.c().getOffhandItem().is(Items.SHIELD) == worn, "In the left hand: " + s.c().getOffhandItem() + ", " + s.told());
            CompanionPortalBuildTests.putOut(h);
        });
    }
}
