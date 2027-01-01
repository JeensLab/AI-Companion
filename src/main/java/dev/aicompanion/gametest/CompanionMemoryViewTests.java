package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionMemoryView;
import dev.aicompanion.client.OpenRouterClient;
import dev.aicompanion.entity.CompanionBond;
import dev.aicompanion.entity.CompanionBonds;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.entity.CompanionHappenings;
import dev.aicompanion.entity.CompanionMemory;
import dev.aicompanion.entity.CompanionMemoryDigest;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionMemoryViewTests {

    @GameTest(template="empty", batch="memory_sync")
    public static void syncDeliversMemoryWhileCompanionUnloaded(GameTestHelper h) {
        try {
            var player = h.makeMockServerPlayerInLevel();
            var spawned = CompanionEvents.getOwnedCompanion(player);
            if (spawned != null) spawned.discard();
            h.assertTrue(CompanionEvents.getOwnedCompanion(player) == null, "The companion is still loaded");
            var server = h.getLevel().getServer();
            UUID owner = player.getUUID();
            long now = player.level().getGameTime();
            var bonds = CompanionBonds.get(server);
            for (int i = 0; i < CompanionMemory.MAX_MEMORIES; i++) {
                bonds.remember(owner, CompanionMemory.PLAYER_FACT, ("Любимое блюдо " + i + ": " + "вкусное и сытное ".repeat(7)).strip());
            }
            for (int i = 0; i < 8; i++) bonds.happened(owner, "k" + i, "Событие " + i, now - i * 1200L, CompanionHappenings.Importance.NORMAL);
            bonds.rescued(owner, 1);
            bonds.setCallMe(owner, "Роб");
            h.assertTrue(bonds.memory(owner).entries().size() == CompanionMemory.MAX_MEMORIES, "Fixture memory is not full");

            List<CompanionMemoryDigest.Digest> got = new ArrayList<>();
            CompanionMemoryView.pull(player, true, got::add);
            h.assertTrue(got.size() == 1, "Pull did not deliver exactly one digest: " + got.size());
            var digest = got.getFirst();
            h.assertTrue(!digest.memories().isEmpty() && digest.memories().size() < CompanionMemory.MAX_MEMORIES, "Memories not trimmed: " + digest.memories().size());
            h.assertTrue(digest.bytes() <= CompanionMemoryDigest.MAX_BYTES, "Digest over the cap: " + digest.bytes());
            h.assertTrue(!digest.tier().isEmpty() && digest.reasons().contains(CompanionBond.Reason.RESCUE.label()), "Bond missing: " + digest.tier() + " " + digest.reasons());
            h.assertTrue(digest.callMe().equals("Роб"), "call_me missing: " + digest.callMe());
            h.assertTrue(digest.happenings().size() == CompanionMemoryDigest.HAPPENINGS_SHOWN, "Wrong number of happenings: " + digest.happenings());
            h.assertTrue(digest.happenings().stream().allMatch(line -> line.matches("(только что|\\d+ мин назад|\\d+ ч назад|\\d+ дн назад): .+")),
                    "A happening has no time phrase: " + digest.happenings());

            List<CompanionMemoryDigest.Digest> off = new ArrayList<>();
            CompanionMemoryView.pull(player, false, off::add);
            h.assertTrue(off.size() == 1 && off.getFirst().equals(CompanionMemoryDigest.Digest.EMPTY), "Digest delivered while memory is off");

            CompanionMemoryView.deliver(OpenRouterClient.generation(), digest, false);
            h.assertTrue(CompanionMemoryView.current().equals(digest), "View did not take the delivered digest");
            h.succeed();
        } finally {
            OpenRouterClient.resetSession();
        }
    }
}
