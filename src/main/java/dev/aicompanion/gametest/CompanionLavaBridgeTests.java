package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Stream 29.11 (#263): the player stood across lava two blocks wide, with no way round, and the companion only said «Не могу пройти
 * к тебе». A player puts a block or two from the bag into the lava and walks over: so does he, if his bag has enough of them.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionLavaBridgeTests {
    /** The lava runs across the whole arena at x 15..16, level with the ground (y 5); walls at z 0 and 31 leave no way round. */
    private static CompanionEntity lavaBetween(GameTestHelper h, int cobblestone) { return lavaBetween(h, cobblestone, Blocks.STONE); }

    /** {@code bank}: the top layer of the ground (y 5) on both sides of the lava. */
    private static CompanionEntity lavaBetween(GameTestHelper h, int cobblestone, Block bank) {
        box(h, 0, 0, 0, 31, 14, 31, Blocks.AIR);
        box(h, 0, 0, 0, 31, 1, 31, Blocks.BEDROCK);
        box(h, 0, 2, 0, 31, 5, 31, Blocks.STONE);
        box(h, 0, 5, 1, 31, 5, 30, bank);
        box(h, 0, 6, 0, 31, 9, 0, Blocks.STONE);
        box(h, 0, 6, 31, 31, 9, 31, Blocks.STONE);
        box(h, 15, 3, 1, 16, 5, 30, Blocks.LAVA);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), 8, 6, 15);
        var owner = h.makeMockServerPlayerInLevel();
        c.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        BlockPos stand = h.absolutePos(new BlockPos(24, 6, 15));
        owner.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        owner.setOnGround(true);
        if (cobblestone > 0) c.setItem(0, new ItemStack(Items.COBBLESTONE, cobblestone));
        c.setFollowing(true);
        return c;
    }

    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void lavaTwoBlocksWideIsBridgedWithCobblestoneFromTheBag(GameTestHelper h) { bridged(h, lavaBetween(h, 5)); }

    /** Review 29.11: on soul sand (a floor under a whole block, the Nether's lava shores) the route's node is a block over his cell. */
    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void lavaBetweenSoulSandShoresIsBridgedToo(GameTestHelper h) { bridged(h, lavaBetween(h, 5, Blocks.SOUL_SAND)); }

    private static void bridged(GameTestHelper h, CompanionEntity c) {
        float health = c.getHealth();
        h.onEachTick(() -> h.assertTrue(c.getHealth() >= health && !c.isOnFire() && !c.isInLava(), "Hurt by the lava at " + h.relativePos(c.blockPosition()).toShortString()));
        h.succeedWhen(() -> {
            h.assertTrue(c.distanceToSqr(owner(h, c)) <= 16, "Not across: at " + h.relativePos(c.blockPosition()).toShortString());
            h.assertTrue(count(c) == 3, "Cobblestone left in the bag: " + count(c) + ", not 3");
            h.assertTrue(placed(h) == 2, "Cobblestone in the lava: " + placed(h) + ", not 2");
        });
    }

    /**
     * Two cells of lava and one block: no half a bridge, nothing spent; he stays on his side and asks for blocks. Given one more, he
     * bridges the lava, though the player has not moved (in game 29.11: he waited for the player to move).
     */
    @GameTest(template = "tall_tree", timeoutTicks = 700)
    public static void tooFewBlocksForTheLavaAreNotSpent(GameTestHelper h) {
        CompanionEntity c = lavaBetween(h, 1);
        h.runAtTickTime(300, () -> {
            h.assertTrue(c.distanceToSqr(owner(h, c)) > 81, "Crossed the lava: at " + h.relativePos(c.blockPosition()).toShortString());
            h.assertTrue(count(c) == 1 && placed(h) == 0, "A block was spent: " + count(c) + " in the bag, " + placed(h) + " in the lava");
            h.assertTrue(c.autonomyLine().contains("между нами лава. Дай пару булыжников"), "Not asked for blocks: " + c.autonomyLine());
            c.setItem(1, new ItemStack(Items.COBBLESTONE));
            h.succeedWhen(() -> {
                h.assertTrue(c.distanceToSqr(owner(h, c)) <= 16, "Not across with the block given: at " + h.relativePos(c.blockPosition()).toShortString());
                h.assertTrue(count(c) == 0 && placed(h) == 2, "Not a bridge of both blocks: " + count(c) + " in the bag, " + placed(h) + " in the lava");
            });
        });
    }

    /** Ticket 68: an empty bag, and dirt on his side: he does not ask, he digs the two blocks away from the lava, lays them and is over. */
    @GameTest(template = "tall_tree", timeoutTicks = 1200)
    public static void theBlocksForTheBridgeAreDugByHimself(GameTestHelper h) {
        CompanionEntity c = lavaBetween(h, 0, Blocks.DIRT);
        var said = new java.util.ArrayList<String>();
        h.onEachTick(() -> {
            if (!said.contains(c.autonomyLine())) said.add(c.autonomyLine());
            h.assertTrue(!c.isOnFire() && !c.isInLava(), "In the lava at " + h.relativePos(c.blockPosition()).toShortString());
        });
        h.succeedWhen(() -> {
            h.assertTrue(c.distanceToSqr(owner(h, c)) <= 16, "Not across: at " + h.relativePos(c.blockPosition()).toShortString() + ", said " + said);
            h.assertTrue(said.contains("Между нами лава — накопаю земли на мостик."), "Not told what he digs for: " + said);
            int laid = 0;
            for (int x = 15; x <= 16; x++) for (int z = 1; z <= 30; z++) if (h.getBlockState(new BlockPos(x, 5, z)).is(Blocks.DIRT)) laid++;
            h.assertTrue(laid == 2, "Dirt in the lava: " + laid + ", not 2");
        });
    }

    /**
     * The switch «Мостик через лаву» off: five blocks in the bag, and the lava stays no way, as before the bridge: none is laid, he stays on his
     * side and says only that there is no way (no word asking for blocks). Without the check of the switch he lays two and crosses.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void switchedOffTheLavaIsNotBridged(GameTestHelper h) {
        CompanionEntity c = lavaBetween(h, 5);
        c.setLavaBridge(false);
        h.onEachTick(() -> h.assertTrue(count(c) == 5 && placed(h) == 0, "A bridge was laid with the switch off: " + count(c) + " in the bag, " + placed(h) + " in the lava"));
        h.runAtTickTime(300, () -> {
            h.assertTrue(c.distanceToSqr(owner(h, c)) > 81, "Crossed the lava: at " + h.relativePos(c.blockPosition()).toShortString());
            h.assertTrue(c.autonomyLine().contains("Не могу пройти к тебе. Подожду"), "Not told there is no way: " + c.autonomyLine());
            h.succeed();
        });
    }

    private static net.minecraft.server.level.ServerPlayer owner(GameTestHelper h, CompanionEntity c) {
        return h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
    }

    private static int count(CompanionEntity c) {
        int n = 0;
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(Items.COBBLESTONE)) n += c.getItem(slot).getCount();
        return n;
    }

    private static int placed(GameTestHelper h) {
        int n = 0;
        for (int x = 15; x <= 16; x++) for (int z = 1; z <= 30; z++) if (h.getBlockState(new BlockPos(x, 5, z)).is(Blocks.COBBLESTONE)) n++;
        return n;
    }

    private static void box(GameTestHelper h, int x1, int y1, int z1, int x2, int y2, int z2, Block block) {
        for (int x = x1; x <= x2; x++) for (int y = y1; y <= y2; y++) for (int z = z1; z <= z2; z++) h.setBlock(new BlockPos(x, y, z), block);
    }
}
