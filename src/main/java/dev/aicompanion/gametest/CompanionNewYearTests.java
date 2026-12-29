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
