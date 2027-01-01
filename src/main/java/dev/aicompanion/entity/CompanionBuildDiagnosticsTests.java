package dev.aicompanion.entity;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.aicompanion.AICompanionMod;
import dev.aicompanion.CompanionDiagnostics;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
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

    private static JsonObject journalEvent(CompanionEntity oleg) throws IOException {
        var latest = FMLPaths.GAMEDIR.get().resolve("logs").resolve(AICompanionMod.MOD_ID).resolve("companion-latest.jsonl");
        String uuid = oleg.getUUID().toString();
        return Files.readAllLines(latest, StandardCharsets.UTF_8).stream()
                .filter(line -> line.contains("\"event\":\"build_blocked\"") && line.contains("\"entity\":\"" + uuid + "\""))
                .reduce((first, second) -> second).map(line -> JsonParser.parseString(line).getAsJsonObject()).orElseThrow();
    }
}
