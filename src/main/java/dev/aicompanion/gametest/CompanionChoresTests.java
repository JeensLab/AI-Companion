package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEntity;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/**
 * The chores context: an item id the game does not know is refused before any work begins, as the old mode-by-item switch did.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionChoresTests {
    /** An unknown item id is refused for every chore: the work never starts and nothing throws. */
    @GameTest(template = "empty", timeoutTicks = 40)
    public static void anUnknownItemIdIsRefused(GameTestHelper h) {
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), 2, 1, 2);
        c.setOwnerId(h.makeMockServerPlayerInLevel().getUUID());
        for (String action : List.of("shear_sheep", "milk_animal", "collect_eggs", "strip_log", "harvest_hive", "scoop_mob", "scoop_block")) {
            var result = c.startWork(action, "minecraft:no_such_item", 1);
            h.assertTrue(!result.success() && result.message().contains("не умею"), action + " with an unknown item: " + result);
            h.assertTrue(!c.isWorking(), action + " started with an unknown item");
        }
        h.succeed();
    }
}
