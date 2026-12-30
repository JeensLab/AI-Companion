package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionPlanCodec;
import dev.aicompanion.dream.Dream;
import dev.aicompanion.dream.DreamProject;
import dev.aicompanion.dream.DreamWorkshop;
import dev.aicompanion.dream.Dreams;
import dev.aicompanion.entity.CompanionBuildPlacement;
import dev.aicompanion.entity.CompanionBuildPlans;
import dev.aicompanion.entity.CompanionEvents;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionDreamTests {
    private static boolean awarded(ServerPlayer player, String path) {
        var id = ResourceLocation.fromNamespaceAndPath(AICompanionMod.MOD_ID, "dreams/" + path);
        var holder = player.server.getAdvancements().get(id);
        if (holder == null) throw new AssertionError("Missing advancement " + id);
        return player.getAdvancements().getOrStartProgress(holder).isDone();
    }

    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void completingTheLibraryThroughTheConstructionBoardUpdatesItsOwner(GameTestHelper h) {
        var level = h.getLevel();
        var player = h.makeMockServerPlayerInLevel();
        var companion = dev.aicompanion.entity.CompanionEvents.getOwnedCompanion(player);
        if (companion == null) {
            companion = h.spawn(AICompanionMod.COMPANION.get(), 8, 2, 3);
            companion.setOwnerId(player.getUUID());
            player.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        }
        var at = h.absolutePos(new BlockPos(8, 2, 3));
        player.teleportTo(at.getX(), at.getY(), at.getZ());
        companion.moveTo(at.getX() + 2, at.getY(), at.getZ());
        // The mock recipient stands still. Keep the giver in range until his next gift check.
        companion.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED).setBaseValue(0);
        Dreams.configure(player, true);
        for (var pos : BlockPos.betweenClosed(1, 0, 1, 28, 14, 26)) {
            h.setBlock(pos, pos.getY() < 2 ? Blocks.DIRT : Blocks.AIR);
        }
        var corner = h.absolutePos(new BlockPos(5, 1, 7));
        var site = new CompanionBuildPlacement.Site("библиотека", corner, 0);
        var result = CompanionBuildPlacement.settle(player, site.name(), site.rotation(), site.corner());
        h.assertTrue(result.why() == null, "Refused library site: " + result.why());
        h.assertTrue(!Dreams.read(player).fulfilled(), "A ghost is not a completed library");
        var preview = CompanionBuildPlacement.preview(level, site.name(), site.rotation());
        for (var block : preview.blocks()) {
            var pos = corner.offset(block.rel());
            var before = net.neoforged.neoforge.common.util.BlockSnapshot.create(level.dimension(), level, pos);
            level.setBlock(pos, block.state(), 2);
            CompanionBuildPlans.onBlockPlaced(new net.neoforged.neoforge.event.level.BlockEvent.EntityPlaceEvent(
                    before, Blocks.AIR.defaultBlockState(), player));
        }
        var boards = CompanionBuildPlans.read(player, Set.of(site));
        h.assertTrue(boards.isEmpty() && Dreams.read(player).fulfilled(), "Finished library did not reach the journal");
        // Both halves of a door or bed are one construction step.
        long steps = preview.blocks().stream().map(CompanionBuildPlacement.Block::state)
                .filter(state -> !(state.getBlock() instanceof DoorBlock)
                        || state.getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER)
                .filter(state -> !(state.getBlock() instanceof BedBlock)
                        || state.getValue(BedBlock.PART) == BedPart.FOOT)
                .count();
        h.assertTrue(steps > 0 && Dreams.helpCount(player, Dream.LIBRARIAN) == steps, "Wrong number of player placements");
        h.assertTrue(!awarded(player, Dream.LIBRARIAN.id()), "The gift still needs to be delivered");
        companion.setItem(0, new ItemStack(Items.AMETHYST_SHARD));
        companion.setItem(1, new ItemStack(Items.BOOK));
        h.succeedWhen(() -> {
            var gift = Dreams.read(player).gift();
            if (gift != null && level.getEntity(gift) instanceof ItemEntity drop && drop.distanceToSqr(player) < 5)
                drop.playerTouch(player);
            h.assertTrue(awarded(player, "librarian") && player.getMaxHealth() == 22
                    && Dreams.read(player).active() == Dream.ARCHITECT, "No delivery after board completion");
        });
    }

    @GameTest(template = "tall_tree")
    public static void dreamLibraryRequiresTheRealShelvesAndLectern(GameTestHelper h) {
        var level = h.getLevel();
        var player = h.makeMockServerPlayerInLevel();
        Dreams.configure(player, true);
        var corner = h.absolutePos(new BlockPos(4, 2, 4));
        for (int turn = 0; turn < 4; turn++) {
            var view = CompanionBuildPlacement.preview(level, "библиотека", turn);
            h.assertTrue(view.sizeX() == (turn % 2 == 0 ? 15 : 13) && view.sizeZ() == (turn % 2 == 0 ? 13 : 15)
                    && view.sizeY() == 12, "Rotated library " + turn);
            h.assertTrue(view.blocks().stream().filter(b -> b.state().is(Blocks.BOOKSHELF)).count() == 66, "Missing books");
        }
        var view = CompanionBuildPlacement.preview(level, "библиотека", 1);
        var site = new CompanionBuildPlacement.Site(view.name(), corner, 1);
        for (var block : view.blocks()) level.setBlock(corner.offset(block.rel()), block.state(), 2);
        var shelf = corner.offset(view.blocks().stream().filter(b -> b.state().is(Blocks.BOOKSHELF)).findFirst().orElseThrow().rel());
        var desk = corner.offset(view.blocks().stream().filter(b -> b.state().is(Blocks.LECTERN)).findFirst().orElseThrow().rel());
        level.setBlock(shelf, Blocks.DIRT.defaultBlockState(), 2);
        Dreams.built(player, site, 0);
        h.assertTrue(!Dreams.read(player).fulfilled(), "A substitute block counted as books");
        level.setBlock(shelf, Blocks.BOOKSHELF.defaultBlockState(), 2);
        level.setBlock(desk, Blocks.AIR.defaultBlockState(), 2);
        Dreams.built(player, site, 0);
        h.assertTrue(!Dreams.read(player).fulfilled(), "Missing desk");
        level.setBlock(desk, Blocks.LECTERN.defaultBlockState(), 2);
        Dreams.configure(player, false);
        Dreams.built(player, site, 0);
        h.assertTrue(!Dreams.read(player).fulfilled(), "Disabled dream progressed");
        Dreams.configure(player, true);
        Dreams.check(player, Dreams.read(player));
        h.assertTrue(Dreams.read(player).fulfilled() && Dreams.answer(player, Dreams.QUESTION).contains(corner.toShortString()),
                "The finished library and its location were not remembered");
        h.assertTrue(Dreams.read(player).hearts() == 0, "The gift is still pending");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void dreamQuestionsAndSwitchRespectTheServerJournal(GameTestHelper h) {
        var player = h.makeMockServerPlayerInLevel();
        var question = CompanionLocalCommands.route("Олег, о чём ты мечтаешь?", "Олег");
        h.assertTrue(Dreams.QUESTION.equals(question) && !CompanionPlanCodec.ACTIONS.contains(question), "Local question only");
        h.assertTrue(Dreams.QUESTION.equals(CompanionLocalCommands.route("О чём ты мечтаешь, Миша?", "Миша")), "Trailing address");
        h.assertTrue(!Dreams.QUESTION.equals(CompanionLocalCommands.route("О чём ты мечтаешь и построй дом", "Олег")),
                "Keep compound requests intact");
        Dreams.configure(player, false);
        h.assertTrue(Dreams.answer(player, question).contains("выключены") && Dreams.read(player).active() == null, "Off at entry");
        Dreams.configure(player, true);
        h.assertTrue(Dreams.answer(player, question).contains("библиотеку"), "Oleg remembers his first project");
        var help = CompanionLocalCommands.route("Что нужно для твоей мечты?", "Олег");
        var hint = Dreams.answer(player, help);
        h.assertTrue((Dreams.QUESTION + " help").equals(help) && hint.contains("Будь самостоятельным"), "Missing reading room advice: " + hint);
        boolean joint = dev.aicompanion.entity.CompanionVillageBuildings.find("библиотека") != null;
        h.assertTrue(hint.contains("Построй библиотеку") == joint && hint.contains("66 книжных полок") == joint,
                "Only advertise a joint project in the catalogue: " + hint);
        Dreams.configure(player, false);
        h.assertTrue(!Dreams.enabled(player), "No progress while disabled");
        Dreams.configure(player, true);
        h.assertTrue(Dreams.read(player).active() == Dream.LIBRARIAN, "Keep the active project");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void aPausedDreamSurvivesRespawnAndStaysWithItsOwner(GameTestHelper h) {
        var original = h.makeMockServerPlayerInLevel();
        Dreams.configure(original, true);
        original.getPersistentData().getCompound("aicompanion:dreams").putString("active", Dream.ARCHITECT.id());
        Dreams.configure(original, false);
        var clone = h.makeMockServerPlayerInLevel();
        CompanionEvents.onClone(new PlayerEvent.Clone(clone, original, true));
        h.assertTrue(!Dreams.enabled(clone) && Dreams.read(clone).active() == Dream.ARCHITECT, "Lost the paused dream on respawn");
        Dreams.configure(clone, true);
        h.assertTrue(Dreams.answer(clone, Dreams.QUESTION).contains("над облаками"), "Resuming restarted the journal");
        if (DreamWorkshop.plan(DreamProject.CITY).pieces().isEmpty())
            h.assertTrue(!Dreams.answer(clone, Dreams.QUESTION).contains("Будь самостоятельным"), "Promised an unavailable project");
        h.assertTrue(!Dreams.enabled(original), "Resuming modified the original player");
        var other = h.makeMockServerPlayerInLevel();
        Dreams.configure(other, true);
        h.assertTrue(Dreams.read(other).active() == Dream.LIBRARIAN, "Another player inherited the dream");
        h.succeed();
    }
}
