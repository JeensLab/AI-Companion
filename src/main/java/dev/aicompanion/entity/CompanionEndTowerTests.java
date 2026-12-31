package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.enderdragon.phases.EnderDragonPhase;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.SpikeFeature;
import net.minecraft.world.level.levelgen.feature.configurations.SpikeConfiguration;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

/** The real End, its ten towers as the game sets them and its dragon with its own mind: the crystals by hand, with no bow (issue 388). */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionEndTowerTests {
    /** The middle of the island in chunks, the dragon's ring in it. */
    private static final int CHUNKS = 9;
    /** Once the End's own fight has looked for its dragon (EndDragonFight.scanState), which it takes away the first time. */
    private static final int START = 60;
    // ponytail: measured none left in 47 fights of 48; two are let off, for the dragon throws dice. Raise the bar if it proves steadier than that.
    private static final int LET_OFF = 2;
    /** Ticks of one fight. */
    private static final int LONGEST = 23000;

    private CompanionEndTowerTests() { }

    /** Iron armour, two stacks of cobblestone, a pickaxe and a water bucket: the towers up to 41 blocks, the two cages and the widest, and he lives through it. */
    @GameTest(template = "empty", batch = "end_towers", timeoutTicks = 48000)
    public static void withNoBowHeTakesTheTowersOfTheRealEnd(GameTestHelper h) {
        ServerLevel end = h.getLevel().getServer().getLevel(Level.END);
        force(end, true);
        ServerPlayer player = h.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.SURVIVAL);
        int ground = ground(end, 12, 12);
        player.teleportTo(end, 12.5, ground, 12.5, 0, 0);
        EnderDragon[] dragon = {null};
        CompanionEntity[] oleg = {null};
        int[] fell = {0}, begun = {START}, fights = {0};
        h.onEachTick(() -> {
            if (h.getTick() < START) return;
            if (h.getTick() == begun[0]) { dragon[0] = arena(end); oleg[0] = fighter(end, player); fights[0]++; }
            CompanionEntity c = oleg[0];
            // The player only stands there for the dragon to go at.
            player.setHealth(20);
            player.teleportTo(12.5, ground, 12.5);
            for (EnderDragon other : List.copyOf(end.getDragons())) if (other != dragon[0]) other.discard();
            if (h.getTick() % 20 != 0 && c.isAlive()) return;
            int left = left(end);
            if (c.fallDistance > 10) fell[0]++;
            boolean over = !c.isAlive() || left == 0 || h.getTick() - begun[0] > LONGEST;
            if (!over) return;
            System.out.println("END_TOWERS left=" + left + " alive=" + c.isAlive() + " ticks=" + (h.getTick() - begun[0]) + " health=" + c.getHealth() + " falls=" + fell[0] + " blocks=" + c.temporaryPillar.soilCarriedUnder());
            String state = CompanionEndCrystals.state(c) + CompanionEndCrystals.said(c);
            boolean alive = c.isAlive();
            // A wing's blow from the middle of the dragon flings some 150 blocks, past the island's edge (one fight of 48), and no bucket helps there. Once is the dice.
            if (!alive && c.getY() < end.getMinBuildHeight() && fights[0] == 1) { begun[0] = (int) h.getTick() + 1; return; }
            clear(end);
            force(end, false);
            player.teleportTo(h.getLevel(), h.absolutePos(BlockPos.ZERO).getX(), h.absolutePos(BlockPos.ZERO).getY() + 1, h.absolutePos(BlockPos.ZERO).getZ(), 0, 0);
            h.assertTrue(alive && left <= LET_OFF, "Left " + left + ", alive " + alive + ": " + state);
            h.succeed();
        });
    }

    private static void force(ServerLevel end, boolean on) {
        for (int x = -CHUNKS; x <= CHUNKS; x++) for (int z = -CHUNKS; z <= CHUNKS; z++) {
            end.setChunkForced(x, z, on);
            if (on) end.getChunk(x, z);
        }
    }

    private static int ground(ServerLevel end, int x, int z) { return end.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z); }

    private static int left(ServerLevel end) {
        int left = 0;
        for (var spike : SpikeFeature.getSpikesForLevel(end)) left += end.getEntitiesOfClass(EndCrystal.class, spike.getTopBoundingBox()).size();
        return left;
    }

    /** What an earlier copy left there: crystals, dragons, columns, water. */
    private static void clear(ServerLevel end) {
        List<Entity> old = new ArrayList<>();
        for (Entity entity : end.getAllEntities()) if (entity instanceof EndCrystal || entity instanceof CompanionEntity || entity instanceof EnderDragon) old.add(entity);
        old.forEach(Entity::discard);
        for (BlockPos pos : BlockPos.betweenClosed(-80, 40, -80, 80, 110, 80)) {
            var block = end.getBlockState(pos);
            if (block.is(Blocks.COBBLESTONE) || !block.getFluidState().isEmpty()) end.removeBlock(pos, false);
        }
    }

    private static EnderDragon arena(ServerLevel end) {
        clear(end);
        for (var spike : SpikeFeature.getSpikesForLevel(end))
            Feature.END_SPIKE.place(new SpikeConfiguration(false, List.of(spike), null), end, end.getChunkSource().getGenerator(), RandomSource.create(), new BlockPos(spike.getCenterX(), 45, spike.getCenterZ()));
        EnderDragon dragon = EntityType.ENDER_DRAGON.create(end);
        dragon.setDragonFight(end.getDragonFight());
        dragon.getPhaseManager().setPhase(EnderDragonPhase.HOLDING_PATTERN);
        dragon.moveTo(0, 128, 0, 0, 0);
        end.addFreshEntity(dragon);
        return dragon;
    }

    private static CompanionEntity fighter(ServerLevel end, ServerPlayer player) {
        CompanionEntity c = AICompanionMod.COMPANION.get().create(end);
        c.moveTo(15.5, ground(end, 15, 12), 12.5);
        end.addFreshEntity(c);
        c.setOwnerId(player.getUUID());
        player.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(player);
        c.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        c.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
        c.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.IRON_LEGGINGS));
        c.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.IRON_BOOTS));
        c.setItem(0, new ItemStack(Items.COBBLESTONE, 64));
        c.setItem(1, new ItemStack(Items.COBBLESTONE, 64));
        c.setItem(2, new ItemStack(Items.DIAMOND_SWORD));
        c.setItem(3, new ItemStack(Items.DIAMOND_PICKAXE));
        c.setItem(4, new ItemStack(Items.COOKED_BEEF, 32));
        c.setItem(5, new ItemStack(Items.WATER_BUCKET));
        c.setFollowing(true);
        CompanionDragonArrows.setOn(c, false);
        return c;
    }
}
