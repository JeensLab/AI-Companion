package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionActionResult;
import dev.aicompanion.entity.CompanionAgenda;
import dev.aicompanion.entity.CompanionDanger;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.ticks.LevelTicks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

import static dev.aicompanion.gametest.CompanionMineArena.CENTER;
import static dev.aicompanion.gametest.CompanionMineArena.GROUND;
import static dev.aicompanion.gametest.CompanionMineArena.TIMEOUT;
import static dev.aicompanion.gametest.CompanionMineArena.mountain;
import static dev.aicompanion.gametest.CompanionMineArena.rig;

/**
 * A rescue holds his legs and outranks the melee goal (steps cut out of a pit, the walk back to his water, the run out of a fire, the way out of falling water):
 * a foe that hits him from arm's length is struck all the same, an ordinary blow, and the rescue goes on. With «Оценивать опасность» on (the default) and off.
 * With no sword or axe his pickaxe strikes, on a mine trip and on the diamond goal too.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionRescueBlowTests {
    private static final int PIT_DEPTH = 9, PLAYER_EAST = 11, ANSWER_WITHIN = 3 * 20, BLOW_EVERY = 20, SWORD_PACE = 12, FIRE = 300, WATCH = 40, CROWD = 16;
    private static final float PIT_ZOMBIE_HEALTH = 40, WEAK_BLOW = 1, WOUNDED = 4;

    private CompanionRescueBlowTests() { }

    /** Cutting steps with his pickaxe, an iron sword in the bag: a zombie that reaches him there is struck with the sword's own force, the pickaxe is back, and he gets out. */
    @GameTest(template = "marathon_cave", batch = "rescue_blow_pit", timeoutTicks = TIMEOUT, skyAccess = true)
    public static void aZombieOnHimWhileHeCutsStepsIsStruckAndTheStepsGoOn(GameTestHelper h) { pitFight(h, 1, false, false, false); }

    /** Two zombies on him: one blow at the sword's pace, never one for each. */
    @GameTest(template = "marathon_cave", batch = "rescue_blow_pit", timeoutTicks = TIMEOUT, skyAccess = true)
    public static void twoZombiesOnHimWhileHeCutsStepsGetOneBlowAtTheSwordsPace(GameTestHelper h) { pitFight(h, 2, false, false, false); }

    /** «Стоп» right after his first blow: the rescue ends, and the sword and the pickaxe are both still his. */
    @GameTest(template = "marathon_cave", batch = "rescue_blow_pit", timeoutTicks = TIMEOUT, skyAccess = true)
    public static void stopAfterABlowFromTheStepsLosesNeitherSwordNorPickaxe(GameTestHelper h) { pitFight(h, 1, true, false, false); }

    /** The setting on (the default), no mine trip: the blow does not call off the rescue for an ordinary fight, he strikes from the steps. */
    @GameTest(template = "marathon_cave", batch = "rescue_blow_pit", timeoutTicks = TIMEOUT, skyAccess = true)
    public static void withDangerSenseOnAZombieOnHimDoesNotCallOffTheStepsAndIsStruck(GameTestHelper h) { pitFight(h, 1, false, false, true); }

    /** The setting on, on a mine trip: he strikes from the steps there too. The trip is its flag alone. */
    @GameTest(template = "marathon_cave", batch = "rescue_blow_pit", timeoutTicks = TIMEOUT, skyAccess = true)
    public static void aZombieOnHimWhileHeCutsStepsOnAMineTripIsStruckWithDangerSenseOn(GameTestHelper h) { pitFight(h, 1, false, true, true); }

    private static void pitFight(GameTestHelper h, int foes, boolean stop, boolean trip, boolean dangerSense) {
        CompanionEntity c = pit(h);
        CompanionDanger.configure(c, dangerSense);
        var zombies = new ArrayList<Zombie>();
        float[] health = {0, 0};
        long[] firstBlow = {-1}, struck = {-1}, stopped = {-1};
        boolean[] rescuing = {false};
        int[] swords = {0}, pickaxes = {0};
        Item[] pickaxe = {null};
        h.onEachTick(() -> {
            h.assertTrue(c.isAlive(), "He died in the pit: health " + c.getHealth());
            boolean was = rescuing[0];
            rescuing[0] = running(c, "RecoverRouteGoal");
            if (zombies.isEmpty()) {
                // Once he is at it with the pickaxe in his hand: the blow has to change hands and give the pickaxe back.
                if (!rescuing[0] || !c.getMainHandItem().is(ItemTags.PICKAXES)) return;
                pickaxe[0] = c.getMainHandItem().getItem();
                if (trip) onAMineTrip(c);
                swords[0] = count(c, Items.IRON_SWORD);
                pickaxes[0] = count(c, pickaxe[0]);
                for (int i = 0; i < foes; i++) zombies.add(pitZombie(h, c, i));
                for (int i = 0; i < foes; i++) health[i] = zombies.get(i).getHealth();
                return;
            }
            if (firstBlow[0] < 0 && c.getLastHurtByMob() instanceof Zombie) firstBlow[0] = h.getTick();
            for (int i = 0; i < foes; i++) {
                float now = zombies.get(i).getHealth(), lost = health[i] - now;
                health[i] = now;
                if (lost <= 0 || !(was && rescuing[0])) continue;
                // An iron sword takes some five and a half through a zombie's armour, an iron pickaxe under four.
                h.assertTrue(lost > 4, "Struck for " + lost + ": not the sword's blow");
                h.assertTrue(struck[0] < 0 || h.getTick() - struck[0] >= SWORD_PACE, "Two blows " + (h.getTick() - struck[0]) + " ticks apart");
                struck[0] = h.getTick();
                if (c.getMainHandItem().is(pickaxe[0])) handsDamage(h, c);
            }
            if (firstBlow[0] >= 0 && struck[0] < 0) h.assertTrue(rescuing[0], "The rescue was dropped at the zombie's blow: " + c.getLastTaskResult());
            if (firstBlow[0] >= 0 && struck[0] < 0) h.assertTrue(h.getTick() - firstBlow[0] <= ANSWER_WITHIN,
                    "He took blows for " + ANSWER_WITHIN + " ticks without a stroke back: cutting steps " + rescuing[0] + ", hand " + c.getMainHandItem());
            if (struck[0] < 0) return;
            h.assertTrue(count(c, Items.IRON_SWORD) == swords[0] && count(c, pickaxe[0]) == pickaxes[0], "Lost a tool: " + c.getStoredItemsSummary() + " hand " + c.getMainHandItem());
            if (stop && stopped[0] < 0) {
                var owner = (ServerPlayer) h.getLevel().getPlayerByUUID(c.getOwnerId());
                h.assertTrue(CompanionEvents.executeAction(owner, "stop", "", 1).success(), "«Стоп» was not accepted");
                stopped[0] = h.getTick();
            }
            if (stopped[0] >= 0 && h.getTick() > stopped[0] + 2) h.assertTrue(!rescuing[0] && !c.isSelfRescuing(), "The rescue goes on after «стоп»");
        });
        h.succeedWhen(() -> {
            h.assertTrue(struck[0] >= 0, "He did not strike back from the steps: zombies " + zombies.size() + " first blow " + firstBlow[0]);
            if (stop) { h.assertTrue(h.getTick() - stopped[0] >= WATCH, "Watching after «стоп»"); return; }
            h.assertTrue(h.relativeVec(c.position()).y >= GROUND, "Not out of the pit yet, at " + h.relativePos(c.blockPosition()).toShortString() + " rescuing " + rescuing[0]);
        });
    }

    /** Only the pickaxe he digs with, the walls deepslate, a zombie on him all the way: its wear from the blows does not start the block over, and he gets out. */
    @GameTest(template = "marathon_cave", batch = "rescue_blow_pit", timeoutTicks = TIMEOUT, skyAccess = true)
    public static void withOnlyHisPickaxeAZombieOnHimAllTheWayDoesNotKeepHimInThePit(GameTestHelper h) {
        CompanionEntity c = pit(h);
        for (int x = CENTER - 6; x <= CENTER + 6; x++) for (int z = CENTER - 6; z <= CENTER + 6; z++) for (int y = GROUND - PIT_DEPTH; y <= GROUND; y++)
            if (h.getBlockState(new BlockPos(x, y, z)).is(Blocks.STONE)) h.setBlock(new BlockPos(x, y, z), Blocks.DEEPSLATE);
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (!c.getItem(slot).is(Items.TORCH)) c.setItem(slot, ItemStack.EMPTY);
        Follower foe = follower(h, c, EntityType.ZOMBIE, "RecoverRouteGoal", new Vec3(0, 0, .1));
        h.onEachTick(() -> c.setHealth(c.getMaxHealth()));
        h.succeedWhen(() -> {
            h.assertTrue(h.relativeVec(c.position()).y >= GROUND, "Not out of the pit, at " + h.relativePos(c.blockPosition()).toShortString() + ", blows " + foe.blows);
            h.assertTrue(foe.blows >= 3, "Hardly a blow struck: " + foe.blows);
            // Restarted at every blow no block broke till the pickaxe wore out, and he went on with bare hands.
            h.assertTrue(count(c, Items.STONE_PICKAXE) == 1, "Out only after the pickaxe wore out, blows " + foe.blows);
        });
    }

    /** One hit, standing by his water with his pickaxe out: the sword of the bag strikes, the pickaxe is in his hand with the pickaxe's own damage, and nothing else puts it there. */
    @GameTest(template = "tall_tree", batch = "rescue_blow", timeoutTicks = 400, skyAccess = true)
    public static void afterABlowHisHandAndItsDamageAreThePickaxesAgain(GameTestHelper h) { oneBlow(h, new ItemStack(Items.STONE_SWORD)); }

    /** The sword breaks on that blow: it is gone from what he says he carries, and the pickaxe is back. */
    @GameTest(template = "tall_tree", batch = "rescue_blow", timeoutTicks = 400, skyAccess = true)
    public static void aSwordThatBreaksOnTheBlowLeavesTheBagAndItsSummary(GameTestHelper h) {
        ItemStack sword = new ItemStack(Items.WOODEN_SWORD);
        sword.setDamageValue(sword.getMaxDamage() - 1);
        oneBlow(h, sword);
    }

    private static void oneBlow(GameTestHelper h, ItemStack sword) {
        cell(h, false);
        CompanionEntity c = flungFromHisWater(h, new Vec3(26.8, 1, 16.5), water -> { });
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_PICKAXE));
        c.setItem(1, sword);
        String name = sword.getHoverName().getString();
        boolean breaks = sword.getDamageValue() > 0;
        Follower foe = follower(h, c, EntityType.ZOMBIE, "FetchGoal", new Vec3(.7, 0, 0));
        foe.once = true;
        boolean[] checked = {false};
        h.runAfterDelay(1, () -> h.assertTrue(c.getStoredItemsSummary().contains(name), "The summary never had the sword: " + c.getStoredItemsSummary()));
        foe.atBlow = () -> {
            h.assertTrue(c.getMainHandItem().is(Items.IRON_PICKAXE) && c.getMainHandItem().getDamageValue() == 0, "In his hand: " + c.getMainHandItem());
            handsDamage(h, c);
            if (breaks) h.assertTrue(count(c, sword.getItem()) == 0 && !c.getStoredItemsSummary().contains(name), "The broken sword is still listed: " + c.getStoredItemsSummary());
            else h.assertTrue(count(c, Items.STONE_SWORD) == 1 && sword(c).getDamageValue() == 1, "Not the sword's blow: " + sword(c));
            checked[0] = true;
        };
        h.succeedWhen(() -> h.assertTrue(checked[0], "No blow yet, hits " + foe.hits));
    }

    /** A mine trip with only a pickaxe in the bag, no sword or axe: the zombie on his run out of a fire is struck with it. The trip is its flag alone. */
    @GameTest(template = "empty", batch = "rescue_blow", timeoutTicks = 200, skyAccess = true)
    public static void onAMineTripWithOnlyAPickaxeAZombieOnHimIsStruckWithIt(GameTestHelper h) { pickaxeOnly(h, true); }

    /** The same on the diamond goal. */
    @GameTest(template = "empty", batch = "rescue_blow", timeoutTicks = 200, skyAccess = true)
    public static void onTheDiamondGoalWithOnlyAPickaxeAZombieOnHimIsStruckWithIt(GameTestHelper h) { pickaxeOnly(h, false); }

    private static void pickaxeOnly(GameTestHelper h, boolean trip) {
        CompanionEntity c = fireScene(h);
        c.setItem(0, new ItemStack(Items.STONE_PICKAXE));
        var owner = (ServerPlayer) h.getLevel().getPlayerByUUID(c.getOwnerId());
        if (trip) onAMineTrip(c);
        else {
            var accepted = CompanionEvents.executeAction(owner, "pursue_goal", "find_diamonds", 1);
            h.assertTrue(accepted.status() == CompanionActionResult.Status.ACCEPTED, "Goal not accepted: " + accepted.message());
        }
        Follower foe = follower(h, c, EntityType.ZOMBIE, "CompanionExtinguish", new Vec3(0, 0, .9));
        foe.atBlow = () -> {
            var goal = CompanionAgenda.goal(h.getLevel().getServer(), owner.getUUID());
            h.assertTrue(trip || goal != null && (goal.state() == CompanionAgenda.State.ACTIVE || goal.state() == CompanionAgenda.State.PAUSED_DANGER),
                    "The goal is not his work at the blow: " + (goal == null ? null : goal.state()));
            int worn = 0;
            if (c.getMainHandItem().is(Items.STONE_PICKAXE)) worn = c.getMainHandItem().getDamageValue();
            for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(Items.STONE_PICKAXE)) worn = c.getItem(slot).getDamageValue();
            h.assertTrue(count(c, Items.STONE_PICKAXE) == 1 && worn > 0, "Not the pickaxe's blow: wear " + worn + ", hand " + c.getMainHandItem());
        };
        h.succeedWhen(() -> h.assertTrue(foe.blows > 0, "He did not strike the zombie with his pickaxe, hits " + foe.hits));
    }

    private static ItemStack sword(CompanionEntity c) {
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(Items.STONE_SWORD)) return c.getItem(slot);
        return ItemStack.EMPTY;
    }

    /** The damage he strikes with is that of the item in his hand, not of the weapon lent for a blow. */
    private static void handsDamage(GameTestHelper h, CompanionEntity c) {
        double[] expected = {c.getAttributeBaseValue(Attributes.ATTACK_DAMAGE)};
        c.getMainHandItem().forEachModifier(EquipmentSlot.MAINHAND, (attribute, modifier) -> { if (attribute.equals(Attributes.ATTACK_DAMAGE)) expected[0] += modifier.amount(); });
        h.assertTrue(Math.abs(c.getAttributeValue(Attributes.ATTACK_DAMAGE) - expected[0]) < .01,
                "Attack damage " + c.getAttributeValue(Attributes.ATTACK_DAMAGE) + " with " + c.getMainHandItem() + " in hand, its own is " + expected[0]);
    }

    /** The mine trip's flag set by hand: the trip itself is not run here. */
    private static void onAMineTrip(CompanionEntity c) {
        try {
            var work = CompanionEntity.class.getDeclaredField("work");
            work.setAccessible(true);
            var expedition = work.getType().getDeclaredField("expedition");
            expedition.setAccessible(true);
            var active = expedition.getType().getDeclaredField("active");
            active.setAccessible(true);
            active.setBoolean(expedition.get(work.get(c)), true);
        } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }

    /** On fire and running to the water with no bucket, a zombie at his heels: it is struck on the way, and the fire is out in time. */
    @GameTest(template = "empty", batch = "rescue_blow", timeoutTicks = 200, skyAccess = true)
    public static void aZombieOnHimWhileHeRunsOutOfAFireIsStruck(GameTestHelper h) { outOfAFire(h, false); }

    /** The same with «Оценивать опасность» on and he wounded: in a danger, and a foe on him is still answered. */
    @GameTest(template = "empty", batch = "rescue_blow", timeoutTicks = 200, skyAccess = true)
    public static void inDangerAZombieOnHimWhileHeRunsOutOfAFireIsStruck(GameTestHelper h) { outOfAFire(h, true); }

    /** Sixteen zombies in sight, twice his gear and more, one of them on him: no blow, and he runs on out of the fire. */
    @GameTest(template = "empty", batch = "rescue_blow", timeoutTicks = 200, skyAccess = true)
    public static void aCrowdTwiceHisGearIsNotStruckOnTheRunOutOfAFire(GameTestHelper h) {
        CompanionEntity c = fireScene(h);
        CompanionDanger.configure(c, true);
        for (int i = 0; i < CROWD; i++) {
            var other = h.spawn(EntityType.ZOMBIE, new BlockPos(2 + i, 1, 13));
            other.setNoAi(true);
            other.setPersistenceRequired();
            other.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, MobEffectInstance.INFINITE_DURATION));
        }
        Follower foe = follower(h, c, EntityType.ZOMBIE, "CompanionExtinguish", new Vec3(0, 0, .9));
        h.onEachTick(() -> h.assertTrue(foe.blows == 0, "Struck in a crowd: " + java.util.Arrays.toString(CompanionDanger.scales(c))));
        h.succeedWhen(() -> {
            h.assertTrue(h.getTick() > 2 && !c.isOnFire() && foe.hits >= 1, "Still on fire, or never hit: " + foe.hits);
            h.assertTrue(CompanionDanger.scales(c)[1] >= 2 * CompanionDanger.scales(c)[0], "The crowd is not twice his gear: " + java.util.Arrays.toString(CompanionDanger.scales(c)));
        });
    }

    private static CompanionEntity fireScene(GameTestHelper h) {
        floor(h);
        for (int x = 12; x < 14; x++) for (int z = 5; z < 8; z++) h.setBlock(x, 0, z, Blocks.WATER);
        CompanionEntity c = spawn(h, 6.5, 1, 6.5);
        h.runAfterDelay(2, () -> c.setRemainingFireTicks(FIRE));
        return c;
    }

    private static void outOfAFire(GameTestHelper h, boolean wounded) {
        CompanionEntity c = fireScene(h);
        Follower foe = follower(h, c, EntityType.ZOMBIE, "CompanionExtinguish", new Vec3(0, 0, .9));
        if (wounded) wound(c, foe);
        h.succeedWhen(() -> {
            h.assertTrue(h.getTick() > 2 && !c.isOnFire(), "Still on fire at " + h.relativePos(c.blockPosition()).toShortString());
            h.assertTrue(foe.blows > 0, "He did not strike the zombie on his run out of the fire");
            if (wounded) inDanger(h, c);
        });
    }

    /** On his way back to his water a zombie at his heels is struck. */
    @GameTest(template = "tall_tree", batch = "rescue_blow", timeoutTicks = 400, skyAccess = true)
    public static void aZombieOnHimOnTheWayBackToHisWaterIsStruck(GameTestHelper h) { backToHisWater(h, false); }

    @GameTest(template = "tall_tree", batch = "rescue_blow", timeoutTicks = 400, skyAccess = true)
    public static void inDangerAZombieOnHimOnTheWayBackToHisWaterIsStruck(GameTestHelper h) { backToHisWater(h, true); }

    private static void backToHisWater(GameTestHelper h, boolean wounded) {
        floor(h);
        CompanionEntity c = flungFromHisWater(h, new Vec3(26.5, 1, 16.5), water -> { });
        Follower foe = follower(h, c, EntityType.ZOMBIE, "FetchGoal", new Vec3(0, 0, .9));
        if (wounded) wound(c, foe);
        h.succeedWhen(() -> {
            h.assertTrue(count(c, Items.WATER_BUCKET) == 1, "His water is not back: " + c.getStoredItemsSummary());
            h.assertTrue(foe.blows > 0, "He did not strike the zombie on his way to his water");
            if (wounded) inDanger(h, c);
        });
    }

    /** Shut in a glass cell with no way to his water, the zombie beside him in the open: struck. */
    @GameTest(template = "tall_tree", batch = "rescue_blow", timeoutTicks = 400, skyAccess = true)
    public static void aZombieInHisCellWithHimIsStruck(GameTestHelper h) { inACell(h, EntityType.ZOMBIE, false, false); }

    @GameTest(template = "tall_tree", batch = "rescue_blow", timeoutTicks = 400, skyAccess = true)
    public static void inDangerAZombieInHisCellWithHimIsStruck(GameTestHelper h) { inACell(h, EntityType.ZOMBIE, false, true); }

    /** The same zombie the other side of a pane, within an arm's length: no blow through it. */
    @GameTest(template = "tall_tree", batch = "rescue_blow", timeoutTicks = 400, skyAccess = true)
    public static void aZombieBehindAPaneIsNotStruckThroughIt(GameTestHelper h) { inACell(h, EntityType.ZOMBIE, true, false); }

    /** A zombie villager being cured is somebody's: he does not strike it, whatever it does to him. */
    @GameTest(template = "tall_tree", batch = "rescue_blow", timeoutTicks = 400, skyAccess = true)
    public static void aVillagerBeingCuredIsNotStruckFromARescue(GameTestHelper h) { inACell(h, EntityType.ZOMBIE_VILLAGER, false, false); }

    /** A creeper is left to its own rules. */
    @GameTest(template = "tall_tree", batch = "rescue_blow", timeoutTicks = 400, skyAccess = true)
    public static void aCreeperIsNotStruckFromARescue(GameTestHelper h) { inACell(h, EntityType.CREEPER, false, false); }

    /** The player's own wolf, set on him: not struck. */
    @GameTest(template = "tall_tree", batch = "rescue_blow", timeoutTicks = 400, skyAccess = true)
    public static void thePlayersWolfIsNotStruckFromARescue(GameTestHelper h) { inACell(h, EntityType.WOLF, false, false); }

    private static void cell(GameTestHelper h, boolean pane) {
        floor(h);
        BlockState bars = Blocks.GLASS_PANE.defaultBlockState().setValue(IronBarsBlock.NORTH, true).setValue(IronBarsBlock.SOUTH, true);
        boolean open = !pane;
        // The cell at x 26: glass round it, and to the east either nothing (to x 27) or the pane, with glass beyond.
        for (int y = 1; y <= 2; y++) {
            for (int x = 25; x <= 28; x++) { h.setBlock(new BlockPos(x, y, 15), Blocks.GLASS); h.setBlock(new BlockPos(x, y, 17), Blocks.GLASS); }
            h.setBlock(new BlockPos(25, y, 16), Blocks.GLASS);
            h.setBlock(new BlockPos(28, y, 16), Blocks.GLASS);
            h.setBlock(new BlockPos(27, y, 16), open ? Blocks.AIR.defaultBlockState() : bars);
        }
        for (int x = 25; x <= 28; x++) for (int z = 15; z <= 17; z++) h.setBlock(new BlockPos(x, 3, z), Blocks.GLASS);
    }

    private static void inACell(GameTestHelper h, EntityType<? extends Mob> type, boolean pane, boolean wounded) {
        cell(h, pane);
        CompanionEntity c = flungFromHisWater(h, new Vec3(26.8, 1, 16.5), water -> { });
        Follower foe = follower(h, c, type, "FetchGoal", new Vec3(pane ? 1.0 : .7, 0, 0));
        if (type == EntityType.ZOMBIE_VILLAGER) foe.mob.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, MobEffectInstance.INFINITE_DURATION));
        if (foe.mob instanceof Wolf wolf) {
            wolf.tame((ServerPlayer) h.getLevel().getPlayerByUUID(c.getOwnerId()));
            h.onEachTick(() -> wolf.setTarget(c));
        }
        if (wounded) wound(c, foe);
        boolean spared = pane || type != EntityType.ZOMBIE;
        if (spared) h.onEachTick(() -> h.assertTrue(foe.blows == 0, "Struck the " + type.toShortString()));
        h.succeedWhen(() -> {
            h.assertTrue(foe.hits >= (spared ? 2 : 1), "Not hit by it yet: " + foe.hits);
            if (!spared) h.assertTrue(foe.blows > 0, "He did not strike the zombie beside him");
            if (wounded) inDanger(h, c);
        });
    }

    /** Treading in a fall of water with a way out to one side, a zombie with him: struck on the way out. */
    @GameTest(template = "tall_tree", batch = "rescue_blow", timeoutTicks = 600)
    public static void aZombieOnHimOnTheWayOutOfAWaterfallIsStruck(GameTestHelper h) { outOfAWaterfall(h, false); }

    @GameTest(template = "tall_tree", batch = "rescue_blow", timeoutTicks = 600)
    public static void inDangerAZombieOnHimOnTheWayOutOfAWaterfallIsStruck(GameTestHelper h) { outOfAWaterfall(h, true); }

    private static void outOfAWaterfall(GameTestHelper h, boolean wounded) {
        // The fall of CompanionSwimTests with its way out at the top: a shut shaft of falling water, a gap in its wall over the plateau.
        for (int x = 8; x <= 24; x++) for (int z = 12; z <= 20; z++) for (int y = 0; y <= 16; y++) {
            boolean shaft = x == 12 && z == 16, side = Math.abs(x - 12) + Math.abs(z - 16) == 1, gap = x == 13 && z == 16 && y >= 12 && y <= 14;
            BlockState block = y <= 11 && !(shaft && y >= 1) ? Blocks.STONE.defaultBlockState()
                    : shaft && y >= 1 && y <= 14 ? Fluids.FLOWING_WATER.getFlowing(8, true).createLegacyBlock()
                    : side && !gap ? Blocks.STONE.defaultBlockState() : Blocks.AIR.defaultBlockState();
            h.setBlock(new BlockPos(x, y, z), block);
        }
        ((LevelTicks<Fluid>) h.getLevel().getFluidTicks()).clearArea(BoundingBox.fromCorners(h.absolutePos(new BlockPos(8, 0, 12)), h.absolutePos(new BlockPos(24, 16, 20))));
        CompanionEntity c = spawn(h, 12.5, 7, 16.5);
        var owner = (ServerPlayer) h.getLevel().getPlayerByUUID(c.getOwnerId());
        var at = h.absoluteVec(new Vec3(17.5, 1, 16.5));
        owner.teleportTo(at.x, at.y, at.z);
        h.assertTrue(CompanionEvents.executeAction(owner, "come", "", 1).success(), "The order was not accepted");
        Follower foe = follower(h, c, EntityType.ZOMBIE, "CompanionWaterExit", new Vec3(.6, 0, 0));
        if (wounded) wound(c, foe);
        h.succeedWhen(() -> {
            h.assertTrue(foe.blows > 0, "He did not strike the zombie on his way out of the fall, hits " + foe.hits + ", he at " + h.relativeVec(c.position()));
            if (wounded) inDanger(h, c);
        });
    }

    /**
     * A zombie with no mind of its own, held at {@code off} from him, that hits him once a second while the named rescue has his legs (the run would leave a walking one behind);
     * {@code blows} counts what he lands on it while the rescue goes on.
     */
    private static final class Follower {
        Mob mob;
        int hits, blows;
        /** One hit alone, a tick after the game's ten-tick look for a weapon, so that nothing but the blow moves his hand before {@link #atBlow}. */
        boolean once, wounded;
        Runnable atBlow;
    }

    /** The setting on and him down to a few hearts while the rescue goes: one zombie is a danger then, no crowd twice his gear. */
    private static void wound(CompanionEntity c, Follower foe) {
        CompanionDanger.configure(c, true);
        foe.wounded = true;
    }

    private static void inDanger(GameTestHelper h, CompanionEntity c) {
        double[] scales = CompanionDanger.scales(c);
        h.assertTrue(scales[1] > scales[0], "No danger here: the scene proves nothing " + java.util.Arrays.toString(scales));
    }

    private static Follower follower(GameTestHelper h, CompanionEntity c, EntityType<? extends Mob> type, String rescue, Vec3 off) {
        var foe = new Follower();
        Mob zombie = h.spawn(type, new BlockPos(2, 1, 2));
        foe.mob = zombie;
        zombie.setNoAi(true);
        zombie.setNoGravity(true);
        zombie.setPersistenceRequired();
        zombie.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, MobEffectInstance.INFINITE_DURATION));
        zombie.moveTo(h.absoluteVec(new Vec3(2.5, 8, 2.5)));
        c.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        boolean[] ran = {false};
        long[] next = {0};
        float[] health = {zombie.getHealth()};
        h.onEachTick(() -> {
            float now = zombie.getHealth();
            // His blow only: water and stone he is held in may hurt it too.
            var source = zombie.getLastDamageSource();
            if (now < health[0] && ran[0] && running(c, rescue) && source != null && source.getEntity() == c) {
                foe.blows++;
                if (foe.atBlow != null) foe.atBlow.run();
            }
            zombie.setHealth(zombie.getMaxHealth());
            health[0] = zombie.getHealth();
            ran[0] = running(c, rescue);
            if (!ran[0]) { zombie.moveTo(h.absoluteVec(new Vec3(2.5, 8, 2.5))); return; }
            zombie.moveTo(c.getX() + off.x, c.getY() + off.y, c.getZ() + off.z);
            if (foe.wounded) c.setHealth(WOUNDED);
            if (foe.once && (foe.hits > 0 || c.tickCount % 10 != 1)) return;
            if (h.getTick() >= next[0] && c.hurt(h.getLevel().damageSources().mobAttack(zombie), .5F)) {
                foe.hits++;
                next[0] = h.getTick() + BLOW_EVERY;
            }
        });
        return foe;
    }

    /** He falls onto his water bucket and, the tick he pours, is set down at {@code away}: out of its reach, so he walks back for it. */
    private static CompanionEntity flungFromHisWater(GameTestHelper h, Vec3 away, java.util.function.Consumer<BlockPos> then) {
        CompanionEntity c = spawn(h, 16.5, 31, 16.5);
        c.setItem(0, new ItemStack(Items.WATER_BUCKET));
        boolean[] done = {false};
        h.onEachTick(() -> {
            if (done[0] || count(c, Items.BUCKET) == 0) return;
            for (BlockPos pos : BlockPos.betweenClosed(0, 1, 0, 31, 4, 31)) {
                if (!h.getLevel().getFluidState(h.absolutePos(pos)).is(net.minecraft.tags.FluidTags.WATER)) continue;
                done[0] = true;
                var at = h.absoluteVec(away);
                c.teleportTo(at.x, at.y, at.z);
                c.setDeltaMovement(Vec3.ZERO);
                c.resetFallDistance();
                then.accept(pos.immutable());
                return;
            }
        });
        return c;
    }

    /** Whether the goal of this name has its turn. The goals of a mob are the game's own and closed to a test. */
    private static boolean running(CompanionEntity c, String name) {
        try {
            var field = Mob.class.getDeclaredField("goalSelector");
            field.setAccessible(true);
            return ((GoalSelector) field.get(c)).getAvailableGoals().stream().anyMatch(goal -> goal.isRunning() && goal.getGoal().getClass().getSimpleName().equals(name));
        } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }

    private static Zombie pitZombie(GameTestHelper h, CompanionEntity c, int i) {
        Vec3 at = c.position();
        Zombie zombie = h.spawn(EntityType.ZOMBIE, h.relativePos(c.blockPosition()));
        zombie.moveTo(at.x, at.y, at.z + (i == 0 ? .1 : -.1));
        zombie.setPersistenceRequired();
        zombie.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, MobEffectInstance.INFINITE_DURATION));
        zombie.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(WEAK_BLOW);
        zombie.getAttribute(Attributes.MAX_HEALTH).setBaseValue(PIT_ZOMBIE_HEALTH);
        zombie.setHealth(PIT_ZOMBIE_HEALTH);
        zombie.setTarget(c);
        return zombie;
    }

    /** The pit of CompanionDangerStairsTests with danger sense off: three wide, nine deep, an iron sword in his hand, the player on the turf ten blocks off. */
    private static CompanionEntity pit(GameTestHelper h) {
        mountain(h, false);
        for (int x = CENTER - 1; x <= CENTER + 1; x++) for (int z = CENTER - 1; z <= CENTER + 1; z++) for (int y = GROUND - PIT_DEPTH + 1; y <= GROUND; y++) h.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        CompanionEntity c = rig(h);
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        c.setFollowing(true);
        CompanionDanger.configure(c, false);
        BlockPos floor = h.absolutePos(new BlockPos(CENTER, GROUND - PIT_DEPTH + 1, CENTER)), owner = h.absolutePos(new BlockPos(CENTER + PLAYER_EAST, GROUND + 1, CENTER));
        c.teleportTo(floor.getX() + .5, floor.getY(), floor.getZ() + .5);
        h.getLevel().getPlayerByUUID(c.getOwnerId()).teleportTo(owner.getX() + .5, owner.getY(), owner.getZ() + .5);
        return c;
    }

    private static void floor(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(x, 0, z, Blocks.STONE);
    }

    private static int count(CompanionEntity c, Item item) {
        int count = c.getMainHandItem().is(item) ? c.getMainHandItem().getCount() : 0;
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(item)) count += c.getItem(slot).getCount();
        return count;
    }

    private static CompanionEntity spawn(GameTestHelper h, double x, double y, double z) {
        CompanionEntity companion = h.spawn(AICompanionMod.COMPANION.get(), new Vec3(x, y, z));
        var owner = h.makeMockServerPlayerInLevel();
        var at = h.absoluteVec(new Vec3(1.5, 1, 1.5));
        owner.teleportTo(at.x, at.y, at.z);
        companion.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        return companion;
    }
}
