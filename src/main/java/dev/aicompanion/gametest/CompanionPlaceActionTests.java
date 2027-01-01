package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionDialogue;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionPlanRunner;
import dev.aicompanion.client.CompanionServerPlanPort;
import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.entity.CompanionMarkerBoard;
import dev.aicompanion.entity.CompanionMarkers;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import java.util.List;

@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionPlaceActionTests {

    // ---- the walk ----

    /** A marker ten blocks away: he walks there by the normal path and says where he arrived. */
    @GameTest(template = "large_search", timeoutTicks = 600)
    public static void heWalksToAMarkerInTheSameDimension(GameTestHelper h) {
        CompanionMarkerTestKit.arena(h);
        CompanionEntity c = CompanionMarkerTestKit.spawn(h);
        BlockPos marker = h.absolutePos(new BlockPos(18, 1, 8));
        CompanionMarkers.get(h.getLevel().getServer()).add(c.getOwnerId(), "дача", h.getLevel().dimension(), marker, 1);
        var result = CompanionEvents.executeAction(CompanionMarkerTestKit.player(h, c), "go_to_place", "даче", 1);
        h.assertTrue(result.success(), "The walk was refused: " + result.message());
        h.assertTrue(c.workPhase().startsWith("PLACE"), "Not the place walk: " + c.workPhase());
        h.succeedWhen(() -> {
            h.assertTrue(!c.isGatheringTask() && !c.isWorking(), "The walk is still running: " + c.getLastTaskResult());
            h.assertTrue(c.blockPosition().distSqr(marker) <= 4 * 4,
                    "He did not arrive: " + c.blockPosition() + " marker " + marker + " " + c.getLastTaskResult());
            h.assertTrue(c.getLastTaskResult().contains("Пришёл к метке «дача»"), "No honest arrival: " + c.getLastTaskResult());
        });
    }

    /**
     * «Домой», «иди домой», «пойди домой», «сходи домой», «вернись домой»: the walk home is a local order, with a marker
     * named «дом» and without one, and with the markers switched off. A second leg stays the model's.
     */
    @GameTest(template = "empty")
    public static void theWalkHomeIsALocalOrderWithOrWithoutAMarker(GameTestHelper h) {
        for (String phrase : List.of("домой", "иди домой", "давай домой", "пойди домой", "сходи домой", "вернись домой", "Олег, иди домой!")) {
            String routed = CompanionLocalCommands.route(phrase, "Олег", List.of("дача"), true);
            h.assertTrue("companion place go дом".equals(routed), "«" + phrase + "»: " + routed);
        }
        h.assertTrue("companion place go дом".equals(CompanionLocalCommands.route("иди домой", "Олег", List.of("дом"), true)),
                "A marker named «дом» was not taken: " + CompanionLocalCommands.route("иди домой", "Олег", List.of("дом"), true));
        // The home he knows needs no markers: the order works with the feature switched off too.
        h.assertTrue("companion place go дом".equals(CompanionLocalCommands.route("иди домой", "Олег", List.of(), false)),
                "A switched-off feature lost the walk home: " + CompanionLocalCommands.route("иди домой", "Олег", List.of(), false));
        h.assertTrue(CompanionLocalCommands.route("иди домой, потом к даче", "Олег", List.of("дача"), true) == null,
                "Two legs became one walk home: " + CompanionLocalCommands.route("иди домой, потом к даче", "Олег", List.of("дача"), true));
        h.succeed();
    }

    /** «Иди домой» with a marker named «дом»: he walks to that marker by the normal path, not to the home. */
    @GameTest(template = "large_search", timeoutTicks = 600)
    public static void theWalkHomeGoesToAMarkerNamedHome(GameTestHelper h) {
        CompanionMarkerTestKit.arena(h);
        CompanionEntity c = CompanionMarkerTestKit.spawn(h);
        BlockPos marker = h.absolutePos(new BlockPos(18, 1, 8));
        CompanionMarkers.get(h.getLevel().getServer()).add(c.getOwnerId(), "дом", h.getLevel().dimension(), marker, 1);
        var result = CompanionEvents.executeAction(CompanionMarkerTestKit.player(h, c), "go_to_place", "дом", 1);
        h.assertTrue(result.success(), "The walk home was refused: " + result.message());
        h.assertTrue(c.workPhase().startsWith("PLACE"), "Not the place walk: " + c.workPhase());
        h.succeedWhen(() -> {
            h.assertTrue(!c.isGatheringTask() && !c.isWorking(), "The walk home is still running: " + c.getLastTaskResult());
            h.assertTrue(c.blockPosition().distSqr(marker) <= 4 * 4,
                    "He did not arrive at the marker: " + c.blockPosition() + " marker " + marker + " " + c.getLastTaskResult());
            h.assertTrue(c.getLastTaskResult().contains("Пришёл к метке «дом»"), "No honest arrival: " + c.getLastTaskResult());
        });
    }

    /**
     * «Сложи домой» goes to the marker named «дом», not to the home the player named earlier: the store and the walk home
     * are one place (HMK72). The old home chest stays untouched even though it is nearer to him.
     */
    @GameTest(template = "large_search", timeoutTicks = 1200)
    public static void theStoreHomeGoesToTheMarkerNamedHome(GameTestHelper h) {
        CompanionMarkerTestKit.arena(h);
        CompanionEntity c = CompanionMarkerTestKit.spawn(h);
        ServerPlayer owner = CompanionMarkerTestKit.player(h, c);
        h.assertTrue(CompanionEvents.executeAction(owner, "set_home", "", 1).success(), "Home not taken");
        BlockPos oldChest = new BlockPos(1, 1, 8);
        CompanionMarkerTestKit.placedByPlayer(h, owner, oldChest, Blocks.CHEST);
        BlockPos marker = new BlockPos(22, 1, 8);
        CompanionMarkerTestKit.placedByPlayer(h, owner, marker, Blocks.CHEST);
        CompanionMarkers.get(h.getLevel().getServer()).add(c.getOwnerId(), "дом", h.getLevel().dimension(), h.absolutePos(marker), 1);
        h.assertTrue(c.getPlacesForAi().contains("метка «дом»"), "The marker is not the home: " + c.getPlacesForAi());
        h.assertTrue(c.getPlacesForAi().contains("дом на " + h.absolutePos(marker).toShortString()), "The home is not at the marker: " + c.getPlacesForAi());
        c.setItem(0, new ItemStack(Items.COBBLESTONE, 7));
        h.assertTrue(c.startWork("store_items", "stone", 7, "home").success(), "Store home order not accepted");
        h.succeedWhen(() -> {
            h.assertTrue(!c.isGatheringTask() && !c.isWorking(), "The store is still running: " + c.getLastTaskResult());
            h.assertTrue(c.didLastTaskSucceed(), "The store failed: " + c.getLastTaskResult());
            h.assertTrue(CompanionMarkerTestKit.count((Container) h.getBlockEntity(marker), Items.COBBLESTONE) == 7,
                    "The marker chest holds " + CompanionMarkerTestKit.count((Container) h.getBlockEntity(marker), Items.COBBLESTONE) + " of 7: " + c.getLastTaskResult());
            h.assertTrue(CompanionMarkerTestKit.count((Container) h.getBlockEntity(oldChest), Items.COBBLESTONE) == 0,
                    "The old home chest was used: " + c.getLastTaskResult());
        });
    }

    /** A marker «дом» in another dimension does not move the store home here: the named home stays the one he can walk to. */
    @GameTest(template = "large_search", timeoutTicks = 1200)
    public static void aMarkerInAnotherDimensionDoesNotMoveTheStoreHome(GameTestHelper h) {
        CompanionMarkerTestKit.arena(h);
        CompanionEntity c = CompanionMarkerTestKit.spawn(h);
        ServerPlayer owner = CompanionMarkerTestKit.player(h, c);
        h.assertTrue(CompanionEvents.executeAction(owner, "set_home", "", 1).success(), "Home not taken");
        BlockPos chest = new BlockPos(1, 1, 8);
        CompanionMarkerTestKit.placedByPlayer(h, owner, chest, Blocks.CHEST);
        CompanionMarkers.get(h.getLevel().getServer()).add(c.getOwnerId(), "дом", Level.NETHER, h.absolutePos(new BlockPos(22, 1, 8)), 1);
        h.assertTrue(c.getPlacesForAi().contains("назвал игрок"), "The named home was lost: " + c.getPlacesForAi());
        c.setItem(0, new ItemStack(Items.COBBLESTONE, 7));
        h.assertTrue(c.startWork("store_items", "stone", 7, "home").success(), "Store home order not accepted");
        h.succeedWhen(() -> {
            h.assertTrue(!c.isGatheringTask() && !c.isWorking(), "The store is still running: " + c.getLastTaskResult());
            h.assertTrue(c.didLastTaskSucceed(), "The store failed: " + c.getLastTaskResult());
            h.assertTrue(CompanionMarkerTestKit.count((Container) h.getBlockEntity(chest), Items.COBBLESTONE) == 7,
                    "The named home chest holds " + CompanionMarkerTestKit.count((Container) h.getBlockEntity(chest), Items.COBBLESTONE) + " of 7: " + c.getLastTaskResult());
        });
    }

    /** Markers switched off: a saved marker «дом» does not move the store home; the home he knows is used. */
    @GameTest(template = "large_search", timeoutTicks = 1200)
    public static void aSwitchedOffMarkerDoesNotMoveTheStoreHome(GameTestHelper h) {
        CompanionMarkerTestKit.arena(h);
        CompanionEntity c = CompanionMarkerTestKit.spawn(h);
        ServerPlayer owner = CompanionMarkerTestKit.player(h, c);
        h.assertTrue(CompanionEvents.executeAction(owner, "set_home", "", 1).success(), "Home not taken");
        BlockPos chest = new BlockPos(1, 1, 8);
        CompanionMarkerTestKit.placedByPlayer(h, owner, chest, Blocks.CHEST);
        CompanionMarkers.get(h.getLevel().getServer()).add(c.getOwnerId(), "дом", h.getLevel().dimension(), h.absolutePos(new BlockPos(22, 1, 8)), 1);
        c.setMarkersEnabled(false);
        h.assertTrue(c.getPlacesForAi().contains("назвал игрок"), "A switched-off marker is the home: " + c.getPlacesForAi());
        c.setItem(0, new ItemStack(Items.COBBLESTONE, 7));
        h.assertTrue(c.startWork("store_items", "stone", 7, "home").success(), "Store home order not accepted");
        h.succeedWhen(() -> {
            h.assertTrue(!c.isGatheringTask() && !c.isWorking(), "The store is still running: " + c.getLastTaskResult());
            h.assertTrue(c.didLastTaskSucceed(), "The store failed: " + c.getLastTaskResult());
            h.assertTrue(CompanionMarkerTestKit.count((Container) h.getBlockEntity(chest), Items.COBBLESTONE) == 7,
                    "The named home chest holds " + CompanionMarkerTestKit.count((Container) h.getBlockEntity(chest), Items.COBBLESTONE) + " of 7: " + c.getLastTaskResult());
        });
    }

    /** «Иди домой» with no marker of that name: the walk goes to the home he knows («это наш дом»), as the store trip does. */
    @GameTest(template = "large_search", timeoutTicks = 600)
    public static void theWalkHomeGoesToTheHomeThePlayerNamed(GameTestHelper h) {
        CompanionMarkerTestKit.arena(h);
        CompanionEntity c = CompanionMarkerTestKit.spawn(h);
        ServerPlayer owner = CompanionMarkerTestKit.player(h, c);
        h.assertTrue(CompanionEvents.executeAction(owner, "set_home", "", 1).success(), "Home not taken");
        BlockPos home = owner.blockPosition();
        h.assertTrue(!c.blockPosition().equals(home), "He already stands at home");
        var result = CompanionEvents.executeAction(owner, "go_to_place", "дом", 1);
        h.assertTrue(result.success(), "The walk home was refused: " + result.message());
        h.assertTrue(c.workPhase().startsWith("PLACE"), "Not the place walk: " + c.workPhase());
        h.succeedWhen(() -> {
            h.assertTrue(!c.isGatheringTask() && !c.isWorking(), "The walk home is still running: " + c.getLastTaskResult());
            h.assertTrue(c.blockPosition().distSqr(home) <= 4 * 4,
                    "He did not arrive home: " + c.blockPosition() + " home " + home + " " + c.getLastTaskResult());
            h.assertTrue(c.getLastTaskResult().contains("Пришёл домой."), "No honest arrival home: " + c.getLastTaskResult());
        });
    }

    /** «Иди домой» when the home the player named stands in another dimension: said honestly, and no walk is begun. */
    @GameTest(template = "empty")
    public static void theHomeInAnotherDimensionIsAnsweredHonestly(GameTestHelper h) {
        CompanionEntity c = CompanionMarkerTestKit.spawn(h);
        h.assertTrue(CompanionEvents.executeAction(CompanionMarkerTestKit.player(h, c), "set_home", "", 1).success(), "Home not taken");
        // The same save with the home in the Nether: what the player named in another world, as it comes back from a load.
        CompoundTag saved = new CompoundTag();
        c.addAdditionalSaveData(saved);
        CompoundTag home = saved.getCompound("HomePlace");
        h.assertTrue(!home.isEmpty(), "No home saved");
        home.putString("Dimension", "minecraft:the_nether");
        saved.put("HomePlace", home);
        c.readAdditionalSaveData(saved);
        var result = c.goToPlace("дом");
        h.assertTrue(!result.success(), "A walk home across dimensions reported success");
        h.assertTrue(result.message().contains("в другом измерении") && result.message().contains("nether"),
                "The other dimension is not said: " + result.message());
        h.assertTrue(c.workPhase().isEmpty(), "He walked off: " + c.workPhase());
        h.succeed();
    }

    /**
     * A home named in the Nether while a building of the player's stands here: the named home is the home, so «иди домой»
     * says the other dimension instead of walking to the build in this one, which CompanionPlaces.home() falls back to.
     */
    @GameTest(template = "large_search", timeoutTicks = 600)
    public static void theNamedHomeInAnotherDimensionOutranksTheBuildHere(GameTestHelper h) {
        CompanionMarkerTestKit.arena(h);
        CompanionEntity c = CompanionMarkerTestKit.spawn(h);
        ServerPlayer owner = CompanionMarkerTestKit.player(h, c);
        h.assertTrue(CompanionEvents.executeAction(owner, "set_home", "", 1).success(), "Home not taken");
        // A chest of his on the surface: a building of his here, which CompanionPlaces.home() would take for a home.
        CompanionMarkerTestKit.placedByPlayer(h, owner, new BlockPos(18, 1, 8), Blocks.CHEST);
        h.assertTrue(c.getPlacesForAi().contains("дом на "), "No home of his in this dimension to fall back to: " + c.getPlacesForAi());
        // The same save with the named home in the Nether: what the player named in another world, as it comes back from a load.
        CompoundTag saved = new CompoundTag();
        c.addAdditionalSaveData(saved);
        CompoundTag home = saved.getCompound("HomePlace");
        h.assertTrue(!home.isEmpty(), "No home saved");
        home.putString("Dimension", "minecraft:the_nether");
        saved.put("HomePlace", home);
        c.readAdditionalSaveData(saved);
        h.assertTrue(c.getPlacesForAi().contains("дом на "), "The build here was lost, so nothing was skipped: " + c.getPlacesForAi());
        var result = c.goToPlace("дом");
        h.assertTrue(!result.success(), "A walk home across dimensions reported success");
        h.assertTrue(result.message().contains("в другом измерении") && result.message().contains("nether"),
                "The other dimension is not said: " + result.message());
        h.assertTrue(c.workPhase().isEmpty(), "He walked off to the build here: " + c.workPhase());
        String said = CompanionDialogue.summarize(List.of(new PlannedAction("go_to_place", 0, 1, "дом")), "План остановлен: " + result.message());
        h.assertTrue(said.equals("Дом в другом измерении — туда пешком не дойти. Горящего портала туда я не знаю: проведи меня мимо него — запомню."), "Not said as the home: " + said);
        h.succeed();
    }

    /** A marker in the Nether while he is in the overworld: said as it is, no walk and no timeout. */
    @GameTest(template = "empty")
    public static void aMarkerInAnotherDimensionIsAnsweredHonestly(GameTestHelper h) {
        CompanionEntity c = CompanionMarkerTestKit.spawn(h);
        BlockPos marker = h.absolutePos(new BlockPos(40, 64, 40));
        CompanionMarkers.get(h.getLevel().getServer()).add(c.getOwnerId(), "портал", Level.NETHER, marker, 1);
        var result = CompanionEvents.executeAction(CompanionMarkerTestKit.player(h, c), "go_to_place", "порталу", 1);
        h.assertTrue(!result.success(), "A walk into another dimension reported success");
        h.assertTrue(result.message().contains("в другом измерении") && result.message().contains("nether"),
                "The other dimension is not said: " + result.message());
        h.assertTrue(c.workPhase().isEmpty(), "He walked off into another dimension: " + c.workPhase());
        var listed = CompanionMarkerBoard.places(CompanionMarkerTestKit.player(h, c));
        h.assertTrue(listed.size() == 1 && "nether".equals(listed.getFirst().world()), "The settings list lost the world: " + listed);
        h.succeed();
    }

    /** An owner online in the Nether while he stands in the Overworld: his feet are saved, and the line says so. */
    @GameTest(template = "empty")
    public static void anOwnerOnlineInAnotherDimensionIsSaidHonestly(GameTestHelper h) {
        CompanionEntity c = CompanionMarkerTestKit.spawn(h);
        ServerPlayer owner = CompanionMarkerTestKit.player(h, c);
        var nether = h.getLevel().getServer().getLevel(Level.NETHER);
        h.assertTrue(nether != null, "No Nether to test with");
        owner.teleportTo(nether, 1000.5, 70, 1000.5, 0, 0);
        h.assertTrue(owner.level() == nether, "The owner is not in the Nether: " + owner.level().dimension().location());
        h.assertTrue(!owner.blockPosition().equals(c.blockPosition()), "The two dimensions share a point");
        var result = c.rememberPlace("портал");
        h.assertTrue(result.success(), "The marker was refused: " + result.message());
        h.assertTrue(result.message().contains("стою я"), "The owner's point in another dimension was taken as his: " + result.message());
        h.assertTrue(!result.message().contains("в другом мире"),
                "The marker was placed in the owner's dimension: " + result.message());
        var markers = CompanionMarkers.get(h.getLevel().getServer()).all(c.getOwnerId());
        h.assertTrue(markers.size() == 1, "Not saved: " + markers);
        var marker = markers.getFirst();
        h.assertTrue(marker.pos().equals(c.blockPosition()), "Not his own feet: " + marker.pos() + " he at " + c.blockPosition());
        h.assertTrue(marker.dimension().equals(h.getLevel().dimension()), "The marker took the owner's dimension: " + marker.dimension());
        h.succeed();
    }

    /** A marker moved three blocks above him: an honest «нет пути», and the plan ends instead of walking forever. */
    @GameTest(template = "empty", timeoutTicks = 300)
    public static void aMarkerAboveHisHeadEndsWithAnHonestNoPath(GameTestHelper h) {
        CompanionMarkerTestKit.arena(h);
        CompanionEntity c = CompanionMarkerTestKit.spawn(h);
        ServerPlayer owner = CompanionMarkerTestKit.player(h, c);
        var store = CompanionMarkers.get(h.getLevel().getServer());
        var marker = store.add(c.getOwnerId(), "высоко", h.getLevel().dimension(), c.blockPosition(), 1).marker();
        BlockPos above = c.blockPosition().offset(2, 3, 0);
        h.assertTrue(CompanionMarkerBoard.move(owner, marker.id(), above.getX(), above.getY(), above.getZ()), "The move was refused");
        var plan = CompanionPlanRunner.run(List.of(new PlannedAction("go_to_place", 0, 1, "высоко")),
                new CompanionServerPlanPort(h.getLevel().getServer(), c.getOwnerId(), "gametest-marker-above", () -> false));
        h.succeedWhen(() -> {
            h.assertTrue(plan.isDone() && !plan.isCompletedExceptionally(), "The walk to the marker above never ended: " + c.getLastTaskResult());
            var outcome = plan.join();
            h.assertTrue(outcome.report().contains("нет пути") && outcome.report().contains("«высоко»"),
                    "No honest no-path answer: " + outcome.report());
            h.assertTrue(outcome.recoveries() == 0 && !outcome.report().contains("Повтор шага"),
                    "The no-path walk was retried: " + outcome.report());
        });
    }
}
