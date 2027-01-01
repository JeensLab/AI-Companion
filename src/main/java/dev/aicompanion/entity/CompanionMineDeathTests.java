package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** What a body keeps through a death (the record of the mine, a setting): inheritMemory is package-private, so the tests live beside it. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionMineDeathTests {
    private CompanionMineDeathTests() { }

    /** Dead in the middle of the stairs: the next body goes on down the same mine, and the blocks the dead one held are not given out twice. */
    @GameTest(batch = "mine_fight", template = "empty", timeoutTicks = 100)
    public static void aNewBodyGoesOnWithTheMineOfTheOneWhoDied(GameTestHelper h) {
        var player = h.makeMockServerPlayerInLevel();
        CompanionEntity dead = h.spawn(AICompanionMod.COMPANION.get(), 2, 2, 2);
        dead.setOwnerId(player.getUUID());
        BlockPos entrance = h.absolutePos(new BlockPos(2, 2, 2));
        dead.mineSite().start(entrance, Direction.EAST);
        for (int i = 1; i <= 6; i++) dead.mineSite().reached(entrance.offset(i, -i, 0));
        dead.mineSite().temporary(entrance.offset(3, -3, 0).above());
        dead.mineSite().hold(entrance.offset(6, -6, 0), List.of(new ItemStack(Items.COBBLESTONE, 3)));
        List<BlockPos> stands = List.copyOf(dead.mineSite().stands());
        dead.die(h.getLevel().damageSources().generic());

        CompoundTag memory = CompanionMemorial.get(h.getLevel().getServer()).returned(player.getUUID());
        CompanionEntity back = h.spawn(AICompanionMod.COMPANION.get(), 4, 2, 4);
        back.inheritMemory(memory);
        h.assertTrue(back.mineSite().exists() && entrance.equals(back.mineSite().entrance()) && back.mineSite().stands().equals(stands),
                "The new body lost the mine: " + back.mineSite().stands().size() + " of " + stands.size());
        h.assertTrue(back.mineSite().temporary().equals(dead.mineSite().temporary()), "The temporary blocks were lost: " + back.mineSite().temporary());
        h.assertTrue(!memory.contains(CompanionMineSite.HELD_KEY) && back.mineSite().peekHeld().isEmpty() && !back.mineSite().loadedHeld(),
                "The blocks the dead body held would be dropped a second time");
        h.succeed();
    }

    /** A memory from before the record existed has no mine: it reads, and the new body has none. */
    @GameTest(batch = "mine_fight", template = "empty", timeoutTicks = 100)
    public static void anOldMemoryWithoutTheMineStillReads(GameTestHelper h) {
        CompoundTag old = new CompoundTag();
        old.putString("CompanionName", "Олег");
        CompanionEntity back = h.spawn(AICompanionMod.COMPANION.get(), 4, 2, 4);
        back.inheritMemory(old);
        h.assertTrue(!back.mineSite().exists(), "A memory without a mine left one behind");
        h.succeed();
    }

    /** The switch of his words on the weather and a blast goes through a death too. */
    @GameTest(batch = "mine_fight", template = "empty", timeoutTicks = 100)
    public static void aNewBodyKeepsTheWorldCommentsSettingOfTheOneWhoDied(GameTestHelper h) {
        var player = h.makeMockServerPlayerInLevel();
        CompanionEntity dead = h.spawn(AICompanionMod.COMPANION.get(), 2, 2, 2);
        dead.setOwnerId(player.getUUID());
        CompanionInstantLines.setWorldComments(dead, false);
        dead.die(h.getLevel().damageSources().generic());
        CompoundTag memory = CompanionMemorial.get(h.getLevel().getServer()).returned(player.getUUID());
        CompanionEntity back = h.spawn(AICompanionMod.COMPANION.get(), 4, 2, 4);
        back.inheritMemory(memory);
        CompoundTag saved = new CompoundTag();
        back.addAdditionalSaveData(saved);
        h.assertTrue(saved.contains(CompanionWorldTalk.KEY) && !saved.getBoolean(CompanionWorldTalk.KEY),
                "The new body lost the setting: " + saved.get(CompanionWorldTalk.KEY));
        // A save from before the switch has it on.
        saved.remove(CompanionWorldTalk.KEY);
        back.readAdditionalSaveData(saved);
        back.addAdditionalSaveData(saved);
        h.assertTrue(saved.getBoolean(CompanionWorldTalk.KEY), "A save without the switch is not on");
        h.succeed();
    }

    /** The setting for naming a monster goes through a death: the new body does not name one in the seconds before the client's sync. */
    @GameTest(batch = "mine_fight", template = "empty", timeoutTicks = 100)
    public static void aNewBodyKeepsTheFoeCallSettingOfTheOneWhoDied(GameTestHelper h) {
        var player = h.makeMockServerPlayerInLevel();
        CompanionEntity dead = h.spawn(AICompanionMod.COMPANION.get(), 2, 2, 2);
        dead.setOwnerId(player.getUUID());
        dead.social.foeSight.configure(false, 30);
        dead.die(h.getLevel().damageSources().generic());
        CompoundTag memory = CompanionMemorial.get(h.getLevel().getServer()).returned(player.getUUID());
        CompanionEntity back = h.spawn(AICompanionMod.COMPANION.get(), 4, 2, 4);
        back.inheritMemory(memory);
        h.assertTrue(!memory.getCompound(CompanionFoeSight.KEY).getBoolean("On") && back.social.foeSight.gap() == 20 * 30,
                "The new body lost the setting: " + memory.getCompound(CompanionFoeSight.KEY) + ", " + back.social.foeSight.gap());
        h.succeed();
    }

    /** «Живые повадки» off stays off through a save (a portal, a reload) and through a death; a save without the record reads as on. */
    @GameTest(batch = "mine_fight", template = "empty", timeoutTicks = 100)
    public static void aNewBodyKeepsTheLivelyHabitsSwitch(GameTestHelper h) {
        var player = h.makeMockServerPlayerInLevel();
        CompanionEntity dead = h.spawn(AICompanionMod.COMPANION.get(), 2, 2, 2);
        dead.setOwnerId(player.getUUID());
        CompanionAttention.setOn(dead, false);
        CompoundTag saved = new CompoundTag();
        dead.addAdditionalSaveData(saved);
        CompanionEntity loaded = h.spawn(AICompanionMod.COMPANION.get(), 6, 2, 6);
        loaded.readAdditionalSaveData(saved);
        h.assertTrue(!habits(loaded), "A loaded body switched the habits on again");
        saved.remove(CompanionAttention.KEY);
        loaded.readAdditionalSaveData(saved);
        h.assertTrue(habits(loaded), "An old save without the record must read as on");
        loaded.discard();

        dead.die(h.getLevel().damageSources().generic());
        CompoundTag memory = CompanionMemorial.get(h.getLevel().getServer()).returned(player.getUUID());
        CompanionEntity back = h.spawn(AICompanionMod.COMPANION.get(), 4, 2, 4);
        back.inheritMemory(memory);
        h.assertTrue(!habits(back), "The new body switched the habits on again");
        h.succeed();
    }

    private static boolean habits(CompanionEntity companion) {
        CompoundTag tag = new CompoundTag();
        companion.addAdditionalSaveData(tag);
        return tag.getBoolean(CompanionAttention.KEY);
    }
}
