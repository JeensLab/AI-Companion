package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Review 22.10, В1–В2: a stray hit from the player turned Oleg against him (vanilla «hit back whoever hurt me»), and guarding or
 * «перебей мобов» went for anything called a monster — zombified piglins (the whole group then attacks), endermen, the warden.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionFairFightTests {
    @GameTest(template = "tall_tree", timeoutTicks = 200)
    public static void strayHitFromThePlayerIsForgiven(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        ServerPlayer owner = owner(h, companion);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        boolean[] turned = {false};
        h.onEachTick(() -> turned[0] |= companion.getTarget() == owner);
        h.runAtTickTime(2, () -> companion.hurt(owner.damageSources().playerAttack(owner), 1));
        h.runAtTickTime(80, () -> {
            h.assertTrue(companion.getLastHurtByMob() == owner, "Test setup: the hit did not register");
            h.assertTrue(!turned[0], "He turned against the player who hit him by accident");
            h.assertTrue(owner.getHealth() >= owner.getMaxHealth(), "He hit the player back: " + owner.getHealth());
            h.succeed();
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 200)
    public static void guardLeavesPeacefulPiglinsAndEndermenAlone(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        companion.setProtecting(true);
        var piglin = h.spawn(EntityType.ZOMBIFIED_PIGLIN, 18, 1, 16); piglin.setNoAi(true);
        var enderman = h.spawn(EntityType.ENDERMAN, 16, 1, 18); enderman.setNoAi(true);
        var spider = h.spawn(EntityType.SPIDER, 14, 1, 16); spider.setNoAi(true);
        h.runAtTickTime(120, () -> {
            h.assertTrue(piglin.getHealth() >= piglin.getMaxHealth() && enderman.getHealth() >= enderman.getMaxHealth()
                    && spider.getHealth() >= spider.getMaxHealth(), "He attacked peaceful neutral mobs");
            h.succeed();
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void huntTakesTheZombieNotThePiglin(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.DIAMOND_SWORD));
        var piglin = h.spawn(EntityType.ZOMBIFIED_PIGLIN, 19, 1, 16); piglin.setNoAi(true);
        var zombie = h.spawn(EntityType.ZOMBIE, 13, 1, 16); zombie.setNoAi(true);
        zombie.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET)); // daylight: no burning instead of a kill
        h.assertTrue(companion.startWork("hunt_mobs", "", 1).success(), "Hunt refused");
        h.succeedWhen(() -> {
            h.assertTrue(!companion.isWorking(), "Still hunting: " + companion.getLastTaskResult());
            h.assertTrue(!zombie.isAlive(), "The zombie is still alive");
            h.assertTrue(piglin.getHealth() >= piglin.getMaxHealth(), "He went for the zombified piglin too");
        });
    }

    /** Task 20 (stream 29.11): «убей монстров» in the End reported «закончил» with endermen untouched. The order takes endermen and spiders; zombified piglins still not. */
    @GameTest(template = "tall_tree", timeoutTicks = 900)
    public static void huntOrderTakesEndermenAndSpidersNotThePiglin(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.DIAMOND_SWORD));
        var enderman = h.spawn(EntityType.ENDERMAN, 22, 1, 16); enderman.setNoAi(true);
        var spider = h.spawn(EntityType.SPIDER, 16, 1, 22); spider.setNoAi(true);
        var piglin = h.spawn(EntityType.ZOMBIFIED_PIGLIN, 10, 1, 16); piglin.setNoAi(true);
        h.assertTrue(companion.startWork("hunt_mobs", "", 1).success(), "Hunt refused");
        h.succeedWhen(() -> {
            h.assertTrue(!companion.isWorking(), "Still hunting: " + companion.getLastTaskResult());
            h.assertTrue(!enderman.isAlive() && !spider.isAlive(), "The order left a neutral monster alive: " + companion.getLastTaskResult());
            h.assertTrue(piglin.getHealth() >= piglin.getMaxHealth(), "He went for the zombified piglin too");
        });
    }

    /** Oleg 03.12: badly hurt on the order he steps out of the fight, eats and goes back to it. */
    @GameTest(template = "tall_tree", timeoutTicks = 900)
    public static void huntRetreatsEatsAndGoesBack(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.DIAMOND_SWORD));
        companion.setItem(0, new ItemStack(Items.BREAD, 8));
        var zombie = h.spawn(EntityType.ZOMBIE, 19, 1, 16); zombie.setNoAi(true);
        zombie.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET));
        h.assertTrue(companion.startWork("hunt_mobs", "", 1).success(), "Hunt refused");
        // The wound comes mid-fight, his target already held (review 03.12: the melee goal kept it and swung on).
        int[] held = {0};
        boolean[] wounded = {false}, struckWounded = {false};
        float[] struckAt = {0};
        float[] zombieHealth = {zombie.getHealth()};
        h.onEachTick(() -> {
            if (wounded[0] && zombie.isAlive() && zombie.getHealth() < zombieHealth[0] && companion.getHealth() < 16) { struckWounded[0] = true; struckAt[0] = companion.getHealth(); }
            zombieHealth[0] = zombie.getHealth();
            if (!wounded[0] && companion.getTarget() == zombie && companion.isWithinMeleeAttackRange(zombie) && ++held[0] == 2) { companion.setHealth(6); wounded[0] = true; }
        });
        h.succeedWhen(() -> {
            h.assertTrue(!companion.isWorking(), "Still hunting: " + companion.getLastTaskResult());
            h.assertTrue(!zombie.isAlive(), "The zombie is still alive: " + companion.getLastTaskResult());
            h.assertTrue(wounded[0], "Test setup: he never held the zombie as his target");
            h.assertTrue(!struckWounded[0], "He fought on before he had eaten back to 16, at " + struckAt[0]);
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 200)
    public static void huntWithNoFoodRetreatsAndSaysSo(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.DIAMOND_SWORD));
        var zombie = h.spawn(EntityType.ZOMBIE, 19, 1, 16); zombie.setNoAi(true);
        zombie.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET));
        companion.setHealth(6);
        h.assertTrue(companion.startWork("hunt_mobs", "", 1).success(), "Hunt refused");
        h.succeedWhen(() -> {
            h.assertTrue(!companion.isWorking(), "Still hunting: " + companion.getLastTaskResult());
            h.assertTrue(companion.getLastTaskResult().contains("есть нечего"), "Wrong report: " + companion.getLastTaskResult());
            h.assertTrue(zombie.getHealth() >= zombie.getMaxHealth(), "He fought on while badly hurt with no food");
        });
    }

    /** Game 03.12, the End: ten endermen killed, and the player heard «С этим пока не справился» for the hunt's own longer line. */
    @GameTest(template = "tall_tree", timeoutTicks = 20)
    public static void huntFailureIsSaidInItsOwnWords(GameTestHelper h) {
        var hunt = java.util.List.of(new dev.aicompanion.client.PlannedAction("hunt_mobs", 0, 1, ""));
        String gone = dev.aicompanion.client.CompanionDialogue.summarize(hunt,
                "План остановлен: Часть целей исчезла, ушла далеко или выгрузилась. Их гибель не подтверждаю. Моих добивающих ударов: 10.");
        h.assertTrue(gone.contains("ударов: 10"), "The hunt's own words were lost: " + gone);
        String hungry = dev.aicompanion.client.CompanionDialogue.summarize(hunt, "План остановлен: Меня сильно побили, отступаю: есть нечего. Убил: 3.");
        h.assertTrue(hungry.contains("есть нечего"), "The retreat was not said: " + hungry);
        h.succeed();
    }

    /** An enderman teleports far in rain or sun: the hunt does not chase it away from the player (review 03.12). */
    @GameTest(template = "tall_tree", timeoutTicks = 200)
    public static void huntLetsATeleportedEndermanGo(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.DIAMOND_SWORD));
        var enderman = h.spawn(EntityType.ENDERMAN, 22, 1, 16); enderman.setNoAi(true);
        h.assertTrue(companion.startWork("hunt_mobs", "", 1).success(), "Hunt refused");
        h.runAtTickTime(2, () -> enderman.teleportTo(enderman.getX() + 40, enderman.getY(), enderman.getZ()));
        h.succeedWhen(() -> {
            h.assertTrue(!companion.isWorking(), "Still chasing the enderman: " + companion.getLastTaskResult());
            h.assertTrue(companion.getLastTaskResult().contains("ушла далеко"), "Wrong report: " + companion.getLastTaskResult());
        });
    }

    /**
     * CREEP: at 11 health he does not fight a creeper (CompanionCreeperGuard.FIGHT_HEALTH), so «убей монстров» does not make it his
     * target either: the zombie is fought, the creeper never, and the order ends saying why it is left.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void huntLeavesACreeperHeWouldNotFight(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.DIAMOND_SWORD));
        companion.setHealth(11);
        var creeper = h.spawn(EntityType.CREEPER, 19, 1, 16); creeper.setNoAi(true);
        var zombie = h.spawn(EntityType.ZOMBIE, 24, 1, 16); zombie.setNoAi(true);
        h.assertTrue(companion.startWork("hunt_mobs", "", 1).success(), "Hunt refused");
        h.onEachTick(() -> h.assertTrue(companion.getTarget() != creeper, "The creeper became his target at " + companion.getHealth() + " health"));
        h.succeedWhen(() -> {
            String said = companion.getLastTaskResult();
            h.assertTrue(!companion.isWorking(), "Still hunting: " + said);
            h.assertTrue(!zombie.isAlive() && creeper.isAlive(), "Zombie alive " + zombie.isAlive() + ", creeper alive " + creeper.isAlive());
            h.assertTrue(said.contains("крипер"), "The creeper left is not told: " + said);
        });
    }

    /** CREEP, hurt mid-fight: the creeper he went for at 14 health is let go at 11, the zombie fought, and the order says why the creeper is left. */
    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void huntLetsGoOfACreeperOnceHurt(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.DIAMOND_SWORD));
        companion.setHealth(14);
        var creeper = h.spawn(EntityType.CREEPER, 19, 1, 16); creeper.setNoAi(true); creeper.setInvulnerable(true);
        var zombie = h.spawn(EntityType.ZOMBIE, 24, 1, 16); zombie.setNoAi(true);
        h.assertTrue(companion.startWork("hunt_mobs", "", 1).success(), "Hunt refused");
        boolean[] hurt = {false};
        int[] heldSince = {-1};
        h.onEachTick(() -> {
            if (!hurt[0] && companion.getTarget() == creeper) { companion.setHealth(11); hurt[0] = true; heldSince[0] = (int) h.getTick(); }
            if (hurt[0] && companion.getTarget() == creeper && companion.getHealth() <= 12)
                h.assertTrue(h.getTick() - heldSince[0] < 5, "Still after the creeper at " + companion.getHealth() + " health");
        });
        h.succeedWhen(() -> {
            String said = companion.getLastTaskResult();
            h.assertTrue(hurt[0], "The creeper was never his target at 14 health");
            h.assertTrue(!companion.isWorking() && !zombie.isAlive() && said.contains("Остался крипер"), "Zombie alive " + zombie.isAlive() + ": " + said);
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 200)
    public static void huntWithNoTargetSaysSoNotDone(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        var piglin = h.spawn(EntityType.ZOMBIFIED_PIGLIN, 19, 1, 16); piglin.setNoAi(true);
        h.assertTrue(companion.startWork("hunt_mobs", "", 1).success(), "Hunt refused");
        h.succeedWhen(() -> {
            String said = companion.getLastTaskResult();
            h.assertTrue(!companion.isWorking(), "Still hunting: " + said);
            h.assertTrue(said.contains("не нашёл") && !said.contains("закончил"), "No target, yet: " + said);
            h.assertTrue(said.toLowerCase(java.util.Locale.ROOT).contains("пиглин"),"The spared piglins are not named: " + said);
        });
    }

    /** The game's classes make a hoglin an animal, not a monster; for the player beside it, it is one. */
    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void hoglinBesideThePlayerIsMet(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.DIAMOND_SWORD));
        var hoglin = h.spawn(EntityType.HOGLIN, 13, 1, 16); hoglin.setNoAi(true);
        boolean[] fighting = {false};
        h.onEachTick(() -> fighting[0] |= companion.fighting());
        h.succeedWhen(() -> {
            h.assertTrue(!hoglin.isAlive(), "The hoglin beside the player is still alive");
            h.assertTrue(fighting[0], "Hitting a hoglin was no fight for him");
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void hoglinThatHitThePlayerIsAnswered(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.DIAMOND_SWORD));
        var hoglin = h.spawn(EntityType.HOGLIN, 26, 1, 16); hoglin.setNoAi(true);
        h.runAtTickTime(5, () -> owner(h, companion).setLastHurtByMob(hoglin));
        h.succeedWhen(() -> h.assertTrue(!hoglin.isAlive(), "The hoglin that hit the player is still alive"));
    }

    @GameTest(template = "tall_tree", timeoutTicks = 600)
    public static void huntTakesTheHoglin(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.DIAMOND_SWORD));
        var hoglin = h.spawn(EntityType.HOGLIN, 19, 1, 16); hoglin.setNoAi(true);
        h.assertTrue(companion.startWork("hunt_mobs", "", 1).success(), "Hunt refused");
        h.succeedWhen(() -> {
            h.assertTrue(!companion.isWorking(), "Still hunting: " + companion.getLastTaskResult());
            h.assertTrue(!hoglin.isAlive(), "The hunt left the hoglin alive: " + companion.getLastTaskResult());
        });
    }

    @GameTest(template = "tall_tree", timeoutTicks = 100)
    public static void hoglinFightDoesNotLeadAwayFromThePlayer(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        var hoglin = h.spawn(EntityType.HOGLIN, 28, 1, 26); hoglin.setNoAi(true);
        companion.teleportTo(h.absolutePos(new BlockPos(28, 1, 28)).getX() + .5, companion.getY(), h.absolutePos(new BlockPos(28, 1, 28)).getZ() + .5);
        h.runAtTickTime(3, () -> {
            var corner = h.absolutePos(new BlockPos(1, 1, 1));
            owner(h, companion).teleportTo(corner.getX() + .5, corner.getY(), corner.getZ() + .5);
        });
        h.runAtTickTime(6, () -> {
            companion.setTarget(hoglin);
            h.assertTrue(companion.getTarget() == hoglin, "Test setup: the hoglin did not become his target");
        });
        h.runAtTickTime(12, () -> {
            h.assertTrue(companion.getTarget() == null, "He went on after the hoglin far from the player");
            h.succeed();
        });
    }

    /** In the air the hunt only waits for the ground; the fight he is in stays his, as with a monster. */
    @GameTest(template = "tall_tree", timeoutTicks = 100)
    public static void hoglinStaysHisTargetWhileTheHuntWaits(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        var hoglin = h.spawn(EntityType.HOGLIN, 26, 1, 16); hoglin.setNoAi(true);
        h.runAtTickTime(5, () -> {
            h.assertTrue(companion.startWork("hunt_animals", "minecraft:cow", 1).success(), "Hunt refused");
            companion.teleportTo(companion.getX(), companion.getY() + 8, companion.getZ());
            companion.setOnGround(false);
            companion.setTarget(hoglin);
        });
        h.runAtTickTime(8, () -> {
            h.assertTrue(companion.isWorking(), "Test setup: the hunt did not wait: " + companion.getLastTaskResult());
            h.assertTrue(companion.getTarget() == hoglin, "The hunt took the hoglin from his target");
            h.succeed();
        });
    }

    private static CompanionEntity setup(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        CompanionEntity companion = h.spawn(AICompanionMod.COMPANION.get(), 16, 1, 16);
        var player = h.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.SURVIVAL);
        player.teleportTo(companion.getX() - 2, companion.getY(), companion.getZ() - 2);
        companion.setOwnerId(player.getUUID());
        player.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        CompanionEvents.getOwnedCompanion(player);
        return companion;
    }

    private static ServerPlayer owner(GameTestHelper h, CompanionEntity companion) {
        return h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
    }
}
