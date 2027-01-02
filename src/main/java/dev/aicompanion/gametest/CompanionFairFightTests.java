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

    /** The player's dog attacks whatever he strikes: after a slap at Oleg every standing dog bit him to death, and he never hits a pet back. */
    @GameTest(template = "tall_tree", timeoutTicks = 200)
    public static void thePlayersDogForgivesASlapToo(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        ServerPlayer owner = owner(h, companion);
        var dog = h.spawn(EntityType.WOLF, 18, 1, 16); dog.tame(owner); dog.setOrderedToSit(false);
        float[] left = {0};
        boolean[] onHim = {false}, onZombie = {false};
        var zombie = new net.minecraft.world.entity.monster.Zombie[1];
        h.onEachTick(() -> { onHim[0] |= dog.getTarget() == companion; onZombie[0] |= zombie[0] != null && dog.getTarget() == zombie[0]; });
        h.runAtTickTime(5, () -> {
            owner.tickCount += 100; owner.attack(companion); left[0] = companion.getHealth();
            h.assertTrue(owner.getLastHurtMob() == companion && left[0] < companion.getMaxHealth(), "Test setup: the slap did not land");
        });
        h.runAtTickTime(105, () -> {
            h.assertTrue(!onHim[0] && companion.getHealth() >= left[0], "The player's dog went for him: " + companion.getHealth() + " health of " + left[0]);
            zombie[0] = h.spawn(EntityType.ZOMBIE, 14, 1, 12); zombie[0].setNoAi(true);
            zombie[0].setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET));
            owner.tickCount += 100; owner.attack(zombie[0]);
        });
        h.runAtTickTime(130, () -> { h.assertTrue(onZombie[0], "The dog no longer helps the player against a zombie"); h.succeed(); });
    }

    /**
     * Monsters somebody keeps, each of them after the player: a zombie villager with a golden apple in it, one splashed for it, one held in a boat, a
     * zombie with a name tag. Met on sight, the first two took the player's potion and apple with them. An ordinary zombie beside them is still
     * met, and the named one is once it has struck the player.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 500)
    public static void monstersSomebodyKeepsAreLeftAlone(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        ServerPlayer owner = owner(h, companion);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        var weakness = new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.WEAKNESS, 20 * 90);
        var cured = h.spawn(EntityType.ZOMBIE_VILLAGER, 12, 1, 12);
        cured.addEffect(weakness);
        owner.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Items.GOLDEN_APPLE));
        cured.interact(owner, net.minecraft.world.InteractionHand.MAIN_HAND);
        h.assertTrue(cured.isConverting(), "Test setup: the apple did not take");
        var splashed = h.spawn(EntityType.ZOMBIE_VILLAGER, 16, 1, 12);
        splashed.addEffect(new net.minecraft.world.effect.MobEffectInstance(weakness));
        var held = h.spawn(EntityType.ZOMBIE_VILLAGER, 12, 1, 16);
        h.assertTrue(held.startRiding(h.spawn(EntityType.BOAT, 12, 1, 16), true), "Test setup: not in the boat");
        var named = h.spawn(EntityType.ZOMBIE, 18, 1, 14); named.setCustomName(net.minecraft.network.chat.Component.literal("Гоша"));
        var plain = h.spawn(EntityType.ZOMBIE, 14, 1, 18);
        var kept = new java.util.LinkedHashMap<net.minecraft.world.entity.Mob, String>();
        kept.put(cured, "the converting one"); kept.put(splashed, "the splashed one"); kept.put(held, "the one in the boat"); kept.put(named, "the named one");
        for (var mob : new net.minecraft.world.entity.Mob[]{cured, splashed, held, named, plain}) {
            mob.setNoAi(true); mob.setTarget(owner); mob.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET));
        }
        var attacked = new java.util.LinkedHashSet<String>();
        h.onEachTick(() -> { if (h.getTick() <= 300) kept.forEach((mob, what) -> { if (companion.getTarget() == mob || !mob.isAlive() || mob.getHealth() < mob.getMaxHealth()) attacked.add(what); }); });
        h.runAtTickTime(300, () -> {
            h.assertTrue(attacked.isEmpty(), "He went for " + attacked);
            h.assertTrue(!plain.isAlive(), "The ordinary zombie beside the player is still alive");
            owner.hurt(owner.damageSources().mobAttack(named), 1);
        });
        h.succeedWhen(() -> h.assertTrue(h.getTick() > 300 && !named.isAlive(), "The named zombie that struck the player is still alive"));
    }

    /** He is at a zombie villager already, by his own sight or on «убей монстров», when the player splashes it with weakness for the cure: he lets it go. */
    @GameTest(template = "tall_tree", timeoutTicks = 300)
    public static void aZombieVillagerSplashedInTheFightIsLetGo(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        var sick = h.spawn(EntityType.ZOMBIE_VILLAGER, 14, 1, 17);
        sick.setNoAi(true); sick.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET));
        long[] splashed = {-1};
        float[] left = {0};
        h.onEachTick(() -> {
            if (splashed[0] < 0 && sick.getHealth() < sick.getMaxHealth()) {
                sick.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.WEAKNESS, 20 * 90));
                splashed[0] = h.getTick(); left[0] = sick.getHealth();
                h.assertTrue(companion.getTarget() == sick, "Test setup: it is not his target");
            }
        });
        boolean[] ordered = {false};
        h.succeedWhen(() -> {
            h.assertTrue(splashed[0] >= 0 && h.getTick() > splashed[0] + 60, "Waiting for the fight");
            if (sick.getHealth() < left[0] || !sick.isAlive()) h.fail("He struck on after the splash: " + sick.getHealth() + " health of " + left[0]);
            if (!ordered[0]) {
                ordered[0] = true; sick.removeAllEffects();
                h.assertTrue(companion.startWork("hunt_mobs", "", 1).success(), "Hunt refused");
                sick.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.WEAKNESS, 20 * 90));
                splashed[0] = h.getTick();
                h.fail("The order has just begun");
            }
            h.assertTrue(!companion.isWorking(), "The order waits for one it must not strike: " + companion.getLastTaskResult());
        });
    }

    /** A snow golem at the same zombie hits him with a snowball: an ally's stray shot, and the golem died of one blow for it. A wild wolf that bites him is answered. */
    @GameTest(template = "tall_tree", timeoutTicks = 300)
    public static void aSnowGolemsStraySnowballIsForgiven(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        var golem = h.spawn(EntityType.SNOW_GOLEM, 21, 1, 16);
        boolean[] turned = {false};
        h.onEachTick(() -> turned[0] |= companion.getTarget() == golem);
        h.runAtTickTime(5, () -> {
            var ball = new net.minecraft.world.entity.projectile.Snowball(h.getLevel(), golem);
            ball.setPos(companion.getX() + 2, companion.getEyeY() - .3, companion.getZ());
            ball.shoot(-1, 0, 0, 1.5F, 0);
            h.getLevel().addFreshEntity(ball);
        });
        h.runAtTickTime(12, () -> h.assertTrue(companion.getLastHurtByMob() == golem, "Test setup: the snowball did not hit"));
        h.runAtTickTime(110, () -> {
            h.assertTrue(!turned[0] && golem.isAlive(), "He went for the snow golem, alive " + golem.isAlive());
            var wolf = h.spawn(EntityType.WOLF, 18, 1, 16);
            wolf.setTarget(companion);
            wolf.doHurtTarget(companion);
            h.succeedWhen(() -> h.assertTrue(companion.getTarget() == wolf || !wolf.isAlive(), "The wolf that bites him is not answered"));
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

    /** Game 29.12: at half health with nothing to eat he said «отступаю. Убил: 0», and then killed the two on him: the order ends, the words own up to the blows. */
    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void huntWithNoFoodSaysHeStillStrikesWhoIsOnHim(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.DIAMOND_SWORD));
        var zombie = h.spawn(EntityType.ZOMBIE, 18, 1, 16); zombie.setNoAi(true);
        zombie.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET));
        zombie.setTarget(companion);
        companion.setHealth(9);
        h.assertTrue(companion.startWork("hunt_mobs", "", 1).success(), "Hunt refused");
        h.succeedWhen(() -> {
            h.assertTrue(!companion.isWorking(), "Still hunting: " + companion.getLastTaskResult());
            String said = companion.getLastTaskResult();
            h.assertTrue(said.contains("есть нечего") && said.contains("кто полезет за мной, получит") && !said.contains("Убил: 0"), "Said: " + said);
            h.assertTrue(!zombie.isAlive(), "The zombie on him was not struck");
        });
    }

    /** Game 29.12: he killed the zombie by himself while the model was answering «убей зомби», and then said there was none near. */
    @GameTest(template = "tall_tree", timeoutTicks = 100)
    public static void anOrderThatComesAfterHisOwnKillIsToldOfIt(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.DIAMOND_SWORD));
        // The orders' own results: picking up what the zombie dropped writes over the last status.
        long[] order = {0};
        h.assertTrue(CompanionEvents.executeAction(owner(h, companion), "hunt_mobs", "", 1).success(), "Refused");
        order[0] = companion.activeWorkId();
        h.runAfterDelay(10, () -> {
            h.assertTrue(companion.workResult(order[0]).message().contains("рядом не нашёл"), "With no kill: " + companion.workResult(order[0]).message());
            var zombie = h.spawn(EntityType.ZOMBIE, 18, 1, 16); zombie.setNoAi(true);
            zombie.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET));
            zombie.setHealth(1);
            companion.doHurtTarget(zombie);
            h.assertTrue(!zombie.isAlive(), "Test setup: not killed");
            CompanionEvents.executeAction(owner(h, companion), "hunt_mobs", "", 1);
            order[0] = companion.activeWorkId();
        });
        h.runAfterDelay(20, () -> {
            h.assertTrue(companion.workResult(order[0]).message().equals("Уже убил, пока ты говорил: 1."), "Said: " + companion.workResult(order[0]).message());
            // Told once; and who stands by untouched is still named.
            var second = h.spawn(EntityType.ZOMBIE, 18, 1, 16); second.setNoAi(true);
            second.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET));
            second.setHealth(1);
            companion.doHurtTarget(second);
            h.spawn(EntityType.ZOMBIFIED_PIGLIN, 20, 1, 16).setNoAi(true);
            CompanionEvents.executeAction(owner(h, companion), "hunt_mobs", "", 1);
            order[0] = companion.activeWorkId();
        });
        h.runAfterDelay(30, () -> {
            String said = companion.workResult(order[0]).message();
            h.assertTrue(said.startsWith("Уже убил, пока ты говорил: 1.") && said.contains("Пиглинов не трогаю"), "By the piglin: " + said);
            CompanionEvents.executeAction(owner(h, companion), "hunt_mobs", "", 1);
            order[0] = companion.activeWorkId();
        });
        h.runAfterDelay(40, () -> {
            h.assertTrue(companion.workResult(order[0]).message().startsWith("Монстров рядом не нашёл."), "Told again: " + companion.workResult(order[0]).message());
            h.succeed();
        });
    }

    /** «Стой, не бей!»: he stands and says that he still defends himself; with nobody on them there is nothing to add. */
    @GameTest(template = "tall_tree", timeoutTicks = 100)
    public static void toldToWaitInAFightHeSaysHeStillDefends(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        int calm = companion.autonomyLineSerial();
        CompanionEvents.executeAction(owner(h, companion), "wait", "", 1);
        h.assertTrue(companion.autonomyLineSerial() == calm, "Said with nobody near: " + companion.autonomyLine());
        // One he never strikes, and a creeper he is too hurt for: no promise.
        var named = h.spawn(EntityType.ZOMBIE, 14, 1, 16); named.setNoAi(true); named.setCustomName(net.minecraft.network.chat.Component.literal("Гоша"));
        named.setTarget(companion);
        var creeper = h.spawn(EntityType.CREEPER, 16, 1, 21); creeper.setNoAi(true); creeper.setTarget(companion);
        companion.setHealth(10);
        CompanionEvents.executeAction(owner(h, companion), "wait", "", 1);
        h.assertTrue(companion.autonomyLineSerial() == calm, "Promised a blow to one he does not strike: " + companion.autonomyLine());
        companion.setHealth(20);
        creeper.discard();
        var zombie = h.spawn(EntityType.ZOMBIE, 18, 1, 16); zombie.setNoAi(true);
        zombie.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET));
        zombie.setTarget(companion);
        CompanionEvents.executeAction(owner(h, companion), "wait", "", 1);
        h.assertTrue(companion.autonomyLineSerial() != calm && companion.autonomyLine().contains("полезет"), "Said: " + companion.autonomyLine());
        h.succeed();
    }

    /** An ordered target dies before Oleg gets there. He must not claim a kill or say he finished it off. */
    @GameTest(template = "tall_tree", timeoutTicks = 100)
    public static void noKillClaimWhenSomeoneElseFinishesTheHunt(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        var zombie = h.spawn(EntityType.ZOMBIE, 25, 1, 16);
        zombie.setNoAi(true);
        h.assertTrue(companion.startWork("hunt_mobs", "", 1).success(), "Hunt refused");
        zombie.kill();
        h.succeedWhen(() -> {
            h.assertTrue(!companion.isWorking(), "Still hunting");
            String report = companion.getLastTaskResult();
            h.assertTrue(report.contains("никого не добил") && !report.contains("закончил"), "Claimed another kill: " + report);
            String spoken = dev.aicompanion.client.CompanionDialogue.summarize(
                    java.util.List.of(new dev.aicompanion.client.PlannedAction("hunt_mobs", 0, 1)), report);
            h.assertTrue(spoken.contains("никого не добил"), "Lost the outcome: " + spoken);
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
        String pressed = dev.aicompanion.client.CompanionDialogue.summarize(hunt, "План остановлен: Меня сильно побили, есть нечего: отхожу, а кто полезет за мной, получит.");
        h.assertTrue(pressed.contains("кто полезет за мной"), "The words of who is on him were lost: " + pressed);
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

    /** «Убей монстров» beside a zombie with a name tag, then beside a zombie villager in a boat: both are left alone, and he says so, not that nobody is there. */
    @GameTest(template = "tall_tree", timeoutTicks = 300)
    public static void aHuntBesideAMonsterSomebodyKeepsSaysItIsSpared(GameTestHelper h) {
        CompanionEntity companion = setup(h);
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        var named = h.spawn(EntityType.ZOMBIE, 19, 1, 16); named.setCustomName(net.minecraft.network.chat.Component.literal("Гоша"));
        named.setNoAi(true); named.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET));
        net.minecraft.world.entity.Mob[] spared = {named};
        h.assertTrue(companion.startWork("hunt_mobs", "", 1).success(), "Hunt refused");
        h.succeedWhen(() -> {
            String said = companion.getLastTaskResult();
            h.assertTrue(!companion.isWorking(), "Still hunting: " + said);
            if (!spared[0].isAlive() || spared[0].getHealth() < spared[0].getMaxHealth()) h.fail("He struck " + spared[0].getName().getString());
            if (!said.contains("не трогаю") || said.contains("не нашёл")) h.fail("Beside " + spared[0].getName().getString() + " he says: " + said);
            if (spared[0] == named) {
                named.discard();
                var held = h.spawn(EntityType.ZOMBIE_VILLAGER, 19, 1, 16);
                held.setNoAi(true); held.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET));
                h.assertTrue(held.startRiding(h.spawn(EntityType.BOAT, 19, 1, 16), true), "Test setup: not in the boat");
                spared[0] = held;
                h.assertTrue(companion.startWork("hunt_mobs", "", 1).success(), "Second hunt refused");
                h.fail("The second order has just begun");
            }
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
