package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.HashSet;

/** The logs of a tree let lie for a creeper (CompanionLoot.shun) are not «on their way»: the wood order goes on at the other trees. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionShunnedLogTests {
    private static final int TRUNK = 3;

    @GameTest(template = "empty", batch = "shunned_logs", timeoutTicks = 700)
    public static void logsLetLieAreMadeUpForAtAnotherTree(GameTestHelper h) {
        BlockPos first = new BlockPos(16, 1, 16), other = new BlockPos(26, 1, 16);
        var c = order(h, false, first, other);
        letLie(h, c, first);
        long id = c.activeWorkId();
        h.succeedWhen(() -> {
            var result = c.workResult(id);
            h.assertTrue(result != null && !c.isWorking() && result.success() && standing(h, other) == 0, "He stands by the free tree: " + result + ", " + c.getLastTaskResult());
        });
    }

    /** The same with a tree held by a crowd: the crowd gone, he goes back to it and does not stand by the logs let lie. */
    @GameTest(template = "empty", batch = "shunned_logs", timeoutTicks = 800)
    public static void logsLetLieDoNotKeepHimFromTheTreeACrowdHeld(GameTestHelper h) {
        BlockPos held = new BlockPos(10, 1, 16), free = new BlockPos(28, 1, 16);
        var c = order(h, true, held, free);
        var crowd = new ArrayList<Zombie>();
        for (int i = 0; i < 4; i++) {
            var zombie = h.spawn(EntityType.ZOMBIE, 7, 1, 15 + i);
            zombie.setNoAi(true);
            zombie.setPersistenceRequired();
            zombie.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, MobEffectInstance.INFINITE_DURATION));
            crowd.add(zombie);
        }
        letLie(h, c, free);
        boolean[] gone = {false};
        h.onEachTick(() -> {
            if (!gone[0] && standing(h, free) == 0) { gone[0] = true; crowd.forEach(Zombie::discard); }
        });
        long id = c.activeWorkId();
        h.succeedWhen(() -> {
            var result = c.workResult(id);
            h.assertTrue(gone[0] && result != null && !c.isWorking() && result.success() && standing(h, held) == 0,
                    "The tree the crowd held stands: " + result + ", " + c.getLastTaskResult() + ", he at " + h.relativePos(c.blockPosition()));
        });
    }

    /** The order for one trunk of logs, he and the player east of the first tree. */
    private static CompanionEntity order(GameTestHelper h, boolean sense, BlockPos... trees) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        var c = h.spawn(AICompanionMod.COMPANION.get(), 19, 1, 16);
        var p = h.makeMockServerPlayerInLevel();
        p.teleportTo(c.getX() + 1.5, c.getY(), c.getZ() - 1.5);
        c.setOwnerId(p.getUUID());
        p.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(p);
        c.setFollowing(false); c.setLifestyle(false, true); c.tickCount = 300;
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_AXE));
        CompanionDanger.configure(c, sense);
        for (BlockPos foot : trees) for (int y = 0; y < TRUNK; y++) h.setBlock(foot.above(y), Blocks.OAK_LOG);
        h.assertTrue(CompanionEvents.executeAction(p, "gather_wood", "", TRUNK).success(), "The order was not taken: " + c.getLastTaskResult());
        return c;
    }

    /** Each log of this trunk is put aside as it falls and let lie, as a creeper that stays by it makes him do. */
    private static void letLie(GameTestHelper h, CompanionEntity c, BlockPos trunk) {
        var seen = new HashSet<java.util.UUID>();
        BlockPos aside = h.absolutePos(new BlockPos(trunk.getX(), 1, 28));
        h.onEachTick(() -> {
            if (seen.size() == TRUNK) return;
            for (ItemEntity log : h.getLevel().getEntitiesOfClass(ItemEntity.class, new net.minecraft.world.phys.AABB(h.absolutePos(trunk)).inflate(2, TRUNK + 2, 2),
                    item -> item.getItem().is(Items.OAK_LOG))) {
                log.setDeltaMovement(0, 0, 0);
                log.teleportTo(aside.getX() + .5, aside.getY() + .1, aside.getZ() + .5);
                c.loot.shun(log.getUUID(), h.getLevel().getGameTime() + 20 * 600);
                seen.add(log.getUUID());
            }
        });
    }

    private static int standing(GameTestHelper h, BlockPos foot) {
        int logs = 0;
        for (int y = 0; y < TRUNK; y++) if (h.getBlockState(foot.above(y)).is(Blocks.OAK_LOG)) logs++;
        return logs;
    }
}
