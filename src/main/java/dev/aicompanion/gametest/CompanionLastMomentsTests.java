package dev.aicompanion.gametest;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.aicompanion.AICompanionMod;
import dev.aicompanion.CompanionDiagnostics;
import dev.aicompanion.entity.CompanionEntity;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.EnumSet;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionLastMomentsTests {
    private CompanionLastMomentsTests() { }

    /** A fall of several blocks, then a zombie's blow that kills: one event with both, the fall in its rows; the next companion's holds neither. */
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void aDeathAfterAFallIsJournalledWithItsLastMoments(GameTestHelper h) {
        for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) h.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), 2, 2, 2);
        var zombie = h.spawnWithNoFreeWill(EntityType.ZOMBIE, 4, 2, 2);
        h.runAtTickTime(20, () -> c.teleportTo(c.getX(), c.getY() + 16, c.getZ()));
        h.runAtTickTime(80, () -> {
            h.assertTrue(c.isAlive() && c.getHealth() < c.getMaxHealth(), "SETUP: the fall did not hurt him: " + c.getHealth());
            c.hurt(h.getLevel().damageSources().mobAttack(zombie), 1000);
            h.assertTrue(!c.isAlive(), "SETUP: the blow did not kill him");
            List<String> lines = journalled(c);
            h.assertTrue(lines.size() == 1, "Events of his death: " + lines.size());
            String line = lines.getFirst();
            JsonObject event = JsonParser.parseString(line).getAsJsonObject();
            String blows = event.get("blows").getAsString(), samples = event.get("samples").getAsString();
            h.assertTrue(blows.matches("-\\d+ [\\d.]+ fall\\|0 [\\d.]+ mob minecraft:zombie [\\d.]+"), "Blows: " + blows);
            String[] rows = samples.split("\\|");
            h.assertTrue(rows.length >= 15 && samples.contains(" v-0.") && rows[rows.length - 1].startsWith("0 ")
                    && rows[rows.length - 1].contains(" h0.0 "), "Samples: " + samples);
            int bytes = line.getBytes(StandardCharsets.UTF_8).length;
            h.assertTrue(bytes < 16 * 1024, "Bytes of the event: " + bytes);

            CompanionEntity second = h.spawn(AICompanionMod.COMPANION.get(), 2, 2, 2);
            second.hurt(h.getLevel().damageSources().generic(), 1000);
            JsonObject next = JsonParser.parseString(journalled(second).getFirst()).getAsJsonObject();
            h.assertTrue(next.get("blows").getAsString().matches("0 [\\d.]+ generic")
                    && !next.get("samples").getAsString().contains("|"), "The second life: " + next);
            h.succeed();
        });
    }

    /** A long life under many blows: only the last 32 of them and the last twenty seconds are kept, and no goal is written without its name. */
    @GameTest(template = "empty", timeoutTicks = 700)
    public static void aLongLifeKeepsOnlyItsLastMoments(GameTestHelper h) {
        for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) h.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), 2, 2, 2);
        Goal stroll = new Goal() { // anonymous, as his own stroll is
            { setFlags(EnumSet.of(Flag.MOVE)); }
            @Override public boolean canUse() { return true; }
        };
        c.goalSelector.addGoal(0, stroll);
        for (int tick = 10; tick <= 500; tick += 10) h.runAtTickTime(tick, () -> {
            c.setHealth(c.getMaxHealth());
            c.invulnerableTime = 0;
            c.hurt(h.getLevel().damageSources().generic(), 1);
        });
        h.runAtTickTime(505, () -> {
            c.invulnerableTime = 0;
            c.hurt(h.getLevel().damageSources().generic(), 1000);
            h.assertTrue(!c.isAlive(), "SETUP: the blow did not kill him");
            String line = journalled(c).getFirst();
            JsonObject event = JsonParser.parseString(line).getAsJsonObject();
            String[] blows = event.get("blows").getAsString().split("\\|"), rows = event.get("samples").getAsString().split("\\|");
            h.assertTrue(blows.length == 32 && blows[31].startsWith("0 "), "Blows: " + event.get("blows"));
            int oldest = Integer.parseInt(rows[0].substring(0, rows[0].indexOf(' ')));
            h.assertTrue(oldest >= -400 && oldest < -200, "The oldest row: " + rows[0]);
            h.assertTrue(rows[0].endsWith("goal Goal"), "No name of the goal: " + rows[0]);
            int bytes = line.getBytes(StandardCharsets.UTF_8).length;
            h.assertTrue(bytes < 16 * 1024, "Bytes of the event: " + bytes);
            h.succeed();
        });
    }

    private static List<String> journalled(CompanionEntity c) {
        CompanionDiagnostics.flush();
        try {
            return Files.readAllLines(FMLPaths.GAMEDIR.get().resolve("logs").resolve("aicompanion").resolve("companion-latest.jsonl")).stream()
                    .filter(line -> line.contains("\"event\":\"last_moments\"") && line.contains(c.getUUID().toString())).toList();
        } catch (IOException error) {
            throw new UncheckedIOException(error);
        }
    }
}
