package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionBuildSummary.Who;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.Set;

/** The boards, the catalogue and the ghosts of the buildings do no more work than what they show asks for. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionBuildCostTests {
    /** The client asks for the boards every eleventh tick (CompanionBuildSites.tick). */
    private static final int READ = 11;
    private static final BlockPos CORNER = new BlockPos(18, 1, 14);

    private record Setup(CompanionEntity companion, ServerPlayer player) { }

    private static Setup setup(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        CompanionEntity companion = h.spawn(AICompanionMod.COMPANION.get(), 12, 1, 12);
        var player = h.makeMockServerPlayerInLevel();
        player.teleportTo(companion.getX(), companion.getY(), companion.getZ());
        companion.setOwnerId(player.getUUID());
        player.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        CompanionEvents.getOwnedCompanion(player);
        companion.setSearchRadius(16);
        return new Setup(companion, player);
    }

    /** The feathers stand for all that comes and goes while he works; the glass makes the panes that were the player's to bring. */
    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void aBoardPlansItsMaterialsOnceASecondAndIsNoLongerBehind(GameTestHelper h) {
        Setup s = setup(h);
        var plans = s.companion.work.buildPlans;
        var site = new CompanionBuildPlacement.Site("компактный дом", h.absolutePos(CORNER), 0);
        plans.confirm(site);
        // With the switch on he would bring the panes of sand himself: here the glass in his bag is what changes the answer.
        CompanionBuildPlans.makeGlass(s.companion, false);
        int[] tick = {0};
        h.onEachTick(() -> {
            int now = tick[0]++;
            s.companion.setItem(5, new ItemStack(Items.FEATHER, 1 + now % 60));
            if (now == 100) s.companion.setItem(6, new ItemStack(Items.GLASS, 6));
            if (now % READ != 0) return;
            var panes = CompanionBuildPlans.read(s.player, Set.of(site)).getFirst().rows().stream().filter(row -> row.item() == Items.GLASS_PANE).findFirst().orElseThrow();
            if (now < 100) h.assertTrue(panes.who() == Who.PLAYER, "Panes with no glass: " + panes);
            if (now >= 100 + CompanionBuildBrings.BOARD) h.assertTrue(panes.who() == Who.COMPANION, "The glass is not seen " + (now - 100) + " ticks later: " + panes);
            if (now < 20 * READ) return;
            int planned = plans.planned(site);
            h.assertTrue(planned <= 12, "Materials planned " + planned + " times for " + (now / READ + 1) + " reads of a board");
            h.succeed();
        });
    }

    @GameTest(template = "tall_tree")
    public static void nothingIsPlannedOrReadAgainWhileNothingChanges(GameTestHelper h) {
        Setup s = setup(h);
        var level = h.getLevel();
        var home = CompanionVillageBuildings.find("компактный дом");
        var read = CompanionTemplates.load(level, home, Rotation.NONE);
        h.assertTrue(CompanionTemplates.load(level, home, Rotation.NONE) == read, "The template was read again");
        h.assertTrue(CompanionTemplates.load(level, home, Rotation.CLOCKWISE_90).sizeX() == read.sizeZ(), "The turn was forgotten");
        h.assertTrue(CompanionCrafting.craftingFor(level, Items.CHEST) == CompanionCrafting.craftingFor(level, Items.CHEST), "The recipes were read again");
        var catalogue = s.companion.work.buildPlans.catalogue;
        var first = CompanionBuildPlacement.summary(s.player, home.name());
        h.assertTrue(CompanionBuildPlacement.summary(s.player, home.name()).equals(first) && catalogue.planned == 1, "Plans for two looks at one building: " + catalogue.planned);
        s.companion.setItem(0, new ItemStack(Items.GLASS, 6));
        var stocked = CompanionBuildPlacement.summary(s.player, home.name());
        h.assertTrue(stocked.rows().stream().anyMatch(row -> row.item() == Items.GLASS_PANE && row.who() == Who.COMPANION), "The glass in the bag is not seen: " + stocked);
        h.succeed();
    }

    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void aBigGhostIsBakedOnceASecondAndASmallOneAtEveryBlock(GameTestHelper h) {
        var level = h.getLevel();
        for (BlockPos pos : BlockPos.betweenClosed(h.absolutePos(new BlockPos(1, 1, 1)), h.absolutePos(new BlockPos(30, 17, 30)))) level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
        var chalet = CompanionBuildPlacement.preview(level, "альпийское шале", 0);
        var cottage = CompanionBuildPlacement.preview(level, "компактный дом", 0);
        BlockPos chaletAt = h.absolutePos(new BlockPos(1, 1, 1)), cottageAt = h.absolutePos(new BlockPos(24, 1, 24));
        var big = new CompanionGhostWatch(chalet, chaletAt);
        var small = new CompanionGhostWatch(cottage, cottageAt);
        h.assertTrue(big.toBake(level, Set.of(), true).size() == chalet.blocks().size() && small.toBake(level, Set.of(), true).size() == cottage.blocks().size(), "The first bake is not of the whole ghost");
        int[] tick = {0}, bakes = {0, 0}, left = {0, 0};
        h.onEachTick(() -> {
            int now = ++tick[0];
            if (now % 5 == 0 && now <= 200) {
                var block = chalet.blocks().get(now / 5 - 1);
                level.setBlock(chaletAt.offset(block.rel()), block.state(), 2);
                block = cottage.blocks().get(now / 5 - 1);
                level.setBlock(cottageAt.offset(block.rel()), block.state(), 2);
            }
            var baked = big.toBake(level, Set.of(), false);
            if (baked != null) { bakes[0]++; left[0] = baked.size(); }
            baked = small.toBake(level, Set.of(), false);
            if (baked != null) { bakes[1]++; left[1] = baked.size(); }
            if (now < 221) return;
            h.assertTrue(bakes[1] == 40 && left[1] == cottage.blocks().size() - 40, "Bakes of the small ghost for 40 blocks: " + bakes[1] + ", left " + left[1]);
            h.assertTrue(bakes[0] <= 11 && left[0] == chalet.blocks().size() - 40, "Bakes of the big ghost for 40 blocks: " + bakes[0] + ", left " + left[0]);
            h.succeed();
        });
    }
}
