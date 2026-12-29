package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionNewYearCommands;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.entity.CompanionNewYear;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.time.LocalDate;

/** The New Year's Oleg: the hat's dates, the snowball game, the salute and the greeting. No test reads the computer's clock. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionNewYearTests {
    @GameTest(template = "empty")
    public static void theHatIsWornFromTheTwentiethToTheTenth(GameTestHelper h) {
        for (String day : new String[]{"2026-12-20", "2026-12-31", "2027-01-01", "2027-01-10"})
            h.assertTrue(CompanionNewYear.hatSeason(LocalDate.parse(day)), "No hat on " + day);
        for (String day : new String[]{"2026-12-19", "2027-01-11", "2027-07-01", "2026-11-25"})
            h.assertTrue(!CompanionNewYear.hatSeason(LocalDate.parse(day)), "A hat on " + day);
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void onlyAWholeAskForSnowballsStartsTheGame(GameTestHelper h) {
        for (String phrase : new String[]{"давай в снежки", "Олег, сыграем в снежки!", "в снежки", "поиграй со мной в снежки", "давай поиграем в снежки?",
                "го в снежки", "давай покидаемся снежками", "сыграем в снежки, Олег"})
            h.assertTrue(CompanionNewYearCommands.SNOWBALLS.equals(CompanionLocalCommands.route(phrase, "Олег")),
                    phrase + " -> " + CompanionLocalCommands.route(phrase, "Олег"));
        for (String phrase : new String[]{"не хочу в снежки", "добудь снежки", "дай снежки", "мы вчера играли в снежки", "давай не будем в снежки",
                "сыграем в снежки завтра"})
            h.assertTrue(!CompanionNewYearCommands.SNOWBALLS.equals(CompanionLocalCommands.route(phrase, "Олег")), "Taken for the game: " + phrase);
        h.assertTrue(!CompanionLocalCommands.cancelsPlans(CompanionNewYearCommands.SNOWBALLS), "The ask drops the player's plans");
        h.succeed();
    }

    /** Real snowballs leave his bag, each that reaches the player is counted, and at five the game is over by itself. */
    @GameTest(template = "empty", batch = "newyear_throws", timeoutTicks = 600)
    public static void heThrowsRealSnowballsAndWinsAtFive(GameTestHelper h) {
        ground(h);
        CompanionEntity c = game(h, 8);
        h.assertTrue(c.newYear().playing(), "No game: " + c.autonomyLine());
        h.succeedWhen(() -> {
            h.assertTrue(c.newYear().hitsOnPlayer() == 5 && !c.newYear().active(), "Hits " + c.newYear().hitsOnPlayer() + ", bag " + count(c, Items.SNOWBALL));
            h.assertTrue(count(c, Items.SNOWBALL) == 3, "Not five snowballs spent: " + count(c, Items.SNOWBALL));
            h.assertTrue(c.autonomyLine().contains("у меня 5, у тебя 0"), "No score: " + c.autonomyLine());
        });
    }

    @GameTest(template = "empty", batch = "newyear_out", timeoutTicks = 600)
    public static void theGameEndsWhenHisSnowballsRunOut(GameTestHelper h) {
        ground(h);
        CompanionEntity c = game(h, 2);
        h.succeedWhen(() -> h.assertTrue(!c.newYear().active() && count(c, Items.SNOWBALL) == 0 && c.newYear().hitsOnPlayer() == 2,
                "Hits " + c.newYear().hitsOnPlayer() + ", active " + c.newYear().active()));
    }

    /** The player's snowball is a point of the game: no grumble, no grudge, no one to fight, and no end of the game. */
    @GameTest(template = "empty", batch = "newyear_hit", timeoutTicks = 200)
    public static void thePlayersSnowballIsAPointNotABlow(GameTestHelper h) {
        ground(h);
        CompanionEntity c = game(h, 16);
        ServerPlayer player = owner(h, c);
        h.runAfterDelay(5, () -> {
            var ball = new Snowball(h.getLevel(), player);
            var from = c.position().add(0, 1, -1.2);
            ball.setPos(from.x, from.y, from.z);
            ball.setDeltaMovement(0, 0, .8);
            h.getLevel().addFreshEntity(ball);
        });
        h.runAfterDelay(15, () -> {
            h.assertTrue(c.newYear().hitsOnHim() == 1, "Not counted: " + c.newYear().hitsOnHim());
            h.assertTrue(c.newYear().playing(), "The snowball ended the game: " + c.autonomyLine());
            h.assertTrue(c.getTarget() == null && c.getLastHurtByMob() == null, "Taken for an attack by " + c.getLastHurtByMob());
            h.succeed();
        });
    }

    /** The player walks up to him: he steps off and keeps a few blocks between them. */
    @GameTest(template = "empty", batch = "newyear_distance", timeoutTicks = 400)
    public static void heKeepsHisDistanceInTheGame(GameTestHelper h) {
        ground(h);
        CompanionEntity c = game(h, 64);
        ServerPlayer player = owner(h, c);
        var close = h.absoluteVec(new net.minecraft.world.phys.Vec3(11.5, GROUND + 1, 16.5));
        player.teleportTo(close.x, close.y, close.z);
        h.succeedWhen(() -> h.assertTrue(c.distanceTo(player) >= 4.5, "Still " + c.distanceTo(player) + " blocks off"));
    }

    @GameTest(template = "empty", batch = "newyear_stop", timeoutTicks = 200)
    public static void stopAndAnyOrderEndTheGame(GameTestHelper h) {
        ground(h);
        CompanionEntity c = game(h, 16);
        ServerPlayer player = owner(h, c);
        CompanionEvents.executeAction(player, "stop", "", 1);
        h.assertTrue(!c.newYear().active(), "Stop left the game on");
        c.newYear().snowballs(player);
        h.assertTrue(c.newYear().playing(), "No second game: " + c.autonomyLine());
        CompanionEvents.executeAction(player, "follow", "", 1);
        h.assertTrue(!c.newYear().active(), "A new order left the game on");
        h.runAfterDelay(60, () -> {
            h.assertTrue(count(c, Items.SNOWBALL) == 16, "He still throws: " + count(c, Items.SNOWBALL));
            h.succeed();
        });
    }

    @GameTest(template = "empty", batch = "newyear_monster", timeoutTicks = 200)
    public static void aMonsterEndsTheGame(GameTestHelper h) {
        ground(h);
        CompanionEntity c = game(h, 16);
        var zombie = h.spawn(EntityType.ZOMBIE, 20, GROUND + 1, 20);
        zombie.setNoAi(true);
        h.runAfterDelay(20, () -> {
            h.assertTrue(!c.newYear().active(), "He plays on beside a zombie");
            c.newYear().snowballs(owner(h, c));
            h.assertTrue(!c.newYear().active(), "A game began beside a zombie");
            zombie.discard();
            h.succeed();
        });
    }

    @GameTest(template = "empty", batch = "newyear_bystander", timeoutTicks = 200)
    public static void noThrowPastABystander(GameTestHelper h) {
        ground(h);
        var cow = h.spawn(EntityType.COW, 12, GROUND + 1, 16);
        cow.setNoAi(true);
        CompanionEntity c = game(h, 16);
        h.onEachTick(() -> {
            // Held where the cow is between them.
            var at = h.absoluteVec(new net.minecraft.world.phys.Vec3(9.5, GROUND + 1, 16.5));
            c.teleportTo(at.x, at.y, at.z);
            c.getNavigation().stop();
        });
        h.runAfterDelay(100, () -> {
            h.assertTrue(c.newYear().playing(), "No game: " + c.autonomyLine());
            h.assertTrue(count(c, Items.SNOWBALL) == 16, "He threw past the cow: " + count(c, Items.SNOWBALL));
            cow.discard();
            h.succeed();
        });
    }

    @GameTest(template = "empty", batch = "newyear_none", timeoutTicks = 200)
    public static void withoutSnowballsOrSnowHeSaysSoAndTheSwitchIsKept(GameTestHelper h) {
        ground(h);
        CompanionEntity c = game(h, 0);
        h.assertTrue(!c.newYear().active() && c.autonomyLine().toLowerCase(java.util.Locale.ROOT).contains("снеж"), "Said: " + c.autonomyLine());
        c.setItem(0, new ItemStack(Items.SNOWBALL, 4));
        c.newYear().setOn(false);
        c.newYear().snowballs(owner(h, c));
        h.assertTrue(!c.newYear().active() && c.autonomyLine().contains("выключен"), "The switch was not kept: " + c.autonomyLine());
        c.newYear().setOn(true);
        c.newYear().snowballs(owner(h, c));
        h.assertTrue(c.newYear().playing(), "No game with the switch on: " + c.autonomyLine());
        c.newYear().setOn(false);
        h.assertTrue(!c.newYear().active(), "Switched off, he plays on");
        h.succeed();
    }

    /** No snowballs but snow beside him: he digs real ones with a shovel and then plays. */
    @GameTest(template = "empty", batch = "newyear_gather", timeoutTicks = 1200)
    public static void heGathersRealSnowFirst(GameTestHelper h) {
        ground(h);
        for (int x = 4; x < 8; x++) for (int z = 14; z < 19; z++) h.setBlock(new BlockPos(x, GROUND + 1, z), Blocks.SNOW_BLOCK);
        CompanionEntity c = spawn(h);
        c.setItem(0, new ItemStack(Items.IRON_SHOVEL));
        c.newYear().aimExactly();
        c.newYear().snowballs(owner(h, c));
        h.assertTrue(c.newYear().active() && !c.newYear().playing(), "Not gathering: " + c.autonomyLine());
        h.succeedWhen(() -> h.assertTrue(c.newYear().playing() || c.newYear().hitsOnPlayer() > 0, "No game yet: " + c.getLastTaskResult()));
    }

    @GameTest(template = "empty")
    public static void theSaluteIsAskedInWholePhrases(GameTestHelper h) {
        for (String[] pair : new String[][]{{"запусти фейерверк", "3"}, {"Олег, давай салют!", "3"}, {"давай фейерверк", "3"}, {"запусти 5 ракет", "5"},
                {"запусти два салюта", "2"}, {"устрой нам салют", "3"}, {"бахни фейерверк, Олег", "3"}, {"запусти ракету", "3"}, {"запусти одну ракету", "1"},
                {"запусти 100 фейерверков", "5"}, {"сделай салют", "3"}})
            h.assertTrue((CompanionNewYearCommands.FIREWORKS + pair[1]).equals(CompanionLocalCommands.route(pair[0], "Олег")),
                    pair[0] + " -> " + CompanionLocalCommands.route(pair[0], "Олег"));
        for (String phrase : new String[]{"салют", "салют, Олег", "сделай 3 ракеты", "дай ракеты", "не запускай фейерверк", "что такое фейерверк",
                "запусти фейерверк, когда стемнеет"}) {
            String command = CompanionLocalCommands.route(phrase, "Олег");
            h.assertTrue(command == null || !command.startsWith(CompanionNewYearCommands.FIREWORKS), "Taken for a salute: " + phrase);
        }
        h.succeed();
    }

    /** Real rockets leave his bag one at a time, as many as were asked. */
    @GameTest(template = "empty", batch = "newyear_salute", timeoutTicks = 300, skyAccess = true)
    public static void theSaluteSpendsRealRockets(GameTestHelper h) {
        ground(h);
        CompanionEntity c = spawn(h);
        c.setItem(0, rockets(8));
        c.newYear().fireworks(owner(h, c), 3);
        h.assertTrue(c.newYear().saluting(), "No salute: " + c.autonomyLine());
        h.runAfterDelay(20, () -> h.assertTrue(count(c, Items.FIREWORK_ROCKET) == 7, "Not one at a time: " + count(c, Items.FIREWORK_ROCKET)));
        h.runAfterDelay(120, () -> {
            h.assertTrue(!c.newYear().active() && count(c, Items.FIREWORK_ROCKET) == 5, "Left " + count(c, Items.FIREWORK_ROCKET));
            h.succeed();
        });
    }

    /** No rockets: he crafts them by the game's recipes, with a star when there is powder for it and a dye. */
    @GameTest(template = "empty", batch = "newyear_craft", timeoutTicks = 300, skyAccess = true)
    public static void heCraftsStarRocketsFromHisBag(GameTestHelper h) {
        ground(h);
        CompanionEntity c = spawn(h);
        c.setItem(0, new ItemStack(Items.PAPER, 2));
        c.setItem(1, new ItemStack(Items.GUNPOWDER, 5));
        c.setItem(2, new ItemStack(Items.RED_DYE));
        c.newYear().fireworks(owner(h, c), 2);
        h.assertTrue(c.newYear().saluting(), "No salute: " + c.autonomyLine());
        h.assertTrue(count(c, Items.PAPER) == 1 && count(c, Items.GUNPOWDER) == 3 && count(c, Items.RED_DYE) == 0 && count(c, Items.FIREWORK_ROCKET) == 3,
                "Not crafted from the bag: " + c.getStoredItemsSummary());
        for (int slot = 0; slot < c.getContainerSize(); slot++) {
            var stack = c.getItem(slot);
            if (stack.is(Items.FIREWORK_ROCKET)) h.assertTrue(
                    !stack.get(net.minecraft.core.component.DataComponents.FIREWORKS).explosions().isEmpty(), "A rocket with no star");
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "newyear_plain", timeoutTicks = 100, skyAccess = true)
    public static void withoutADyeHeSaysThereWillBeNoBurst(GameTestHelper h) {
        ground(h);
        CompanionEntity c = spawn(h);
        ServerPlayer player = owner(h, c);
        c.newYear().fireworks(player, 2);
        h.assertTrue(!c.newYear().active() && c.autonomyLine().contains("бумаг"), "Said: " + c.autonomyLine());
        c.setItem(0, new ItemStack(Items.PAPER));
        c.setItem(1, new ItemStack(Items.GUNPOWDER));
        c.newYear().fireworks(player, 1);
        h.assertTrue(c.newYear().saluting() && count(c, Items.FIREWORK_ROCKET) == 3, "No plain rockets: " + c.autonomyLine());
        String said = c.autonomyLine().toLowerCase(java.util.Locale.ROOT).replace('ё', 'е');
        h.assertTrue(said.contains("звезд") || said.contains("взрыв"), "No word of the star: " + said);
        h.succeed();
    }

    /** A player with wings flies on plain rockets: the salute leaves them alone, however it was asked. */
    @GameTest(template = "empty", batch = "newyear_wings", timeoutTicks = 100, skyAccess = true)
    public static void plainRocketsOfAFlyingPlayerAreKept(GameTestHelper h) {
        ground(h);
        CompanionEntity c = spawn(h);
        ServerPlayer player = owner(h, c);
        player.getInventory().add(new ItemStack(Items.ELYTRA));
        c.setItem(0, new ItemStack(Items.FIREWORK_ROCKET, 16));
        c.setItem(1, new ItemStack(Items.PAPER, 4));
        c.setItem(2, new ItemStack(Items.GUNPOWDER, 4));
        c.newYear().fireworks(player, 3);
        h.assertTrue(!c.newYear().active() && count(c, Items.FIREWORK_ROCKET) == 16 && count(c, Items.PAPER) == 4,
                "Flight rockets touched: " + c.getStoredItemsSummary());
        h.succeed();
    }

    /** The default test arena has a lid of barriers: a roof. */
    @GameTest(template = "empty", batch = "newyear_roof", timeoutTicks = 100)
    public static void noSaluteUnderARoof(GameTestHelper h) {
        ground(h);
        CompanionEntity c = spawn(h);
        for (int x = 8; x <= 10; x++) for (int z = 15; z <= 17; z++) h.setBlock(new BlockPos(x, GROUND + 4, z), Blocks.STONE);
        c.setItem(0, rockets(4));
        c.newYear().fireworks(owner(h, c), 3);
        h.assertTrue(!c.newYear().active() && count(c, Items.FIREWORK_ROCKET) == 4, "A salute under a roof: " + c.autonomyLine());
        h.succeed();
    }

    @GameTest(template = "empty", batch = "newyear_nether", timeoutTicks = 200)
    public static void noSaluteInTheNether(GameTestHelper h) {
        var nether = h.getLevel().getServer().getLevel(net.minecraft.world.level.Level.NETHER);
        CompanionEntity c = AICompanionMod.COMPANION.get().create(nether);
        c.setPos(8.5, 70, 8.5);
        ServerPlayer player = h.makeMockServerPlayerInLevel();
        c.setItem(0, rockets(4));
        c.newYear().fireworks(player, 3);
        h.assertTrue(!c.newYear().active() && count(c, Items.FIREWORK_ROCKET) == 4 && c.autonomyLine().contains("Незер"), "Said: " + c.autonomyLine());
        h.succeed();
    }

    @GameTest(template = "empty", batch = "newyear_salute_stop", timeoutTicks = 200, skyAccess = true)
    public static void stopEndsTheSaluteAndTheSwitchForbidsIt(GameTestHelper h) {
        ground(h);
        CompanionEntity c = spawn(h);
        ServerPlayer player = owner(h, c);
        c.setItem(0, rockets(8));
        c.newYear().setOn(false);
        c.newYear().fireworks(player, 3);
        h.assertTrue(!c.newYear().active() && c.autonomyLine().contains("выключен"), "The switch was not kept: " + c.autonomyLine());
        c.newYear().setOn(true);
        c.newYear().fireworks(player, 5);
        CompanionEvents.executeAction(player, "stop", "", 1);
        h.assertTrue(!c.newYear().active(), "Stop left the salute on");
        h.runAfterDelay(80, () -> {
            h.assertTrue(count(c, Items.FIREWORK_ROCKET) == 8, "Still launching: " + count(c, Items.FIREWORK_ROCKET));
            h.succeed();
        });
    }

    /** 1 January, the clock given: a greeting and up to three rockets, once a year. */
    @GameTest(template = "empty", batch = "newyear_greeting", timeoutTicks = 500, skyAccess = true)
    public static void heGreetsOnceAYearAndSalutes(GameTestHelper h) {
        ground(h);
        CompanionEntity c = spawn(h);
        ServerPlayer player = owner(h, c);
        c.setLifestyle(false, true);
        c.setItem(0, rockets(8));
        LocalDate[] today = {LocalDate.parse("2026-12-31")};
        c.newYear().setToday(() -> today[0]);
        h.runAfterDelay(140, () -> {
            h.assertTrue(player.getPersistentData().getCompound(net.minecraft.world.entity.player.Player.PERSISTED_NBT_TAG)
                    .getInt(CompanionNewYear.GREETED) == 0, "Greeted on the 31st");
            today[0] = LocalDate.parse("2027-01-01");
        });
        h.runAfterDelay(300, () -> {
            h.assertTrue(count(c, Items.FIREWORK_ROCKET) == 5 && !c.newYear().active(), "Not three rockets: " + count(c, Items.FIREWORK_ROCKET));
            h.assertTrue(player.getPersistentData().getCompound(net.minecraft.world.entity.player.Player.PERSISTED_NBT_TAG)
                    .getInt(CompanionNewYear.GREETED) == 2027, "The year was not kept");
            today[0] = LocalDate.parse("2027-01-02");
        });
        h.runAfterDelay(450, () -> {
            h.assertTrue(count(c, Items.FIREWORK_ROCKET) == 5, "Greeted twice in a year");
            h.succeed();
        });
    }

    @GameTest(template = "empty", batch = "newyear_greeting_off", timeoutTicks = 300, skyAccess = true)
    public static void noGreetingSwitchedOffOrInAFight(GameTestHelper h) {
        ground(h);
        CompanionEntity c = spawn(h);
        ServerPlayer player = owner(h, c);
        c.setLifestyle(false, true);
        c.setItem(0, rockets(8));
        c.newYear().setToday(() -> LocalDate.parse("2027-01-01"));
        c.newYear().setOn(false);
        var zombie = new net.minecraft.world.entity.monster.Zombie[1];
        h.runAfterDelay(140, () -> {
            zombie[0] = h.spawn(EntityType.ZOMBIE, 20, GROUND + 1, 20);
            zombie[0].setNoAi(true);
            zombie[0].setInvulnerable(true);
            c.newYear().setOn(true);
        });
        h.runAfterDelay(200, () -> {
            h.assertTrue(player.getPersistentData().getCompound(net.minecraft.world.entity.player.Player.PERSISTED_NBT_TAG)
                    .getInt(CompanionNewYear.GREETED) == 0 && count(c, Items.FIREWORK_ROCKET) == 8, "Greeted switched off or in a fight");
            zombie[0].discard();
            h.succeed();
        });
    }

    private static ItemStack rockets(int count) {
        var stack = new ItemStack(Items.FIREWORK_ROCKET, count);
        stack.set(net.minecraft.core.component.DataComponents.FIREWORKS, new net.minecraft.world.item.component.Fireworks(1, java.util.List.of(
                new net.minecraft.world.item.component.FireworkExplosion(net.minecraft.world.item.component.FireworkExplosion.Shape.SMALL_BALL,
                        it.unimi.dsi.fastutil.ints.IntList.of(0xFF0000), it.unimi.dsi.fastutil.ints.IntList.of(), false, false))));
        return stack;
    }

    private static final int GROUND = 2;

    private static void ground(GameTestHelper h) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) for (int y = 0; y <= GROUND + 6; y++) {
            boolean border = x == 0 || x == 31 || z == 0 || z == 31;
            h.setBlock(new BlockPos(x, y, z), y <= GROUND || border ? Blocks.BEDROCK : Blocks.AIR);
        }
    }

    /** Him at 9 16, the player seven blocks east of him. */
    private static CompanionEntity spawn(GameTestHelper h) {
        CompanionEntity companion = h.spawn(AICompanionMod.COMPANION.get(), 9, GROUND + 1, 16);
        var owner = h.makeMockServerPlayerInLevel();
        BlockPos stand = h.absolutePos(new BlockPos(16, GROUND + 1, 16));
        owner.teleportTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        companion.setOwnerId(owner.getUUID());
        owner.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        CompanionEvents.getOwnedCompanion(owner);
        companion.setSearchRadius(16);
        return companion;
    }

    private static CompanionEntity game(GameTestHelper h, int snowballs) {
        CompanionEntity c = spawn(h);
        if (snowballs > 0) c.setItem(0, new ItemStack(Items.SNOWBALL, snowballs));
        c.newYear().aimExactly();
        c.newYear().snowballs(owner(h, c));
        return c;
    }

    private static ServerPlayer owner(GameTestHelper h, CompanionEntity companion) {
        return h.getLevel().getServer().getPlayerList().getPlayer(companion.getOwnerId());
    }

    private static int count(CompanionEntity companion, net.minecraft.world.item.Item item) {
        int count = 0;
        for (int slot = 0; slot < companion.getContainerSize(); slot++) if (companion.getItem(slot).is(item)) count += companion.getItem(slot).getCount();
        return count;
    }
}
