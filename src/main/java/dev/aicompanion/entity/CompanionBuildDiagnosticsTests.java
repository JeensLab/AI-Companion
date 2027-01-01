package dev.aicompanion.entity;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.aicompanion.AICompanionMod;
import dev.aicompanion.CompanionDiagnostics;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Chicken;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;

@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionBuildDiagnosticsTests {
    @GameTest(template = "empty")
    public static void aBlockedBuildWritesTheEventWithItsStepsAndFields(GameTestHelper h) throws IOException {
        CompanionEntity oleg = h.spawn(AICompanionMod.COMPANION.get(), 2, 1, 2);
        CompanionDiagnostics.configure(true);
        BlockPos base = h.absolutePos(new BlockPos(4, 1, 4));
        var house = new CompanionHouse(oleg, true);
        house.building = new CompanionVillageBuildings.Building("тестовая", "дом", "test", 3, 3, 3, 1, "test");
        house.base = base;
        house.loaded = new CompanionTemplates.Loaded(3, 3, 3, List.of());
        house.rotation = Rotation.NONE;
        house.total = 2;
        house.steps = List.of(new CompanionHouse.Step(base, Blocks.DIRT.defaultBlockState(), 0),
                new CompanionHouse.Step(base.east(), Blocks.STONE.defaultBlockState(), 0));
        CompanionBuildDiagnostics.blocked(house, h.getLevel(), oleg, "loop",
                CompanionHouse.Result.failed("Не могу подойти к оставшимся блокам дома: тест"));
        CompanionDiagnostics.flush();
        JsonObject event = journalEvent(oleg);
        h.assertTrue("loop".equals(event.get("where").getAsString()), "The event lost where: " + event);
        h.assertTrue("тестовая".equals(event.get("building").getAsString()), "The event lost the building: " + event);
        h.assertTrue(event.get("total").getAsInt() == 2 && event.get("placed").getAsInt() == 0, "The placed/total fields differ: " + event);
        h.assertTrue(event.get("remaining").getAsInt() == 2, "The remaining field differs: " + event);
        h.assertTrue(event.get("base").getAsString().equals(base.toShortString()), "The base field differs: " + event);
        h.assertTrue(event.get("steps").getAsString().contains("0,0,0 minecraft:dirt stage=0 no_material"),
                "The first step reason is missing: " + event.get("steps"));
        h.assertTrue(event.get("steps").getAsString().contains("1,0,0 minecraft:stone stage=0 no_material"),
                "The second step reason is missing: " + event.get("steps"));
        h.assertTrue(event.get("queueSize").getAsInt() == 0 && event.get("queue").getAsString().isEmpty(), "The empty queue differs: " + event);
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void anOccupiedStepNamesWhoStandsThere(GameTestHelper h) throws IOException {
        CompanionEntity oleg = h.spawn(AICompanionMod.COMPANION.get(), 2, 1, 2);
        CompanionDiagnostics.configure(true);
        BlockPos base = h.absolutePos(new BlockPos(4, 1, 4));
        var house = house(oleg, base, new CompanionHouse.Step(base, Blocks.DIRT.defaultBlockState(), 0));
        oleg.setItem(0, new ItemStack(Items.DIRT));
        Chicken chicken = h.spawn(EntityType.CHICKEN, new BlockPos(4, 1, 4));
        chicken.setNoAi(true);
        chicken.setNoGravity(true);
        chicken.setPos(Vec3.atBottomCenterOf(base));
        chicken.setDeltaMovement(Vec3.ZERO);
        house.room.add(0);
        house.room.refresh(h.getLevel(), house.steps, house.placed);
        CompanionBuildDiagnostics.blocked(house, h.getLevel(), oleg, "loop",
                CompanionHouse.Result.failed("Не могу подойти к оставшимся блокам дома: тест"));
        CompanionDiagnostics.flush();
        String steps = journalEvent(oleg).get("steps").getAsString();
        h.assertTrue(steps.contains("0,0,0 minecraft:dirt stage=0 occupied(minecraft:chicken@0,0,0)"),
                "The occupied step does not name who stands in it: " + steps);
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void anUnreachableStepReportsTheRouteAndColumnSearch(GameTestHelper h) throws IOException {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) {
            h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
            h.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
            for (int y = 2; y < 10; y++) h.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        }
        for (int x = 0; x < 32; x++) for (int y = 2; y <= 6; y++) h.setBlock(new BlockPos(x, y, 15), Blocks.STONE);
        CompanionEntity oleg = h.spawn(AICompanionMod.COMPANION.get(), 16, 2, 20);
        oleg.setOnGround(true);
        CompanionDiagnostics.configure(true);
        BlockPos base = h.absolutePos(new BlockPos(12, 2, 10));
        var house = house(oleg, base, new CompanionHouse.Step(base, Blocks.DIRT.defaultBlockState(), 0));
        oleg.setItem(0, new ItemStack(Items.DIRT));
        CompanionBuildDiagnostics.blocked(house, h.getLevel(), oleg, "loop",
                CompanionHouse.Result.failed("Не могу подойти к оставшимся блокам дома: тест"));
        CompanionDiagnostics.flush();
        String steps = journalEvent(oleg).get("steps").getAsString();
        h.assertTrue(steps.contains("stage=0 route_partial(feet=") || steps.contains("stage=0 route_none(feet="),
                "The unreachable step lost its route reason: " + steps);
        h.assertTrue(steps.contains(") column_none(foot_route_partial)(") || steps.contains(") column_none(foot_route_none)("),
                "The route reason lost the column search: " + steps);
        h.assertTrue(steps.contains("option(levels=1)") && steps.contains("cell_taken"), "The column search lost its ground counts: " + steps);
        h.succeed();
    }

    private static CompanionHouse house(CompanionEntity owner, BlockPos base, CompanionHouse.Step... steps) {
        var house = new CompanionHouse(owner, true);
        house.building = new CompanionVillageBuildings.Building("тестовая", "дом", "test", 3, 3, 3, 1, "test");
        house.base = base;
        house.loaded = new CompanionTemplates.Loaded(3, 3, 3, List.of());
        house.rotation = Rotation.NONE;
        house.total = steps.length;
        house.steps = List.of(steps);
        return house;
    }

    private static JsonObject journalEvent(CompanionEntity oleg) throws IOException {
        var latest = FMLPaths.GAMEDIR.get().resolve("logs").resolve(AICompanionMod.MOD_ID).resolve("companion-latest.jsonl");
        String uuid = oleg.getUUID().toString();
        return Files.readAllLines(latest, StandardCharsets.UTF_8).stream()
                .filter(line -> line.contains("\"event\":\"build_blocked\"") && line.contains("\"entity\":\"" + uuid + "\""))
                .reduce((first, second) -> second).map(line -> JsonParser.parseString(line).getAsJsonObject()).orElseThrow();
    }
}
