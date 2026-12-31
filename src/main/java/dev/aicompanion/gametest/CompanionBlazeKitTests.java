package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionAgenda;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Blaze;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.concurrent.atomic.AtomicInteger;

/** In game 31.12 the dragon goal sent him to the blazes with no bow and the last berries eaten: burned twice in half a minute, sent again after each. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionBlazeKitTests {
    private static final String BATCH = "blaze_kit_for_the_goal";
    private static final AtomicInteger BOXES = new AtomicInteger();

    private CompanionBlazeKitTests() { }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 3000)
    public static void withNoBowTheGoalSendsHimToNoBlazes(GameTestHelper h) {
        without(h, 7, new ItemStack(Items.BOW), "На ифритов без лука не полезу: дай лук.");
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 3000)
    public static void withNoArrowsTheGoalSendsHimToNoBlazes(GameTestHelper h) {
        without(h, 8, new ItemStack(Items.ARROW, 64), "На ифритов без стрел не полезу: дай стрелы.");
    }

    /** Berries are left him: no meal; the meat he is given is raw, as a player may give it. */
    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 3000)
    public static void withNoFoodTheGoalSendsHimToNoBlazes(GameTestHelper h) {
        without(h, 3, new ItemStack(Items.BEEF, 24), "На ифритов без еды не полезу: дай мясо.");
    }

    /** Blazes about and one thing missing: he says so once and does not go; given it he goes; it is gone in the middle of the hunt, and the hunt ends till he has it again. */
    private static void without(GameTestHelper h, int slot, ItemStack thing, String words) {
        var nether = h.getLevel().getServer().getLevel(Level.NETHER);
        BlockPos base = new BlockPos(4032 + 128 * BOXES.getAndIncrement(), 150, 4128);
        CompanionDragonGoalTests.box(nether, base);
        var home = new ChunkPos(base);
        for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) nether.getChunk(home.x + x, home.z + z);
        CompanionDragonGoalTests.Scene[] made = {null};
        long[] step = {0, 0, 0, -1};
        h.onEachTick(() -> {
            if (made[0] == null) {
                if (!nether.isPositionEntityTicking(base) || !nether.areEntitiesLoaded(home.toLong())) return;
                var s = made[0] = CompanionDragonGoalTests.in(h, nether, base);
                s.kit();
                s.c().setItem(20, new ItemStack(Items.GLOW_BERRIES, 8)); s.c().setItem(9, new ItemStack(Items.ENDER_PEARL, 15));
                s.c().setItem(slot, ItemStack.EMPTY);
                CompanionDragonGoalTests.fortress(nether, base);
                s.start();
                step[1] = h.getTick();
                return;
            }
            var s = made[0];
            var blazes = nether.getEntitiesOfClass(Blaze.class, new AABB(base).expandTowards(16, 10, 16), Entity::isAlive);
            // While he fights for himself the goal waits. Given the thing, he has a lull each three seconds, and they come right before the goal looks about.
            int beat = h.getLevel().getServer().getTickCount() % 60;
            boolean lull = step[0] % 2 == 1 && !CompanionAgenda.running(s.p().getUUID());
            if (lull && beat == 20) blazes.forEach(Entity::discard);
            if (blazes.size() < 3 && (!lull || beat == 59)) {
                for (int i = blazes.size(); i < 3; i++) CompanionDragonGoalTests.blaze(nether, base, i);
                nether.getEntitiesOfClass(Blaze.class, new AABB(base).expandTowards(16, 10, 16)).forEach(blaze -> blaze.setHealth(blaze.getMaxHealth()));
            }
            if (s.c().autonomyLine().equals(words) && s.c().autonomyLineSerial() != step[3]) { step[2]++; step[3] = s.c().autonomyLineSerial(); }
            // He answers those about him as ever: he may shoot all he has, or have the rods, before the goal sends him.
            if (slot != 8) s.c().setItem(8, new ItemStack(Items.ARROW, 64));
            nether.getEntitiesOfClass(ItemEntity.class, new AABB(base).inflate(16)).forEach(Entity::discard);
            boolean hunts = s.c().hasActiveWorkOrder() && CompanionAgenda.running(s.p().getUUID());
            long since = h.getTick() - step[1];
            if (step[0] == 0) {
                h.assertTrue(!hunts, "Sent to the blazes without " + thing + ": " + s.told());
                if (since < 300) return;
                h.assertTrue(step[2] == 1, "Said " + step[2] + " times: " + s.c().autonomyLine());
                s.c().setItem(slot, thing.copy());
                step[0] = 1; step[1] = h.getTick();
            } else if (step[0] == 1 && hunts) {
                h.assertTrue(since <= 600, "Given it, he set out after " + since);
                for (int i = 0; i < s.c().getContainerSize(); i++) if (s.c().getItem(i).is(thing.getItem())) s.c().setItem(i, ItemStack.EMPTY);
                if (s.c().getMainHandItem().is(thing.getItem())) s.c().setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                step[0] = 2; step[1] = h.getTick();
            } else if (step[0] == 2 && since >= 100) {
                h.assertTrue(!hunts, "It is gone and he hunts on: " + s.told());
                if (since < 400) return;
                s.c().setItem(slot, thing.copy());
                step[0] = 3; step[1] = h.getTick();
            } else if (step[0] == 3) {
                // The rest after a hunt that failed is a minute, 800 ticks of it are left.
                h.assertTrue(since <= 600, "Given it again, he does not go: " + s.told());
                if (hunts) step[0] = 4;
            }
        });
        h.succeedWhen(() -> {
            h.assertTrue(step[0] == 4, "Step " + step[0] + ": " + (made[0] == null ? "not loaded" : made[0].told()));
            h.assertTrue(step[2] == 2, "Said " + step[2] + " times: " + made[0].c().autonomyLine());
            h.assertTrue(made[0].goal().state() != CompanionAgenda.State.BLOCKED, "The goal stopped: " + made[0].told());
            made[0].leave(h);
            nether.setChunkForced(home.x, home.z, false);
        });
    }
}
