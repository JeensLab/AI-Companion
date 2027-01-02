package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionMarkerNames;
import dev.aicompanion.entity.CompanionMarkers;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionMarkerNamesTests {

    /** A name written straight into the store is checked like a rename: an over-long, empty or coordinate name is refused. */
    @GameTest(template = "empty")
    public static void anOverLongNameWrittenDirectlyIsRejected(GameTestHelper h) {
        CompanionEntity c = CompanionMarkerTestKit.spawn(h);
        var store = CompanionMarkers.get(h.getLevel().getServer());
        String longest = "а".repeat(CompanionMarkerNames.MAX);
        h.assertTrue(store.add(c.getOwnerId(), longest, h.getLevel().dimension(), c.blockPosition(), 1).marker() != null,
                "A name of exactly the limit was refused");
        var tooLong = store.add(c.getOwnerId(), longest + "б", h.getLevel().dimension(), c.blockPosition().offset(2, 0, 0), 2);
        h.assertTrue(tooLong.refused(), "A 25-character name was stored: " + tooLong);
        h.assertTrue(tooLong.refusal().contains("до " + CompanionMarkerNames.MAX + " символов"), "No honest line: " + tooLong.refusal());
        var coordinates = store.add(c.getOwnerId(), "100, 64, 200", h.getLevel().dimension(), c.blockPosition(), 3);
        h.assertTrue(coordinates.refused() && coordinates.refusal().contains("координаты"), "A coordinate name was stored: " + coordinates);
        var empty = store.add(c.getOwnerId(), "   ", h.getLevel().dimension(), c.blockPosition(), 4);
        h.assertTrue(empty.refused() && empty.refusal().contains("пустым"), "An empty name was stored: " + empty);
        var stored = store.all(c.getOwnerId());
        h.assertTrue(stored.size() == 1 && stored.getFirst().name().equals(longest), "A refused name was stored: " + stored);
        // Nothing was written, so the reload has nothing to drop either.
        var server = h.getLevel().getServer();
        var loaded = CompanionMarkers.load(store.save(new CompoundTag(), server.registryAccess()), server.registryAccess());
        h.assertTrue(loaded.all(c.getOwnerId()).size() == 1 && loaded.all(c.getOwnerId()).getFirst().name().equals(longest),
                "The reload lost or gained a marker: " + loaded.all(c.getOwnerId()));
        h.succeed();
    }
}
