package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionLocalAnswers;
import dev.aicompanion.entity.CompanionBuildPlacement;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.entity.CompanionFoundation;
import dev.aicompanion.entity.CompanionFoundation.Material;
import dev.aicompanion.entity.CompanionFoundation.Plan;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionFoundationTests {
    private static final BlockPos BASE = new BlockPos(16, 2, 14);
    private static final BlockPos HOLE = BASE.offset(2, 0, 1);
    private static final String HOUSE = "компактный дом";

    @GameTest(template = "tall_tree", timeoutTicks = 2000, batch = "foundation_cobblestone")
    public static void fillsAHoleCutsATreeAndSpendsRealCobblestone(GameTestHelper h) {
        var setup = setup(h);
        h.setBlock(HOLE.below(), Blocks.AIR);
        h.setBlock(HOLE, Blocks.AIR);
        var trunk = BASE.offset(1, 1, 1);
        h.setBlock(trunk, Blocks.OAK_LOG);
        h.setBlock(trunk.above(), Blocks.OAK_LOG);
        h.setBlock(trunk.above(2), Blocks.OAK_LEAVES);
        h.setBlock(BASE.offset(3, 1, 2), Blocks.DIRT);
        setup.companion().setItem(0, new ItemStack(Items.COBBLESTONE, 13));
        setup.companion().setItem(1, new ItemStack(Items.IRON_AXE));
        setup.companion().setItem(2, new ItemStack(Items.IRON_SHOVEL));
        var plan = new Plan(h.absolutePos(BASE), 4, 3, Material.COBBLESTONE);
        h.assertTrue(CompanionFoundation.estimate(h.getLevel(), plan) == 13, "The fill underneath was not counted");
        var order = CompanionBuildPlacement.startFoundation(setup.player(), plan, null);
        h.assertTrue(order.workId() != 0, "Foundation was refused: " + order.refusal());
        h.succeedWhen(() -> {
            var result = CompanionBuildPlacement.foundationResult(setup.player(), order.workId());
            h.assertTrue(result != null && result.success(), result == null ? setup.companion().getLastTaskResult() : result.message());
            for (int x = 0; x < 4; x++) for (int z = 0; z < 3; z++)
                h.assertBlockPresent(Blocks.COBBLESTONE, BASE.offset(x, 0, z));
            h.assertBlockPresent(Blocks.COBBLESTONE, HOLE.below());
            h.assertBlockPresent(Blocks.AIR, trunk);
            h.assertBlockPresent(Blocks.AIR, trunk.above());
            h.assertBlockPresent(Blocks.AIR, trunk.above(2));
            h.assertBlockPresent(Blocks.AIR, BASE.offset(3, 1, 2));
            h.assertTrue(!setup.companion().getStoredItemsForAi().contains("minecraft:cobblestone"), "Filled without paying for blocks");
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 2400, batch = "foundation_house")
    public static void offersTheTurnedHouseFootprintAndAcceptsTheFinishedDirtSurface(GameTestHelper h) {
        var setup = setup(h);
        h.setBlock(BASE.offset(1, 1, 1), Blocks.SHORT_GRASS);
        var corner = h.absolutePos(BASE);
        var preview = CompanionBuildPlacement.preview(h.getLevel(), HOUSE, 1);
        h.assertTrue(preview != null, "No house preview");
        BlockPos hole = BASE.offset(firstInteriorFloor(preview));
        h.setBlock(hole, Blocks.AIR);
        h.setBlock(hole.below(), Blocks.AIR);
        setup.companion().setItem(0, new ItemStack(Items.DIRT, 32));
        var refused = CompanionBuildPlacement.settle(setup.player(), HOUSE, 1, corner);
        var proposal = refused.foundation();
        h.assertTrue(proposal != null, "No foundation proposed: " + refused.why());
        h.assertTrue(proposal.plan().width() == preview.sizeX() && proposal.plan().depth() == preview.sizeZ(), "Wrong rotated footprint");
        h.assertTrue(proposal.house().rotation() == 1 && proposal.house().corner().equals(proposal.plan().corner().above()), "House moved away from its foundation");
        h.assertBlockPresent(Blocks.AIR, hole);
        h.assertTrue(!setup.companion().hasActiveWorkOrder(), "Suggestion started work before confirmation");
        var order = CompanionBuildPlacement.startFoundation(setup.player(), proposal.plan(), proposal.house());
        h.assertTrue(order.workId() != 0, "Suggested foundation refused: " + order.refusal());
        h.succeedWhen(() -> {
            var result = CompanionBuildPlacement.foundationResult(setup.player(), order.workId());
            h.assertTrue(result != null && result.success(), result == null ? setup.companion().getLastTaskResult() : result.message());
            h.assertBlockPresent(Blocks.DIRT, hole);
            var saved = new CompoundTag();
            setup.companion().addAdditionalSaveData(saved);
            h.assertTrue(saved.contains("Foundations"), "The finished surface is lost on save");
            var house = proposal.house();
            var placed = CompanionBuildPlacement.settle(setup.player(), house.name(), house.rotation(), house.corner());
            h.assertTrue(placed.why() == null, "House refused its finished foundation: " + placed.why());
        });
    }

    @GameTest(template = "tall_tree", batch = "foundation_refusals")
    public static void respectsTheSwitchAndProtectsChests(GameTestHelper h) {
        var setup = setup(h);
        h.setBlock(HOLE, Blocks.AIR);
        var plan = new Plan(h.absolutePos(BASE), 3, 3, Material.DIRT);
        CompanionBuildPlacement.setFoundationEnabled(setup.companion(), false);
        var disabled = CompanionBuildPlacement.startFoundation(setup.player(), plan, null);
        h.assertTrue(disabled.refusal() != null && disabled.refusal().contains("выключены"), "Disabled foundation was accepted");
        var preview = CompanionBuildPlacement.preview(h.getLevel(), HOUSE, 1);
        h.setBlock(BASE.offset(firstInteriorFloor(preview)), Blocks.AIR);
        var invalidHouse = CompanionBuildPlacement.settle(setup.player(), HOUSE, 1, h.absolutePos(BASE));
        h.assertTrue(invalidHouse.why() != null && invalidHouse.foundation() == null, "Disabled foundation was offered");
        String all = "companion abilities 1000";
        var abilities = CompanionLocalAnswers.answer(all, "умения", "foundation-on", true, true, true, true, true, true, true, true, true, true);
        var without = CompanionLocalAnswers.answer(all, "умения", "foundation-off", true, true, true, true, true, true, true, true, true, false);
        h.assertTrue(abilities.contains("кладу фундаменты") && !without.contains("кладу фундаменты") && without.contains("строю дом"), "Wrong abilities with foundations disabled");
        CompanionBuildPlacement.setFoundationEnabled(setup.companion(), true);
        h.setBlock(HOLE.above(), Blocks.CHEST);
        var protectedSite = CompanionBuildPlacement.startFoundation(setup.player(), plan, null);
        h.assertTrue(protectedSite.refusal() != null && protectedSite.workId() == 0, "Chest was approved for removal");
        h.assertBlockPresent(Blocks.CHEST, HOLE.above());
        h.setBlock(HOLE.above(), Blocks.AIR);
        BlockPos raised = BASE.offset(1, 1, 1);
        var old = BlockSnapshot.create(h.getLevel().dimension(), h.getLevel(), h.absolutePos(raised));
        h.setBlock(raised, Blocks.DIRT);
        CompanionEvents.onBlockPlaced(new BlockEvent.EntityPlaceEvent(old, Blocks.AIR.defaultBlockState(), setup.player()));
        var protectedDirt = CompanionBuildPlacement.startFoundation(setup.player(), plan, null);
        h.assertTrue(protectedDirt.workId() == 0 && protectedDirt.refusal() != null, "Player-placed dirt was approved for removal");
        h.assertBlockPresent(Blocks.DIRT, raised);
        h.assertBlockPresent(Blocks.AIR, HOLE);
        h.assertTrue(!setup.companion().hasActiveWorkOrder(), "A refusal started work");
        h.succeed();
    }

    private static BlockPos firstInteriorFloor(CompanionBuildPlacement.Preview preview) {
        return preview.blocks().stream().map(CompanionBuildPlacement.Block::rel)
                .filter(pos -> pos.getY() == 0 && pos.getX() > 0 && pos.getX() + 1 < preview.sizeX()
                        && pos.getZ() > 0 && pos.getZ() + 1 < preview.sizeZ()).findFirst().orElseThrow();
    }

    private record Setup(CompanionEntity companion, ServerPlayer player) { }

    private static Setup setup(GameTestHelper h) {
        for (int x = 11; x <= 30; x++) for (int z = 9; z <= 30; z++) {
            h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
            h.setBlock(new BlockPos(x, 1, z), Blocks.DIRT);
            h.setBlock(new BlockPos(x, 2, z), Blocks.DIRT);
            for (int y = 3; y <= 13; y++) h.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        }
        var companion = h.spawn(AICompanionMod.COMPANION.get(), 14, 3, 16);
        var player = h.makeMockServerPlayerInLevel();
        player.teleportTo(companion.getX() - 2, companion.getY(), companion.getZ() - 3);
        companion.setOwnerId(player.getUUID());
        player.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        CompanionEvents.getOwnedCompanion(player);
        CompanionBuildPlacement.clientReady(player);
        return new Setup(companion, player);
    }
}
