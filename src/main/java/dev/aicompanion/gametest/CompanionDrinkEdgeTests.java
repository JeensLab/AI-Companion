package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionDrinking;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The angles of drinking by himself (issue 312): which foe counts, which water, the switch, the player's potion, a full bag, the mine, TNT. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionDrinkEdgeTests {
    /** A phantom is after him: at nine health he keeps the bottle, at eight he drinks. */
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void aPhantomIsAFoeAtEightHealthNotAtNine(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        c.setItem(0, potion(Potions.HEALING));
        c.setHealth(9);
        foe(h, EntityType.PHANTOM, 11, 3).setTarget(c);
        h.runAfterDelay(40, () -> {
            h.assertTrue(count(c, Items.POTION) == 1, "Drunk at nine health");
            c.setHealth(8);
            h.succeedWhen(() -> h.assertTrue(count(c, Items.GLASS_BOTTLE) == 1, "Not drunk at eight health by a phantom"));
        });
    }

    /** A shulker that is after the player counts as much as one after him. */
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void aShulkerAfterThePlayerIsAFoe(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        c.setItem(0, potion(Potions.HEALING));
        c.setHealth(6);
        foe(h, EntityType.SHULKER, 12, 1).setTarget(owner(h, c));
        h.succeedWhen(() -> h.assertTrue(count(c, Items.GLASS_BOTTLE) == 1, "Not drunk by a shulker"));
    }

    /** A ghast that has just hurt him, with no target of its own left. */
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void aGhastThatHurtHimIsAFoe(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        c.setItem(0, potion(Potions.HEALING));
        c.setHealth(6);
        c.setLastHurtByMob(foe(h, EntityType.GHAST, 12, 2));
        h.succeedWhen(() -> h.assertTrue(count(c, Items.GLASS_BOTTLE) == 1, "Not drunk by a ghast"));
    }

    /** The dragon has no target to tell: by it he is in the fight. */
    @GameTest(template = "empty", timeoutTicks = 200, batch = "drink_dragon")
    public static void theDragonByHimIsAFoe(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        c.setItem(0, potion(Potions.HEALING));
        c.setHealth(6);
        Mob dragon = foe(h, EntityType.ENDER_DRAGON, 14, 1);
        h.succeedWhen(() -> {
            h.assertTrue(count(c, Items.GLASS_BOTTLE) == 1, "Not drunk by the dragon");
            dragon.discard();
        });
    }

    /** A calm enderman, a calm zombified piglin and a ghast after somebody else are no fight of his. */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void calmNeutralsAndAnothersFoeAreNoFight(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        c.setItem(0, potion(Potions.HEALING));
        c.setHealth(6);
        foe(h, EntityType.ENDERMAN, 11, 1);
        foe(h, EntityType.ZOMBIFIED_PIGLIN, 5, 1);
        foe(h, EntityType.GHAST, 12, 4).setTarget((LivingEntity) h.spawn(EntityType.PIG, new BlockPos(2, 1, 2)));
        h.runAfterDelay(60, () -> {
            h.assertTrue(count(c, Items.POTION) == 1, "Drunk with nobody against him");
            h.succeed();
        });
    }

    /** «Тушиться при возгорании» off: water a step away is no reason to burn with the bottle in the bag. */
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void withPuttingOutOffHeDrinksBesideWater(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        c.setExtinguish(false);
        h.setBlock(new BlockPos(10, 0, 8), Blocks.WATER);
        c.setItem(0, potion(Potions.FIRE_RESISTANCE));
        h.runAfterDelay(10, () -> {
            c.setRemainingFireTicks(200);
            h.succeedWhen(() -> h.assertTrue(c.hasEffect(MobEffects.FIRE_RESISTANCE), "Burning with the bottle kept"));
        });
    }

    /** Water two blocks off behind a wall: no way to it, so the bottle. */
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void waterBehindAWallDoesNotHoldTheBottle(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        for (int x = 7; x <= 9; x++) for (int z = 7; z <= 9; z++) for (int y = 1; y <= 4; y++)
            if (x != 8 || z != 8 || y == 4) h.setBlock(new BlockPos(x, y, z), Blocks.BEDROCK);
        h.setBlock(new BlockPos(10, 0, 8), Blocks.WATER);
        c.setItem(0, potion(Potions.FIRE_RESISTANCE));
        h.runAfterDelay(10, () -> {
            c.setRemainingFireTicks(200);
            h.succeedWhen(() -> h.assertTrue(c.hasEffect(MobEffects.FIRE_RESISTANCE), "Burning with the bottle kept"));
        });
    }

    /** «Пить зелья» off: hurt by a foe and burning he keeps both bottles; on a word he drinks. */
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void switchedOffHeDrinksOnAWordOnly(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        CompanionDrinking.setOn(c, false);
        c.setItem(0, potion(Potions.HEALING));
        c.setItem(1, potion(Potions.FIRE_RESISTANCE));
        c.setHealth(6);
        foe(h, EntityType.ZOMBIE, 11, 1).setTarget(c);
        h.runAfterDelay(10, () -> c.setRemainingFireTicks(100));
        h.runAfterDelay(60, () -> {
            h.assertTrue(count(c, Items.POTION) == 2, "Drunk by himself with the switch off");
            c.clearFire();
            c.setHealth(6);
            h.assertTrue(CompanionEvents.executeAction(owner(h, c), "drink_potion", "potion:healing", 1).success(), "No drink on a word");
            h.succeedWhen(() -> h.assertTrue(count(c, Items.GLASS_BOTTLE) == 1, "Not drunk on a word"));
        });
    }

    /** A potion out of the player's chest, carried in the middle of a sorting, is not his to drink. */
    @GameTest(template = "tall_tree", timeoutTicks = 3000)
    public static void thePotionHeCarriesInASortingIsNotDrunk(GameTestHelper h) {
        CompanionEntity c = CompanionSortingTests.setup(h);
        Container[] chests = CompanionSortingTests.mixedThree(h);
        CompanionSortingTests.bagOf(c);
        chests[0].setItem(4, potion(Potions.HEALING));
        Mob zombie = foe(h, EntityType.ZOMBIE, 2, 2);
        zombie.setInvulnerable(true);
        int[] carried = {0};
        h.onEachTick(() -> {
            h.assertTrue(count(c, Items.GLASS_BOTTLE) == 0, "He drank the player's potion");
            if (!c.hasActiveWorkOrder() || count(c, Items.POTION) == 0 || carried[0]++ >= 40) {
                c.setTarget(null);
                return;
            }
            c.setHealth(6);
            zombie.moveTo(c.getX() + 2, c.getY(), c.getZ(), 0, 0);
            c.setTarget(zombie);
        });
        c.startWork("sort_chests", "", 1);
        h.succeedWhen(() -> {
            h.assertTrue(carried[0] > 32 && !c.hasActiveWorkOrder(), "Not done, carried " + carried[0] + " ticks: " + c.getLastTaskResult());
            h.assertTrue(CompanionSortingTests.totals(c, chests).getOrDefault(Items.POTION, 0) == 1, "The potion is gone");
        });
    }

    /** «Отдай всё»: the potion goes to the player with the rest, hurt as he is on the way. */
    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void givingEverythingHeDoesNotDrinkIt(GameTestHelper h) {
        handOver(h, "all");
    }

    /** The one healing potion asked for is the player's from the word. */
    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void thePotionAskedForIsNotDrunkOnTheWay(GameTestHelper h) {
        handOver(h, "potion:healing");
    }

    private static void handOver(GameTestHelper h, String item) {
        CompanionEntity c = spawn(h);
        ServerPlayer player = owner(h, c);
        BlockPos far = h.absolutePos(new BlockPos(26, 1, 8));
        for (int x = 16; x < 32; x++) for (int z = 0; z < 16; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        player.teleportTo(far.getX() + .5, far.getY(), far.getZ() + .5);
        c.setItem(0, potion(Potions.HEALING));
        c.setHealth(6);
        Mob zombie = foe(h, EntityType.ZOMBIE, 3, 1);
        zombie.setInvulnerable(true);
        zombie.setTarget(c);
        // A blow just taken: a fight he would drink in, were the potion his.
        c.setLastHurtByMob(zombie);
        h.assertTrue(CompanionEvents.executeAction(player, "give_items", item, 1).success(), "Hand-over refused");
        h.onEachTick(() -> h.assertTrue(count(c, Items.GLASS_BOTTLE) == 0, "He drank what he is bringing"));
        h.succeedWhen(() -> h.assertTrue(!c.hasActiveWorkOrder() && count(c, Items.POTION) == 0,
                "Not handed over: " + c.getLastTaskResult()));
    }

    /** A bag with no free cell: the bottle takes the potion's, nothing is thrown out or lost. */
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void withAFullBagTheBottleStaysWithHim(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        c.setItem(0, potion(Potions.STRENGTH));
        for (int slot = 1; slot < c.getContainerSize(); slot++) c.setItem(slot, new ItemStack(Items.COBBLESTONE, 64));
        h.assertTrue(CompanionEvents.executeAction(owner(h, c), "drink_potion", "potion:strength", 1).success(), "Not accepted");
        h.runAfterDelay(60, () -> {
            h.assertTrue(count(c, Items.GLASS_BOTTLE) == 1, "The bottle is not in his bag");
            h.assertTrue(count(c, Items.COBBLESTONE) == 64 * (c.getContainerSize() - 1), "Cobblestone lost");
            h.assertTrue(h.getLevel().getEntitiesOfClass(ItemEntity.class, c.getBoundingBox().inflate(6)).isEmpty(), "Something lies on the ground");
            h.succeed();
        });
    }

    /** On a trip into the mine the mine's own rules hold; the same foe after «стоп» gets the bottle opened. */
    @GameTest(template = "marathon_cave", timeoutTicks = 600, batch = "drink_mine", skyAccess = true)
    public static void onATripIntoTheMineHeKeepsTheBottle(GameTestHelper h) {
        CompanionMineArena.mountain(h);
        CompanionEntity c = CompanionMineArena.rig(h);
        c.setItem(6, potion(Potions.HEALING));
        Mob zombie = h.spawn(EntityType.ZOMBIE, new BlockPos(CompanionMineArena.CENTER + 3, CompanionMineArena.GROUND + 1, CompanionMineArena.CENTER));
        zombie.setNoAi(true);
        zombie.setInvulnerable(true);
        zombie.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, MobEffectInstance.INFINITE_DURATION));
        CompanionMineArena.start(h, c, 1);
        boolean[] stopped = {false};
        h.onEachTick(() -> {
            if (!stopped[0] || count(c, Items.GLASS_BOTTLE) > 0) return;
            c.setHealth(6);
            zombie.moveTo(c.getX(), c.getY(), c.getZ() + 1, 0, 0);
        });
        h.runAfterDelay(5, () -> {
            c.setHealth(6);
            zombie.setTarget(c);
        });
        h.runAfterDelay(40, () -> {
            h.assertTrue(c.hasActiveWorkOrder(), "The trip is over: " + c.getLastTaskResult());
            h.assertTrue(count(c, Items.POTION) == 1, "Drunk on a trip into the mine");
            h.assertTrue(CompanionEvents.executeAction(owner(h, c), "stop", "", 1).success(), "No stop");
            // The dig has taken him down a step or two: the zombie comes to him.
            stopped[0] = true;
            h.succeedWhen(() -> h.assertTrue(count(c, Items.GLASS_BOTTLE) == 1,
                    "Not drunk after the trip: " + c.getHealth() + " hp, work " + c.hasActiveWorkOrder() + ", " + c.distanceTo(zombie) + " from the zombie"));
        });
    }

    /** Lit TNT near: he does not stand a drink by it; once it is gone he does. */
    @GameTest(template = "empty", timeoutTicks = 300, batch = "drink_tnt")
    public static void byLitTntHeKeepsTheBottle(GameTestHelper h) {
        CompanionEntity c = spawn(h);
        c.setItem(0, potion(Potions.HEALING));
        c.setHealth(6);
        BlockPos at = h.absolutePos(new BlockPos(13, 1, 8));
        PrimedTnt tnt = new PrimedTnt(h.getLevel(), at.getX() + .5, at.getY(), at.getZ() + .5, null);
        tnt.setFuse(1000);
        h.getLevel().addFreshEntity(tnt);
        foe(h, EntityType.ZOMBIE, 4, 1).setTarget(c);
        h.onEachTick(() -> {
            if (!tnt.isRemoved()) h.assertTrue(!c.actionItem().is(Items.POTION), "He drinks by lit TNT");
        });
        h.runAfterDelay(60, () -> {
            tnt.discard();
            c.setHealth(6);
            h.succeedWhen(() -> h.assertTrue(count(c, Items.GLASS_BOTTLE) == 1, "Not drunk with the TNT gone"));
        });
    }

    /** A mob that stands where it is put, awake to nobody by itself, out of the noon sun. */
    private static Mob foe(GameTestHelper h, EntityType<? extends Mob> type, int x, int y) {
        Mob mob = h.spawn(type, new BlockPos(x, y, 8));
        mob.setNoAi(true);
        mob.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, MobEffectInstance.INFINITE_DURATION));
        return mob;
    }

    private static ItemStack potion(Holder<Potion> potion) { return PotionContents.createItemStack(Items.POTION, potion); }

    private static ServerPlayer owner(GameTestHelper h, CompanionEntity c) {
        return h.getLevel().getServer().getPlayerList().getPlayer(c.getOwnerId());
    }

    private static CompanionEntity spawn(GameTestHelper h) {
        for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), 8, 1, 8);
        var owner = h.makeMockServerPlayerInLevel();
        BlockPos stand = h.absolutePos(new BlockPos(5, 1, 8));
        owner.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        c.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        c.setFollowing(false);
        return c;
    }

    private static int count(CompanionEntity c, Item item) {
        int total = 0;
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(item)) total += c.getItem(slot).getCount();
        return total;
    }
}
