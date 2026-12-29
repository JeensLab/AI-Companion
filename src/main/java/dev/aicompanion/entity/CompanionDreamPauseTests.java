package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.dream.DreamProject;
import dev.aicompanion.dream.DreamWorkshop;
import dev.aicompanion.dream.Dreams;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionDreamPauseTests {
    @GameTest(template = "tall_tree")
    public static void pauseAndStopLeaveTheProjectAndBagIntact(GameTestHelper h) {
        var level = h.getLevel();
        var oleg = h.spawn(AICompanionMod.COMPANION.get(), 16, 4, 16);
        var player = h.makeMockServerPlayerInLevel();
        var start = h.absolutePos(new BlockPos(18, 4, 16));
        player.teleportTo(start.getX(), start.getY(), start.getZ());
        oleg.setOwnerId(player.getUUID());
        player.getPersistentData().putUUID("aicompanion:canonical_companion", oleg.getUUID());
        oleg.setItem(0, new ItemStack(Items.OAK_LOG, 8));
        var base = h.absolutePos(new BlockPos(12, 4, 12));
        var project = DreamProject.LIBRARY;
        Dreams.configure(player, true, 45);
        DreamWorkshop.begin(player, project, base);
        level.setBlock(base, Blocks.CHEST.defaultBlockState(), 2);
        Dreams.configure(player, false);
        var shift = new CompanionDreamWork(oleg);
        h.assertTrue(!shift.start(level, player) && !DreamWorkshop.finish(player, project), "Dreams ran while disabled");
        Dreams.configure(player, true);
        h.assertTrue(Dreams.interval(player) == 900 && base.equals(DreamWorkshop.base(player, project)), "Lost interval or project");
        oleg.autonomy().setEnabled(true);
        var waiting = new CompanionDreamWork(oleg);
        waiting.supplied(CompanionActionResult.ok("Ready"));
        h.assertTrue(waiting.waitingAtSite(player), "An unrelated job could start inside the unfinished project");
        Dreams.configure(player, false);
        h.assertTrue(!waiting.waitingAtSite(player), "A disabled dream blocked ordinary work");
        Dreams.configure(player, true);
        oleg.autonomy().playerOrder("stop");
        h.assertTrue(!shift.start(level, player) && !shift.busy(), "A stopped companion began a shift");
        h.assertTrue(oleg.getItem(0).getCount() == 8 && level.getBlockState(base).is(Blocks.CHEST)
                && !Dreams.read(player).fulfilled(), "An interrupted project spent supplies or earned a gift");
        h.succeed();
    }
}
