package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import com.google.gson.JsonParser;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionPlanCodec;
import dev.aicompanion.client.CompanionWorkCommands;
import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.client.WorkContext;
import dev.aicompanion.entity.CompanionDanger;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

/**
 * «Прикрой меня щитом» (ticket 72), the order given by its phrase: real skeletons shoot at the player, Oleg stands between them.
 * The player is a mock: the test moves it, clears its spawn protection, counts what it loses and heals it back.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionShieldCoverTests {
    private static final String ORDER = "Олег, прикрой меня щитом";

    private CompanionShieldCoverTests() { }

    /** Open ground, one skeleton ten blocks off: it dies of old age before the player loses three hearts, and Oleg never leaves him. */
    @GameTest(template = "tall_tree", timeoutTicks = 500, batch = "shield_cover")
    public static void heStandsBetweenTheSkeletonAndThePlayer(GameTestHelper h) {
        Scene s = scene(h, true);
        Mob skeleton = s.skeleton(16, 6);
        s.order(ORDER);
        s.watch(() -> {
            if (h.getTick() > 40) s.near(3.6);
            if (h.getTick() == 400) {
                h.assertTrue(s.lost <= 9, "The player lost " + s.lost);
                h.assertTrue(skeleton.isAlive(), "He went and killed the skeleton");
                h.assertTrue(s.c.getOffhandItem().getDamageValue() > 0, "No arrow ever met the shield");
                h.succeed();
            }
        });
    }

    /** The player backs away from the skeleton: Oleg goes with him, on the line. */
    @GameTest(template = "tall_tree", timeoutTicks = 500, batch = "shield_cover")
    public static void heKeepsTheLineWhileThePlayerWalksBackwards(GameTestHelper h) {
        Scene s = scene(h, true);
        s.place(16, 12);
        s.beside(16, 11);
        Mob skeleton = s.skeleton(16, 3);
        s.order(ORDER);
        int[] off = {0};
        s.watch(() -> {
            if (h.getTick() > 60 && h.getTick() <= 180) s.step(0, .12);
            if (h.getTick() > 60) {
                s.near(3.8);
                if (s.fromLine(skeleton) > 1.0) off[0]++;
            }
            if (h.getTick() == 260) {
                h.assertTrue(off[0] < 40, "Off the line for " + off[0] + " ticks");
                h.assertTrue(s.lost <= 9, "The player lost " + s.lost);
                h.succeed();
            }
        });
    }

    /** Two skeletons on one side: one place covers both, he faces one and does not spin between them. */
    @GameTest(template = "tall_tree", timeoutTicks = 500, batch = "shield_cover")
    public static void withTwoSkeletonsHeDoesNotToAndFro(GameTestHelper h) {
        Scene s = scene(h, true);
        pen(h);
        // Apart, or a stray arrow sets them on each other.
        for (int z = 4; z < 9; z++) for (int y = 1; y < 4; y++) h.setBlock(new BlockPos(16, y, z), Blocks.GLASS);
        Mob one = s.skeleton(14, 6), other = s.skeleton(18, 6);
        s.order(ORDER);
        float[] yaw = {Float.NaN};
        int[] turns = {0};
        s.watch(() -> {
            float now = s.c.getYHeadRot();
            if (h.getTick() > 40) {
                if (Math.abs(net.minecraft.util.Mth.wrapDegrees(now - yaw[0])) > 25) turns[0]++;
                s.near(4.5);
            }
            yaw[0] = now;
            if (h.getTick() == 400) {
                h.assertTrue(one.isAlive() && other.isAlive(), "He went after a skeleton");
                h.assertTrue(turns[0] <= 10, "Turned from one to the other " + turns[0] + " times in 18 seconds");
                h.assertTrue(s.c.getOffhandItem().getDamageValue() > 0, "No arrow ever met the shield");
                h.succeed();
            }
        });
    }

    /** Skeletons on both sides cannot be covered from one place: he fights as on guard, and takes the shield up for the one left. */
    @GameTest(template = "tall_tree", timeoutTicks = 700, batch = "shield_cover")
    public static void skeletonsOnTwoSidesAreFoughtAndThenHeCovers(GameTestHelper h) {
        Scene s = scene(h, true);
        Mob north = s.skeleton(16, 7), south = s.skeleton(16, 25);
        s.order(ORDER);
        int[] line = {0};
        s.watch(() -> {
            if (north.isAlive() && south.isAlive()) return;
            Mob left = north.isAlive() ? north : south;
            h.assertTrue(left.isAlive(), "Both are dead: the shield was never taken up again");
            line[0] = s.fromLine(left) < .8 && s.c.distanceTo(s.player) < 3.6 ? line[0] + 1 : 0;
            if (line[0] > 40) h.succeed();
        });
    }

    /** A campfire right beside him: he still goes to his place, never nearer to the fire. */
    @GameTest(template = "tall_tree", timeoutTicks = 400, batch = "shield_cover")
    public static void aCampfireBesideHimDoesNotHoldHim(GameTestHelper h) {
        Scene s = scene(h, true);
        h.setBlock(new BlockPos(18, 1, 18), Blocks.CAMPFIRE);
        Mob skeleton = s.skeleton(16, 6);
        s.order(ORDER);
        s.watch(() -> {
            h.assertTrue(!s.c.isOnFire(), "He went into the fire");
            if (h.getTick() == 200) {
                h.assertTrue(s.fromLine(skeleton) < .8, "Not on the line: " + s.fromLine(skeleton));
                h.succeed();
            }
        });
    }

    /** Set on fire while covering: the run to water comes first. */
    @GameTest(template = "tall_tree", timeoutTicks = 400, batch = "shield_cover", skyAccess = true)
    public static void onFireWhileCoveringHeRunsToWater(GameTestHelper h) {
        Scene s = scene(h, true);
        for (int x = 22; x < 24; x++) for (int z = 17; z < 20; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.WATER);
        s.skeleton(16, 6);
        s.order(ORDER);
        s.watch(() -> {
            if (h.getTick() == 60) s.c.setRemainingFireTicks(300);
            if (h.getTick() == 160) {
                h.assertTrue(!s.c.isOnFire(), "Still on fire, health " + s.c.getHealth());
                h.succeed();
            }
        });
    }

    /** The player puts a block where he stands covering: he makes room. */
    @GameTest(template = "tall_tree", timeoutTicks = 400, batch = "shield_cover")
    public static void heMakesRoomForTheBlockThePlayerPuts(GameTestHelper h) {
        Scene s = scene(h, true);
        s.skeleton(16, 6);
        s.order(ORDER);
        BlockPos[] cell = {null};
        s.watch(() -> {
            // No arrows: a knock would move him out of the cell by itself.
            h.getLevel().getEntitiesOfClass(AbstractArrow.class, s.c.getBoundingBox().inflate(16)).forEach(AbstractArrow::discard);
            if (h.getTick() < 100) return;
            if (cell[0] == null) cell[0] = s.c.blockPosition();
            if (h.getLevel().getBlockState(cell[0]).isAir()) {
                s.player.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.COBBLESTONE, 64));
                var hit = new BlockHitResult(Vec3.atCenterOf(cell[0].below()).add(0, .5, 0), Direction.UP, cell[0].below(), false);
                if (h.getTick() % 4 == 0) s.player.gameMode.useItemOn(s.player, h.getLevel(), s.player.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
            } else h.succeed();
            if (h.getTick() == 160) h.fail("The block is not in, he stands at " + s.c.position().subtract(s.origin));
        });
    }

    /** A drowned with a trident is a shooter as a skeleton is. */
    @GameTest(template = "tall_tree", timeoutTicks = 500, batch = "shield_cover")
    public static void aDrownedWithATridentIsCoveredFrom(GameTestHelper h) {
        Scene s = scene(h, true);
        Mob drowned = h.spawn(EntityType.DROWNED, new Vec3(16.5, 1, 7.5));
        drowned.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.TRIDENT));
        drowned.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET));
        drowned.setPersistenceRequired();
        s.order(ORDER);
        int[] on = {0};
        s.watch(() -> {
            drowned.setTarget(s.player);
            if (s.fromLine(drowned) < .8 && s.c.distanceTo(s.player) < 3.6) on[0]++;
            if (h.getTick() == 200) {
                h.assertTrue(on[0] > 100, "On the line for " + on[0] + " ticks of 200");
                h.succeed();
            }
        });
    }

    /** The player far above him: no line to stand on at the foot of it, so he fights as on guard. */
    @GameTest(template = "tall_tree", timeoutTicks = 600, batch = "shield_cover")
    public static void withThePlayerHighAboveHeFightsAsOnGuard(GameTestHelper h) {
        Scene s = scene(h, true);
        for (int y = 1; y < 6; y++) h.setBlock(new BlockPos(16, y, 16), Blocks.STONE);
        s.player.teleportTo(s.origin.x + 16.5, s.origin.y + 6, s.origin.z + 16.5);
        s.player.setOnGround(true);
        Mob skeleton = s.skeleton(16, 6);
        s.order(ORDER);
        s.watch(() -> {
            if (skeleton.getHealth() < skeleton.getMaxHealth()) h.succeed();
            if (h.getTick() == 500) h.fail("He never went for the skeleton, at " + s.c.position().subtract(s.origin));
        });
    }

    /** The player stands between him and his place: he goes round, never through him. */
    @GameTest(template = "tall_tree", timeoutTicks = 400, batch = "shield_cover")
    public static void heGoesRoundThePlayerNotThroughHim(GameTestHelper h) {
        Scene s = scene(h, true);
        Mob skeleton = s.skeleton(16, 6);
        s.order(ORDER);
        s.watch(() -> {
            // Only his own steps are looked at: an arrow's knock would throw him anywhere.
            h.getLevel().getEntitiesOfClass(AbstractArrow.class, s.c.getBoundingBox().inflate(16)).forEach(AbstractArrow::discard);
            h.assertTrue(h.getTick() < 5 || !s.c.getBoundingBox().intersects(s.player.getBoundingBox()), "He walked into the player, tick " + h.getTick() + " him " + s.c.position().subtract(s.origin) + " v " + s.c.getDeltaMovement() + " covering from " + s.fromLine(skeleton));
            if (h.getTick() == 100) {
                h.assertTrue(s.fromLine(skeleton) < .8 && s.c.getZ() < s.player.getZ(), "Not before the player: " + s.c.position().subtract(s.origin));
                h.succeed();
            }
        });
    }

    /** A zombie comes to the player's side: it is fought, and Oleg is back on the line after. */
    @GameTest(template = "tall_tree", timeoutTicks = 600, batch = "shield_cover")
    public static void aZombieByThePlayerIsFoughtAndHeComesBack(GameTestHelper h) {
        Scene s = scene(h, true);
        Mob skeleton = s.skeleton(16, 6);
        s.order(ORDER);
        Mob[] zombie = {null};
        s.watch(() -> {
            if (h.getTick() == 60) {
                zombie[0] = h.spawn(EntityType.ZOMBIE, new Vec3(19.5, 1, 17.5));
                zombie[0].setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET));
                zombie[0].setTarget(s.player);
            }
            if (h.getTick() > 40) s.near(6);
            if (zombie[0] != null && !zombie[0].isAlive() && s.fromLine(skeleton) < .8) h.succeed();
            if (h.getTick() == 550) h.fail("Zombie alive: " + zombie[0].isAlive() + ", from the line " + s.fromLine(skeleton));
        });
    }

    /** The skeleton across a lava trench: he stays on the player's side, out of the lava, and the arrows end on the shield. */
    @GameTest(template = "tall_tree", timeoutTicks = 500, batch = "shield_cover")
    public static void heDoesNotGoAfterASkeletonAcrossLava(GameTestHelper h) {
        Scene s = scene(h, true);
        for (int x = 0; x < 32; x++) for (int z = 10; z < 13; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.LAVA);
        pen(h);
        Mob skeleton = s.skeleton(16, 6);
        s.order(ORDER);
        s.watch(() -> {
            h.assertTrue(!s.c.isInLava() && !s.c.isOnFire() && s.c.getZ() - s.origin.z > 13, "He went to the lava at z " + (s.c.getZ() - s.origin.z));
            if (h.getTick() > 40) s.near(3.6);
            if (h.getTick() == 300) {
                h.assertTrue(skeleton.isAlive(), "The skeleton is gone");
                h.assertTrue(s.lost <= 9, "The player lost " + s.lost);
                h.succeed();
            }
        });
    }

    /**
     * A pit on the side of the shooter, right before the player: he does not step into it. The skeleton is kept straight across it: one that
     * goes round to the side leaves him no safe place on the line, and after a second he rightly fights it as on guard (behindAFenceHeFightsAsOnGuard).
     */
    @GameTest(template = "tall_tree", timeoutTicks = 400, batch = "shield_cover")
    public static void heDoesNotStepOverADrop(GameTestHelper h) {
        Scene s = scene(h, true);
        for (int x = 13; x < 20; x++) for (int z = 14; z < 16; z++) for (int y = -3; y <= 0; y++) h.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        for (int x = 15; x <= 17; x++) for (int z = 5; z <= 7; z++) if (x != 16 || z != 6) h.setBlock(new BlockPos(x, 1, z), Blocks.OAK_FENCE);
        Mob skeleton = s.skeleton(16, 6);
        s.order(ORDER);
        s.watch(() -> {
            h.assertTrue(s.c.getY() - s.origin.y > .9, "He fell into the pit: " + s.c.position().subtract(s.origin));
            // The plain guard would walk round the pit to the skeleton.
            if (h.getTick() > 40) s.near(3.6);
            if (h.getTick() == 200) {
                h.assertTrue(skeleton.getHealth() == skeleton.getMaxHealth(), "He went for the skeleton");
                h.succeed();
            }
        });
    }

    /** Dirt path underfoot and a lit portal beside the player: he covers him and never steps into the portal. */
    @GameTest(template = "tall_tree", timeoutTicks = 500, batch = "shield_cover")
    public static void onADirtPathByAPortalHeNeverStepsIntoIt(GameTestHelper h) {
        Scene s = scene(h, true);
        for (int x = 6; x < 27; x++) for (int z = 10; z < 24; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.DIRT_PATH);
        for (int x = 14; x < 19; x++) {
            h.setBlock(new BlockPos(x, 0, 14), Blocks.OBSIDIAN);
            h.setBlock(new BlockPos(x, 4, 14), Blocks.OBSIDIAN);
        }
        for (int y = 1; y < 4; y++) {
            h.setBlock(new BlockPos(14, y, 14), Blocks.OBSIDIAN);
            h.setBlock(new BlockPos(18, y, 14), Blocks.OBSIDIAN);
        }
        for (int x = 15; x < 18; x++) for (int y = 1; y < 4; y++)
            h.getLevel().setBlock(h.absolutePos(new BlockPos(x, y, 14)), Blocks.NETHER_PORTAL.defaultBlockState(), 18);
        // Kept where it is, or it walks round the frame to the player and is rightly fought.
        pen(h);
        Mob skeleton = s.skeleton(16, 6);
        s.order(ORDER);
        s.watch(() -> {
            h.assertTrue(!h.getLevel().getBlockState(s.c.blockPosition()).is(Blocks.NETHER_PORTAL), "He stood in the portal");
            if (h.getTick() > 40) h.assertTrue(s.c.distanceTo(s.player) <= 4.5, "Away at " + h.getTick() + ": him " + s.c.position().subtract(s.origin) + " skeleton " + skeleton.position().subtract(s.origin) + " sees " + skeleton.hasLineOfSight(s.player) + " target " + s.c.getTarget());
            if (h.getTick() == 300) {
                // Arrows may go through the portal and never come: his place before the player is what is looked at.
                h.assertTrue(s.c.getZ() < s.player.getZ() - .5, "Not before the player: " + s.c.position().subtract(s.origin));
                h.succeed();
            }
        });
    }

    /** The player draws his own bow at the skeleton: Oleg stands a step aside of the shot. */
    @GameTest(template = "tall_tree", timeoutTicks = 500, batch = "shield_cover")
    public static void heStepsAsideOfThePlayersShot(GameTestHelper h) {
        Scene s = scene(h, true);
        Mob skeleton = s.skeleton(16, 6);
        s.order(ORDER);
        s.watch(() -> {
            if (h.getTick() == 80) {
                s.player.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.BOW));
                s.player.getInventory().add(new ItemStack(Items.ARROW, 8));
                s.player.startUsingItem(InteractionHand.MAIN_HAND);
            }
            if (h.getTick() >= 80) {
                h.assertTrue(s.player.isUsingItem(), "The mock player does not draw");
                s.face(skeleton);
            }
            if (h.getTick() > 130) h.assertTrue(s.fromLine(skeleton) > .65, "He stands in the player's shot: " + s.fromLine(skeleton));
            if (h.getTick() == 200) h.succeed();
        });
    }

    /** «Стой», «за мной», «стоп» and «хватит» end it: the guard is off and he does what was said. */
    @GameTest(template = "tall_tree", timeoutTicks = 400, batch = "shield_cover")
    public static void anotherOrderEndsIt(GameTestHelper h) {
        Scene s = scene(h, true);
        s.skeleton(16, 6);
        List<String> ends = List.of("Олег, стой", "Олег, за мной", "Олег, иди за мной", "Олег, стоп", "Олег, хватит прикрывать", "Олег, хватит");
        s.watch(() -> {
            int turn = (int) h.getTick() / 40;
            if (turn >= ends.size()) { h.succeed(); return; }
            if (h.getTick() % 40 == 1) {
                s.order(ORDER);
                h.assertTrue(s.c.isProtecting(), "No guard after the order");
            } else if (h.getTick() % 40 == 21) {
                var context = WorkContext.defaults().withGuardingNear(() -> CompanionWorkCommands.guards(h.getLevel(), s.player.position()));
                s.order(ends.get(turn), context);
                h.assertTrue(!s.c.isProtecting(), "Still guarding after " + ends.get(turn));
                h.assertTrue(ends.get(turn).endsWith("стой") != s.c.isFollowing(), "Wrong mode after " + ends.get(turn));
            }
        });
    }

    /** A saved and loaded companion goes on covering. */
    @GameTest(template = "tall_tree", timeoutTicks = 500, batch = "shield_cover")
    public static void aReloadKeepsTheOrder(GameTestHelper h) {
        Scene s = scene(h, true);
        Mob skeleton = s.skeleton(16, 6);
        s.order(ORDER);
        s.watch(() -> {
            if (h.getTick() == 100) {
                CompoundTag saved = s.c.saveWithoutId(new CompoundTag());
                s.c.setFollowing(true);
                s.c.load(saved);
                h.assertTrue(s.c.isProtecting(), "The guard is lost");
                s.beside(19, 19);
            }
            // The plain guard would run off to the skeleton.
            if (h.getTick() > 180) { s.near(3.6); h.assertTrue(skeleton.isAlive() && s.fromLine(skeleton) < 1.0, "Off the line: " + s.fromLine(skeleton)); }
            if (h.getTick() == 300) h.succeed();
        });
    }

    /** No shield in the hand: one from the bag, or made of what he carries, else he says so and guards as usual. */
    @GameTest(template = "tall_tree", batch = "shield_cover")
    public static void theShieldIsTakenOrMadeOrMissed(GameTestHelper h) {
        Scene s = scene(h, false);
        String said = s.order(ORDER);
        h.assertTrue(said.contains("Щита у меня нет") && s.c.isProtecting(), "Said: " + said);
        s.c.setItem(0, new ItemStack(Items.IRON_INGOT, 1));
        s.c.setItem(1, new ItemStack(Items.OAK_PLANKS, 16));
        said = s.order(ORDER);
        h.assertTrue(s.c.getOffhandItem().is(Items.SHIELD), "No shield made: " + said);
        s.c.setItem(5, s.c.getOffhandItem().copy());
        s.c.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
        s.order("Олег, прикрой щитом");
        h.assertTrue(s.c.getOffhandItem().is(Items.SHIELD), "The shield from the bag is not taken");
        h.succeed();
    }

    /** A bag with no free cell and no free hand but the left one: the shield made ends up in that hand, not aside. */
    @GameTest(template = "tall_tree", batch = "shield_cover")
    public static void withAFullBagTheShieldMadeEndsInTheHand(GameTestHelper h) {
        Scene s = scene(h, false);
        h.setBlock(new BlockPos(18, 1, 18), Blocks.CRAFTING_TABLE);
        s.c.setItem(0, new ItemStack(Items.IRON_INGOT, 64));
        for (int i = 1; i < s.c.getContainerSize(); i++) s.c.setItem(i, new ItemStack(Items.OAK_PLANKS, 64));
        String said = s.order(ORDER);
        h.assertTrue(s.c.getOffhandItem().is(Items.SHIELD), "No shield in the hand: " + said);
        h.assertTrue(s.c.heldStackHands().isEmpty(), "A hand still counts as holding a stack: " + s.c.heldStackHands());
        h.succeed();
    }

    /** The model's plan, «minecraft:shield» by its full name, through the codec. */
    @GameTest(template = "tall_tree", batch = "shield_cover")
    public static void aPlanNamingMinecraftShieldIsTheOrder(GameTestHelper h) {
        Scene s = scene(h, false);
        s.c.setItem(0, new ItemStack(Items.SHIELD));
        for (PlannedAction a : CompanionPlanCodec.parsePlan(JsonParser.parseString("{\"steps\":[{\"action\":\"protect\",\"item\":\"minecraft:shield\"}]}")))
            CompanionEvents.executeAction(s.player, a.type(), a.item(), a.count(), a.slot());
        h.assertTrue(s.c.isProtecting() && s.c.getOffhandItem().is(Items.SHIELD), "The plan did not take up the shield");
        h.succeed();
    }

    /** The shield breaks: a spare goes up, the «свой щит» setting off too, and nothing is said of it. */
    @GameTest(template = "tall_tree", timeoutTicks = 500, batch = "shield_cover")
    public static void aBrokenShieldIsReplacedBySpare(GameTestHelper h) {
        Scene s = scene(h, true);
        s.c.setOwnShield(false);
        s.skeleton(16, 6);
        s.order(ORDER);
        ItemStack first = s.c.getOffhandItem();
        s.c.setItem(3, new ItemStack(Items.SHIELD));
        int[] up = {0};
        s.watch(() -> {
            ItemStack held = s.c.getOffhandItem();
            // Only the first one is worn down to its last point.
            if (h.getTick() % 5 == 0 && held == first && held.is(Items.SHIELD)) held.setDamageValue(held.getMaxDamage() - 1);
            h.assertTrue(!s.c.autonomyLine().contains("Щит сломался"), "Said with a spare in the bag, in the hand " + held);
            if (held != first && held.is(Items.SHIELD) && ++up[0] == 40) h.succeed();
            if (h.getTick() == 450) h.fail("No new shield in the hand: " + held);
        });
    }

    /** The shield breaks with no spare: he says that he guards without. */
    @GameTest(template = "tall_tree", timeoutTicks = 500, batch = "shield_cover")
    public static void aBrokenShieldWithNoSpareIsSaid(GameTestHelper h) {
        Scene s = scene(h, true);
        s.skeleton(16, 6);
        s.order(ORDER);
        s.watch(() -> {
            ItemStack held = s.c.getOffhandItem();
            if (h.getTick() % 5 == 0 && held.is(Items.SHIELD)) held.setDamageValue(held.getMaxDamage() - 1);
            if (s.c.autonomyLine().contains("Щит сломался")) h.succeed();
            if (h.getTick() == 450) h.fail("Said: " + s.c.autonomyLine() + ", in the hand " + held);
        });
    }

    /** With no shield and nothing to make one of, the order is the full guard and «Оценивать опасность» holds it as it holds protect. */
    @GameTest(template = "tall_tree", timeoutTicks = 200, batch = "shield_danger")
    public static void withNoShieldToBeHadTheDangerIsWeighed(GameTestHelper h) {
        Scene s = scene(h, false);
        s.c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        CompanionDanger.configure(s.c, true);
        for (int i = 0; i < 6; i++) {
            Mob zombie = h.spawn(EntityType.ZOMBIE, new Vec3(14.5 + i, 1, 20.5));
            zombie.setNoAi(true);
            zombie.setTarget(s.c);
        }
        h.runAfterDelay(5, () -> {
            s.order(ORDER);
            h.assertTrue(!s.c.isProtecting(), "The full guard was taken into a crowd");
            s.c.setItem(0, new ItemStack(Items.SHIELD));
            s.order(ORDER);
            h.assertTrue(s.c.isProtecting() && s.c.getOffhandItem().is(Items.SHIELD), "The shield order was held off");
            CompanionDanger.configure(s.c, false);
            h.succeed();
        });
    }

    /** A step up between him and his place, well before it: he jumps it. */
    @GameTest(template = "tall_tree", timeoutTicks = 300, batch = "shield_cover")
    public static void heClimbsAStepFarFromHisPlace(GameTestHelper h) { climb(h, 20.5); }

    /** The same step, started pressed against it. */
    @GameTest(template = "tall_tree", timeoutTicks = 300, batch = "shield_cover")
    public static void heClimbsAStepHeStandsAgainst(GameTestHelper h) { climb(h, 18.31); }

    private static void climb(GameTestHelper h, double from) {
        Scene s = scene(h, true);
        for (int x = 0; x < 32; x++) for (int z = 0; z < 18; z++) h.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
        s.player.teleportTo(s.origin.x + 16.5, s.origin.y + 2, s.origin.z + 16.5);
        s.c.teleportTo(s.origin.x + 16.5, s.origin.y + 1, s.origin.z + from);
        Mob skeleton = h.spawn(EntityType.SKELETON, new Vec3(16.5, 2, 6.5));
        skeleton.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.BOW));
        skeleton.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET));
        skeleton.setPersistenceRequired();
        skeleton.setTarget(s.player);
        s.order(ORDER);
        s.watch(() -> {
            s.noArrows();
            if (h.getTick() == 100) {
                h.assertTrue(s.c.getY() - s.origin.y > 1.9 && s.fromLine(skeleton) < .8 && s.c.getZ() < s.player.getZ(),
                        "Not on his place: " + s.c.position().subtract(s.origin));
                h.succeed();
            }
        });
    }

    /** A bump one block high between him and a place at his own height. */
    @GameTest(template = "tall_tree", timeoutTicks = 300, batch = "shield_cover")
    public static void heGetsOverABumpToHisPlace(GameTestHelper h) {
        Scene s = scene(h, true);
        for (int x = 0; x < 32; x++) h.setBlock(new BlockPos(x, 1, 13), Blocks.STONE);
        s.beside(16, 11);
        Mob skeleton = s.skeleton(16, 6);
        s.order(ORDER);
        s.watch(() -> {
            s.noArrows();
            if (h.getTick() == 100) {
                h.assertTrue(s.c.getZ() - s.origin.z > 14 && s.fromLine(skeleton) < .8, "Not over the bump: " + s.c.position().subtract(s.origin));
                h.succeed();
            }
        });
    }

    /** The player backs up a small hillside with the skeleton below in sight: he climbs after, on the line. */
    @GameTest(template = "tall_tree", timeoutTicks = 500, batch = "shield_cover")
    public static void heBacksUpAHillsideWithThePlayer(GameTestHelper h) {
        Scene s = scene(h, true);
        // Three steps of one block, three cells apart.
        for (int x = 0; x < 32; x++) for (int z = 18; z < 30; z++) for (int y = 1; y <= Math.min(3, (z - 15) / 3); y++)
            h.setBlock(new BlockPos(x, y, z), Blocks.STONE);
        Mob skeleton = s.skeleton(16, 6);
        s.order(ORDER);
        s.watch(() -> {
            s.noArrows();
            if (h.getTick() > 60 && h.getTick() <= 160) {
                double z = s.player.getZ() - s.origin.z + .09;
                s.player.moveTo(s.player.getX(), s.origin.y + 1 + Math.max(0, Math.min(3, ((int) z - 15) / 3)), s.origin.z + z);
            }
            s.player.setOnGround(true);
            if (h.getTick() > 60) s.near(4.5);
            if (h.getTick() == 220) {
                h.assertTrue(s.c.getY() - s.origin.y > 2.9 && s.fromLine(skeleton) < .8, "Left behind: " + s.c.position().subtract(s.origin));
                h.succeed();
            }
        });
    }

    /** The player across a gully two deep with steps down into it: he comes over and does not go to and fro. */
    @GameTest(template = "tall_tree", timeoutTicks = 500, batch = "shield_cover")
    public static void acrossAGullyHeDoesNotGoToAndFro(GameTestHelper h) {
        Scene s = scene(h, true);
        for (int x = 0; x < 32; x++) {
            for (int z = 17; z < 20; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.AIR);
            h.setBlock(new BlockPos(x, -1, 17), Blocks.BEDROCK);
            h.setBlock(new BlockPos(x, -1, 18), Blocks.AIR);
            h.setBlock(new BlockPos(x, -2, 18), Blocks.BEDROCK);
            h.setBlock(new BlockPos(x, -1, 19), Blocks.BEDROCK);
        }
        s.beside(16, 22);
        s.skeleton(16, 6);
        s.order(ORDER);
        double[] last = {22.5};
        int[] way = {0}, turns = {0};
        s.watch(() -> {
            s.noArrows();
            double z = s.c.getZ() - s.origin.z;
            if (Math.abs(z - last[0]) > .4) {
                int now = z < last[0] ? -1 : 1;
                if (way[0] != 0 && now != way[0]) turns[0]++;
                way[0] = now;
                last[0] = z;
            }
            if (h.getTick() == 300) {
                h.assertTrue(z < 17 && turns[0] <= 2, "At " + s.c.position().subtract(s.origin) + " after " + turns[0] + " turns");
                h.succeed();
            }
        });
    }

    /** A fence between him and his place, the player near: after a moment he fights as on guard. */
    @GameTest(template = "tall_tree", timeoutTicks = 600, batch = "shield_cover")
    public static void behindAFenceHeFightsAsOnGuard(GameTestHelper h) {
        Scene s = scene(h, true);
        for (int x = 12; x <= 21; x++) h.setBlock(new BlockPos(x, 1, 17), Blocks.OAK_FENCE);
        Mob skeleton = s.skeleton(16, 6);
        s.order(ORDER);
        s.watch(() -> {
            s.noArrows();
            if (skeleton.getHealth() < skeleton.getMaxHealth()) h.succeed();
            if (h.getTick() == 500) h.fail("He stands at " + s.c.position().subtract(s.origin) + " target " + s.c.getTarget());
        });
    }

    /** The order on and nothing shooting: a thing on the ground is picked up as ever. */
    @GameTest(template = "tall_tree", timeoutTicks = 400, batch = "shield_cover")
    public static void inPeaceHeStillPicksThingsUp(GameTestHelper h) {
        Scene s = scene(h, true);
        s.order(ORDER);
        // His own kill's drop, five blocks off.
        h.runAfterDelay(10, () -> {
            Mob pig = h.spawnWithNoFreeWill(EntityType.PIG, new Vec3(22.5, 1, 18.5));
            pig.hurt(s.c.damageSources().mobAttack(s.c), 100);
        });
        s.watch(() -> {
            if (h.getTick() > 20 && java.util.stream.IntStream.range(0, s.c.getContainerSize()).anyMatch(i -> s.c.getItem(i).is(Items.PORKCHOP))) h.succeed();
        });
    }

    /** A full bag and both hands full: a shield could not be held, so it is the full guard and is weighed like it. */
    @GameTest(template = "tall_tree", timeoutTicks = 200, batch = "shield_danger")
    public static void withNowhereToHoldAShieldTheDangerIsWeighed(GameTestHelper h) {
        Scene s = scene(h, false);
        h.setBlock(new BlockPos(18, 1, 18), Blocks.CRAFTING_TABLE);
        s.c.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.TORCH, 8));
        s.c.setItem(0, new ItemStack(Items.IRON_INGOT, 64));
        for (int i = 1; i < s.c.getContainerSize(); i++) s.c.setItem(i, new ItemStack(Items.OAK_PLANKS, 64));
        CompanionDanger.configure(s.c, true);
        for (int i = 0; i < 6; i++) {
            Mob zombie = h.spawn(EntityType.ZOMBIE, new Vec3(14.5 + i, 1, 20.5));
            zombie.setNoAi(true);
            zombie.setTarget(s.c);
        }
        h.runAfterDelay(5, () -> {
            String said = s.order(ORDER);
            h.assertTrue(!s.c.isProtecting(), "The full guard was taken into a crowd: " + said);
            CompanionDanger.configure(s.c, false);
            h.succeed();
        });
    }

    /** Only the whole request is the order. */
    @GameTest(template = "tall_tree", batch = "shield_cover")
    public static void onlyAWholeRequestIsTheOrder(GameTestHelper h) {
        var context = WorkContext.defaults().withGuardingNear(() -> false);
        for (String yes : List.of("прикрой меня", "Олег, прикрой меня!", "прикрой щитом", "закрой меня щитом", "прикрывай меня", "ну прикрой меня щитом, пожалуйста",
                "прикрой меня от скелетов", "прикрой меня, Олег"))
            h.assertTrue("companion guard shield".equals(CompanionLocalCommands.route(yes, "Олег", context)), yes + " -> " + CompanionLocalCommands.route(yes, "Олег", context));
        for (String no : List.of("прикрой дверь", "не прикрывай меня", "не надо меня прикрывать", "прикрой меня?", "ты прикроешь меня", "прикрой, пока я копаю",
                "закрой меня", "закрой дверь", "прикрой меня и иди домой", "хватит"))
            h.assertTrue(!"companion guard shield".equals(CompanionLocalCommands.route(no, "Олег", context)), no + " is taken as the order");
        h.assertTrue(!"companion unguard".equals(CompanionLocalCommands.route("хватит", "Олег", context)), "A bare «хватит» with no guard");
        h.succeed();
    }

    /** Fences round the skeleton of (16, 6): it shoots over them and cannot strafe into the lava. */
    /** Badly hurt while he covers, he drinks: the shield is down and there is nothing to hold the line with, so the line does not walk him at full pace. */
    @GameTest(template = "tall_tree", timeoutTicks = 400, batch = "shield_cover")
    public static void drinkingHeDoesNotRunAlongTheLine(GameTestHelper h) {
        Scene s = scene(h, true);
        s.place(16, 12);
        s.beside(16, 11);
        s.c.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        s.c.setItem(0, net.minecraft.world.item.alchemy.PotionContents.createItemStack(Items.POTION, net.minecraft.world.item.alchemy.Potions.HEALING));
        Mob skeleton = s.skeleton(16, 5);
        s.order(ORDER);
        Vec3[] from = {null};
        int[] ticks = {0};
        double[] longest = {0};
        s.watch(() -> {
            s.noArrows();
            // An arrow that got past the shield: the wound, and who dealt it.
            if (h.getTick() == 60) {
                s.c.setHealth(6);
                s.c.setLastHurtByMob(skeleton);
            }
            if (s.c.actionItem().is(Items.POTION)) {
                // The player walks on, so the line moves away from under him.
                s.step(0, .12);
                // A goal is let go every other tick, and the bottle is seen in his hand for a moment after the last sip (32 ticks).
                if (ticks[0] > 2 && ticks[0] < 30) longest[0] = Math.max(longest[0], s.c.position().subtract(from[0]).horizontalDistance());
                from[0] = s.c.position();
                ticks[0]++;
            } else if (ticks[0] > 0) {
                h.assertTrue(ticks[0] >= 20 && s.c.getItem(0).is(Items.GLASS_BOTTLE), "Not drunk to the end: " + ticks[0] + " ticks, " + s.c.getItem(0));
                h.assertTrue(longest[0] < .08, "Ran with the bottle at his mouth: " + longest[0]);
                if (h.getTick() > 200) {
                    s.near(3.8);
                    h.succeed();
                }
            }
        });
    }

    private static void pen(GameTestHelper h) {
        for (int i = 13; i <= 19; i++) {
            h.setBlock(new BlockPos(i, 1, 3), Blocks.OAK_FENCE);
            h.setBlock(new BlockPos(i, 1, 9), Blocks.OAK_FENCE);
            h.setBlock(new BlockPos(13, 1, i - 10), Blocks.OAK_FENCE);
            h.setBlock(new BlockPos(19, 1, i - 10), Blocks.OAK_FENCE);
        }
    }

    static Scene scene(GameTestHelper h, boolean shield) {
        for (int x = 0; x < 32; x++) for (int z = 0; z < 32; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.BEDROCK);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), 17, 1, 18);
        ServerPlayer player = h.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.SURVIVAL);
        try {
            var protection = ServerPlayer.class.getDeclaredField("spawnInvulnerableTime");
            protection.setAccessible(true);
            protection.setInt(player, 0);
        } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
        Scene s = new Scene(h, c, player, h.absoluteVec(Vec3.ZERO));
        s.place(16, 16);
        c.setOwnerId(player.getUUID());
        player.getPersistentData().putUUID("aicompanion:canonical_companion", c.getUUID());
        CompanionEvents.getOwnedCompanion(player);
        c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        if (shield) c.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.SHIELD));
        return s;
    }

    static final class Scene {
        final GameTestHelper h;
        final CompanionEntity c;
        final ServerPlayer player;
        final Vec3 origin;
        final List<Mob> shooters = new ArrayList<>();
        float lost;

        Scene(GameTestHelper h, CompanionEntity c, ServerPlayer player, Vec3 origin) { this.h = h; this.c = c; this.player = player; this.origin = origin; }

        void place(int x, int z) { player.teleportTo(origin.x + x + .5, origin.y + 1, origin.z + z + .5); }
        void beside(int x, int z) { c.teleportTo(origin.x + x + .5, origin.y + 1, origin.z + z + .5); }
        void step(double x, double z) { player.moveTo(player.getX() + x, player.getY(), player.getZ() + z); }

        Mob skeleton(int x, int z) {
            Mob skeleton = h.spawn(EntityType.SKELETON, new Vec3(x + .5, 1, z + .5));
            skeleton.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.BOW));
            skeleton.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET));
            skeleton.setPersistenceRequired();
            skeleton.setTarget(player);
            shooters.add(skeleton);
            return skeleton;
        }

        /** As the chat does it: the local command of the phrase, its steps run by the server. */
        String order(String phrase) {
            return order(phrase, WorkContext.defaults());
        }

        String order(String phrase, WorkContext context) {
            String command = CompanionLocalCommands.route(phrase, "Олег", context);
            h.assertTrue(command != null, "No local command for: " + phrase);
            String said = "";
            for (PlannedAction a : CompanionLocalCommands.actions(command))
                said = CompanionEvents.executeAction(player, a.type(), a.item(), a.count(), a.slot()).message();
            return said;
        }

        void watch(Runnable check) {
            h.onEachTick(() -> {
                if (player.getHealth() < player.getMaxHealth()) {
                    lost += player.getMaxHealth() - player.getHealth();
                    player.setHealth(player.getMaxHealth());
                }
                check.run();
            });
        }

        void noArrows() { h.getLevel().getEntitiesOfClass(AbstractArrow.class, c.getBoundingBox().inflate(16)).forEach(AbstractArrow::discard); }
        void near(double most) { h.assertTrue(c.distanceTo(player) <= most, "Away from the player: " + c.distanceTo(player) + " at " + h.getTick() + ", he " + c.position().subtract(origin) + ", player " + player.position().subtract(origin) + ", target " + c.getTarget()); }

        /** How far he stands from the straight line between the player and the mob. */
        double fromLine(Mob mob) {
            double dx = mob.getX() - player.getX(), dz = mob.getZ() - player.getZ(), length = Math.hypot(dx, dz);
            return Math.abs((c.getX() - player.getX()) * dz - (c.getZ() - player.getZ()) * dx) / length;
        }

        void face(Mob mob) {
            float yaw = (float) Math.toDegrees(Math.atan2(mob.getZ() - player.getZ(), mob.getX() - player.getX())) - 90;
            player.setYRot(yaw);
            player.setYHeadRot(yaw);
            player.setXRot(0);
        }
    }
}
