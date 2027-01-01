package dev.aicompanion.gametest;

import com.google.gson.JsonParser;
import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionPlanCodec;
import dev.aicompanion.client.CompanionPlanRunner;
import dev.aicompanion.client.CompanionServerPlanPort;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.entity.CompanionObtain;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/**
 * the player 12.11: he should get everything a player gets. What a monster drops (string, bones, gunpowder, ender pearls, slime)
 * is one skill from the game's loot tables: the monsters of that kind about him are fought, a spider first struck by him too, and
 * the drops picked up; with none about he says so before anything starts.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionMobDropsTests {
    private static final int GROUND = 5;

    /** Plan only: what a monster about him drops is fought for, a player's kill being his too (CompanionKillCredit); what a witch's luck or the water gives is not. */
    @GameTest(template = "empty", timeoutTicks = 40)
    public static void whatAMonsterDropsIsPlannedAsAHunt(GameTestHelper h) {
        var level = h.getLevel();
        for (String item : List.of("minecraft:string", "minecraft:bone", "minecraft:gunpowder", "minecraft:ender_pearl", "minecraft:slime_ball", "minecraft:rotten_flesh",
                "minecraft:spider_eye", "minecraft:phantom_membrane")) {
            var plan = CompanionObtain.plan(level, List.of(new ItemStack(Items.STONE_AXE)), false, item, 3, thing -> false, thing -> true);
            h.assertTrue(plan.steps().equals(List.of(new CompanionObtain.Step("hunt_drop", item, 3))), item + ": " + plan);
        }
        var bow = CompanionObtain.plan(level, List.of(), true, "minecraft:bow", 1, thing -> false, thing -> true);
        h.assertTrue(!bow.refused() && bow.steps().contains(new CompanionObtain.Step("hunt_drop", "minecraft:string", 3))
                && bow.steps().getLast().equals(new CompanionObtain.Step("craft_item", "minecraft:bow", 1)), "Bow: " + bow);
        // Bare hands: a wooden sword is made first, once for the whole plan, from one log (two planks for the blade, two for its stick).
        var bare = CompanionObtain.plan(level, List.of(), true, "minecraft:string", 2, thing -> false, thing -> true);
        h.assertTrue(bare.steps().equals(List.of(new CompanionObtain.Step("gather_wood", "", 1), new CompanionObtain.Step("craft_item", "minecraft:wooden_sword", 1),
                new CompanionObtain.Step("hunt_drop", "minecraft:string", 2))), "String with bare hands: " + bare);
        // None about: said before anything starts, with who he looked for.
        var none = CompanionObtain.plan(level, List.of(), true, "minecraft:bow", 1, thing -> false, thing -> false);
        h.assertTrue(none.refused() && none.steps().isEmpty() && none.refusal().contains("Рядом не вижу") && none.refusal().contains("Spider"), "Bow with no spider about: " + none);
        // A fish and a squid are fought for what they drop, in the water.
        for (String item : List.of("minecraft:cod", "minecraft:salmon", "minecraft:tropical_fish", "minecraft:pufferfish", "minecraft:ink_sac", "minecraft:glow_ink_sac")) {
            var plan = CompanionObtain.plan(level, List.of(new ItemStack(Items.STONE_SWORD)), false, item, 2, thing -> false, thing -> true);
            h.assertTrue(plan.steps().equals(List.of(new CompanionObtain.Step("hunt_drop", item, 2))), item + ": " + plan);
        }
        // Cod is the fish's own: neither a dolphin, nor a polar bear, nor a guardian is named for it.
        var nobody = CompanionObtain.plan(level, List.of(), false, "minecraft:cod", 1, thing -> false, thing -> false);
        h.assertTrue(nobody.refused() && nobody.refusal().contains("Cod") && !nobody.refusal().contains("Dolphin") && !nobody.refusal().contains("Polar") && !nobody.refusal().contains("Guardian"), "Cod: " + nobody);
        // A witch's odds and ends, a guardian's, a piglin's, a ghast's (it hangs over lava) and a breeze's (it turns arrows back): no monster is fought for them.
        for (String item : List.of("minecraft:ghast_tear", "minecraft:breeze_rod", "minecraft:glowstone_dust", "minecraft:glass_bottle", "minecraft:prismarine_shard", "minecraft:gold_nugget", "minecraft:nether_star")) {
            var plan = CompanionObtain.plan(level, List.of(), true, item, 1, thing -> true, thing -> true);
            h.assertTrue(plan.steps().stream().noneMatch(step -> step.type().equals("hunt_drop")), item + " is not hunted for: " + plan);
        }
        // What has a recipe is still made: arrows of flint, a stick and a feather, not of a skeleton.
        var arrows = CompanionObtain.plan(level, List.of(), true, "minecraft:arrow", 4, thing -> true, thing -> true);
        h.assertTrue(!arrows.refused() && arrows.steps().getLast().type().equals("craft_item") && arrows.steps().stream().noneMatch(step -> step.type().equals("hunt_drop")), "Arrows: " + arrows);
        h.succeed();
    }

    /** «Добудь 2 нитки» by day among spiders that leave him alone: he strikes first, picks the string up; the named spider is somebody's. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void spidersAreFoughtForStringAndTheNamedOneIsSpared(GameTestHelper h) {
        ground(h);
        List<Mob> prey = new ArrayList<>();
        for (int i = 0; i < 8; i++) prey.add(weak(h, EntityType.SPIDER, 20 + i % 4 * 2, 12 + i / 4 * 8));
        guaranteeDrops(h, prey, Items.STRING, 1);
        Mob pet = weak(h, EntityType.SPIDER, 16, 22);
        pet.setCustomName(Component.literal("Пушок"));
        CompanionEntity c = spawn(h, 12, 16);
        c.setItem(0, new ItemStack(Items.IRON_SWORD));
        var future = run(h, c, "[{\"action\":\"obtain_item\",\"item\":\"minecraft:string\",\"count\":2}]");
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Plan still running: " + c.getLastTaskResult());
            h.assertTrue(count(c, Items.STRING) >= 2, "Not two string: " + count(c, Items.STRING) + ", " + future.join().report());
            h.assertTrue(pet.isAlive(), "The named spider was killed");
        });
    }

    /** A spider in a closed cave under his feet is not «about»: he says he sees none and stays where he is. */
    @GameTest(template = "tall_tree", timeoutTicks = 300)
    public static void aSpiderUnderTheGroundIsNotAbout(GameTestHelper h) {
        ground(h);
        for (int x = 13; x <= 15; x++) for (int z = 15; z <= 17; z++) for (int y = GROUND - 3; y <= GROUND - 2; y++) h.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        Mob spider = h.spawnWithNoFreeWill(EntityType.SPIDER, 14, GROUND - 3, 16);
        CompanionEntity c = spawn(h, 12, 16);
        c.setItem(0, new ItemStack(Items.IRON_SWORD));
        var future = run(h, c, "[{\"action\":\"obtain_item\",\"item\":\"minecraft:string\",\"count\":1}]");
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Plan still running: " + c.getLastTaskResult());
            h.assertTrue(future.join().report().contains("Рядом не вижу") && spider.isAlive() && !c.isWorking(), future.join().report());
        });
    }

    /** A slime is no Monster for the game, yet an enemy: its balls are fought for the same way. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void smallSlimesAreFoughtForSlimeBalls(GameTestHelper h) {
        ground(h);
        List<Mob> slimes = new ArrayList<>();
        for (int i = 0; i < 8; i++) slimes.add(weak(h, EntityType.SLIME, 20 + i % 4 * 2, 12 + i / 4 * 8));
        guaranteeDrops(h, slimes, Items.SLIME_BALL, 1);
        CompanionEntity c = spawn(h, 12, 16);
        c.setItem(0, new ItemStack(Items.IRON_SWORD));
        var future = run(h, c, "[{\"action\":\"obtain_item\",\"item\":\"minecraft:slime_ball\",\"count\":1}]");
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Plan still running: " + c.getLastTaskResult());
            h.assertTrue(count(c, Items.SLIME_BALL) >= 1, "No slime ball: " + future.join().report());
        });
    }

    /** «Добудь 2 трески и чернила» in a pond: the fish and the squid at the bottom by the bank are fought in the water; the dolphin and a cod let out of the player's bucket are left alone. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void fishAndASquidAreFoughtInAPond(GameTestHelper h) {
        ground(h);
        for (int x = 16; x <= 24; x++) for (int z = 12; z <= 20; z++) for (int y = 1; y <= GROUND; y++) h.setBlock(new BlockPos(x, y, z), Blocks.WATER);
        // Where they are put (the test is of his swim and dive, not of their wandering): one at the bottom by the bank, two up the water.
        h.spawnWithNoFreeWill(EntityType.COD, 17, 1, 14);
        h.spawnWithNoFreeWill(EntityType.COD, 21, 3, 14);
        h.spawnWithNoFreeWill(EntityType.COD, 23, 2, 19);
        // At the bottom by the bank: from the shore the bank hides it, yet the sea it is in is about him.
        h.spawnWithNoFreeWill(EntityType.SQUID, 17, 1, 18);
        Mob dolphin = h.spawnWithNoFreeWill(EntityType.DOLPHIN, 22, 4, 16);
        var pet = h.spawnWithNoFreeWill(EntityType.COD, 19, 3, 13);
        pet.setFromBucket(true);
        CompanionEntity c = spawn(h, 12, 16);
        c.setItem(0, new ItemStack(Items.STONE_SWORD));
        // A bow is for a foe, never for a fish: with one in the bag he still dives with the sword.
        c.setItem(1, new ItemStack(Items.BOW));
        c.setItem(2, new ItemStack(Items.ARROW, 16));
        var future = run(h, c, "[{\"action\":\"obtain_item\",\"item\":\"minecraft:cod\",\"count\":2},{\"action\":\"obtain_item\",\"item\":\"minecraft:ink_sac\",\"count\":1}]");
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Plan still running: " + c.getLastTaskResult());
            String report = future.join().report();
            h.assertTrue(count(c, Items.COD) >= 2 && count(c, Items.INK_SAC) >= 1, "Cod " + count(c, Items.COD) + ", ink " + count(c, Items.INK_SAC) + ": " + report);
            h.assertTrue(dolphin.isAlive() && dolphin.getHealth() == dolphin.getMaxHealth(), "The dolphin was struck");
            h.assertTrue(pet.isAlive() && pet.getHealth() == pet.getMaxHealth(), "The player's cod was struck");
        });
    }

    /**
     * Plan only: a blaze about him is fought for its rod, and an eye of ender is made of that rod and a pearl he carries. Alone in the
     * Nether on his errand he hunts none: the rod falls only with his player there, and the rest of such a plan is made at home. Nor in the End.
     */
    @GameTest(template = "empty", timeoutTicks = 40)
    public static void aBlazeRodIsPlannedAsAHuntButNotOnHisErrand(GameTestHelper h) {
        var nether = h.getLevel().getServer().getLevel(Level.NETHER);
        h.assertTrue(nether != null, "No Nether to test with");
        var sword = List.of(new ItemStack(Items.IRON_SWORD), new ItemStack(Items.ENDER_PEARL, 2));
        var rods = CompanionObtain.plan(nether, sword, false, "minecraft:blaze_rod", 3, thing -> false, thing -> true);
        h.assertTrue(rods.steps().equals(List.of(new CompanionObtain.Step("hunt_drop", "minecraft:blaze_rod", 3))), "Rods: " + rods);
        var eyes = CompanionObtain.plan(nether, sword, false, "minecraft:ender_eye", 2, thing -> false, thing -> true);
        h.assertTrue(eyes.steps().equals(List.of(new CompanionObtain.Step("hunt_drop", "minecraft:blaze_rod", 1), new CompanionObtain.Step("craft_item", "minecraft:blaze_powder", 2),
                new CompanionObtain.Step("craft_item", "minecraft:ender_eye", 2))), "Eyes of ender: " + eyes);
        var alone = CompanionObtain.plan(nether, sword, false, "minecraft:blaze_rod", 3, thing -> false, thing -> true, new CompanionObtain.Trip(null, true));
        h.assertTrue(alone.refused() && alone.steps().isEmpty() && alone.refusal().contains("Blaze"), "Rods on his errand: " + alone);
        // The End is not hunted in yet: an enderman's pearl there is no order of his (over the void his bag would be lost with him).
        var end = h.getLevel().getServer().getLevel(Level.END);
        h.assertTrue(end != null, "No End to test with");
        var pearl = new CompanionEntity(AICompanionMod.COMPANION.get(), end).startWork("hunt_drop", "minecraft:ender_pearl", 1);
        h.assertTrue(!pearl.success() && pearl.message().contains("не добываю"), "A pearl in the End: " + pearl.message());
        h.succeed();
    }

    /** «Сделай око Края» in the Nether with his player by him, a pearl in his bag and blazes about: a blaze is fought, its rod ground, the eye made. */
    @GameTest(template = "empty", timeoutTicks = 2400)
    public static void anEyeOfEnderIsMadeOfABlazeFoughtInTheNether(GameTestHelper h) {
        var nether = h.getLevel().getServer().getLevel(Level.NETHER);
        h.assertTrue(nether != null, "No Nether to test with");
        // Above the Nether's roof, a bedrock box: nothing of the Nether's own walks in.
        BlockPos base = new BlockPos(3008, 150, 3104);
        var chunk = new net.minecraft.world.level.ChunkPos(base);
        nether.setChunkForced(chunk.x, chunk.z, true);
        var owner = h.makeMockServerPlayerInLevel();
        owner.setInvulnerable(true);
        BlockPos back = owner.blockPosition();
        CompanionEntity[] c = {null};
        List<Mob> blazes = new ArrayList<>();
        guaranteeDrops(h, blazes, Items.BLAZE_ROD, 1);
        List<CompletableFuture<CompanionPlanRunner.Outcome>> future = new java.util.ArrayList<>();
        h.onEachTick(() -> {
            if (c[0] != null || !nether.areEntitiesLoaded(chunk.toLong())) return;
            nether.getEntities((net.minecraft.world.entity.Entity) null, new net.minecraft.world.phys.AABB(base).inflate(16, 0, 16).expandTowards(0, 12, 0),
                    e -> !(e instanceof net.minecraft.world.entity.player.Player)).forEach(net.minecraft.world.entity.Entity::discard);
            for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) for (int y = 0; y <= 9; y++) {
                boolean shell = x == 0 || x == 15 || z == 0 || z == 15 || y == 0 || y == 9;
                nether.setBlockAndUpdate(base.offset(x, y, z), (shell ? Blocks.BEDROCK : Blocks.AIR).defaultBlockState());
            }
            // A rod falls from every second blaze: ten of them, one rod wanted.
            for (int i = 0; i < 10; i++) {
                var blaze = EntityType.BLAZE.create(nether);
                blaze.moveTo(base.getX() + 9.5 + i % 5, base.getY() + 1, base.getZ() + 4.5 + i / 5 * 7, 0, 0);
                blaze.removeFreeWill();
                nether.addFreshEntity(blaze);
                blaze.setHealth(1);
                blazes.add(blaze);
            }
            c[0] = new CompanionEntity(AICompanionMod.COMPANION.get(), nether);
            c[0].moveTo(base.getX() + 4.5, base.getY() + 1, base.getZ() + 8.5, 0, 0);
            c[0].setOwnerId(owner.getUUID());
            owner.getPersistentData().putUUID("aicompanion:canonical_companion", c[0].getUUID());
            c[0].setSearchRadius(16);
            nether.addFreshEntity(c[0]);
            owner.teleportTo(nether, base.getX() + 2.5, base.getY() + 1, base.getZ() + 2.5, 0, 0);
            CompanionEvents.getOwnedCompanion(owner);
            c[0].setItem(0, new ItemStack(Items.IRON_SWORD));
            c[0].setItem(1, new ItemStack(Items.ENDER_PEARL));
            future.add(run(h, c[0], "[{\"action\":\"obtain_item\",\"item\":\"minecraft:ender_eye\",\"count\":1}]"));
        });
        h.succeedWhen(() -> {
            h.assertTrue(!future.isEmpty(), "The Nether's entities are not loaded yet");
            h.assertTrue(future.getFirst().isDone() && !future.getFirst().isCompletedExceptionally(), "Plan still running: " + c[0].getLastTaskResult());
            h.assertTrue(count(c[0], Items.ENDER_EYE) == 1, "No eye of ender: " + future.getFirst().join().report());
            c[0].discard();
            owner.teleportTo(h.getLevel(), back.getX() + .5, back.getY(), back.getZ() + .5, 0, 0);
            nether.setChunkForced(chunk.x, chunk.z, false);
        });
    }

    /** «Добудь 5 стержней» by a spawner between two lots of blazes: he waits by it for the next ones, more than one lot gives, and does not say there is nobody about. */
    @GameTest(template = "tall_tree", timeoutTicks = 4800)
    public static void bySpawnerHeWaitsForTheNextBlazes(GameTestHelper h) {
        ground(h);
        spawner(h, 300, 400);
        CompanionEntity c = spawn(h, 12, 16);
        c.setItem(0, new ItemStack(Items.IRON_SWORD));
        var future = run(h, c, "[{\"action\":\"obtain_item\",\"item\":\"minecraft:blaze_rod\",\"count\":5}]");
        // The test is of his patience, not of their fire: each falls to one blow.
        h.onEachTick(() -> h.getEntities(EntityType.BLAZE).forEach(blaze -> { if (blaze.getHealth() > 1) { blaze.removeFreeWill(); blaze.setHealth(1); } }));
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Plan still running: " + c.getLastTaskResult());
            h.assertTrue(count(c, Items.BLAZE_ROD) >= 5, "Not five rods: " + count(c, Items.BLAZE_ROD) + ", " + future.join().report());
        });
    }

    /** A spawner far from the player rests (the game's rule): he does not wait by it for ever, and says why nobody comes out. */
    @GameTest(template = "tall_tree", timeoutTicks = 1800)
    public static void byASpawnerWithNoPlayerNearHeSaysWhyNobodyComes(GameTestHelper h) {
        ground(h);
        spawner(h, 100, 200);
        CompanionEntity c = spawn(h, 12, 16);
        c.setItem(0, new ItemStack(Items.IRON_SWORD));
        // Over the spawner by more than its sixteen blocks.
        BlockPos high = h.absolutePos(new BlockPos(20, GROUND + 24, 16));
        h.getLevel().getPlayerByUUID(c.getOwnerId()).teleportTo(high.getX() + .5, high.getY(), high.getZ() + .5);
        h.getEntities(EntityType.BLAZE).forEach(net.minecraft.world.entity.Entity::discard);
        var future = run(h, c, "[{\"action\":\"obtain_item\",\"item\":\"minecraft:blaze_rod\",\"count\":1}]");
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Plan still running: " + c.getLastTaskResult());
            h.assertTrue(future.join().report().contains("только пока ты сам рядом") && !c.isWorking(), future.join().report());
        });
    }

    /** Badly hurt in the middle of a hunt for string, with bread in his bag: he steps out, eats and goes back to it. Without bread he stops and says so. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void hurtInAHuntForADropHeEatsAndGoesOn(GameTestHelper h) { hurtInAHunt(h, true); }

    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void hurtInAHuntForADropWithNothingToEatHeStops(GameTestHelper h) { hurtInAHunt(h, false); }

    /** Asked while badly hurt, the spiders behind a wall with a gap: he eats out of their sight first, comes back to where he was asked and goes on. */
    @GameTest(template = "tall_tree", timeoutTicks = 2400)
    public static void askedForADropWhileHurtHeEatsAndComesBackForIt(GameTestHelper h) {
        ground(h);
        for (int z = 1; z < 31; z++) if (z < 15 || z > 17) for (int y = GROUND + 1; y < GROUND + 7; y++) h.setBlock(new BlockPos(15, y, z), Blocks.STONE);
        List<Mob> spiders = new ArrayList<>();
        for (int i = 0; i < 6; i++) spiders.add(weak(h, EntityType.SPIDER, 19 + i, 16));
        guaranteeDrops(h, spiders, Items.STRING, 1);
        CompanionEntity c = spawn(h, 12, 16);
        c.setItem(0, new ItemStack(Items.IRON_SWORD));
        c.setItem(1, new ItemStack(Items.BREAD, 8));
        c.setHealth(8);
        var future = run(h, c, "[{\"action\":\"obtain_item\",\"item\":\"minecraft:string\",\"count\":1}]");
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Plan still running: " + c.getLastTaskResult());
            String report = future.join().report();
            // Every spider leaves a string as it falls: he was back and struck them.
            h.assertTrue((count(c, Items.STRING) >= 1 || report.contains("Убил 6")) && count(c, Items.BREAD) < 8, "String " + count(c, Items.STRING) + ", bread " + count(c, Items.BREAD) + ": " + report);
        });
    }

    private static void hurtInAHunt(GameTestHelper h, boolean bread) {
        ground(h);
        List<Mob> prey = new ArrayList<>();
        for (int i = 0; i < 8; i++) prey.add(weak(h, EntityType.SPIDER, 20 + i % 4 * 2, 12 + i / 4 * 8));
        guaranteeDrops(h, prey, Items.STRING, 1);
        CompanionEntity c = spawn(h, 12, 16);
        c.setItem(0, new ItemStack(Items.IRON_SWORD));
        if (bread) c.setItem(1, new ItemStack(Items.BREAD, 4));
        var future = run(h, c, "[{\"action\":\"obtain_item\",\"item\":\"minecraft:string\",\"count\":2}]");
        boolean[] hurt = {false};
        h.onEachTick(() -> { if (!hurt[0] && c.getTarget() != null) { hurt[0] = true; c.setHealth(6); } });
        h.succeedWhen(() -> {
            h.assertTrue(future.isDone() && !future.isCompletedExceptionally(), "Plan still running: " + c.getLastTaskResult());
            String report = future.join().report();
            h.assertTrue(hurt[0], "He was never hurt: " + report);
            if (bread) h.assertTrue(count(c, Items.STRING) >= 2 && count(c, Items.BREAD) < 4, "String " + count(c, Items.STRING) + ", bread " + count(c, Items.BREAD) + ": " + report);
            else h.assertTrue(count(c, Items.STRING) < 2 && report.contains("Меня сильно побили"), "String " + count(c, Items.STRING) + ": " + report);
        });
    }

    /** Every mob that falls leaves the named drop at its feet, as a lucky loot roll would: the scenes test the fight and the pickup, not the game's dice. */
    private static void guaranteeDrops(GameTestHelper h, List<Mob> mobs, Item item, int count) {
        Set<Mob> dropped = Collections.newSetFromMap(new IdentityHashMap<>());
        h.onEachTick(() -> {
            for (Mob mob : List.copyOf(mobs)) {
                if (mob.isAlive() || !dropped.add(mob) || !(mob.level() instanceof ServerLevel level)) continue;
                var drop = new ItemEntity(level, mob.getX(), mob.getY(), mob.getZ(), new ItemStack(item, count));
                drop.setDefaultPickUpDelay();
                level.addFreshEntity(drop);
            }
        });
    }

    /** A spawner of blazes in the middle of the ground, its rest between two lots so many ticks; a roof over all, as no monster comes out of it in the light of day. */
    private static void spawner(GameTestHelper h, int least, int most) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, GROUND + 7, z), Blocks.BEDROCK);
        BlockPos at = h.absolutePos(new BlockPos(20, GROUND + 1, 16));
        h.setBlock(new BlockPos(20, GROUND + 1, 16), Blocks.SPAWNER);
        var cage = (net.minecraft.world.level.block.entity.SpawnerBlockEntity) h.getLevel().getBlockEntity(at);
        cage.setEntityId(EntityType.BLAZE, h.getLevel().getRandom());
        var tag = cage.saveWithoutMetadata(h.getLevel().registryAccess());
        tag.putShort("MinSpawnDelay", (short) least);
        tag.putShort("MaxSpawnDelay", (short) most);
        cage.loadWithComponents(tag, h.getLevel().registryAccess());
    }

    /** A monster that stands where it is put (the test is of his skill, not of its temper) and falls to one blow. */
    private static <T extends Mob> T weak(GameTestHelper h, EntityType<T> type, int x, int z) {
        T mob = h.spawnWithNoFreeWill(type, x, GROUND + 1, z);
        mob.setHealth(1);
        return mob;
    }

    private static void ground(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) for (int y = 0; y <= GROUND + 6; y++) {
            boolean border = x == 0 || x == 31 || z == 0 || z == 31;
            if (y <= GROUND) h.setBlock(new BlockPos(x, y, z), y == 0 || border ? Blocks.BEDROCK : y == GROUND ? Blocks.GRASS_BLOCK : Blocks.DIRT);
            else if (border) h.setBlock(new BlockPos(x, y, z), Blocks.BEDROCK);
            else h.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        }
    }

    private static CompanionEntity spawn(GameTestHelper h, int x, int z) {
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), x, GROUND + 1, z);
        var owner = h.makeMockServerPlayerInLevel();
        BlockPos stand = h.absolutePos(new BlockPos(x - 2, GROUND + 1, z - 2));
        owner.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        c.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        // The least radius: the monsters of the tests beside this one, beyond its walls, are out of his way.
        c.setSearchRadius(16);
        return c;
    }

    private static CompletableFuture<CompanionPlanRunner.Outcome> run(GameTestHelper h, CompanionEntity c, String json) {
        var plan = CompanionPlanCodec.parsePlan(JsonParser.parseString(json));
        return CompanionPlanRunner.run(plan, new CompanionServerPlanPort(h.getLevel().getServer(), c.getOwnerId(), "gametest-mob-drops", () -> false));
    }

    private static int count(CompanionEntity c, Item item) {
        int count = 0;
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(item)) count += c.getItem(slot).getCount();
        if (c.getMainHandItem().is(item)) count += c.getMainHandItem().getCount();
        return count;
    }
}
